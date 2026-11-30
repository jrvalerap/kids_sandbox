# Briefing para Google Stitch: minijuegos visuales

Prompt (en inglés) para prototipar los minijuegos de [../MINIGAMES.md](../MINIGAMES.md). Al usarlo,
adjunta también `proposals/00-design-system-overview.png` y `proposals/07-tictactoe-win.png` como
referencia del estilo ya aprobado. Guarda las capturas resultantes en `proposals/1x-*.png`.

---

Kids mini-games for PetPal, an Android voice pet app (children 4-10, many can't read). Design 3 portrait
phone screens (360x800 dp), Material 3, warm palette (cream background, orange primary, terracotta
secondary, teal tertiary, green success, ink outline #2A2230), rounded fonts (Sniglet titles, Plus
Jakarta Sans body). The pet (a round chubby cartoon with big eyes) is always visible in a top header card
with a short speech bubble, and reacts.

1. "Pop the balloons": colorful balloons float up from the bottom; tap to pop with a burst; score counter
   with a star icon, 45-second timer as a progress bar, big exit button.
2. "Catch the critters" (prey depends on the chosen pet, e.g. a cat catches mice or fish): a 3x3 grid of
   holes; a little critter peeks out and hides; tap it while visible; friendly, no violence (caught
   critters get a heart and go home).
3. "Math balloons": a big operation card at the bottom (e.g. 3 + 2 = ?) with dots under each number for
   counting; 3 answer balloons float above; the correct answer triggers confetti and stars; a wrong answer
   just wobbles gently and the pet says "Almost! Try again".

Huge touch targets (min 72 dp), no small text, cheerful but calm.
