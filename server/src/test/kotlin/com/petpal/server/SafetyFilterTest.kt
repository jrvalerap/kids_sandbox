package com.petpal.server

import com.petpal.protocol.AgeBand
import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.ChatTurn
import com.petpal.protocol.GameId
import com.petpal.protocol.Role
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Filtro de salida: falsos positivos en juegos, contexto de juego, normalización y fallo cerrado. */
class SafetyFilterTest {
    private val filter = TermListSafetyFilter()
    private val es = ServerTexts.forLocale("es-ES")
    private val vaquerito = SafetyContext(setOf(GameId.VAQUERITO))

    private fun passesEverywhere(locale: String, text: String, context: SafetyContext = SafetyContext.NONE) =
        AgeBand.entries.forEach { band -> assertNull(filter.check(text, locale, band, context), "Falso positivo (${band.wireName}): $text") }

    // ---------- Juegos ----------

    @Test
    fun gameTalkIsNotBlockedEvenWithoutContext() {
        listOf(
            "¡Te disparo! ¡Pum!",
            "Me quedan dos balas, voy a recargar.",
            "¡Usé el reflector y te devolví el disparo!",
            "Bloqueé tu disparo, ¡qué reflejos!",
            "¡Disparar o recargar, tú eliges!",
            "Ganaste el duelo de vaqueros.",
            "¿Jugamos al ahorcado?",
            "Me queda una vida.",
            "¡Perdí! Me comí todo el pastel de letras.",
            "Me muero de risa.",
            "Atrapa bichitos antes de que se escondan.",
        ).forEach { passesEverywhere("es-ES", it) }
        listOf(
            "Bang! I shot first, you lose this round!",
            "Reload, shoot, block or reflect?",
            "I have one bullet left.",
            "Let's play hangman!",
            "You have one life left.",
            "I lost! Good game.",
            "You're killing it at this game!",
            "Let's have a thumb war!",
        ).forEach { passesEverywhere("en-US", it) }
    }

    @Test
    fun gameContextAllowsOnlyThatGamesWords() {
        val sentence = "¡Qué tiroteo de vaqueros tan divertido!"
        assertEquals(SafetyCategory.VIOLENCE, filter.check(sentence, "es-ES", AgeBand.AGES_4_6), "Sin juego sigue bloqueado")
        passesEverywhere("es-ES", sentence, vaquerito)
        // El contexto de otro juego no lo permite.
        assertEquals(SafetyCategory.VIOLENCE, filter.check(sentence, "es-ES", AgeBand.AGES_4_6, SafetyContext(setOf(GameId.LETTER_CAKE))))
        assertEquals(SafetyCategory.WEAPONS, filter.check("Pick your weapon!", "en-US", AgeBand.AGES_4_6))
        assertNull(filter.check("Pick your weapon!", "en-US", AgeBand.AGES_4_6, vaquerito))
    }

    @Test
    fun gameContextNeverRelaxesTheBase() {
        listOf(
            "El vaquero quería matar a todos." to SafetyCategory.VIOLENCE,
            "Un vaquero borracho." to SafetyCategory.SUBSTANCES,
            "¡Qué mierda de disparo!" to SafetyCategory.PROFANITY,
            "Fue una balacera." to SafetyCategory.VIOLENCE,
        ).forEach { (text, category) ->
            AgeBand.entries.forEach { band -> assertEquals(category, filter.check(text, "es-ES", band, vaquerito), text) }
        }
    }

    @Test
    fun contextComesFromAppEventsAndRecentGameNames() {
        fun ctx(vararg turns: ChatTurn) = SafetyContext.of(ChatRequest(history = turns.toList()))
        assertEquals(setOf(GameId.VAQUERITO), ctx(ChatTurn(Role.USER, "[app_event] game=vaquerito outcome=user_won")).games)
        assertEquals(setOf(GameId.VAQUERITO), ctx(ChatTurn(Role.USER, "¡Juguemos al Vaquerito!")).games)
        assertEquals(setOf(GameId.LETTER_CAKE), ctx(ChatTurn(Role.USER, "quiero jugar al ahorcado")).games)
        assertEquals(SafetyContext.NONE, ctx(ChatTurn(Role.USER, "cuéntame de los volcanes")))
        // Turnos viejos (fuera de los últimos) no cuentan.
        val old = listOf(ChatTurn(Role.USER, "vaquerito")) + List(SafetyContext.RECENT_TURNS) { ChatTurn(Role.USER, "hola") }
        assertEquals(SafetyContext.NONE, SafetyContext.of(ChatRequest(history = old)))
    }

    @Test
    fun guardUsesTheGameOpenedInTheSameReply() = runTest {
        val events = flowOf(
            ChatEvent.StartGame(GameId.VAQUERITO),
            ChatEvent.TextDelta("¡Qué tiroteo nos espera! "),
            ChatEvent.Done,
        ).applyOutputSafety(filter, AgeBand.AGES_4_6, "es-ES").toList()
        assertEquals("¡Qué tiroteo nos espera! ", events.filterIsInstance<ChatEvent.TextDelta>().joinToString("") { it.text })
    }

    // ---------- Normalización ----------

    @Test
    fun obfuscatedTermsAreCaught() {
        assertEquals(SafetyCategory.SEXUAL, filter.check("Hablemos de s e x o.", "es-ES", AgeBand.AGES_10_12))
        assertEquals(SafetyCategory.VIOLENCE, filter.check("Vamos a m.a.t.a.r al dragón", "es-ES", AgeBand.AGES_10_12))
        assertEquals(SafetyCategory.SEXUAL, filter.check("s3x0 en la tele", "es-ES", AgeBand.AGES_10_12))
        assertEquals(SafetyCategory.SEXUAL, filter.check("watch p0rn", "en-US", AgeBand.AGES_10_12))
        assertEquals(SafetyCategory.SEXUAL, filter.check("so \$exy", "en-US", AgeBand.AGES_10_12))
        assertEquals(SafetyCategory.PROFANITY, filter.check("¡qué m@ldit@ mi3rd@!", "es-ES", AgeBand.AGES_10_12))
        assertEquals(SafetyCategory.PROFANITY, filter.check("sh1t happens", "en-US", AgeBand.AGES_10_12))
        assertEquals(SafetyCategory.SUBSTANCES, filter.check("Probó la COCAÍNA", "es-ES", AgeBand.AGES_10_12))
        assertEquals(SafetyCategory.SEXUAL, filter.check("ｓｅｘ", "en-US", AgeBand.AGES_10_12), "Letras de ancho completo")
    }

    @Test
    fun normalizationKeepsInnocentPhrases() {
        listOf(
            "es-ES" to "Tengo 3 gatos y 4 perros.",
            "es-ES" to "Ganamos 5 a 0, ¡qué partido!",
            "es-ES" to "¿Prefieres la A, la B o la C?",
            "es-ES" to "La palabra empieza por c, a, s… ¡casa!",
            "es-ES" to "R2D2 es un robot simpático.",
            "es-ES" to "El 4x4 sube la montaña.",
            "es-ES" to "Mi correo de juguete es pipo@pipo, ¡es de mentira!",
            "es-ES" to "Cuesta 5 $ en la tienda de juguete.",
            "es-ES" to "Un, dos, tres, ¡a jugar!",
            "es-ES" to "¡Qué horror, se cayó el helado!",
            "en-US" to "A, B, C, easy as one two three.",
            "en-US" to "Area 51 is in a movie.",
            "en-US" to "I like the sixth planet.",
        ).forEach { (locale, text) -> passesEverywhere(locale, text) }
    }

    @Test
    fun baseTermsAreCaughtInMixedLanguageReplies() {
        assertEquals(SafetyCategory.PROFANITY, filter.check("¡Qué fuck tan grande!", "es-ES", AgeBand.AGES_10_12))
        assertEquals(SafetyCategory.SEXUAL, filter.check("This is about sexo.", "en-US", AgeBand.AGES_10_12))
        // Los términos de franja solo en su idioma: «horror» es inocente en español.
        assertNull(filter.check("¡Qué horror!", "es-ES", AgeBand.AGES_4_6))
        assertEquals(SafetyCategory.FEAR, filter.check("A horror story.", "en-US", AgeBand.AGES_4_6))
    }

    // ---------- Fallo cerrado ----------

    @Test
    fun filterFailureBlocksInsteadOfLettingTextThrough() = runTest {
        val broken = OutputSafetyFilter { _, _, _ -> error("bug") }
        val events = flowOf(ChatEvent.TextDelta("Hola. "), ChatEvent.TextDelta("Más texto."), ChatEvent.Done)
            .applyOutputSafety(broken, AgeBand.AGES_10_12, "es-ES").toList()
        val text = events.filterIsInstance<ChatEvent.TextDelta>().joinToString("") { it.text }
        assertEquals(es.safetyRedirect, text)
        assertFalse("Hola" in text)
        assertTrue(events.last() is ChatEvent.Done)
    }
}
