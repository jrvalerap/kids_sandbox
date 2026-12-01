package com.petpal.shared.audio

import com.petpal.shared.domain.GameSound
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SynthAudioTest {

    @Test
    fun musicStepHasFixedLengthAndIsDeterministic() {
        val expected = (MusicBoxSynth.SAMPLE_RATE * MusicBoxSynth.STEP_SECONDS).toInt()
        for (step in 0 until MusicBoxSynth.MELODY.size) {
            val pcm = MusicBoxSynth.renderStep(step)
            assertEquals(expected, pcm.size)
            assertContentEquals(pcm, MusicBoxSynth.renderStep(step))
        }
        // El paso 0 es la primera nota con el primer bajo; los pasos impares no llevan bajo.
        assertContentEquals(
            MusicBoxSynth.renderNote(MusicBoxSynth.MELODY[0], MusicBoxSynth.BASS[0]),
            MusicBoxSynth.renderStep(0),
        )
    }

    @Test
    fun musicStartsSilentAndStaysBelowClipping() {
        val pcm = MusicBoxSynth.renderStep(0)
        assertEquals(0, pcm[0].toInt()) // ataque desde cero: sin chasquido al empezar
        val peak = pcm.maxOf { abs(it.toInt()) }
        assertTrue(peak > 1_000, "la nota debe oírse (pico=$peak)")
        assertTrue(peak < Short.MAX_VALUE, "sin recorte (pico=$peak)")
    }

    @Test
    fun gameSoundsHaveExpectedLengths() {
        val synth = GameSoundSynth(Random(1))
        val rate = GameSoundSynth.SAMPLE_RATE
        val seconds = mapOf(
            GameSound.CLAP to 0.09, GameSound.RELOAD to 0.26, GameSound.SHOOT to 0.22, GameSound.BLOCK to 0.45,
            GameSound.REFLECT to 0.42, GameSound.COLLIDE to 0.5, GameSound.POP to 0.16, GameSound.CORRECT to 0.08 * 3 + 0.3,
            GameSound.OOPS to 0.3, GameSound.WIN to 0.11 * 4 + 0.35, GameSound.LOSE to 0.95, GameSound.MUNCH to 0.5,
        )
        assertEquals(GameSound.entries.toSet(), seconds.keys)
        seconds.forEach { (sound, s) -> assertEquals((rate * s).toInt(), synth.render(sound).size, "$sound") }
    }

    @Test
    fun gameSoundsAreAudibleAndFadeOut() {
        val synth = GameSoundSynth(Random(7))
        GameSound.entries.forEach { sound ->
            val pcm = synth.render(sound)
            assertTrue(pcm.maxOf { abs(it.toInt()) } > 1_000, "$sound debe oírse")
            // Fundido final: la última muestra es casi silencio (evita chasquidos).
            assertTrue(abs(pcm.last().toInt()) < 300, "$sound termina en silencio")
        }
    }

    @Test
    fun gameSoundsAreDeterministicWithSeed() {
        GameSound.entries.forEach { sound ->
            assertContentEquals(GameSoundSynth(Random(42)).render(sound), GameSoundSynth(Random(42)).render(sound), "$sound")
        }
        // Sin ruido, el sonido no depende de la semilla.
        assertContentEquals(GameSoundSynth(Random(1)).render(GameSound.WIN), GameSoundSynth(Random(2)).render(GameSound.WIN))
    }

    @Test
    fun sweepAccumulatesPhaseAndHoldsFinalFrequency() {
        // De 100 a 300 Hz en 1 s: fase = 100 + 200/2 = 200 ciclos; después sigue a 300 Hz.
        assertEquals(200.0, GameSoundSynth.sweep(1.0, 100.0, 300.0, 1.0), 1e-9)
        assertEquals(500.0, GameSoundSynth.sweep(2.0, 100.0, 300.0, 1.0), 1e-9)
        assertEquals(0.0, GameSoundSynth.sweep(0.0, 100.0, 300.0, 1.0), 1e-9)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun gameSoundsPlayCachedClipsOnThePlayer() = runTest {
        val player = FakePcmPlayer()
        val sounds = SynthGameSounds(player, backgroundScope, GameSoundSynth(Random(3)))
        sounds.play(GameSound.POP)
        sounds.play(GameSound.POP)
        runCurrent()
        assertEquals(2, player.clips.size)
        assertTrue(player.clips[0] === player.clips[1], "el segundo uso sale de la caché")
        assertEquals(GameSoundSynth.SAMPLE_RATE, player.clipRates.single().first)
        assertEquals(PcmUsage.GAME_EFFECT, player.clipRates.single().second)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun backgroundMusicLoopsUntilStoppedAndClosesStream() = runTest {
        val player = FakePcmPlayer()
        lateinit var music: SynthBackgroundMusic
        player.onWrite = { count -> if (count == 5) music.stop() }
        music = SynthBackgroundMusic(player, backgroundScope)
        music.start()
        music.start() // ya sonando: no abre otro flujo
        runCurrent()
        val stream = player.streams.single()
        assertEquals(5, stream.writes.size)
        assertTrue(stream.closed)
        assertContentEquals(MusicBoxSynth.renderStep(4), stream.writes[4])
        assertEquals(PcmUsage.MUSIC to MusicBoxSynth.SAMPLE_RATE, stream.usage to stream.sampleRate)
    }

    private class FakePcmPlayer : PcmPlayer {
        val clips = mutableListOf<ShortArray>()
        val clipRates = mutableSetOf<Pair<Int, PcmUsage>>()
        val streams = mutableListOf<FakeStream>()
        var onWrite: (Int) -> Unit = {}

        override suspend fun playClip(pcm: ShortArray, sampleRate: Int, volume: Float, usage: PcmUsage) {
            clips += pcm
            clipRates += sampleRate to usage
        }

        override fun openStream(sampleRate: Int, volume: Float, usage: PcmUsage): PcmStream =
            FakeStream(sampleRate, usage).also { streams += it }

        inner class FakeStream(val sampleRate: Int, val usage: PcmUsage) : PcmStream {
            val writes = mutableListOf<ShortArray>()
            var closed = false
            override fun write(pcm: ShortArray) {
                writes += pcm
                onWrite(writes.size)
            }
            override fun close() { closed = true }
        }
    }
}
