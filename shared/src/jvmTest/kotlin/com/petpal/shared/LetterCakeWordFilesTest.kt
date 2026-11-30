package com.petpal.shared

import com.petpal.shared.games.lettercake.LetterCakeWords
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/** Valida las listas reales de palabras que usa la app (composeResources/files/words). */
class LetterCakeWordFilesTest {
    private val dir = File("../composeApp/src/commonMain/composeResources/files/words")

    @Test
    fun everyLanguageListIsValid() {
        for (lang in listOf("es", "en")) {
            val file = File(dir, "$lang.txt")
            assertTrue(file.isFile, "Falta ${file.absolutePath}")
            val problems = LetterCakeWords.validate(file.readText(), lang)
            if (problems.isNotEmpty()) fail("Problemas en $lang.txt:\n" + problems.joinToString("\n"))
        }
    }
}
