package com.petpal.app.platform

import android.content.Context
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.petpal.shared.domain.TextToSpeech
import com.petpal.shared.domain.VoiceStyle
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

    private val appContext = context.applicationContext
    private val pending = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private var currentLocale: String? = null

    /** Ajustes de voz guardados en el dispositivo (motor, voz preferida y tono base). */
    private val prefs = appContext.getSharedPreferences("petpal_voice", Context.MODE_PRIVATE)
    private val basePitch: Float get() = prefs.getFloat(KEY_PITCH, PET_PITCH)

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onDone(utteranceId: String?) = finish(utteranceId)
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = finish(utteranceId)
        override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId)
        override fun onStop(utteranceId: String?, interrupted: Boolean) = finish(utteranceId)
    }

    @Volatile private var ready = CompletableDeferred<Boolean>()
    @Volatile private var engine: AndroidTts = createEngine(prefs.getString(KEY_ENGINE, null))

    /** Crea el motor indicado (paquete, p. ej. "com.samsung.SMT"); null = motor por defecto del sistema. */
    private fun createEngine(enginePackage: String?): AndroidTts {
        val initialized = CompletableDeferred<Boolean>()
        ready = initialized
        return AndroidTts(appContext, { status -> initialized.complete(status == AndroidTts.SUCCESS) }, enginePackage).apply {
            setOnUtteranceProgressListener(progressListener)
        }
    }

    /**
     * Cambia motor, voz preferida y/o tono base y los guarda. null = sin cambios.
     * [enginePackage] = "default" vuelve al motor del sistema. Al cambiar de motor se olvida la voz
     * guardada (los nombres de voz son propios de cada motor) salvo que se indique una nueva.
     */
    fun setPreferences(voiceName: String?, pitch: Float?, enginePackage: String? = null) {
        val newEngine = enginePackage?.takeUnless { it == DEFAULT_ENGINE }
        val engineChanged = enginePackage != null && newEngine != prefs.getString(KEY_ENGINE, null)
        prefs.edit().apply {
            if (enginePackage != null) if (newEngine == null) remove(KEY_ENGINE) else putString(KEY_ENGINE, newEngine)
            if (voiceName != null) putString(KEY_VOICE, voiceName) else if (engineChanged) remove(KEY_VOICE)
            if (pitch != null) putFloat(KEY_PITCH, pitch.coerceIn(0.5f, 2.0f))
        }.apply()
        if (engineChanged) {
            stop()
            engine.shutdown()
            engine = createEngine(newEngine)
            Log.i(TAG, "Motor de voz: ${newEngine ?: "por defecto del sistema"}")
        }
        currentLocale = null // fuerza a re-elegir la voz en la próxima frase
    }

    override suspend fun speak(text: String, locale: String, style: VoiceStyle) {
        if (!ready.await()) return
        // El estilo es relativo a la voz de la mascota (p. ej. un verso cantado algo más agudo y lento).
        engine.setPitch(basePitch * style.pitch)
        engine.setSpeechRate(PET_RATE * style.rate)
        if (currentLocale != locale) {
            selectBestVoice(Locale.forLanguageTag(locale))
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

    /**
     * Elige la mejor voz instalada para el idioma: mayor calidad, mismo país si existe, preferiblemente
     * sin red (funciona offline y sin esperas) y con menor latencia. Si no hay ninguna, deja la del idioma.
     */
    private fun selectBestVoice(locale: Locale) {
        engine.language = locale
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        logVoices(voices, locale)
        // 1º la voz elegida por el usuario (si existe para este idioma); 2º las preferidas de PetPal; 3º la mejor del ranking.
        val ranked = rankVoices(voices, locale)
        val preferredNames = listOfNotNull(prefs.getString(KEY_VOICE, null)) + DEFAULT_VOICES
        val best = preferredNames.firstNotNullOfOrNull { name -> ranked.firstOrNull { it.name == name } }
            ?: ranked.firstOrNull() ?: return
        engine.voice = best
        Log.i(TAG, "Voz elegida: ${best.name} (calidad=${best.quality}, red=${best.isNetworkConnectionRequired})")
    }

    private fun logVoices(voices: Collection<Voice>, locale: Locale) {
        voices.filter { it.locale.language == locale.language }.sortedBy { it.name }.forEach {
            Log.d(TAG, "voz ${it.name} locale=${it.locale} calidad=${it.quality} latencia=${it.latency} red=${it.isNetworkConnectionRequired} rasgos=${it.features}")
        }
    }

    private fun finish(id: String?) {
        id?.let { pending.remove(it)?.complete(Unit) }
    }

    companion object {
        private const val TAG = "PetPalTts"
        private const val PET_PITCH = 1.35f // voz más aguda, de "mascota"
        private const val PET_RATE = 1.0f
        private const val NOT_INSTALLED = "notInstalled" // rasgo que el motor de Google pone a voces sin descargar
        private const val KEY_VOICE = "voice"
        private const val KEY_PITCH = "pitch"
        private const val KEY_ENGINE = "engine"
        const val DEFAULT_ENGINE = "default"

        /** Voces preferidas de Pipo por orden (se eligen escuchándolas; ver docs/STATUS.md). */
        val DEFAULT_VOICES: List<String> = listOf(
            "es-us-x-esd-local", // español: elegida en audición (29 de noviembre de 2026), tono 1.35
        )

        /** Ordena las voces de mejor a peor para [locale] (función pura, sin estado del motor). */
        fun rankVoices(voices: Collection<Voice>, locale: Locale): List<Voice> =
            voices.filter { it.locale.language == locale.language && NOT_INSTALLED !in it.features.orEmpty() }
                .sortedWith(
                    compareByDescending<Voice> { it.locale.country == locale.country }
                        .thenByDescending { it.quality }
                        .thenBy { it.isNetworkConnectionRequired }
                        .thenBy { it.latency },
                )
    }
}
