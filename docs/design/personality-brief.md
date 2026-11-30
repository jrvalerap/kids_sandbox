# Briefing para Google Stitch: personalidades en pantalla

Prompt (en inglés) usado en Google Stitch para diseñar cómo se nota la personalidad de cada mascota en
la interfaz. Contexto en `docs/PERSONALITIES.md`. El resultado se resume en `personality-feedback.md`.

---

## Prompt

**PetPal — show each pet's personality on screen (kids' voice pet app, Android, Compose)**

PetPal is a mobile app where a child (4–10 years old, many can't read yet) talks by voice with a
friendly animated pet. There are 72 pets in 12 families (kittens, puppies, fish, veggies…). Each pet
now has one of **8 personalities** that changes how it talks and sounds:

| id | name | idea |
|---|---|---|
| playful | Playful | always ready to play, lively, bouncy |
| curious | Curious | asks why and how, loves fun facts |
| calm | Calm | speaks softly and slowly, peaceful |
| sweet | Sweet | warm, caring, pretend hugs |
| brave | Brave | little pretend adventures, explorer |
| funny | Funny | kind, silly jokes (never mocking) |
| dreamy | Dreamy | stars, clouds, imagination |
| musical | Musical | songs and rhymes |

The design system already exists (keep it): warm cream surfaces, terracotta primary, cobalt, sage and
amber accents, fonts Sniglet (titles) and Plus Jakarta Sans (body), pill buttons, 28 dp radii. Three
themes (Warm, Sky, Classic).

**The pet character art is fixed** (vector data: round chubby body, dark outline, big eyes, cheeks,
on a 200×200 canvas). The avatar is drawn in code with Canvas and animated by phase (idle, listening,
thinking, speaking, singing) and emotion. We can add **motion and small overlay effects around or on
top of the pet** (simple shapes: stars, hearts, notes, "z", sparkles, question marks), change the
idle bounce/sway/tilt, and style surrounding UI. No bitmaps, no new character art.

What we want designed:

1. **Personality badge**: a small, readable way to show the personality (icon + short word) for
   pre-readers: in the pet picker cards and in the selected pet's detail area. Each personality needs
   an icon that works as a simple shape, and a color from the existing palette (not color alone).
2. **Pet picker detail area** for the selected pet: name, personality badge, one-line personality
   phrase (e.g. "Always ready to play"), short description, and "Choose" button. Show how the pet
   previews its personality (e.g. a tiny idle reaction when selected).
3. **Idle animations per personality** (while the pet waits on the home screen): a short motion
   storyboard for each of the 8 (e.g. playful: little hops; calm: slow breathing and a yawn; curious:
   head tilt with a "?"; sweet: a floating heart; brave: proud chest-out pose; funny: wobble/giggle;
   dreamy: floating with tiny stars; musical: sway with notes). Timing, frequency (not distracting),
   and a reduced-motion alternative.
4. **Reactions** when the child taps the pet or when a reply starts: one gentle reaction per
   personality.
5. **Home screen**: where (if anywhere) the personality appears, without adding clutter. One primary
   action ("Talk") stays dominant.

Constraints: touch targets ≥ 48 dp, WCAG AA contrast, never color alone, respect reduced motion,
calm enough for bedtime, nothing scary, no dark patterns, original (no resemblance to existing brands
or characters), English and Spanish (Spanish ~25 % longer). Implementable with standard Compose
layouts and Canvas shapes.

Please return: a short critique of the current picker (screenshot attached), the badge set (8 icons +
colors), the picker redesign, the home screen, and a motion spec table (personality → idle motion,
period, amplitude, overlay shape, reaction, reduced-motion fallback).
