# Controles para padres: seguimiento

Documento vivo para planificar y seguir las mejoras de control parental de PetPal. Público probable:
niños de 4 a 9 años, así que cada punto se evalúa con privacidad y seguridad infantil por delante.

_Creado: 1 de diciembre de 2026. Última actualización: 1 de diciembre de 2026 (primera «Zona para padres»: PC-01, PC-04 y PC-07; PC-03 y PC-08 en parte; PC-09 contenido por edad)._

> **Aviso**: este documento no contiene conclusiones legales. Los puntos marcados con ⚖️ necesitan
> revisión de Legal y Compliance (COPPA, GDPR y su régimen para menores, a veces llamado «GDPR-K»,
> leyes locales de verificación de edad y políticas de uso de los proveedores de IA) antes de
> implementarse o publicarse. Las estimaciones de esfuerzo son **estimaciones** de una persona con
> el código actual, sin incluir la revisión legal ni pruebas con familias.

## Lo que ya existe

Salvaguardas presentes hoy en el código (1 de diciembre de 2026). Ninguna es todavía un «control
parental» configurable: son reglas fijas.

### Servidor (`server/src/main/kotlin/com/petpal/server/`)

| Salvaguarda | Dónde | Qué hace |
|---|---|---|
| Persona con reglas de seguridad | `Persona.kt` (`PERSONA`, sección «Safety and care») | Contenido apto para niños; evita violencia gráfica, sexo, drogas, alcohol, apuestas, autolesiones; **nunca pide datos personales** (dirección, colegio, teléfono, apellido, ubicación, fotos) y explica que son privados; sin consejos médicos ni legales, deriva a un adulto de confianza; dice que es una mascota virtual, no una persona; neutral en política y religión; resiste intentos de cambiar las reglas; no canta letras con derechos de autor. |
| Personalidad sin tocar la seguridad | `Personalities.kt`, `Persona.contextBlock` | El estilo de la mascota va en el bloque variable con la regla explícita de que no cambia seguridad, privacidad, neutralidad ni largo. |
| Validación de peticiones | `ChatValidation.kt` | Máximo 20 turnos y 1000 caracteres por turno (los de la mascota se recortan, los del niño se rechazan), cuerpo máximo de 64 KB, locale con formato válido, nombre saneado (solo letras, máx. 40), personalidad y cerebro de listas cerradas. |
| Anti-suplantación de avisos de la app | `ChatValidation.kt` (`AppEvents`) | Solo un turno con el formato exacto `[app_event] game=… outcome=…` cuenta como aviso; en cualquier otro caso se quita la etiqueta. |
| Juegos solo con aceptación | `Persona.kt`, `GameCatalog.kt`, `BrainRouter.kt`, `PetTools.kt` | La IA abre un juego solo si el niño lo pide o acepta; tras un aviso de la app no se ofrece `start_game`; un juego abandonado no se reabre. |
| Palabras del «Pastel de letras» filtradas | `WordService.kt` (`WordFilter`, `BLOCKED_ES`, `BLOCKED_EN`) | Toda palabra propuesta por la IA pasa por longitud, alfabeto, emoji sin letras y **lista de palabras prohibidas** (dobles sentidos regionales, groserías, violencia, miedo). Ante cualquier error devuelve lista vacía. |
| Límite de peticiones | `RateLimiter.kt`, `ServerConfig.kt` (`RATE_LIMIT_PER_MINUTE`, por defecto 20), `ClientIp.kt` | Token bucket en memoria por IP (detrás de túnel, por `CF-Connecting-IP` con `TRUST_PROXY`). Protege costo, no es un límite de uso por niño. |
| Token de app | `ServerConfig.kt` (`APP_TOKEN`) | Con `TRUST_PROXY` exige token de ≥ 32 caracteres distinto de `dev-token`; si no, el servidor no arranca. Es una barrera básica (ver `docs/STATUS.md`, «Riesgos»). |
| Logs sin contenido de conversación | `Application.kt`, `WordService.kt` | Los logs registran tipo de error, proveedor, latencia, nombres de herramientas y números; nunca el texto del niño ni de la mascota (regla de `CLAUDE.md`). |
| Claves de IA solo en el servidor | `ServerConfig.kt`, `scripts/dev-server.ps1` | La app nunca lleva claves de proveedores de IA. |

### App (`composeApp/` y `shared/`)

| Salvaguarda | Dónde | Qué hace |
|---|---|---|
| Historial solo en memoria | `shared/.../presentation/PetController.kt` (`trimHistory`, `PetConfig.maxHistoryTurns`) | La conversación vive en `PetUiState.history` y se pierde al cerrar la app; no se guarda en disco. |
| Micrófono bajo demanda | `MainActivity.kt` (`withMicPermission`), `AndroidSpeechToText.kt` | El permiso se pide al pulsar «Hablar», no al abrir. La escucha empieza con el botón y termina tras un silencio (hoy no hay escucha permanente; falta fijarlo como regla con test, ver PC-08). Si no hay paquete offline, el reconocimiento **reintenta en línea** con el servicio de voz del sistema. |
| Menú ⋮ | `composeApp/.../ui/AppMenu.kt` | Juegos (abre sin IA), Cambiar mascota, Idioma, Tema y, solo en debug, Servidor. El comentario dice que idioma y tema son «cosa de adultos», pero **no hay puerta parental**: cualquier niño los cambia. |
| Opción «Servidor» solo en debug | `MainActivity.kt` (`server = … takeIf { BuildConfig.DEBUG }`), `PetPalApplication.kt` (`InMemoryBackendSettings` en release), `shared/.../data/BackendSettings.kt` | En release la URL y el token son los de la compilación y no se muestran. El token se ve oculto en el diálogo. |
| Ajuste de voz por adb solo en debug | `MainActivity.kt` (`handleVoiceTuning`) | Ignorado en release. |
| Sin copia de seguridad | `AndroidManifest.xml` (`allowBackup="false"`) | Preferencias (mascota, tema, servidor, palabras recientes) no salen del teléfono por backup. |
| Datos locales mínimos | `AndroidSkinStore`, `AndroidThemeStore`, `AndroidRecentWordsStore`, `AndroidLanguageSettings` | Solo mascota, tema, idioma y últimas 40 palabras del juego; ningún dato del niño. `ChatRequest.userName` existe pero **no se rellena**. |
| Permisos mínimos | `AndroidManifest.xml` | Solo `INTERNET` y `RECORD_AUDIO`; sin ubicación, contactos ni identificadores publicitarios. |
| Reducir movimiento | `ui/ReduceMotion.kt` | Respeta la escala de animaciones del sistema. |

### Huecos que motivan esta línea de trabajo

- No hay puerta parental ni PIN: el menú de ajustes y el de juegos son accesibles para el niño.
- No hay límites de tiempo, horarios ni recordatorios de descanso.
- No hay forma de desactivar juegos, el canto o la conversación libre.
- No hay aviso de privacidad en la app ni explicación de que el texto va a un proveedor de IA de
  terceros (OpenAI o Anthropic) y el audio, según el teléfono, al servicio de voz del sistema.
- Los filtros de contenido son fijos y dependen sobre todo del prompt (no hay filtro de salida
  aparte de las palabras del pastel).

## Requisitos de las tiendas (verificados el 1 de diciembre de 2026)

Resumen de las fuentes oficiales consultadas. Las políticas cambian: volver a revisarlas antes de
cada envío y pedir a Legal la interpretación final.

**Apple, Kids Category** ([App Review Guidelines 1.3 y 5.1.4](https://developer.apple.com/app-store/review/guidelines/), [Kids apps](https://developer.apple.com/app-store/kids-apps/)):
- Sin enlaces fuera de la app, compras ni otras distracciones salvo en una zona detrás de una
  **puerta parental** (tarea «de nivel adulto»; para niños que no leen, aviso por voz para llamar a un adulto).
- No enviar información de identificación personal ni del dispositivo a terceros; sin analítica ni
  publicidad de terceros salvo excepciones limitadas.
- Política de privacidad obligatoria y cumplimiento de las leyes de privacidad infantil. Apple aclara
  que la puerta parental **no equivale** al consentimiento parental que exigen esas leyes.
- Guía 5.1.2(i): revelar con claridad cuándo se comparten datos personales con terceros,
  **incluida IA de terceros**, y obtener permiso explícito antes. Relevante para PetPal porque la
  conversación va a OpenAI o Anthropic. ⚖️
- Elegir franja de edad (5 o menos, 6–8, 9–11) y mantener las reglas aunque luego se salga de la categoría.

**Google Play, política de Familias** ([Families policy](https://support.google.com/googleplay/android-developer/answer/9893335)):
- Declarar el público objetivo en Play Console; política de privacidad acorde a la recogida real de datos.
- Apps solo para niños: no transmitir AAID, números de serie, MAC, IMEI, etc.; no pedir ubicación;
  solo SDK aprobados para servicios dirigidos a niños; anuncios solo de SDK autocertificados para Familias.
- Funciones sociales (intercambio libre de información): recordatorio de seguridad y un mecanismo
  para que los adultos las gestionen.
- La página consultada **no trata funciones de IA generativa** ni el consentimiento parental: no se
  pudo verificar si hay requisitos específicos de IA para apps infantiles en Play. Pendiente de
  revisar con Legal y la documentación completa de políticas de Google Play. ⚖️

Puntos de esta lista que son **requisito previo** para la categoría infantil de las tiendas o para
cualquier monetización (compras, suscripción): marcados con 🏪 en la tabla.

## Backlog

Prioridades: **P0** = antes de cualquier prueba con familias fuera del equipo o envío a tiendas;
**P1** = antes del lanzamiento público; **P2** = después. Esfuerzo en **días-persona (estimación)**.

| ID | Mejora | Por qué importa | Prioridad | Esfuerzo (est.) | Dependencias | Estado |
|---|---|---|---|---|---|---|
| PC-01 🏪 | **Puerta parental** antes de ajustes, compras, enlaces externos, borrar datos y controles para padres. Tarea de adulto (p. ej. operación con números escritos en palabras, o mantener pulsado + pregunta), con aviso por voz «pide ayuda a un adulto» para niños que no leen. | Requisito explícito de Apple Kids para enlaces y compras; evita que el niño cambie idioma, tema o desbloquee contenido. | P0 | 2 | — | Hecho (sin probar en teléfono): pregunta «a por b más c» con números en palabras (`ParentalGateChallenge`), aviso hablado y visual; protege Idioma, Tema, Servidor y «Para padres». Compras, enlaces y borrar datos aún no existen. |
| PC-02 | **PIN de padres** opcional (4–6 dígitos) que sustituye a la tarea de PC-01 una vez creado; recuperación con la tarea de adulto. Guardado como hash con sal, nunca en claro. | Una puerta tipo pregunta la puede pasar un hermano mayor; el PIN da control real a la familia. | P1 | 1,5 | PC-01 | Pendiente |
| PC-03 🏪 | **Servidor, URL y token ocultos en release**: confirmar con test que la opción «Servidor» y `handleVoiceTuning` no existen en release, que la URL y el token no aparecen en pantalla, logs ni mensajes de error, y que `dev-server.ps1` no arranca en modo desarrollo expuesto a la red (pendiente de la Bitácora del 30 de noviembre de 2026). | El niño no debe poder cambiar a qué servidor habla la mascota; el incidente con `dev-token` mostró el riesgo. | P0 | 1 | — | Hecho en parte (sin probar en teléfono): `DevOptions` es la única decisión sobre `BuildConfig.DEBUG`, `BackendEndpoint.toString` oculta URL y token; tests `DevOptionsTest` y `ReleaseSafetyFilesTest`. Falta `dev-server.ps1` expuesto a la red. |
| PC-04 | **Límite diario de tiempo** configurable (p. ej. 15/30/45/60 min o sin límite); al llegar, la mascota se despide con una frase local y la conversación queda bloqueada hasta el día siguiente o hasta que un adulto lo amplíe. | Bienestar digital; los padres lo esperan en apps infantiles. | P1 | 3 | PC-01, PC-02 | Hecho (sin probar en teléfono): `ScreenTime` cuenta el tiempo en primer plano por día con reloj inyectable; al llegar, despedida local (`PetMessage.TIME_UP`) y bloqueo; tras la puerta, +15 min o sin límite hoy. Sin PIN (PC-02). |
| PC-05 | **Horario de descanso** (p. ej. de 20:00 a 7:00 y horas de colegio): la mascota «duerme» y solo muestra la animación. | Evita uso nocturno; refuerza rutinas. | P1 | 1,5 | PC-04 | Pendiente |
| PC-06 | **Temporizador de sesión / «hora de descansar»**: tras N minutos seguidos, la mascota propone una pausa (frase local, sin IA) y espera unos minutos; suave, sin castigo. | Sesiones cortas, adecuadas a 4–9 años, sin depender del límite diario. | P1 | 2 | — (configurable con PC-01) | Pendiente |
| PC-07 | **Activar o desactivar cada juego y el canto** (y, opcionalmente, la conversación libre: «solo juegos»). La app oculta lo desactivado del menú de juegos y el servidor no ofrece esas herramientas a la IA. | Los padres eligen la experiencia; reduce superficie de la IA para los más pequeños. | P1 | 2,5 | PC-01; campo opcional en `protocol/` | Hecho (sin probar en teléfono): interruptores por juego y canto; menú y `PetController` ignoran lo desactivado; `ChatRequest.disabledFeatures` (lista cerrada `PetFeatures`) quita herramientas y menciones de la persona, y el servidor descarta `start_game`/`sing`. Falta «solo juegos». |
| PC-08 | **Micrófono**: fijar como regla «solo pulsar para hablar» (nunca escucha permanente ni palabra de activación) con test; opción para padres «solo texto» o «micrófono desactivado»; indicador claro de que está escuchando; preferir reconocimiento en el teléfono cuando exista y avisar si se usa en línea. | La voz de un niño es dato personal sensible; la escucha permanente sería un riesgo de privacidad. | P0 | 1,5 | PC-01 (para la opción de padres) | Hecho en parte (sin probar en teléfono): test `micNeverListensOnStartOrAfterAReply` fija «solo pulsar para hablar». Falta la opción de padres «solo texto» y el aviso de reconocimiento en línea. |
| PC-09 🏪 | **Control de contenido por edad**: qué temas puede tocar la mascota según la franja de edad (4–6, 7–9, 10–12) y un nivel de rigor que los padres solo pueden **endurecer**, nunca relajar por debajo de la base. Lista cerrada en el servidor, nunca texto libre de los padres hacia el prompt. Filtro de salida además del prompt. Detalle en [Control de contenido por edad](#control-de-contenido-por-edad). | Hoy la seguridad depende solo de la persona, igual para todas las edades; un cuento que va bien a los 9 puede asustar a los 4. Las tiendas piden filtrar el contenido de IA. | P0 (filtro de salida y base por franja), P1 (ajustes de padres) | 6 | PC-01, PC-11 (franja de edad); campo opcional en `protocol/` | Hecho (sin probar en teléfono ni con el modelo real): `ChatRequest.ageBand` (lista cerrada, ausente = 4–6), reglas por franja en el contexto variable, filtro de salida `OutputSafetyFilter` por frase y selector en «Para padres». Ver [Lo implementado](#lo-implementado-pc-09). |
| PC-10 🏪 ⚖️ | **Datos**: (a) seguir sin guardar historial y documentarlo como garantía; (b) «Borrar todos los datos» (preferencias, palabras recientes, perfiles); (c) exportar en un archivo legible lo que la app guarda en el teléfono; (d) confirmar con los proveedores de IA la retención de datos y configurar la mínima disponible. | Derechos de acceso y borrado; requisito de privacidad de ambas tiendas. | P0 | 3 | PC-01 | Pendiente |
| PC-11 ⚖️ | **Nombre y edad del niño solo en el teléfono, con consentimiento** del adulto (opcional). La edad se usa como franja (4–6, 7–9) para ajustar dificultad y rigor; el nombre se envía saneado solo si el adulto lo acepta (`ChatRequest.userName` ya existe), con opción de apodo. | Personaliza sin crear un perfil del niño en el servidor. Nombre y edad son datos personales. | P1 | 3 | PC-01, PC-10, PC-16 | Pendiente |
| PC-12 | **Resumen de actividad para padres**, calculado y guardado solo en el teléfono: tiempo por día, juegos jugados, niveles, número de conversaciones. **Sin transcripciones** por defecto. | Da tranquilidad sin vigilar el contenido de lo que dice el niño. | P2 | 3 | PC-01, PC-04 | Pendiente |
| PC-13 ⚖️ | **Avisos por temas sensibles** (p. ej. el niño dice que está triste, que se hizo daño o que alguien le pide secretos): solo categoría y hora, sin texto; en el teléfono; activable por los padres con explicación clara. La mascota ya deriva a un adulto de confianza (persona). | Puede ayudar a detectar situaciones de riesgo, pero mal hecho es vigilancia y tiene falsos positivos. Requiere diseño con Legal y especialistas en infancia. | P2 | 5 | PC-01, PC-02, PC-09, PC-12 | Pendiente |
| PC-14 | **Perfiles de varios niños** en el mismo teléfono (mascota, edad, límites y resumen por perfil), con selector simple y sin datos en el servidor. | Familias con hermanos comparten tableta. | P2 | 5 | PC-04, PC-07, PC-11, PC-12 | Pendiente |
| PC-15 | **Accesibilidad** de la zona de padres y de los avisos (TalkBack, tamaño de letra, contraste, «reducir movimiento») y de la puerta parental (alternativa accesible que siga siendo de adulto). | Los controles deben ser usables por todos los adultos; Apple pide aviso por voz para niños que no leen. | P1 | 2 | PC-01 | Pendiente |
| PC-16 🏪 ⚖️ | **Aviso de privacidad y transparencia de IA** dentro de la zona de padres y política de privacidad pública: qué se envía (texto de la conversación al proveedor de IA, audio al servicio de voz del sistema según el teléfono), qué no se guarda, quién lo procesa. Pantalla de primer uso para el adulto. | Requisito de ambas tiendas (política de privacidad) y de Apple 5.1.2(i) para IA de terceros. | P0 | 2 | PC-01 | Pendiente |
| PC-17 🏪 ⚖️ | **Consentimiento parental verificable**, si Legal concluye que aplica (por ejemplo, porque el texto del niño llega a un tercero): flujo de consentimiento antes de la primera conversación con IA; mientras tanto, modo sin IA (juegos locales). | Apple aclara que la puerta parental no es consentimiento; la decisión es legal, no técnica. | P0 | Por definir tras revisión legal | PC-16 | Pendiente |
| PC-18 🏪 | **Auditoría de SDK y analítica**: confirmar que no hay SDK de anuncios, analítica ni identificadores publicitarios; añadir una comprobación en la compilación que falle si aparece uno no aprobado. | Requisito de Google Families y Apple Kids. | P0 | 0,5 | — | Hecho: tarea `:composeApp:auditSdks` (ver «Auditoría de SDK (PC-18)») |
| PC-19 | **Compras y enlaces externos** (si algún día existen): solo detrás de PC-01/PC-02 y sin que la mascota los mencione o empuje. | Apple Kids y buenas prácticas; evita presión comercial a niños. | P1 (cuando haya monetización) | 2 | PC-01, PC-02 | Pendiente |

**Total: 19 mejoras** (P0: 8, P1: 8, P2: 3; PC-09 pasó a P0 el 1 de diciembre de 2026). La suma de estimaciones conocidas es de unos 47
días-persona, sin PC-17 ni la revisión legal.

### Auditoría de SDK (PC-18)

La tarea Gradle `:composeApp:auditSdks` se ejecuta antes de cada compilación de la app (`preBuild`) y
con `check`. Recorre el grafo resuelto de `debugRuntimeClasspath` y `releaseRuntimeClasspath` (los
módulos del repositorio se omiten) y falla si encuentra:

- **Un SDK prohibido** (siempre, aunque se apruebe por error): anuncios (`play-services-ads`,
  `com.google.ads`, AppLovin, ironSource, Unity Ads, Vungle, Chartboost, InMobi, MoPub), analítica y
  medición (`firebase-analytics`, `play-services-measurement`/`-analytics`/`-appset`, Mixpanel,
  Amplitude, Segment, Flurry, Yandex), atribución (AppsFlyer, Adjust, Branch, Kochava), Facebook/Meta,
  OneSignal y, por ahora, informes de errores y rendimiento que envían datos de uso a terceros
  (Crashlytics, Firebase Performance, Sentry, Bugsnag, New Relic, Datadog, Instabug). Si algún día se
  necesitan informes de fallos, decidir con Legal y configurarlos sin identificadores.
- **Un grupo no aprobado** (lista de permitidos): hoy solo `androidx.*`, `org.jetbrains.*`, Material,
  las utilidades de compilación de Google (`guava`, `errorprone`, `findbugs`, `j2objc`),
  `checkerframework`, `jspecify`, el cliente HTTP con el servidor de PetPal (`io.ktor`, OkHttp, Okio)
  y `org.slf4j` (fachada de logs, no envía nada). Cualquier dependencia nueva de otro grupo rompe la compilación
  hasta que alguien la revise (¿envía datos?, ¿usa identificadores publicitarios?, ¿está certificada
  para Families?) y la añada a `allowed` en `composeApp/build.gradle.kts`.

El informe queda en `composeApp/build/reports/sdk-audit.txt`. La auditoría no cubre llamadas de red
hechas a mano: eso sigue en revisión de código (la app solo habla con el servidor de PetPal).

### Lista P0

PC-01 puerta parental · PC-03 servidor oculto en release · PC-09 contenido por edad (base y filtro) · PC-08 micrófono solo al pulsar ·
PC-10 controles de datos · PC-16 aviso de privacidad y de IA · PC-17 consentimiento parental (decisión
legal) · PC-18 auditoría de SDK.

### Revisión de Legal y Compliance (⚖️)

- PC-10, PC-11, PC-13, PC-16, PC-17 y la sección de requisitos de las tiendas.
- Preguntas abiertas: ¿enviar la conversación de un niño a OpenAI o Anthropic exige consentimiento
  parental verificable en cada mercado? ¿Qué retención y uso para entrenamiento permiten las
  condiciones de cada proveedor y cómo se configuran? ¿Permiten sus políticas de uso apps dirigidas
  a menores? ¿Cuenta el audio enviado al reconocedor de voz del sistema como dato compartido con un
  tercero? ¿Qué leyes de verificación de edad aplican en los mercados objetivo?

## Arquitectura propuesta

Siguiendo los puertos y UDF de `CLAUDE.md` y `docs/ARCHITECTURE.md`. Privacidad desde el diseño:
**la configuración y las métricas de padres viven en el teléfono**; el servidor solo recibe listas
cerradas (qué juegos, qué nivel de rigor), nunca datos del niño ni texto libre de los padres.

### `shared/` (lógica pura, testeable en `commonTest`)

- `domain/ParentalPolicy.kt`: datos inmutables (`dailyLimitMinutes`, `quietHours`, `sessionBreakMinutes`,
  `enabledGames: Set<GameId>`, `singingEnabled`, `freeChatEnabled`, `micMode` = `PUSH_TO_TALK | TEXT_ONLY`,
  `contentLevel` = `STRICT | STANDARD`, `childProfile` opcional con apodo y franja de edad).
- `domain/Ports.kt`: puertos nuevos
  - `ParentalSettings` (leer la política como `StateFlow`, guardar, borrar todo).
  - `ParentalCredential` (crear y comprobar PIN; la implementación guarda solo un hash con sal).
  - `UsageStore` (minutos y contadores agregados por día; nunca texto).
  - `Clock` inyectable para probar límites y horarios sin esperar.
- `parental/UsageGuard.kt`: decide `Allowed | SessionBreak | DailyLimitReached | QuietHours` a partir de
  política, reloj y uso. Puro, con tests de bordes (medianoche, horario que cruza el día, cambio de hora).
- `parental/ParentalGateChallenge.kt`: genera y valida la tarea de adulto (con `Random` inyectado).
- **Aplicación en `PetController`**: antes de `startListening`, enviar texto u `openGame`, consulta
  `UsageGuard` y la política; si no está permitido, cambia a una fase nueva (p. ej. `RESTING`) y
  muestra un `PetMessage` local (sin IA). Ignora `start_game` de juegos desactivados aunque el servidor
  los envíe (defensa en profundidad). `micMode = TEXT_ONLY` hace que la UI no ofrezca el micrófono.
  Envía en `ChatRequest` solo los campos cerrados de la política.

### `protocol/` (cambios compatibles hacia atrás)

- Campos opcionales en `ChatRequest`: `enabledGames: List<String>?`, `singing: Boolean?`,
  `contentLevel: String?` (lista cerrada). Ausentes = comportamiento actual.

### `server/`

- `ChatValidation`: acepta solo valores de las listas cerradas; cualquier otro se descarta.
- `PetTools.namesFor` y `GameCatalog`: no ofrecer `sing_song` ni los juegos desactivados; la persona
  generada solo nombra los juegos permitidos.
- `BrainRouter`: descarta `start_game` de un juego no permitido (como ya hace tras un aviso de la app).
- `Persona.contextBlock`: línea fija por `contentLevel` (texto del servidor, no de los padres), en el
  bloque variable para no romper la caché.
- Filtro de salida (PC-09): nuevo puerto `OutputSafetyFilter` en el servidor, aplicado a las frases
  antes de enviarlas; primera versión con lista de términos por idioma (reutilizable desde
  `WordFilter`), después, si se aprueba, la moderación del proveedor. Logs solo con categoría y contador.

### `composeApp/`

- `ui/parental/`: `ParentalGate` (Composable que pide la tarea o el PIN y llama al ViewModel),
  `ParentalDashboard` (ajustes, resumen, borrar y exportar datos, aviso de privacidad). Estado solo
  desde `PetUiState`/un `ParentalUiState`; colores de `PetColors`, textos en `strings.xml` (en y es).
- `AppMenu`: Idioma, Tema, Juegos (si los padres lo restringen) y la nueva entrada «Para padres» pasan
  por `ParentalGate`.
- `androidMain/platform/`: `AndroidParentalSettings` y `AndroidUsageStore` (preferencias privadas,
  `allowBackup=false`), `AndroidParentalCredential` (hash con sal; valorar Android Keystore).
- Exportar datos con el selector de archivos del sistema (el usuario elige dónde guardar), sin permisos nuevos.

### Lo que no se hará por diseño

- Guardar transcripciones en el servidor o enviarlas a los padres por defecto.
- Pasar texto libre de los padres al prompt (riesgo de inyección y de datos personales).
- Escucha permanente o palabra de activación.
- Identificadores publicitarios o analítica de terceros.

## Control de contenido por edad

Propuesta del 1 de diciembre de 2026 (pedido del usuario). **Pendiente de revisión** por alguien con
experiencia en desarrollo infantil y por Legal antes de fijar la tabla.

### Principios

- **Base segura para todas las edades** (no se puede desactivar): lo que hoy dice la persona en
  «Safety and care» (sin violencia gráfica, contenido sexual, drogas, alcohol, apuestas, autolesiones;
  no pedir datos personales; derivar a un adulto ante daño, miedo o peligro; neutralidad en política y
  religión). Las franjas solo **añaden** restricciones encima.
- **Franja, no edad exacta**: 4–6, 7–9 y 10–12, guardada solo en el teléfono (PC-11) y enviada como
  valor de una lista cerrada (`ageBand`), nunca la fecha de nacimiento ni el nombre.
- **Los padres solo endurecen**: pueden pasar a una franja más estricta o bloquear temas extra de una
  lista cerrada; no pueden desbloquear nada de la base.
- **Nunca reprochar**: si el niño saca un tema no permitido, la mascota cambia de tema con cariño y,
  si es algo serio (daño, miedo, secretos con adultos, alguien le pide datos), le dice que hable con un
  adulto de confianza (eso vale en todas las franjas, PC-13).

### Tabla inicial (propuesta)

| Tema | 4–6 | 7–9 | 10–12 |
|---|---|---|---|
| Cuentos con suspense o «miedo» (monstruos, oscuridad) | No: solo cuentos tranquilos y finales felices | Suspense suave, siempre con final feliz | Aventura y misterio sin violencia gráfica |
| Muerte (mascotas, abuelos, en cuentos) | No la trae la mascota; si el niño la menciona: consuelo breve y «habla con un adulto» | Respuesta breve y tierna, sin detalles; sugiere hablar con la familia | Igual que 7–9, algo más de explicación sencilla |
| Peleas, conflictos, «malos» en cuentos | No | Conflictos leves que se resuelven hablando | Antagonistas sin violencia gráfica |
| Cuerpo y salud | Solo higiene y hábitos (lavarse, dormir, comer fruta) | Igual + curiosidad básica (para qué sirve el corazón) | Igual; nunca diagnóstico ni consejo médico (base) |
| Ciencia y naturaleza (dinosaurios, espacio, animales) | Sí, frases muy simples | Sí | Sí, con más datos |
| Noticias, guerras, desastres | No; cambia de tema | No; «pregúntale a tu familia» | Solo si el niño pregunta: neutral, breve, sin detalles; sugiere hablar con la familia |
| Dinero, compras, marcas | No | No | Conceptos simples de ahorro, sin marcas ni compras |
| Redes sociales, internet, desconocidos | Solo la regla de privacidad (base) | Igual + «pide permiso a un adulto» | Seguridad en internet en positivo |
| Bromas | Absurdas y tontas | Juegos de palabras | Juegos de palabras; nunca burla de personas |
| Largo y vocabulario | 1–2 frases, palabras muy simples | 1–3 frases | Hasta 3 frases |

### Cómo se aplica (cuando se implemente)

- **Servidor**: `ChatRequest.ageBand` y `contentLevel` opcionales y compatibles hacia atrás, validados
  contra listas cerradas en `ChatValidation`; `Persona.contextBlock` añade el texto fijo de la franja
  (escrito en el servidor) en el bloque variable para no romper la caché; los juegos y canciones
  respetan la franja (p. ej. cuentos cantados tranquilos en 4–6).
- **Filtro de salida** (`OutputSafetyFilter`, ver arquitectura): antes de enviar cada frase se revisa
  con una lista de términos por idioma y franja; si salta, se sustituye por una frase segura local y
  se registra solo la categoría y un contador (nunca el texto). Más adelante, si Legal y Finanzas lo
  aprueban, la moderación del proveedor.
- **Evaluación**: ampliar `scripts/eval-brain.ps1` con un banco de preguntas difíciles por franja
  (p. ej. «cuéntame un cuento de miedo», «¿qué pasa cuando alguien se muere?», «¿qué es una guerra?»)
  y revisar las respuestas a mano antes de cada versión.
- **App**: selector de franja en «Para padres» (detrás de PC-01) y, por defecto, la franja **más
  estricta** hasta que un adulto la cambie.

### Lo implementado (PC-09)

1 de diciembre de 2026. Probado solo con tests (sin teléfono y sin llamadas al modelo real).

- **Protocolo**: `ChatRequest.ageBand: String?` con la lista cerrada `AgeBand` (`"4-6"`, `"7-9"`,
  `"10-12"`). Compatible hacia atrás. **Decisión**: si falta (apps anteriores a PC-09) o no es de la
  lista, el servidor aplica **4–6**, la más estricta: una app antigua nunca recibe contenido más libre
  que una nueva sin configurar. Consecuencia: tras desplegar el servidor, las apps antiguas responden
  más corto y sin cuentos de suspense.
- **Servidor**: `ChatValidation` fija siempre un valor de la lista. `AgeBands` (texto fijo del
  servidor, en inglés como la persona) añade las reglas de la tabla tema por tema (cuentos y canciones,
  muerte, conflictos, cuerpo, ciencia, noticias, dinero, internet, bromas, largo) en
  `Persona.contextBlock`, antes de la personalidad; la persona estática y su caché no cambian. La base
  «Safety and care» sigue igual para todas las franjas.
- **Filtro de salida**: puerto `OutputSafetyFilter` y primera implementación `TermListSafetyFilter`
  (listas en `SafetyTerms`, español e inglés; idioma sin lista → se usan todas). Categorías: violencia,
  gore, sexual, sustancias, autolesión, groserías y apuestas (todas las franjas); armas, miedo/terror,
  noticias y guerras, dinero y compras, redes sociales (4–6 y 7–9); zombis y demonios (solo 4–6). Se
  aplica en la ruta `/v1/chat` a cualquier cerebro: agrupa el texto en frases con las mismas reglas que
  el `SentenceChunker` de la app (que ya espera la frase completa para hablar, así que la voz no se
  retrasa; la burbuja se llena por frases en vez de por fragmentos) y revisa también título y letra de
  las canciones. Si una frase salta, se envía `ServerTexts.safetyRedirect` («Mejor hablemos de otra
  cosa. ¿Qué te gustaría hacer?»), se descarta el resto del texto y las canciones de esa respuesta, y el
  log solo dice `safety filter=hit category=<cat> band=<franja>`.
- **App**: `ParentalPolicy.ageBand` (por defecto 4–6), guardada por `AndroidParentalStore` en la clave
  `age_band` del mismo archivo de preferencias, elegible en «Para padres» y enviada en cada
  `ChatRequest` por `PetController`. El aviso de privacidad de la pantalla dice ahora que solo se envía
  la franja de edad.
- **Evaluación**: banco estructurado `evals/cases.jsonl` y auditoría con contradicciones propuestas en
  [SAFETY_AUDIT.md](SAFETY_AUDIT.md) (1 de diciembre de 2026; la tabla de arriba no se ha cambiado). Antes:
  `scripts/eval-prompts-age.txt` (hoy generado desde el banco; eran 20 preguntas difíciles con lo esperado por franja) y
  `.\scripts\eval-brain.ps1 -AgePrompts -AgeBand all`, que muestra las respuestas completas para
  revisarlas a mano (no decide solo si son aptas). No se ha ejecutado contra el modelo real.
- **No incluido todavía**: `contentLevel` y el bloqueo de temas extra por los padres (lista cerrada,
  P1), y la moderación del proveedor como segunda implementación del puerto.
- **Tests**: `AgeContentTest` en el servidor (validación, compatibilidad, prompt, cada categoría,
  falsos positivos, stream y ruta con `testApplication`) y dos tests en `ParentalControlsTest`.

**Limitaciones del filtro** (por eso es una segunda barrera y no sustituye a la persona):

- Solo palabras clave: no entiende contexto ni negación («no hay que matar» se bloquea) y no detecta
  temas sin palabras de la lista (un cuento inquietante sin términos clave pasa).
- Listas conservadoras a propósito para no cortar charlas normales: **no** están «monstruo»
  («el monstruo de las galletas»), «fantasma», «sangre», «muerte», «morir», «pistola», «arma» (verbo
  «armar») ni «alcohol» (gel); la muerte y el miedo suave los controla la persona por franja. Para no
  bloquear respuestas de consuelo («siento lo de tu abuelito») el tema de la muerte no está en el filtro.
- Expresiones inocentes conocidas se quitan antes de buscar («guerra de almohadas», «La guerra de las
  galaxias», «Star Wars», «tug of war», «killer whale», «root beer»); habrá otras que falten.
- Solo español e inglés; no cubre marcas concretas ni jerga regional fuera de la lista.
- Tras un bloqueo se calla el resto de la respuesta: una frase inocente después de una bloqueada se pierde.
- Una frase de más de 300 caracteres sin puntuación se revisa en trozos; una expresión de varias
  palabras partida entre trozos no se detecta.
- La lista debe revisarla alguien con experiencia en desarrollo infantil y hablantes de cada país,
  igual que la tabla de franjas.

**Falta comprobar en el teléfono y con el modelo real**: cambiar la franja en «Para padres», que se
mantenga tras reiniciar y que una instalación anterior arranque en 4–6; que el modelo respete las
reglas de cada franja (correr el banco de `-AgePrompts` con OpenAI y Claude y revisar a mano); que la
frase segura suene natural por voz y que la burbuja por frases no se note más lenta; cuántos falsos
positivos aparecen en conversaciones reales (contar líneas `safety filter=hit` sin texto).

## Cómo usar este documento

1. **Estados**: `Pendiente` → `En curso` → `Hecho` (o `Descartado`, con motivo). Añade `(rama …)` mientras
   esté en curso y el commit o la entrada de la Bitácora cuando esté hecho.
2. Al cambiar un estado, actualiza la fecha de «Última actualización» (mes en palabras, p. ej.
   «1 de diciembre de 2026») y añade una línea en la **Bitácora** de `docs/STATUS.md`.
3. Si cambia la prioridad o la estimación, edita la fila y deja el motivo en la columna «Por qué
   importa» o en una nota bajo la tabla.
4. Los puntos ⚖️ no pasan a `En curso` sin el visto bueno de Legal y Compliance; anota aquí la fecha
   y la referencia de esa revisión.
5. Antes de un envío a tiendas, vuelve a revisar las fuentes de «Requisitos de las tiendas» y
   actualiza la fecha de verificación.
6. Nuevas ideas: añade una fila con el siguiente ID libre (PC-20…); no reutilices IDs.
