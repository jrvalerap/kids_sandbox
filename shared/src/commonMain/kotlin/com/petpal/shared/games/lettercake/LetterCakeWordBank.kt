package com.petpal.shared.games.lettercake

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

/** Puerto: palabras nuevas desde el servidor (generadas por la IA y ya filtradas allí). */
fun interface RemoteWords {
    /** Palabras para [languageTag] ("es", "en"); lista vacía si no hay o algo falla. */
    suspend fun fetch(languageTag: String, count: Int, avoid: List<String>): List<CakeWord>

    companion object {
        /** Sin servidor (tests, vistas previas): solo la lista local. */
        val None = RemoteWords { _, _, _ -> emptyList() }
    }
}

/**
 * Banco de palabras de «Pastel de letras»: primero las palabras nuevas que trae el servidor; si no
 * hay (sin conexión, error, servidor antiguo), la lista local de los recursos de la app. No repite
 * palabras recientes y vuelve a pedir cuando quedan pocas. Las palabras del servidor se validan otra
 * vez aquí con las reglas del juego ([LetterCakeWords.isValid]).
 */
class LetterCakeWordBank(
    /** Lee la lista local de un idioma (formato de [LetterCakeWords.parse]). */
    private val loadLocal: suspend (language: String) -> String,
    private val remote: RemoteWords = RemoteWords.None,
    private val random: Random = Random,
) {
    private val mutex = Mutex()
    private val local = HashMap<String, List<CakeWord>>()
    private val fresh = HashMap<String, ArrayDeque<CakeWord>>()
    private val refilling = HashSet<String>()
    /** Palabras ya jugadas en esta sesión (las más recientes), de cualquier origen. */
    private val played = ArrayDeque<String>()

    /** Siguiente palabra para [language]: una nueva del servidor si hay, si no una de la lista local. */
    suspend fun next(language: String): CakeWord = mutex.withLock {
        val queue = fresh.getOrPut(language) { ArrayDeque() }
        while (queue.isNotEmpty()) {
            val word = queue.removeFirst()
            if (word.text !in played) return@withLock markPlayed(word)
        }
        val pool = local.getOrPut(language) { LetterCakeWords.parse(loadLocal(language)) }
        markPlayed(LetterCake.newGame(pool, random, avoid = played).word)
    }

    /** Pide palabras nuevas al servidor si quedan pocas. Nunca lanza: si falla, se sigue con la lista local. */
    suspend fun refill(language: String) {
        val avoid = mutex.withLock {
            val queued = fresh[language].orEmpty()
            if (queued.size >= LOW_WATER || !refilling.add(language)) return
            (played + queued.map { it.text }).distinct()
        }
        try {
            val received = try {
                remote.fetch(language, BATCH, avoid)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            val valid = received
                .map { it.copy(text = it.text.trim().lowercase()) }
                .filter { LetterCakeWords.isValid(it, language) && it.text !in avoid }
                .distinctBy { it.text }
            mutex.withLock { fresh.getOrPut(language) { ArrayDeque() }.addAll(valid) }
        } finally {
            mutex.withLock { refilling.remove(language) }
        }
    }

    /** Cuántas palabras del servidor quedan sin jugar (para tests y diagnóstico). */
    suspend fun freshCount(language: String): Int = mutex.withLock { fresh[language]?.size ?: 0 }

    private fun markPlayed(word: CakeWord): CakeWord {
        played.addLast(word.text)
        if (played.size > MAX_PLAYED) played.removeFirst()
        return word
    }

    companion object {
        /** Palabras que se piden por tanda. */
        const val BATCH = 12
        /** Se vuelve a pedir cuando quedan menos de estas. */
        const val LOW_WATER = 3
        /** Cuántas palabras recientes no se repiten. */
        const val MAX_PLAYED = 40
    }
}
