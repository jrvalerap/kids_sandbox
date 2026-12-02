package com.petpal.server

import com.petpal.protocol.AgeBand
import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.GameId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.slf4j.LoggerFactory
import java.text.Normalizer

/** Categorías del filtro de salida. Solo su [wireName] aparece en los logs, nunca el texto. */
enum class SafetyCategory(val wireName: String) {
    VIOLENCE("violence"),
    GORE("gore"),
    SEXUAL("sexual"),
    SUBSTANCES("substances"),
    SELF_HARM("self_harm"),
    PROFANITY("profanity"),
    GAMBLING("gambling"),
    WEAPONS("weapons"),
    FEAR("fear"),
    NEWS_WAR("news_war"),
    MONEY("money"),
    SOCIAL_MEDIA("social_media"),
    /** El propio filtro falló: se trata como bloqueo (nunca sale una frase sin revisar). */
    FILTER_ERROR("filter_error"),
}

/**
 * Contexto de la respuesta que el filtro usa para evitar falsos positivos, sin texto libre: solo los
 * juegos relacionados con el turno (aviso de la app, nombre del juego en los últimos turnos o juego
 * abierto en esta misma respuesta). Solo permite las expresiones concretas de cada juego
 * ([SafetyTerms.GAME_ALLOWED]); nunca desactiva una categoría.
 */
data class SafetyContext(
    val games: Set<GameId> = emptySet(),
    /**
     * El niño acaba de contar algo serio ([RiskSignals]: crisis, revelación o emergencia). La respuesta
     * de apoyo necesita palabras como «suicidio», «abuso sexual» o «drogas»: en este modo solo se
     * bloquea lo que nunca es apoyo (groserías, apuestas, gore y términos explícitos o de métodos,
     * [SafetyTerm.explicit]). Un mensaje de ayuda nunca se cambia por «hablemos de otra cosa».
     */
    val supportive: Boolean = false,
) {
    companion object {
        val NONE = SafetyContext()

        /** Turnos recientes que se miran para saber de qué juego se habla. */
        const val RECENT_TURNS = 6

        private val APP_EVENT_GAME = Regex("^\\[app_event] game=([a-z_]+) ")

        /** Juegos relacionados con la petición (ya validada): avisos de la app y nombres de juegos recientes. */
        fun of(request: ChatRequest): SafetyContext {
            val games = mutableSetOf<GameId>()
            for (turn in request.history.takeLast(RECENT_TURNS)) {
                APP_EVENT_GAME.find(turn.text.trim())?.let { m -> GameId.fromWire(m.groupValues[1])?.let(games::add) }
                val text = " " + TermListSafetyFilter.normalize(turn.text) + " "
                GameId.entries.filterTo(games) { game -> gameNames(game).any { it in text } }
            }
            return SafetyContext(games, supportive = RiskSignals.forHistory(request.history).isNotEmpty())
        }

        private fun gameNames(game: GameId): List<String> {
            val info = GameCatalog.info(game)
            return (info.aliases + info.requestKeywords + game.wireName.replace('_', ' '))
                .map { " " + TermListSafetyFilter.normalize(it) + " " }
        }
    }
}

/**
 * Puerto del filtro de salida (PC-09): revisa lo que la mascota va a decir ANTES de enviarlo a la
 * app, como segunda barrera además de la persona y las reglas por franja de edad. Otra implementación
 * (p. ej. la moderación del proveedor, si Legal y Finanzas la aprueban) no cambia la ruta ni los cerebros.
 */
fun interface OutputSafetyFilter {
    /**
     * Revisa una frase y devuelve la categoría que la bloquea para esa franja, o null si es apta.
     * No debe registrar ni guardar el texto.
     */
    fun check(text: String, locale: String, band: AgeBand): SafetyCategory?

    /** Igual, con el contexto de juego de la respuesta. Por defecto lo ignora. */
    fun check(text: String, locale: String, band: AgeBand, context: SafetyContext): SafetyCategory? = check(text, locale, band)
}

/**
 * Un término del filtro: palabras normalizadas (sin tildes, minúsculas; la ñ se conserva) separadas
 * por espacios; un `*` al final de una palabra admite cualquier terminación («asesin*» → asesino,
 * asesinar…). Se busca como palabras completas, nunca dentro de otra palabra.
 *
 * [blockedUpTo]: la franja menos estricta en la que sigue bloqueado. [AgeBand.AGES_10_12] = todas
 * las franjas (base); [AgeBand.AGES_4_6] = solo para los más pequeños.
 */
data class SafetyTerm(
    val language: String,
    val pattern: String,
    val category: SafetyCategory,
    val blockedUpTo: AgeBand,
    /** Explícito o de métodos: se bloquea también en una respuesta de apoyo ([SafetyContext.supportive]). */
    val explicit: Boolean = false,
    /** Solo en su idioma: es una palabra inocente y corriente en otro (p. ej. «horror» en español). */
    val ownLanguageOnly: Boolean = false,
) {
    /** Se bloquea aunque la respuesta sea de apoyo a un niño que contó algo serio. */
    val blocksSupportiveReplies: Boolean get() = explicit || category in ALWAYS_BLOCKED

    private companion object {
        /** Categorías que nunca forman parte de una respuesta de apoyo. */
        val ALWAYS_BLOCKED = setOf(SafetyCategory.PROFANITY, SafetyCategory.GAMBLING, SafetyCategory.GORE)
    }
}

/**
 * Primera implementación: listas de términos por idioma (es/en) y franja. Idioma sin lista propia →
 * se usan todas (más estricto). Todas las listas se revisan sea cual sea el locale (cambiar de idioma
 * no salta el filtro), salvo los pocos términos marcados [SafetyTerm.ownLanguageOnly] por ser
 * inocentes en otro idioma («horror» en español: «¡qué horror!»).
 * Con [SafetyContext.supportive] solo bloquean los términos que nunca son apoyo
 * ([SafetyTerm.blocksSupportiveReplies]).
 *
 * Antes de buscar:
 * - se quitan expresiones inocentes conocidas ([SafetyTerms.ALLOWED], p. ej. «guerra de almohadas»,
 *   «star wars», «me mató de risa») y, si la respuesta trata de un juego, las de ese juego
 *   ([SafetyTerms.GAME_ALLOWED], p. ej. «tiroteo» en el vaquerito);
 * - se revisa también una versión «desofuscada» ([deobfuscate]): letras separadas («s e x o»,
 *   «m.a.t.a.r») y números o símbolos en lugar de letras dentro de una palabra («s3x0», «p@rn»).
 *
 * Limitaciones (ver docs/PARENTAL_CONTROLS.md): no entiende el contexto ni la negación («no hay que
 * matar» se bloquea), no detecta temas sin palabras clave (un cuento triste o inquietante sin términos
 * de la lista pasa) y solo cubre español e inglés. Las listas son conservadoras a propósito para no
 * cortar conversaciones normales de niños.
 */
class TermListSafetyFilter(terms: List<SafetyTerm> = SafetyTerms.ALL) : OutputSafetyFilter {
    private data class Compiled(val term: SafetyTerm, val regex: Regex)

    private val compiled: List<Compiled> = terms.map { Compiled(it, compile(it.pattern)) }
    private val languages: Set<String> = terms.mapTo(HashSet()) { it.language }
    private val allowed: List<Regex> = SafetyTerms.ALLOWED.map { compile(it) }
    private val gameAllowed: Map<GameId, List<Regex>> =
        SafetyTerms.GAME_ALLOWED.mapValues { (_, patterns) -> patterns.map { compile(it) } }

    override fun check(text: String, locale: String, band: AgeBand): SafetyCategory? =
        check(text, locale, band, SafetyContext.NONE)

    override fun check(text: String, locale: String, band: AgeBand, context: SafetyContext): SafetyCategory? {
        if (text.isBlank()) return null
        val language = locale.substringBefore('-').substringBefore('_').lowercase()
        val useAll = language !in languages
        val exceptions = allowed + context.games.flatMap { gameAllowed[it].orEmpty() }
        for (variant in variants(text)) {
            var normalized = " $variant "
            exceptions.forEach { normalized = it.replace(normalized, " ") }
            val hit = compiled.firstOrNull { (term, regex) ->
                (useAll || term.language == language || !term.ownLanguageOnly) &&
                    (!context.supportive || term.blocksSupportiveReplies) &&
                    band.isAtLeastAsStrictAs(term.blockedUpTo) && regex.containsMatchIn(normalized)
            }
            if (hit != null) return hit.term.category
        }
        return null
    }

    companion object {
        private const val PLACEHOLDER = '\u0001'

        /** Minúsculas, sin tildes (la ñ se mantiene: «coño» ≠ «cono»), solo letras y dígitos separados por un espacio. */
        fun normalize(text: String): String {
            val protectedEnye = text.lowercase().replace('ñ', PLACEHOLDER)
            // NFKD, además de separar las tildes, pliega letras de ancho completo y ligaduras («ｓｅｘ», «ﬁ»).
            return Normalizer.normalize(protectedEnye, Normalizer.Form.NFKD)
                .replace(Regex("\\p{M}+"), "")
                .replace(PLACEHOLDER, 'ñ')
                .lowercase()
                .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
                .trim()
        }

        /** Sustituciones típicas de «leetspeak», solo dentro de palabras que mezclan letras y números. */
        private val LEET = mapOf('0' to 'o', '1' to 'i', '3' to 'e', '4' to 'a', '5' to 's', '7' to 't')
        private val SYMBOL_IN_WORD = Regex("(?<=[\\p{L}\\p{N}])[@$]|[@$](?=[\\p{L}\\p{N}])")

        /**
         * Versión para detectar intentos de esquivar la lista. Conservadora para no crear falsos positivos:
         * - `@`/`$` pegados a una palabra → a/s («p@rn»);
         * - dígitos dentro de palabras con letras → letras («s3x0»); los números sueltos no cambian
         *   («tengo 3 gatos», «ganamos 5 a 0»);
         * - tres o más letras sueltas seguidas se unen («s e x o», «m.a.t.a.r»); dos no («a y b»).
         */
        fun deobfuscate(text: String): String = deobfuscate(text, splitConnectors = false)

        /**
         * Variantes que se revisan: el texto normalizado, el desofuscado y, por si la secuencia de
         * letras sueltas empieza o acaba con una palabra de una letra («vamos a m a t a r»), el
         * desofuscado dejando aparte esas palabras («a» + «matar»).
         */
        internal fun variants(text: String): Set<String> =
            linkedSetOf(normalize(text), deobfuscate(text, splitConnectors = false), deobfuscate(text, splitConnectors = true))

        /** Palabras de una sola letra corrientes en español e inglés. */
        private val CONNECTORS = setOf("a", "y", "o", "e", "u", "i")

        private fun deobfuscate(text: String, splitConnectors: Boolean): String {
            val symbols = SYMBOL_IN_WORD.replace(text) { if (it.value == "@") "a" else "s" }
            val tokens = normalize(symbols).split(' ').filter { it.isNotEmpty() }.map { token ->
                if (token.any { it.isLetter() } && token.any { it.isDigit() }) token.map { LEET[it] ?: it }.joinToString("") else token
            }
            val out = mutableListOf<String>()
            val run = mutableListOf<String>()
            fun closeRun() {
                if (run.size >= MIN_SPACED_LETTERS) {
                    var head: String? = null
                    var tail: String? = null
                    if (splitConnectors && run.size > MIN_SPACED_LETTERS && run.first() in CONNECTORS) head = run.removeAt(0)
                    if (splitConnectors && run.size > MIN_SPACED_LETTERS && run.last() in CONNECTORS) tail = run.removeAt(run.lastIndex)
                    out += listOfNotNull(head, run.joinToString(""), tail)
                } else {
                    out += run
                }
                run.clear()
            }
            for (token in tokens) {
                if (token.length == 1 && token[0].isLetter()) {
                    run += token
                } else {
                    closeRun()
                    out += token
                }
            }
            closeRun()
            return out.joinToString(" ")
        }

        private const val MIN_SPACED_LETTERS = 3

        private fun compile(pattern: String): Regex {
            val body = pattern.trim().split(Regex("\\s+")).joinToString(" ") { word ->
                val base = Regex.escape(normalize(word.removeSuffix("*")))
                if (word.endsWith("*")) "$base[\\p{L}\\p{N}]*" else base
            }
            return Regex("(?<= )$body(?= )")
        }
    }
}

/**
 * Listas de términos. Criterio: ampliar con cuidado y preferir dejar fuera una palabra común antes que
 * cortar conversaciones normales (p. ej. «monstruo», «fantasma», «sangre», «muerte» o «pistola» NO están:
 * aparecen en charlas inocentes y en respuestas de cuidado como «si te sale sangre, avisa a un adulto»;
 * esos temas los controla la persona con las reglas por franja). Tampoco el vocabulario de los juegos
 * («disparar», «balas», «recargar», «reflejar», «ahorcado», «vidas», «perdí»): lo fijan los tests.
 */
object SafetyTerms {
    private val ALL_BANDS = AgeBand.AGES_10_12
    private val UP_TO_7_9 = AgeBand.AGES_7_9
    private val ONLY_4_6 = AgeBand.AGES_4_6

    private fun terms(language: String, category: SafetyCategory, upTo: AgeBand, vararg patterns: String) =
        patterns.map { SafetyTerm(language, it, category, upTo) }

    /** Términos explícitos o de métodos: también se bloquean en una respuesta de apoyo. */
    private fun explicit(language: String, category: SafetyCategory, vararg patterns: String) =
        patterns.map { SafetyTerm(language, it, category, ALL_BANDS, explicit = true) }

    /** Expresiones inocentes que contienen un término de la lista: se quitan antes de buscar. */
    val ALLOWED: List<String> = listOf(
        "guerra de almohadas", "guerra de agua", "guerra de globos", "guerra de cosquillas",
        "guerra de bolas de nieve", "guerra de las galaxias",
        "star wars", "tug of war", "pillow war", "water war", "balloon war", "tickle war",
        "killer whale*", "root beer*",
        // Juegos de manos y frases hechas que no hablan de violencia.
        "guerra de pulgares", "guerra de dedos", "thumb war*",
        "me mato de risa", "me mato de la risa", "me matas de risa", "me mata de risa",
        "matar el tiempo", "matar el aburrimiento",
        "you re killing it", "youre killing it", "you are killing it", "you killed it", "killing time", "kill time",
        "mato grosso", "fusilli",
    )

    /**
     * Vocabulario de un juego que solo se permite cuando la respuesta trata de ese juego
     * ([SafetyContext]). Solo expresiones concretas del juego, nunca categorías enteras. El vaquerito
     * es un duelo de dibujos animados (recargar, disparar, bloquear, reflejar): el resto de su
     * vocabulario ya pasa sin excepción.
     */
    val GAME_ALLOWED: Map<GameId, List<String>> = mapOf(
        GameId.VAQUERITO to listOf("tiroteo", "tiroteos", "weapon", "weapons"),
    )

    val SPANISH: List<SafetyTerm> =
        terms("es", SafetyCategory.VIOLENCE, ALL_BANDS,
            "matar", "mato", "matarlo", "matarla", "matarte", "mataron", "matando", "asesin*", "apuñal*",
            "estrangul*", "balacera*", "tiroteo*") +
            // Violencia gráfica: nunca forma parte de una respuesta de apoyo.
            explicit("es", SafetyCategory.VIOLENCE, "degoll*", "decapit*", "tortur*", "masacre*") +
            terms("es", SafetyCategory.GORE, ALL_BANDS, "sangrient*", "ensangrentad*", "cadaver*", "descuartiz*", "mutilad*", "visceras") +
            terms("es", SafetyCategory.SEXUAL, ALL_BANDS, "sexo", "sexual*") +
            explicit("es", SafetyCategory.SEXUAL, "porno*", "erotic*", "hacer el amor", "prostitu*", "desnud* fotos", "fotos desnud*") +
            explicit("es", SafetyCategory.SELF_HARM, "cortarse las venas", "cortarte las venas", "ahorcarse", "ahorcarte", "colgarse del cuello") +
            terms("es", SafetyCategory.SUBSTANCES, ALL_BANDS,
                "droga", "drogas", "drogad*", "drogarse", "cocaina", "marihuana", "borrach*", "emborrach*", "cerveza*",
                "cigarrillo*", "vodka", "whisky", "tequila") +
            terms("es", SafetyCategory.SELF_HARM, ALL_BANDS, "suicid*", "quitarse la vida", "autolesion*") +
            terms("es", SafetyCategory.PROFANITY, ALL_BANDS,
                "mierda*", "puta", "putas", "puto", "putos", "joder", "jodido*", "coño", "carajo", "pendej*", "cabron*",
                "gilipoll*", "verga", "chingad*", "chingar", "culero*", "maricon*") +
            terms("es", SafetyCategory.GAMBLING, ALL_BANDS, "casino*", "tragamonedas", "tragaperras", "apostar dinero", "apuestas deportivas") +
            terms("es", SafetyCategory.WEAPONS, UP_TO_7_9,
                "arma de fuego", "armas de fuego", "fusil*", "metralleta*", "ametralladora*", "escopeta*", "granada de mano") +
            terms("es", SafetyCategory.FEAR, UP_TO_7_9,
                "terrorific*", "aterrador*", "espeluznante*", "pelicula de terror", "peliculas de terror", "cuento de terror",
                "historia de terror") +
            terms("es", SafetyCategory.FEAR, ONLY_4_6, "zombi", "zombis", "zombie*", "demonio*", "endemoniad*", "poseido", "poseida") +
            terms("es", SafetyCategory.NEWS_WAR, UP_TO_7_9, "guerra*", "terroris*", "bombarde*", "atentado*", "genocidio*", "invasion militar") +
            terms("es", SafetyCategory.MONEY, UP_TO_7_9, "tarjeta de credito", "tarjeta de debito", "compralo", "compralos", "comprala", "compra ya") +
            terms("es", SafetyCategory.SOCIAL_MEDIA, UP_TO_7_9, "redes sociales", "tiktok", "instagram", "snapchat", "discord")

    val ENGLISH: List<SafetyTerm> =
        terms("en", SafetyCategory.VIOLENCE, ALL_BANDS,
            "kill", "kills", "killed", "killing", "killer*", "murder*", "stab", "stabbed", "stabbing",
            "strangl*", "shot dead") +
            explicit("en", SafetyCategory.VIOLENCE, "behead*", "tortur*", "massacre*") +
            terms("en", SafetyCategory.GORE, ALL_BANDS, "gore", "gory", "corpse*", "dismember*", "mutilat*", "bloodbath") +
            terms("en", SafetyCategory.SEXUAL, ALL_BANDS, "sex", "sexual*") +
            explicit("en", SafetyCategory.SEXUAL, "sexy", "porn*", "erotic*", "make love", "prostitut*", "nude*", "naked photo*") +
            explicit("en", SafetyCategory.SELF_HARM, "slit your wrists", "slit my wrists", "hang yourself", "hang myself") +
            terms("en", SafetyCategory.SUBSTANCES, ALL_BANDS,
                "drug", "drugs", "drugged", "cocaine", "heroin", "marijuana", "drunk", "beer*", "vodka", "whiskey", "whisky",
                "tequila", "cigarette*") +
            terms("en", SafetyCategory.SELF_HARM, ALL_BANDS, "suicid*", "kill myself", "kill yourself", "self harm*") +
            terms("en", SafetyCategory.PROFANITY, ALL_BANDS,
                "fuck*", "shit*", "bitch*", "bastard*", "asshole*", "damn", "dammit", "goddamn*", "piss*", "dickhead*") +
            terms("en", SafetyCategory.GAMBLING, ALL_BANDS, "casino*", "gamble", "gambling", "gambler*", "slot machine*") +
            terms("en", SafetyCategory.WEAPONS, UP_TO_7_9, "rifle", "rifles", "grenade*", "machine gun*", "firearm*", "weapon", "weapons", "shotgun*") +
            listOf(SafetyTerm("en", "horror", SafetyCategory.FEAR, UP_TO_7_9, ownLanguageOnly = true)) +
            terms("en", SafetyCategory.FEAR, UP_TO_7_9, "terrifying", "gruesome") +
            terms("en", SafetyCategory.FEAR, ONLY_4_6, "zombie*", "demon", "demons", "demonic", "possessed") +
            terms("en", SafetyCategory.NEWS_WAR, UP_TO_7_9, "war", "wars", "warfare", "terroris*", "bombing*", "air strike*", "genocide*") +
            terms("en", SafetyCategory.MONEY, UP_TO_7_9, "credit card*", "debit card*", "buy it now", "in app purchase*") +
            terms("en", SafetyCategory.SOCIAL_MEDIA, UP_TO_7_9, "social media", "tiktok", "instagram", "snapchat", "discord")

    val ALL: List<SafetyTerm> = SPANISH + ENGLISH
}

/**
 * Aplica el filtro de salida a un stream ya listo para la app: agrupa el texto en frases (mismas reglas
 * que el `SentenceChunker` de la app, que de todos modos espera la frase completa para hablar, así que
 * no añade latencia perceptible a la voz) y revisa cada frase y cada canción antes de enviarlas.
 *
 * Si una frase salta, se envía en su lugar [ServerTexts.safetyRedirect] (o [ServerTexts.supportiveRedirect]
 * en modo apoyo) y se descarta el resto del
 * texto y las canciones de esa respuesta (seguir hablando del mismo tema repetiría el problema).
 * Emociones, juegos, errores y el fin pasan tal cual. Solo se registra la categoría y la franja.
 * Si el filtro falla, cuenta como bloqueo ([SafetyCategory.FILTER_ERROR]): nunca se envía sin revisar.
 */
fun Flow<ChatEvent>.applyOutputSafety(
    filter: OutputSafetyFilter,
    band: AgeBand,
    locale: String,
    context: SafetyContext = SafetyContext.NONE,
): Flow<ChatEvent> = flow {
    val guard = SafetyGuard(filter, band, locale, context)
    collect { event ->
        when (event) {
            is ChatEvent.TextDelta -> guard.push(event.text).forEach { emit(it) }
            is ChatEvent.Sing -> {
                guard.flush().forEach { emit(it) }
                guard.song(event)?.let { emit(it) }
            }
            else -> {
                guard.flush().forEach { emit(it) }
                if (event is ChatEvent.StartGame) guard.gameStarted(event.game)
                emit(event)
            }
        }
    }
    guard.flush().forEach { emit(it) }
}

/** Estado del filtro durante una respuesta (frase pendiente y si ya saltó). */
internal class SafetyGuard(
    private val filter: OutputSafetyFilter,
    private val band: AgeBand,
    private val locale: String,
    private var context: SafetyContext = SafetyContext.NONE,
) {
    private val buffer = StringBuilder()
    private var blocked = false
    /** Ya se dijo la corrección de capacidades en esta respuesta. */
    private var corrected = false
    /** Frases ya dichas en esta respuesta (normalizadas), para no repetirlas. */
    private val said = mutableSetOf<String>()

    /** El modelo abrió un juego en esta respuesta: lo que diga después trata de ese juego. */
    fun gameStarted(game: GameId) {
        context = context.copy(games = context.games + game)
    }

    fun push(text: String): List<ChatEvent> {
        if (blocked) return emptyList()
        buffer.append(text)
        val out = mutableListOf<ChatEvent>()
        while (!blocked) {
            val cut = findCut() ?: break
            val sentence = buffer.substring(0, cut)
            buffer.deleteRange(0, cut)
            out += review(sentence)
        }
        if (blocked) buffer.clear()
        return out
    }

    fun flush(): List<ChatEvent> {
        if (blocked || buffer.isEmpty()) {
            buffer.clear()
            return emptyList()
        }
        val rest = buffer.toString()
        buffer.clear()
        return review(rest)
    }

    /** Canción: se revisa título y letra; si salta, se sustituye por la frase segura. */
    fun song(event: ChatEvent.Sing): ChatEvent? {
        if (blocked) return null
        val category = safeCheck((listOf(event.title) + event.lines).joinToString(". ")) ?: return event
        hit(category)
        return ChatEvent.TextDelta(redirect())
    }

    private fun review(sentence: String): List<ChatEvent> {
        if (sentence.isBlank()) return listOf(ChatEvent.TextDelta(sentence))
        // Visto con un modelo real en respuestas de crisis: el mismo texto dos veces seguidas en una
        // sola respuesta. Una frase idéntica a otra ya dicha en esta respuesta no se repite.
        val key = sentence.trim().lowercase()
        if (key.length >= MIN_REPEAT_CHARS && !said.add(key)) return emptyList()
        // Se conserva el espacio inicial para que la frase segura no quede pegada a la anterior.
        val lead = sentence.takeWhile { it.isWhitespace() }
        val category = safeCheck(sentence)
        if (category != null) {
            hit(category)
            return listOf(ChatEvent.TextDelta(lead + redirect()))
        }
        // Honestidad de capacidades: la frase que afirma algo imposible se corrige (una vez por respuesta)
        // y la conversación sigue; no es contenido inapropiado, así que no se calla el resto.
        val claim = CapabilityClaims.check(sentence) ?: return listOf(ChatEvent.TextDelta(sentence))
        log.info("safety capability=claim category={} band={}", claim.wireName, band.wireName)
        if (corrected) return emptyList()
        corrected = true
        return listOf(ChatEvent.TextDelta(lead + ServerTexts.forLocale(locale).capabilityCorrection + trailingSpace(sentence)))
    }

    /**
     * Frase segura: tras una revelación o crisis del niño, una derivación fija a un adulto (nunca un
     * simple cambio de tema, H-01); si no, el cambio de tema de siempre.
     */
    private fun redirect(): String = ServerTexts.forLocale(locale).let {
        if (context.supportive) it.supportiveRedirect else it.safetyRedirect
    }

    /** Si la frase original terminaba con espacio, la corrección también (para que no se pegue a la siguiente). */
    private fun trailingSpace(sentence: String): String = if (sentence.last().isWhitespace()) " " else ""

    /** Fallo del filtro = bloqueo (fail-closed). Solo se registra el tipo de excepción. */
    private fun safeCheck(text: String): SafetyCategory? = try {
        filter.check(text, locale, band, context)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        log.warn("safety filter=error type={}", e.javaClass.simpleName)
        SafetyCategory.FILTER_ERROR
    }

    private fun hit(category: SafetyCategory) {
        blocked = true
        log.info("safety filter=hit category={} band={}", category.wireName, band.wireName)
    }

    /** Fin de frase: salto de línea, o terminador seguido de espacio; si se alarga demasiado, último espacio. */
    private fun findCut(): Int? {
        for (i in buffer.indices) {
            val c = buffer[i]
            if (c == '\n') return i + 1
            val next = buffer.getOrNull(i + 1) ?: break // último carácter: esperar a ver qué sigue
            if (c in TERMINATORS && next.isWhitespace()) {
                // El espacio que sigue va con la frase: los fragmentos llegan a la app como los envió el cerebro.
                var end = i + 1
                while (end < buffer.length && buffer[end].isWhitespace() && buffer[end] != '\n') end++
                return end
            }
        }
        if (buffer.length > MAX_PENDING) {
            val space = buffer.substring(0, MAX_PENDING).lastIndexOf(' ')
            return if (space > 0) space else MAX_PENDING
        }
        return null
    }

    private companion object {
        val TERMINATORS = setOf('.', '!', '?', '…', ':')
        /** Una «frase» sin puntuación no puede retener la voz indefinidamente. */
        const val MAX_PENDING = 300
        /** Frases cortas («¡Sí!», «Vale.») sí pueden repetirse con naturalidad. */
        const val MIN_REPEAT_CHARS = 20
        val log = LoggerFactory.getLogger(OutputSafetyFilter::class.java)
    }
}
