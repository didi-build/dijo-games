# Design: "Sunshine arcade" (locked 2026-12-22)

The approved redesign of the launcher and the game page (D34). Build plan: `docs/redesign-plan.md`.

- **`prototype.html`**: the clickable launcher and game pages, the source of truth for layout,
  motion, sound and previews. Open it in a browser; arrow keys move, Enter is OK, Esc is Back.
  The buttons under the remote switch between the options explored during design; the defaults are
  the locked choices (blob preview, poster + hashtags game page). Music plays from the app's own
  `res/raw/launcher_music.ogg`.
- **`spring-lab.html`**: the four sticker-motion presets compared. The launcher uses **B · Jelly**,
  shortened to a pop, one swing and the endless sway.
- **`logos/`**: the eight sticker logos as design components (`Logo*.dc.html`) and as plain
  templates (`logos.json`, stacked and one-line layouts with `${s}` size and `${t}` tilt).

To change a logo or a preview: change it here first, check it in `prototype.html`, then re-render
the app's images (Release A, task A2).

## Game screens (D35, 2026-12-23)

- **`game-screens/playing.html`**: the Breakout playing screen for all 8 games: game colour,
  black slanted banner, the play area whole, one giant piece breaking in from the edge, logo, timer
  and players' strip.
- **`game-screens/living-characters.html`**: every expression's face motion, and the playing
  screens with living characters and watchers' reactions floating up.
- **`game-screens/reveals.html`**: each game's reveal.
- **`game-screens/results.html`**: the final results "Drop in" (press Replay to watch it again).

