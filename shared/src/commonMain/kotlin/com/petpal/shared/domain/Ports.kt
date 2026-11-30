package com.petpal.shared.domain

import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import kotlinx.coroutines.flow.Flow

/*
 * Puertos (interfaces) del dominio. La lógica de la mascota depende SOLO de estas
 * abstracciones; cada plataforma aporta su implementación (adaptadores):
 *   Android: SpeechRecognizer / TextToSpeech nativos.   iOS (futuro): SFSpeechRecognizer / AVSpeechSynthesizer.
 * Esto permite cambiar de proveedor de voz o de IA sin tocar la lógica ni la UI.
 */

/** "Cerebro" de la mascota: envía la conversación y recibe eventos en streaming. */
fun interface PetBrain {
    fun chat(request: ChatRequest): Flow<ChatEvent>
}

/** Voz a texto. */
interface SpeechToText {
    /** Escucha una frase: emite resultados parciales y termina tras [SttResult.Final] o [SttResult.Failure]. */
    fun listen(locale: String): Flow<SttResult>

    /** Pide terminar la escucha ya (el flujo emitirá el resultado final disponible). */
    fun stopListening()
}

sealed interface SttResult {
    data class Partial(val text: String) : SttResult
    data class Final(val text: String) : SttResult
    data class Failure(val reason: SttFailure) : SttResult
}

enum class SttFailure { NO_PERMISSION, NO_MATCH, NOT_AVAILABLE, NETWORK, UNKNOWN }

/** Texto a voz. */
interface TextToSpeech {
    /** Habla [text] con el [style] indicado y suspende hasta terminar. Cancelar la corrutina detiene el audio. */
    suspend fun speak(text: String, locale: String, style: VoiceStyle = VoiceStyle.NORMAL)

    /** Detiene inmediatamente cualquier audio en curso. */
    fun stop()
}

/** Tono y velocidad de la voz (1.0 = normal). Permite "cantar" con un TTS que solo sabe hablar. */
data class VoiceStyle(val pitch: Float = 1f, val rate: Float = 1f) {
    companion object {
        val NORMAL = VoiceStyle()
    }
}

/** Música de fondo (p. ej. una melodía sintetizada en el dispositivo). */
interface BackgroundMusic {
    fun start()
    fun stop()
}

/** Canción de la mascota (letra original generada por la IA). */
data class Song(val title: String, val lines: List<String>)

/**
 * Interpreta una canción. La implementación actual "canta" con TTS melódico + música
 * ([com.petpal.shared.speech.MelodicSongPerformer]); se puede sustituir por canto real
 * (audio pregrabado o voz cantada sintética) sin tocar el resto de la app.
 */
fun interface SongPerformer {
    /** Canta [song] y suspende hasta terminar. [onLine] avisa del verso que suena. Cancelable. */
    suspend fun perform(song: Song, locale: String, onLine: (index: Int) -> Unit)
}
