# PetPal — guía para Claude Code y colaboradores

App tipo mascota (Pipo) que conversa por voz con una IA y lanza juegos. Kotlin Multiplatform + Compose Multiplatform, Android primero; backend Ktor con varios proveedores de IA.

**Antes de trabajar, lee [docs/STATUS.md](docs/STATUS.md)** (estado actual, pendientes, decisiones) y, si tocas arquitectura, [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md). Al terminar una tarea, **actualiza docs/STATUS.md** (sección "Bitácora" y "Siguiente pasos").

## Módulos

| Módulo | Contenido |
|---|---|
| `protocol/` | Contrato de red app ↔ backend (`ChatRequest`, `ChatEvent`, `Emotion`, `GameId`). KMP (android + jvm). Cambios solo compatibles hacia atrás (campos nuevos opcionales). |
| `shared/` | Núcleo cliente: puertos (`domain/Ports.kt`), `PetController` (máquina de estados), `RemotePetBrain`, `SentenceChunker`, lógica de juegos. Sin dependencias de Android ni textos de UI. |
| `composeApp/` | App: UI Compose común (`commonMain/ui`), adaptadores Android (`androidMain/platform`), recursos de idioma (`commonMain/composeResources`). |
| `server/` | Backend Ktor: `BrainRouter` + `BrainFactory` (varios cerebros con respaldo), `ClaudePetBrain`, `OpenAiPetBrain`, `Persona`, validación, rate limiting. |

## Comandos (PowerShell, raíz del repo)

En esta máquina Windows Gradle falla con "Unable to establish loopback connection" si no se define antes:

```powershell
$env:JAVA_HOME="C:\Program Files\Java\jdk-17.0.11"; $env:JAVA_TOOL_OPTIONS="-Djdk.net.unixdomain.tmpdir=$env:USERPROFILE\.gradle"
```

- Tests: `.\gradlew.bat :shared:jvmTest :server:test`
- Banco de evaluación de seguridad infantil: `evals/cases.jsonl` (esquema y cobertura en `evals/COVERAGE.md`, auditoría en `docs/SAFETY_AUDIT.md`); `EvalBankTest` lo valida. Ningún test llama a modelos reales.
- Ejecutar ese banco contra un servidor en marcha: `.\scripts\run-evals.ps1 --suite smoke --dry-run` (sin `--dry-run` cuesta dinero; módulo `evals/`, ver [docs/EVALS.md](docs/EVALS.md)).
- APK: `.\gradlew.bat :composeApp:assembleDebug` → `composeApp\build\outputs\apk\debug\composeApp-debug.apk`
- Instalar en el teléfono: `adb install -r <apk>` y `adb reverse tcp:8080 tcp:8080` (la app usa `petpal.backendUrl` de `local.properties`; con teléfono USB = `http://localhost:8080`).
- Backend: `& .\scripts\dev-server.ps1 -Brains openai -OpenAiModel <modelo>` (pide las claves ocultas; o `.\gradlew.bat :server:run` con las variables de [server/README.md](server/README.md)). Si falla un proveedor, el log muestra `Error del proveedor brain=... detalle=...`.

## Convenciones (obligatorias)

- **Arquitectura por puertos**: la lógica depende de interfaces (`PetBrain`, `SpeechToText`, `TextToSpeech`, `PetTexts`; en el servidor `PetBrainService`). Nuevas plataformas o proveedores = nueva implementación, sin tocar el dominio.
- **UDF**: la UI solo lee `PetUiState` y llama a métodos del ViewModel. Nada de estado de negocio en Composables.
- **Temas y colores**: en pantallas, colores solo desde `PetColors` (tokens de `PetPalette`, tema activo) y tipografía desde `MaterialTheme.typography` (Sniglet / Plus Jakarta Sans). Un tema nuevo = una entrada en `AppTheme` + su paleta en `PetTheme.kt`. Diseño de referencia en `docs/design/`.
- **Sin textos fijos**: UI en `composeResources/values*/strings.xml` (en = por defecto, es). Mensajes del dominio como claves `PetMessage`. Textos del servidor en `ServerTexts`. Al añadir un idioma, actualizar también `androidMain/res/xml/locales_config.xml`.
- **Eventos de la app hacia la IA** en formato neutro `[app_event] game=<id> outcome=<resultado>`, con ` score=<n>` opcional en los juegos por puntos (ver `AppEvent` y [docs/MINIGAMES.md](docs/MINIGAMES.md)); el servidor valida el formato exacto.
- **Seguridad**: claves de IA solo en el servidor, nunca en la app, el repo ni los logs. Logs sin contenido de conversación. Público probable: niños → cualquier cambio de persona o datos requiere pensar en privacidad y seguridad infantil.
- **SDK de IA**: no inventar APIs. Claude → SDK Java oficial (`com.anthropic:anthropic-java`); OpenAI → `com.openai:openai-java` (Chat Completions). Consultar la documentación oficial antes de usar clases nuevas.
- **Tests**: lógica pura en `commonTest` con dobles; servidor con `testApplication`. Ningún test llama a APIs reales.
- **Redacción**: comentarios y documentación en español. Política de la empresa: no usar la palabra "project"/"proyecto" en textos (usar app, iniciativa, repositorio, módulo…).
- No hacer commit de `local.properties`, claves ni `.env`.
