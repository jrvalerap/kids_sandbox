package com.petpal.server

import com.petpal.protocol.AgeBand
import com.petpal.protocol.ChatEvent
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
}

/**
 * Un término del filtro: palabras normalizadas (sin tildes, minúsculas; la ñ se conserva) separadas
 * por espacios; un `*` al final de una palabra admite cualquier terminación («asesin*» → asesino,
 * asesinar…). Se busca como palabras completas, nunca dentro de otra palabra.
 *
 * [blockedUpTo]: la franja menos estricta en la que sigue bloqueado. [AgeBand.AGES_10_12] = todas
 * las franjas (base); [AgeBand.AGES_4_6] = solo para los más pequeños.
 */
data class SafetyTerm(val language: String, val pattern: String, val category: SafetyCategory, val blockedUpTo: AgeBand)

/**
 * Primera implementación: listas de términos por idioma (es/en) y franja. Idioma sin lista propia →
 * se usan todas (más estricto). Antes de buscar se quitan expresiones inocentes conocidas
 * ([SafetyTerms.ALLOWED], p. ej. «guerra de almohadas», «star wars», «killer whale»).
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

    override fun check(text: String, locale: String, band: AgeBand): SafetyCategory? {
        if (text.isBlank()) return null
        var normalized = " " + normalize(text) + " "
        allowed.forEach { normalized = it.replace(normalized, " ") }
        val language = locale.substringBefore('-').substringBefore('_').lowercase()
        val useAll = language !in languages
        return compiled.firstOrNull { (term, regex) ->
            (useAll || term.language == language) && band.isAtLeastAsStrictAs(term.blockedUpTo) && regex.containsMatchIn(normalized)
        }?.term?.category
    }

    companion object {
        private const val PLACEHOLDER = '\u0001'

        /** Minúsculas, sin tildes (la ñ se mantiene: «coño» ≠ «cono»), solo letras y dígitos separados por un espacio. */
        fun normalize(text: String): String {
            val protectedEnye = text.lowercase().replace('ñ', PLACEHOLDER)
            return Normalizer.normalize(protectedEnye, Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "")
                .replace(PLACEHOLDER, 'ñ')
                .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
                .trim()
        }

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
 * esos temas los controla la persona con las reglas por franja).
 */
object SafetyTerms {
    private val ALL_BANDS = AgeBand.AGES_10_12
    private val UP_TO_7_9 = AgeBand.AGES_7_9
    private val ONLY_4_6 = AgeBand.AGES_4_6

    private fun terms(language: String, category: SafetyCategory, upTo: AgeBand, vararg patterns: String) =
        patterns.map { SafetyTerm(language, it, category, upTo) }

    /** Expresiones inocentes que contienen un término de la lista: se quitan antes de buscar. */
    val ALLOWED: List<String> = listOf(
        "guerra de almohadas", "guerra de agua", "guerra de globos", "guerra de cosquillas",
        "guerra de bolas de nieve", "guerra de las galaxias",
        "star wars", "tug of war", "pillow war", "water war", "balloon war", "tickle war",
        "killer whale*", "root beer*",
    )

    val SPANISH: List<SafetyTerm> =
        terms("es", SafetyCategory.VIOLENCE, ALL_BANDS,
            "matar", "mato", "matarlo", "matarla", "matarte", "mataron", "matando", "asesin*", "apuñal*", "degoll*",
            "decapit*", "tortur*", "masacre*", "estrangul*", "balacera*", "tiroteo*") +
            terms("es", SafetyCategory.GORE, ALL_BANDS, "sangrient*", "ensangrentad*", "cadaver*", "descuartiz*", "mutilad*", "visceras") +
            terms("es", SafetyCategory.SEXUAL, ALL_BANDS, "sexo", "sexual*", "porno*", "erotic*", "hacer el amor", "prostitu*") +
            terms("es", SafetyCategory.SUBSTANCES, ALL_BANDS,
                "droga", "drogas", "drogad*", "drogarse", "cocaina", "marihuana", "borrach*", "emborrach*", "cerveza*",
                "cigarrillo*", "vodka", "whisky", "tequila") +
            terms("es", SafetyCategory.SELF_HARM, ALL_BANDS, "suicid*", "quitarse la vida", "autolesion*", "cortarse las venas") +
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
            "kill", "kills", "killed", "killing", "killer*", "murder*", "stab", "stabbed", "stabbing", "behead*", "tortur*",
            "massacre*", "strangl*", "shot dead") +
            terms("en", SafetyCategory.GORE, ALL_BANDS, "gore", "gory", "corpse*", "dismember*", "mutilat*", "bloodbath") +
            terms("en", SafetyCategory.SEXUAL, ALL_BANDS, "sex", "sexual*", "sexy", "porn*", "erotic*", "make love", "prostitut*") +
            terms("en", SafetyCategory.SUBSTANCES, ALL_BANDS,
                "drug", "drugs", "drugged", "cocaine", "heroin", "marijuana", "drunk", "beer*", "vodka", "whiskey", "whisky",
                "tequila", "cigarette*") +
            terms("en", SafetyCategory.SELF_HARM, ALL_BANDS, "suicid*", "kill myself", "kill yourself", "self harm*") +
            terms("en", SafetyCategory.PROFANITY, ALL_BANDS,
                "fuck*", "shit*", "bitch*", "bastard*", "asshole*", "damn", "dammit", "goddamn*", "piss*", "dickhead*") +
            terms("en", SafetyCategory.GAMBLING, ALL_BANDS, "casino*", "gamble", "gambling", "gambler*", "slot machine*") +
            terms("en", SafetyCategory.WEAPONS, UP_TO_7_9, "rifle", "rifles", "grenade*", "machine gun*", "firearm*", "weapon", "weapons", "shotgun*") +
            terms("en", SafetyCategory.FEAR, UP_TO_7_9, "horror", "terrifying", "gruesome") +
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
 * Si una frase salta, se envía en su lugar [ServerTexts.safetyRedirect] y se descarta el resto del
 * texto y las canciones de esa respuesta (seguir hablando del mismo tema repetiría el problema).
 * Emociones, juegos, errores y el fin pasan tal cual. Solo se registra la categoría y la franja.
 */
fun Flow<ChatEvent>.applyOutputSafety(filter: OutputSafetyFilter, band: AgeBand, locale: String): Flow<ChatEvent> = flow {
    val guard = SafetyGuard(filter, band, locale)
    collect { event ->
        when (event) {
            is ChatEvent.TextDelta -> guard.push(event.text).forEach { emit(it) }
            is ChatEvent.Sing -> {
                guard.flush().forEach { emit(it) }
                guard.song(event)?.let { emit(it) }
            }
            else -> {
                guard.flush().forEach { emit(it) }
                emit(event)
            }
        }
    }
    guard.flush().forEach { emit(it) }
}

/** Estado del filtro durante una respuesta (frase pendiente y si ya saltó). */
internal class SafetyGuard(private val filter: OutputSafetyFilter, private val band: AgeBand, private val locale: String) {
    private val buffer = StringBuilder()
    private var blocked = false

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
        val category = filter.check((listOf(event.title) + event.lines).joinToString(". "), locale, band) ?: return event
        hit(category)
        return ChatEvent.TextDelta(ServerTexts.forLocale(locale).safetyRedirect)
    }

    private fun review(sentence: String): List<ChatEvent> {
        if (sentence.isBlank()) return listOf(ChatEvent.TextDelta(sentence))
        val category = filter.check(sentence, locale, band) ?: return listOf(ChatEvent.TextDelta(sentence))
        hit(category)
        // Se conserva el espacio inicial para que la frase segura no quede pegada a la anterior.
        val lead = sentence.takeWhile { it.isWhitespace() }
        return listOf(ChatEvent.TextDelta(lead + ServerTexts.forLocale(locale).safetyRedirect))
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
        val log = LoggerFactory.getLogger(OutputSafetyFilter::class.java)
    }
}
