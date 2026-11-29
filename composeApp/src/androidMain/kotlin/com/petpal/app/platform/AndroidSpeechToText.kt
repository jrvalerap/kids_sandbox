package com.petpal.app.platform

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.petpal.shared.domain.SpeechToText
import com.petpal.shared.domain.SttFailure
import com.petpal.shared.domain.SttResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn

/**
 * Adaptador de voz a texto con el reconocedor nativo de Android.
 *
 * Primero intenta reconocimiento en el dispositivo (privacidad y latencia). Si el teléfono no
 * tiene el paquete de idioma offline (errores 12/13), reintenta en línea en el mismo turno y
 * lo recuerda durante la sesión para no repetir el fallo.
 * SpeechRecognizer exige el hilo principal: por eso flowOn(Dispatchers.Main).
 */
class AndroidSpeechToText(private val context: Context) : SpeechToText {

    private var recognizer: SpeechRecognizer? = null

    /** Idiomas para los que el reconocimiento offline no está disponible en este dispositivo. */
    private val offlineUnavailable = mutableSetOf<String>()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun listen(locale: String): Flow<SttResult> = callbackFlow {
        val granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            trySend(SttResult.Failure(SttFailure.NO_PERMISSION))
            close()
            return@callbackFlow
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            trySend(SttResult.Failure(SttFailure.NOT_AVAILABLE))
            close()
            return@callbackFlow
        }

        fun intent(preferOffline: Boolean) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
        }

        // Un único reconocedor por escucha: destruirlo y crear otro corta la conexión con el
        // servicio de voz (error 11). Para pasar a "en línea" se reutiliza el mismo.
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        var preferOffline = locale !in offlineUnavailable
        r.setRecognitionListener(object : RecognitionListener {
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults.firstResult()?.let { trySend(SttResult.Partial(it)) }
            }

            override fun onResults(results: Bundle?) {
                val text = results.firstResult()
                trySend(if (text.isNullOrBlank()) SttResult.Failure(SttFailure.NO_MATCH) else SttResult.Final(text))
                close()
            }

            override fun onError(error: Int) {
                if (preferOffline && error in LANGUAGE_PACK_ERRORS) {
                    Log.i(TAG, "Sin paquete offline para $locale (error $error): se usa reconocimiento en línea")
                    offlineUnavailable += locale
                    preferOffline = false
                    // Fuera del callback y con una pausa breve: el servicio aún está cerrando la sesión anterior.
                    mainHandler.postDelayed({ if (recognizer === r) r.startListening(intent(preferOffline = false)) }, RETRY_DELAY_MS)
                    return
                }
                Log.w(TAG, "Error de reconocimiento: $error")
                trySend(SttResult.Failure(mapError(error)))
                close()
            }

            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        r.startListening(intent(preferOffline))

        awaitClose {
            recognizer?.destroy()
            recognizer = null
        }
    }.flowOn(Dispatchers.Main)

    override fun stopListening() {
        recognizer?.stopListening()
    }

    private fun Bundle?.firstResult(): String? =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    private fun mapError(code: Int): SttFailure = when (code) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SttFailure.NO_PERMISSION
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SttFailure.NO_MATCH
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        SpeechRecognizer.ERROR_SERVER -> SttFailure.NETWORK
        in LANGUAGE_PACK_ERRORS -> SttFailure.NOT_AVAILABLE
        else -> SttFailure.UNKNOWN
    }

    private companion object {
        const val TAG = "PetPalStt"
        // ERROR_LANGUAGE_NOT_SUPPORTED (12) y ERROR_LANGUAGE_UNAVAILABLE (13), API 31+; literales para minSdk 26.
        val LANGUAGE_PACK_ERRORS = setOf(12, 13)
        const val RETRY_DELAY_MS = 300L
    }
}
