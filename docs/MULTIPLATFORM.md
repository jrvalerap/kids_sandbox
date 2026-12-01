# PetPal multiplataforma: ¿está la base para iOS, escritorio y web?

_Revisión del repositorio a 1 de diciembre de 2026 (rama `main`, commit `879fe34`). Investigación de solo lectura: no se compiló ningún target nuevo._

## Veredicto

**Parcialmente, con una base sólida.** Toda la lógica (`protocol/`, `shared/`) y toda la UI (`composeApp/src/commonMain`) están escritas en código común sin APIs de Android ni de Java, y cada capacidad de plataforma pasa por un puerto (interfaz). Lo que falta para iOS es lo esperado en Kotlin Multiplatform: activar los targets, el motor HTTP Darwin, el punto de entrada `MainViewController`, la app Xcode y **once adaptadores iOS** (voz, almacenamiento, audio sintetizado, idioma, configuración del backend). No hay bloqueos de diseño; el trabajo grueso son los adaptadores de voz y audio y la prueba en dispositivo, que exigen un Mac con Xcode. Escritorio (JVM) es el paso más barato; web (Wasm) es viable pero con más incertidumbre por la voz.

## 1. Qué ya está preparado (verificado en el código)

| Elemento | Estado |
|---|---|
| Módulos KMP | `protocol` y `shared`: `androidTarget()` + `jvm()`. `composeApp`: solo `androidTarget()`. iOS comentado en los tres (`// iosArm64(); iosSimulatorArm64()`). |
| Código común limpio | Ningún `import android.*`, `java.*` ni `javax.*` en `commonMain` ni `commonTest`. Sin `runBlocking`, `Dispatchers.IO`, `String.format`, `@Synchronized` ni `::class.java` en código común. |
| UI | Compose Multiplatform 1.9.0 (`compose.runtime/foundation/material3/ui/components.resources`). Idioma con `androidx.compose.ui.text.intl.Locale` (multiplataforma). |
| ViewModel | `PetViewModel` usa `androidx.lifecycle.ViewModel` desde `org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose` 2.9.4, la variante multiplataforma de JetBrains. |
| Recursos | Textos (`values`, `values-es`, con `<plurals>`), fuentes Sniglet y Plus Jakarta Sans, catálogo de mascotas (`files/pets/*.json`) y listas de palabras (`files/words/*.txt`) en `composeResources`, leídos con `Res.readBytes`: funcionan igual en iOS, escritorio y web. |
| Red | `expect fun createHttpClient()` en `shared/commonMain/.../data/HttpClientFactory.kt`; `actual` con OkHttp en `androidMain` y `jvmMain`. `RemotePetBrain` y `RemoteWordsClient` son Ktor común. |
| Avatar y juegos | Dibujados con `Canvas` de Compose, sin assets de plataforma. Lógica de juegos en `shared`. |
| Canto | `MelodicSongPerformer` (común) combina los puertos `TextToSpeech` y `BackgroundMusic`. |
| DI | Manual en `AppContainer` (`composeApp/src/androidMain/.../PetPalApplication.kt`): es lo único que hay que replicar por plataforma. |
| Documentación | `docs/ARCHITECTURE.md`, sección «Añadir iOS (planificado)», ya describe los pasos básicos. |

Dependencias del catálogo (`gradle/libs.versions.toml`) solo para Android/JVM, todas fuera de `commonMain`: `ktor-client-okhttp`, `kotlinx-coroutines-android`, `androidx-activity-compose`. El servidor (`anthropic-java`, `openai-java`, Netty, logback) no afecta a la app. No hay ninguna dependencia común incompatible con iOS o Wasm.

## 2. Puertos e implementaciones actuales

| Puerto (interfaz) | Dónde se declara | Implementación hoy | Común o solo Android |
|---|---|---|---|
| `PetBrain` | `shared/.../domain/Ports.kt` | `RemotePetBrain` (Ktor) | Común |
| `RemoteWords` | `shared/.../lettercake/LetterCakeWordBank.kt` | `RemoteWordsClient` (Ktor) | Común |
| `PetTexts` | `shared/.../domain/Localization.kt` | `ResourcePetTexts` (recursos Compose) | Común |
| `SongPerformer` | `Ports.kt` | `MelodicSongPerformer` | Común (depende de TTS y música) |
| `SpeechToText` | `Ports.kt` | `AndroidSpeechToText` (`SpeechRecognizer`) | **Solo Android** |
| `TextToSpeech` | `Ports.kt` | `AndroidTextToSpeech` (motor nativo, voz y tono) | **Solo Android** |
| `BackgroundMusic` | `Ports.kt` | `SynthBackgroundMusic` (común, `shared/audio`) sobre el puerto `PcmPlayer` → `AndroidPcmPlayer` (`AudioTrack`) | Síntesis común; reproductor **solo Android** |
| `GameSounds` | `shared/.../domain/GameSounds.kt` | `SynthGameSounds` (común, `shared/audio`) sobre `PcmPlayer`; existe `GameSounds.None` | Síntesis común; reproductor **solo Android** |
| `BackendSettings` | `shared/.../data/BackendSettings.kt` | `KeyValueBackendSettings` (debug) e `InMemoryBackendSettings` (release), elegidos por `createBackendSettings(AppBuildConfig)` | Común; almacén `KeyValueStore` **solo Android** |
| `SkinStore` | `shared/.../skins/PetSkins.kt` | `KeyValueSkinStore` (común) sobre `KeyValueStore` | Común; almacén **solo Android** |
| `RecentWordsStore` | `LetterCakeWordBank.kt` | `KeyValueRecentWordsStore` (común) sobre `KeyValueStore` | Común; almacén **solo Android** |
| `ThemeStore` | `composeApp/.../ui/PetTheme.kt` | `KeyValueThemeStore` (común, `composeApp/commonMain`) sobre `KeyValueStore` | Común; almacén **solo Android** |
| `LanguageSettings` | `composeApp/.../ui/AppLanguage.kt` | `AndroidLanguageSettings` (idioma por app) | **Solo Android** |

Otras dependencias de plataforma que hoy resuelve `MainActivity.kt` y que hay que replicar en cada plataforma:

- **Permiso de micrófono**: `PetApp(requestMicPermission = ...)` recibe una función; en Android usa `RECORD_AUDIO`.
- **Idioma activo**: `PetConfig(locale = ...)` y `vm.setLocale(...)` con el idioma de la pantalla.
- **«Reducir movimiento»**: `LocalReduceMotion` se rellena con la escala de animación de Android.
- **Configuración de compilación**: `BuildConfig.BACKEND_URL`, `BuildConfig.APP_TOKEN` y `BuildConfig.DEBUG` (generados por AGP desde `local.properties`). No existen fuera de Android.
- **Registro**: `android.util.Log` para problemas del catálogo (se pasa como lambda, fácil de sustituir).
- **Ajuste de voz por adb** (`handleVoiceTuning`): solo desarrollo Android, no hace falta en iOS.
- **Red en claro**: `network_security_config.xml` permite `http://` en desarrollo; iOS lo bloquea por defecto (App Transport Security).

Nada de lo anterior está en código común: **no hay bloqueos en `commonMain`**.

## 3. Qué falta para iOS

Requisitos de entorno: **un Mac con Xcode** (Kotlin/Native compila para iOS solo en macOS), versión de Xcode compatible con Kotlin 2.2.20 según la tabla de compatibilidad de Kotlin. Para instalar en un iPhone propio basta un Apple ID gratuito (perfil de 7 días); para TestFlight, distribución a testers o App Store hace falta el **Apple Developer Program** (cuenta de pago) y, para una app infantil, la categoría Kids y sus requisitos de privacidad.

### 3.1 Compilación y estructura

1. **Activar targets** `iosArm64()` e `iosSimulatorArm64()` en `protocol`, `shared` y `composeApp` (en `composeApp`, declarar el framework estático `ComposeApp` con `binaries.framework { baseName = "ComposeApp"; isStatic = true }`). Opcional `iosX64()` solo si hay Macs Intel.
2. **Motor Ktor Darwin**: añadir `ktor-client-darwin` al catálogo, dependencia en `shared/iosMain` y `actual fun createHttpClient()` con `HttpClient(Darwin)` y el mismo `HttpTimeout`. Verificar que el streaming NDJSON (`/v1/chat`) llega frase a frase con `NSURLSession` (la documentación de motores de Ktor no lo detalla: probar en dispositivo).
3. **`MainViewController.kt`** en `composeApp/src/iosMain`: `fun MainViewController() = ComposeUIViewController { ... PetApp(...) }`, con un `IosAppContainer` equivalente a `AppContainer` y el `PetViewModel` creado con `viewModel { }`.
4. **App Xcode `iosApp/`**: app SwiftUI mínima que llama a `MainViewControllerKt.MainViewController()` y una fase de build que ejecuta `./gradlew :composeApp:embedAndSignAppleFrameworkForXcode`. Lo más fácil es generarla con el asistente de Kotlin Multiplatform y copiar `iosApp/`.
5. **`Info.plist`**: `NSMicrophoneUsageDescription` y `NSSpeechRecognitionUsageDescription` (textos en inglés y español, pensados para padres), `CFBundleLocalizations` (`en`, `es`) y, solo en desarrollo, una excepción ATS (`NSAllowsLocalNetworking`) para `http://localhost` o la IP del PC.
6. **Configuración de compilación** (equivalente a `BuildConfig`): generar desde Gradle un `BuildKonfig.kt` común (tarea propia o el plugin BuildKonfig) con `BACKEND_URL`, `APP_TOKEN` y `DEBUG`, leídos de `local.properties` como ahora, o pasarlos desde `Info.plist`/`xcconfig` al `MainViewController`. Sirve también para escritorio y web. El token seguiría siendo extraíble del binario (igual que en la APK): en producción, App Attest.

### 3.2 Adaptadores iOS (en `composeApp/src/iosMain`, Kotlin con interop de Apple)

| Puerto | API de iOS | Notas |
|---|---|---|
| `SpeechToText` | `SFSpeechRecognizer` + `AVAudioEngine` (`SFSpeechAudioBufferRecognitionRequest`, `requiresOnDeviceRecognition` si `supportsOnDeviceRecognition`) | Pedir autorización de reconocimiento y de micrófono; resultados parciales → `SttResult.Partial`; detectar silencio con un temporizador (iOS no cierra solo la frase como Android); configurar `AVAudioSession` (`playAndRecord`) y liberar el motor. Es el adaptador más delicado. |
| `TextToSpeech` | `AVSpeechSynthesizer` + `AVSpeechUtterance` (`pitchMultiplier`, `rate`, `AVSpeechSynthesisVoice(language:)`) | `speak` suspende hasta `didFinish` del delegado; cancelar → `stopSpeakingAtBoundary`. Mapear `VoiceStyle` (tono 0,5–2,0; la escala de `rate` difiere de Android). Mantener una referencia fuerte al sintetizador. |
| `BackgroundMusic` y `GameSounds` | `AVAudioEngine` + `AVAudioPlayerNode` con `AVAudioPCMBuffer` | Hoy la síntesis (`render`, `notes`, `mix` → `ShortArray`) está mezclada con `AudioTrack`. Conviene **mover la generación de muestras a `shared` (común)** y dejar en cada plataforma solo un «reproductor PCM» pequeño. Sirve también para escritorio (`javax.sound.sampled`) y web (Web Audio). |
| `SkinStore`, `ThemeStore`, `RecentWordsStore`, `BackendSettings` (debug) | `NSUserDefaults` | Triviales. Alternativa: una sola implementación común con `multiplatform-settings` (dependencia nueva, evaluar). |
| `LanguageSettings` | `NSUserDefaults` (`AppleLanguages`) o idioma por app de Ajustes de iOS | iOS no cambia el idioma de la app en caliente como Android 13+. Opciones: abrir Ajustes de la app (`UIApplicationOpenSettingsURLString`) o forzar el `Locale` de Compose en la composición. Decidir el comportamiento. |
| Permiso de micrófono | `AVAudioApplication.requestRecordPermission` (iOS 17+) o `AVAudioSession.requestRecordPermission` | Implementar la lambda `requestMicPermission`. |
| «Reducir movimiento» | `UIAccessibility.isReduceMotionEnabled` | Rellenar `LocalReduceMotion`. |

### 3.3 Prueba y publicación

- Simulador (sin micrófono real fiable) y **iPhone físico** para voz, audio y rendimiento de las animaciones `Canvas`.
- Revisar fuentes, áreas seguras (notch, isla), teclado en pantalla y VoiceOver (las `semantics` ya existen).
- Backend: en el simulador `http://localhost:8080` llega al Mac; en un iPhone no hay `adb reverse`: usar la IP del PC en la LAN o el túnel HTTPS.
- Firma (equipo de desarrollo en Xcode), TestFlight y revisión de Apple; antes, la revisión de Legal y Compliance para menores ya prevista en `docs/STATUS.md`.

## 4. Escritorio y web (secundario)

**Escritorio (JVM, Compose Desktop; estable según la documentación de Kotlin):** `shared` ya compila para `jvm()` con OkHttp, y los tests corren en JVM. Faltaría `jvm("desktop")` en `composeApp`, un `main()` con `application { Window { PetApp(...) } }`, almacenamiento con `java.util.prefs.Preferences`, audio PCM con `javax.sound.sampled` y empaquetado con `compose.desktop.nativeDistributions`. **El hueco es la voz**: la JVM no trae STT ni TTS. Opciones: TTS del sistema operativo por proceso (`say` en macOS, SAPI en Windows), STT/TTS en el servidor (cambio de arquitectura y de privacidad) o solo entrada por texto. Útil como herramienta interna de pruebas aunque sea sin voz.

**Web (Kotlin/Wasm, Compose para web en Beta según la documentación de Kotlin):** requiere target `wasmJs` en los tres módulos, motor Ktor para navegador (consultar la tabla de motores de Ktor para `wasmJs`), CORS en el servidor y **reconsiderar el token de app**, que en una web es público. Voz con Web Speech API (`speechSynthesis` es amplio; `SpeechRecognition` no está en todos los navegadores y en Chrome usa un servicio en la nube, lo que importa por tratarse de niños). Audio con Web Audio, almacenamiento con `localStorage`. Viable para una demo; menos maduro y con más preguntas de privacidad que iOS.

## 5. Estimación de esfuerzo

**Son estimaciones, no compromisos.** Supuestos: una persona con experiencia en Kotlin Multiplatform y nociones de iOS, Mac con Xcode ya instalado, iPhone de pruebas disponible, sin cambios de diseño de la UI, sin contar la revisión de Apple ni la de Legal. En días-persona.

### iOS

| # | Tarea | Días-persona |
|---|---|---|
| 1 | Targets iOS en los 3 módulos, framework y primera compilación (resolver avisos de Kotlin/Native) | 0,5–1 |
| 2 | `actual createHttpClient()` Darwin y prueba del streaming NDJSON | 0,5–1 |
| 3 | `MainViewController`, contenedor de dependencias iOS, app Xcode `iosApp/`, `Info.plist` | 1–2 |
| 4 | Configuración de compilación común (URL, token, modo desarrollo) para iOS (y reutilizable en Android) | 0,5–1 |
| 5 | `SpeechToText` con `SFSpeechRecognizer` + `AVAudioEngine`, permisos y sesión de audio | 3–5 |
| 6 | `TextToSpeech` con `AVSpeechSynthesizer` (voz, tono, cancelación, convivencia con el micrófono) | 1,5–3 |
| 7 | Sacar la síntesis de música y sonidos a `shared` + reproductor PCM iOS (`AVAudioEngine`) | 2–3 |
| 8 | Almacenamientos (`NSUserDefaults`) ×4, idioma, «reducir movimiento», permiso de micrófono | 1–2 |
| 9 | Pruebas en simulador y iPhone, ajustes de UI (áreas seguras, teclado, fuentes, VoiceOver, rendimiento) | 3–5 |
| 10 | Firma, TestFlight y documentación (`CLAUDE.md`, `ARCHITECTURE.md`, `STATUS.md`) | 1–2 |
| | **Total iOS** | **14–25** (unas 3–5 semanas) |

### Secundario

| Plataforma | Alcance | Días-persona |
|---|---|---|
| Escritorio | Ventana, almacenamiento, audio y entrada por texto, sin voz | 2–4 |
| Escritorio | Añadir voz del sistema operativo | +3–6 |
| Web (Wasm) | Target, motor HTTP, CORS, Web Speech, Web Audio, almacenamiento, revisión del token | 8–15 |

**Total si se hace todo: 27–50 días-persona** (iOS 14–25 + escritorio con voz 5–10 + web 8–15). El paso 7 (síntesis en común) reduce el coste de escritorio y web y conviene hacerlo primero.

## 6. Orden sugerido

1. Sacar a `shared` la generación de muestras de audio y añadir la configuración de compilación común (se puede hacer y probar en Windows con los tests JVM).
2. Con un Mac: targets, motor Darwin, `MainViewController`, `iosApp/` con adaptadores mínimos (`GameSounds.None`, `InMemoryBackendSettings`, entrada por texto) para ver la app arrancar.
3. TTS, después STT, después audio y almacenamientos.
4. Prueba con niños en iPhone; decidir escritorio o web según el uso real.

## 7. Avances sin Mac

Hecho el 1 de diciembre de 2026 (verificado con los tests JVM y la APK de Android; el sonido falta escucharlo en el teléfono):

- [x] **Síntesis de audio en común** (`shared/src/commonMain/.../audio`): `MusicBoxSynth` (cajita de música) y `GameSoundSynth` (efectos) generan las muestras PCM con las mismas fórmulas, frecuencias y duraciones que antes; `SynthBackgroundMusic` y `SynthGameSounds` (comunes) las reproducen a través del puerto `PcmPlayer` (`playClip` para efectos, `openStream` para la música en bucle). En Android solo queda `AndroidPcmPlayer` (`AudioTrack`, mismos `AudioAttributes` y volúmenes). Tests en `SynthAudioTest` (longitudes, silencio al empezar y al terminar, sin recorte, determinismo con semilla, caché y bucle hasta `stop`).
- [x] **Configuración de compilación común**: `AppBuildConfig(backendUrl, appToken, isDebug)` en `shared/data`, rellenada desde `BuildConfig` en `AppContainer` (único sitio que lee `BuildConfig`). `MainActivity` decide con `container.buildConfig.isDebug` la opción «Servidor» y el ajuste de voz por adb, igual que antes. `createBackendSettings` aplica en común la regla «servidor guardado solo en debug». `toString` oculta el token.
- [x] **Almacenes pequeños en común**: puerto `KeyValueStore` (`shared/storage`) con los nombres de almacén en `StoreNames` (`petpal_pet`, `petpal_ui`, `petpal_games`, `petpal_server`: los mismos archivos de Android, así no se pierden las preferencias guardadas). Claves y formato (palabras separadas por salto de línea) en código común: `KeyValueSkinStore`, `KeyValueRecentWordsStore`, `KeyValueBackendSettings` y `KeyValueThemeStore`. En Android solo queda `AndroidKeyValueStore` (`SharedPreferences`). Tests en `KeyValueStoresTest`.

Pendiente para el Mac (además de lo de la sección 3):

- [ ] `IosPcmPlayer`: `AVAudioEngine` + `AVAudioPlayerNode` con `AVAudioPCMBuffer` (16 bits mono a 22 050 Hz, o convertido a `Float32`); `playClip` suspende hasta el final del búfer; `openStream` encola búferes y hace esperar a `write` cuando hay varios pendientes. Configurar `AVAudioSession` junto con el micrófono y la voz.
- [ ] `IosKeyValueStore`: `NSUserDefaults(suiteName = name)` o claves con prefijo `name.`; `clear()` borra solo ese almacén.
- [ ] `AppBuildConfig` en iOS: desde `Info.plist`/`xcconfig` o un archivo generado por Gradle a partir de `local.properties`; `isDebug` según la configuración de Xcode (Debug/Release).
- [ ] Ámbitos de corrutinas del audio: la música necesita un despachador que admita llamadas bloqueantes (Android: `Dispatchers.IO`; iOS: `Dispatchers.IO` de Kotlin/Native o un hilo propio).
- [ ] `LanguageSettings`, «reducir movimiento» y permiso de micrófono: siguen en `MainActivity`; son pocas líneas por plataforma y dependen de decisiones de iOS (sección 3.2), por eso no se abstrajeron aún.
- [ ] Voz (`SpeechToText`, `TextToSpeech`), targets, motor Darwin, `MainViewController` y app Xcode: sin cambios (secciones 3.1 y 3.2).

## Referencias

- Plataformas y estabilidad de Kotlin y Compose Multiplatform: <https://kotlinlang.org/docs/multiplatform/supported-platforms.html> (iOS y escritorio estables, web con Wasm en Beta, consultado el 1 de diciembre de 2026).
- Motores de cliente de Ktor (`ktor-client-darwin` con `NSURLSession`; OkHttp solo JVM/Android): <https://ktor.io/docs/client-engines.html>.
- Integración de Compose Multiplatform con UIKit (`ComposeUIViewController`): <https://kotlinlang.org/docs/multiplatform/compose-uikit-integration.html>.
- Apple: `SFSpeechRecognizer` (Speech), `AVSpeechSynthesizer` y `AVAudioEngine` (AVFoundation), en <https://developer.apple.com/documentation/>.
