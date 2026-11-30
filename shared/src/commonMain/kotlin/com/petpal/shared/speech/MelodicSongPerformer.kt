package com.petpal.shared.speech

import com.petpal.shared.domain.BackgroundMusic
import com.petpal.shared.domain.Song
import com.petpal.shared.domain.SongPerformer
import com.petpal.shared.domain.TextToSpeech
import com.petpal.shared.domain.VoiceStyle

/**
 * "Canta" con un TTS normal: cada verso suena con un tono distinto según un patrón de
 * melodía y un ritmo algo más lento, sobre una música de fondo. No es canto real, pero es
 * expresivo y funciona sin conexión ni licencias. Lógica común a todas las plataformas.
 */
class MelodicSongPerformer(
    private val tts: TextToSpeech,
    private val music: BackgroundMusic,
    private val melody: List<VoiceStyle> = DEFAULT_MELODY,
) : SongPerformer {

    override suspend fun perform(song: Song, locale: String, onLine: (index: Int) -> Unit) {
        music.start()
        try {
            song.lines.forEachIndexed { index, line ->
                onLine(index)
                tts.speak(SpeechText.sanitize(line), locale, styleFor(index))
            }
        } finally {
            music.stop() // también al cancelar (el usuario interrumpe)
        }
    }

    /** Estilo del verso [index]: recorre la melodía en bucle. */
    fun styleFor(index: Int): VoiceStyle = melody[index % melody.size]

    companion object {
        /**
         * Sube y baja como una canción infantil; el último verso de cada estrofa "resuelve" abajo.
         * Valores relativos a la voz normal de la mascota (1.0).
         */
        val DEFAULT_MELODY = listOf(
            VoiceStyle(pitch = 1.05f, rate = 0.85f),
            VoiceStyle(pitch = 1.25f, rate = 0.85f),
            VoiceStyle(pitch = 1.15f, rate = 0.85f),
            VoiceStyle(pitch = 0.92f, rate = 0.80f),
        )
    }
}
