package com.petpal.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.viewmodel.compose.viewModel
import com.petpal.app.ui.PetApp
import com.petpal.app.ui.PetViewModel
import com.petpal.shared.domain.PetConfig
import java.util.Locale

class MainActivity : ComponentActivity() {

    private var onMicGranted: (() -> Unit)? = null

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val callback = onMicGranted
        onMicGranted = null
        if (granted) callback?.invoke()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PetPalApplication).container

        setContent {
            val vm = viewModel {
                PetViewModel(
                    brain = container.brain,
                    stt = container.speechToText,
                    tts = container.textToSpeech,
                    // Idioma del dispositivo (o el elegido para la app en Ajustes, Android 13+).
                    config = PetConfig(locale = Locale.getDefault().toLanguageTag()),
                )
            }
            PetApp(viewModel = vm, requestMicPermission = ::withMicPermission)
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
