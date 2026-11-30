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
- Rate limit en memoria y por IP (no sirve con varias instancias); detrás de Cloudflare Tunnel usar `TRUST_PROXY=true`.
- Túnel rápido de Cloudflare: sin garantía de disponibilidad y URL cambiante; solo para pruebas.
- `AndroidTextToSpeech.shutdown()` no se llama; `ChatRequest.userName` aún no se rellena.
- La app no expone todavía la elección de cerebro (`brain`) en la UI.

## Siguientes pasos sugeridos

1. Prueba de extremo a extremo con una clave real (Claude y/o OpenAI) en el teléfono, incluida la voz.
2. Diseño: Artifact de tipo Design con ficha del personaje (7 emociones × 4 fases) y pantallas; después, decidir si se encarga una animación Rive (el contrato de `PetAvatar` es fase + emoción).
3. Revisión de UI con la skill `impeccable` (accesibilidad, tamaños táctiles para niños).
4. Personalidad y memoria: nombre del niño, preferencias, con controles de privacidad.
5. Más juegos (adivinanzas, memoria; «Vaquerito» ya está: falta entrada por voz para elegir la jugada) y ajustes/controles para padres.
6. **Opción «Servidor» en el menú** de la app (solo desarrollo: URL y token guardados en el teléfono) para no recompilar cada vez que cambia la URL del túnel. No se hizo junto con el túnel porque `AppMenu.kt`, `PetApp.kt` y los strings estaban en obras en la rama `stitch-ui-polish`.
7. Túnel con nombre (URL fija, cuenta de Cloudflare) si las pruebas fuera de la LAN se vuelven habituales.
8. iOS: habilitar targets, `MainViewController`, adaptadores AVSpeechSynthesizer/SFSpeechRecognizer, motor Ktor Darwin.

## Entorno de desarrollo (máquina actual)

- Windows 11, JDK 17 (`JAVA_HOME`), Android SDK en `%LOCALAPPDATA%\Android\Sdk`, Gradle 8.13 (wrapper).
- Gradle necesita `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=%USERPROFILE%\.gradle` (ver `CLAUDE.md`).
- Teléfono de pruebas: Samsung Galaxy A05 por USB con `adb reverse tcp:8080 tcp:8080`.

## Bitácora

- **29 de noviembre de 2026 (servidor remoto con túnel)**: Guía en `docs/REMOTE_SERVER.md`. el backend puede correr en otra máquina Windows de la LAN (192.168.0.14, por Escritorio remoto) y exponerse con **Cloudflare Tunnel** (túnel rápido, URL `*.trycloudflare.com` que cambia en cada arranque). IT/seguridad lo aprobó según el usuario. Nuevo `scripts/remote-server.ps1` (se ejecuta en la máquina remota): comprueba JDK 17, aplica `JAVA_TOOL_OPTIONS`, genera un `APP_TOKEN` de 32 bytes mostrado una sola vez, abre `dev-server.ps1` en otra ventana (claves ocultas) con `TRUST_PROXY=true` y `HOST=127.0.0.1`, espera `/health` y arranca `cloudflared`; `-InstallCloudflared` lo descarga solo de la página oficial de Cloudflare en GitHub y comprueba la firma. Servidor: `TRUST_PROXY` (límite de peticiones por `CF-Connecting-IP` o última entrada de `X-Forwarded-For`, `ClientIp.kt`), y con él `APP_TOKEN` obligatorio (≥ 32 caracteres, distinto de `dev-token`) o el servidor no arranca; `HOST` configurable. 11 tests nuevos (`ProxyTest`); server 70 tests en verde. La app apunta al túnel con `petpal.backendUrl` y `petpal.appToken` en `local.properties` (no se sube).

- **29 de noviembre de 2026 (cierre del día)**: **juegos por catálogo** (`server/.../GameCatalog.kt`): la persona y la herramienta `start_game` se generan desde ahí; si el niño quiere jugar sin decir a qué, Pipo ofrece los juegos disponibles y espera su elección. **Corregido**: al cerrar un juego, el aviso `[app_event] ... abandoned` hacía que el modelo lo reabriera; ahora está bloqueado en la app (`PetController`) y en el servidor (`BrainRouter`), y la persona pide preguntar por la revancha. Log de herramientas usadas (solo el nombre). Todo junto compila y pasan 94 tests. **Nada commiteado desde el commit inicial**. **Para mañana** (acordado con el usuario): exponer el servidor con **Cloudflare Tunnel** (túnel rápido, URL cambiante) + opción «Servidor» en el menú de la app (solo desarrollo: URL y token guardados en el teléfono) + `APP_TOKEN` fuerte obligatorio al exponerlo (riesgo de gasto de créditos de OpenAI); confirmar antes con IT/seguridad si exponer un servicio desde el portátil corporativo requiere aprobación; pedir OK antes de descargar `cloudflared`.

- **29 de noviembre de 2026 (noche, 8)**: **Vaquerito según la especificación completa del usuario** (reemplaza las reglas de la entrada 7). Cuatro acciones: Recargar, Disparar, Defender y **Reflector** (devuelve la bala y elimina al que disparó). Reglas configurables en `VaqueritoRules`: balas iniciales, máximo de balas, vidas, Reflector activado, usos por ronda (**1 por defecto**: si fuera ilimitado y gratis, Defender no tendría sentido), coste en balas, espera entre usos, qué pasa si ambos disparan (`NEUTRALIZE` o `BOTH_HIT`, con ronda empatada) y rondas para ganar (3). Estado con recursos por vaquero (`Cowboy`), historial de la ronda y de la partida, y reinicio de ronda y de partida. IA en `VaqueritoAi.kt` con tres niveles: fácil (al azar entre las válidas), normal (pesos según balas y Reflector) y difícil (predice al niño con su historial, por contexto y secuencia, sin conocer la jugada en curso, y elige la respuesta de mayor valor esperado, con un 20 % de jugadas «normales» para no ser predecible). 13 tests: las 16 combinaciones y los demás casos de la especificación. UI: botones 2×2 (los no disponibles, apagados), contador de usos del Reflector, indicador de ronda y turno, historial, selector de dificultad, botones Reiniciar, Otra partida y Salir (al salir tras terminar se envía el `[app_event]`), bala de juguete animada (impacto, bloqueo con chispas, rebote de vuelta al atacante, choque en el aire) y gesto de espejo en las manos. **Sonidos** sintetizados con un puerto nuevo `GameSounds` (`shared/domain`) y la implementación `SynthGameSounds` (androidMain, AudioTrack): palmada, recarga, disparo, bloqueo, rebote, choque, victoria y derrota. Se conecta en `AppContainer.gameSounds` → `PetViewModel.playSound`. **Canto**: Pipo dice la palabra entera «Va-que-ri-to» (recurso `vaq_chant_spoken`), más lenta (`VoiceStyle` rate 0,7), porque «ri» dicha sola se pronuncia con erre; las palmadas y el resaltado van con un temporizador (340 ms por sílaba). La jugada de Pipo se revela en cuanto el niño elige. Compila, tests en verde (shared 35, server 59) y APK instalado. **Pendiente**: probar en el teléfono el ritmo del canto, los sonidos y una partida completa.

- **29 de noviembre de 2026 (noche, 7)**: **juego «Vaquerito»** (`GameId.VAQUERITO`, wireName `vaquerito`). Reglas confirmadas con el usuario: duelo con balas; cada turno ambos eligen en secreto **Recargar** (+1 bala), **Disparar** (−1 bala, solo con balas) o **Defender** (bloquea, gratis); quien dispara mientras el otro recarga gana la ronda; disparo contra disparo se neutraliza; gana la partida quien llega a 3 rondas. Lógica pura en `shared/.../games/vaquerito/Vaquerito.kt` (compromiso honesto: `commitPet` fija la jugada de Pipo antes de que el niño elija y `play` la usa tal cual; estrategia con pesos al azar según las balas, nunca dispara sin balas) con 7 tests. UI `ui/games/VaqueritoGame.kt`: Pipo elige en secreto y canta «Va-que-ri-to» sílaba a sílaba (recurso `vaq_chant` separado por `|`, una palmada de las manos y la sílaba resaltada en pantalla por golpe) y luego pregunta «¿Qué vas a hacer?» (TTS vía nuevo `suspend PetController.sayInGame`, sin IA ni historial); el niño puede elegir en cualquier momento, incluso durante el canto, y la jugada de Pipo (oculta como «❓») se revela justo al elegir, botones grandes, revelación, balas, marcador con estrellas, emociones (SURPRISED al revelar, EXCITED/SAD al ganar/perder ronda). **Manos animadas** (`ui/games/PetHands.kt`, a petición del usuario): manos flotantes encima de `PetAvatar` que saludan, giran al recargar, señalan con «¡pum!» al disparar, sostienen un escudo al defender y se alzan/caen al ganar/perder (sin armas). Persona: línea que describe el juego. Compila, tests en verde y APK instalado en el teléfono; **pendiente**: probar una partida completa en el teléfono abierta por Pipo con `start_game`.

- **29 de noviembre de 2026 (noche, 6)**: **menú ⋮** en la pantalla principal (Cambiar mascota, Idioma). Idioma elegible en la app (Como el teléfono / English / Español): Android 13+ con el idioma por app del sistema (`LocaleManager`), versiones anteriores con `AppLocale` guardado; `PetController.setLocale` cambia escucha, voz y respuesta sin perder la conversación. Verificado en el teléfono. **Cerebro `local`** (Ollama, API compatible con OpenAI, sin clave): `LOCAL_LLM_MODEL`, `LOCAL_LLM_URL`; Ollama instalado en el PC de desarrollo (instalador oficial con firma válida de Ollama Inc.), modelo de prueba `lfm3:1.7b`. El PC no tiene GPU dedicada: el modelo corre en CPU. **Medido** (`lfm3:1.7b`, razonamiento desactivado, que es obligatorio en CPU: con él tardaba 158 s): primera petición en frío 46 s; después ~2,2–2,4 s hasta la primera frase y 6–7 s en total; responde en español, sigue la persona y usa la etiqueta de emoción. Corregido de paso: Netty cortaba las respuestas a los 10 s (`responseWriteTimeoutSeconds` = 300) y un cliente que cierra la conexión ya no se confunde con un error de red (`DownstreamClosed`). Después: **precalentamiento** al arrancar y cada 4 min (`warmUp`, solo modelos locales): primera conversación 46 s → 16 s, siguientes ~1,6 s. Probado en el teléfono: conversa bien; quita comillas envolventes; usa la herramienta `start_game` a veces (y otras la escribe como texto `[game=…]`, que ahora también abre el juego). Tras `start_game` o `sing_song` el turno termina (ahorra una llamada). App: tiempo de espera del stream 60 → 180 s. **Pausado** a petición del usuario (se sigue con OpenAI); para retomarlo: `scripts/dev-server.ps1 -Brains local -LocalModel lfm3:1.7b`. Detectado (pendiente): escribir mientras Pipo habla cancela el turno y puede perder el contexto del historial.

- **29 de noviembre de 2026 (noche, 5)**: **aspectos de Pipo por catálogo**. Pipo se dibuja desde datos (`composeResources/files/pets/*.json`, formato en `docs/PETS_CATALOG.md`): capas SVG en un lienzo de 200×200 + colores + textos es/en. Pantalla «Elige tu Pipo» por familias (pestañas + cuadrícula), elección guardada en el dispositivo (`SkinStore`). Validación del catálogo en `PetCatalogValidator` y test sobre los archivos reales. Familias: Clásicos, Criaturas, Monstruitos, Superhéroes, Vegetales, Cosas, Perritos (diseñadas por agentes en paralelo con reglas de originalidad); más Gatitos, Huevitos, Aves, Selva y Peces: **12 familias, 72 aspectos**, todos validados y revisados en el teléfono. Ajustes hechos: Gala (Gatitos) recoloreada a gris para alejarla de Doraemon; un «Pompi» duplicado renombrado a Burbujín. Voz por defecto elegida: `es-us-x-esd-local` (tono 1,35). Diseño en el lienzo «Pipo character concepts» (rondas 1 y 2). Revisión pendiente: capa de Lumi (Superhéroes) por posible parecido a un antifaz de murciélago; revisión final de originalidad por Legal antes de publicar.

- **29 de noviembre de 2026 (noche, 4)**: **canto** (opción 1): herramienta `sing_song` (letra original, 2–8 versos, validada en el servidor), evento `Sing`, fase `SINGING`, `MelodicSongPerformer` (TTS con tono por verso) + `SynthBackgroundMusic` (melodía original sintetizada con AudioTrack); el turno termina tras cantar. Herramientas unificadas en `PetTools` (independientes del proveedor). **Voz nativa** (opción 1 de voz): selección de la mejor voz instalada, voz/tono/motor guardados en el dispositivo y ajustables en desarrollo con `scripts/try-voices.ps1`. El motor de Samsung (`com.samsung.SMT`) es **privado**: Android no deja que apps de terceros lo usen. Pendiente: elegir voz por defecto escuchándolas; voz en la nube (opción 2); probar el canto con el servidor real.

- **29 de noviembre de 2026 (noche, 3)**: latencia medida con `scripts/measure-latency.ps1` (OpenAI `gpt-6-luna`): hasta la primera frase **~0,7–1,0 s** en caliente (antes ~7 s) y ~4,6 s en la primera petición tras arrancar (conexión TLS + JVM en frío). Siguiente mejora: precalentar el cliente del proveedor al arrancar el servidor. Corregido el espacio inicial tras la etiqueta de emoción.

- **29 de noviembre de 2026 (noche, 2)**: **voz verificada en el teléfono** (STT → Pipo responde hablando). Corregido: sin paquete de idioma offline (error 13) la escucha fallaba en silencio; ahora reintenta en línea con el mismo reconocedor y cualquier fallo de voz muestra aviso. **Latencia**: la emoción pasa de herramienta (`set_emotion`, 2 llamadas al modelo por turno) a etiqueta en línea `[happy]` que `EmotionTagFilter` extrae del streaming (1 llamada). Android Studio: `gradle/gradle-daemon-jvm.properties` fija el JDK 17 para Gradle (el JDK 25 incluido no es compatible con Gradle 8.13). Ojo: `gradlew --stop` también detiene un `:server:run` en marcha.

- **29 de noviembre de 2026 (noche)**: **primera prueba de extremo a extremo superada** con OpenAI (`gpt-6-luna`, `reasoning_effort=none`) en el Galaxy A05: conversación escrita en español → emoción → `start_game` abre el tres en raya al terminar de hablar → partida → `[app_event]` → Pipo comenta el resultado. Corregido: `gpt-6-luna` exige `reasoning_effort=none` para usar herramientas en Chat Completions (`OPENAI_REASONING_EFFORT`, por defecto `none`). Pendiente: probar micrófono y voz con una persona hablando. Observaciones: ~7 s por turno con herramientas (dos llamadas al modelo: emoción y texto) → optimizar latencia; el teclado abierto encoge a la mascota → ocultarlo al enviar.

- **29 de noviembre de 2026 (tarde)**: primera prueba real con OpenAI. Servidor, protocolo y manejo de errores funcionan; OpenAI respondió `429: You have no credits remaining` (cuenta sin créditos), así que la conversación real sigue sin probarse. Añadido: log del motivo de error del proveedor (`logUpstream`) y `scripts/dev-server.ps1`, que arranca el backend pidiendo las claves de forma oculta. Pendiente: añadir créditos en OpenAI o probar con una clave de Claude.

- **29 de noviembre de 2026**: estructura inicial KMP (protocol, shared, composeApp, server); app probada en el teléfono; localización en/es; backend con Claude; segundo cerebro OpenAI con respaldo automático y selección por petición; documentación y esta guía de traspaso.
