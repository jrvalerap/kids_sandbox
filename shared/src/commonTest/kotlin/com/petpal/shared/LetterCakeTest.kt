package com.petpal.shared

import com.petpal.shared.games.lettercake.CakeWord
import com.petpal.shared.games.lettercake.GuessResult
import com.petpal.shared.games.lettercake.LetterCake
import com.petpal.shared.games.lettercake.LetterCakeState
import com.petpal.shared.games.lettercake.LetterCakeWords
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LetterCakeTest {
    private fun game(word: String, slices: Int = 6) = LetterCakeState(CakeWord(word, "🐱", "Animales"), totalSlices = slices)

    private fun LetterCakeState.play(vararg letters: Char): LetterCakeState =
        letters.fold(this) { s, l -> LetterCake.guess(s, l)!!.first }

    @Test fun hitRevealsEveryMatchingPosition() {
        val (s, result) = LetterCake.guess(game("pastel"), 'a')!!
        assertEquals(GuessResult.HIT, result)
        assertEquals(listOf(null, 'a', null, null, null, null), s.revealed)
        assertEquals(6, s.slicesLeft)
    }

    @Test fun missEatsOneSlice() {
        val (s, result) = LetterCake.guess(game("gato"), 'z')!!
        assertEquals(GuessResult.MISS, result)
        assertEquals(5, s.slicesLeft)
        assertEquals(setOf('z'), s.misses)
    }

    @Test fun repeatedLetterIsIgnored() {
        val s = game("gato").play('z')
        assertNull(LetterCake.guess(s, 'z'))
        assertNull(LetterCake.guess(s, 'Z'))
    }

    @Test fun guessingAllLettersWins() {
        val s = game("oso").play('o', 's')
        assertTrue(s.isWon)
        assertTrue(s.isOver)
        assertFalse(s.isLost)
        assertNull(LetterCake.guess(s, 'x'), "No se juega tras terminar")
    }

    @Test fun eatingTheWholeCakeLoses() {
        val s = game("sol", slices = 3).play('a', 'b', 'c')
        assertTrue(s.isLost)
        assertEquals(0, s.slicesLeft)
        assertNull(LetterCake.guess(s, 's'))
    }

    @Test fun accentsMatchPlainVowelsButEnyeIsItsOwnLetter() {
        val s = game("ratón").play('o')
        assertEquals(listOf(null, null, null, 'ó', null), s.revealed)
        val nino = game("piña").play('n')
        assertEquals(setOf('n'), nino.misses, "La n no descubre la ñ")
        assertEquals('ñ', nino.play('ñ').revealed[2])
        assertTrue(game("pingüino").play('p', 'i', 'n', 'g', 'u', 'o').isWon)
    }

    @Test fun spanishKeyboardHasEnyeAfterN() {
        val es = LetterCake.alphabet("es-ES")
        assertEquals(27, es.size)
        assertEquals(es.indexOf('n') + 1, es.indexOf('ñ'))
        assertEquals(26, LetterCake.alphabet("en-US").size)
        assertFalse('ñ' in LetterCake.alphabet("en"))
    }

    @Test fun newGameAvoidsRecentWords() {
        val words = listOf(CakeWord("gato", "🐱", "A"), CakeWord("perro", "🐶", "A"))
        repeat(20) { seed ->
            assertEquals("perro", LetterCake.newGame(words, Random(seed), avoid = listOf("gato")).word.text)
        }
        // Si todas son recientes, se usa cualquiera en vez de fallar.
        assertTrue(LetterCake.newGame(words, Random(1), avoid = listOf("gato", "perro")).word.text in setOf("gato", "perro"))
        assertEquals(LetterCake.MIN_SLICES, LetterCake.newGame(words, slices = 1).totalSlices)
    }

    @Test fun parsesWordFileAndReportsProblems() {
        val text = "# comentario\n\ngato;🐱;Animales\nPerro;🐶;Animales\nmal formada\n"
        val words = LetterCakeWords.parse(text)
        assertEquals(listOf("gato", "perro"), words.map { it.text })
        val problems = LetterCakeWords.validate("gato;🐱;Animales\ngato;🐱;Animales\nab;🐝;X\nx1yz;;\n", "es")
        assertTrue(problems.any { "Repetida" in it })
        assertTrue(problems.any { "Longitud" in it })
        assertTrue(problems.any { "alfabeto" in it })
        assertTrue(problems.any { "Sin emoji" in it })
        assertTrue(problems.any { "Pocas palabras" in it })
        assertNotEquals(emptyList(), LetterCakeWords.validate("niño;👦;Personas", "en"), "La ñ no vale en inglés")
    }
}
