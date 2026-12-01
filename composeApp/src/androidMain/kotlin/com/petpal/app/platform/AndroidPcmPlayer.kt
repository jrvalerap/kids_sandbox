package com.petpal.app.platform

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.petpal.shared.audio.PcmPlayer
import com.petpal.shared.audio.PcmStream
import com.petpal.shared.audio.PcmUsage
import kotlinx.coroutines.delay

/**
 * Reproductor PCM (16 bits, mono) con `AudioTrack`. Solo reproduce: la síntesis de la música y de los
 * efectos está en `shared` (código común).
 */
class AndroidPcmPlayer : PcmPlayer {

    override suspend fun playClip(pcm: ShortArray, sampleRate: Int, volume: Float, usage: PcmUsage) {
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes(usage))
            .setAudioFormat(format(sampleRate))
            .setBufferSizeInBytes(pcm.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        try {
            track.write(pcm, 0, pcm.size)
            track.setVolume(volume)
            track.play()
            delay(pcm.size * 1000L / sampleRate + 80)
        } finally {
            track.release()
        }
    }

    override fun openStream(sampleRate: Int, volume: Float, usage: PcmUsage): PcmStream {
        val minBuffer = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes(usage))
            .setAudioFormat(format(sampleRate))
            .setBufferSizeInBytes(minBuffer * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track.setVolume(volume)
        track.play()
        return object : PcmStream {
            override fun write(pcm: ShortArray) {
                track.write(pcm, 0, pcm.size)
            }

            override fun close() {
                track.pause()
                track.flush()
                track.release()
            }
        }
    }

    private fun attributes(usage: PcmUsage): AudioAttributes = when (usage) {
        PcmUsage.MUSIC -> AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        PcmUsage.GAME_EFFECT -> AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    private fun format(sampleRate: Int): AudioFormat = AudioFormat.Builder()
        .setSampleRate(sampleRate)
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
        .build()
}
