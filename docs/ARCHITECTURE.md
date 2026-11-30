# Arquitectura de PetPal

PetPal es una mascota virtual que conversa por voz. El niño o la niña toca un botón, habla, y la mascota responde en voz alta, cambia de emoción y puede proponer juegos (tres en raya, Vaquerito y Pastel de letras). Este documento explica cómo está organizado el código, por qué se tomaron las decisiones principales y cómo extender la app.

> **Estado:** MVP en Android. El backend (`server/`) se está construyendo en paralelo; donde este documento lo describe, se basa en su diseño acordado y no en código ya revisado. Las secciones marcan qué está **implementado** y qué está **planificado**.

---

## 1. Objetivos y decisiones clave

### Objetivos

- Conversación por voz natural y con baja latencia percibida.
- Android primero; iOS después, compartiendo prácticamente toda la lógica y la UI.
- Seguridad y privacidad por diseño, asumiendo que el público probable son menores.
- Poder añadir capacidades (emociones, juegos) sin reescribir el núcleo.

### Decisiones

| Decisión | Motivo |
|---|---|
| **Kotlin Multiplatform (KMP) + Compose Multiplatform** | Preferencia por Kotlin en el equipo. Permite empezar por Android y añadir iOS reutilizando dominio, controlador, cliente de red, lógica de juegos y UI (`composeApp/src/commonMain`). Solo los adaptadores de plataforma (voz, motor HTTP, punto de entrada) son específicos. |
| **Backend proxy propio (`server/`)** | La clave de la API de IA nunca viaja en la app (una APK se puede descompilar). El backend centraliza la persona de la mascota, el system prompt, las reglas de seguridad y el rate limiting. Permite cambiar de modelo o de proveedor de IA sin publicar una nueva versión de la app. |
| **Streaming NDJSON + troceo por frases** | El backend envía una línea JSON por evento (`application/x-ndjson`). `SentenceChunker` agrupa los fragmentos en frases completas y el TTS dice la primera frase mientras el modelo sigue generando el resto. Esto reduce mucho la latencia percibida en una app de voz. NDJSON es trivial de leer línea a línea con Ktor y fácil de depurar. |
| **Tool use para emociones y juegos** | El modelo no "escribe" la emoción en el texto: llama a herramientas (`set_emotion`, `start_game`) que el backend reenvía a la app como eventos tipados (`ChatEvent.EmotionChanged`, `ChatEvent.StartGame`). Añadir una capacidad = añadir una herramienta en el backend + un manejador en el cliente. El texto hablado queda limpio. |
| **Backend sin estado** | Cada `ChatRequest` lleva el historial completo (limitado en el cliente a `PetConfig.maxHistoryTurns`, 20 por defecto). El servidor no guarda conversaciones, lo que simplifica escalar y minimiza datos retenidos. |
| **Inyección de dependencias manual** | `AppContainer` en `PetPalApplication.kt` es la única raíz de composición. Suficiente para el tamaño actual; migrable a Koin sin tocar el dominio. |

---

## 2. Módulos y capas

### Módulos Gradle

| Módulo | Tipo | Targets actuales | Contenido |
|---|---|---|---|
| `protocol` | KMP library | Android, JVM (iOS comentado) | Contrato de red: `ChatRequest`, `ChatTurn`, `ChatEvent`, `Emotion`, `GameId`, `PetJson`, `CHAT_PATH = "/v1/chat"`. |
| `shared` | KMP library | Android, JVM (iOS comentado) | Dominio (puertos y modelos), `PetController`, `SentenceChunker`, `RemotePetBrain`, lógica de juegos, tests. |
| `composeApp` | KMP + Android app | Android (iOS comentado) | UI Compose Multiplatform (`commonMain/ui`) y adaptadores Android (STT, TTS, `MainActivity`, `PetPalApplication`). |
| `server` | Kotlin JVM (Ktor) | JVM | Proxy hacia la API de Claude. **En construcción.** |

```mermaid
flowchart LR
    subgraph Cliente["App (Kotlin Multiplatform)"]
        composeApp["composeApp<br/>UI Compose + adaptadores Android"]
        shared["shared<br/>dominio, PetController,<br/>RemotePetBrain, juegos"]
    end
    protocol["protocol<br/>contrato de red (DTOs)"]
    server["server<br/>Ktor JVM"]
    claude[("API de Claude")]

    composeApp -->|implementation| shared
    shared -->|api| protocol
    server -->|implementation| protocol
    shared -. "HTTP POST /v1/chat<br/>NDJSON" .-> server
    server -. "Anthropic Java SDK" .-> claude
```

Las flechas continuas son dependencias de compilación; las discontinuas, llamadas en tiempo de ejecución. `protocol` es el único módulo que conocen tanto la app como el servidor, así el contrato no puede divergir.

### Capas (Clean Architecture)

```mermaid
flowchart TB
    subgraph UI["Presentación (composeApp/commonMain)"]
        PetApp --> PetViewModel
        PetAvatar
        TicTacToeGame
    end
    subgraph Core["Núcleo (shared/commonMain)"]
        PetController
        Ports["Puertos: PetBrain, SpeechToText, TextToSpeech"]
        Models["PetUiState, PetPhase, PetConfig, GameOutcome"]
        Chunker["SentenceChunker / SpeechText"]
        Games["games/tictactoe"]
    end
    subgraph Adapters["Adaptadores"]
        RemotePetBrain["RemotePetBrain (shared/data)"]
        AndroidSTT["AndroidSpeechToText"]
        AndroidTTS["AndroidTextToSpeech"]
    end

    PetViewModel --> PetController
    PetController --> Ports
    PetController --> Chunker
    TicTacToeGame --> Games
    RemotePetBrain -. implementa .-> Ports
    AndroidSTT -. implementa .-> Ports
    AndroidTTS -. implementa .-> Ports
```

- **Dominio** (`shared/.../domain`): `Ports.kt` define `PetBrain`, `SpeechToText` (con `SttResult` / `SttFailure`) y `TextToSpeech`. `PetModels.kt` define el estado de UI y la configuración. No depende de Android ni de Ktor.
- **Presentación compartida** (`shared/.../presentation/PetController.kt`): orquesta el ciclo de conversación. Recibe los puertos por constructor, por lo que se prueba con dobles.
- **Adaptadores**: `RemotePetBrain` (Ktor, común), `AndroidSpeechToText` (`SpeechRecognizer`, prefiere reconocimiento offline), `AndroidTextToSpeech` (motor nativo, tono agudo de "mascota"). `createHttpClient()` es `expect`/`actual` (OkHttp en Android y JVM).
- **UI** (`composeApp/.../ui`): `PetViewModel` adapta `PetController` al ciclo de vida; `PetApp` solo pinta `PetUiState` y envía intenciones.

### Flujo unidireccional (UDF)

```
Intención de UI (onTalkPressed, onTextSubmitted, onGameFinished, ...)
        │
        ▼
PetController ──▶ MutableStateFlow<PetUiState> ──▶ PetViewModel.state ──▶ Compose
```

La UI no guarda estado relevante propio (salvo el borrador de texto y el tablero en curso del juego). Un solo turno está activo a la vez: `launchExclusive` cancela el turno anterior y detiene el TTS antes de empezar otro.

---

## 3. Secuencia de una conversación

```mermaid
sequenceDiagram
    autonumber
    actor Kid as Niño/a
    participant UI as PetApp / PetViewModel
    participant STT as SpeechToText (Android)
    participant PC as PetController
    participant RB as RemotePetBrain
    participant S as server (Ktor)
    participant C as API de Claude
    participant CH as SentenceChunker
    participant TTS as TextToSpeech (Android)

    Kid->>UI: Toca "Hablar"
    UI->>UI: Pide permiso de micrófono (solo la primera vez)
    UI->>PC: onTalkPressed()
    PC->>STT: listen(locale)
    STT-->>PC: Partial("¿jug...") (fase LISTENING)
    STT-->>PC: Final("¿jugamos?")
    PC->>RB: chat(ChatRequest(history, locale)) (fase THINKING)
    RB->>S: POST /v1/chat + Bearer APP_TOKEN
    S->>C: Messages API (streaming, system prompt + tools)
    C-->>S: tool_use set_emotion(excited)
    S-->>RB: {"type":"emotion","emotion":"excited"}
    RB-->>PC: EmotionChanged → actualiza emoción del avatar
    C-->>S: deltas de texto
    S-->>RB: {"type":"text","text":"¡Claro! Vamos a "}
    RB-->>PC: TextDelta
    PC->>CH: push(texto)
    CH-->>PC: ["¡Claro!"]
    PC->>TTS: speak("¡Claro!") (fase SPEAKING)
    C-->>S: tool_use start_game(tic_tac_toe)
    S-->>RB: {"type":"start_game","game":"tic_tac_toe"}
    RB-->>PC: StartGame → se guarda como juego pendiente
    S-->>RB: {"type":"done"}
    PC->>CH: flush() → "Vamos a jugar."
    PC->>TTS: speak("Vamos a jugar.")
    PC->>UI: fase IDLE, historial actualizado, activeGame = TIC_TAC_TOE
    Note over PC,UI: El juego se abre solo después de que la mascota termina de hablar.
```

Detalles relevantes del código:

- **Errores HTTP**: `RemotePetBrain` convierte códigos no exitosos en `ChatEvent.Error` con solo el código (`http_429`, `http_401`…). `PetController` lo traduce a una clave `PetMessage` y la resuelve con el puerto `PetTexts` en el idioma del usuario; las excepciones de red usan `PetMessage.OFFLINE`. En ambos casos la mascota lo dice en voz alta, pasa a emoción `SAD` y el turno fallido no se guarda en el historial.
- **Compatibilidad hacia adelante**: `PetJson` usa `ignoreUnknownKeys`, y las líneas NDJSON que no se pueden decodificar (eventos nuevos) se ignoran.
- **Limpieza para TTS**: `SpeechText.sanitize` elimina marcas de formato (`*`, `_`, `#`, etc.) para que el motor no las lea.
- **Eventos de la app**: al terminar un juego, `onGameFinished` envía un turno de usuario en formato neutro e independiente del idioma: `[app_event] game=tic_tac_toe outcome=user_won` (`AppEvent` en `shared`). El backend solo lo acepta si coincide exactamente con el formato; si no, elimina la etiqueta (anti-suplantación).

### Backend (diseño en construcción)

- `POST /v1/chat` recibe un `ChatRequest` (historial completo, sin estado en el servidor) y responde un stream NDJSON de `ChatEvent`.
- Guarda las claves de los proveedores de IA (`ANTHROPIC_API_KEY`, `OPENAI_API_KEY`) y la persona de la mascota / system prompt.
- Expone a Claude dos herramientas: `set_emotion` y `start_game` (los valores admitidos salen de los enums `Emotion` y `GameId` de `protocol`). Ejecuta un bucle corto de tool use: confirma cada llamada al modelo y la reenvía a la app como evento.
- Seguridad: token bearer `APP_TOKEN`, rate limiting por IP, límites de tamaño de entrada y **ningún registro del contenido de las conversaciones**.
- **Varios cerebros**: `PET_BRAINS` (p. ej. `claude,openai`) define los proveedores habilitados en orden de respaldo. `BrainRouter` pasa al siguiente solo si el actual falla por un problema del proveedor antes de emitir contenido; `BrainFactory` deshabilita los que no tienen clave o modelo. La app puede pedir uno concreto con el campo opcional `ChatRequest.brain`. Claude: `CLAUDE_MODEL` (por defecto `claude-opus-5-5`, esfuerzo bajo, fallbacks ante rechazos). OpenAI: `OPENAI_MODEL` (obligatorio), API Chat Completions. Ambos comparten persona, herramientas y validación.

---

## 4. Máquina de estados de la mascota

`PetPhase` tiene cuatro estados. La transición la decide exclusivamente `PetController`.

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> LISTENING: onTalkPressed()
    IDLE --> THINKING: onTextSubmitted() / onGameFinished()
    LISTENING --> LISTENING: SttResult.Partial
    LISTENING --> THINKING: SttResult.Final (texto no vacío)
    LISTENING --> IDLE: sin texto / SttResult.Failure
    note right of LISTENING
        Tocar de nuevo llama a stt.stopListening()
        y se usa el resultado final disponible.
    end note
    THINKING --> SPEAKING: primera frase lista en la cola de voz
    THINKING --> IDLE: respuesta sin texto
    SPEAKING --> SPEAKING: siguientes frases
    SPEAKING --> IDLE: stream terminado y cola de voz vacía
    THINKING --> LISTENING: barge-in (tocar "Hablar")
    SPEAKING --> LISTENING: barge-in (tocar "Hablar")
    IDLE --> [*]
```

**Barge-in**: en `THINKING` o `SPEAKING`, tocar el botón llama a `interrupt()` (cancela el turno, detiene el TTS, vuelve a `IDLE`) y acto seguido a `startListening()`. Así el niño puede interrumpir a la mascota sin esperar.

Ortogonal a la fase está la **emoción** (`Emotion`: neutral, happy, excited, curious, sad, sleepy, surprised). `PetAvatar` se dibuja a partir del par (fase, emoción).

---

## 5. Cómo extender la app

### Añadir un juego

1. **Protocolo**: añadir un valor a `GameId` en `protocol/.../PetProtocol.kt` con su `@SerialName` en snake_case (por ejemplo `@SerialName("memory") MEMORY`).
2. **Backend**: el enum de la herramienta `start_game` se genera a partir de `GameId`, así que el nuevo juego queda disponible para el modelo sin cambios adicionales (más allá de, opcionalmente, describirlo en el system prompt).
3. **Lógica**: implementar el juego como código puro en `shared/src/commonMain/kotlin/com/petpal/shared/games/<juego>/`, con estado inmutable, siguiendo el ejemplo de `TicTacToe`.
4. **Tests**: añadir pruebas en `shared/src/commonTest` (ver `TicTacToeTest`).
5. **UI**: crear un Composable en `composeApp/.../ui/games/` que reciba `onFinished: (GameOutcome) -> Unit` y `onClose: () -> Unit`, y añadir la rama correspondiente en el `when (game)` de `PetApp`.

> Como `when (game)` en `PetApp` es exhaustivo sobre `GameId`, el compilador obliga a añadir la UI del juego nuevo.

### Añadir una emoción

1. Añadir el valor a `Emotion` en `protocol` (el backend lo expone automáticamente en `set_emotion`).
2. Darle color en `PetColors.body()` (`PetTheme.kt`; el `when` es exhaustivo) y, si procede, ojos/boca específicos en `PetAvatar.kt`.

### Cambiar STT o TTS

Implementar el puerto correspondiente de `shared/.../domain/Ports.kt` y registrarlo en `AppContainer`:

- `SpeechToText.listen(locale)` debe emitir `Partial`/`Final`/`Failure` y terminar; `stopListening()` debe forzar el resultado final.
- `TextToSpeech.speak()` debe **suspender hasta terminar la frase** y detener el audio si se cancela la corrutina; `stop()` corta de inmediato. Este contrato es el que permite encadenar frases y el barge-in.

Ejemplos: una voz propia en la nube, un STT en el dispositivo distinto del nativo, o un TTS con datos de amplitud para sincronizar la boca.

### Añadir iOS (planificado)

Requiere compilar en macOS.

1. Habilitar `iosArm64()` e `iosSimulatorArm64()` (ya están comentados) en `protocol`, `shared` y `composeApp`.
2. En `shared/src/iosMain`, añadir el `actual fun createHttpClient()` con el motor Darwin de Ktor (añadir la dependencia `ktor-client-darwin` al catálogo).
3. En `composeApp/src/iosMain`, añadir `MainViewController.kt` (`ComposeUIViewController { PetApp(...) }`) y los adaptadores:
   - `SpeechToText` con `SFSpeechRecognizer` (preferir `requiresOnDeviceRecognition`).
   - `TextToSpeech` con `AVSpeechSynthesizer`.
4. Crear la app Xcode que embebe el framework, con las descripciones de uso de micrófono y reconocimiento de voz en `Info.plist`.

La UI, el controlador, los juegos y el cliente de red se reutilizan sin cambios.

### Sustituir el avatar (Rive / Lottie)

`PetAvatar(phase: PetPhase, emotion: Emotion, modifier)` es el contrato completo. La versión actual se dibuja con `Canvas` sin assets. Una animación Rive o Lottie puede reemplazarla mapeando fase y emoción a estados de la animación, sin tocar el resto de la app.

### Memoria y personalización (planificado)

Hoy no hay memoria entre sesiones: el historial vive en `PetUiState.history` y se pierde al cerrar la app. `ChatRequest.userName` existe en el protocolo, pero la app aún no lo rellena. Cualquier memoria persistente debe diseñarse con revisión de privacidad (ver sección 6): datos mínimos, almacenamiento local y control parental para verlos y borrarlos.

---

## 6. Seguridad, privacidad y protección de menores

El directorio se llama `kids_sandbox`; hay que asumir que los usuarios probables son niños y niñas.

### Implementado o previsto en el diseño actual

- **Minimización de datos**: solo se envía texto (nunca audio) y como máximo `maxHistoryTurns` turnos. El backend no guarda estado ni registra el contenido de las conversaciones.
- **Sin audio almacenado**: el audio lo procesa el reconocedor del sistema y la app solo recibe texto.
- **STT en el dispositivo preferido**: `AndroidSpeechToText` pide `EXTRA_PREFER_OFFLINE`. Según el dispositivo, el reconocedor del sistema podría usar la red; conviene comprobarlo en los dispositivos objetivo.
- **HTTPS obligatorio**: `network_security_config.xml` prohíbe tráfico en claro salvo para `10.0.2.2`, `localhost` y `127.0.0.1` (desarrollo local). `allowBackup="false"` en el manifiesto.
- **Permiso de micrófono bajo demanda**: se solicita al tocar "Hablar", no al abrir la app.
- **Claves de IA solo en el servidor** (`ANTHROPIC_API_KEY`, `OPENAI_API_KEY`), nunca en la app ni en el repositorio.
- **Mensajes de error amables** y sin detalles técnicos.
- **Juego "ganable"**: la mascota solo bloquea con probabilidad 0.7, pensado para niños.

### Limitaciones conocidas y trabajo necesario antes de producción

- **`APP_TOKEN` es solo una barrera básica**: viaja dentro de la APK (`BuildConfig`) y se puede extraer. Para producción hay que añadir atestación del dispositivo (Play Integrity en Android, App Attest en iOS) y/o autenticación de usuario (cuenta de padre/madre o tutor).
- **Controles parentales**: límites de tiempo de uso, horario, activar o desactivar juegos y, si se añade memoria, ver y borrar los datos.
- **Moderación de contenido en capas**:
  1. System prompt con la persona y reglas para público infantil (backend).
  2. Fallbacks ante rechazos del modelo habilitados (backend).
  3. Recomendado: filtro adicional de entrada y salida en el servidor antes de enviar el texto al TTS.
  4. Implementado: el backend elimina la etiqueta `[app_event]` de cualquier turno que no cumpla el formato exacto.
- **Cumplimiento normativo**: COPPA (EE. UU.), GDPR-K / artículo 8 del RGPD (UE), el Age Appropriate Design Code (Reino Unido) y normas equivalentes en otros países, así como las políticas de uso del proveedor de IA para productos dirigidos a menores o usados por ellos, **deben ser revisados por Legal y Compliance antes de cualquier lanzamiento**. Este documento no constituye asesoría legal.

---

## 7. Hoja de ruta

| Fase | Contenido | Estado |
|---|---|---|
| **1. MVP** | Conversación por voz en Android (STT/TTS nativos), streaming con troceo por frases, emociones por tool use, tres en raya, entrada por texto, barge-in, avatar en Canvas, tests de lógica compartida. | App: **implementado**. Backend: **en construcción**. |
| **2. Personalidad y memoria** | Persona más rica, nombre del niño (`userName`), memoria entre sesiones con controles de privacidad. | Planificado |
| **3. Más juegos** | Nuevos `GameId` con su lógica y UI (por ejemplo, memoria, adivinanzas). | Planificado |
| **4. Plataforma y experiencia** | Palabra de activación (wake word), app iOS, panel parental, voz personalizada de la mascota, avatar Rive/Lottie. | Planificado |

---

## 8. Estrategia de pruebas

| Nivel | Qué cubre | Estado |
|---|---|---|
| **Lógica compartida** (`shared/src/commonTest`, se ejecuta con `:shared:jvmTest`) | `PetControllerTest` (turno de voz completo con dobles de `PetBrain`/`SpeechToText`/`TextToSpeech`: frases habladas, emoción, apertura del juego tras hablar, historial; error de red; límite de historial), `SentenceChunkerTest`, `TicTacToeTest`. | Implementado |
| **Servidor** (`:server:test`) | Rutas con `testApplication` de Ktor: autenticación, límites de entrada, formato NDJSON, con el cliente de IA sustituido por un doble. | En construcción |
| **Cliente de red** | `RemotePetBrain` con `ktor-client-mock` (la dependencia ya está en `commonTest`). | Planificado |
| **UI** | Tests de Compose (`PetApp`, `TicTacToeGame`, `PetAvatar` por semántica). | Planificado |
| **Extremo a extremo** | App en emulador contra el backend local, con un modelo simulado o real. | Planificado |

Principio general: la lógica vive en `commonMain` como código puro y se prueba con dobles en JVM, que es rápido y no requiere emulador.

## Localización (i18n)

Implementado: la app es multi-idioma desde el núcleo.

- **Textos de la UI**: recursos de Compose Multiplatform en `composeApp/src/commonMain/composeResources/values/strings.xml` (inglés, idioma por defecto) y `values-es/strings.xml` (español). Funcionan igual en Android e iOS. Para añadir un idioma: crear `values-<código>/strings.xml` y añadir el código a `composeApp/src/androidMain/res/xml/locales_config.xml`.
- **Mensajes hablados por la app** (errores, avisos): el dominio solo maneja claves (`PetMessage`); el puerto `PetTexts` las traduce. `ResourcePetTexts` lo implementa con los mismos recursos.
- **Idioma activo**: el del dispositivo, o el elegido solo para PetPal en Ajustes (Android 13+, `localeConfig`). Ese locale BCP-47 decide el reconocimiento de voz, la voz del TTS y el idioma en que responde Claude (el backend lo pasa en el system prompt).
- **Backend**: sus mensajes de error y la redirección ante rechazos se localizan por `ChatRequest.locale` (tabla `ServerTexts`, `en`/`es`, con inglés por defecto).
- **Idiomas sin traducción de UI**: la interfaz cae al inglés, pero la conversación con la mascota sigue en el idioma del dispositivo.
