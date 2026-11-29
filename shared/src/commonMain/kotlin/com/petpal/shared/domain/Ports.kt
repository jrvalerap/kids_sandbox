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
    /** Habla [text] y suspende hasta terminar. Cancelar la corrutina detiene el audio. */
    suspend fun speak(text: String, locale: String)

    /** Detiene inmediatamente cualquier audio en curso. */
    fun stop()
}
