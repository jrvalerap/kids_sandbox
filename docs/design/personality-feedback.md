# Feedback de Google Stitch: personalidades en pantalla (30 de noviembre de 2026)

Sesión en Google Stitch, en el diseño «PetPal UI Redesign» (mismo sistema de diseño que el resto de
la app), con el briefing de `personality-brief.md`. Stitch devolvió cuatro pantallas; las capturas
están en `personality/` y se tratan como referencia (datos), no se copian tal cual.

| Captura | Contenido |
|---|---|
| `personality/stitch-badges.png` | 8 insignias: icono + palabra sobre un color de la paleta (nunca solo color). |
| `personality/stitch-picker.png` | Selector: tarjetas con nombre + insignia; panel inferior con nombre, insignia, frase destacada («Always ready to play!»), descripción y botón «Elegir». |
| `personality/stitch-home.png` | Inicio: insignia discreta en el globo; adornos pequeños junto a la mascota; «Hablar» sigue siendo la acción principal. |
| `personality/stitch-motion-spec.png` | Tabla de movimiento por personalidad (abajo), apta para la hora de dormir, con alternativa para «reducir movimiento». |

## Tabla de movimiento propuesta (y aplicada)

| Personalidad | En reposo | Ciclo y amplitud | Adorno | Al tocar | Reducir movimiento |
|---|---|---|---|---|---|
| Juego (playful) | Saltitos suaves | 2,4 s · ±4 dp | Estrellitas | Saltito rápido | Estrellitas fijas |
| Curiosidad (curious) | Ladea la cabeza | 3,2 s · ±3° | «?» | Ladeo de 6° y el «?» crece | «?» fijo |
| Calma (calm) | Respira despacio | 4,8 s · ×1,02 | Nube suave | Halo cálido que se apaga | Nube fija |
| Cariño (sweet) | Se mece de lado | 3,6 s · ±3 dp | Corazones | Dos corazones suben | Corazones fijos |
| Aventura (brave) | Sube y baja firme | 3,0 s · ±3 dp | Estrella de brújula | Saca pecho (×1,05) | Estrella fija |
| Risas (funny) | Bamboleo | 2,8 s · ±4° | Confeti | Doble meneo | Confeti fijo |
| Sueños (dreamy) | Flota lento | 5,0 s · ±5 dp | Luna, estrella y «z» | La luna brilla | Luna fija |
| Música (musical) | Vaivén con ritmo | 2,6 s · ±3° | Notas | Notas que suben y vaivén | Notas fijas |

## Decisiones al aplicarlo

- Las palabras de las insignias en español son **sustantivos neutros en género** (Juego, Curiosidad,
  Calma, Cariño, Aventura, Risas, Sueños, Música); Stitch proponía adjetivos («Juguetón») que no
  concuerdan con mascotas femeninas.
- El icono de la insignia es **la misma forma** que el adorno junto a la mascota (se reconoce sin leer).
- El adorno aparece unos 2,4 s cada 6 s (no está fijo todo el rato, para no distraer) y solo en reposo
  o escuchando; al pensar, hablar y cantar siguen los indicadores de siempre.
- En los juegos la mascota mantiene su movimiento de reposo, pero sin adornos ni reacciones.
- No se aplicaron los botones extra del inicio de la maqueta («Tic-Tac-Toe», «Sing a song»): no forman
  parte de esta tarea.
