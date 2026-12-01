package com.petpal.shared.presentation

import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.ChatTurn
import com.petpal.protocol.Emotion
import com.petpal.protocol.GameId
import com.petpal.protocol.PetPersonality
import com.petpal.protocol.Role
import com.petpal.shared.domain.AppEvent
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.domain.PetBrain
import com.petpal.shared.domain.PetConfig
import com.petpal.shared.domain.PetMessage
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.domain.PetTexts
import com.petpal.shared.domain.PetUiState
import com.petpal.shared.domain.PersonalityTraits
import com.petpal.shared.domain.SpeechToText
import com.petpal.shared.domain.SttFailure
import com.petpal.shared.domain.SttResult
import com.petpal.shared.domain.Song
import com.petpal.shared.domain.SongPerformer
import com.petpal.shared.domain.TextToSpeech
import com.petpal.shared.domain.VoiceStyle
import com.petpal.shared.parental.ParentalPolicy
import com.petpal.shared.speech.SentenceChunker
import com.petpal.shared.speech.SpeechText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Orquesta el ciclo de la mascota (flujo unidireccional, UDF):
 *
 *   IDLE ──hablar──▶ LISTENING ──frase──▶ THINKING ──1ª frase──▶ SPEAKING ──fin──▶ IDLE
 *     ▲                                        │ (tocar = interrumpir, "barge-in")    │
 *     └────────────────────────────────────────┴──────────────────────────────────────┘
 *
 * Toda la lógica es común (KMP) y no conoce Android ni ningún idioma concreto: recibe los
 * puertos y los textos localizados por constructor, lo que la hace testeable con dobles.
 */
class PetController(
    private val brain: PetBrain,
    private val stt: SpeechToText,
    private val tts: TextToSpeech,
    private val singer: SongPerformer,
    private val texts: PetTexts,
    private val scope: CoroutineScope,
    private val config: PetConfig = PetConfig(),
) {
    private val _state = MutableStateFlow(PetUiState())
    val state: StateFlow<PetUiState> = _state.asStateFlow()

    private var job: Job? = null

    /** Idioma activo (BCP-47). Puede cambiar en caliente sin perder la conversación. */
    private var locale: String = config.locale

    /** Cambia el idioma de escucha, voz y respuesta (p. ej. tras elegirlo en el menú de la app). */
    fun setLocale(tag: String) {
        locale = tag
    }

    /** Personalidad de la mascota elegida: cambia cómo habla la IA y el tono y la velocidad de la voz. */
    private var personality: PetPersonality? = null
    private var voice: VoiceStyle = VoiceStyle.NORMAL

    /** Se llama al elegir otra mascota; se aplica desde la siguiente frase. */
    fun setPersonality(value: PetPersonality?) {
        personality = value
        voice = PersonalityTraits.of(value).voice
    }

    /** Ajustes de padres: juegos y canto permitidos (se aplican también a lo que pida la IA). */
    private var policy: ParentalPolicy = ParentalPolicy()

    fun setParentalPolicy(value: ParentalPolicy) {
        policy = value
        // Un juego abierto que los padres acaban de desactivar se cierra.
        _state.value.activeGame?.let { game -> if (!value.isGameEnabled(game)) _state.update { it.copy(activeGame = null) } }
    }

    /**
     * Límite diario (PC-04). Al llegar, la mascota corta lo que esté haciendo, cierra el juego y se
     * despide con una frase local (sin IA); hasta que vuelva a haber tiempo no escucha, no envía
     * nada al servidor ni abre juegos.
     */
    fun setTimeUp(timeUp: Boolean) {
        if (timeUp == _state.value.timeUp) return
        if (!timeUp) {
            _state.update { it.copy(timeUp = false, bubbleText = "", emotion = Emotion.HAPPY) }
            return
        }
        interrupt()
        _state.update { it.copy(timeUp = true, activeGame = null, partialTranscript = "") }
        launchExclusive {
            val goodbye = texts.get(PetMessage.TIME_UP)
            _state.update { it.copy(bubbleText = goodbye, emotion = Emotion.SLEEPY, phase = PetPhase.SPEAKING) }
            try {
                tts.speak(SpeechText.sanitize(goodbye), locale, voice)
            } finally {
                _state.update { it.copy(phase = PetPhase.IDLE) }
            }
        }
    }

    /**
     * Botón principal: escuchar, terminar de escuchar o interrumpir a la mascota. Es la ÚNICA forma
     * de empezar a escuchar (PC-08): nunca al abrir la app ni al terminar una respuesta.
     */
    fun onTalkPressed() {
        if (_state.value.timeUp) return
        when (_state.value.phase) {
            PetPhase.IDLE -> startListening()
            PetPhase.LISTENING -> stt.stopListening()
            PetPhase.THINKING, PetPhase.SPEAKING, PetPhase.SINGING -> { interrupt(); startListening() }
        }
    }

    /** Entrada por texto (accesibilidad, entornos ruidosos, emulador sin micrófono). */
    fun onTextSubmitted(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || _state.value.timeUp) return
        launchExclusive { runTurn(clean) }
    }

    fun onGameFinished(game: GameId, outcome: GameOutcome, score: Int? = null, level: String? = null) {
        _state.update { it.copy(activeGame = null) }
        if (_state.value.timeUp) return // sin tiempo: nada se envía a la IA
        // Aviso de la app en formato neutro (independiente del idioma); el backend lo valida
        // y el system prompt indica a la mascota que no son palabras del usuario.
        launchExclusive { runTurn(AppEvent.gameFinished(game, outcome, score, level)) }
    }

    fun onGameClosed() = _state.update { it.copy(activeGame = null) }

    /** Abre un juego desde el menú de juegos (sin pasar por la IA); corta lo que la mascota esté diciendo. */
    fun openGame(game: GameId) {
        if (_state.value.timeUp || !policy.isGameEnabled(game)) return
        interrupt()
        _state.update { it.copy(activeGame = game) }
    }

    /**
     * Frase corta que la mascota dice dentro de un juego (p. ej. «¡Vaquerito!»). No pasa por la IA
     * ni entra en el historial; la fase SPEAKING anima la boca mientras suena. Suspende hasta
     * terminar de hablar (para llevar el ritmo, p. ej. sílaba a sílaba); otra frase la interrumpe.
     */
    suspend fun sayInGame(text: String, style: VoiceStyle = VoiceStyle.NORMAL) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        launchExclusive {
            _state.update { it.copy(phase = PetPhase.SPEAKING) }
            try {
                tts.speak(clean, locale, VoiceStyle(voice.pitch * style.pitch, voice.rate * style.rate))
            } finally {
                _state.update { it.copy(phase = PetPhase.IDLE) }
            }
        }.join()
    }

    fun dismissNotice() = _state.update { it.copy(notice = null) }

    fun interrupt() {
        job?.cancel()
        tts.stop()
        _state.update { it.copy(phase = PetPhase.IDLE, partialTranscript = "") }
    }

    private fun startListening() = launchExclusive {
        _state.update { it.copy(phase = PetPhase.LISTENING, partialTranscript = "", notice = null) }
        var finalText: String? = null
        stt.listen(locale).collect { result ->
            when (result) {
                is SttResult.Partial -> _state.update { it.copy(partialTranscript = result.text) }
                is SttResult.Final -> finalText = result.text
                is SttResult.Failure -> _state.update { it.copy(notice = noticeFor(result.reason)) }
            }
        }
        val text = finalText?.trim()
        if (text.isNullOrEmpty()) {
            _state.update { it.copy(phase = PetPhase.IDLE, partialTranscript = "") }
        } else {
            runTurn(text)
        }
    }

    /** Un turno completo: enviar al cerebro, hablar por frases mientras llega el stream, actualizar historial. */
    private suspend fun runTurn(userText: String) = coroutineScope {
        val history = trimHistory(_state.value.history + ChatTurn(Role.USER, userText))
        _state.update {
            it.copy(phase = PetPhase.THINKING, history = history, partialTranscript = "", bubbleText = "")
        }

        // Cola única de audio: frases y canciones suenan en el orden en que llegan.
        val speechQueue = Channel<Utterance>(Channel.UNLIMITED)
        val speaker = launch {
            for (item in speechQueue) {
                when (item) {
                    is Utterance.Say -> {
                        _state.update { it.copy(phase = PetPhase.SPEAKING) }
                        tts.speak(item.text, locale, voice)
                    }
                    is Utterance.Sing -> {
                        _state.update { it.copy(phase = PetPhase.SINGING) }
                        singer.perform(item.song, locale) { index ->
                            _state.update { it.copy(bubbleText = "♪ ${item.song.lines[index]} ♪") }
                        }
                    }
                }
            }
        }

        val chunker = SentenceChunker()
        val reply = StringBuilder()
        var pendingGame: GameId? = null
        var failed = false // los mensajes de error no se guardan como respuesta de la mascota

        suspend fun say(text: String) {
            val clean = SpeechText.sanitize(text)
            if (clean.isNotEmpty()) speechQueue.send(Utterance.Say(clean))
        }

        suspend fun fail(message: String) {
            failed = true
            _state.update { it.copy(bubbleText = message, emotion = Emotion.SAD) }
            say(message)
        }

        var finished = false
        try {
            try {
                val request = ChatRequest(
                    history = history, locale = locale, personality = personality?.wireName,
                    // Solo listas cerradas: lo desactivado por los padres y la franja de edad; nada más del niño.
                    disabledFeatures = policy.disabledFeatures,
                    ageBand = policy.ageBand.wireName,
                )
                brain.chat(request).collect { event ->
                    when (event) {
                        is ChatEvent.TextDelta -> {
                            reply.append(event.text)
                            _state.update { it.copy(bubbleText = reply.toString().trim()) }
                            chunker.push(event.text).forEach { say(it) }
                        }
                        is ChatEvent.EmotionChanged -> _state.update { it.copy(emotion = event.emotion) }
                        // Un aviso automático de la app (p. ej. "juego cerrado") nunca abre un juego: solo el usuario.
                        // Defensa en profundidad: un juego desactivado por los padres no se abre aunque llegue.
                        is ChatEvent.StartGame ->
                            if (!userText.startsWith(AppEvent.TAG) && policy.isGameEnabled(event.game)) pendingGame = event.game
                        is ChatEvent.Sing -> if (policy.singingEnabled) {
                            // Lo dicho antes ("¡Allá va mi canción!") suena primero; luego la canción.
                            chunker.flush()?.let { say(it) }
                            val song = Song(event.title, event.lines)
                            speechQueue.send(Utterance.Sing(song))
                            // Queda en el historial para que la IA sepa qué cantó (y no se repita).
                            reply.append("\n♪ ").append(song.title).append(": ").append(song.lines.joinToString(" / "))
                        }
                        // El backend ya localiza su mensaje; si no trae, usamos el texto local según el código.
                        is ChatEvent.Error -> fail(event.userMessage.ifBlank { texts.get(messageForError(event.code)) })
                        ChatEvent.Done -> Unit
                    }
                }
                chunker.flush()?.let { say(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fail(texts.get(PetMessage.OFFLINE))
            } finally {
                speechQueue.close()
            }

            speaker.join() // la mascota termina de hablar antes de abrir el juego
            finished = true
        } finally {
            // También si el niño interrumpe («Me toca»): lo ya dicho o cantado queda en el historial.
            // Si no, la IA vería su petición sin respuesta (p. ej. «cántame algo») y la repetiría.
            val replyText = reply.toString().trim().take(config.maxPetTurnChars)
            val newHistory = when {
                replyText.isNotEmpty() -> trimHistory(history + ChatTurn(Role.PET, replyText))
                // Turno fallido o interrumpido antes de decir nada: se descarta el intercambio incompleto.
                failed || !finished -> history.dropLast(1)
                else -> history
            }
            _state.update {
                when {
                    finished -> it.copy(
                        phase = PetPhase.IDLE, history = newHistory,
                        activeGame = if (it.timeUp) null else pendingGame ?: it.activeGame,
                    )
                    // Interrumpido: el turno nuevo ya controla la fase; solo se corrige el historial si nadie lo cambió.
                    it.history == history -> it.copy(history = newHistory)
                    else -> it
                }
            }
        }
    }

    /** Elemento de la cola de audio de un turno. */
private sealed interface Utterance {
    data class Say(val text: String) : Utterance
    data class Sing(val song: Song) : Utterance
}

/** Recorta el historial y garantiza que empiece por un turno del usuario (lo exige la API del modelo). */
    private fun trimHistory(turns: List<ChatTurn>): List<ChatTurn> =
        turns.takeLast(config.maxHistoryTurns).dropWhile { it.role != Role.USER }

    /** Garantiza un solo turno activo: lanzar uno nuevo cancela el anterior. */
    private fun launchExclusive(block: suspend CoroutineScope.() -> Unit): Job {
        job?.cancel()
        tts.stop()
        return scope.launch(block = block).also { job = it }
    }

    private fun noticeFor(reason: SttFailure): PetMessage? = when (reason) {
        SttFailure.NO_PERMISSION -> PetMessage.NEED_MIC
        SttFailure.NOT_AVAILABLE -> PetMessage.NO_STT
        SttFailure.NETWORK -> PetMessage.OFFLINE
        SttFailure.NO_MATCH -> PetMessage.DIDNT_HEAR
        SttFailure.UNKNOWN -> PetMessage.DIDNT_HEAR // nunca fallar en silencio
    }

    private fun messageForError(code: String): PetMessage = when (code) {
        "http_429" -> PetMessage.TOO_MANY_REQUESTS
        "http_401", "http_403" -> PetMessage.NOT_AUTHORIZED
        else -> PetMessage.GENERIC_ERROR
    }
}
