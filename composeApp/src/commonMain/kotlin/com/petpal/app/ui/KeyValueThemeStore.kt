package com.petpal.app.ui

import com.petpal.shared.storage.KeyValueStore

/** Recuerda en el dispositivo el tema visual elegido (almacén `StoreNames.UI`). */
class KeyValueThemeStore(private val store: KeyValueStore) : ThemeStore {
    override fun load(): String? = store.getString(KEY)
    override fun save(id: String) = store.putString(KEY, id)

    private companion object {
        const val KEY = "theme"
    }
}
