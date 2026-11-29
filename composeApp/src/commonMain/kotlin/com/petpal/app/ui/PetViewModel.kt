package com.petpal.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.petpal.protocol.GameId
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.domain.PetBrain
import com.petpal.shared.domain.PetConfig
import com.petpal.shared.domain.PetTexts
import com.petpal.shared.domain.PetUiState
import com.petpal.shared.domain.SpeechToText
import com.petpal.shared.domain.TextToSpeech
import com.petpal.shared.presentation.PetController
import kotlinx.coroutines.flow.StateFlow

/**
 * Adapta [PetController] (lógica pura, compartida) al ciclo de vida de la UI:
 * sobrevive a rotaciones y cancela todo al cerrarse la pantalla.
 */
class PetViewModel(
    brain: PetBrain,
    stt: SpeechToText,
    private val tts: TextToSpeech,
    config: PetConfig,
    texts: PetTexts = ResourcePetTexts,
) : ViewModel() {

    private val controller = PetController(brain, stt, tts, texts, viewModelScope, config)

    val state: StateFlow<PetUiState> = controller.state

    fun onTalkPressed() = controller.onTalkPressed()
    fun onTextSubmitted(text: String) = controller.onTextSubmitted(text)
    fun onGameFinished(game: GameId, outcome: GameOutcome) = controller.onGameFinished(game, outcome)
    fun onGameClosed() = controller.onGameClosed()
    fun dismissNotice() = controller.dismissNotice()

    override fun onCleared() {
        tts.stop()
    }
}
