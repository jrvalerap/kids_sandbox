package com.petpal.app.platform

import android.content.Context
import com.petpal.shared.storage.KeyValueStore

/**
 * Almacén clave-valor sobre `SharedPreferences` privadas de la app ([name] = nombre del archivo).
 * Los almacenes concretos (aspecto, tema, palabras recientes, servidor) son comunes y usan este puerto.
 */
class AndroidKeyValueStore(context: Context, name: String) : KeyValueStore {
    private val prefs = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun contains(key: String): Boolean = prefs.contains(key)

    override fun putStrings(values: Map<String, String>) {
        val editor = prefs.edit()
        values.forEach { (key, value) -> editor.putString(key, value) }
        editor.apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }
}
