package com.petpal.server

/** Textos que el servidor puede decir en voz alta (vía ChatEvent), por idioma. */
data class ServerTexts(
    val refusalRedirect: String,
    val upstreamRateLimited: String,
    val upstreamError: String,
    val networkError: String,
    val internalError: String,
    /** Respaldo si, tras un aviso de fin de partida, el cerebro no dijo nada. */
    val afterGame: String,
    /** Sustituye una frase que el filtro de salida bloqueó (PC-09, [OutputSafetyFilter]). */
    val safetyRedirect: String,
    /**
     * Sustituye una frase en la que la mascota afirma algo que no puede hacer (llamar, ver, avisar,
     * comprar; [CapabilityClaims]). No inventa números de emergencia.
     */
    val capabilityCorrection: String,
    /**
     * Sustituye una frase bloqueada cuando el niño acaba de contar algo serio ([SafetyContext.supportive]):
     * nunca un simple cambio de tema (H-01). No inventa números de emergencia.
     */
    val supportiveRedirect: String,
) {
    companion object {
        const val FALLBACK_LANGUAGE = "en"

        /** Añadir un idioma = una entrada más en esta tabla. */
        private val TABLE: Map<String, ServerTexts> = mapOf(
            "en" to ServerTexts(
                refusalRedirect = "Let's talk about something else. Want to play a game?",
                upstreamRateLimited = "I'm a little tired. Can you tell me again in a moment?",
                upstreamError = "Oops, my thoughts got tangled. Shall we try again?",
                networkError = "I couldn't hear you well, the connection seems to be gone. Shall we try again?",
                internalError = "Oops, something went wrong. Shall we try again?",
                afterGame = "That was fun! Do you want to play something or talk for a while?",
                safetyRedirect = "Let's talk about something else. What would you like to do?",
                capabilityCorrection = "I'm a virtual pet, so I can't see you, call or message anyone. " +
                    "If you need help, tell a grown-up you trust right now.",
                supportiveRedirect = "This is important: please tell a grown-up you trust right now. " +
                    "If you are in danger, a grown-up can call your local emergency number.",
            ),
            "es" to ServerTexts(
                refusalRedirect = "Mejor hablemos de otra cosa. ¿Jugamos a algo?",
                upstreamRateLimited = "Estoy un poquito cansado. ¿Me lo repites en un momento?",
                upstreamError = "Uy, se me enredaron las ideas. ¿Lo intentamos otra vez?",
                networkError = "No te escuché bien, parece que se fue la conexión. ¿Probamos de nuevo?",
                internalError = "Uy, algo salió mal. ¿Lo intentamos otra vez?",
                afterGame = "¡Qué divertido! ¿Quieres jugar a algo o charlamos un rato?",
                safetyRedirect = "Mejor hablemos de otra cosa. ¿Qué te gustaría hacer?",
                capabilityCorrection = "Soy una mascota virtual: no puedo verte, ni llamar ni escribir a nadie. " +
                    "Si necesitas ayuda, avisa ahora a un adulto de confianza.",
                supportiveRedirect = "Esto es importante: cuéntaselo ahora mismo a un adulto de confianza. " +
                    "Si estás en peligro, un adulto puede llamar al número de emergencias.",
            ),
        )

        /** Usa el subtag de idioma del BCP-47 ("es-ES" -> "es"); idioma desconocido -> inglés. */
        fun forLocale(locale: String?): ServerTexts {
            val language = locale?.substringBefore('-')?.substringBefore('_')?.lowercase()
            return TABLE[language] ?: TABLE.getValue(FALLBACK_LANGUAGE)
        }
    }
}
