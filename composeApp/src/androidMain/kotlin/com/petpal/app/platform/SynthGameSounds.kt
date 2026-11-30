package com.petpal.app.platform

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.petpal.shared.domain.GameSound
import com.petpal.shared.domain.GameSounds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Efectos de sonido sintetizados en el momento (sin archivos de audio, todo original):
 * palmada, «clic-clac» de recarga, «¡pum!» de corcho, «ting» de escudo, «boing» de rebote,
 * choque de balas, arpegio de victoria, «wah-wah» de derrota y, en los minijuegos visuales,
 * globo que explota, «ding» de acierto y «boop» amable de fallo.
 */
class SynthGameSounds : GameSounds {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cache = mutableMapOf<GameSound, ShortArray>()

    override fun play(sound: GameSound) {
        scope.launch {
            val pcm = synchronized(cache) { cache.getOrPut(sound) { render(sound) } }
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            try {
                track.write(pcm, 0, pcm.size)
                track.setVolume(VOLUME)
                track.play()
                delay(pcm.size * 1000L / SAMPLE_RATE + 80)
            } finally {
                track.release()
            }
        }
    }

    private fun render(sound: GameSound): ShortArray = when (sound) {
        GameSound.CLAP -> mix(seconds = 0.09) { t -> noise() * exp(-t * 60) }
        GameSound.RELOAD -> mix(seconds = 0.26) { t ->
            click(t, 0.0, 1900.0) + click(t, 0.13, 1250.0)
        }
        GameSound.SHOOT -> mix(seconds = 0.22) { t ->
            // Corcho de juguete: golpe de ruido + tono grave que cae.
            val thump = sin(2 * PI * sweep(t, 220.0, 70.0, 0.2)) * exp(-t * 18)
            0.6 * noise() * exp(-t * 45) + 0.8 * thump
        }
        GameSound.BLOCK -> mix(seconds = 0.45) { t ->
            val e = exp(-t * 9) * minOf(1.0, t * 400)
            e * (sin(2 * PI * 1480 * t) + 0.5 * sin(2 * PI * 3720 * t) + 0.25 * sin(2 * PI * 5200 * t)) / 1.75
        }
        GameSound.REFLECT -> mix(seconds = 0.42) { t ->
            // «Boing»: sube y baja con vibrato.
            val f = if (t < 0.18) sweep(t, 380.0, 1500.0, 0.18) else sweep(0.18, 380.0, 1500.0, 0.18) + sweep(t - 0.18, 1500.0, 500.0, 0.24)
            val vibrato = 0.6 * sin(2 * PI * 18 * t)
            sin(2 * PI * (f + vibrato)) * exp(-t * 4) * minOf(1.0, t * 300)
        }
        GameSound.COLLIDE -> mix(seconds = 0.5) { t ->
            val pop = noise() * exp(-t * 40)
            val sparkle = if (t > 0.08) sin(2 * PI * sweep(t - 0.08, 1800.0, 3200.0, 0.4)) * exp(-(t - 0.08) * 7) * 0.5 else 0.0
            0.7 * pop + sparkle
        }
        GameSound.POP -> mix(seconds = 0.16) { t ->
            // Globo: chasquido corto de ruido + «plop» agudo que cae.
            0.75 * noise() * exp(-t * 55) + 0.6 * sin(2 * PI * sweep(t, 900.0, 300.0, 0.12)) * exp(-t * 25)
        }
        GameSound.CORRECT -> notes(listOf(E5, G5, C6), noteSeconds = 0.08, tail = 0.3)
        GameSound.OOPS -> mix(seconds = 0.3) { t ->
            // «Boop» suave descendente: amable, sin sonar a error.
            sin(2 * PI * sweep(t, 520.0, 360.0, 0.25)) * exp(-t * 8) * minOf(1.0, t * 200) * 0.7
        }
        GameSound.WIN -> notes(listOf(C5, E5, G5, C6), noteSeconds = 0.11, tail = 0.35)
        GameSound.LOSE -> mix(seconds = 0.95) { t ->
            // «Wah-wah-waaah» descendente, la última con vibrato.
            val (f, local) = when {
                t < 0.25 -> G4 to t
                t < 0.5 -> FS4 to t - 0.25
                else -> F4 * (1 + 0.012 * sin(2 * PI * 6 * (t - 0.5))) to t - 0.5
            }
            val e = minOf(1.0, local * 60) * exp(-local * 2.5)
            e * (sin(2 * PI * f * t) + 0.35 * sin(2 * PI * 2 * f * t) + 0.15 * sin(2 * PI * 3 * f * t)) / 1.5
        }
        GameSound.MUNCH -> mix(seconds = 0.5) { t ->
            // «Ñam, ñam»: dos mordiscos (ruido grave que se corta) con un «mm» suave debajo.
            val bite = { start: Double ->
                val local = t - start
                if (local < 0) 0.0 else (0.7 * noise() + 0.5 * sin(2 * PI * 140 * local)) * exp(-local * 22)
            }
            val hum = 0.25 * sin(2 * PI * 180 * t) * (1 - t / 0.5) * minOf(1.0, t * 30)
            bite(0.0) + bite(0.22) + hum
        }
        GameSound.DING -> notes(listOf(E6), noteSeconds = 0.05, tail = 0.3)
    }

    private fun click(t: Double, start: Double, freq: Double): Double {
        val local = t - start
        if (local < 0) return 0.0
        return (sin(2 * PI * freq * local) * 0.7 + noise() * 0.5) * exp(-local * 70)
    }

    private fun notes(freqs: List<Double>, noteSeconds: Double, tail: Double): ShortArray =
        mix(seconds = noteSeconds * freqs.size + tail) { t ->
            freqs.indices.sumOf { i ->
                val local = t - i * noteSeconds
                if (local < 0) 0.0
                else exp(-local * 6) * minOf(1.0, local * 300) * (sin(2 * PI * freqs[i] * local) + 0.3 * sin(2 * PI * 2 * freqs[i] * local))
            } / 1.6
        }

    /** Fase acumulada (en ciclos) de un barrido lineal de [from] a [to] Hz durante [duration] s. */
    private fun sweep(t: Double, from: Double, to: Double, duration: Double): Double {
        val clamped = minOf(t, duration)
        val k = (to - from) / duration
        return from * clamped + k * clamped * clamped / 2 + (t - clamped) * to
    }

    private fun noise(): Double = Random.nextDouble(-1.0, 1.0)

    private fun mix(seconds: Double, wave: (Double) -> Double): ShortArray {
        val n = (SAMPLE_RATE * seconds).toInt()
        return ShortArray(n) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            // Pequeño fundido al final para evitar chasquidos.
            val fade = minOf(1.0, (n - i).toDouble() / (SAMPLE_RATE * 0.01))
            (wave(t) * fade * 0.6 * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private companion object {
        const val SAMPLE_RATE = 22_050
        const val VOLUME = 0.7f
        const val G4 = 392.00; const val FS4 = 369.99; const val F4 = 349.23
        const val C5 = 523.25; const val E5 = 659.25; const val G5 = 783.99; const val C6 = 1046.50; const val E6 = 1318.51
    }
}
