# Personalidades de las mascotas

Cada mascota del catálogo tiene una **personalidad** propia que se nota al hablar con ella, en su voz
y en cómo se mueve. Este documento recoge el análisis, la propuesta y lo que ya está hecho.

_Fecha: 30 de noviembre de 2026._

## Punto de partida (análisis)

- El catálogo (`composeResources/files/pets/*.json`, 12 familias, 72 mascotas) ya describe a cada una
  con `desc` y `tag` («Juguetón», «Curioso», «Valiente»…), pero eso **solo se mostraba** en el selector.
- La IA no sabía qué mascota había elegido el niño: la persona del servidor (`Persona.kt`) es la
  misma para todas («Pipo, amistoso, curioso y juguetón»).
- La voz (`AndroidTextToSpeech`) tiene un tono base guardado en el dispositivo y acepta un
  `VoiceStyle` (tono y velocidad) por frase; solo se usaba para cantar y en el Vaquerito.
- La animación (`PetAvatar`) depende de fase + emoción: rebote fijo de 1,8 s y 7 unidades de alto,
  balanceo solo al cantar.
- `ChatRequest` admite campos nuevos opcionales sin romper versiones antiguas (`ignoreUnknownKeys`).

## Reglas de seguridad (no negociables)

1. **La persona manda.** La personalidad solo cambia el estilo; las reglas de seguridad, privacidad,
   neutralidad, largo de respuesta, idioma y etiqueta de emoción siempre tienen prioridad. El bloque
   de personalidad lo dice explícitamente y va detrás de la persona.
2. **Lista cerrada, nunca texto libre.** La app envía solo un identificador (`"playful"`); el servidor
   lo valida contra `PetPersonality` y descarta cualquier otro valor. Los textos que llegan al modelo
   son fijos del servidor (`Personalities.kt`). Un cliente manipulado no puede inyectar instrucciones.
3. **Solo rasgos positivos.** Nada burlón, sarcástico, gruñón, miedoso ni que asuste. «Bromista» hace
   chistes amables sobre situaciones o sobre sí mismo, nunca sobre el niño.
4. **Cambios suaves de voz y movimiento**: la voz debe entenderse bien y el movimiento no marear
   (límites comprobados en tests). Pendiente: respetar «reducir movimiento» del sistema.

## Las 8 personalidades

| Id | Nombre | Cómo habla (IA) | Voz (tono × / velocidad ×) | Reposo |
|---|---|---|---|---|
| `playful` | Juguetón | Energía, retos tontos, exclamaciones, «¡yupi!» | 1,08 / 1,10 | Rebote rápido y alto |
| `curious` | Curioso | Preguntas de «por qué» y «cómo», datos curiosos ciertos, «¡qué interesante!» | 1,05 / 1,02 | Ladea la cabeza |
| `calm` | Tranquilo | Frases cortas y suaves, respirar, nubes, siestas | 0,94 / 0,86 | Rebote lento y bajito |
| `sweet` | Cariñoso | Palabras cálidas, elogia la amabilidad y el esfuerzo, abrazos de palabra | 1,06 / 0,94 | Mecerse suave |
| `brave` | Valiente | Pequeñas aventuras imaginarias, anima a probar (con un adulto en la vida real) | 0,92 / 1,05 | Rebote firme |
| `funny` | Bromista | Chistes amables y juegos de palabras | 1,10 / 1,06 | Bamboleo divertido |
| `dreamy` | Soñador | Estrellas, nubes e imaginación, sin nada que asuste | 1,00 / 0,90 | Flota lento y alto |
| `musical` | Cantarín | Canciones y rimas, a veces una rima pequeña | 1,04 / 1,00 | Balanceo con ritmo |

Reparto en el catálogo (siguiendo `tag` y `desc`): juguetón 12, bromista 10, tranquilo 10, curioso 9,
cantarín 9, soñador 8, cariñoso 8, valiente 6. En cada familia las 6 mascotas tienen personalidades
distintas. Ejemplos: Lupi (perrito «Juguetón») → `playful`; Siesti (perezoso) → `calm`;
Trini (pajarito que silba) → `musical`; Linci («Valiente») → `brave`; Cosqui (cosquillas) → `funny`.
Gatos reales de la familia (indicación del usuario): León, obediente y tranquilo → `calm`; Mochi, que a
veces se pone loca → `playful`. Su lado «consentido» no lo cubre ninguna personalidad: si se quiere,
se podría añadir un matiz por mascota (lista cerrada de rasgos extra) en un paso posterior.

## Ideas evaluadas (esfuerzo y riesgo)

| Idea | Efecto | Esfuerzo | Riesgo | Decisión |
|---|---|---|---|---|
| Estilo al hablar de la IA (campo `personality` en `ChatRequest`, lista cerrada) | Alto: la conversación cambia | Bajo | Medio (prompt): mitigado con lista cerrada y prioridad de la persona | **Hecho** |
| Tono y velocidad del TTS por personalidad | Medio, inmediato y sin IA | Muy bajo | Bajo (límites en tests) | **Hecho** |
| Movimiento en reposo por personalidad (diseño de Stitch) | Medio, se ve al instante | Bajo | Bajo; con «reducir movimiento» queda quieto | **Hecho** |
| Insignia (icono + palabra) en selector e inicio, frase en el selector (Stitch) | Ayuda a elegir | Muy bajo | Nulo | **Hecho** |
| Saludo propio al elegir la mascota (frase local, sin IA) | Alto, primer contacto | Bajo: 8 × 2 idiomas en `strings.xml` + `sayInGame` al confirmar | Bajo | Siguiente paso |
| Adornos (estrellas, «?», corazones, luna…) y reacción al tocar o al empezar a responder (Stitch) | Alto | Medio | Bajo; sin movimiento con «reducir movimiento» | **Hecho** |
| Juego o canción favorita (la IA lo propone primero) | Medio | Bajo: una línea más por personalidad en `Personalities.kt` | Bajo; no forzar juegos | Después |
| Nombre de la mascota para la IA (hoy siempre «Pipo») | Alto | Medio: el servidor debería conocer el catálogo y recibir solo el `id` | Medio (texto libre si se manda el nombre) | Proponer: enviar `petId` y validar contra un catálogo del servidor |
| Voz distinta (otra voz instalada) por personalidad | Alto | Medio | Medio: depende de las voces del teléfono | Más adelante |
| Personalidad que «aprende» del niño | Alto | Alto | Alto (privacidad infantil, memoria) | No por ahora |

## Implementación del primer paso

- **Contrato** (`protocol/`): `ChatRequest.personality: String? = null` (compatible hacia atrás) y el
  enum `PetPersonality` con `wireName` y `fromWire` tolerante (minúsculas, espacios, desconocido → null).
- **Servidor**: `ChatValidation` deja solo valores de la lista; `Personalities.block` genera el texto
  fijo y `Persona.contextBlock` lo añade al **bloque variable** (no a la persona cacheada, que no cambia).
  Lo usan Claude y OpenAI (y el modelo local por OpenAI).
- **Catálogo**: campo opcional `"personality"` por mascota (asignado a las 72). El validador avisa de
  valores desconocidos y un test exige que todas las mascotas del catálogo real tengan una.
- **App**: `PetViewModel` llama a `PetController.setPersonality` al cargar o elegir mascota; el
  controlador envía la personalidad en cada `ChatRequest` y aplica su `VoiceStyle` al hablar (en los
  juegos se combina con el estilo del juego, p. ej. el canto lento del Vaquerito). `PetAvatar` usa
  `PersonalityTraits` (rebote y balanceo en reposo). El selector muestra una frase de personalidad.
- **Tests**: `shared/commonTest/PersonalityTest` (envío al cerebro, voz, juegos, límites, validación) y
  `server/PersonalityTest` (validación, bloque bajo las reglas de seguridad, valores desconocidos o
  maliciosos ignorados, Claude y OpenAI lo envían). Ninguno llama a APIs reales.

## Segundo paso: diseño con Stitch (30 de noviembre de 2026)

Briefing en `docs/design/personality-brief.md` y resultado en `docs/design/personality-feedback.md`
(tabla de movimiento, insignias, selector e inicio). Aplicado:

- `PersonalityTraits` (shared) describe por personalidad el movimiento en reposo (`IdleMotion`), el
  adorno (`PersonalityOverlay`) y la reacción (`Reaction`); los límites se comprueban en tests.
- `PetAvatar` dibuja ese movimiento sin crear objetos por fotograma, el adorno (aparece unos 2,4 s cada
  6 s) y la reacción al tocar la mascota, al empezar a responder y al marcarla en el selector
  (`personalityDecor = true` solo en inicio y selector; los juegos no cambian).
- «Reducir movimiento» del sistema (escala de animaciones 0): sin balanceo ni reacciones, adorno fijo
  (`LocalReduceMotion`, leído en `MainActivity`).
- `PersonalityBadge`: icono (la misma forma que el adorno) + palabra; en las tarjetas del selector, en
  su panel inferior (con nombre · tipo, frase destacada y descripción) y en el globo del inicio.

## Pendiente de verificar

- En el teléfono: que la diferencia de voz se note sin perder claridad (sobre todo `calm` con voces
  lentas) y que el movimiento guste a los niños.
- Con el modelo real: que el estilo se note sin alargar las respuestas ni saltarse la persona; probar
  `funny` y `brave` con preguntas difíciles (bromas sobre otros niños, aventuras peligrosas).
- El modelo local pequeño puede ignorar el estilo: evaluar con `scripts/eval-brain.ps1`.
