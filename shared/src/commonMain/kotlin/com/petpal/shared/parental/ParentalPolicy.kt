package com.petpal.shared.parental

import com.petpal.protocol.AgeBand
import com.petpal.protocol.GameId
import com.petpal.protocol.PetFeatures

/**
 * Ajustes de la «Zona para padres». Viven solo en el teléfono (privacidad desde el diseño): al
 * servidor solo viajan la lista cerrada [disabledFeatures] y la franja de edad [ageBand] (valor de una
 * lista cerrada), nunca otros datos del niño ni texto libre.
 */
data class ParentalPolicy(
    /** Minutos de uso al día; 0 = sin límite. Solo valores de [DAILY_LIMIT_OPTIONS]. */
    val dailyLimitMinutes: Int = 0,
    /** Juegos que los padres desactivaron (no aparecen en el menú ni los abre la IA). */
    val disabledGames: Set<GameId> = emptySet(),
    /** Si la mascota puede cantar. */
    val singingEnabled: Boolean = true,
    /**
     * Franja de edad para el contenido (PC-09). Por defecto la más estricta hasta que un adulto la
     * cambie; las franjas solo añaden restricciones sobre la base de seguridad del servidor.
     */
    val ageBand: AgeBand = AgeBand.STRICTEST,
) {
    fun isGameEnabled(game: GameId): Boolean = game !in disabledGames

    val enabledGames: List<GameId> get() = GameId.entries.filter(::isGameEnabled)

    /** Valores para `ChatRequest.disabledFeatures` (lista cerrada de [PetFeatures]). */
    val disabledFeatures: List<String>
        get() = (disabledGames.map { it.wireName } + listOfNotNull(PetFeatures.SINGING.takeUnless { singingEnabled })).sorted()

    companion object {
        /** Opciones del límite diario en minutos (0 = sin límite). */
        val DAILY_LIMIT_OPTIONS = listOf(0, 15, 30, 45, 60)

        /** Un valor guardado que no está en la lista (p. ej. de una versión futura) se trata como «sin límite». */
        fun normalizeLimit(minutes: Int): Int = minutes.takeIf { it in DAILY_LIMIT_OPTIONS } ?: 0
    }
}

/** Puerto: guarda los ajustes de padres en el teléfono (Android: preferencias privadas, sin copia de seguridad). */
interface ParentalStore {
    fun load(): ParentalPolicy
    fun save(policy: ParentalPolicy)

    /** Implementación en memoria (tests y plataformas sin almacenamiento). */
    class InMemory(private var policy: ParentalPolicy = ParentalPolicy()) : ParentalStore {
        override fun load(): ParentalPolicy = policy
        override fun save(policy: ParentalPolicy) { this.policy = policy }
    }
}
