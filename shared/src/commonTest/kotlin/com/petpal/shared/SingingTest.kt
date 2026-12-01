package com.petpal.shared

import com.petpal.protocol.ChatEvent
import com.petpal.protocol.Role
import com.petpal.shared.domain.BackgroundMusic
import com.petpal.shared.domain.PetBrain
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.domain.PetTexts
import com.petpal.shared.domain.SpeechToText
import com.petpal.shared.domain.SttResult
import com.petpal.shared.domain.TextToSpeech
import com.petpal.shared.domain.VoiceStyle
import com.petpal.shared.presentation.PetController
import com.petpal.shared.speech.MelodicSongPerformer
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SingingTest {

    private class RecordingTts(private val blockOn: String? = null) : TextToSpeech {
        val log = mutableListOf<Pair<String, VoiceStyle>>()
        override suspend fun speak(text: String, locale: String, style: VoiceStyle) {
            log += text to style
            if (text == blockOn) awaitCancellation() // simula un verso largo para poder interrumpir
        }
        override fun stop() {}
    }

    private class FakeMusic : BackgroundMusic {
        val events = mutableListOf<String>()
        override fun start() { events += "start" }
        override fun stop() { events += "stop" }
    }

    private val noStt = object : SpeechToText {
        override fun listen(locale: String): Flow<SttResult> = emptyFlow()
        override fun stopListening() {}
    }

    private val sing = ChatEvent.Sing("La luna", listOf("Luna lunera", "brilla en el cielo", "canta conmigo", "hasta el abuelo"))

    @Test
    fun introIsSpokenThenSongIsSungWithMelodyAndMusic() = runTest {
        val tts = RecordingTts()
        val music = FakeMusic()
        val brain = PetBrain { flow { emit(ChatEvent.TextDelta("¡Allá va!")); emit(sing); emit(ChatEvent.Done) } }
        val controller = PetController(brain, noStt, tts, MelodicSongPerformer(tts, music), PetTexts { it.name }, this)

        controller.onTextSubmitted("canta algo")
        advanceUntilIdle()

        assertEquals(listOf("¡Allá va!") + sing.lines, tts.log.map { it.first })
        assertEquals(VoiceStyle.NORMAL, tts.log.first().second) // la presentación con voz normal
        val songStyles = tts.log.drop(1).map { it.second }
        assertEquals(MelodicSongPerformer.DEFAULT_MELODY, songStyles) // cada verso con su tono
        assertEquals(listOf("start", "stop"), music.events)
        val state = controller.state.value
        assertEquals(PetPhase.IDLE, state.phase)
        assertEquals(Role.PET, state.history.last().role)
        assertTrue("La luna" in state.history.last().text) // la IA sabrá qué cantó
    }

    @Test
    fun interruptingStopsSongAndMusic() = runTest {
        val tts = RecordingTts(blockOn = "brilla en el cielo")
        val music = FakeMusic()
        val controller = PetController(PetBrain { flow { emit(sing); emit(ChatEvent.Done) } }, noStt, tts, MelodicSongPerformer(tts, music), PetTexts { it.name }, this)

        controller.onTextSubmitted("canta")
        runCurrent()
        assertEquals(PetPhase.SINGING, controller.state.value.phase)
        assertEquals("♪ brilla en el cielo ♪", controller.state.value.bubbleText)

        controller.interrupt()
        advanceUntilIdle()

        assertEquals(listOf("start", "stop"), music.events) // la música no se queda sonando
        assertEquals(PetPhase.IDLE, controller.state.value.phase)
        assertEquals(2, tts.log.size) // no siguió con los demás versos
    }

    @Test
    fun interruptedSongStaysInHistorySoItIsNotSungAgain() = runTest {
        val tts = RecordingTts(blockOn = "brilla en el cielo")
        val controller = PetController(PetBrain { flow { emit(sing); emit(ChatEvent.Done) } }, noStt, tts, MelodicSongPerformer(tts, FakeMusic()), PetTexts { it.name }, this)

        controller.onTextSubmitted("cántame una canción")
        runCurrent()
        controller.interrupt() // «Me toca» a mitad de la canción
        advanceUntilIdle()

        val history = controller.state.value.history
        assertEquals(listOf(Role.USER, Role.PET), history.map { it.role })
        assertTrue("La luna" in history.last().text)
    }

    @Test
    fun longReplyIsClippedInHistory() = runTest {
        // Un cuento largo no debe dejar en el historial un turno que el servidor rechace (límite 1000).
        val story = "Había una vez un dragón muy amable. ".repeat(60)
        val brain = PetBrain { flow { emit(ChatEvent.TextDelta(story)); emit(ChatEvent.Done) } }
        val controller = PetController(brain, noStt, RecordingTts(), MelodicSongPerformer(RecordingTts(), FakeMusic()), PetTexts { it.name }, this)

        controller.onTextSubmitted("cuéntame un cuento largo")
        advanceUntilIdle()

        val last = controller.state.value.history.last()
        assertEquals(Role.PET, last.role)
        assertEquals(1000, last.text.length)
    }

    @Test
    fun interruptedBeforeAnyReplyDropsTheUnansweredRequest() = runTest {
        val controller = PetController(PetBrain { flow { awaitCancellation() } }, noStt, RecordingTts(), MelodicSongPerformer(RecordingTts(), FakeMusic()), PetTexts { it.name }, this)

        controller.onTextSubmitted("cántame una canción")
        runCurrent()
        assertEquals(PetPhase.THINKING, controller.state.value.phase)
        controller.interrupt()
        advanceUntilIdle()

        assertTrue(controller.state.value.history.isEmpty()) // la petición sin respuesta no se reenvía
    }
}
