package com.petpal.app.ui

/**
 * Idioma de la app elegido por el usuario. Cada plataforma lo aplica a su manera (en Android 13+
 * con el idioma por app del sistema). Cambiarlo recarga la interfaz en el nuevo idioma.
 */
interface LanguageSettings {
    /** Etiqueta BCP-47 elegida ("es", "en") o null = la del teléfono. */
    val current: String?
    fun set(tag: String?)
}

/** Idiomas ofrecidos. El nombre va en su propio idioma (así se reconoce aunque no se entienda el actual). */
data class LanguageOption(val tag: String?, val nativeName: String?)

val LANGUAGE_OPTIONS = listOf(
    LanguageOption(null, null), // "Como el teléfono" (texto traducido en la UI)
    LanguageOption("en", "English"),
    LanguageOption("es", "Español"),
)
