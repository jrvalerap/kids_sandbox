package com.petpal.shared.games.vaquerito

import kotlin.random.Random

/** Nivel de dificultad de la mascota. */
enum class Difficulty { EASY, NORMAL, HARD }

/**
 * Estrategia de la mascota. Solo recibe el estado ANTES de que el niño elija (recursos e historial
 * de turnos ya jugados): nunca conoce la jugada en curso, así que no puede hacer trampa.
 * Siempre devuelve una acción válida (nunca dispara sin balas ni usa un Reflector no disponible).
 */
object VaqueritoAi {

    /** En difícil, probabilidad de jugar como en normal para no ser predecible. */
    private const val HARD_EXPLORATION = 0.2

    fun choose(state: VaqueritoState, difficulty: Difficulty, random: Random = Random): DuelAction {
        val legal = Vaquerito.legalActions(state, Duelist.PET)
        return when (difficulty) {
            Difficulty.EASY -> legal.random(random)
            Difficulty.NORMAL -> normal(state, legal, random)
            Difficulty.HARD -> if (random.nextDouble() < HARD_EXPLORATION) normal(state, legal, random) else hard(state, legal, random)
        }
    }

    /** Normal: pesos al azar según las balas de ambos y la disponibilidad del Reflector. */
    private fun normal(state: VaqueritoState, legal: List<DuelAction>, random: Random): DuelAction {
        val iHaveBullets = state.canShoot(Duelist.PET)
        val rivalHasBullets = state.canShoot(Duelist.USER)
        val weights: Map<DuelAction, Int> = when {
            // Nadie puede disparar: recargar es lo sensato (a veces se despista).
            !iHaveBullets && !rivalHasBullets -> mapOf(DuelAction.RELOAD to 85, DuelAction.BLOCK to 10, DuelAction.REFLECT to 5)
            // El rival puede dispararme y yo no: arriesgar o protegerse.
            !iHaveBullets -> mapOf(DuelAction.RELOAD to 35, DuelAction.BLOCK to 35, DuelAction.REFLECT to 30)
            // Solo yo puedo disparar: el rival seguramente recargará.
            !rivalHasBullets -> mapOf(DuelAction.SHOOT to 50, DuelAction.RELOAD to 40, DuelAction.BLOCK to 5, DuelAction.REFLECT to 5)
            else -> mapOf(DuelAction.SHOOT to 30, DuelAction.BLOCK to 25, DuelAction.REFLECT to 25, DuelAction.RELOAD to 20)
        }
        return weighted(legal.associateWith { weights[it] ?: 0 }, random) ?: legal.random(random)
    }

    /**
     * Difícil: predice la jugada del niño con su historial (frecuencias en situaciones parecidas
     * + qué suele hacer después de su última jugada) y elige la respuesta con mejor valor esperado.
     */
    private fun hard(state: VaqueritoState, legal: List<DuelAction>, random: Random): DuelAction {
        val prediction = predictUser(state)
        val scored = legal.associateWith { mine ->
            prediction.entries.sumOf { (theirs, p) -> p * payoff(mine, theirs, state) }
        }
        val best = scored.values.max()
        // Empates (p. ej. sin historial) se deciden al azar.
        return scored.filterValues { best - it < 1e-9 }.keys.toList().random(random)
    }

    /** Distribución de probabilidad de la próxima jugada del niño (solo sobre sus jugadas válidas). */
    internal fun predictUser(state: VaqueritoState): Map<DuelAction, Double> {
        val userLegal = Vaquerito.legalActions(state, Duelist.USER)
        val armed = state.canShoot(Duelist.USER)
        val history = state.matchTurns
        val counts = userLegal.associateWith { 1.0 }.toMutableMap() // suavizado
        // Mismo contexto: ¿tenía balas el niño?
        history.filter { (it.userBulletsBefore > 0) == armed }.forEach { t ->
            counts[t.user]?.let { counts[t.user] = it + 1.0 }
        }
        // Patrones de secuencia: qué hizo tras su última jugada (pesa el doble).
        val last = state.lastTurn?.user
        if (last != null) {
            history.zipWithNext().filter { (a, _) -> a.user == last }.forEach { (_, b) ->
                counts[b.user]?.let { counts[b.user] = it + 2.0 }
            }
        }
        val total = counts.values.sum()
        return counts.mapValues { it.value / total }
    }

    /** Valor de un turno desde el punto de vista de la mascota. */
    private fun payoff(mine: DuelAction, theirs: DuelAction, state: VaqueritoState): Double {
        val base = when (Vaquerito.effectOf(theirs, mine, state.rules.bothShoot)) {
            TurnEffect.PET_HIT_USER, TurnEffect.PET_REFLECTED_SHOT -> 10.0
            TurnEffect.USER_HIT_PET, TurnEffect.USER_REFLECTED_SHOT -> -10.0
            TurnEffect.PET_RELOADED -> 1.0
            TurnEffect.USER_RELOADED -> -1.0
            TurnEffect.PET_BLOCKED_SHOT -> 1.0 // el niño gastó una bala
            TurnEffect.USER_BLOCKED_SHOT -> -1.0 // la mascota gastó una bala
            TurnEffect.BOTH_RELOADED, TurnEffect.SHOTS_COLLIDED, TurnEffect.SHOTS_HIT_BOTH, TurnEffect.NOTHING -> 0.0
        }
        // El Reflector es un recurso escaso: usarlo «cuesta» un poco.
        val reflectorCost = if (mine == DuelAction.REFLECT) 0.5 + state.rules.reflectorCost else 0.0
        return base - reflectorCost
    }

    private fun weighted(weights: Map<DuelAction, Int>, random: Random): DuelAction? {
        val total = weights.values.sum()
        if (total <= 0) return null
        var roll = random.nextInt(total)
        for ((action, w) in weights) {
            if (roll < w) return action
            roll -= w
        }
        return null
    }
}
