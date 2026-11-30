package com.petpal.app.platform

import android.content.Context
import com.petpal.shared.skins.SkinStore

/** Recuerda en el dispositivo el aspecto de Pipo elegido. */
class AndroidSkinStore(context: Context) : SkinStore {
    private val prefs = context.applicationContext.getSharedPreferences("petpal_pet", Context.MODE_PRIVATE)
    override fun load(): String? = prefs.getString(KEY, null)
    override fun save(id: String) = prefs.edit().putString(KEY, id).apply()

    private companion object {
        const val KEY = "skin"
    }
}
