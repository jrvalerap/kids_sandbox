package com.petpal.shared.games.vaquerito

import kotlin.random.Random

/** Acciones de cada turno del duelo. */
enum class DuelAction { RELOAD, SHOOT, BLOCK, REFLECT }

/** Los dos vaqueros: el niño y la mascota. */
enum class Duelist {
    USER, PET;

    val other: Duelist get() = if (this == USER) PET else USER
}

/** Qué pasa cuando los dos disparan a la vez. */
enum class BothShootRule {
    /** Los disparos chocan y se neutralizan (ambos gastan una bala). */
    NEUTRALIZE,
    /** Los dos reciben el disparo (si ambos se quedan sin vidas, la ronda queda empatada). */
    BOTH_HIT,
}

/**
 * Reglas configurables del Vaquerito. Los valores por defecto son los de la versión básica
 * pensada para niños. `null` en un máximo = sin límite.
 */
data class VaqueritoRules(
    val startingBullets: Int = 0,
    val maxBullets: Int? = null,
    val lives: Int = 1,
    val reflectorEnabled: Boolean = true,
    /** Usos del Reflector por ronda. Por defecto 1: si fuera ilimitado y gratis, Defender no tendría sentido. */
    val reflectorMaxUsesPerRound: Int? = 1,
    /** Balas que cuesta usar el Reflector. */
    val reflectorCost: Int = 0,
    /** Turnos que hay que esperar tras usar el Reflector para poder volver a usarlo. */
    val reflectorCooldownTurns: Int = 0,
    val bothShoot: BothShootRule = BothShootRule.NEUTRALIZE,
    /** Rondas ganadas necesarias para ganar la partida (3 = «mejor de 5»). */
    val roundsToWin: Int = 3,
) {
    init {
        require(startingBullets >= 0) { "startingBullets < 0" }
        require(maxBullets == null || maxBullets >= startingBullets) { "maxBullets < startingBullets" }
        require(lives >= 1) { "lives < 1" }
        require(reflectorMaxUsesPerRound == null || reflectorMaxUsesPerRound >= 0) { "reflectorMaxUsesPerRound < 0" }
        require(reflectorCost >= 0) { "reflectorCost < 0" }
        require(reflectorCooldownTurns >= 0) { "reflectorCooldownTurns < 0" }
        require(roundsToWin >= 1) { "roundsToWin < 1" }
    }
}

/** Recursos de un vaquero durante una ronda. */
data class Cowboy(
    val bullets: Int,
    val lives: Int,
    val reflectorUses: Int = 0,
    /** Turnos que faltan para poder volver a usar el Reflector (0 = disponible). */
    val reflectorCooldown: Int = 0,
) {
    companion object {
        fun fresh(rules: VaqueritoRules) = Cowboy(bullets = rules.startingBullets, lives = rules.lives)
    }
}

/** Qué pasó en un turno (matriz de resultados de la especificación del usuario). */
enum class TurnEffect {
    BOTH_RELOADED,
    USER_RELOADED,
    PET_RELOADED,
    /** Defender/Reflector contra Defender/Reflector: sin cambios. */
    NOTHING,
    /** El niño bloqueó el disparo de la mascota. */
    USER_BLOCKED_SHOT,
    /** La mascota bloqueó el disparo del niño. */
    PET_BLOCKED_SHOT,
    /** El niño devolvió con el Reflector la bala de la mascota. */
    USER_REFLECTED_SHOT,
    /** La mascota devolvió con el Reflector la bala del niño. */
    PET_REFLECTED_SHOT,
    /** Los dos dispararon y las balas se neutralizaron. */
    SHOTS_COLLIDED,
    /** Los dos dispararon y los dos recibieron el disparo ([BothShootRule.BOTH_HIT]). */
    SHOTS_HIT_BOTH,
    /** El niño disparó mientras la mascota recargaba. */
    USER_HIT_PET,
    /** La mascota disparó mientras el niño recargaba. */
    PET_HIT_USER,
}

/**
 * Un turno ya resuelto. [hits] = quién perdió una vida. Las balas «antes» permiten a la IA
 * difícil analizar el historial en contexto (sin conocer nunca la jugada en curso).
 */
data class DuelTurn(
    val user: DuelAction,
    val pet: DuelAction,
    val effect: TurnEffect,
    val hits: Set<Duelist>,
    val userBulletsBefore: Int,
    val petBulletsBefore: Int,
)

/**
 * Estado inmutable de una partida de «Vaquerito».
 *
 * Una partida son varias rondas; una ronda termina cuando algún vaquero se queda sin vidas.
 * Gana la partida quien gana antes [VaqueritoRules.roundsToWin] rondas.
 *
 * [petCommitted] es la acción que la mascota ya eligió para el turno en curso. Se fija con
 * [Vaquerito.commitPet] ANTES de que el niño elija y [Vaquerito.play] la usa tal cual: la mascota
 * no puede cambiarla al ver la jugada del niño, así que nadie gana ventaja por elegir antes o después.
 * La UI no debe mostrarla hasta la revelación.
 */
data class VaqueritoState(
    val rules: VaqueritoRules = VaqueritoRules(),
    val user: Cowboy = Cowboy.fresh(rules),
    val pet: Cowboy = Cowboy.fresh(rules),
    val userScore: Int = 0,
    val petScore: Int = 0,
    val round: Int = 1,
    val petCommitted: DuelAction? = null,
    /** Turnos de la ronda actual (historial visible). */
    val roundTurns: List<DuelTurn> = emptyList(),
    /** Turnos de toda la partida (para el análisis de la IA difícil). */
    val matchTurns: List<DuelTurn> = emptyList(),
) {
    val lastTurn: DuelTurn? get() = roundTurns.lastOrNull()
    /** Número del turno en curso dentro de la ronda (empieza en 1). */
    val turnNumber: Int get() = roundTurns.size + 1

    fun cowboy(who: Duelist): Cowboy = if (who == Duelist.USER) user else pet

    val isRoundOver: Boolean get() = user.lives == 0 || pet.lives == 0
    /** Ganador de la ronda; null si sigue o si ambos cayeron a la vez (empate). */
    val roundWinner: Duelist? get() = when {
        user.lives == 0 && pet.lives == 0 -> null
        pet.lives == 0 -> Duelist.USER
        user.lives == 0 -> Duelist.PET
        else -> null
    }
    val isRoundDraw: Boolean get() = isRoundOver && roundWinner == null

    val matchWinner: Duelist? get() = when {
        userScore >= rules.roundsToWin -> Duelist.USER
        petScore >= rules.roundsToWin -> Duelist.PET
        else -> null
    }
    val isMatchOver: Boolean get() = matchWinner != null

    /** El niño puede elegir: la mascota ya se comprometió y la ronda sigue. */
    val awaitingUser: Boolean get() = petCommitted != null && !isRoundOver && !isMatchOver

    fun canShoot(who: Duelist): Boolean = cowboy(who).bullets > 0

    fun canReflect(who: Duelist): Boolean {
        val c = cowboy(who)
        val maxUses = rules.reflectorMaxUsesPerRound
        return rules.reflectorEnabled &&
            (maxUses == null || c.reflectorUses < maxUses) &&
            c.reflectorCooldown == 0 &&
            c.bullets >= rules.reflectorCost
    }

    /** Usos del Reflector que le quedan en la ronda (null = ilimitados o Reflector desactivado). */
    fun reflectorUsesLeft(who: Duelist): Int? =
        rules.reflectorMaxUsesPerRound?.takeIf { rules.reflectorEnabled }?.let { (it - cowboy(who).reflectorUses).coerceAtLeast(0) }

    fun isLegal(who: Duelist, action: DuelAction): Boolean = when (action) {
        DuelAction.RELOAD, DuelAction.BLOCK -> true
        DuelAction.SHOOT -> canShoot(who)
        DuelAction.REFLECT -> canReflect(who)
    }

    companion object {
        fun start(rules: VaqueritoRules = VaqueritoRules()) = VaqueritoState(rules = rules)
    }
}

/** Lógica pura y determinista: mismas acciones + mismo estado = mismo resultado. */
object Vaquerito {

    /** Acciones válidas para [who] (no se dispara sin balas; Reflector según reglas y recursos). */
    fun legalActions(state: VaqueritoState, who: Duelist): List<DuelAction> =
        DuelAction.entries.filter { state.isLegal(who, it) }

    /**
     * La mascota elige (en secreto) su acción del turno con la [difficulty] indicada. Devuelve el
     * mismo estado si ya había elegido o si la ronda/partida terminó: la elección no se puede rehacer.
     */
    fun commitPet(state: VaqueritoState, difficulty: Difficulty = Difficulty.NORMAL, random: Random = Random): VaqueritoState {
        if (state.petCommitted != null || state.isRoundOver || state.isMatchOver) return state
        return state.copy(petCommitted = VaqueritoAi.choose(state, difficulty, random))
    }

    /**
     * Resuelve el turno con la acción del niño y la acción ya comprometida de la mascota.
     * Devuelve null si no es válido (la mascota aún no eligió, ronda terminada o acción no disponible).
     */
    fun play(state: VaqueritoState, userAction: DuelAction): VaqueritoState? {
        val petAction = state.petCommitted ?: return null
        if (state.isRoundOver || state.isMatchOver) return null
        if (!state.isLegal(Duelist.USER, userAction) || !state.isLegal(Duelist.PET, petAction)) return null

        val effect = effectOf(userAction, petAction, state.rules.bothShoot)
        val hits = hitsOf(effect)
        val user = apply(state.user, userAction, hit = Duelist.USER in hits, state.rules)
        val pet = apply(state.pet, petAction, hit = Duelist.PET in hits, state.rules)
        val turn = DuelTurn(userAction, petAction, effect, hits, state.user.bullets, state.pet.bullets)
        val resolved = state.copy(
            user = user,
            pet = pet,
            petCommitted = null,
            roundTurns = state.roundTurns + turn,
            matchTurns = state.matchTurns + turn,
        )
        return when (resolved.roundWinner) {
            Duelist.USER -> resolved.copy(userScore = resolved.userScore + 1)
            Duelist.PET -> resolved.copy(petScore = resolved.petScore + 1)
            null -> resolved
        }
    }

    /** Empieza la siguiente ronda: municiones y recursos reiniciados, se conservan marcador e historial de la partida. */
    fun nextRound(state: VaqueritoState): VaqueritoState =
        if (!state.isRoundOver || state.isMatchOver) state
        else VaqueritoState(
            rules = state.rules,
            userScore = state.userScore,
            petScore = state.petScore,
            round = state.round + 1,
            matchTurns = state.matchTurns,
        )

    /** Partida nueva con las mismas reglas. */
    fun restart(state: VaqueritoState): VaqueritoState = VaqueritoState.start(state.rules)

    /** Matriz de resultados (niño, mascota). */
    fun effectOf(user: DuelAction, pet: DuelAction, bothShoot: BothShootRule = BothShootRule.NEUTRALIZE): TurnEffect = when (user) {
        DuelAction.RELOAD -> when (pet) {
            DuelAction.RELOAD -> TurnEffect.BOTH_RELOADED
            DuelAction.SHOOT -> TurnEffect.PET_HIT_USER
            DuelAction.BLOCK, DuelAction.REFLECT -> TurnEffect.USER_RELOADED
        }
        DuelAction.SHOOT -> when (pet) {
            DuelAction.RELOAD -> TurnEffect.USER_HIT_PET
            DuelAction.SHOOT -> if (bothShoot == BothShootRule.BOTH_HIT) TurnEffect.SHOTS_HIT_BOTH else TurnEffect.SHOTS_COLLIDED
            DuelAction.BLOCK -> TurnEffect.PET_BLOCKED_SHOT
            DuelAction.REFLECT -> TurnEffect.PET_REFLECTED_SHOT
        }
        DuelAction.BLOCK -> when (pet) {
            DuelAction.RELOAD -> TurnEffect.PET_RELOADED
            DuelAction.SHOOT -> TurnEffect.USER_BLOCKED_SHOT
            DuelAction.BLOCK, DuelAction.REFLECT -> TurnEffect.NOTHING
        }
        DuelAction.REFLECT -> when (pet) {
            DuelAction.RELOAD -> TurnEffect.PET_RELOADED
            DuelAction.SHOOT -> TurnEffect.USER_REFLECTED_SHOT
            DuelAction.BLOCK, DuelAction.REFLECT -> TurnEffect.NOTHING
        }
    }

    /** Quién pierde una vida con cada efecto. */
    fun hitsOf(effect: TurnEffect): Set<Duelist> = when (effect) {
        TurnEffect.USER_HIT_PET, TurnEffect.USER_REFLECTED_SHOT -> setOf(Duelist.PET)
        TurnEffect.PET_HIT_USER, TurnEffect.PET_REFLECTED_SHOT -> setOf(Duelist.USER)
        TurnEffect.SHOTS_HIT_BOTH -> setOf(Duelist.USER, Duelist.PET)
        else -> emptySet()
    }

    private fun apply(c: Cowboy, action: DuelAction, hit: Boolean, rules: VaqueritoRules): Cowboy {
        val bullets = when (action) {
            DuelAction.RELOAD -> (c.bullets + 1).let { b -> rules.maxBullets?.let { minOf(b, it) } ?: b }
            DuelAction.SHOOT -> c.bullets - 1
            DuelAction.BLOCK -> c.bullets
            DuelAction.REFLECT -> c.bullets - rules.reflectorCost
        }
        val reflected = action == DuelAction.REFLECT
        return c.copy(
            bullets = bullets.coerceAtLeast(0),
            lives = if (hit) (c.lives - 1).coerceAtLeast(0) else c.lives,
            reflectorUses = c.reflectorUses + if (reflected) 1 else 0,
            reflectorCooldown = if (reflected) rules.reflectorCooldownTurns else (c.reflectorCooldown - 1).coerceAtLeast(0),
        )
    }
}
