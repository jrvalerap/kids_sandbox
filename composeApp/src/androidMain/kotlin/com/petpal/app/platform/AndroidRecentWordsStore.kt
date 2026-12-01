package com.petpal.app.platform

import android.content.Context
import com.petpal.shared.games.lettercake.RecentWordsStore

/** Recuerda en el dispositivo las últimas palabras de «Pastel de letras» (solo las palabras del juego). */
class AndroidRecentWordsStore(context: Context) : RecentWordsStore {
    private val prefs = context.applicationContext.getSharedPreferences("petpal_games", Context.MODE_PRIVATE)

    override fun load(): List<String> =
        prefs.getString(KEY, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    override fun save(words: List<String>) = prefs.edit().putString(KEY, words.joinToString("\n")).apply()

    private companion object {
        const val KEY = "letter_cake_recent"
    }
}
