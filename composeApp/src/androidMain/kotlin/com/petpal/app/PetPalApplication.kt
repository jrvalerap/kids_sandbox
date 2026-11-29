package com.petpal.app

import android.app.Application
import com.petpal.app.platform.AndroidSpeechToText
import com.petpal.app.platform.AndroidTextToSpeech
import com.petpal.shared.data.RemotePetBrain
import com.petpal.shared.data.createHttpClient
import com.petpal.shared.domain.PetBrain
import com.petpal.shared.domain.SpeechToText
import com.petpal.shared.domain.TextToSpeech

/**
 * Raíz de composición (inyección de dependencias manual). Aquí, y solo aquí, se decide
 * qué implementación concreta usa cada puerto. Si crece, se puede migrar a Koin sin tocar el dominio.
 */
class PetPalApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(app: Application) {
    private val httpClient by lazy { createHttpClient() }
    val brain: PetBrain by lazy { RemotePetBrain(httpClient, BuildConfig.BACKEND_URL, BuildConfig.APP_TOKEN) }
    val speechToText: SpeechToText by lazy { AndroidSpeechToText(app) }
    val textToSpeech: TextToSpeech by lazy { AndroidTextToSpeech(app) }
}
