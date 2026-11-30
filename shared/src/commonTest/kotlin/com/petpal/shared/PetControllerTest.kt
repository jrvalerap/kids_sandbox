package com.petpal.shared

import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.Emotion
import com.petpal.protocol.GameId
import com.petpal.protocol.Role
import com.petpal.shared.domain.PetBrain
import com.petpal.shared.domain.PetTexts
import com.petpal.shared.domain.SongPerformer
import com.petpal.shared.domain.VoiceStyle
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
    private val noSinger = SongPerformer { _, _, _ -> }

    private class FakeTts : TextToSpeech {
        val spoken = mutableListOf<String>()
        val styles = mutableListOf<VoiceStyle>()
        override suspend fun speak(text: String, locale: String, style: VoiceStyle) { spoken += text; styles += style }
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
        val controller = PetController(brain, FakeStt("¿jugamos?"), tts, noSinger, texts, this)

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
        val controller = PetController(brain, FakeStt(""), tts, noSinger, texts, this)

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
        val controller = PetController(scripted(ChatEvent.Error("http_429", ""), ChatEvent.Done), FakeStt(""), tts, noSinger, texts, this)
        controller.onTextSubmitted("hola")
        advanceUntilIdle()
        assertEquals("TOO_MANY_REQUESTS", controller.state.value.bubbleText) // PetTexts de prueba devuelve la clave
        assertEquals(1, tts.spoken.size)
    }

    @Test
    fun sayInGameSpeaksWithoutCallingTheBrainOrTouchingHistory() = runTest {
        var calls = 0
        val brain = PetBrain { _ -> calls++; flow { emit(ChatEvent.Done) } }
        val tts = FakeTts()
        val controller = PetController(brain, FakeStt(""), tts, noSinger, texts, this)
        controller.sayInGame("¡Vaquerito!")
        advanceUntilIdle()
        assertEquals(listOf("¡Vaquerito!"), tts.spoken)
        assertEquals(0, calls)
        assertEquals(PetPhase.IDLE, controller.state.value.phase)
        assertEquals(emptyList(), controller.state.value.history)
        controller.onGameFinished(GameId.VAQUERITO, com.petpal.shared.domain.GameOutcome.PET_WON)
        advanceUntilIdle()
        assertEquals(1, calls)
    }

    @Test
    fun gameEventsUseLanguageNeutralFormat() = runTest {
        var sent: ChatRequest? = null
        val brain = PetBrain { req -> sent = req; flow { emit(ChatEvent.Done) } }
        val controller = PetController(brain, FakeStt(""), FakeTts(), noSinger, texts, this)
        controller.onGameFinished(GameId.TIC_TAC_TOE, com.petpal.shared.domain.GameOutcome.USER_WON)
        advanceUntilIdle()
        assertEquals("[app_event] game=tic_tac_toe outcome=user_won", sent?.history?.last()?.text)
    }

    @Test
    fun historyIsCapped() = runTest {
        val controller = PetController(
            scripted(ChatEvent.TextDelta("ok."), ChatEvent.Done), FakeStt(""), FakeTts(), noSinger, texts, this,
            com.petpal.shared.domain.PetConfig(maxHistoryTurns = 4),
        )
        repeat(5) { controller.onTextSubmitted("mensaje $it"); advanceUntilIdle() }
        assertEquals(4, controller.state.value.history.size)
    }
}

class PetControllerLocaleTest {
    @Test
    fun localeChangeAppliesToNextRequest() = kotlinx.coroutines.test.runTest {
        var sent: com.petpal.protocol.ChatRequest? = null
        val brain = com.petpal.shared.domain.PetBrain { req -> sent = req; kotlinx.coroutines.flow.flow { emit(com.petpal.protocol.ChatEvent.Done) } }
        val stt = object : com.petpal.shared.domain.SpeechToText {
            override fun listen(locale: String) = kotlinx.coroutines.flow.emptyFlow<com.petpal.shared.domain.SttResult>()
            override fun stopListening() {}
        }
        val tts = object : com.petpal.shared.domain.TextToSpeech {
            override suspend fun speak(text: String, locale: String, style: com.petpal.shared.domain.VoiceStyle) {}
            override fun stop() {}
        }
        val controller = com.petpal.shared.presentation.PetController(
            brain, stt, tts, com.petpal.shared.domain.SongPerformer { _, _, _ -> }, com.petpal.shared.domain.PetTexts { it.name }, this,
            com.petpal.shared.domain.PetConfig(locale = "es-ES"),
        )
        controller.setLocale("en-US")
        controller.onTextSubmitted("hi")
        advanceUntilIdle()
        assertEquals("en-US", sent?.locale)
    }
}

class NoGameAfterAppEventTest {
    @Test
    fun closingAGameDoesNotReopenIt() = kotlinx.coroutines.test.runTest {
        // El cerebro intenta abrir un juego al recibir el aviso de "juego abandonado".
        val brain = com.petpal.shared.domain.PetBrain {
            kotlinx.coroutines.flow.flow {
                emit(com.petpal.protocol.ChatEvent.TextDelta("¡Otra vez!"))
                emit(com.petpal.protocol.ChatEvent.StartGame(com.petpal.protocol.GameId.TIC_TAC_TOE))
                emit(com.petpal.protocol.ChatEvent.Done)
            }
        }
        val stt = object : com.petpal.shared.domain.SpeechToText {
            override fun listen(locale: String) = kotlinx.coroutines.flow.emptyFlow<com.petpal.shared.domain.SttResult>()
            override fun stopListening() {}
        }
        val tts = object : com.petpal.shared.domain.TextToSpeech {
            override suspend fun speak(text: String, locale: String, style: com.petpal.shared.domain.VoiceStyle) {}
            override fun stop() {}
        }
        val controller = com.petpal.shared.presentation.PetController(
            brain, stt, tts, com.petpal.shared.domain.SongPerformer { _, _, _ -> }, com.petpal.shared.domain.PetTexts { it.name }, this,
        )
        controller.onGameFinished(com.petpal.protocol.GameId.TIC_TAC_TOE, com.petpal.shared.domain.GameOutcome.ABANDONED)
        advanceUntilIdle()
        assertEquals(null, controller.state.value.activeGame)

        // En cambio, si el usuario lo pide, sí se abre.
        controller.onTextSubmitted("¿jugamos?")
        advanceUntilIdle()
        assertEquals(com.petpal.protocol.GameId.TIC_TAC_TOE, controller.state.value.activeGame)
    }
}
