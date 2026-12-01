package com.petpal.shared.domain

import com.petpal.protocol.ChatTurn
import com.petpal.protocol.Emotion
import com.petpal.protocol.GameId

/** Fase del ciclo conversacional. La UI anima a la mascota según la fase + emoción. */
enum class PetPhase { IDLE, LISTENING, THINKING, SPEAKING, SINGING }

data class PetUiState(
    val phase: PetPhase = PetPhase.IDLE,
    val emotion: Emotion = Emotion.HAPPY,
    /** Lo que el reconocedor va entendiendo mientras el usuario habla. */
    val partialTranscript: String = "",
    /** Texto de la burbuja de la mascota (respuesta actual o última). */
    val bubbleText: String = "",
    val activeGame: GameId? = null,
    val history: List<ChatTurn> = emptyList(),
    /** Aviso no bloqueante (p. ej. falta permiso de micrófono); la UI lo traduce. */
    val notice: PetMessage? = null,
    /**
     * Se acabó el tiempo diario que fijaron los padres: la mascota descansa, sin conversación ni
     * juegos hasta mañana o hasta que un adulto lo amplíe en la zona de padres.
     */
    val timeUp: Boolean = false,
)

data class PetConfig(
    /** Idioma BCP-47 del dispositivo: decide STT, voz TTS y el idioma de respuesta de la IA. */
    val locale: String = "en-US",
    /** Turnos que se envían al backend. Limita coste, latencia y exposición de datos. */
    val maxHistoryTurns: Int = 20,
    /**
     * Largo máximo de una respuesta de la mascota guardada en el historial (cuentos, letras de
     * canciones). Coincide con el límite por turno del servidor: uno antiguo rechaza la petición
     * entera si un turno lo supera.
     */
    val maxPetTurnChars: Int = 1000,
)

/** Resultado de una partida, que la app comunica a la mascota para que comente. */
enum class GameOutcome { USER_WON, PET_WON, DRAW, ABANDONED }
