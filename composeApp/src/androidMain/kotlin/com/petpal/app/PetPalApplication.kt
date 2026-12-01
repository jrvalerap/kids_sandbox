package com.petpal.app

import android.app.Application
import com.petpal.app.platform.AndroidSpeechToText
import com.petpal.app.platform.AndroidSkinStore
import com.petpal.app.platform.AndroidRecentWordsStore
import com.petpal.app.platform.AndroidThemeStore
import com.petpal.app.ui.ThemeStore
import com.petpal.shared.skins.SkinStore
import com.petpal.app.platform.AndroidTextToSpeech
import com.petpal.app.platform.SynthBackgroundMusic
import com.petpal.app.platform.SynthGameSounds
import com.petpal.shared.domain.GameSounds
import com.petpal.app.platform.AndroidBackendSettings
import com.petpal.shared.data.BackendEndpoint
import com.petpal.shared.data.BackendSettings
import com.petpal.shared.data.DevOptions
import com.petpal.app.platform.AndroidClock
import com.petpal.app.platform.AndroidParentalStore
import com.petpal.shared.parental.Clock
import com.petpal.shared.data.InMemoryBackendSettings
import com.petpal.shared.data.RemotePetBrain
import com.petpal.shared.data.RemoteWordsClient
import com.petpal.shared.games.lettercake.LetterCakeWordBank
import com.petpal.app.ui.games.readLocalWords
import com.petpal.shared.data.createHttpClient
import com.petpal.shared.domain.PetBrain
import com.petpal.shared.domain.SpeechToText
import com.petpal.shared.domain.SongPerformer
import com.petpal.shared.domain.TextToSpeech
import com.petpal.shared.speech.MelodicSongPerformer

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
    /** Funciones solo de desarrollo (PC-03): se decide una sola vez, aquí, con la marca de compilación de desarrollo. */
    val devOptions = DevOptions(BuildConfig.DEBUG)
    /** Servidor: el de la compilación, o el guardado en el teléfono desde el menú (solo en debug). */
    val backendSettings: BackendSettings by lazy {
        val default = BackendEndpoint(BuildConfig.BACKEND_URL, BuildConfig.APP_TOKEN)
        if (devOptions.persistentServer) AndroidBackendSettings(app, default) else InMemoryBackendSettings(default)
    }
    /** Zona para padres: ajustes y uso del día, solo en el teléfono. */
    val parentalStore: AndroidParentalStore by lazy { AndroidParentalStore(app) }
    val clock: Clock = AndroidClock
    val brain: PetBrain by lazy { RemotePetBrain(httpClient) { backendSettings.current } }
    val speechToText: SpeechToText by lazy { AndroidSpeechToText(app) }
    val nativeTts: AndroidTextToSpeech by lazy { AndroidTextToSpeech(app) }
    val textToSpeech: TextToSpeech get() = nativeTts
    // Opción 1 de canto: voz melódica + música sintetizada. Para canto real, cambiar solo esta línea.
    val skinStore: SkinStore by lazy { AndroidSkinStore(app) }
    val themeStore: ThemeStore by lazy { AndroidThemeStore(app) }
    val songPerformer: SongPerformer by lazy { MelodicSongPerformer(textToSpeech, SynthBackgroundMusic()) }
    // Efectos de sonido de los juegos, sintetizados (sin archivos de audio).
    val gameSounds: GameSounds by lazy { SynthGameSounds() }
    // «Pastel de letras»: palabras nuevas del servidor (generadas por la IA y filtradas) con la lista local de respaldo.
    val letterCakeWords: LetterCakeWordBank by lazy {
        LetterCakeWordBank(
            ::readLocalWords,
            RemoteWordsClient(httpClient, endpoint = { backendSettings.current }),
            // Las recientes se guardan para no repetirlas al volver a abrir la app.
            recent = AndroidRecentWordsStore(app),
        )
    }
}
