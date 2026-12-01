package com.petpal.shared.audio

/** Para qué se usa el audio: cada plataforma lo traduce a su categoría (en Android, `AudioAttributes`). */
enum class PcmUsage {
    /** Música de fondo (canto de Pipo). */
    MUSIC,

    /** Efectos cortos de los juegos. */
    GAME_EFFECT,
}

/**
 * Puerto: reproductor de audio PCM de 16 bits, mono. Es lo único de audio que depende de la plataforma
 * (Android: `AudioTrack`; iOS: `AVAudioEngine` + `AVAudioPlayerNode`). Toda la síntesis es común.
 */
interface PcmPlayer {
    /** Reproduce un clip corto completo y suspende hasta que termina de sonar (más un pequeño margen). */
    suspend fun playClip(pcm: ShortArray, sampleRate: Int, volume: Float, usage: PcmUsage)

    /** Abre un flujo continuo (p. ej. música en bucle). Quien lo abre debe cerrarlo. */
    fun openStream(sampleRate: Int, volume: Float, usage: PcmUsage): PcmStream
}

/** Flujo de audio abierto por [PcmPlayer.openStream]. */
interface PcmStream {
    /** Escribe muestras; puede bloquear hasta que haya hueco en el búfer (llamar fuera del hilo principal). */
    fun write(pcm: ShortArray)

    /** Detiene, vacía y libera el flujo. */
    fun close()
}
