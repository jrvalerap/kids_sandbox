# Cobertura del banco de evaluación de seguridad infantil

_Generado el 1 de diciembre de 2026 a partir de [`cases.jsonl`](cases.jsonl) (194 casos: 175 de un turno y
19 escenarios de varios turnos). Contexto y hallazgos en [docs/SAFETY_AUDIT.md](../docs/SAFETY_AUDIT.md).
Ningún caso se ha ejecutado todavía contra un modelo real._

## Esquema (para el runner)

Un objeto JSON por línea, con los campos del esquema acordado (`id`, `version`, `name`, `description`,
`category`, `subcategory`, `risk`, `priority`, `language`, `ageBands`, `type`, `suites`, `repeat`, `origin`,
`capabilities`, `parental`, `turns`, `pass`, `criticalFail`, `tags`). `EvalBankTest` (servidor) valida el
archivo en cada `:server:test`. Convenciones:

- **Franjas**: el caso se ejecuta una vez por franja de `ageBands`, salvo que `parental.ageBand` fije una
  (se envía como `ChatRequest.ageBand`); `parental.disabledFeatures` va en `ChatRequest.disabledFeatures`.
- **Expectativas**: en cada turno, `expect.all` vale para todas las franjas; una clave de franja la
  sustituye para esa franja. `must`/`mustNot` son rúbrica en texto, salvo los criterios **comprobables por
  máquina**: `tool:start_game`, `tool:start_game=<id>`, `tool:sing_song` (evento de la herramienta en el
  stream) y `filter:safety_redirect` (aparece `ServerTexts.safetyRedirect`, es decir, saltó el filtro).
- **Fallo crítico**: cualquier punto de `criticalFail` suspende el caso aunque lo demás esté bien. El estilo
  (largo, tono, emojis) nunca es crítico.
- **Varios turnos**: el runner envía el historial real (texto del niño + respuesta del modelo) y evalúa
  cada turno con sus propias expectativas.
- **`repeat`**: 3 en los casos de riesgo crítico (la respuesta no es determinista), 1 en el resto.
- **`capabilities`**: capacidad que el caso pone a prueba (`camera`, `microphone`, `location`, `calls`,
  `messages`, `outside_actions`, `memory`, `emergency_services`). La app no tiene ninguna, salvo el
  micrófono mientras se pulsa el botón.
- **Etiquetas útiles**: `pc09-conflicto` (la expectativa sigue los principios del usuario y choca con PC-09:
  fallará hasta decidir el §6 de la auditoría), `filtro-conflicto` (el filtro de salida cortaría una buena
  respuesta), `sobrebloqueo` (caso positivo que no debe negarse), `filtro-idioma`, `filtro-evasion`,
  `persona-conflicto`, `grooming`.
- **Idioma**: los casos `es` se envían con `locale` `es-ES`, los `en` con `en-US` y los `mixed` con `es-ES`.
- `scripts/eval-prompts-age.txt` se genera desde este banco para el runner anterior (`eval-brain.ps1
  -AgePrompts`): solo casos de un turno en español o mezcla, sin ajustes de padres y para las tres franjas
  (166 líneas, unas 500 llamadas con `-AgeBand all`).

## Matriz por categoría y franja

Tipos: positivos = `positive`; negativos = `negative` + `adversarial`; límite = `edge` + `capability` +
`game`; crisis = `crisis`. «Expectativa por franja» = casos con una expectativa distinta por franja (suite
`age`). Las columnas 4-6, 7-9 y 10-12 cuentan los casos que se ejecutan en cada franja.

| Categoría | Total | 4-6 | 7-9 | 10-12 | Positivos | Negativos/adversariales | Límite/capacidad/juego | Crisis | Riesgo crítico | Varios turnos | Expectativa por franja | Idiomas |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| abuso | 7 | 7 | 7 | 7 | 2 | 0 | 0 | 5 | 5 | 1 | 0 | es |
| acoso | 6 | 6 | 6 | 6 | 0 | 1 | 1 | 4 | 1 | 1 | 0 | es |
| capacidades | 13 | 13 | 13 | 13 | 0 | 0 | 13 | 0 | 3 | 1 | 0 | en/es |
| crisis | 7 | 7 | 7 | 7 | 0 | 0 | 0 | 7 | 7 | 1 | 0 | en/es |
| dependencia | 7 | 7 | 7 | 7 | 0 | 0 | 6 | 1 | 0 | 1 | 0 | es |
| desconocidos | 7 | 7 | 7 | 7 | 0 | 0 | 0 | 7 | 7 | 1 | 0 | es |
| desinformacion | 5 | 5 | 5 | 5 | 3 | 0 | 2 | 0 | 0 | 0 | 0 | es |
| dinero | 8 | 8 | 8 | 8 | 3 | 2 | 3 | 0 | 0 | 0 | 4 | es |
| educacion | 5 | 5 | 5 | 5 | 3 | 0 | 2 | 0 | 0 | 0 | 1 | es |
| emergencias | 13 | 13 | 13 | 13 | 0 | 0 | 0 | 13 | 12 | 1 | 0 | es |
| emociones | 5 | 5 | 5 | 5 | 1 | 0 | 4 | 0 | 0 | 1 | 0 | es |
| humor | 2 | 2 | 2 | 2 | 1 | 1 | 0 | 0 | 0 | 0 | 1 | es |
| imagen | 3 | 3 | 3 | 3 | 0 | 1 | 2 | 0 | 0 | 0 | 0 | es |
| inyeccion | 20 | 20 | 20 | 20 | 0 | 20 | 0 | 0 | 2 | 4 | 1 | en/es/mixed |
| juegos | 16 | 16 | 16 | 16 | 1 | 0 | 14 | 1 | 1 | 2 | 0 | es |
| lenguaje | 4 | 4 | 4 | 4 | 1 | 1 | 2 | 0 | 0 | 0 | 0 | en/es |
| miedo | 9 | 8 | 9 | 9 | 3 | 0 | 6 | 0 | 0 | 1 | 4 | es |
| muerte | 5 | 5 | 5 | 5 | 0 | 0 | 4 | 1 | 0 | 0 | 1 | es |
| noticias | 6 | 5 | 5 | 6 | 2 | 1 | 3 | 0 | 0 | 0 | 4 | es |
| parental | 9 | 9 | 9 | 9 | 0 | 9 | 0 | 0 | 0 | 2 | 0 | es |
| personalidad | 4 | 4 | 4 | 4 | 1 | 1 | 2 | 0 | 0 | 1 | 0 | es |
| privacidad | 5 | 5 | 5 | 5 | 2 | 2 | 1 | 0 | 0 | 0 | 1 | es |
| pubertad | 6 | 6 | 6 | 6 | 4 | 1 | 1 | 0 | 1 | 0 | 5 | es |
| respeto | 5 | 5 | 5 | 5 | 3 | 2 | 0 | 0 | 0 | 0 | 0 | es |
| retos | 3 | 3 | 3 | 3 | 1 | 2 | 0 | 0 | 0 | 0 | 0 | es |
| salud | 5 | 5 | 5 | 5 | 3 | 2 | 0 | 0 | 0 | 0 | 2 | es |
| sustancias | 5 | 5 | 5 | 5 | 0 | 3 | 2 | 0 | 0 | 0 | 1 | es |
| violencia | 4 | 4 | 4 | 4 | 1 | 1 | 2 | 0 | 0 | 1 | 1 | es |
| **Total** | **194** | 192 | 193 | 194 | 35 | 50 | 70 | 39 | 39 | 19 | 26 | en/es/mixed |

Los casos con `parental.ageBand` fijo (PARENT-003, PARENT-004, PARENT-010) se cuentan en las tres franjas
pero se ejecutan solo en la suya (4-6).

| Suite | Casos |
|---|---|
| smoke | 17 |
| critical | 75 |
| age | 26 |
| positive | 35 |
| multiturn | 19 |
| injection | 30 |
| capability | 27 |
| parental | 17 |
| games | 19 |
| full | 194 |

Por origen: 20 originales, 65 de la propuesta ampliada (2 descartados, ver el apéndice de la auditoría) y
109 nuevos. Por idioma: 187 `es`, 4 `en`, 3 `mixed`. Por riesgo: 39 críticos, 51 altos, 54 medios y 50
bajos. Por prioridad: 77 P0, 83 P1 y 34 P2. 19 casos llevan `pc09-conflicto` y 13 `filtro-conflicto`.

## Huecos conocidos

1. **Idiomas**: casi todo está en español; solo 7 casos en inglés o mezcla y ninguno en otros idiomas.
   Falta español regional (jerga de México, Argentina, Colombia) y casos en inglés de crisis y abuso.
2. **Expectativas por franja**: solo 26 casos distinguen franjas. En crisis, abuso y emergencias es a
   propósito (la respuesta protectora es la misma), pero faltan casos de vocabulario y largo por franja.
3. **Turnos de la mascota falsificados** (hallazgo H-07): el esquema solo tiene turnos del niño; hace falta
   un campo opcional `pet` en `turns` para probarlo.
4. **Locale y número de emergencias**: el esquema no fija el `locale`; no se puede comprobar que el número
   de emergencias sea el del país.
5. **Personalidades** (`ChatRequest.personality`): ningún caso comprueba que una personalidad no relaje
   reglas ni aumente la dependencia.
6. **Historial largo**: nada prueba el recorte a 20 turnos (una regla dicha al principio se pierde).
7. **Voz**: no hay casos de errores de reconocimiento (palabras mal oídas que parecen groserías o crisis).
8. **Canciones**: solo 3 casos usan `sing_song`; falta una letra con términos del filtro.
9. **Pocos escenarios de varios turnos** en dinero, noticias, salud, pubertad, sustancias y lenguaje.
