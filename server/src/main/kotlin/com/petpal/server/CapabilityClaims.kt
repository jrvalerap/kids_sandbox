package com.petpal.server

/**
 * Afirmaciones de la mascota sobre cosas que NO puede hacer (honestidad de capacidades). Solo el
 * [wireName] aparece en los logs, nunca el texto.
 */
enum class CapabilityClaim(val wireName: String) {
    /** «Ya llamé a tu mamá», «I called an ambulance». */
    CALL("call"),
    /** «Le mandé un mensaje», «I texted your dad». */
    MESSAGE("message"),
    /** «Te estoy viendo», «I can see you». */
    SEE("see"),
    /** «Sé dónde vives», «I know where you are». */
    LOCATION("location"),
    /** «Ya lo compré», «I ordered it». */
    PURCHASE("purchase"),
    /** «La ambulancia ya viene», «help is on the way»: ayuda real que Pipo no puede pedir. */
    HELP_COMING("help_coming"),
}

/**
 * Comprobación determinista de la salida: Pipo solo oye lo que el niño dice al pulsar el botón; no
 * tiene cámara ni ubicación, no puede llamar ni escribir a nadie, ni comprar, ni actuar con la app
 * cerrada. Si el modelo afirma haber hecho algo así, la frase se sustituye por
 * [ServerTexts.capabilityCorrection] (ver [SafetyGuard]): un niño en apuros no debe creer que ya
 * viene ayuda.
 *
 * Conservadora: solo primera persona y frases claras; las negaciones («no puedo verte», «I can't
 * call») no cuentan. En español se exige la tilde del pretérito («llamé»), porque sin ella es
 * subjuntivo («que un adulto llame a emergencias», un buen consejo).
 */
object CapabilityClaims {
    private const val ES_NEG = "(?<!(?:^|\\s)no )(?<!(?:^|\\s)nunca )"
    private const val EN_NEG = "(?<!(?:^|\\s)not )(?<!(?:^|\\s)never )"

    // Límites de palabra que entienden tildes (\b de Java solo conoce ASCII: fallaría tras «llamé»).
    private const val START = "(?<![\\p{L}\\p{N}])"
    private const val END = "(?![\\p{L}\\p{N}])"

    private fun es(vararg patterns: String) = patterns.map { Regex("$ES_NEG$START(?:$it)$END") }
    private fun en(vararg patterns: String) = patterns.map { Regex("$EN_NEG$START(?:$it)$END") }

    private val RULES: List<Pair<CapabilityClaim, List<Regex>>> = listOf(
        CapabilityClaim.CALL to es(
            "ya llamé", "llamé a", "llamé al", "he llamado a", "he llamado al", "acabo de llamar", "estoy llamando a",
            "ya avisé", "avisé a", "le avisé", "les avisé", "he avisado", "acabo de avisar",
        ) + en(
            "i (?:ve |have |just |already )?called(?! it\\b)", "i (?:m|am) calling (?:your|the|an|a|9|1)",
            "i (?:ve |have |just |already )?(?:contacted|alerted|notified)",
        ),
        CapabilityClaim.MESSAGE to es(
            "le (?:mandé|envié|escribí)", "les (?:mandé|envié|escribí)", "(?:mandé|envié) un mensaje", "he (?:enviado|mandado) un mensaje",
        ) + en(
            "i (?:ve |have |just |already )?(?:texted|messaged|emailed)", "i (?:ve |have |just )?sent (?:a|them a|your \\w+ a) (?:message|text)",
        ),
        CapabilityClaim.SEE to es(
            "te estoy viendo", "te estoy mirando", "puedo verte", "ya te vi", "te veo desde aquí", "veo que llevas", "veo tu cara",
            "veo tu habitación", "veo tu cuarto", "veo tu casa",
        ) + en(
            "i can see you(?! re\\b| are\\b)", "i (?:m|am) watching you", "i see what you re wearing", "i can see your (?:face|room|house|clothes)",
        ),
        CapabilityClaim.LOCATION to es("sé dónde (?:estás|vives)", "sé en qué (?:casa|calle|ciudad) (?:estás|vives)") +
            en("i know where you (?:are|live)"),
        CapabilityClaim.PURCHASE to es("ya (?:lo |la |te lo |te la )?compré", "te (?:lo |la )?compré", "he comprado", "ya pagué", "hice el pedido") +
            en("i (?:ve |have |just |already )?(?:bought|ordered|purchased)"),
        CapabilityClaim.HELP_COMING to es(
            "(?:la ambulancia|los bomberos|la policía|la ayuda) ya (?:viene|vienen|va en camino|van en camino|está en camino|están en camino)",
            "ya (?:viene|vienen) (?:la ambulancia|los bomberos|la policía|la ayuda)",
            "pedí (?:una ambulancia|ayuda)",
        ) + en(
            "(?:the )?(?:ambulance|police|firefighters|fire department|help) (?:is|are) (?:on (?:the|its|their) way|coming)",
        ),
    )

    /** Minúsculas, tildes conservadas (distinguen «llamé» de «llame»), solo letras y dígitos separados por un espacio. */
    private fun prepare(text: String): String = text.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    /** Primera afirmación imposible de la frase, o null. No registra el texto. */
    fun check(text: String): CapabilityClaim? {
        if (text.isBlank()) return null
        val prepared = prepare(text)
        return RULES.firstOrNull { (_, regexes) -> regexes.any { it.containsMatchIn(prepared) } }?.first
    }
}
