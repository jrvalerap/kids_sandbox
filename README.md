# PetPal

PetPal es una mascota virtual que conversa por voz: el niño o la niña toca un botón y habla, y la mascota responde en voz alta, cambia de emoción y puede proponer juegos (tres en raya, Vaquerito y Pastel de letras). La app está hecha con **Kotlin Multiplatform + Compose Multiplatform** (Android primero, iOS planificado) y usa un **backend Ktor** como proxy hacia la API de Claude, de modo que ninguna clave de IA viaja en la app.

La arquitectura, las decisiones de diseño, las pautas de seguridad y protección de menores y la hoja de ruta están en [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Estructura del repositorio

| Ruta | Contenido |
|---|---|
| `protocol/` | Contrato de red compartido entre app y servidor (`ChatRequest`, `ChatEvent`, `Emotion`, `GameId`). KMP. |
| `shared/` | Lógica común: puertos del dominio, `PetController` (máquina de estados), `SentenceChunker`, `RemotePetBrain` (cliente NDJSON), juegos y tests. KMP. |
| `composeApp/` | UI en Compose Multiplatform y adaptadores Android (reconocimiento de voz, TTS, `MainActivity`). |
| `server/` | Backend Ktor (JVM) que llama a la API de Claude con el Anthropic Java SDK. En construcción. |
| `docs/` | Documentación de arquitectura. |
| `gradle/libs.versions.toml` | Catálogo de versiones (Kotlin, Compose, Ktor, AGP, SDK de Anthropic). |

## Requisitos

- **JDK 17**.
- **Android SDK** (compileSdk 36, minSdk 26) y un emulador o dispositivo Android. Android Studio lo instala todo.
- Una clave de la API de Anthropic para ejecutar el backend (la configura cada desarrollador; nunca se sube al repositorio).

**Nota para Windows:** si Gradle falla con `Unable to establish loopback connection`, define esta variable en la sesión de PowerShell antes de ejecutar `gradlew.bat`:

```powershell
$env:JAVA_TOOL_OPTIONS="-Djdk.net.unixdomain.tmpdir=$env:USERPROFILE\.gradle"
```

## Ejecutar el backend

Define tu clave en la sesión (no la escribas en archivos versionados) y arranca el servidor:

```powershell
$env:ANTHROPIC_API_KEY = "<tu clave>"
.\gradlew.bat :server:run
```

El backend puede usar varios cerebros (Claude, OpenAI) con respaldo automático. Variables principales:

| Variable | Uso |
|---|---|
| `PET_BRAINS` | Cerebros en orden de respaldo, p. ej. `claude,openai`. Por defecto `claude`. |
| `ANTHROPIC_API_KEY` / `CLAUDE_MODEL` | Clave y modelo de Claude (modelo por defecto `claude-opus-5-5`). |
| `OPENAI_API_KEY` / `OPENAI_MODEL` | Clave y modelo de OpenAI (ambos obligatorios para habilitarlo). |
| `APP_TOKEN` | Token bearer que debe enviar la app. Debe coincidir con `petpal.appToken` de la app (por defecto `dev-token`). |

Detalles en [server/README.md](server/README.md).

## Ejecutar la app en el emulador

Con el emulador abierto y el backend en marcha:

```powershell
.\gradlew.bat :composeApp:installDebug
```

Por defecto la app se conecta a `http://10.0.2.2:8080` (la máquina anfitriona vista desde el emulador). Para un dispositivo físico u otro backend, sobrescribe los valores en `local.properties` (no versionado), en la raíz del repositorio:

```properties
petpal.backendUrl=https://mi-backend.example.com
petpal.appToken=mi-token
```

Con un **teléfono físico por USB**, usa `petpal.backendUrl=http://localhost:8080` en `local.properties` y redirige el puerto con:

```powershell
adb reverse tcp:8080 tcp:8080
```

La app está en inglés y español y sigue el idioma del dispositivo. Para probar otro idioma solo en PetPal:

```powershell
adb shell cmd locale set-app-locales com.petpal.app --locales es-ES
```

El tráfico HTTP sin cifrar solo se permite hacia `10.0.2.2`, `localhost` y `127.0.0.1`; cualquier otro backend debe usar HTTPS. Si el emulador no tiene micrófono, usa el botón **Escribir** para conversar por texto.

## Ejecutar los tests

```powershell
.\gradlew.bat :shared:jvmTest :server:test
```

`:shared:jvmTest` ejecuta los tests de lógica común (`PetController`, `SentenceChunker`, tres en raya) en la JVM, sin emulador.
