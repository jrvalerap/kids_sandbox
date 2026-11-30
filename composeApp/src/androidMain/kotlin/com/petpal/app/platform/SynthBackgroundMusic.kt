package com.petpal.app.platform

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.petpal.shared.domain.BackgroundMusic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Música de fondo sintetizada en el dispositivo: una melodía original tipo "cajita de música"
 * generada por código (sin archivos de audio ni licencias). Suena en bucle a volumen bajo
 * para no tapar la voz de la mascota.
 */
class SynthBackgroundMusic : BackgroundMusic {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun start() {
        if (job?.isActive == true) return
        job = scope.launch { play() }
    }

    override fun stop() {
        job?.cancel()
        job = null
    }

    private fun CoroutineScope.play() {
        val minBuffer = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(minBuffer * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track.setVolume(VOLUME)
        track.play()
        try {
            var step = 0
            while (isActive) {
                // Una nota por paso; el bajo marca cada compás. Se comprueba la cancelación entre notas.
                val bass = if (step % 4 == 0) BASS[(step / 4) % BASS.size] else null
                val buffer = renderNote(MELODY[step % MELODY.size], bass)
                track.write(buffer, 0, buffer.size)
                step++
            }
        } finally {
            track.pause()
            track.flush()
            track.release()
        }
    }

    /** Nota con ataque rápido y caída exponencial (sonido de cajita de música), más un bajo suave. */
    private fun renderNote(freq: Double, bassFreq: Double?): ShortArray {
        val samples = (SAMPLE_RATE * STEP_SECONDS).toInt()
        return ShortArray(samples) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val envelope = exp(-t * 7.0) * minOf(1.0, t * 200.0)
            var v = envelope * (sin(2 * PI * freq * t) + 0.3 * sin(2 * PI * freq * 2 * t))
            if (bassFreq != null) v += 0.5 * exp(-t * 3.0) * sin(2 * PI * bassFreq * t)
            (v * 0.35 * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private companion object {
        const val SAMPLE_RATE = 22_050
        const val STEP_SECONDS = 0.28
        const val VOLUME = 0.35f

        // Escala pentatónica de Do (siempre suena "alegre" y sin disonancias). Frecuencias en Hz.
        const val C5 = 523.25; const val D5 = 587.33; const val E5 = 659.25; const val G5 = 783.99; const val A5 = 880.00
        const val C6 = 1046.50; const val A4 = 440.00; const val G4 = 392.00
        val MELODY = doubleArrayOf(
            C5, E5, G5, E5, A5, G5, E5, D5,
            C5, D5, E5, G5, A5, C6, A5, G5,
            E5, G5, A5, G5, E5, D5, C5, D5,
            E5, D5, C5, A4, G4, A4, C5, C5,
        )
        val BASS = doubleArrayOf(130.81, 110.00, 174.61, 196.00) // Do, La, Fa, Sol (graves)
    }
}
