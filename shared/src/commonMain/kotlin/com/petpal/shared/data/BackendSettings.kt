package com.petpal.shared.data

/** Dónde está el backend de PetPal y con qué token de app se llama (nunca una clave de IA). */
data class BackendEndpoint(val baseUrl: String, val appToken: String) {
    /**
     * Nunca muestra la URL ni el token (PC-03): el `toString` de una data class los imprimiría si
     * alguien registra el objeto en un log o lo mete en un mensaje de error.
     */
    override fun toString(): String = "BackendEndpoint(baseUrl=<oculta>, appToken=<oculto>)"

    companion object {
        private val URL = Regex("^https?://[^\\s/?#]+(/\\S*)?$")

        /** URL http(s) con host y sin espacios. */
        fun isValidUrl(url: String): Boolean = URL.matches(url.trim())

        /** Token de app: no vacío, sin espacios ni caracteres de control (va en una cabecera HTTP). */
        fun isValidToken(token: String): Boolean = token.isNotEmpty() && token.all { it in '!'..'~' }

        /** Limpia lo pegado (espacios y saltos de línea en los extremos, barra final de la URL). */
        fun cleaned(baseUrl: String, appToken: String) = BackendEndpoint(baseUrl.trim().trimEnd('/'), appToken.trim())
    }
}

/**
 * Puerto: servidor elegido en el dispositivo. Solo para desarrollo (p. ej. la URL de un túnel rápido,
 * que cambia en cada reinicio) sin recompilar la app. Sin valor guardado se usa [default], el de la compilación.
 */
interface BackendSettings {
    val default: BackendEndpoint
    val current: BackendEndpoint
    /** true si se está usando un servidor guardado en el dispositivo y no el de la compilación. */
    val isCustom: Boolean
    fun save(endpoint: BackendEndpoint)
    fun reset()
}

/** Implementación en memoria (tests y plataformas sin almacenamiento). */
class InMemoryBackendSettings(override val default: BackendEndpoint) : BackendSettings {
    private var saved: BackendEndpoint? = null
    override val current: BackendEndpoint get() = saved ?: default
    override val isCustom: Boolean get() = saved != null
    override fun save(endpoint: BackendEndpoint) { saved = endpoint }
    override fun reset() { saved = null }
}
