---
name: "PetPal — Warm Sky & Plush Pillows Design System"
description: "A warm, calm, kid-friendly Material 3 design system for PetPal (ages 4–10, bilingual EN/ES, voice-first)."
---

## Overview

PetPal is a voice-first AI companion app for children ages 4–10 (including pre-readers) used throughout the day and at bedtime. The visual language combines **Sunny Sky** (calm cloud surfaces, cobalt-teal primary, warm coral secondary, and Pipo's signature `#2A2230` plum-ink) with **Plush Pillows** (generous rounded corners, soft diffused elevation, and tactile `≥48dp` / `≥64dp` touch targets). Every interactive element pairs icons with short, bilingual-safe labels (allowing +25% width for Spanish) and never relies on color alone.

## Colors

The palette is built for high legibility (WCAG AA ≥4.5:1 for text, ≥3:1 for UI shapes) while staying soft enough for bedtime use.

- **Primary (Cobalt Sky):** Used for the main "Talk to Pipo" action, active listening states, and primary CTAs.
- **Secondary (Warm Coral):** Used for Pipo's playful accents, interrupt/stop controls, and Opponent O tokens.
- **Tertiary (Marigold):** Used for stars, celebrations, and Reflect mirror actions.
- **Success (Meadow Sage):** Used for wins, Reload actions, and positive confirmations.
- **Danger (Soft Crimson):** Used only for destructive exits or offline/error alerts (never scary).
- **Per-Game Accents:** Distinct color + shape tokens for Tic-Tac-Toe (`ttt-x`, `ttt-o`) and Cowboy Standoff (`cowboy-reload`, `cowboy-shoot`, `cowboy-block`, `cowboy-reflect`).

```yaml
colors:
  pipo-ink: "#2A2230"
  success: "#146A59"
  on-success: "#FFFFFF"
  success-container: "#A4F2DB"
  on-success-container: "#00382D"
  danger: "#BA1A1A"
  on-danger: "#FFFFFF"
  danger-container: "#FFDAD6"
  on-danger-container: "#690005"
  ttt-x: "#005387"
  ttt-x-container: "#CFE5FF"
  ttt-o: "#A73920"
  ttt-o-container: "#FFDAD2"
  cowboy-reload: "#146A59"
  cowboy-reload-container: "#A4F2DB"
  cowboy-shoot: "#A73920"
  cowboy-shoot-container: "#FFDAD2"
  cowboy-block: "#005387"
  cowboy-block-container: "#CFE5FF"
  cowboy-reflect: "#764400"
  cowboy-reflect-container: "#FFDCBE"
  light:
    primary: "#005387"
    on-primary: "#FFFFFF"
    primary-container: "#CFE5FF"
    on-primary-container: "#001D34"
    secondary: "#A73920"
    on-secondary: "#FFFFFF"
    secondary-container: "#FFDAD2"
    on-secondary-container: "#3D0600"
    tertiary: "#764400"
    on-tertiary: "#FFFFFF"
    tertiary-container: "#FFDCBE"
    on-tertiary-container: "#2C1600"
    error: "#BA1A1A"
    on-error: "#FFFFFF"
    error-container: "#FFDAD6"
    on-error-container: "#93000A"
    background: "#F7FAFC"
    on-background: "#2A2230"
    surface: "#F7FAFC"
    surface-container-lowest: "#FFFFFF"
    surface-container-low: "#EFF5FA"
    surface-container: "#E5EEF5"
    surface-container-high: "#DCE7F0"
    surface-container-highest: "#D2DFEA"
    on-surface: "#2A2230"
    on-surface-variant: "#4D4353"
    outline: "#717881"
    outline-variant: "#C0C7D1"
  dark:
    primary: "#9ACBFF"
    on-primary: "#003355"
    primary-container: "#004A78"
    on-primary-container: "#CFE5FF"
    secondary: "#FFB4A3"
    on-secondary: "#630F00"
    secondary-container: "#86210A"
    on-secondary-container: "#FFDAD2"
    tertiary: "#FFB86F"
    on-tertiary: "#4A2800"
    tertiary-container: "#693C00"
    on-tertiary-container: "#FFDCBE"
    error: "#FFB4AB"
    on-error: "#690005"
    error-container: "#93000A"
    on-error-container: "#FFDAD6"
    background: "#18101E"
    on-background: "#ECDEF1"
    surface: "#18101E"
    surface-container-lowest: "#120B18"
    surface-container-low: "#201926"
    surface-container: "#241D2A"
    surface-container-high: "#2F2735"
    surface-container-highest: "#3A3240"
    on-surface: "#ECDEF1"
    on-surface-variant: "#CFC2D5"
    outline: "#8B919B"
    outline-variant: "#4D4353"
```

## Typography

**Sniglet** provides a warm, rounded, storybook personality for headings and game banners. **Plus Jakarta Sans** handles all UI labels, speech bubbles, and Spanish/English body copy with open counters and high legibility for early readers. **IBM Plex Mono** is used for scores and round counters with `tabular-nums`.

```yaml
typography:
  display-lg:
    fontFamily: "Sniglet"
    fontSize: 36px
    fontWeight: 400
    lineHeight: 44px
    letterSpacing: 0px
  display-lg-mobile:
    fontFamily: "Sniglet"
    fontSize: 28px
    fontWeight: 400
    lineHeight: 34px
    letterSpacing: 0px
  headline-lg:
    fontFamily: "Sniglet"
    fontSize: 24px
    fontWeight: 400
    lineHeight: 30px
    letterSpacing: 0px
  headline-md:
    fontFamily: "Sniglet"
    fontSize: 20px
    fontWeight: 400
    lineHeight: 26px
    letterSpacing: 0px
  title-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 18px
    fontWeight: 700
    lineHeight: 24px
    letterSpacing: 0px
  body-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 16px
    fontWeight: 600
    lineHeight: 24px
    letterSpacing: 0px
  body-md:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 14px
    fontWeight: 500
    lineHeight: 20px
    letterSpacing: 0px
  label-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 15px
    fontWeight: 700
    lineHeight: 20px
    letterSpacing: 0.2px
  label-sm:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 12px
    fontWeight: 700
    lineHeight: 16px
    letterSpacing: 0.3px
  mono-score:
    fontFamily: "IBM Plex Mono"
    fontSize: 16px
    fontWeight: 700
    lineHeight: 20px
    letterSpacing: 0px
```

## Layout & Spacing

Designed for Android phones (`360×800dp` baseline) using a strict `4px` / `8px` spacing grid. All interactive controls meet `≥48dp` (`48px`) minimum touch targets; primary kid actions ("Talk to Pipo", game board cells, Cowboy Standoff 2×2 buttons) use `≥64dp` (`64px`). Containers use `min-h-*` and flexible wrapping so Spanish copy (+25% longer) never clips.

```yaml
spacing:
  gutter-xs: 4px
  gutter-sm: 8px
  gutter-md: 12px
  gutter-lg: 16px
  gutter-xl: 24px
  section: 32px
  page-margin: 16px
```

## Elevation & Depth

Surfaces step gently outward using tonal shifts (`surface` → `surface-container-low` → `surface-container-lowest` for cards and speech bubbles) paired with soft `2px` `#2A2230`/10% borders and warm diffused shadows (`0 6px 20px rgba(42, 34, 48, 0.08)`). Interactive primary buttons feature a subtle tactile bottom lip (`border-b-4`) to feel squishy and tappable.

## Shapes

Plush Pillows shape language: generous rounded corners on cards (`24px`), inner tiles and game cells (`16px`), and full pill buttons (`9999px`) so there are no sharp edges anywhere in the experience.

```yaml
rounded:
  sm: 8px
  DEFAULT: 16px
  md: 20px
  lg: 24px
  xl: 32px
  full: 9999px
```

## Motion & Micro-interaction

Motion is gentle, organic, and calm—never jarring or flashing, even in mini-games. All animations respect `prefers-reduced-motion` (falling back to static opacity/border states). Only `transform` and `opacity` are animated.

```yaml
motion:
  tap-press:
    duration: 120ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  halo-pulse:
    duration: 1600ms
    delay: 0ms
    timingFunction: ease-in-out
  surface-enter:
    duration: 280ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  celebration-pop:
    duration: 400ms
    delay: 0ms
    timingFunction: cubic-bezier(0.34, 1.56, 0.64, 1)
```

## Voice & Content Strategy

- **Tone:** Warm, curious, encouraging, and calm. Never scolding, urgent, or technical.
- **Pre-reader first:** Every button and status indicator pairs a clear icon with 1–3 short words (e.g., *Talk*, *Stop*, *Play again*).
- **Error & empty states:** Frame offline/permission issues gently as Pipo needing help (*"Pipo can't hear right now"* / *"No internet right now"*), with one clear recovery button (*"Try again"*).
- **Bilingual (EN / ES):** Avoid all-caps or tight fixed-width pills so Spanish translations (*"Hablar con Pipo"*, *"Jugar otra vez"*) fit comfortably on one line or wrap cleanly.

## Components

Component implementations live as individual HTML sticker sheet files in
`components/`. Each file contains the canonical, styled HTML components with
`<!-- COMPONENT: name -->` comment markers. Read each file before use.

- **Button** → `@components/button.html` — `button-primary`, `button-icon`, `button-with-icon`
- **Card** → `@components/card.html` — `card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`
- **Chip** → `@components/chip.html` — `chip-action`, `chip-input`, `chip-with-icon`
- **Typography** → `@components/typography.html` — `typography-display`, `typography-body`, `typography-label`
