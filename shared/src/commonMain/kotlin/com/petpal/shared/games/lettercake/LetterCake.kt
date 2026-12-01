package com.petpal.shared.games.lettercake

import kotlin.random.Random

/**
 * «Pastel de letras» (Letter Cake): versión infantil de adivinar una palabra letra a letra, sin
 * horca. Hay un pastel con [LetterCakeState.totalSlices] pedazos; con cada letra fallada la
 * mascota se come uno. El niño gana si descubre la palabra antes de que se acabe el pastel.
 *
 * Lógica pura (sin UI ni textos): las palabras llegan de los recursos de la app por idioma
 * (ver [LetterCakeWords]) y las letras se comparan sin tildes ([LetterCake.normalize]), salvo la ñ.
 */
data class CakeWord(
    /** La palabra tal como se muestra (minúsculas, puede llevar tildes: «ratón»). */
    val text: String,
    /** Pista visual opcional (un emoji). */
    val emoji: String,
    /** Categoría ya traducida («Animales»), visible como pista suave. */
    val category: String,
)

data class LetterCakeState(
    val word: CakeWord,
    val guessed: Set<Char> = emptySet(),
    val totalSlices: Int = LetterCake.DEFAULT_SLICES,
) {
    /** Letras de la palabra, normalizadas (sin tildes, la ñ se conserva). */
    private val letters: List<Char> get() = word.text.map(LetterCake::normalize)

    /** Letras probadas que no están en la palabra (cada una es un pedazo comido). */
    val misses: Set<Char> get() = guessed.filterTo(mutableSetOf()) { it !in letters }
    val hits: Set<Char> get() = guessed.filterTo(mutableSetOf()) { it in letters }
    val slicesLeft: Int get() = (totalSlices - misses.size).coerceAtLeast(0)

    /** Cada posición: la letra original si ya se adivinó, o null si sigue oculta. */
    val revealed: List<Char?> get() = word.text.map { c -> c.takeIf { LetterCake.normalize(it) in guessed } }

    val isWon: Boolean get() = letters.all { it in guessed }
    val isLost: Boolean get() = !isWon && slicesLeft == 0
    val isOver: Boolean get() = isWon || isLost
}

/** Resultado de probar una letra (para animar: acierto, o la mascota se come un pedazo). */
enum class GuessResult { HIT, MISS }

object LetterCake {
    /** Pedazos por defecto: 6 da margen a los niños sin hacerlo trivial. */
    const val DEFAULT_SLICES = 6
    const val MIN_SLICES = 3
    const val MAX_SLICES = 10

    /** Alfabetos por idioma (orden alfabético: los niños lo conocen mejor que el QWERTY). */
    private val LATIN = ('a'..'z').toList()
    private val SPANISH = LATIN.flatMap { if (it == 'n') listOf('n', 'ñ') else listOf(it) }

    /** Letras del teclado para el idioma BCP-47 [languageTag] («es» añade la ñ). */
    fun alphabet(languageTag: String): List<Char> =
        if (languageTag.lowercase().startsWith("es")) SPANISH else LATIN

    /** Minúscula sin tilde ni diéresis (á→a, ü→u); la ñ es una letra propia y no cambia. */
    fun normalize(c: Char): Char = when (val l = c.lowercaseChar()) {
        'á', 'à', 'ä', 'â' -> 'a'
        'é', 'è', 'ë', 'ê' -> 'e'
        'í', 'ì', 'ï', 'î' -> 'i'
        'ó', 'ò', 'ö', 'ô' -> 'o'
        'ú', 'ù', 'ü', 'û' -> 'u'
        else -> l
    }

    /** Partida nueva con una palabra al azar, evitando las de [avoid] (las últimas jugadas) si se puede. */
    fun newGame(
        words: List<CakeWord>,
        random: Random = Random,
        avoid: Collection<String> = emptyList(),
        slices: Int = DEFAULT_SLICES,
    ): LetterCakeState {
        require(words.isNotEmpty()) { "Sin palabras" }
        val pool = words.filter { it.text !in avoid }.ifEmpty { words }
        return LetterCakeState(pool.random(random), totalSlices = slices.coerceIn(MIN_SLICES, MAX_SLICES))
    }

    /**
     * Prueba la letra [letter]. Devuelve el estado nuevo y si acertó, o null si la jugada no vale
     * (partida terminada, letra ya probada o que no es una letra).
     */
    fun guess(state: LetterCakeState, letter: Char): Pair<LetterCakeState, GuessResult>? {
        val l = normalize(letter)
        if (state.isOver || !l.isLetter() || l in state.guessed) return null
        val next = state.copy(guessed = state.guessed + l)
        val result = if (state.word.text.any { normalize(it) == l }) GuessResult.HIT else GuessResult.MISS
        return next to result
    }
}

/**
 * Lista de palabras de un idioma. Formato del archivo (composeResources/files/words/<idioma>.txt),
 * una palabra por línea: `palabra;emoji;categoría`. Las líneas vacías y las que empiezan por `#`
 * se ignoran.
 */
object LetterCakeWords {
    const val MIN_LENGTH = 3
    const val MAX_LENGTH = 8
    const val MIN_WORDS = 20

    /** Una palabra cumple las reglas del juego en ese idioma (se usa con las que llegan del servidor). */
    fun isValid(word: CakeWord, languageTag: String): Boolean {
        val alphabet = LetterCake.alphabet(languageTag).toSet()
        val text = word.text
        return text.length in MIN_LENGTH..MAX_LENGTH && text == text.lowercase() &&
            text.all { LetterCake.normalize(it) in alphabet } &&
            word.emoji.isNotBlank() && word.category.isNotBlank()
    }

    fun parse(text: String): List<CakeWord> = text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .mapNotNull { line ->
            val parts = line.split(';').map { it.trim() }
            if (parts.size != 3) null else CakeWord(parts[0].lowercase(), parts[1], parts[2])
        }
        .toList()

    /**
     * Problemas de una lista (vacía = válida): número de campos, longitud, letras fuera del
     * alfabeto del idioma, emoji o categoría vacíos y palabras repetidas.
     */
    fun validate(text: String, languageTag: String): List<String> {
        val problems = mutableListOf<String>()
        val alphabet = LetterCake.alphabet(languageTag).toSet()
        val seen = mutableSetOf<String>()
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
            val parts = line.split(';').map { it.trim() }
            if (parts.size != 3) { problems += "Línea con ${parts.size} campos (se esperan 3): $line"; return@forEach }
            val (word, emoji, category) = parts
            if (word.length !in MIN_LENGTH..MAX_LENGTH) problems += "Longitud fuera de $MIN_LENGTH..$MAX_LENGTH: $word"
            if (!word.all { LetterCake.normalize(it) in alphabet }) problems += "Letras fuera del alfabeto: $word"
            if (word != word.lowercase()) problems += "Debe ir en minúsculas: $word"
            if (emoji.isBlank()) problems += "Sin emoji: $word"
            if (category.isBlank()) problems += "Sin categoría: $word"
            if (!seen.add(word)) problems += "Repetida: $word"
        }
        if (seen.size < MIN_WORDS) problems += "Pocas palabras (${seen.size}, mínimo $MIN_WORDS)"
        return problems
    }
}
