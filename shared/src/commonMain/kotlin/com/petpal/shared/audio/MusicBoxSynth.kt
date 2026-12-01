package com.petpal.shared.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Síntesis de la música de fondo: una melodía original tipo "cajita de música" generada por código
 * (sin archivos de audio ni licencias). Código puro: genera muestras PCM, no reproduce nada.
 */
object MusicBoxSynth {
    const val SAMPLE_RATE = 22_050
    const val STEP_SECONDS = 0.28

    /** Volumen bajo para no tapar la voz de la mascota. */
    const val VOLUME = 0.35f

    // Escala pentatónica de Do (siempre suena "alegre" y sin disonancias). Frecuencias en Hz.
    private const val C5 = 523.25; private const val D5 = 587.33; private const val E5 = 659.25
    private const val G5 = 783.99; private const val A5 = 880.00
    private const val C6 = 1046.50; private const val A4 = 440.00; private const val G4 = 392.00

    val MELODY = doubleArrayOf(
        C5, E5, G5, E5, A5, G5, E5, D5,
        C5, D5, E5, G5, A5, C6, A5, G5,
        E5, G5, A5, G5, E5, D5, C5, D5,
        E5, D5, C5, A4, G4, A4, C5, C5,
    )
    val BASS = doubleArrayOf(130.81, 110.00, 174.61, 196.00) // Do, La, Fa, Sol (graves)

    /** Muestras por paso (una nota). */
    val samplesPerStep: Int get() = (SAMPLE_RATE * STEP_SECONDS).toInt()

    /** Muestras del paso [step] del bucle: una nota por paso y el bajo al empezar cada compás. */
    fun renderStep(step: Int): ShortArray {
        val bass = if (step % 4 == 0) BASS[(step / 4) % BASS.size] else null
        return renderNote(MELODY[step % MELODY.size], bass)
    }

    /** Nota con ataque rápido y caída exponencial (sonido de cajita de música), más un bajo suave. */
    fun renderNote(freq: Double, bassFreq: Double?): ShortArray {
        val samples = samplesPerStep
        return ShortArray(samples) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val envelope = exp(-t * 7.0) * minOf(1.0, t * 200.0)
            var v = envelope * (sin(2 * PI * freq * t) + 0.3 * sin(2 * PI * freq * 2 * t))
            if (bassFreq != null) v += 0.5 * exp(-t * 3.0) * sin(2 * PI * bassFreq * t)
            toPcm16(v * 0.35)
        }
    }
}

/** Convierte una muestra en [-1, 1] (aprox.) a PCM de 16 bits, recortando lo que se salga. */
internal fun toPcm16(v: Double): Short =
    (v * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
