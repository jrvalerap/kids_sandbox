package com.petpal.shared

import com.petpal.shared.speech.SentenceChunker
import com.petpal.shared.speech.SpeechText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SentenceChunkerTest {
    @Test
    fun emitsSentencesAsSoonAsTheyAreComplete() {
        val c = SentenceChunker()
        assertEquals(emptyList(), c.push("¡Hola"))
        assertEquals(listOf("¡Hola!"), c.push("! ¿Cómo"))
        assertEquals(emptyList(), c.push(" estás?"))      // espera: no sabe si viene más
        assertEquals(listOf("¿Cómo estás?"), c.push(" Yo"))
        assertEquals("Yo", c.flush())
        assertNull(c.flush())
    }

    @Test
    fun cutsVeryLongSentencesAtSoftBoundaries() {
        val c = SentenceChunker(maxChunkLength = 30)
        val out = c.push("una frase larga, con comas, que no termina nunca y sigue")
        assertEquals("una frase larga, con comas,", out.first())
    }

    @Test
    fun sanitizeRemovesMarkdown() {
        assertEquals("Hola amigo", SpeechText.sanitize("**Hola**   _amigo_"))
    }
}
