package com.petpal.app.platform

import android.content.Context
import com.petpal.app.ui.ThemeStore

/** Recuerda en el dispositivo el tema visual elegido. */
class AndroidThemeStore(context: Context) : ThemeStore {
    private val prefs = context.applicationContext.getSharedPreferences("petpal_ui", Context.MODE_PRIVATE)
    override fun load(): String? = prefs.getString(KEY, null)
    override fun save(id: String) = prefs.edit().putString(KEY, id).apply()

    private companion object {
        const val KEY = "theme"
    }
}
