package com.petpal.shared

import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.PetPersonality
import com.petpal.shared.domain.PersonalityTraits
import com.petpal.shared.domain.PetBrain
import com.petpal.shared.domain.PetTexts
import com.petpal.shared.domain.SongPerformer
import com.petpal.shared.domain.SpeechToText
import com.petpal.shared.domain.SttResult
import com.petpal.shared.domain.TextToSpeech
import com.petpal.shared.domain.VoiceStyle
import com.petpal.shared.presentation.PetController
import com.petpal.shared.skins.LocalizedText
import com.petpal.shared.skins.PetCatalogValidator
import com.petpal.shared.skins.PetSkin
import com.petpal.shared.skins.SkinColors
import com.petpal.shared.skins.SkinLayers
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PersonalityTest {

    private class FakeTts : TextToSpeech {
        val styles = mutableListOf<VoiceStyle>()
        override suspend fun speak(text: String, locale: String, style: VoiceStyle) { styles += style }
        override fun stop() {}
    }

    private object NoStt : SpeechToText {
        override fun listen(locale: String) = emptyFlow<SttResult>()
        override fun stopListening() {}
    }

    private val requests = mutableListOf<ChatRequest>()
    private val brain = PetBrain { request ->
        requests += request
        flow { emit(ChatEvent.TextDelta("¡Hola!")); emit(ChatEvent.Done) }
    }

    private fun controller(tts: TextToSpeech, scope: kotlinx.coroutines.CoroutineScope) =
        PetController(brain, NoStt, tts, SongPerformer { _, _, _ -> }, PetTexts { it.name }, scope)

    @Test
    fun personalityTravelsToTheBrainAndChangesTheVoice() = runTest {
        val tts = FakeTts()
        val c = controller(tts, this)

        c.onTextSubmitted("hola")
        advanceUntilIdle()
        c.setPersonality(PetPersonality.CALM)
        c.onTextSubmitted("hola otra vez")
        advanceUntilIdle()

        assertEquals(listOf(null, "calm"), requests.map { it.personality })
        assertEquals(VoiceStyle.NORMAL, tts.styles.first())
        assertEquals(PersonalityTraits.of(PetPersonality.CALM).voice, tts.styles.last())
    }

    @Test
    fun inGamePhrasesCombinePersonalityWithTheGameStyle() = runTest {
        val tts = FakeTts()
        val c = controller(tts, this)
        c.setPersonality(PetPersonality.PLAYFUL)

        c.sayInGame("¡Vaquerito!", VoiceStyle(rate = 0.7f))
        advanceUntilIdle()

        val voice = PersonalityTraits.of(PetPersonality.PLAYFUL).voice
        assertEquals(VoiceStyle(voice.pitch, voice.rate * 0.7f), tts.styles.single())
    }

    @Test
    fun everyPersonalityFeelsDifferentAndStaysGentle() {
        val traits = PetPersonality.entries.map { PersonalityTraits.of(it) }
        assertEquals(traits.size, traits.toSet().size)
        traits.forEach {
            // Límites para que la voz se entienda bien y el movimiento no maree.
            assertTrue(it.voice.pitch in 0.85f..1.15f, "tono $it")
            assertTrue(it.voice.rate in 0.8f..1.15f, "velocidad $it")
            // Movimiento tranquilo (apto para la hora de dormir): ciclos lentos y amplitudes pequeñas.
            with(it.idle) {
                assertTrue(periodMillis in 2000..6000, "periodo $it")
                assertTrue(lift in 0f..8f && swayX in 0f..6f && tiltDegrees in 0f..5f && breathe in 0f..0.05f, "amplitud $it")
            }
            with(it.reaction) {
                assertTrue(hop in 0f..12f && tiltDegrees in 0f..8f && wiggleDegrees in 0f..8f && puff in 0f..0.08f, "reacción $it")
            }
        }
        // Cada personalidad tiene su propio adorno (se reconoce también con «reducir movimiento»).
        val overlays = traits.map { it.overlay }
        assertTrue(overlays.none { it == null })
        assertEquals(overlays.size, overlays.toSet().size)
        assertNotEquals(PersonalityTraits.of(PetPersonality.CALM).voice, PersonalityTraits.of(PetPersonality.PLAYFUL).voice)
        assertEquals(PersonalityTraits.DEFAULT, PersonalityTraits.of(null))
    }

    @Test
    fun catalogPersonalityIsParsedAndValidated() {
        val base = PetSkin(
            id = "t", name = LocalizedText("T", "T"), desc = LocalizedText("d", "d"), tag = LocalizedText("t", "t"),
            colors = SkinColors("#FFFFFF", "#FFFFFF", "#FFFFFF", "#FFFFFF", "#FFFFFF", "#FFFFFF"),
            layers = SkinLayers(body = "M0 0 Z"),
        )
        assertNull(base.petPersonality)
        assertTrue(PetCatalogValidator.validatePet(base).isEmpty())
        assertEquals(PetPersonality.DREAMY, base.copy(personality = "dreamy").petPersonality)
        assertTrue(PetCatalogValidator.validatePet(base.copy(personality = "grumpy")).any { "personalidad" in it })
    }
}
