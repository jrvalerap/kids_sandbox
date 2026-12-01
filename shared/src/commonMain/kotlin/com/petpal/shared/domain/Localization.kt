package com.petpal.shared.domain

import com.petpal.protocol.GameId

/**
 * Mensajes propios de la app (no generados por la IA). El dominio solo maneja claves;
 * cada plataforma los traduce con sus recursos (ver composeResources/values-*).
 */
enum class PetMessage {
    GREETING,
    OFFLINE,
    NEED_MIC,
    NO_STT,
    DIDNT_HEAR,
    TOO_MANY_REQUESTS,
    NOT_AUTHORIZED,
    GENERIC_ERROR,
    /** Despedida local al llegar al límite diario (sin IA). */
    TIME_UP,
    /** Aviso hablado de la puerta parental: «pide ayuda a un adulto» (para niños que no leen). */
    ASK_GROWN_UP,
}

/** Puerto de localización: resuelve una clave al texto en el idioma activo. */
fun interface PetTexts {
    suspend fun get(message: PetMessage): String
}

/**
 * Avisos de la app hacia la mascota en un formato neutro y estricto, independiente del idioma.
 * El backend valida el formato exacto (un usuario no puede hacerse pasar por la app).
 */
object AppEvent {
    const val TAG = "[app_event]"

    /**
     * [score] (opcional) es la puntuación de los juegos por puntos (globos, cazar, mates) y
     * [level] (opcional) el nivel de dificultad elegido (`easy`, `normal`, `hard`).
     */
    fun gameFinished(game: GameId, outcome: GameOutcome, score: Int? = null, level: String? = null): String =
        "$TAG game=${game.wireName} outcome=${outcome.wireName}" +
            (score?.let { " score=${it.coerceIn(0, 999)}" } ?: "") +
            (level?.takeIf { it.matches(Regex("[a-z]{1,10}")) }?.let { " level=$it" } ?: "")
}

val GameOutcome.wireName: String get() = name.lowercase()
