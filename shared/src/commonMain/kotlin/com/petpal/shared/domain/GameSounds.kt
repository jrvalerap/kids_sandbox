package com.petpal.shared.domain

/** Efectos de sonido cortos de los juegos (de dibujo animado, nada realista). */
enum class GameSound {
    CLAP, RELOAD, SHOOT, BLOCK, REFLECT, COLLIDE, WIN, LOSE,
    /** Globo que explota (minijuegos visuales). */
    POP,
    /** Acierto: «ding» alegre. */
    CORRECT,
    /** Fallo amable: «boop» suave, nada de alarma. */
    OOPS,
}

/** Puerto de efectos de sonido. Cada plataforma decide cómo producirlos. */
fun interface GameSounds {
    /** Reproduce [sound] sin bloquear; puede solaparse con la voz. */
    fun play(sound: GameSound)

    companion object {
        /** Sin sonido (tests, plataformas sin implementación). */
        val None = GameSounds { }
    }
}
