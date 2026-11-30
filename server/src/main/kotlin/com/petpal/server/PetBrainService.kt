package com.petpal.server

import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import kotlinx.coroutines.flow.Flow

/**
 * "Cerebro" de la mascota: recibe una petición ya validada y emite eventos en streaming.
 * La implementación real es [ClaudePetBrain]; los tests usan un fake.
 *
 * Contrato: el flujo termina con [ChatEvent.Done] o con [ChatEvent.Error]; los errores
 * esperables se emiten como eventos, no como excepciones.
 */
interface PetBrainService {
    fun reply(request: ChatRequest): Flow<ChatEvent>

    /** Preparación opcional al arrancar (p. ej. cargar un modelo local). Por defecto no hace nada. */
    suspend fun warmUp() {}
}
