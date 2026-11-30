# Catálogo de aspectos de Pipo

Pipo puede tener muchos **aspectos** (skins), agrupados en **familias** de 6. Cada aspecto se define
con datos, sin código: formas vectoriales (paths SVG), colores y textos en español e inglés. El
mismo catálogo lo usan la app (se dibuja en Compose) y el tablero de diseño.

Ubicación: `composeApp/src/commonMain/composeResources/files/pets/`

- `index.json`: lista ordenada de familias.
- `<familia>.json`: una familia con exactamente 6 aspectos.

## Reglas de originalidad (obligatorias)

- **Todo es original.** Nada que se parezca a personajes existentes de juegos, series, películas,
  cómics o marcas (Pokémon, Digimon, Marvel, DC, Disney, Pixar, Nintendo, Sanrio, Paw Patrol, Bluey,
  Snoopy, Barney, Minions, Pac-Man, Kirby, etc.). Ni sus siluetas, combinaciones de rasgos, colores
  característicos, emblemas, letras en el pecho, nombres ni accesorios icónicos.
- Criterio práctico: si un niño lo ve y dice el nombre de otro personaje, se rediseña.
- Nombres inventados, cortos y fáciles de decir para niños, válidos en español e inglés.
- Contenido apto para niños: nada que dé miedo de verdad, armas, sangre ni estereotipos.

## Sistema de coordenadas y capas

Lienzo de **200 × 200** (viewBox `0 0 200 200`). La sombra del suelo se dibuja aparte en y≈186, así
que los pies deben apoyar entre y=165 y y=180. El personaje debe caber entre x=8..192 y y=4..182.

Capas, de atrás hacia delante (todas opcionales salvo `body`; usa `"M0 0 Z"` o quita la clave si no
se usa):

| Capa | Relleno | Contorno | Uso típico |
|---|---|---|---|
| `back` | `accent` | sí | Orejas, aletas, capa de héroe, cola, antenas (detrás del cuerpo) |
| `feet` | `shade` | sí | Patitas |
| `body` | `body` | sí | Silueta principal |
| `shade` | `shade` | no | Sombra lateral (dos tonos) |
| `belly` | `belly` | no | Barriga o panel claro |
| `shine` | blanco 60 % | no | Brillo |
| `extra` | `accent2` | sí (más fino) | Detalles: corona, manchas, estrellas, botones, hojas |
| `mask` | `mask` | sí (fino) | Antifaz u objetos alrededor de los ojos (se dibuja bajo los ojos) |
| `front` | `accent2` | sí (fino) | Detalles delante de la cara que NO tapen ojos ni boca (p. ej. gorra) |

Contorno: color `#2A2230`, grosor 5 (3,5 en capas finas) si `"outline": true`.

### Zona de la cara (no tapar)

La app dibuja la cara encima de todo salvo `front`. Coordenadas base (antes de `faceDy`):

- Ojos centrados en (80, 108) y (120, 108), radio hasta 15 (sorpresa).
- Boca centrada en (100, 136), hasta y=158 al cantar.
- Mejillas en (64, 126) y (136, 126).
- `faceDy` (−20..+30) desplaza toda la cara en vertical para ajustarla a la silueta.

El `body` debe cubrir la zona x=52..148, y=(88+faceDy)..(160+faceDy) para que la cara quede sobre
el cuerpo. Los colores `body` y `belly` deben contrastar con los ojos oscuros (`#2A2230`).

## Formato de los paths

- Solo comandos absolutos o relativos estándar de SVG: `M L H V C Q A Z` (y minúsculas).
- Números con punto decimal, sin notación científica.
- Cada subpath cerrado con `Z` cuando es una forma rellena.

## Formato JSON

```json
{
  "id": "creatures",
  "name": {"es": "Criaturas", "en": "Creatures"},
  "pets": [
    {
      "id": "gelo",
      "name": {"es": "Gelo", "en": "Gelo"},
      "desc": {"es": "Gelatina que se estira…", "en": "A stretchy jelly…"},
      "tag": {"es": "Gelatina", "en": "Jelly"},
      "outline": true,
      "faceDy": 4,
      "colors": {"body": "#93DB5C", "shade": "#6FBC3B", "belly": "#D9F5BF", "accent": "#6FBC3B",
                 "accent2": "#FFE066", "cheek": "#FF8FA3", "mask": "#2A2230"},
      "layers": {"body": "M36 150 C…Z", "shine": "…", "extra": "…"}
    }
  ]
}
```

`id`: minúsculas, `[a-z0-9_]`, único en todo el catálogo. Colores en `#RRGGBB`.
