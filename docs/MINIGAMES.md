# Minijuegos visuales: evaluación y recomendación

_30 de noviembre de 2026._ Origen: una tester pidió juegos «más visuales» (globos que se explotan,
cazar animalitos según la mascota, sumas con las respuestas en globos o gotas y un efecto al acertar).

## Cómo se evaluó

- **Prototipos en Stitch: pendiente.** Google Stitch pidió iniciar sesión con una cuenta de Google
  (`accounts.google.com`) y la sesión de trabajo no tenía la sesión iniciada. El briefing quedó listo en
  [design/minigames-brief.md](design/minigames-brief.md) para pegarlo en Stitch cuando alguien inicie sesión.
- Mientras tanto, la evaluación se basó en el sistema de diseño que Stitch ya devolvió
  (`design/export/design-system/`, `design/stitch-feedback.md`): objetivos ≥ 48 dp (aquí ≥ 72 dp),
  colores de `PetColors`, nunca solo color (siempre forma o texto), Pipo siempre visible arriba con su
  bocadillo, y animaciones que no recomponen en cada fotograma (lección del rendimiento en el A05).

## Las tres ideas

| | Globos | Cazar según la mascota | Mates en globos |
|---|---|---|---|
| Mecánica | Globos suben; tocar = explotar. 45 s. | Agujeros 3×3; un bichito se asoma y se esconde; tocarlo = atraparlo. 40 s. | Abajo, una suma pequeña (con puntitos para contar); 3 globos con respuestas. 5 rondas. |
| Edad | 3+ (no hace falta leer) | 3+ | 5+ (sumas hasta 10) |
| Valor | Diversión inmediata, motricidad | Personalización: «mi gato caza ratoncitos» | Aprendizaje, lo que más piden los padres |
| Riesgo | Pocos | Tono: «cazar» debe ser amable (el bichito se va con un corazón, nada de daño) | Frustración al fallar → reacción amable, se puede reintentar, sin restar puntos |
| Esfuerzo (sobre la base común) | **M** (crea la base) | **S–M** (agujeros + presas por familia) | **S** (reutiliza globos y confeti) |

## Mecánica común reutilizable

Las tres comparten la misma forma: **objetos que aparecen en un campo, se mueven o se esconden, y se
tocan**, con **puntuación**, **partida corta** (tiempo o rondas) y **efectos** al acertar. Por eso:

- `shared/games/arcade/` (lógica pura, testeable, sin Compose):
  - `ArcadeTarget` + `hitTest`: objetos con posición normalizada (0..1) y radio; el toque elige el más
    cercano dentro de un margen generoso (los dedos de un niño no son precisos).
  - `BalloonPop` (globos), `CritterHunt` (cazar) y `MathBalloons` (sumas): funciones puras
    `step(state, dtMs)` / `tap(state, x, y)` con `Random` inyectado → los tests son deterministas.
  - `Prey.forFamily(familyId)`: qué se caza con cada familia del catálogo.
- `composeApp/.../ui/games/arcade/`:
  - `ArcadeHud`: salir, Pipo con su bocadillo y su emoción, puntos y barra de tiempo.
  - `BalloonShape` (globo dibujado en Canvas) y `ConfettiBurst` (confeti y estrellas, sin bitmaps).
  - `ArcadeResult`: «Jugar otra vez» / «Volver con Pipo» (como en tres en raya).
  - Bucle de juego con `withFrameMillis` y estado leído **solo dentro del Canvas** (no recompone por frame).
- Aviso a la IA: `[app_event] game=<id> outcome=<user_won|draw|abandoned> score=<n>` (el `score` es
  opcional y nuevo; el servidor acepta el formato antiguo y el nuevo).
- La mascota participa: frases cortas localizadas por `sayInGame` (al empezar, cada pocas jugadas buenas,
  al fallar de forma amable y al terminar) y emoción en el avatar (contenta, sorprendida, emocionada).

## Presas por familia (cazar)

| Familia | Presa | Por qué |
|---|---|---|
| Gatitos | 🐭 ratoncitos y 🐟 pececitos | La idea de la tester |
| Perritos | 🦴 huesitos y 🎾 pelotas | Juguetes de perro, nada vivo |
| Aves | 🐛 gusanitos | Clásico de pájaros |
| Peces | 🦀 cangrejitos | Se esconden en la arena |
| Selva | 🍌 plátanos | Monos y compañía |
| Monstruitos | 🧦 calcetines perdidos | Gracioso, nada que dé miedo |
| Verduras | 🐞 mariquitas | Huerto |
| Huevitos | 🐣 pollitos | Nacen del huevo |
| Superhéroes | ⭐ estrellas | Rescatar estrellas |
| Resto (por defecto) | 🦋 mariposas | Amable para cualquier mascota |

Los bichitos «atrapados» salen con un corazón y vuelven a su casa: jugar a pillar, no hacer daño.

## Recomendación y orden

1. **Globos** primero: crea toda la base (campo, toques, puntos, tiempo, confeti, HUD, aviso a la IA).
2. **Mates en globos**: reutiliza globos y confeti; solo añade la ronda de suma y la reacción amable.
3. **Cazar según la mascota**: reutiliza HUD, puntos, tiempo y efectos; añade agujeros y presas.

Siguientes ideas con la misma base: contar objetos, globos de colores («toca los rojos») y
dificultad que se adapta sola a cada niño (hoy el niño elige el nivel).

## Niveles de dificultad

Antes de cada partida, la mascota pregunta «¿Qué nivel quieres?» y hay tres botones grandes con
estrellas (⭐ Fácil, ⭐⭐ Normal, ⭐⭐⭐ Difícil). «Jugar otra vez» repite el nivel; «Cambiar nivel» vuelve
a elegir. El nivel viaja a la IA (` level=easy|normal|hard`) para que Pipo lo comente y proponga
subir de nivel si ganó con facilidad. Reglas en `shared/.../games/arcade` (`*Rules.forLevel`):

| Juego | Fácil (el ritmo original) | Normal | Difícil |
|---|---|---|---|
| Globos (45 s) | meta 15, globos grandes y lentos | meta 22, más rápidos y algo más pequeños | meta 30, muy rápidos y pequeños, hasta 9 a la vez |
| Mates | 5 sumas hasta 10, 3 globos, puntitos | 6 rondas, sumas hasta 15 y restas (~35 %), 4 globos | 8 rondas, sumas y restas hasta 20 (~50 %), 4 globos, sin puntitos |
| Bichitos (40 s) | meta 12, 3×3, asoman 1,7 s | meta 18, asoman 1,3 s, hasta 3 a la vez, **cactus** 🌵 (18 %) | meta 22, 4×3 agujeros, asoman 1 s, cactus (28 %) |

El cactus es la trampa: tocarlo «pincha» (sonido suave, «¡Ay, el cactus pincha!») y resta un
punto, nunca por debajo de 0. Las trampas no cuentan para el máximo a la vez: siempre hay algo
bueno que atrapar. En las restas, los puntitos del número que se quita van huecos.

## Pruebas pendientes en el teléfono

Con el backend de `main` en el PC (`adb reverse tcp:8080 tcp:8080`, «Servidor» = `http://localhost:8080`):

1. **Globos**: decir «juguemos a explotar globos». Se abre el juego; los globos suben, al tocarlos explotan con sonido y la puntuación salta; la mascota anima cada 5 globos y dice «¡Ya casi!» en los últimos segundos. A los 45 s aparece la tarjeta final. «Volver con…» → Pipo comenta los puntos (meta 15: con menos, «buen intento», nunca «perdiste»).
2. **Sumas**: «quiero jugar a las sumas». Pipo lee cada suma; los globos con números se balancean. Acertar: el globo explota, confeti y estrellas, «¡Correcto!», siguiente ronda. Fallar: el globo se tambalea y se apaga, mensaje amable, se puede seguir probando. Tras 5 rondas, tarjeta final con los aciertos a la primera.
3. **Atrapa bichitos**: «juguemos a cazar bichitos». Con un gatito salen 🐭/🐟; con una mascota de Clásicos, 🦋. Al tocarlo sale un ❤️. 40 s; meta 12.
4. **Salir** a mitad de cualquiera: Pipo recibe `abandoned` y no reabre el juego.
5. **Fluidez en el A05**: sin tirones con 7 globos en pantalla ni durante el confeti; los emojis se ven completos dentro de los agujeros.
6. Repetir 1–3 con el idioma en inglés.
7. **Niveles**: al abrir cada juego aparece «¿Qué nivel quieres?» con tres botones. Normal y Difícil se notan más difíciles (globos más rápidos y pequeños, metas 22/30; restas en mates; cactus y, en difícil, 4 filas de agujeros en bichitos). Tocar el cactus resta un punto con frase amable. En la tarjeta final, «Cambiar nivel» vuelve a la elección y «Jugar otra vez» repite el nivel. Al volver, Pipo menciona el nivel.
8. **Últimos segundos**: si vas lejos de la meta (por ejemplo 0/15), Pipo dice «¡Rápido, se acaba el tiempo!»; «¡Ya casi!» solo cuando llevas al menos el 60 % de la meta. El título «Explotar globos» se ve completo (puede ocupar dos líneas).
