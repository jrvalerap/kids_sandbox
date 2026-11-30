# Minijuegos visuales: maquetas de Stitch

30 de noviembre de 2026. Diseño «PetPal UI Redesign» en Google Stitch (vía Claude in Chrome), con el
briefing de [../minigames-brief.md](../minigames-brief.md). La exportación HTML no se usó (descarga
archivos); se guardaron capturas de las tres pantallas:

- `01-balloons-playing.png`: «Pop the Balloons — Playing».
- `02-math-balloons-playing.png`: «Math Balloons — Playing».
- `03-catch-critters-playing.png`: «Catch the Critters — Playing».

Las maquetas son referencia, no se copian tal cual (Pipo aparece como marcador: el avatar real es el
aspecto elegido).

## Crítica de Stitch (resumen)

Para niños de 4–8 años: objetivos ≥ 72 dp, cambiar las marcas rojas de error por un globo que se
apaga con suavidad, y acompañar los números con puntitos para contar quita barreras de lectura y la
ansiedad de equivocarse.

## Qué se aplicó (`composeApp/.../ui/games/arcade/`)

| Maqueta | En la app |
|---|---|
| Chip de puntos con meta «★ 9/15» | `HudChip` / `scoreChip(score, goal)`; la meta ya no va en el título |
| Ronda «2/5» en el chip (sumas) | `HudChip(star = false)` en azul cielo |
| Barra de tiempo fina justo bajo la barra superior | `TimeBar` sube por encima de la tarjeta de la mascota |
| Bocadillo en píldora junto a la mascota | Texto con fondo `PetColors.sky` (cazar: `successContainer`) |
| Campo de cielo claro con borde | `PetColors.sky` en globos y sumas |
| Globos de respuesta pastel con contorno de color y número oscuro | `drawBalloon(outline = …)`; número en tinta (mejor contraste) |
| Globo ya probado: gris, contorno a trazos, sin ✗ | `dashed = true` + colores `disabled` |
| Números de la suma del color de sus puntitos | `Addend` colorea número y puntitos |
| Rejilla de baldosas en campo verde; agujero = píldora oscura; baldosa iluminada con bichito | `Hole`: baldosa clara, borde `success` si hay alguien, píldora oscura delante |

No aplicado: los globos colocados en rejilla fija de la maqueta (en el juego suben de forma continua).
