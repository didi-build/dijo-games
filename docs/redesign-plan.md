# Redesign build plan: "Sunshine arcade"

Written 2026-12-22. The design is locked (D34). This plan turns it into releases the owner tests
on the TV. The TV is already with its owner and updates itself (D27), so there is no freeze or
deadline: each release ships when it's ready and tested.

**Status (2026-12-22):** Releases A and B are done and released (v33 to v37): tokens and sticker
art, the launcher, UI sounds, the game page, How to play as a pop-up. Next is C1's design round
with the owner.

The locked design lives in `docs/design/`:

| File | What it is |
|---|---|
| `prototype.html` | The clickable launcher and game pages: layout, motion, sound, previews. **The source of truth.** Open it in a browser; arrow keys, Enter, Esc. |
| `spring-lab.html` | The four sticker-motion presets side by side; **B · Jelly** (shortened to one swing) is the chosen one. |
| `logos/Logo*.dc.html`, `logos/logos.json` | The eight sticker logos, each with a stacked and a one-line layout. |

## Order

```
 A1 Theme + fonts ─┬─► A3 Launcher ──► A4 Sounds ──► Release A
 A2 Sticker art  ──┘                                     │
                                                         ▼
                              B1 Game page ──► B2 How to play pop-up ──► Release B
                                                                              │
 Next design round: C1 game screens ◄─────────────────────────────────────────┘
 Then: C2 tutorials · C3 phone pages · C4 animated previews
```

A1 and A2 can run in parallel. Each release is one push to `main` (auto-release, versionCode +1)
after `:core:test :app:testDebugUnitTest :app:assembleDebug` and `check-apk-assets.sh` pass.

## Shared rules (every task)

- Repository rules in `CLAUDE.md` hold: release key only from secrets, versionCode only goes up,
  answers never reach the TV's shared state, join addresses come from `LanAddress`, every phone page
  and game ships in the APK.
- **Renames are display-only (first pass).** Fake Out, Doodle Dash and Mixed Signals change the
  title shown everywhere (the `# Title` in `games/*.md`, logos, tutorial titles). Game ids, file
  names and question memory stay as they are. Any recorded narration that says an old game name is
  re-recorded (`docs/tutorials.md`); checked 2026-12-22: none does, the narration only uses
  "imposter" as the role, which stays.
- Motion, navigation and layout numbers come from `prototype.html`, not from memory. Where the
  prototype and this plan disagree, the prototype wins; note it in the PR.
- Pure logic (navigation order, spring physics, who stands on the stage) lives in `core` with unit
  tests; screens get Robolectric tests for what they show, not for pixels.
- Respect reduced motion where Android exposes it (animator scale 0): stickers sit still and big.

---

## Release A: the look and the launcher

### A1. Theme and fonts
- **What:** a light "Sunshine arcade" token set beside the current night tokens: cream ground
  `#FFF4D6`, sun `#FFD23F`, ink `#1B1530`, pink pop `#FF8FC7`, violet `#5B2BE0`, lime `#C6F36B`, and
  the eight game colours and edges (see D34). Bundle the display fonts the stickers and screens use
  (Nunito and Inter are already in; add the logo fonts listed in A2) as `res/font` TTFs, all SIL OFL.
- **Why first:** every other task draws with these.
- **Constraint:** game screens (rounds, reveals, results) keep the night theme until C1, so don't
  repoint the existing `Dijo.*` tokens; add `Sunny.*` (or similar) and use it in the launcher and lobby.
  Game screens get their own design round next (C1), then move over.
- **Done when:** tokens and fonts compile and are used by A3; `check-apk-assets` lists the fonts.

### A2. Sticker art as images
- **What:** render each logo (8 games × stacked + one-line) and each launcher preview vignette
  (8 games) from `prototype.html` to transparent PNGs at 2× with a small headless-browser script
  (`tvapp/scripts/render-stickers.*`), and ship them as drawables.
- **Why images, not Compose code:** the logos mix 12 fonts, die-cut outlines and hand-placed parts;
  as images they look exactly like the design and cost one script to regenerate. Trade-off: editing
  a logo means editing the design file and re-running the script (documented in `docs/design/README`).
- **Animated bits** in the previews (magnifying glass, needles, sketch drawing) are static in
  Release A; C4 brings them back.
- **Done when:** 24 drawables in the APK, the script re-creates them byte-for-byte stable enough to
  diff, and a test checks every catalog game has its three images.

### A3. Launcher
- **What:** rebuild `LauncherScreen` to match the prototype:
  - the sticker wall: 8 stickers on static coloured blobs, scattered in 4 rows of 2;
  - **navigation:** left/right walk all games in order and wrap; up/down follow a column, then
    continue in the other one (pure function in core + test of all four directions);
  - **selected sticker:** grows to about 1.38× and runs the Jelly spring (pop, one swing, endless
    slow sway in size and tilt); the others shrink to 0.84 and fade. The spring is a pure function
    of time in core (test: no jumps, never fully still while selected, settles to 0.84 when left);
  - **hero:** one-line logo, hook line, vibe chips and player count; the game's preview vignette in
    a tilted blob over the sun; no OK button or hint line;
  - **top bar:** wordmark and a mute button (toggles the existing music on/off, remembered); the
    "N here tonight / Scan to join" pill with the joined players' faces and a real QR (`LanAddress`);
  - confetti: 14 pieces drifting slowly.
- **Removes:** the D33 launcher background preview and its caption line (replaced by the vignette).
  Tour mode stays: idle, it moves to the next game on its own.
- **Done when:** the Robolectric test shows 8 stickers with the new titles, OK opens the game page,
  the tour still advances, mute toggles the music; on the TV, D-pad behaves as in the prototype.

### A4. Sounds
- **What:** UI sounds as small OGG files in `res/raw`, played with `SoundPool`: the jelly "bloop" on
  move (a note per game, rising), the OK chime, the Back note, the pop-up open and close runs.
  Generate them from the prototype's synth with an offline render script so they match what the
  owner approved. Music volume stays at the app's current level (0.15); the mute button silences both.
- **Done when:** sounds play on the TV, mute silences them, and `check-apk-assets` lists them.

**Release A test on the TV:** navigate the whole wall both ways, check the selected sticker reads
from the couch, mute on/off, scan the pill's QR with a phone.

---

## Release B: the game page

### B1. Game page (lobby)
- **What:** rebuild `LobbyScreen` to the prototype:
  - **left side:** wordmark; the one-line logo, big and left-aligned; `#hashtag` vibe words; the
    hook line; player count; at the bottom, Back and How to play, aligned with the stage's base;
  - **stage:** the game's themed scene; only players who are **in** stand on it (In ✓, driver
    "Driving"); people still deciding aren't shown; watchers peek in, half-cropped and see-through,
    from the stage's right edge, the next one from the left near the top, with "Name · watching" under
    their head;
  - the vertical "Not in yet? / Scan to join" QR card tucked behind the stage's left edge, peeking
    out twice every 7 s;
  - the slanted **"N READY TO PLAY"** banner on the stage's bottom-right corner, over a full-width
    ticker at the screen's bottom: "*Name* starts it from their phone".
- **Logic in core:** who stands on stage, who peeks, the driver line (tests for 0 players, only
  deciding players, more than 2 watchers).
- **Done when:** Robolectric tests for the stage roster, the banner count and the ticker text;
  the QR uses `LanAddress`.

### B2. How to play as a pop-up
- **What:** the tutorial opens as a card that grows out of the How to play button and shrinks back
  into it; the lobby keeps updating behind a light dim. The tutorial player itself is unchanged
  (scenes, voice, captions).
- **Done when:** Back closes the pop-up and leaves the lobby as it was; the existing tutorial tests pass.

**Release B test on the TV:** join with 3–4 phones, one watching, one deciding; open How to play;
start a game from the driver's phone.

---

## Next

- **C1. Game screens:** designed and locked (D35, `docs/design/game-screens/`). Build, one release each,
  merged when CI is green:
  - **C1a. Living characters:** the ten expressions in `CharacterArt` (Tired goes, Sleepy takes its
    yawn, Weary becomes Suspicious, Pleading redrawn) with the phones' `avatar.js` in step and old
    choices mapped; characters drawn from parts that sway, breathe and move their faces; reactions
    restyled (big emoji, small name tag). Pure motion maths tested in core.
  - **C1b. The game frame:** game colour and stripes, logo sticker, black slanted banner, timer
    sticker, players' strip; Trivia, Most Likely To and Quip Clash moved onto it.
  - **C1c. The other playing screens:** Fake Out, Heads Up, Doodle Dash, Mixed Signals, Wavelength,
    each with its giant breakout piece.
  - **C1d. Reveals** for all eight: folded into C1b and C1c (each game moves over whole, reveal
    included).
  - **C1e. Final results:** the Drop in (springs, rosettes, the banner, the points badge), ties and
    Most Likely To's votes. Then retire the night tokens from the game screens.
- **C2. Tutorials:** restyle the scene player's cast and props to match; the new titles in the scenes.
  Built 2026-12-23: the game's stage, sticker props, the living outlined cast, a cream caption panel.
- **C3. Phone pages:** the same colours, stickers and fonts on the phones.
  Built 2026-12-23: a cream page outside a game, the game's colour and stripes in one; white
  ink-edged cards with a drop; pill buttons in the player's colour; the driver's card in sun yellow.
- **C4. Animated previews:** done for the launcher (2026-12-22): each vignette is a rendered
  seamless loop (D34 "Living previews"). The game page's stages move too (2026-12-23): the
  still is rendered without its moving props, which the app draws moving over it (`StageMotion`).

## Risks

- **Fonts on the TV.** Twelve logo fonts are only needed inside the images (A2), not at runtime;
  the screens themselves use Nunito and Inter. Only bundle what the screens draw as text.
- **Performance.** The spring runs for one sticker at a time; the confetti is 14 small views. Check
  for dropped frames on the TV in Release A before adding anything heavier.
