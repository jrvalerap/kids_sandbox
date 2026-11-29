# Estado de PetPal y traspaso

Documento vivo para que cualquier persona (o Claude) pueda continuar el trabajo. Actualízalo al cerrar cada tarea.

_Última actualización: 29 de noviembre de 2026._

## Resumen

| Área | Estado |
|---|---|
| Protocolo app ↔ backend (`protocol/`) | Hecho. Campo opcional `brain` añadido para elegir proveedor. |
| Núcleo cliente (`shared/`) | Hecho: máquina de estados, streaming por frases, historial seguro, tres en raya. 15 tests. |
| App Android (`composeApp/`) | Hecho: mascota animada en Canvas, voz nativa (STT/TTS), entrada por texto, juego, inglés y español. Probada en Samsung Galaxy A05 (SM-A055M). |
| Backend (`server/`) | Hecho: Claude + OpenAI con respaldo automático, persona de Pipo, herramientas `set_emotion`/`start_game`, token, rate limit, validación. 43 tests. |
| Documentación | `README.md`, `docs/ARCHITECTURE.md`, `server/README.md`, `CLAUDE.md`. |
| Diseño visual | Pendiente: propuesta de dirección con un Artifact de tipo Design (ver "Siguientes pasos"). |

## Verificado vs. no verificado

Verificado:
- Compilación de todos los módulos y tests (`:shared:jvmTest`, `:server:test`).
- La app arranca en el teléfono físico, la mascota se anima, el cambio de idioma (en/es) funciona, el error sin backend se muestra.

- Conversación real con OpenAI en el teléfono, emociones, apertura del juego por la IA y comentario del resultado (ver Bitácora).

**No verificado todavía**:
- Conversación real con Claude y el respaldo automático entre proveedores con claves reales.
- Micrófono y voz reales en el teléfono (STT/TTS nativos) con una persona hablando.
- Que la API de Claude acepte exactamente la petición construida (header y campo `fallbacks`, `eager_input_streaming` + `strict`).
- Que la caché de la persona se active (puede quedar por debajo del mínimo cacheable; revisar `cache_read_input_tokens`).
- Nombres de modelo de OpenAI: `OPENAI_MODEL` no tiene valor por defecto; si el modelo no existe en la cuenta, el servidor responde `upstream_error` y el log muestra `upstream_404`.

## Decisiones tomadas (y por qué)

1. **Kotlin Multiplatform + Compose Multiplatform**: preferencia por Kotlin, Android primero, iOS después compartiendo lógica y UI.
2. **Backend propio como proxy**: las claves de IA nunca van en la app; persona, seguridad y proveedor se cambian sin publicar la app.
3. **NDJSON + `SentenceChunker`**: la mascota empieza a hablar con la primera frase.
4. **Herramientas del modelo para efectos de UI** (emoción, abrir juego): añadir una capacidad = nueva herramienta + manejador en la app.
5. **Varios cerebros con `BrainRouter`**: respaldo solo si el fallo ocurre antes de emitir contenido (nunca dos respuestas mezcladas).
6. **OpenAI con Chat Completions** (no Responses): documenta historial con turnos de asistente y tiene acumulador de streaming.
7. **Localización desde el núcleo**: el dominio maneja claves (`PetMessage`), la UI usa recursos de Compose, el idioma del dispositivo decide STT, TTS e idioma de respuesta.
8. **DI manual** (`AppContainer`): suficiente por ahora; migrable a Koin.

## Riesgos y temas abiertos

- **Cumplimiento con menores** (COPPA, GDPR-K, políticas de uso de los proveedores de IA): requiere revisión de Legal y Compliance antes de cualquier lanzamiento.
- `APP_TOKEN` es solo una barrera básica: en producción, Play Integrity / App Attest y cuentas de padres.
- Rate limit en memoria y por IP (no sirve con varias instancias ni detrás de proxy sin `X-Forwarded-For` confiable).
- `AndroidTextToSpeech.shutdown()` no se llama; `ChatRequest.userName` aún no se rellena.
- La app no expone todavía la elección de cerebro (`brain`) en la UI.

## Siguientes pasos sugeridos

1. Prueba de extremo a extremo con una clave real (Claude y/o OpenAI) en el teléfono, incluida la voz.
2. Diseño: Artifact de tipo Design con ficha del personaje (7 emociones × 4 fases) y pantallas; después, decidir si se encarga una animación Rive (el contrato de `PetAvatar` es fase + emoción).
3. Revisión de UI con la skill `impeccable` (accesibilidad, tamaños táctiles para niños).
4. Personalidad y memoria: nombre del niño, preferencias, con controles de privacidad.
5. Más juegos (adivinanzas, memoria) y ajustes/controles para padres.
6. iOS: habilitar targets, `MainViewController`, adaptadores AVSpeechSynthesizer/SFSpeechRecognizer, motor Ktor Darwin.

## Entorno de desarrollo (máquina actual)

- Windows 11, JDK 17 (`JAVA_HOME`), Android SDK en `%LOCALAPPDATA%\Android\Sdk`, Gradle 8.13 (wrapper).
- Gradle necesita `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=%USERPROFILE%\.gradle` (ver `CLAUDE.md`).
- Teléfono de pruebas: Samsung Galaxy A05 por USB con `adb reverse tcp:8080 tcp:8080`.

## Bitácora

- **29 de noviembre de 2026 (noche, 3)**: latencia medida con `scripts/measure-latency.ps1` (OpenAI `gpt-6-luna`): hasta la primera frase **~0,7–1,0 s** en caliente (antes ~7 s) y ~4,6 s en la primera petición tras arrancar (conexión TLS + JVM en frío). Siguiente mejora: precalentar el cliente del proveedor al arrancar el servidor. Corregido el espacio inicial tras la etiqueta de emoción.

- **29 de noviembre de 2026 (noche, 2)**: **voz verificada en el teléfono** (STT → Pipo responde hablando). Corregido: sin paquete de idioma offline (error 13) la escucha fallaba en silencio; ahora reintenta en línea con el mismo reconocedor y cualquier fallo de voz muestra aviso. **Latencia**: la emoción pasa de herramienta (`set_emotion`, 2 llamadas al modelo por turno) a etiqueta en línea `[happy]` que `EmotionTagFilter` extrae del streaming (1 llamada). Android Studio: `gradle/gradle-daemon-jvm.properties` fija el JDK 17 para Gradle (el JDK 25 incluido no es compatible con Gradle 8.13). Ojo: `gradlew --stop` también detiene un `:server:run` en marcha.

- **29 de noviembre de 2026 (noche)**: **primera prueba de extremo a extremo superada** con OpenAI (`gpt-6-luna`, `reasoning_effort=none`) en el Galaxy A05: conversación escrita en español → emoción → `start_game` abre el tres en raya al terminar de hablar → partida → `[app_event]` → Pipo comenta el resultado. Corregido: `gpt-6-luna` exige `reasoning_effort=none` para usar herramientas en Chat Completions (`OPENAI_REASONING_EFFORT`, por defecto `none`). Pendiente: probar micrófono y voz con una persona hablando. Observaciones: ~7 s por turno con herramientas (dos llamadas al modelo: emoción y texto) → optimizar latencia; el teclado abierto encoge a la mascota → ocultarlo al enviar.

- **29 de noviembre de 2026 (tarde)**: primera prueba real con OpenAI. Servidor, protocolo y manejo de errores funcionan; OpenAI respondió `429: You have no credits remaining` (cuenta sin créditos), así que la conversación real sigue sin probarse. Añadido: log del motivo de error del proveedor (`logUpstream`) y `scripts/dev-server.ps1`, que arranca el backend pidiendo las claves de forma oculta. Pendiente: añadir créditos en OpenAI o probar con una clave de Claude.

- **29 de noviembre de 2026**: estructura inicial KMP (protocol, shared, composeApp, server); app probada en el teléfono; localización en/es; backend con Claude; segundo cerebro OpenAI con respaldo automático y selección por petición; documentación y esta guía de traspaso.
