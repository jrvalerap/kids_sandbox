package com.petpal.app

import android.Manifest
import android.content.pm.PackageManager
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.remember
import android.provider.Settings
import com.petpal.app.ui.LocalReduceMotion
import com.petpal.app.platform.AndroidLanguageSettings
import com.petpal.app.platform.AppLocale
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.viewmodel.compose.viewModel
import com.petpal.app.ui.PetApp
import com.petpal.app.ui.PetViewModel
import com.petpal.app.ui.ResourcePetTexts
import com.petpal.app.ui.skins.loadPetCatalog
import com.petpal.shared.domain.PetMessage
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.petpal.shared.domain.PetConfig
import java.util.Locale

class MainActivity : ComponentActivity() {

    private companion object {
        const val EXTRA_VOICE = "voice"
        const val EXTRA_PITCH = "pitch"
        const val EXTRA_ENGINE = "engine"
    }

    private var onMicGranted: (() -> Unit)? = null

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val callback = onMicGranted
        onMicGranted = null
        if (granted) callback?.invoke()
    }

    // Idioma elegido en la app (Android < 13; en 13+ lo aplica el sistema).
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    /** Idioma activo de esta pantalla (el elegido en la app o el del teléfono). */
    private val activeLocale: String get() = resources.configuration.locales[0].toLanguageTag()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PetPalApplication).container
        val languageSettings = AndroidLanguageSettings(this)

        setContent {
            val vm = viewModel {
                PetViewModel(
                    brain = container.brain,
                    stt = container.speechToText,
                    tts = container.textToSpeech,
                    singer = container.songPerformer,
                    gameSounds = container.gameSounds,
                    skinStore = container.skinStore,
                    themeStore = container.themeStore,
                    letterCakeWords = container.letterCakeWords,
                    parentalStore = container.parentalStore,
                    usageStore = container.parentalStore.usage,
                    clock = container.clock,
                    catalogLoader = { loadPetCatalog { android.util.Log.w("PetPal", it) } },
                    // Idioma del dispositivo (o el elegido para la app en Ajustes, Android 13+).
                    config = PetConfig(locale = activeLocale),
                )
            }
            // El ViewModel sobrevive al cambio de idioma: se le pasa el idioma activo en cada creación.
            LaunchedEffect(activeLocale) { vm.setLocale(activeLocale) }
            // Límite diario (PC-04): solo cuenta el tiempo con la app en primer plano.
            DisposableEffect(vm) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> vm.onForeground()
                        Lifecycle.Event.ON_STOP -> vm.onBackground()
                        else -> Unit
                    }
                }
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer) }
            }
            // «Reducir movimiento»: animaciones desactivadas en el sistema (escala 0).
            val reduceMotion = remember {
                Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
            }
            CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
                PetApp(
                    viewModel = vm,
                    requestMicPermission = ::withMicPermission,
                    language = languageSettings,
                    // Opción «Servidor» del menú: solo en compilaciones de desarrollo.
                    server = container.devOptions.serverSettingsForMenu(container.backendSettings),
                )
            }
        }
        handleVoiceTuning(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleVoiceTuning(intent)
    }

    /**
     * Solo en desarrollo: probar voces y tono desde adb, p. ej.
     *   adb shell am start -n com.petpal.app/.MainActivity --es voice es-es-x-eea-local --ef pitch 1.2
     *   adb shell am start -n com.petpal.app/.MainActivity --es engine com.samsung.SMT   (motor de Samsung; "default" = del sistema)
     * Guarda la elección en el dispositivo y Pipo saluda con ella.
     */
    private fun handleVoiceTuning(intent: Intent?) {
        val container = (application as PetPalApplication).container
        if (!container.devOptions.voiceTuning || intent == null) return
        val voice = intent.getStringExtra(EXTRA_VOICE)
        val pitch = intent.getFloatExtra(EXTRA_PITCH, Float.NaN).takeUnless { it.isNaN() }
        val engine = intent.getStringExtra(EXTRA_ENGINE)
        if (voice == null && pitch == null && engine == null) return
        container.nativeTts.setPreferences(voice, pitch, engine)
        lifecycleScope.launch {
            container.nativeTts.speak(ResourcePetTexts.get(PetMessage.GREETING), activeLocale)
        }
    }

    /** Pide el permiso de micrófono justo cuando hace falta (no al abrir la app). */
    private fun withMicPermission(onGranted: () -> Unit) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            onGranted()
        } else {
            onMicGranted = onGranted
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}
