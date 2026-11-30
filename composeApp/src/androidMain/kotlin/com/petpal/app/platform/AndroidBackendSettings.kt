package com.petpal.app.platform

import android.content.Context
import com.petpal.shared.data.BackendEndpoint
import com.petpal.shared.data.BackendSettings

/**
 * Servidor elegido en el dispositivo (solo desarrollo). Se guarda en las preferencias privadas de la
 * app, que no salen del teléfono (`allowBackup=false`). El token es el de la app, no una clave de IA.
 */
class AndroidBackendSettings(context: Context, override val default: BackendEndpoint) : BackendSettings {
    private val prefs = context.applicationContext.getSharedPreferences("petpal_server", Context.MODE_PRIVATE)

    override val current: BackendEndpoint
        get() {
            val url = prefs.getString(KEY_URL, null)
            val token = prefs.getString(KEY_TOKEN, null)
            return if (url != null && token != null) BackendEndpoint(url, token) else default
        }

    override val isCustom: Boolean get() = prefs.contains(KEY_URL)

    override fun save(endpoint: BackendEndpoint) {
        prefs.edit().putString(KEY_URL, endpoint.baseUrl).putString(KEY_TOKEN, endpoint.appToken).apply()
    }

    override fun reset() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_URL = "url"
        const val KEY_TOKEN = "token"
    }
}
