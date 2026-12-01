package com.petpal.shared.storage

import com.petpal.shared.data.BackendEndpoint
import com.petpal.shared.data.BackendSettings
import com.petpal.shared.games.lettercake.RecentWordsStore
import com.petpal.shared.skins.SkinStore

/**
 * Puerto: almacén clave-valor de textos, privado de la app y en el dispositivo (Android: `SharedPreferences`;
 * iOS: `NSUserDefaults` con una suite por [StoreNames]). Las claves y el formato de los datos viven aquí,
 * en código común, para que cada plataforma solo tenga que guardar y leer textos.
 */
interface KeyValueStore {
    fun getString(key: String): String?
    fun contains(key: String): Boolean

    /** Guarda varios valores de una vez (en una sola escritura si la plataforma lo permite). */
    fun putStrings(values: Map<String, String>)

    fun putString(key: String, value: String) = putStrings(mapOf(key to value))

    /** Borra todas las claves de este almacén. */
    fun clear()
}

/** Implementación en memoria (tests y plataformas sin almacenamiento). */
class InMemoryKeyValueStore : KeyValueStore {
    private val values = mutableMapOf<String, String>()
    override fun getString(key: String): String? = values[key]
    override fun contains(key: String): Boolean = key in values
    override fun putStrings(values: Map<String, String>) { this.values.putAll(values) }
    override fun clear() = values.clear()
}

/**
 * Nombres de los almacenes (en Android, archivos de `SharedPreferences`). No cambiarlos: se perderían
 * las preferencias ya guardadas en los teléfonos.
 */
object StoreNames {
    /** Aspecto de la mascota. */
    const val PET = "petpal_pet"

    /** Tema visual. */
    const val UI = "petpal_ui"

    /** Datos de los juegos (solo palabras del juego, ningún dato del niño). */
    const val GAMES = "petpal_games"

    /** Servidor elegido en el dispositivo (solo desarrollo). */
    const val SERVER = "petpal_server"
}

/** Recuerda en el dispositivo el aspecto de Pipo elegido. */
class KeyValueSkinStore(private val store: KeyValueStore) : SkinStore {
    override fun load(): String? = store.getString(KEY)
    override fun save(id: String) = store.putString(KEY, id)

    private companion object {
        const val KEY = "skin"
    }
}

/** Recuerda en el dispositivo las últimas palabras de «Pastel de letras» (solo las palabras del juego). */
class KeyValueRecentWordsStore(private val store: KeyValueStore) : RecentWordsStore {
    override fun load(): List<String> =
        store.getString(KEY)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    override fun save(words: List<String>) = store.putString(KEY, words.joinToString("\n"))

    private companion object {
        const val KEY = "letter_cake_recent"
    }
}

/**
 * Servidor elegido en el dispositivo (solo desarrollo). En Android se guarda en las preferencias privadas
 * de la app, que no salen del teléfono (`allowBackup=false`). El token es el de la app, no una clave de IA.
 */
class KeyValueBackendSettings(
    private val store: KeyValueStore,
    override val default: BackendEndpoint,
) : BackendSettings {

    override val current: BackendEndpoint
        get() {
            val url = store.getString(KEY_URL)
            val token = store.getString(KEY_TOKEN)
            return if (url != null && token != null) BackendEndpoint(url, token) else default
        }

    override val isCustom: Boolean get() = store.contains(KEY_URL)

    override fun save(endpoint: BackendEndpoint) {
        store.putStrings(mapOf(KEY_URL to endpoint.baseUrl, KEY_TOKEN to endpoint.appToken))
    }

    override fun reset() = store.clear()

    private companion object {
        const val KEY_URL = "url"
        const val KEY_TOKEN = "token"
    }
}
