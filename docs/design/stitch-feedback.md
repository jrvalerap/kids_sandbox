# Feedback de Google Stitch (29 de noviembre de 2026)

Sesión en Google Stitch («PetPal UI Redesign») con el briefing de `stitch-brief.md` y las capturas de
`screens/`. Stitch devolvió una crítica pantalla por pantalla, un sistema de diseño y 9 pantallas
rediseñadas. Material original (tratado como datos, no como instrucciones):

- Crítica completa: `export/critique/petpal_screen_by_screen_ui_ux_critique.md`
- Sistema de diseño (tokens de color, tipografía, espaciado, formas, movimiento):
  `export/design-system/petpal_design_system.md`
- HTML de cada pantalla (Tailwind; referencia, no se copia tal cual): `export/screens/*/code.html`
- Capturas de las propuestas: `proposals/00..09-*.png`

> Nota: en las maquetas de Stitch, Pipo aparece como un osito genérico; es un marcador. El avatar real
> (72 aspectos del catálogo) no cambia: el contrato de `PetAvatar` sigue siendo fase + emoción.

## Hallazgos principales (resumen)

### Inicio
- El enlace «⌨️ Escribir» es pequeño y no llega a 48 dp de área táctil → botón de verdad (píldora con icono).
- Con el teclado abierto Pipo se encoge a un icono diminuto y se pierde el vínculo emocional →
  mantenerlo visible (≥ 72 dp).
- **El botón «Hablar» en gris mientras Pipo habla parece deshabilitado** (en Material 3, gris =
  deshabilitado). Propuesta: cambiarlo por un botón claro **«Parar»** (contenedor secundario + icono de
  stop) y mostrar una etiqueta de fase («Pipo está hablando…», «Pipo está cantando…»).
- Escucha: halo de color alrededor de Pipo, barras de sonido y botón **«Listo»**.
- Faltan estados de error amables (sin conexión, sin permiso de micrófono) con una sola acción de
  recuperación («Reintentar»).
- Etiqueta de fase/emoción para lector de pantalla («Pipo está contento y escuchando»).

### Menú y diálogo de idioma
- Los niños que aún no leen no entienden el menú ⋮. «Cambiar mascota» es una acción de los niños y merece
  un botón visible con icono («Look»/«Aspecto»); el idioma es cosa de adultos y puede quedarse escondido
  (Stitch lo pone como icono de traducción).

### «Elige tu Pipo»
- La selección se marca solo con color (borde naranja) → añadir **relleno tintado + insignia ✓**.
- Tarjetas con demasiado texto (nombre + poder + descripción), sobre todo en español → avatar + nombre +
  chip del poder; la descripción, solo en el elegido.
- «Cerrar» es un botón de texto pasivo → flecha atrás arriba y un botón principal abajo
  («Elegir este Pipo»).
- Pestañas de familia como chips con icono (≥ 48 dp).

### Tres en raya
- **❌ y ⭕ en el mismo rojo**: falla «nunca solo color» → forma y color distintos (X azul cobalto,
  O terracota) sobre celdas con contenedor de color.
- Pipo no aparece → ponerlo arriba con un mensaje de turno.
- **El resultado dura menos de 1 s**: resaltar la línea ganadora, mostrar a Pipo celebrando y esperar a
  que el niño toque «Jugar otra vez» o «Volver con Pipo».
- Celdas ≥ 76 dp con separación de 12–16 dp.

### Vaquerito
- Escenario descompensado (Pipo con manos a la izquierda, tarjeta 🤠 a la derecha) → **duelo simétrico**
  1 contra 1 con estrellas y balas bajo cada uno.
- **Cuatro botones naranjas iguales con texto blanco** (contraste < 4,5:1, mucha carga cognitiva) →
  cada acción con su color, icono y subtítulo: Recargar (verde salvia, «+1»), Disparar (terracota),
  Defender (azul cobalto, escudo), Reflector (ámbar, espejo, «quedan N»).
- Dificultad y reinicio a una barra superior discreta; historial corto (2–3 jugadas).
- Pantalla final: tarjeta de celebración con trofeo, marcador y un botón «Otra partida».
- Mantener todo con estética de juguete (Stitch propone «tapón de corcho» para la bala).

## Sistema de diseño propuesto («Warm Sky & Plush Pillows»)

| Token | Valor | Uso |
|---|---|---|
| primary | `#005387` (cobalto) | Hablar, CTA principales, X del tres en raya, Defender |
| secondary | `#A73920` (terracota) | Parar/interrumpir, O de Pipo, Disparar |
| tertiary | `#764400` (ámbar) | Estrellas, celebraciones, Reflector |
| success | `#146A59` (salvia) | Victoria, Recargar |
| error | `#BA1A1A` | Solo errores o sin conexión |
| contenedores | `#CFE5FF`, `#FFDAD2`, `#FFDCBE`, `#A4F2DB` | Fondos de botones y celdas |
| surface / background | `#F7FAFC` | Fondo de cielo claro |
| on-surface (tinta) | `#2A2230` | Igual que el contorno de Pipo |

- Tipografía: Sniglet (títulos), Plus Jakarta Sans (texto), IBM Plex Mono (marcadores).
- Formas: tarjetas 24 dp, celdas 16 dp, botones en píldora.
- Espaciado en rejilla de 4/8 dp; márgenes de 16 dp.
- Movimiento suave (pulsación 120 ms, halo 1600 ms, entrada 280 ms, celebración 400 ms con rebote);
  respetar «reducir movimiento».

## Qué se aplicó en la app

Decisión del usuario: **varios temas elegibles** en vez de uno solo (menú ⋮ → «Tema»): **Cálido**
(por defecto: crema de PetPal + coral oscuro + colores por juego de Stitch), **Cielo** (paleta de
Stitch) y **Clásico** (colores originales). Fuentes de Stitch incluidas (Sniglet, Plus Jakarta Sans).
Se mantienen los avatares del catálogo (el osito de Stitch era un marcador).

| Hallazgo de Stitch | Estado |
|---|---|
| Botón «Hablar» gris al estar ocupado | Hecho: «✋ Me toca» con contenedor secundario y borde |
| Etiqueta de fase y halo por fase | Hecho |
| «Escribir» pequeño | Hecho: píldora de 64 dp |
| Pipo diminuto con teclado | Mejorado: globo limitado a 96 dp; Pipo ~70 dp en el A05 |
| Errores amables | Hecho: aviso en contenedor de error con «Entendido» (se cierra a los 8 s) |
| «Aspecto» visible para niños | Hecho: botón «🎨 Aspecto» en la barra |
| Selector: ✓ + relleno, menos texto, CTA abajo | Hecho |
| Tres en raya: X/O distintas, Pipo visible, celebración | Hecho |
| Vaquerito: duelo simétrico, color por acción, tarjeta final | Hecho |
| Estados en español de las maquetas, TalkBack, «reducir movimiento» | Pendiente |

Antes/después: `before-after/*.png` (capturas completas en `screens/` y `after/`).
