package com.petpal.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.petpal.protocol.GameId
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.domain.GameSound
import com.petpal.shared.domain.GameSounds
import com.petpal.app.ui.games.readLocalWords
import com.petpal.shared.games.lettercake.LetterCakeWordBank
import com.petpal.shared.domain.PetBrain
import com.petpal.shared.domain.PetConfig
import com.petpal.shared.domain.PetTexts
import com.petpal.shared.domain.PetUiState
import com.petpal.shared.domain.SongPerformer
import com.petpal.shared.domain.SpeechToText
import com.petpal.shared.domain.TextToSpeech
import com.petpal.shared.domain.VoiceStyle
import com.petpal.shared.presentation.PetController
import com.petpal.shared.skins.PetCatalog
import com.petpal.shared.skins.PetSkin
import com.petpal.shared.skins.SkinStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Catálogo de aspectos y el aspecto elegido (null mientras carga). */
data class SkinsUiState(val catalog: PetCatalog? = null, val selected: PetSkin? = null)

/**
 * Adapta [PetController] (lógica pura, compartida) al ciclo de vida de la UI:
 * sobrevive a rotaciones y cancela todo al cerrarse la pantalla. También gestiona el
 * aspecto de la mascota (catálogo + elección guardada en el dispositivo).
 */
class PetViewModel(
    brain: PetBrain,
    stt: SpeechToText,
    private val tts: TextToSpeech,
    singer: SongPerformer,
    config: PetConfig,
    private val skinStore: SkinStore,
    catalogLoader: suspend () -> PetCatalog,
    texts: PetTexts = ResourcePetTexts,
    private val gameSounds: GameSounds = GameSounds.None,
    private val themeStore: ThemeStore = ThemeStore.InMemory,
    /** Palabras de «Pastel de letras»: nuevas del servidor si las hay, si no la lista local. */
    val letterCakeWords: LetterCakeWordBank = LetterCakeWordBank(::readLocalWords),
) : ViewModel() {

    private val controller = PetController(brain, stt, tts, singer, texts, viewModelScope, config)

    val state: StateFlow<PetUiState> = controller.state

    private val _skins = MutableStateFlow(SkinsUiState())
    val skins: StateFlow<SkinsUiState> = _skins.asStateFlow()

    private val _theme = MutableStateFlow(AppTheme.fromId(themeStore.load()))
    /** Tema visual elegido (se recuerda en el dispositivo). */
    val theme: StateFlow<AppTheme> = _theme.asStateFlow()

    init {
        viewModelScope.launch {
            val catalog = catalogLoader()
            val selected = catalog.find(skinStore.load()) ?: catalog.defaultPet
            controller.setPersonality(selected.petPersonality)
            _skins.value = SkinsUiState(catalog, selected)
        }
    }

    fun onTalkPressed() = controller.onTalkPressed()
    fun onTextSubmitted(text: String) = controller.onTextSubmitted(text)
    fun onGameFinished(game: GameId, outcome: GameOutcome, score: Int? = null, level: String? = null) =
        controller.onGameFinished(game, outcome, score, level)
    fun onGameClosed() = controller.onGameClosed()
    fun openGame(game: GameId) = controller.openGame(game)
    fun playSound(sound: GameSound) = gameSounds.play(sound)
    suspend fun sayInGame(text: String, style: VoiceStyle = VoiceStyle.NORMAL) = controller.sayInGame(text, style)
    fun dismissNotice() = controller.dismissNotice()
    fun setLocale(tag: String) = controller.setLocale(tag)

    fun selectSkin(id: String) {
        val skin = _skins.value.catalog?.find(id) ?: return
        skinStore.save(id)
        // Cada mascota habla a su manera: la IA y la voz cambian desde la siguiente frase.
        controller.setPersonality(skin.petPersonality)
        _skins.update { it.copy(selected = skin) }
    }

    fun selectTheme(theme: AppTheme) {
        themeStore.save(theme.id)
        _theme.value = theme
    }

    override fun onCleared() {
        tts.stop()
    }
}
