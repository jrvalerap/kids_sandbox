package com.petpal.shared

import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.Emotion
import com.petpal.protocol.GameId
import com.petpal.protocol.Role
import com.petpal.shared.domain.PetBrain
import com.petpal.shared.domain.PetTexts
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.domain.SpeechToText
import com.petpal.shared.domain.SttResult
import com.petpal.shared.domain.TextToSpeech
import com.petpal.shared.presentation.PetController
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PetControllerTest {

    private val texts = PetTexts { it.name }

    private class FakeTts : TextToSpeech {
        val spoken = mutableListOf<String>()
        override suspend fun speak(text: String, locale: String) { spoken += text }
        override fun stop() {}
    }

    private class FakeStt(private val heard: String) : SpeechToText {
        override fun listen(locale: String): Flow<SttResult> =
            flowOf(SttResult.Partial(heard.take(3)), SttResult.Final(heard))
        override fun stopListening() {}
    }

    private fun scripted(vararg events: ChatEvent) = PetBrain { _: ChatRequest -> flow { events.forEach { emit(it) } } }

    @Test
    fun voiceTurnSpeaksSentencesUpdatesEmotionAndOpensGameAfterSpeaking() = runTest {
        val tts = FakeTts()
        val brain = scripted(
            ChatEvent.EmotionChanged(Emotion.EXCITED),
            ChatEvent.TextDelta("¡Claro! Vamos a "),
            ChatEvent.TextDelta("jugar."),
            ChatEvent.StartGame(GameId.TIC_TAC_TOE),
            ChatEvent.Done,
        )
        val controller = PetController(brain, FakeStt("¿jugamos?"), tts, texts, this)

        controller.onTalkPressed()
        advanceUntilIdle()

        val s = controller.state.value
        assertEquals(listOf("¡Claro!", "Vamos a jugar."), tts.spoken)
        assertEquals(Emotion.EXCITED, s.emotion)
        assertEquals(GameId.TIC_TAC_TOE, s.activeGame)
        assertEquals(PetPhase.IDLE, s.phase)
        assertEquals(listOf(Role.USER, Role.PET), s.history.map { it.role })
        assertEquals("¡Claro! Vamos a jugar.", s.history.last().text)
    }

    @Test
    fun networkFailureIsSpokenKindly() = runTest {
        val tts = FakeTts()
        val brain = PetBrain { flow { throw IllegalStateException("boom") } }
        val controller = PetController(brain, FakeStt(""), tts, texts, this)

        controller.onTextSubmitted("hola")
        advanceUntilIdle()

        assertEquals(Emotion.SAD, controller.state.value.emotion)
        assertEquals(1, tts.spoken.size)
        assertEquals(PetPhase.IDLE, controller.state.value.phase)
        assertEquals(emptyList(), controller.state.value.history) // el turno fallido no se reenvía al modelo
    }

    @Test
    fun backendErrorWithoutTextIsTranslatedLocally() = runTest {
        val tts = FakeTts()
        val controller = PetController(scripted(ChatEvent.Error("http_429", ""), ChatEvent.Done), FakeStt(""), tts, texts, this)
        controller.onTextSubmitted("hola")
        advanceUntilIdle()
        assertEquals("TOO_MANY_REQUESTS", controller.state.value.bubbleText) // PetTexts de prueba devuelve la clave
        assertEquals(1, tts.spoken.size)
    }

    @Test
    fun gameEventsUseLanguageNeutralFormat() = runTest {
        var sent: ChatRequest? = null
        val brain = PetBrain { req -> sent = req; flow { emit(ChatEvent.Done) } }
        val controller = PetController(brain, FakeStt(""), FakeTts(), texts, this)
        controller.onGameFinished(GameId.TIC_TAC_TOE, com.petpal.shared.domain.GameOutcome.USER_WON)
        advanceUntilIdle()
        assertEquals("[app_event] game=tic_tac_toe outcome=user_won", sent?.history?.last()?.text)
    }

    @Test
    fun historyIsCapped() = runTest {
        val controller = PetController(
            scripted(ChatEvent.TextDelta("ok."), ChatEvent.Done), FakeStt(""), FakeTts(), texts, this,
            com.petpal.shared.domain.PetConfig(maxHistoryTurns = 4),
        )
        repeat(5) { controller.onTextSubmitted("mensaje $it"); advanceUntilIdle() }
        assertEquals(4, controller.state.value.history.size)
    }
}
