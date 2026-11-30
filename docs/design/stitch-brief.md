# Briefing para Google Stitch

Copia del prompt (en inglés) usado en Google Stitch para pedir crítica y propuestas de diseño de la
interfaz de PetPal. Las capturas de referencia están en `docs/design/screens/` (prefijo `es-`, app en
español, Samsung Galaxy A05, 720×1600). El feedback resultante está en `stitch-feedback.md`.

---

## Prompt

**PetPal — UI critique and redesign for a kids' voice pet app (Android, Jetpack/Compose Multiplatform)**

### What it is
PetPal is a mobile app where a child talks (by voice, or by typing) with **Pipo**, a friendly animated
pet powered by AI. Pipo answers out loud, shows emotions, sings short original songs and can open
mini-games. Android first (phones ~360×800 dp), built with Compose Multiplatform + Material 3, so
proposals must be implementable with standard Compose layouts, shapes, colors and Canvas drawing
(no heavy illustrations or bitmaps required).

### Audience
Children roughly 4–10 years old (many can't read well yet) and their families. Parents set it up;
kids use it alone. Voice first: the most important action is "talk to Pipo".

### Pipo's personality
Warm, curious, playful, never scary or sarcastic. Short sentences, encourages, celebrates.

### The pet avatar (fixed contract — do not redesign the character itself)
Pipo has **72 looks ("skins") in 12 families** (Classics, Creatures, Little Monsters, Superheroes,
Veggies, Things, Puppies, Kittens, Eggs, Birds, Jungle, Fish). Each look is drawn from vector data:
a round chubby body with dark outline (#2A2230), big eyes, blush cheeks, belly patch, plus
ears/cape/accessories, on a 200×200 canvas. The avatar only depends on **phase** (idle, listening,
thinking, speaking, singing) and **emotion** (happy, excited, curious, sad, sleepy, surprised,
neutral). You may propose what surrounds the avatar (stage, background, halos, shadows, bubbles,
indicators) but not the character art.

### Current screens (see attached screenshots)
1. **Home** — title "PetPal", ⋮ menu, white speech bubble at top ("Hi! Tap the button and talk to
   me."), big avatar in the middle, bottom row: "⌨️ Type" text button + big round orange
   "🎤 Talk" button (120 dp). States: listening (bubble shows live transcript), thinking ("Hmm…" +
   dots), speaking (bubble fills with the answer), singing. When busy the Talk button turns grey
   (but it is still tappable: it interrupts Pipo). Typing mode shows a text field; with the keyboard
   open the avatar shrinks to a tiny icon or disappears.
2. **Menu ⋮** — "Change look", "Language". **Language dialog** — Same as phone / English / Español.
3. **"Choose your Pipo" picker** — scrollable family tabs + 2-column grid of cards (avatar, name,
   power/tag, 2–4 line description); selected card has an orange border; "Close" text button.
4. **Tic-tac-toe** — status line ("Your turn ❌"), 3×3 board on a peach panel, "Exit" button.
   Pipo is not visible during the game; X and O are both red emoji; the result shows for under a
   second before returning home.
5. **"Cowboy Standoff" (Vaquerito)** — a hand-game duel: each turn both secretly pick Reload,
   Shoot (toy bullet), Block or Reflect (mirror, limited uses). Pipo chants "Cow-boy-rea-dy" with
   claps, then the child picks; Pipo's hidden choice (❓) is revealed. Screen: title + Restart,
   difficulty chips (Easy/Normal/Hard), score with stars (first to 3), round/turn line, message
   card, Pipo avatar with floating hands on the left + child's 🤠 card on the right, bullets as
   yellow dots, reflector uses, history chips, a 2×2 grid of big orange action buttons
   (unavailable ones greyed), "Exit". Toy-bullet animations exist (hit, block sparks, bounce).

### Languages
English (default) and Spanish; text lengths differ (Spanish ~25 % longer). No hard-coded text.

### Constraints
- Accessibility: touch targets ≥ 48 dp (prefer 64 dp+ for kids' main actions), WCAG AA contrast
  (4.5:1 text, 3:1 large text/icons), screen-reader labels, don't rely on color alone, respect
  reduced motion.
- Kid-safe: no dark patterns, no ads, no streaks/guilt, no purchase prompts, no fake urgency, no
  realistic weapons (the cowboy game uses toy/cartoon bullets and a mirror), nothing scary.
- Original: no resemblance to existing brands, mascots or characters.
- Simple for pre-readers: icons + short words, one primary action per screen.

### What we want
1. A **concrete critique** of each screen (hierarchy, color, typography, spacing, empty/error
   states, feedback for each pet phase, consistency, accessibility issues you can see).
2. **Redesign proposals** for: Home (idle, listening, thinking/speaking, error), Picker, Tic-tac-toe
   (including a celebration/result state) and Cowboy Standoff (choosing, reveal, round result,
   match end). Include a small **design system**: color tokens (primary, secondary, surface,
   success, danger, per-game accents), type scale (rounded, friendly, very legible), corner radii,
   spacing, elevation, and motion guidelines (what animates, durations).
3. Keep it warm and playful but calm (kids use it at bedtime too).
