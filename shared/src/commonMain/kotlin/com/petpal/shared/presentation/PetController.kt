package com.petpal.shared.presentation

import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.ChatTurn
import com.petpal.protocol.Emotion
import com.petpal.protocol.GameId
import com.petpal.protocol.Role
import com.petpal.shared.domain.AppEvent
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.domain.PetBrain
import com.petpal.shared.domain.PetConfig
import com.petpal.shared.domain.PetMessage
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.domain.PetTexts
import com.petpal.shared.domain.PetUiState
import com.petpal.shared.domain.SpeechToText
import com.petpal.shared.domain.SttFailure
import com.petpal.shared.domain.SttResult
import com.petpal.shared.domain.TextToSpeech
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
    private val texts: PetTexts,
    private val scope: CoroutineScope,
    private val config: PetConfig = PetConfig(),
) {
    private val _state = MutableStateFlow(PetUiState())
    val state: StateFlow<PetUiState> = _state.asStateFlow()

    private var job: Job? = null

    /** Botón principal: escuchar, terminar de escuchar o interrumpir a la mascota. */
    fun onTalkPressed() {
        when (_state.value.phase) {
            PetPhase.IDLE -> startListening()
            PetPhase.LISTENING -> stt.stopListening()
            PetPhase.THINKING, PetPhase.SPEAKING -> { interrupt(); startListening() }
        }
    }

    /** Entrada por texto (accesibilidad, entornos ruidosos, emulador sin micrófono). */
    fun onTextSubmitted(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        launchExclusive { runTurn(clean) }
    }

    fun onGameFinished(game: GameId, outcome: GameOutcome) {
        _state.update { it.copy(activeGame = null) }
        // Aviso de la app en formato neutro (independiente del idioma); el backend lo valida
        // y el system prompt indica a la mascota que no son palabras del usuario.
        launchExclusive { runTurn(AppEvent.gameFinished(game, outcome)) }
    }

    fun onGameClosed() = _state.update { it.copy(activeGame = null) }

    fun dismissNotice() = _state.update { it.copy(notice = null) }

    fun interrupt() {
        job?.cancel()
        tts.stop()
        _state.update { it.copy(phase = PetPhase.IDLE, partialTranscript = "") }
    }

    private fun startListening() = launchExclusive {
        _state.update { it.copy(phase = PetPhase.LISTENING, partialTranscript = "", notice = null) }
        var finalText: String? = null
        stt.listen(config.locale).collect { result ->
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

        val speechQueue = Channel<String>(Channel.UNLIMITED)
        val speaker = launch {
            for (sentence in speechQueue) {
                _state.update { it.copy(phase = PetPhase.SPEAKING) }
                tts.speak(sentence, config.locale)
            }
        }

        val chunker = SentenceChunker()
        val reply = StringBuilder()
        var pendingGame: GameId? = null
        var failed = false // los mensajes de error no se guardan como respuesta de la mascota

        suspend fun say(text: String) {
            val clean = SpeechText.sanitize(text)
            if (clean.isNotEmpty()) speechQueue.send(clean)
        }

        suspend fun fail(message: String) {
            failed = true
            _state.update { it.copy(bubbleText = message, emotion = Emotion.SAD) }
            say(message)
        }

        try {
            brain.chat(ChatRequest(history = history, locale = config.locale)).collect { event ->
                when (event) {
                    is ChatEvent.TextDelta -> {
                        reply.append(event.text)
                        _state.update { it.copy(bubbleText = reply.toString().trim()) }
                        chunker.push(event.text).forEach { say(it) }
                    }
                    is ChatEvent.EmotionChanged -> _state.update { it.copy(emotion = event.emotion) }
                    is ChatEvent.StartGame -> pendingGame = event.game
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
        val replyText = reply.toString().trim()
        _state.update {
            it.copy(
                phase = PetPhase.IDLE,
                history = when {
                    // Turno fallido: se descarta para no enviar al modelo un intercambio incompleto.
                    failed && replyText.isEmpty() -> history.dropLast(1)
                    replyText.isEmpty() -> history
                    else -> trimHistory(history + ChatTurn(Role.PET, replyText))
                },
                activeGame = pendingGame ?: it.activeGame,
            )
        }
    }

    /** Recorta el historial y garantiza que empiece por un turno del usuario (lo exige la API del modelo). */
    private fun trimHistory(turns: List<ChatTurn>): List<ChatTurn> =
        turns.takeLast(config.maxHistoryTurns).dropWhile { it.role != Role.USER }

    /** Garantiza un solo turno activo: lanzar uno nuevo cancela el anterior. */
    private fun launchExclusive(block: suspend CoroutineScope.() -> Unit) {
        job?.cancel()
        tts.stop()
        job = scope.launch(block = block)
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
