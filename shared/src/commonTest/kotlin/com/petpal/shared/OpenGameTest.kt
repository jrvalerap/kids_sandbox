package com.petpal.shared

import com.petpal.protocol.ChatRequest
import com.petpal.protocol.GameId
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.domain.PetBrain
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.domain.PetTexts
import com.petpal.shared.domain.SongPerformer
import com.petpal.shared.domain.SpeechToText
import com.petpal.shared.domain.SttResult
import com.petpal.shared.domain.TextToSpeech
import com.petpal.shared.domain.VoiceStyle
import com.petpal.shared.presentation.PetController
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Abrir un juego desde el menú de juegos (sin la IA) y avisar del resultado al cerrarlo. */
class OpenGameTest {
    private object SilentTts : TextToSpeech {
        override suspend fun speak(text: String, locale: String, style: VoiceStyle) {}
        override fun stop() {}
    }
    private object NoStt : SpeechToText {
        override fun listen(locale: String): Flow<SttResult> = emptyFlow()
        override fun stopListening() {}
    }

    @Test
    fun menuOpensGameWithoutCallingTheBrainAndReportsTheOutcome() = runTest {
        val sent = mutableListOf<ChatRequest>()
        val brain = PetBrain { req -> sent += req; flow { emit(com.petpal.protocol.ChatEvent.Done) } }
        val controller = PetController(brain, NoStt, SilentTts, SongPerformer { _, _, _ -> }, PetTexts { it.name }, this)
        controller.openGame(GameId.LETTER_CAKE)
        advanceUntilIdle()
        assertEquals(GameId.LETTER_CAKE, controller.state.value.activeGame)
        assertEquals(PetPhase.IDLE, controller.state.value.phase)
        assertEquals(0, sent.size, "Abrir desde el menú no llama a la IA")
        controller.onGameFinished(GameId.LETTER_CAKE, GameOutcome.USER_WON)
        advanceUntilIdle()
        assertEquals(null, controller.state.value.activeGame)
        assertEquals("[app_event] game=letter_cake outcome=user_won", sent.single().history.last().text)
    }
}
