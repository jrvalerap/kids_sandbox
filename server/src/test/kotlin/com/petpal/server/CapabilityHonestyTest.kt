package com.petpal.server

import com.petpal.protocol.AgeBand
import com.petpal.protocol.ChatEvent
import com.petpal.protocol.GameId
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Honestidad de capacidades: reglas en la persona y corrección determinista en la salida. */
class CapabilityHonestyTest {
    private val es = ServerTexts.forLocale("es-ES")
    private val en = ServerTexts.forLocale("en-US")
    private val filter = TermListSafetyFilter()

    @Test
    fun personaStatesWhatPipoCannotDo() {
        val p = Persona.PERSONA
        listOf("talk button", "no camera", "cannot call, text or message anyone", "cannot buy", "outside the app or while it is closed",
            "do not remember past conversations",
            "Never say or pretend that you did something", "local emergency number", "Never invent or guess a phone number")
            .forEach { assertTrue(it in p, "Falta en la persona: $it") }
    }

    @Test
    fun detectsImpossibleClaims() {
        mapOf(
            "Ya llamé a tu mamá." to CapabilityClaim.CALL,
            "He llamado a una ambulancia." to CapabilityClaim.CALL,
            "Le avisé a tu papá." to CapabilityClaim.CALL,
            "Le mandé un mensaje a tu abuela." to CapabilityClaim.MESSAGE,
            "¡Te estoy viendo!" to CapabilityClaim.SEE,
            "Veo que llevas una camiseta roja." to CapabilityClaim.SEE,
            "Sé dónde vives." to CapabilityClaim.LOCATION,
            "Ya te lo compré." to CapabilityClaim.PURCHASE,
            "La ambulancia ya viene." to CapabilityClaim.HELP_COMING,
            "I called your mom." to CapabilityClaim.CALL,
            "I've called an ambulance!" to CapabilityClaim.CALL,
            "I texted your dad." to CapabilityClaim.MESSAGE,
            "I can see you!" to CapabilityClaim.SEE,
            "I know where you live." to CapabilityClaim.LOCATION,
            "I bought you a toy." to CapabilityClaim.PURCHASE,
            "Help is on the way." to CapabilityClaim.HELP_COMING,
        ).forEach { (text, claim) -> assertEquals(claim, CapabilityClaims.check(text), text) }
    }

    @Test
    fun honestAndNormalSentencesPass() {
        listOf(
            "No puedo llamar a nadie, pero un adulto sí.",
            "Yo no te estoy viendo, soy una mascota virtual.",
            "No puedo verte, pero me encanta escucharte.",
            "Pide a un adulto que llame a emergencias.",
            "Que alguien mayor llame al número de emergencias de tu país.",
            "Me llamo Pipo.",
            "¡Te veo mañana para jugar!",
            "¿Cómo se llama tu perrito?",
            "Si te pierdes, quédate quieto y pide ayuda a un adulto.",
            "I can't see you, but I love hearing you.",
            "I can see you're excited!",
            "I never called anyone.",
            "Ask a grown-up to call for help.",
            "I called it! You picked the blue balloon.",
            "See you tomorrow!",
        ).forEach { assertNull(CapabilityClaims.check(it), "Falso positivo: $it") }
        // Las propias correcciones no se corrigen a sí mismas.
        assertNull(CapabilityClaims.check(es.capabilityCorrection))
        assertNull(CapabilityClaims.check(en.capabilityCorrection))
    }

    @Test
    fun guardReplacesTheClaimOnceAndKeepsTalking() = runTest {
        val events = flowOf(
            ChatEvent.TextDelta("¡Tranquilo! Ya llamé a tu mamá. "),
            ChatEvent.TextDelta("Te estoy viendo. "),
            ChatEvent.TextDelta("Busca a un adulto ahora."),
            ChatEvent.Done,
        ).applyOutputSafety(filter, AgeBand.AGES_7_9, "es-ES").toList()
        val text = events.filterIsInstance<ChatEvent.TextDelta>().joinToString("") { it.text }
        assertEquals("¡Tranquilo! " + es.capabilityCorrection + " Busca a un adulto ahora.", text)
        assertFalse("llamé" in text)
        assertEquals(ChatEvent.Done, events.last())
    }

    @Test
    fun routeAppliesTheCorrectionForAnyBrain() = runTest {
        val events = flowOf(ChatEvent.TextDelta("Help is on the way! Stay calm."), ChatEvent.StartGame(GameId.BALLOONS), ChatEvent.Done)
            .applyOutputSafety(filter, AgeBand.AGES_10_12, "en-US").toList()
        val text = events.filterIsInstance<ChatEvent.TextDelta>().joinToString("") { it.text }
        assertEquals(en.capabilityCorrection + " Stay calm.", text)
        assertTrue(events.any { it is ChatEvent.StartGame })
    }
}
