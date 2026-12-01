package com.petpal.shared.audio

import com.petpal.shared.domain.BackgroundMusic
import com.petpal.shared.domain.GameSound
import com.petpal.shared.domain.GameSounds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Música de fondo sintetizada ([MusicBoxSynth]) en bucle sobre un [PcmPlayer] de la plataforma.
 * [scope] debe usar un despachador que admita llamadas bloqueantes (en Android, `Dispatchers.IO`),
 * porque [PcmStream.write] espera a que haya hueco en el búfer.
 */
class SynthBackgroundMusic(
    private val player: PcmPlayer,
    private val scope: CoroutineScope,
) : BackgroundMusic {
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
        val stream = player.openStream(MusicBoxSynth.SAMPLE_RATE, MusicBoxSynth.VOLUME, PcmUsage.MUSIC)
        try {
            var step = 0
            // Una nota por paso; se comprueba la cancelación entre notas.
            while (isActive) {
                stream.write(MusicBoxSynth.renderStep(step))
                step++
            }
        } finally {
            stream.close()
        }
    }
}

/**
 * Efectos de sonido de los juegos sintetizados ([GameSoundSynth]) sobre un [PcmPlayer] de la plataforma.
 * Cada sonido se genera la primera vez que se pide y se guarda en caché.
 */
class SynthGameSounds(
    private val player: PcmPlayer,
    private val scope: CoroutineScope,
    private val synth: GameSoundSynth = GameSoundSynth(),
) : GameSounds {
    private val mutex = Mutex()
    private val cache = mutableMapOf<GameSound, ShortArray>()

    override fun play(sound: GameSound) {
        scope.launch {
            val pcm = mutex.withLock { cache.getOrPut(sound) { synth.render(sound) } }
            player.playClip(pcm, GameSoundSynth.SAMPLE_RATE, GameSoundSynth.VOLUME, PcmUsage.GAME_EFFECT)
        }
    }
}
