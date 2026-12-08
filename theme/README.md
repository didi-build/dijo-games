# dijo theme for Doot

`dijo.css` is the stylesheet the TV server links into every Doot HTML page
(`<link id="dijo-theme">`, last in `<head>`). It changes only colours, corners, borders,
shadows and glass (no layout, no Doot source changes).

Chosen direction (Dec 7): **C3 Glass Spotlight, Iris accent** (`#8E8CFF`).

- Labels use soft near-white (`--primary: #E8EDF3`); the accent is kept for the main button
  (`.btn-primary`), the countdown ring and one background glow.
- Status pills and small buttons are dimmed until hovered or focused.
- Panels use `backdrop-filter` blur. If the TV's GPU struggles, drop the blur rules and keep
  the rest (same palette, flat panels).

Fonts (Dec 7): **Nunito** (headings, 700–900) + **Inter** (body, 400–700). The room code, small
labels and countdown keep Doot's mono font (DM Mono). All three are bundled in `fonts/` (latin +
latin-ext woff2, SIL OFL) and served from the TV, so nothing depends on the internet.

How it gets in: the APK build copies this folder into the site as `dijo/` (`theme.css` +
`fonts/`), and the TV server links `/dijo/theme.css` at the end of `<head>` in every Doot page
See `SiteRules.injectTheme`.

`phones-drive.js` is linked into Doot's host pages only. It ticks Doot's "Let the first to join
drive" box once, so the first phone to join runs the game (D19).
