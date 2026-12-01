# PetPal: proyección de desarrollo y esfuerzo para monetizar en Google Play y App Store

_Borrador interno. Fecha: 1 de diciembre de 2026. Fuentes oficiales consultadas el 1 de diciembre de 2026._

> **Revisión obligatoria.** Todo lo que toca cumplimiento normativo (COPPA, GDPR, políticas de tiendas), precios, comisiones o impuestos es **orientativo** y requiere revisión cualificada de **Legal** y **Finanzas** antes de decidir. Cualquier contenido público (ficha de tienda, política de privacidad, web de soporte, comunicados) requiere revisión de **Comunicaciones y Legal** antes de publicarse. Las estimaciones de esfuerzo son **supuestos**, no compromisos.

## Resumen ejecutivo

- **Modelo recomendado**: *freemium* sin publicidad: juegos sin IA y un cupo diario pequeño de conversación gratis; **suscripción familiar** (mensual/anual) comprada **tras una puerta parental**, dimensionada para cubrir el coste de IA del usuario intensivo (p95), no del medio. Un pago único no cubre un coste de IA recurrente.
- **Bloqueos de cumplimiento**: (1) el texto que dice el niño viaja a proveedores de IA de terceros, lo que exige divulgación y consentimiento (Apple 5.1.2, Google User Data) y, muy probablemente, consentimiento parental verificable bajo COPPA/GDPR art. 8 (a confirmar por Legal); (2) ambas tiendas exigen filtrado y **reporte de contenido de IA dentro de la app**; (3) el **token compartido dentro de la APK** y el servidor en un PC doméstico no son aptos para producción.
- **Esfuerzo estimado** (equipo de 2 desarrolladores con experiencia en Kotlin/KMP, más apoyo parcial de diseño, Legal y Finanzas): Fase 0 ≈ 12–21, Fase 1 ≈ 9–16, Fase 2 ≈ 10–17, Fase 3 (iOS) ≈ 11–20 personas-semana; **total ≈ 42–74 personas-semana** (≈ 5–9 meses de calendario con 2 personas, sin contar esperas de revisión de tiendas ni de Legal).
- **Costes recurrentes verificados**: cuenta de Google Play USD 25 (pago único) y Apple Developer Program USD 99 al año. Hosting e IA se estiman con la fórmula de la sección 3 a partir de los logs del servidor; aquí no se inventan precios.

## 1. Hechos verificados frente a supuestos

| Tipo | Cómo se marca en este documento |
|---|---|
| **Verificado** | Afirmación respaldada por una URL oficial consultada el 1 de diciembre de 2026 (tabla de fuentes al final). |
| **Supuesto** | Estimación o interpretación propia; se indica como tal. |
| **No verificado** | Dato que no se pudo confirmar en una fuente oficial; no usar para decidir sin confirmarlo. |

Estado actual de la app (verificado en el repositorio, ver [STATUS.md](STATUS.md) y [REMOTE_SERVER.md](REMOTE_SERVER.md)): APK *debug* para testers; backend Ktor en un PC doméstico detrás de un túnel rápido de Cloudflare (sin garantía de disponibilidad, URL cambiante); un único `APP_TOKEN` compilado en la APK; rate limit en memoria y por IP (`RATE_LIMIT_PER_MINUTE`, 20 por defecto); voz con STT/TTS nativos del dispositivo; sin cuentas, analítica, anuncios ni pagos; iOS preparado pero desactivado. El 30 de noviembre de 2026 hubo un incidente en el que el servidor remoto arrancó en modo desarrollo y aceptó el token público `dev-token`.

## 2. Restricciones para una app infantil con chat de IA

### 2.1 Apple App Store (verificado salvo indicación)

- **Kids Category (1.3)**: sin enlaces fuera de la app, oportunidades de compra ni otras distracciones para niños, salvo en una zona reservada tras una **puerta parental**. No se puede enviar información personal ni del dispositivo a terceros; sin analítica ni publicidad de terceros (excepciones limitadas: analítica que no recoja IDFA ni datos identificables; publicidad contextual con revisión humana de creatividades). [Guidelines]
- **5.1.4 Kids**: mismas limitaciones para apps dirigidas principalmente a niños; la puerta parental **no equivale** al consentimiento parental que exigen las leyes de privacidad. [Guidelines]
- **3.1.1 In-App Purchase**: desbloquear funciones o suscripciones exige la compra integrada de Apple; no se permiten mecanismos propios (claves de licencia, códigos QR, etc.). [Guidelines]
- **1.2 Contenido generado por usuarios, incluye apps de creación de contenido con IA**: filtro de material ofensivo, mecanismo de reporte con respuesta oportuna, capacidad de bloquear usuarios abusivos y datos de contacto publicados. **4.7 / 4.7.1** aplica lo mismo a chatbots. [Guidelines]
- **5.1.2**: hay que divulgar con claridad cuándo se comparten datos personales con terceros, **incluida IA de terceros**, y obtener permiso explícito antes. [Guidelines]
- **Guía para apps infantiles**: la puerta parental es una "tarea de nivel adulto" (ejemplos: operación matemática, pregunta); para niños que no leen, Apple sugiere un aviso por voz. Franjas de edad del Kids Category: 5 y menos, 6–8, 9–11. Clasificaciones de edad del App Store: 4+, 9+, 13+, 16+, 18+. Menciona la API Declared Age Range y PermissionKit. [Apple Kids]
- **No verificado**: no se encontró en las Guidelines una regla específica de IA para niños más allá de 1.2, 4.7 y 5.1.2.

### 2.2 Google Play (verificado salvo indicación)

- **Families Policies**: declarar el público objetivo en Play Console; contenido apropiado para niños; no transmitir identificadores (AAID, IMEI, IMSI, MAC, SSID, número de serie, etc.) en apps solo para niños; sin ubicación precisa; solo SDK aprobados para servicios dirigidos a niños; publicidad solo con SDK autocertificados del programa Families; se prohíben tácticas comerciales "demasiado agresivas". [Families] [Data practices]
- **Funciones sociales**: recordatorio de seguridad en línea, acción de un adulto antes de intercambiar datos personales y controles parentales. Desde el anuncio del 15 de julio de 2026, las apps de chat anónimo no pueden dirigirse a niños, y las reglas de User Data **se aplican también a integraciones de IA de terceros** (uso limitado, divulgación, consentimiento). [Families] [Anuncio julio 2026]
- **AI-Generated Content**: incluye chatbots conversacionales; hay que impedir la generación de contenido restringido y ofrecer **reporte o marcado dentro de la app** sin salir de ella. [AI Content]
- **Data safety**: obligatorio para apps en pruebas cerradas, abiertas o producción (no para pruebas internas), incluso si no se recogen datos; exige **política de privacidad**; insignia opcional "Committed to follow the Play Families Policy". [Data safety]
- **Clasificación de contenido**: cuestionario obligatorio para apps nuevas. [Content rating]
- **Teacher Approved**: las apps dirigidas a niños son "elegibles para consideración"; la página no explica criterios ni cómo solicitarlo (**no verificado**). [Target audience]
- **Pruebas para cuentas personales nuevas** (creadas después del 13 de noviembre de 2023): al menos 12 testers en prueba cerrada durante 14 días seguidos antes de pedir acceso a producción. **Supuesto**: una cuenta de organización de Smartmatic podría no estar sujeta; confirmarlo. [Testing]

### 2.3 Leyes de privacidad infantil (requiere revisión de Legal)

- **COPPA (EE. UU.)**: aplica a operadores de servicios dirigidos a menores de 13 años. Las enmiendas finales exigen consentimiento **separado** para compartir datos con terceros y prohíben conservar datos indefinidamente. Plazo: un año desde la publicación para cumplir las enmiendas sin fecha anterior. [FTC COPPA] [FTC enmiendas] **Inferido, no verificado en el texto del Federal Register** (el sitio bloqueó la consulta automática): la publicación fue el 22 de abril de 2025, lo que situaría el cumplimiento completo hacia el 22 de abril de 2026.
- **GDPR art. 8 (UE)**: con consentimiento como base legal, por debajo de 16 años hace falta consentimiento de quien tenga la patria potestad; cada Estado puede bajar la edad hasta 13; el responsable debe hacer esfuerzos razonables para verificarlo. [GDPR 8] Las edades nacionales concretas **no se verificaron**.
- **Pregunta clave para Legal** (supuesto de riesgo): el texto transcrito de lo que dice el niño, la voz si el STT del sistema la envía a servidores, y el envío de ese texto a OpenAI/Anthropic, ¿constituyen datos personales que exigen consentimiento parental verificable y acuerdos de tratamiento con los proveedores? Hasta que Legal responda, se asume que **sí**.

### 2.4 Consecuencias para la monetización

| Opción | ¿Permitida? | Comentario |
|---|---|---|
| Publicidad | Muy restringida (Apple 1.3/5.1.4; Google Families) | Descartada: complejidad de cumplimiento, riesgo reputacional y no cubre el coste de IA. |
| Compra integrada / suscripción | Sí, tras puerta parental (Apple 1.3) y sin tácticas agresivas (Google) | Debe usar la compra integrada de cada tienda (Apple 3.1.1; Google Play Billing). |
| Pago por adelantado | Sí | No cubre el coste recurrente de IA. |
| Analítica de terceros | Prácticamente descartada | Usar métricas propias, agregadas, en el servidor y sin contenido. |

## 3. Opciones de modelo y modelo de costes de IA

### 3.1 Opciones

| Modelo | Pros | Contras |
|---|---|---|
| **A. Freemium + suscripción familiar tras puerta parental** (recomendado) | Ingreso recurrente alineado con el coste recurrente de IA; el tramo gratis permite probar; cuotas controlan el coste. | Requiere servidor de derechos, gestión de renovaciones, reembolsos y cancelaciones; los padres son reacios a suscripciones. |
| B. Pago único (desbloqueo) | Simple para la familia; sin servidor de suscripciones. | Coste de IA ilimitado en el tiempo frente a ingreso fijo: insostenible salvo que la IA sea mínima o local. |
| C. Pago único + paquetes de "minutos de IA" consumibles | Ingreso proporcional al uso. | Moneda virtual en apps infantiles roza las "tácticas agresivas"; peor experiencia para los niños. |
| D. Plan familiar multidispositivo con cuenta de padre | Un pago para varios niños/dispositivos; base para iOS + Android. | Cuenta de adulto = más datos personales, más alcance COPPA/GDPR y más trabajo. Mejor como evolución de A. |
| E. Licencia B2B (escuelas, operadores) | Contratos mayores, sin pagos dentro de la app. | Ciclo comercial largo; fuera del alcance de las tiendas. |

**Recomendación**: A en Android primero; restaurar compras con la cuenta de la tienda (sin cuentas propias de niños). D solo si los datos de uso lo justifican.

### 3.2 Comisiones de las tiendas (verificado; Finanzas debe confirmar)

- **Google Play**: en los mercados con despliegue regional (EEE, Reino Unido y EE. UU. desde el 30 de junio de 2026; Australia y Japón desde el 30 de septiembre de 2026), las **suscripciones con renovación automática** pagan 10 % + 5 % de tarifa de facturación. En el resto de mercados, 15 % sobre el primer millón de USD anual (con inscripción en ese tramo) y 30 % por encima; suscripciones con renovación automática al 15 %. Las tarifas de "otras transacciones" en los mercados regionales varían y **no se verificaron en detalle**. [Play fees]
- **Apple**: App Store Small Business Program al 15 % para desarrolladores con hasta 1 millón de USD de ingresos netos el año anterior (o nuevos); 10 % para suscripciones tras su primer año según la página, pero el alcance de esa frase (¿solo términos alternativos de la UE?) es ambiguo. La **comisión estándar no aparece** en la página consultada (**no verificado**). [Apple SBP]

### 3.3 Fórmula del coste de IA por niño activo

No se citan precios de modelos: deben tomarse de las páginas oficiales de precios de OpenAI y Anthropic el día del cálculo, y Finanzas debe validarlos.

```
Coste_IA_niño_mes = Σ_tipo  R_tipo × c_tipo × (1 + f_respaldo)

  tipo        ∈ {chat, words}            (endpoints /v1/chat y /v1/words)
  R_tipo      = peticiones al mes por niño activo de ese tipo
  c_tipo      = coste medio por petición
              = Σ_iteraciones (T_in × p_in + T_cache × p_cache + T_out × p_out)
  f_respaldo  = fracción de peticiones que fallan en un proveedor y se repiten en otro (BrainRouter)

Coste_total_niño_mes = Coste_IA_niño_mes + Hosting_mes / N_activos + Soporte_mes / N_activos
Condición de viabilidad:  Precio × (1 − comisión_tienda) − impuestos ≥ Coste_total_niño_mes(p95) + margen
```

Notas: en el chat se reenvía el historial, así que `T_in` crece con `turns`; cada iteración de herramientas (`iterations`) es otra llamada al modelo. La voz (STT/TTS nativos) hoy no tiene coste de servidor. La salida está acotada por `MAX_TOKENS` (4096 en chat, 512 en modelos pequeños, 1500 en `words`).

### 3.4 Cómo estimarlo con los logs actuales (sin inventar precios)

Los logs ya registran por petición, sin contenido de conversación:

- `chat brain=<b> turns=<n> iterations=<k> outcome=<o> latencyMs=<ms>` (`OpenAiPetBrain`; `ClaudePetBrain` sin `brain=`)
- `words brain=<b> proposed=<n> accepted=<m> latencyMs=<ms>`
- `Cerebro '<a>' falló (...); probando '<b>'` (respaldo, da `f_respaldo`)

Pasos:

1. **Volumen**: contar líneas `chat` y `words` por día en una ventana de pruebas (p. ej., 2 semanas). Calcular la distribución de `turns` e `iterations` (media, p50, p95).
2. **Coste por petición (calibración)**: dividir lo facturado por cada proveedor en su panel para esa misma ventana entre el número de peticiones de ese `brain` en los logs. Resultado: `c_chat` y `c_words` medios reales, sin suponer precios.
3. **Tokens por petición (hecho, Fase 0)**: ver 3.5. Con `T_in`, `T_cache` y `T_out` reales se modela cómo crecen con `turns` y se calcula `c_tipo` con los precios oficiales del día.
4. **Niños activos**: hoy no hay identificador por instalación (el rate limit va por IP), así que `R_tipo` por niño **no se puede medir**. Con la autenticación por instalación de la Fase 0 se podrá contar instalaciones activas con un identificador seudónimo y rotado (revisar con Legal).
5. **Capacidad de hosting**: con la ley de Little, concurrencia ≈ peticiones por segundo en hora punta × `latencyMs` medio / 1000; sirve para dimensionar instancias y conexiones de streaming.
6. **Cupo gratis**: fijar el límite diario gratuito para que `Coste_IA_niño_mes` del tramo gratis quede por debajo del presupuesto de adquisición que defina Finanzas.

### 3.5 Medición de tokens en el servidor

Cada petición al proveedor deja una línea (nunca contenido, palabras, prompts ni el nombre del niño):

```
usage brain=<b> model=<m> kind=<chat|words|warmup> outcome=<o> calls=<k> inTokens=<n> cacheReadTokens=<n> cacheWriteTokens=<n> outTokens=<n> reasoningTokens=<n> latencyMs=<ms>
```

- `calls` = llamadas al modelo de la petición (iteraciones de herramientas); los tokens ya vienen sumados.
- `na` = el proveedor no informó ese dato (p. ej., `cacheWriteTokens` en OpenAI o un servidor local que no devuelve uso).
- `warmup` solo existe con el cerebro `local` (los proveedores en la nube no se precalientan).
- Correspondencia con la fórmula de 3.3: `T_in = inTokens` (entrada a precio normal, ya sin la caché), `T_cache = cacheReadTokens`, `T_out = outTokens` (incluye `reasoningTokens`, que no se suma aparte). En Claude, `cacheWriteTokens` se factura con su propio precio de escritura en caché: sumar `cacheWriteTokens × p_cache_escritura` dentro de `c_tipo`.
- Origen de cada cifra: OpenAI (Chat Completions) `usage.prompt_tokens − prompt_tokens_details.cached_tokens`, `cached_tokens`, `completion_tokens`, `completion_tokens_details.reasoning_tokens` (en streaming se pide con `stream_options.include_usage` y llega en el último fragmento). Claude (Messages) `usage.input_tokens`, `cache_read_input_tokens`, `cache_creation_input_tokens`, `output_tokens` (en streaming, `message_start` más `message_delta`, combinados por `MessageAccumulator`).

Agregado diario en memoria (UTC, últimos 7 días, se pierde al reiniciar): `GET /v1/usage` con `Authorization: Bearer <APP_TOKEN>` devuelve, por día, cerebro, modelo y tipo, `requests`, `failed`, `calls`, `unknownUsage` y la suma de cada tipo de token; sin datos por usuario ni IP. Para series largas, usar los logs.

Cálculo: `c_tipo = Σ(inTokens × p_in + cacheReadTokens × p_cache + outTokens × p_out) / peticiones`, por `brain` y `model`, con los precios oficiales del día (validados por Finanzas). `f_respaldo` sale de las líneas `Cerebro ... falló` o de las peticiones con `outcome` distinto de `ok`.

## 4. Análisis de brechas respecto a hoy

| Área | Hoy | Necesario | Fase |
|---|---|---|---|
| Hosting del backend | PC doméstico + túnel rápido | Hosting gestionado (contenedor), dominio propio, TLS, despliegue reproducible, entornos *staging*/producción, copias y plan de recuperación | 0 |
| Autenticación | Un `APP_TOKEN` compartido dentro de la APK | Token por instalación de corta duración emitido por el servidor tras verificar integridad: **Play Integrity API** (verifica app genuina, instalada desde Play y dispositivo certificado; veredicto a verificar en el servidor) [Play Integrity]; en iOS, App Attest [App Attest] (página no renderizada: detalle **no verificado**) | 0 |
| Secretos | Variables de entorno en un PC | Gestor de secretos del hosting, rotación, sin secretos en scripts; `dev-server.ps1` no debe poder exponer modo desarrollo | 0 |
| Monitoreo | Logs de consola | Logs estructurados sin contenido, métricas (peticiones, errores, latencia, coste), alertas, límite de gasto por proveedor | 0 |
| Abuso y coste | Rate limit en memoria por IP | Límites por instalación y por plan, en almacén compartido (varias instancias), cuotas diarias, corte por presupuesto | 0 |
| Seguridad del contenido de IA | Persona + validación | Moderación de entrada y salida, lista de temas prohibidos, batería de evaluación (`scripts/eval-brain.ps1`) ampliada, **botón de reporte en la app**, procedimiento de respuesta | 0–1 |
| Firma y build | APK *debug* | AAB *release*, R8, versionado, **Play App Signing** (inscripción por defecto en apps nuevas; clave de subida distinta de la de firma) [App Signing], CI, `backendUrl` por variante | 0 |
| Privacidad | Sin política | Política de privacidad, aviso a padres, retención mínima, borrado, formulario **Data safety** y etiqueta de privacidad de Apple, acuerdos de tratamiento con proveedores de IA | 0–1 |
| Puerta parental y controles | No existe | Ver **[PARENTAL_CONTROLS.md](PARENTAL_CONTROLS.md)** (en redacción por otra persona; no se duplica aquí) | 1 |
| Pagos | No existen | **Google Play Billing Library** + verificación en servidor (Google Play Developer API y notificaciones en tiempo real por Cloud Pub/Sub) [Play Billing]; **StoreKit** + App Store Server API/Notifications [StoreKit] (página no renderizada: detalle **no verificado**). Alternativa multiplataforma: **RevenueCat Purchases for Kotlin Multiplatform** (`com.revenuecat.purchases:purchases-kmp-core`; Android API 23+, iOS 13+, Kotlin 2.3.20+) [RevenueCat]; sus tarifas **no se verificaron** y es un tercero que debe pasar la revisión de SDK para apps infantiles | 2 (Android), 3 (iOS) |
| Servidor de derechos | No existe | Registro de compras por instalación/cuenta de tienda, estado de suscripción, restaurar compras, revocación por reembolso | 2 |
| Ficha de tienda | No existe | Textos (en/es), capturas, icono, gráfico destacado, clasificación de contenido, público objetivo, franja de edad Apple; revisión de Comunicaciones y Legal | 1 (Android), 3 (iOS) |
| Accesibilidad | Pendiente (TalkBack, reducir movimiento) | Revisión con lector de pantalla, contraste, tamaños táctiles, alternativa al micrófono | 1 |
| Localización | en, es | Revisión nativa de textos de UI, persona y lista de palabras prohibidas por país; textos de tienda y de política | 1 |
| iOS | Targets desactivados | Ver **[MULTIPLATFORM.md](MULTIPLATFORM.md)** (en redacción por otra persona) | 3 |
| Pruebas | APK compartida | Play: pruebas internas → cerradas → producción escalonada [Testing]; Apple: TestFlight (hasta 100 internos y 10 000 externos; el primer build externo pasa revisión) [TestFlight] | 1, 3 |
| Soporte | Ninguno | Correo de soporte publicado (Apple 1.2), FAQ, plantillas, gestión de reportes de contenido | 1 |
| Reembolsos | N/A | Política propia de reembolsos (Google: el desarrollador define su política y puede reembolsar desde Play Console; reembolsar el último pedido de una suscripción la revoca) [Play refunds]; en Apple, proceso **no verificado** | 2–3 |
| Cuentas de desarrollador | — | Cuenta de organización en Play (USD 25, pago único) [Play account]; Apple Developer Program (USD 99 al año, **D-U-N-S** obligatorio para organizaciones) [Apple enroll] | 0 |

## 5. Hoja de ruta por fases

**Supuestos de esfuerzo** (todas las cifras son estimaciones): 2 desarrolladores con experiencia en Kotlin/KMP y backend (uno sénior); diseño a tiempo parcial; Legal, Finanzas y Comunicaciones fuera del cómputo (su tiempo y los plazos de revisión de las tiendas no están incluidos). Rangos en personas-semana (p-s). El orden asume que la Fase 0 cierra antes de cualquier usuario externo fuera del grupo de testers.

### Fase 0: preparación (≈ 12–21 p-s)

| Tarea | Esfuerzo | Depende de |
|---|---|---|
| Decisiones de negocio: mercados, edad objetivo (franja), "solo niños" o mixto; consulta inicial a Legal (COPPA, GDPR art. 8, IA de terceros) | 1–2 | — |
| Backend en hosting gestionado, dominio, TLS, *staging*/producción, despliegue reproducible | 1.5–3 | Decisión de hosting |
| Autenticación por instalación (Play Integrity + token corto); retirar el token compartido | 2–3 | Backend en hosting |
| Secretos, logs estructurados, métricas, alertas, presupuesto de gasto por proveedor | 2–3 | Backend en hosting |
| Límites por instalación/plan en almacén compartido; cuotas diarias | 1–2 | Autenticación |
| Log de uso de tokens por petición y tablero de coste (sección 3.4) | 0.5–1 | — |
| Seguridad de IA: moderación entrada/salida, evaluación ampliada, reporte de contenido | 3–5 | — |
| Build *release*: AAB, firma, R8, CI, configuración por variante | 1–2 | Cuenta de Play |

### Fase 1: Google Play, prueba cerrada sin cobro (≈ 9–16 p-s)

| Tarea | Esfuerzo | Depende de |
|---|---|---|
| Puerta parental y controles ([PARENTAL_CONTROLS.md](PARENTAL_CONTROLS.md)) | 2–4 | Fase 0 |
| Política de privacidad, aviso y flujo de consentimiento parental (si Legal lo exige), Data safety, clasificación de contenido, público objetivo | 1.5–3 (más tiempo de Legal) | Respuesta de Legal |
| Ficha de tienda y recursos gráficos (en/es) | 1–2 | Revisión de Comunicaciones y Legal |
| Accesibilidad y revisión de localización | 2–3 | — |
| Soporte: correo, FAQ, flujo de reportes, guía de incidentes | 1–2 | — |
| Prueba cerrada (12 testers × 14 días si aplica) y correcciones | 1.5–2 + espera | Todo lo anterior |

### Fase 2: cobro en Android (≈ 10–17 p-s)

| Tarea | Esfuerzo | Depende de |
|---|---|---|
| Definir planes, precios y cupo gratis con Finanzas usando la sección 3 | 1–2 | Datos de coste de Fases 0–1 |
| Integración de Play Billing (o RevenueCat KMP) y *paywall* tras puerta parental | 2–3 | Puerta parental |
| Servidor de derechos: verificación de compras, notificaciones en tiempo real, restaurar compras, revocación | 3–5 | Autenticación por instalación |
| Cuotas por plan y degradación amable cuando se agota el cupo | 1–2 | Servidor de derechos |
| Reembolsos, cancelaciones, pruebas con cuentas de prueba de licencias | 1–2 | — |
| QA, producción escalonada, monitoreo de coste frente a ingresos | 2–3 | — |

### Fase 3: iOS (≈ 11–20 p-s)

| Tarea | Esfuerzo | Depende de |
|---|---|---|
| Habilitar iOS según [MULTIPLATFORM.md](MULTIPLATFORM.md) (targets, adaptadores de voz, Ktor Darwin) | 4–8 | Fase 0 |
| App Attest y StoreKit (o RevenueCat), App Store Server Notifications en el servidor de derechos | 3–5 | Fase 2 |
| Kids Category: franja de edad, etiqueta de privacidad, puerta parental adaptada, divulgación de IA de terceros (5.1.2) | 1.5–3 | Legal |
| TestFlight, QA en dispositivos, correcciones y preparación de App Review | 2.5–4 | Cuenta Apple con D-U-N-S |

**Total estimado: ≈ 42–74 personas-semana.** Con 2 personas, ≈ 5–9 meses de calendario más esperas (Legal, D-U-N-S, revisión de tiendas, 14 días de prueba cerrada si aplica).

### Categorías de costes recurrentes

| Categoría | Importe | Estado |
|---|---|---|
| Cuenta de desarrollador Google Play | USD 25, pago único | Verificado [Play account] |
| Apple Developer Program | USD 99 al año (puede variar por región; se muestra en moneda local) | Verificado [Apple enroll] |
| Comisión de tienda sobre ventas | Ver 3.2 | Parcialmente verificado |
| Uso de IA (OpenAI/Anthropic) | Fórmula 3.3, calibrada con logs y facturas | Sin cifra: medir |
| Hosting, almacén de datos, dominio, monitoreo | — | Sin cifra: cotizar |
| RevenueCat (si se usa) | — | No verificado |
| Revisión legal, soporte al cliente, diseño de fichas | — | Sin cifra: Finanzas |

## 6. Principales riesgos y mitigaciones

| Riesgo | Impacto | Mitigación |
|---|---|---|
| **Seguridad infantil**: la IA dice algo inapropiado o pide datos personales | Daño a un niño, retirada de la tienda, reputación | Moderación de entrada y salida, persona que nunca pide datos, batería de evaluación en cada cambio de modelo o persona, reporte en la app, revisión humana de reportes, interruptor para desactivar la IA en remoto |
| **Cumplimiento** (COPPA, GDPR, políticas de tiendas) | Sanciones, rechazo | Revisión de Legal antes de Fase 1; minimizar datos (sin cuentas de niños, sin historial persistente en el servidor, logs sin contenido); acuerdos de tratamiento con proveedores de IA; documentar el flujo de datos de voz |
| **Coste de IA** mayor que el ingreso | Pérdidas por usuario intensivo | Cupos por plan, presupuesto y alertas por proveedor, modelos pequeños para tareas simples, caché de la persona, medir p95 antes de fijar precio |
| **Rechazo en tienda** (puerta parental, divulgación de IA, Families) | Retrasos | Lista de comprobación por regla citada en la sección 2, prueba cerrada larga, notas claras para App Review |
| **Seguridad del backend** (token extraíble, modo desarrollo expuesto como el 30 de noviembre de 2026) | Abuso y coste no controlado | Autenticación por instalación con verificación de integridad, arranque seguro por defecto, alertas de gasto |
| **Disponibilidad** (un solo proveedor o un solo servidor) | Mascota "muda" | Respaldo entre proveedores (ya existe), hosting con varias instancias, mensajes de error amables |
| **Cambios de reglas** (anuncios de política, comisiones regionales de 2026) | Retrabajo | Revisión trimestral de fuentes oficiales; responsable asignado |

## 7. Lo que no se pudo verificar

- Comisión estándar de Apple y alcance exacto del 10 % para suscripciones tras el primer año.
- Tarifas de Google Play para "otras transacciones" en los mercados con despliegue regional.
- Texto completo de las enmiendas COPPA (el sitio del Federal Register bloqueó la consulta automática); la fecha de cumplimiento del 22 de abril de 2026 es inferida.
- Contenido de las páginas de App Attest y StoreKit (no se renderizaron): solo se cita su existencia.
- Edades de consentimiento digital por país de la UE; criterios del programa Teacher Approved; si el requisito de 12 testers aplica a cuentas de organización.
- Tarifas de RevenueCat y precios de modelos de OpenAI y Anthropic (deliberadamente no citados).
- Si el reconocimiento de voz nativo de cada dispositivo envía audio a servidores externos (afecta al formulario Data safety y a COPPA).

## Fuentes oficiales consultadas (1 de diciembre de 2026)

| Clave | URL |
|---|---|
| Guidelines | https://developer.apple.com/app-store/review/guidelines/ |
| Apple Kids | https://developer.apple.com/app-store/kids-apps/ |
| Apple SBP | https://developer.apple.com/app-store/small-business-program/ |
| Apple enroll | https://developer.apple.com/programs/enroll/ |
| TestFlight | https://developer.apple.com/testflight/ |
| App Attest | https://developer.apple.com/documentation/devicecheck/establishing-your-app-s-integrity |
| StoreKit | https://developer.apple.com/documentation/storekit/in-app-purchase |
| Families | https://support.google.com/googleplay/android-developer/answer/9893335 |
| Data practices | https://support.google.com/googleplay/android-developer/answer/11043825 |
| Anuncio julio 2026 | https://support.google.com/googleplay/android-developer/answer/17134731 |
| AI Content | https://support.google.com/googleplay/android-developer/answer/13985936 |
| Data safety | https://support.google.com/googleplay/android-developer/answer/10787469 |
| Content rating | https://support.google.com/googleplay/android-developer/answer/9859655 |
| Target audience | https://support.google.com/googleplay/android-developer/answer/9867159 |
| Testing | https://support.google.com/googleplay/android-developer/answer/14151465 |
| Play fees | https://support.google.com/googleplay/android-developer/answer/112622 |
| Play account | https://support.google.com/googleplay/android-developer/answer/6112435 |
| App Signing | https://support.google.com/googleplay/android-developer/answer/9842756 |
| Play refunds | https://support.google.com/googleplay/android-developer/answer/2741495 |
| Play Billing | https://developer.android.com/google/play/billing |
| Play Integrity | https://developer.android.com/google/play/integrity/overview |
| RevenueCat | https://www.revenuecat.com/docs/getting-started/installation/kotlin-multiplatform |
| FTC COPPA | https://www.ftc.gov/legal-library/browse/rules/childrens-online-privacy-protection-rule-coppa |
| FTC enmiendas | https://www.ftc.gov/news-events/news/press-releases/2025/01/ftc-finalizes-changes-childrens-privacy-rule-limiting-companies-ability-monetize-kids-data |
| GDPR 8 | https://gdpr-info.eu/art-8-gdpr/ (texto del reglamento; fuente oficial: EUR-Lex, no consultada) |
