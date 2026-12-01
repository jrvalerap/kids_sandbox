package com.petpal.shared.games.arcade

import com.petpal.shared.domain.GameOutcome
import kotlin.random.Random

/**
 * Qué se «caza» según la familia de la mascota (ids de los JSON en `composeResources/files/pets/`).
 * Es jugar a pillar: al atraparlo sale un corazón y vuelve a su casa. Los emojis son el dibujo;
 * el nombre que dice Pipo sale de los recursos de texto de la UI (clave = [PreySet]).
 */
enum class PreySet(val emojis: List<String>) {
    CATS(listOf("🐭", "🐟")),
    DOGS(listOf("🦴", "🎾")),
    BIRDS(listOf("🐛")),
    FISH(listOf("🦀")),
    JUNGLE(listOf("🍌")),
    MONSTERS(listOf("🧦")),
    VEGGIES(listOf("🐞")),
    EGGS(listOf("🐣")),
    HEROES(listOf("⭐")),
    DEFAULT(listOf("🦋"));

    companion object {
        /** Lo que NO hay que tocar en los niveles con trampa: el cactus pincha y resta un punto. */
        const val DECOY = "🌵"

        fun forFamily(familyId: String?): PreySet = when (familyId) {
            "cats" -> CATS
            "dogs" -> DOGS
            "birds" -> BIRDS
            "fish" -> FISH
            "jungle" -> JUNGLE
            "monsters" -> MONSTERS
            "veggies" -> VEGGIES
            "eggs" -> EGGS
            "heroes" -> HEROES
            else -> DEFAULT
        }
    }
}

/** Un bichito asomado en el agujero [hole]. [variant] elige el emoji dentro del [PreySet]. */
data class Critter(
    val id: Int,
    val hole: Int,
    val variant: Int,
    val appearedAtMs: Long,
    val visibleMs: Long,
    val caughtAtMs: Long? = null,
    /** Trampa (cactus): tocarla resta un punto en lugar de sumarlo. */
    val decoy: Boolean = false,
) {
    fun isVisible(nowMs: Long): Boolean = caughtAtMs == null && nowMs < appearedAtMs + visibleMs
}

/** Reglas de «Atrapa bichitos». Por defecto (nivel fácil): 40 s, meta de 12, 3×3 agujeros. */
data class HuntRules(
    val durationMs: Long = 40_000,
    val goal: Int = 12,
    /** Agujeros en filas de [COLUMNS] (9 = 3×3, 12 = 4 filas de 3). */
    val holes: Int = 9,
    val visibleStartMs: Long = 1_700,
    val visibleEndMs: Long = 1_150,
    val spawnStartMs: Long = 900,
    val spawnEndMs: Long = 600,
    /** Bichitos asomados a la vez: 1 al principio, hasta [maxActive] al final. */
    val maxActive: Int = 2,
    /** Tiempo que el bichito atrapado se queda con su corazón antes de irse. */
    val caughtFxMs: Long = 600,
    /** Probabilidad de que lo que se asoma sea la trampa (0 = sin trampas). */
    val decoyChance: Float = 0f,
) {
    companion object {
        const val COLUMNS = 3

        /** Asoman menos tiempo, más a la vez y con trampas; en difícil hay una fila más. */
        fun forLevel(level: ArcadeLevel): HuntRules = when (level) {
            ArcadeLevel.EASY -> HuntRules()
            ArcadeLevel.NORMAL -> HuntRules(
                goal = 18, visibleStartMs = 1_300, visibleEndMs = 850,
                spawnStartMs = 750, spawnEndMs = 480, maxActive = 3, decoyChance = 0.18f,
            )
            ArcadeLevel.HARD -> HuntRules(
                goal = 22, holes = 12, visibleStartMs = 1_050, visibleEndMs = 680,
                spawnStartMs = 600, spawnEndMs = 380, maxActive = 3, decoyChance = 0.28f,
            )
        }
    }
}

data class CritterHuntState(
    val rules: HuntRules = HuntRules(),
    val preySet: PreySet = PreySet.DEFAULT,
    val elapsedMs: Long = 0,
    val critters: List<Critter> = emptyList(),
    val score: Int = 0,
    val nextId: Int = 0,
    val sinceSpawnMs: Long = Long.MAX_VALUE / 2,
    /** Veces que se tocó la trampa (la UI reacciona a cada cambio). */
    val pricks: Int = 0,
) {
    val isOver: Boolean get() = elapsedMs >= rules.durationMs
    val timeLeftFraction: Float get() = (1f - elapsedMs.toFloat() / rules.durationMs).coerceIn(0f, 1f)
    val outcome: GameOutcome? get() = if (isOver) scoreOutcome(score, rules.goal) else null
}

/** Lógica pura de «Atrapa bichitos»: agujeros en rejilla, el bichito se asoma, se toca y se atrapa. */
object CritterHunt {

    fun newGame(preySet: PreySet, rules: HuntRules = HuntRules()) = CritterHuntState(rules = rules, preySet = preySet)

    fun step(state: CritterHuntState, dtMs: Long, random: Random = Random): CritterHuntState {
        if (state.isOver || dtMs <= 0) return state
        val rules = state.rules
        val dt = dtMs.coerceAtMost(100)
        val now = (state.elapsedMs + dt).coerceAtMost(rules.durationMs)
        val alive = state.critters.filter { c ->
            val caught = c.caughtAtMs
            if (caught != null) now - caught < rules.caughtFxMs else now < c.appearedAtMs + c.visibleMs
        }
        var next = state.copy(elapsedMs = now, critters = alive, sinceSpawnMs = state.sinceSpawnMs + dt)
        val progress = now.toFloat() / rules.durationMs
        // Las trampas no cuentan para el máximo: siempre hay algo bueno que atrapar.
        val active = alive.count { it.isVisible(now) && !it.decoy }
        val maxActive = if (progress < 0.35f) 1 else rules.maxActive
        val interval = lerp(rules.spawnStartMs, rules.spawnEndMs, progress)
        val freeHoles = (0 until rules.holes).filter { h -> alive.none { it.hole == h } }
        if (!next.isOver && active < maxActive && next.sinceSpawnMs >= interval && freeHoles.isNotEmpty()) {
            val critter = Critter(
                id = state.nextId,
                hole = freeHoles.random(random),
                variant = random.nextInt(state.preySet.emojis.size),
                appearedAtMs = now,
                visibleMs = lerp(rules.visibleStartMs, rules.visibleEndMs, progress),
                decoy = rules.decoyChance > 0f && random.nextFloat() < rules.decoyChance,
            )
            next = next.copy(critters = alive + critter, nextId = state.nextId + 1, sinceSpawnMs = 0)
        }
        return next
    }

    /**
     * Toque en el agujero [hole]: atrapa al bichito si está asomado (+1). Si es la trampa, pincha:
     * resta un punto (nunca por debajo de 0) y suma [CritterHuntState.pricks]. Fallar no cambia nada.
     */
    fun tap(state: CritterHuntState, hole: Int): CritterHuntState {
        if (state.isOver) return state
        val critter = state.critters.firstOrNull { it.hole == hole && it.isVisible(state.elapsedMs) } ?: return state
        val critters = state.critters.map { if (it.id == critter.id) it.copy(caughtAtMs = state.elapsedMs) else it }
        return if (critter.decoy) {
            state.copy(critters = critters, score = (state.score - 1).coerceAtLeast(0), pricks = state.pricks + 1)
        } else {
            state.copy(critters = critters, score = state.score + 1)
        }
    }

    private fun lerp(a: Long, b: Long, t: Float): Long = (a + (b - a) * t.coerceIn(0f, 1f)).toLong()
}
