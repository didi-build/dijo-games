# dijo theme for Doot

`dijo.css` is the stylesheet the TV server injects into every Doot HTML page as
`<style id="dijo-theme">` right before `</head>`. It changes only colours, corners, borders,
shadows and glass (no layout, no Doot source changes).

Chosen direction (Dec 7): **C3 Glass Spotlight, Iris accent** (`#8E8CFF`).

- Labels use soft near-white (`--primary: #E8EDF3`); the accent is kept for the main button
  (`.btn-primary`), the countdown ring and one background glow.
- Status pills and small buttons are dimmed until hovered or focused.
- Panels use `backdrop-filter` blur. If the TV's GPU struggles, drop the blur rules and keep
  the rest (same palette, flat panels).

Fonts (Dec 7): **Nunito** (headings, 700–900) + **Inter** (body, 400–700). The room code, small
labels and countdown keep Doot's mono font. For now `dijo.css` loads both from Google Fonts with
`@import`; before the gift they will be bundled in the app and served from the TV, so nothing
depends on the internet.
