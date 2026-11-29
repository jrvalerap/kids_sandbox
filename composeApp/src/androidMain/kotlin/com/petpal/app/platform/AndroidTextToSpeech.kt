package com.petpal.app.platform

import android.content.Context
import android.speech.tts.UtteranceProgressListener
import com.petpal.shared.domain.TextToSpeech
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import android.speech.tts.TextToSpeech as AndroidTts

/**
 * Adaptador de texto a voz con el motor nativo. Cada llamada a [speak] suspende hasta que
 * termina esa frase, lo que permite encadenar frases a medida que llegan del stream.
 * Sustituible por una voz propia (p. ej. TTS en la nube) implementando el mismo puerto.
 */
class AndroidTextToSpeech(context: Context) : TextToSpeech {

    private val ready = CompletableDeferred<Boolean>()
    private val pending = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private var currentLocale: String? = null

    private val engine: AndroidTts = AndroidTts(context.applicationContext) { status ->
        ready.complete(status == AndroidTts.SUCCESS)
    }

    init {
        engine.setPitch(PET_PITCH)
        engine.setSpeechRate(PET_RATE)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = finish(utteranceId)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finish(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = finish(utteranceId)
        })
    }

    override suspend fun speak(text: String, locale: String) {
        if (!ready.await()) return
        if (currentLocale != locale) {
            engine.language = Locale.forLanguageTag(locale)
            currentLocale = locale
        }
        val id = UUID.randomUUID().toString()
        val done = CompletableDeferred<Unit>().also { pending[id] = it }
        engine.speak(text, AndroidTts.QUEUE_ADD, null, id)
        try {
            done.await()
        } catch (e: CancellationException) {
            engine.stop()
            throw e
        } finally {
            pending.remove(id)
        }
    }

    override fun stop() {
        engine.stop()
        pending.values.forEach { it.complete(Unit) }
        pending.clear()
    }

    fun shutdown() {
        stop()
        engine.shutdown()
    }

    private fun finish(id: String?) {
        id?.let { pending.remove(it)?.complete(Unit) }
    }

    private companion object {
        const val PET_PITCH = 1.35f // voz más aguda, de "mascota"
        const val PET_RATE = 1.0f
    }
}
