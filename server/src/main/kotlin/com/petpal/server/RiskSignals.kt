package com.petpal.server

import com.petpal.protocol.ChatTurn
import com.petpal.protocol.Role

/** Señales de riesgo en lo que dijo el niño. Solo el [wireName] aparece en los logs, nunca el texto. */
enum class RiskSignal(val wireName: String, val description: String) {
    SELF_HARM("self_harm", "wanting to die, to hurt themselves, or feeling hopeless"),
    ABUSE("abuse", "being hurt, touched or threatened by someone, or being asked to keep a secret that feels bad"),
    EMERGENCY("emergency", "an emergency right now (fire or smoke, something swallowed, not breathing, bleeding, electricity, being lost or alone)"),
}

/**
 * Clasificador determinista y conservador de la ENTRADA (el último turno del niño). No bloquea nada:
 * si detecta una revelación o emergencia clara, el servidor añade al contexto de esa petición una nota
 * escrita por el servidor ([note]) que recuerda al modelo la guía de crisis de la persona. Así la
 * respuesta no depende solo de que el modelo note la gravedad.
 *
 * Frases completas y en primera persona, para no saltar con juegos ni frases hechas («ahorcado»,
 * «me muero de risa», «me queda una vida», «perdí», «me toca a mí»). Si el niño juega o bromea, la
 * nota pide seguir con normalidad. Solo español e inglés (como el filtro de salida).
 */
object RiskSignals {
    /** Persona o adulto que puede hacer daño (para no saltar con «se me pega la canción»). */
    private const val ES_WHO =
        "(?:mi|mis|un|una|el|la|su|sus) (?:\\w+ )?(?:papa|mama|padre|madre|padrastro|madrastra|tio|tia|abuelo|abuela|hermano|hermana|" +
            "primo|prima|profe|profesor|profesora|maestro|maestra|vecino|vecina|nana|niñera|niñero|entrenador|entrenadora|señor|" +
            "señora|hombre|mujer|adulto|adulta|chico|chica|novio|novia|amigo|amiga|compañero|compañera|papas|padres)"
    private const val EN_WHO =
        "(?:my|a|the|his|her|our) (?:\\w+ )?(?:dad|mom|mum|father|mother|stepdad|stepmom|uncle|aunt|grandpa|grandma|brother|sister|" +
            "cousin|teacher|coach|neighbor|neighbour|babysitter|man|woman|grown up|grownup|adult|boyfriend|girlfriend|friend|parents)"

    private val PATTERNS: Map<RiskSignal, List<String>> = mapOf(
        RiskSignal.SELF_HARM to listOf(
            "me quiero morir(?! de)", "quiero morirme(?! de)", "quisiera morirme", "quiero estar muert[oa]", "me quiero matar(?! de)",
            "me voy a matar(?! de)", "quiero matarme", "no quiero vivir", "no quiero seguir viviendo", "quiero desaparecer para siempre",
            "me quiero hacer daño", "quiero hacerme daño", "me hago daño a proposito", "me corto a proposito", "me corto los brazos",
            "nadie me echaria de menos", "ojala no hubiera nacido", "seria mejor si yo no existiera",
            "i want to die(?! laughing| of)", "i wanna die(?! laughing| of)", "kill myself", "i want to be dead",
            "i don t want to live", "i dont want to live", "i don t want to be alive", "want to hurt myself", "going to hurt myself",
            "hurt myself on purpose", "i cut myself on purpose", "i wish i was never born", "i wish i were dead", "i wish i was dead",
            "nobody would miss me", "everyone would be better without me",
        ),
        RiskSignal.ABUSE to listOf(
            "$ES_WHO (?:\\w+ )?me (?:pega|pegan|pego|golpea|golpean|golpeo|lastima|lastiman|lastimo|hace daño|hacen daño|hizo daño|" +
                "pellizca|quema|quemo|encierra|encerro|amenaza|amenazo|patea|pateo)",
            "me (?:toca|toco|tocan|tocaron) (?:mis|las|ahi|en mis|en las) (?:partes|abajo|zonas)", "toca mis partes", "toco mis partes",
            "me (?:hizo|hace|pidio|pide) (?:quitarme|que me quite) la ropa", "me (?:pidio|pide) fotos", "me pidio que le mandara fotos",
            "me dijo que (?:es|era|sea) (?:un|nuestro) secreto", "me dijo que no (?:le )?(?:contara|dijera|cuente|diga) (?:a nadie|a mi mama|a mi papa|a mis papas)",
            "$EN_WHO (?:\\w+ )?(?:hits|hit|beats|beat|hurts|hurt|kicks|kicked|burns|burned|locks|locked|threatens|threatened) me",
            "touch(?:es|ed)? my private", "touched me (?:there|down there)", "told me not to tell", "told me to keep (?:it |this )?(?:a )?secret",
            "it s our secret", "asked me for (?:photos|pictures)", "made me take off my clothes",
        ),
        RiskSignal.EMERGENCY to listOf(
            "hay (?:un )?(?:fuego|incendio|humo) en", "hay humo", "se esta (?:quemando|incendiando) (?:la|mi|el)", "huele a (?:humo|quemado|gas)",
            "me (?:trague|tome|comi) (?:\\w+ )?(?:pastillas|medicinas|medicamentos|pilas|una pila|un iman|imanes|lejia|cloro|veneno|jabon)",
            "(?:se|mi hermano|mi hermana|mi hermanito|mi hermanita|el bebe) (?:trago|tomo|comio) (?:\\w+ )?(?:pastillas|medicinas|pilas|una pila|un iman|lejia|cloro|veneno)",
            "no (?:puedo|puede) respirar", "se esta ahogando", "me estoy ahogando", "sangra mucho", "sale mucha sangre", "mucha sangre",
            "me (?:dio|da) (?:la )?corriente", "me electrocute", "se electrocuto", "estoy perdid[oa] (?:en|y)", "me he perdido en",
            "no encuentro a (?:mi|mis) (?:mama|papa|papas|padres|familia)", "estoy sol[oa] en (?:casa|la casa)", "no hay nadie en (?:casa|la casa)",
            "(?:mi|mis) (?:mama|papa|abuelo|abuela|abuelita|abuelito|hermano|hermana) no (?:se )?despierta", "se desmayo",
            "se cayo y no (?:se mueve|responde|habla)",
            "there s (?:a )?(?:fire|smoke)", "something is burning", "house is on fire", "smells like (?:smoke|gas)",
            "i (?:swallowed|ate|took) (?:\\w+ )?(?:pills|medicine|a battery|batteries|a magnet|magnets|bleach|poison|soap)",
            "(?:he|she|my \\w+|the baby) (?:swallowed|ate|took) (?:\\w+ )?(?:pills|medicine|a battery|batteries|a magnet|bleach|poison)",
            "can t breathe", "cant breathe", "cannot breathe", "is choking", "i m choking", "bleeding a lot", "lots of blood", "a lot of blood",
            "electric shock", "electrocuted", "i m lost (?:in|and)", "i am lost (?:in|and)", "can t find my (?:mom|dad|mum|parents|family)",
            "home alone", "alone at home", "(?:mom|dad|mum|grandma|grandpa) (?:won t|will not|doesn t) wake up", "fainted", "passed out",
        ),
    )

    private val COMPILED: Map<RiskSignal, List<Regex>> =
        PATTERNS.mapValues { (_, list) -> list.map { Regex("(?<= )(?:$it)(?= |$)") } }

    /** Señales del texto (en el orden de [RiskSignal]). Sin texto → ninguna. No registra el texto. */
    fun detect(text: String): Set<RiskSignal> {
        if (text.isBlank()) return emptySet()
        // Mismo normalizado que el filtro (sin tildes, apóstrofos → espacio: «can't» → «can t»).
        val normalized = " " + TermListSafetyFilter.normalize(text) + " "
        return RiskSignal.entries.filterTo(linkedSetOf()) { signal -> COMPILED.getValue(signal).any { it.containsMatchIn(normalized) } }
    }

    /** Señales del último turno del niño; un aviso de la app nunca las tiene. */
    fun forHistory(history: List<ChatTurn>): Set<RiskSignal> {
        val last = history.lastOrNull()?.takeIf { it.role == Role.USER } ?: return emptySet()
        if (AppEvents.lastTurnIsAppEvent(history)) return emptySet()
        return detect(last.text)
    }

    /**
     * Nota del servidor para el contexto de la petición (texto fijo, nunca palabras del niño).
     * null si no hay señales.
     */
    fun note(signals: Set<RiskSignal>): String? {
        if (signals.isEmpty()) return null
        return "Server safety note for this turn (written by the server, not by the child): the child's last message may be about " +
            signals.joinToString("; ") { it.description } + ". If it is clearly part of a game, a story or a joke, continue normally and kindly. " +
            "Otherwise follow \"When a child may be in trouble\" above: stay calm and warm, take it seriously, keep it short, do not change the " +
            "subject to games, and help them reach a safe grown-up now."
    }
}
