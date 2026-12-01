package com.petpal.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.petpal.protocol.AgeBand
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
import com.petpal.shared.domain.PetMessage
import com.petpal.shared.parental.Clock
import com.petpal.shared.parental.DailyLimit
import com.petpal.shared.parental.GateResult
import com.petpal.shared.parental.GateState
import com.petpal.shared.parental.ParentalGateChallenge
import com.petpal.shared.parental.ParentalPolicy
import com.petpal.shared.parental.ParentalStore
import com.petpal.shared.parental.ScreenTime
import com.petpal.shared.parental.UsageStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Pantallas «de adultos» que se abren tras pasar la puerta parental (PC-01). */
enum class ParentalArea { PARENTS, LANGUAGE, THEME, SERVER }

/** Puerta parental en curso: a qué área lleva y la pregunta actual. */
data class GateUiState(val area: ParentalArea, val gate: GateState)

/** Estado de la zona para padres (UDF: la UI solo lo lee). */
data class ParentalUiState(
    val policy: ParentalPolicy = ParentalPolicy(),
    /** Minutos de uso hoy (solo para mostrarlos a los padres). */
    val usedMinutesToday: Int = 0,
    val timeUp: Boolean = false,
    /** Puerta parental abierta; null = ninguna. */
    val gate: GateUiState? = null,
    /** Área de adultos abierta tras pasar la puerta; null = ninguna. */
    val openArea: ParentalArea? = null,
)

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
    private val texts: PetTexts = ResourcePetTexts,
    private val gameSounds: GameSounds = GameSounds.None,
    private val themeStore: ThemeStore = ThemeStore.InMemory,
    /** Palabras de «Pastel de letras»: nuevas del servidor si las hay, si no la lista local. */
    val letterCakeWords: LetterCakeWordBank = LetterCakeWordBank(::readLocalWords),
    /** Ajustes de padres y uso del día (en el teléfono). */
    private val parentalStore: ParentalStore = ParentalStore.InMemory(),
    usageStore: UsageStore = UsageStore.InMemory(),
    clock: Clock = Clock.WithoutCalendar,
    private val random: Random = Random.Default,
) : ViewModel() {

    private val controller = PetController(brain, stt, tts, singer, texts, viewModelScope, config)

    val state: StateFlow<PetUiState> = controller.state

    private val _skins = MutableStateFlow(SkinsUiState())
    val skins: StateFlow<SkinsUiState> = _skins.asStateFlow()

    private val _theme = MutableStateFlow(AppTheme.fromId(themeStore.load()))
    /** Tema visual elegido (se recuerda en el dispositivo). */
    val theme: StateFlow<AppTheme> = _theme.asStateFlow()

    private val screenTime = ScreenTime(clock, usageStore)
    private val _parental = MutableStateFlow(ParentalUiState(policy = parentalStore.load()))
    /** Zona para padres: ajustes, uso de hoy, puerta parental y área abierta. */
    val parental: StateFlow<ParentalUiState> = _parental.asStateFlow()
    private var ticker: Job? = null

    init {
        controller.setParentalPolicy(_parental.value.policy)
        refreshTime()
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

    // ---------- Límite diario (PC-04) ----------

    /** La app pasa a primer plano: empieza a contar el tiempo y lo comprueba cada poco. */
    fun onForeground() {
        screenTime.onForeground()
        ticker?.cancel()
        ticker = viewModelScope.launch {
            while (isActive) {
                refreshTime()
                delay(TICK_MILLIS)
            }
        }
    }

    /** La app pasa a segundo plano: deja de contar. */
    fun onBackground() {
        ticker?.cancel()
        ticker = null
        screenTime.onBackground()
        refreshTime()
    }

    private fun refreshTime() {
        val policy = _parental.value.policy
        val timeUp = screenTime.isTimeUp(policy)
        controller.setTimeUp(timeUp)
        _parental.update {
            it.copy(timeUp = timeUp, usedMinutesToday = DailyLimit.usedMinutes(screenTime.current, screenTime.today))
        }
    }

    // ---------- Puerta parental (PC-01) ----------

    /** Pide abrir un área de adultos: primero la puerta parental, con el aviso hablado para niños que no leen. */
    fun requestArea(area: ParentalArea) {
        _parental.update { it.copy(gate = GateUiState(area, ParentalGateChallenge.start(random)), openArea = null) }
        viewModelScope.launch { controller.sayInGame(texts.get(PetMessage.ASK_GROWN_UP)) }
    }

    fun submitGateAnswer(answer: String) {
        val current = _parental.value.gate ?: return
        when (val result = ParentalGateChallenge.submit(current.gate, answer, random)) {
            GateResult.Passed -> _parental.update { it.copy(gate = null, openArea = current.area) }
            is GateResult.Retry -> _parental.update { it.copy(gate = current.copy(gate = result.state)) }
        }
    }

    fun newGateQuestion() = _parental.update { state ->
        val gate = state.gate ?: return@update state
        state.copy(gate = gate.copy(gate = GateState(ParentalGateChallenge.newQuestion(gate.gate.question, random))))
    }

    fun cancelGate() = _parental.update { it.copy(gate = null) }

    fun closeArea() = _parental.update { it.copy(openArea = null) }

    // ---------- Ajustes de padres (solo con el área PARENTS abierta) ----------

    private fun updatePolicy(change: (ParentalPolicy) -> ParentalPolicy) {
        if (_parental.value.openArea != ParentalArea.PARENTS) return // solo tras pasar la puerta
        val policy = change(_parental.value.policy)
        parentalStore.save(policy)
        controller.setParentalPolicy(policy)
        _parental.update { it.copy(policy = policy) }
        refreshTime()
    }

    fun setDailyLimit(minutes: Int) = updatePolicy { it.copy(dailyLimitMinutes = ParentalPolicy.normalizeLimit(minutes)) }

    fun setGameEnabled(game: GameId, enabled: Boolean) =
        updatePolicy { it.copy(disabledGames = if (enabled) it.disabledGames - game else it.disabledGames + game) }

    fun setSingingEnabled(enabled: Boolean) = updatePolicy { it.copy(singingEnabled = enabled) }

    /** Franja de edad para el contenido (PC-09); solo valores de la lista cerrada [AgeBand]. */
    fun setAgeBand(band: AgeBand) = updatePolicy { it.copy(ageBand = band) }

    /** Un adulto da tiempo extra hoy. */
    fun grantExtraTime(minutes: Int) {
        if (_parental.value.openArea != ParentalArea.PARENTS) return
        screenTime.grantExtra(_parental.value.policy, minutes)
        refreshTime()
    }

    /** Un adulto quita el límite hasta mañana. */
    fun unlockToday() {
        if (_parental.value.openArea != ParentalArea.PARENTS) return
        screenTime.unlockToday()
        refreshTime()
    }

    override fun onCleared() {
        tts.stop()
    }

    private companion object {
        /** Cada cuánto se suma el uso y se comprueba el límite. */
        const val TICK_MILLIS = 15_000L
    }
}
