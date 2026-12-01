package com.petpal.shared.games.arcade

import com.petpal.shared.domain.GameOutcome
import kotlin.random.Random

/** Un globo que sube. [speed] en altos de campo por segundo; [colorIndex] elige el color en la UI. */
data class Balloon(
    val id: Int,
    val x: Float,
    val y: Float,
    val radius: Float,
    val speed: Float,
    val colorIndex: Int,
    /** Fase del vaivén lateral (solo visual, para que no suban todos igual). */
    val sway: Float,
)

/** Reglas de la partida de globos. Por defecto (nivel fácil): 45 s, meta de 15 globos. */
data class BalloonRules(
    val durationMs: Long = 45_000,
    val goal: Int = 15,
    val maxBalloons: Int = 7,
    val spawnStartMs: Long = 950,
    val spawnEndMs: Long = 560,
    val speedStart: Float = 0.16f,
    val speedEnd: Float = 0.27f,
    val radius: Float = 0.11f,
    val colors: Int = 5,
) {
    companion object {
        /** Más globos, más rápidos y más pequeños en cada nivel; la meta sube con ellos. */
        fun forLevel(level: ArcadeLevel): BalloonRules = when (level) {
            ArcadeLevel.EASY -> BalloonRules()
            ArcadeLevel.NORMAL -> BalloonRules(
                goal = 22, maxBalloons = 8, spawnStartMs = 800, spawnEndMs = 450,
                speedStart = 0.22f, speedEnd = 0.37f, radius = 0.095f,
            )
            ArcadeLevel.HARD -> BalloonRules(
                goal = 30, maxBalloons = 9, spawnStartMs = 650, spawnEndMs = 330,
                speedStart = 0.30f, speedEnd = 0.50f, radius = 0.08f, colors = 6,
            )
        }
    }
}

data class BalloonPopState(
    val rules: BalloonRules = BalloonRules(),
    /** Alto / ancho del campo. */
    val aspect: Float = 1.5f,
    val elapsedMs: Long = 0,
    val balloons: List<Balloon> = emptyList(),
    val score: Int = 0,
    val nextId: Int = 0,
    val sinceSpawnMs: Long = Long.MAX_VALUE / 2,
    /** Explosiones recientes (para el efecto); se limpian solas. */
    val pops: List<HitFx> = emptyList(),
) {
    val isOver: Boolean get() = elapsedMs >= rules.durationMs
    val timeLeftFraction: Float get() = (1f - elapsedMs.toFloat() / rules.durationMs).coerceIn(0f, 1f)
    val outcome: GameOutcome? get() = if (isOver) scoreOutcome(score, rules.goal) else null
}

/** Lógica pura de «Explotar globos». La UI llama a [step] cada fotograma y a [tap] en cada toque. */
object BalloonPop {

    /** Tiempo que se conserva cada explosión para dibujar su efecto. */
    const val POP_FX_MS = 650L

    fun newGame(aspect: Float, rules: BalloonRules = BalloonRules()) = BalloonPopState(rules = rules, aspect = aspect)

    /** Avanza el tiempo [dtMs]: mueve, quita los que salen por arriba y hace aparecer nuevos. */
    fun step(state: BalloonPopState, dtMs: Long, random: Random = Random): BalloonPopState {
        if (state.isOver || dtMs <= 0) return state
        val dt = dtMs.coerceAtMost(100) // tras una pausa larga, no teletransportar los globos
        val elapsed = (state.elapsedMs + dt).coerceAtMost(state.rules.durationMs)
        val rules = state.rules
        val moved = state.balloons
            .map { it.copy(y = it.y - it.speed * dt / 1000f) }
            .filter { it.y > -it.radius * 2 / state.aspect }
        var next = state.copy(
            elapsedMs = elapsed,
            balloons = moved,
            sinceSpawnMs = state.sinceSpawnMs + dt,
            pops = state.pops.filter { elapsed - it.atMs < POP_FX_MS },
        )
        val progress = elapsed.toFloat() / rules.durationMs
        val interval = lerp(rules.spawnStartMs.toFloat(), rules.spawnEndMs.toFloat(), progress).toLong()
        if (!next.isOver && next.sinceSpawnMs >= interval && next.balloons.size < rules.maxBalloons) {
            next = spawn(next, lerp(rules.speedStart, rules.speedEnd, progress), random)
        }
        return next
    }

    /** Toque en (x, y) del campo: explota el globo más cercano dentro de su área táctil. */
    fun tap(state: BalloonPopState, x: Float, y: Float): BalloonPopState {
        if (state.isOver) return state
        val hit = ArcadeField.nearestHit(state.balloons, x, y, state.aspect) { Triple(it.x, it.y, it.radius) } ?: return state
        return state.copy(
            balloons = state.balloons - hit,
            score = state.score + 1,
            pops = state.pops + HitFx(hit.x, hit.y, hit.colorIndex, state.elapsedMs),
        )
    }

    private fun spawn(state: BalloonPopState, speed: Float, random: Random): BalloonPopState {
        val r = state.rules.radius
        // Evita salir justo debajo del último globo para que no se tapen.
        val last = state.balloons.lastOrNull()
        var x = random.nextFloat() * (1f - 2 * r) + r
        if (last != null && kotlin.math.abs(x - last.x) < r * 1.5f) x = 1f - x
        val balloon = Balloon(
            id = state.nextId,
            x = x.coerceIn(r, 1f - r),
            y = 1f + r * 1.4f / state.aspect,
            radius = r * (0.9f + random.nextFloat() * 0.2f),
            speed = speed * (0.85f + random.nextFloat() * 0.3f),
            colorIndex = random.nextInt(state.rules.colors),
            sway = random.nextFloat(),
        )
        return state.copy(balloons = state.balloons + balloon, nextId = state.nextId + 1, sinceSpawnMs = 0)
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t.coerceIn(0f, 1f)
}
