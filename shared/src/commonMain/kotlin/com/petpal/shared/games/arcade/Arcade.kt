package com.petpal.shared.games.arcade

import com.petpal.shared.domain.GameOutcome
import kotlin.math.sqrt

/**
 * Base común de los minijuegos visuales (globos, cazar, mates): objetos en un campo que se tocan,
 * puntuación y partidas cortas. Coordenadas normalizadas: x en 0..1 (ancho del campo), y en 0..1
 * (alto, 0 arriba). [aspect] = alto / ancho del campo, para medir distancias reales en pantalla.
 * Los radios se expresan como fracción del ancho.
 */
object ArcadeField {

    /**
     * Margen extra del área táctil respecto al dibujo: los dedos de un niño no son precisos,
     * así que un toque cerca del borde también cuenta.
     */
    const val TOUCH_SLACK = 1.35f

    /** Distancia en unidades de ancho entre dos puntos del campo. */
    fun distance(x1: Float, y1: Float, x2: Float, y2: Float, aspect: Float): Float {
        val dx = x1 - x2
        val dy = (y1 - y2) * aspect
        return sqrt(dx * dx + dy * dy)
    }

    /** El objeto más cercano al toque que esté dentro de su área táctil, o null. */
    fun <T> nearestHit(
        items: List<T>,
        x: Float,
        y: Float,
        aspect: Float,
        position: (T) -> Triple<Float, Float, Float>,
    ): T? = items
        .map { item -> item to position(item) }
        .filter { (_, p) -> distance(x, y, p.first, p.second, aspect) <= p.third * TOUCH_SLACK }
        .minByOrNull { (_, p) -> distance(x, y, p.first, p.second, aspect) }
        ?.first
}

/**
 * Resultado de una partida por puntos, en términos de la IA: alcanzar la meta es «ganar»; no llegar
 * es un empate amable (Pipo anima a repetir). Nunca hay «perder» contra la mascota en estos juegos.
 */
fun scoreOutcome(score: Int, goal: Int): GameOutcome = if (score >= goal) GameOutcome.USER_WON else GameOutcome.DRAW

/** Efecto visual de un acierto (explosión, confeti) en la posición del campo donde ocurrió. */
data class HitFx(val x: Float, val y: Float, val colorIndex: Int, val atMs: Long)

/**
 * Nivel de dificultad que elige el niño antes de jugar. FÁCIL es el ritmo original (4–5 años);
 * NORMAL y DIFÍCIL aceleran, encogen los objetivos, suben la meta y añaden trampas o restas.
 * [wireName] viaja en el evento a la IA (` level=<n>`) para que la mascota lo comente.
 */
enum class ArcadeLevel(val wireName: String) {
    EASY("easy"),
    NORMAL("normal"),
    HARD("hard");

    companion object {
        fun fromName(name: String?): ArcadeLevel? = entries.firstOrNull { it.name == name }
    }
}
