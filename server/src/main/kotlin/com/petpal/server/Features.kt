package com.petpal.server

import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.GameId
import com.petpal.protocol.PetFeatures

/**
 * Lo que la mascota puede ofrecer en una petición según lo que los padres desactivaron en el
 * teléfono (control parental PC-07). Sale solo de la lista cerrada [PetFeatures] (ya validada en
 * [ChatValidation]): nunca hay texto libre del cliente en el prompt.
 */
data class FeatureSet(val games: List<GameId>, val singing: Boolean) {

    /** true si no hay nada desactivado (persona y herramientas estáticas, con caché). */
    val isDefault: Boolean get() = singing && games.size == GameId.entries.size

    /** Defensa en profundidad: un juego o canto desactivado no llega a la app aunque el modelo lo pida. */
    fun allows(event: ChatEvent): Boolean = when (event) {
        is ChatEvent.StartGame -> event.game in games
        is ChatEvent.Sing -> singing
        else -> true
    }

    companion object {
        val ALL = FeatureSet(GameId.entries.toList(), singing = true)

        fun of(request: ChatRequest): FeatureSet {
            val disabled = PetFeatures.sanitize(request.disabledFeatures).toSet()
            if (disabled.isEmpty()) return ALL
            return FeatureSet(
                games = GameId.entries.filter { it.wireName !in disabled },
                singing = PetFeatures.SINGING !in disabled,
            )
        }
    }
}
