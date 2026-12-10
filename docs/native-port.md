# Native port: plan

Decisions: D21 (native port, Markdown format kept), D22 (the night and opt-in), D23
(characters), D24 (launcher). Screens: the "dijo game screens" design canvas.

## Shape

```
games/*.md                      every game, in Doot's Markdown format (+ `players:` header)
tvapp/core   plain Kotlin, unit-tested on the JVM
  game/md       Markdown -> GameSpec: title, header fields, raw rounds (block-agnostic)
  game/block    Block contract + one file per block kind (guess, poll first)
  game/night    the night: members, characters, current game, reactions
  (Session.kt)  one game: players / watchers / undecided, driver, rounds
  game/wire     JSON messages to and from phones (kotlinx.serialization tree API)
  game/server   Ktor: serves phone pages + /ws WebSocket + /__tv/ routes
  game/tv       TvState: what the TV screens show
tvapp/app   Android
  ui            TV screens (Compose for TV): launcher F, lobby, rounds, results, reactions
  DijoHost      one night + game server per process, started by HostService
  music, update unchanged
tvapp/phone     controller pages (plain HTML/CSS/JS, no build step), packaged as assets/phone
```

Dependency direction: `app -> core`; inside core, `session -> block -> md`, `night -> session`,
`wire` maps night/session state to messages. Blocks never import the session or the wire.

## Rules that are easy to get wrong

- **Answers are withheld.** A phone never receives a round's answer before its reveal; the
  wire layer sends each phone a per-phone view, built from state, not raw state.
- **Identity is the name** within a night (as Doot): rejoining with the same name restores
  the character, role and score. No storage on the phone is required.
- **The driver** is the first player who opted in to the current game. If they leave or
  switch to watching, the next opted-in player drives.
- **Full games:** once `players` max is reached, new and undecided members become watchers.
- **Time** comes from an injected clock; nothing reads the wall clock in core.

## Slices (each ends green in CI; tests listed are the done-when)

Status: all seven are done on the `native-port` branch.

1. **Markdown parser** (`game/md`): port of Doot's `markdown.ts` syntax layer.
   Tests: Doot's parser cases that apply (title, header fields, items and `(correct)` flags,
   `timer: none`, heading normalisation, prompt clamp, decks reported as unsupported),
   plus our `players: 3-8` header.
2. **Blocks guess + poll** (`game/block`): content from a raw round (Doot's defaults),
   input validation, scoring, reveal summary.
   Tests: each block's defaults, scoring, withheld answer.
3. **Session + night** (`game/session`, `game/night`): the D22 rules and the round flow
   (ready -> open -> locked -> reveal, then results), auto-lock on the timer.
   Tests on virtual time: opt-in, watcher on arrival mid-game, max players, driver
   hand-off, rejoin by name, illegal actions refused, auto-lock.
4. **Wire + server**: `/ws` on the existing Ktor server; per-phone views.
   Tests: Ktor test client joins, opts in, answers; a watcher never sees answers early.
5. **Phone pages**: join + character, here tonight, in-or-watch, guess, poll, locked,
   reveal, watching + reactions, results.
   Tests: Playwright against the JVM server (`runGame`): a scripted game with 3 phones.
6. **TV screens**: launcher F, game lobby, guess, poll, reveal, results, reactions layer,
   loading screen, icon and banner.
   Tests: Robolectric screen tests driven by D-pad keys, rendered to PNGs.
7. **Remove Doot**: the Doot build, relay, theme injection, catalog overlay, WebView game
   screen; release checks updated (`check-apk-assets.sh` checks the phone pages and games).
   Done when: a full game plays end to end in CI (TV state + headless phones), and the
   release workflow publishes a signed build.
