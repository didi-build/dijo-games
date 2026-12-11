# dijo

**A living-room party-game console that runs entirely on an Android TV.** Pick a game with
the remote; everyone joins from their phone by scanning a QR code. No accounts, no cloud
server, no app to install on the phones: the TV hosts everything over the home Wi-Fi.

Games are plain Markdown files (`games/*.md`) in [Doot](https://github.com/virgilvox/doot-games)'s
game format, played by our own native engine. Write a file, push, and it is on the TV.

> **Status: in active development**, running on a real Sony Google TV.

## How it works

```
 Android TV  (one app)                                    phones, same Wi-Fi
 ┌────────────────────────────────────────────────┐
 │ TV screens (Compose for TV): launcher, lobby,  │       browser, no install
 │   rounds, reveal, results, reactions           │   ┌───────────────────────┐
 │        ▲ state                                 │   │ scan QR ->            │
 │ game engine (Kotlin): night, players and       │   │ http://<tv>:8090/     │
 │   watchers, rounds, timers, scores             │   │ make a character,     │
 │        ▲                                       │   │ opt in, answer, react │
 │ Ktor server :8090  phone pages + /ws  ◄────────┼───┤ (WebSocket)           │
 │ foreground service keeps it alive              │   └───────────────────────┘
 └────────────────────────────────────────────────┘
          │ checks for updates
          ▼
   GitHub Releases of this repo (update.json + signed APK)
```

- **The night.** Phones join once per night (name plus a character: colour, shape, face) and
  opt in to each game; everyone else watches and can send reactions to the TV. The first
  player to opt in drives the game from their phone. Rules: `docs/decisions.md` D22.
- **Answers are withheld.** Each phone gets its own view of the game, built from state, so a
  phone never sees an answer before the reveal.
- **Games explain themselves.** Leave a game selected on the launcher and a short animated
  how-to-play plays behind it; the lobby's "How to play" plays it full screen, read aloud. The
  scenes are drawn by the app, not recorded (scripts: `docs/previews.md`, D33).
- **Self-update** from this repo's releases: the app reads `update.json`, downloads the APK,
  verifies its SHA-256 and signer, and offers Install on the launcher.

## Testing at the right seam

- **Rules** (Markdown parser, blocks, the night, per-phone views, WebSocket protocol, update
  engine) are plain Kotlin unit tests on the JVM, on virtual time.
- **TV screens** are Robolectric tests driven by D-pad keys and rendered to PNGs.
- **A whole game** is played in CI by Playwright: four phones against the real game server.
- **Release artifacts** are checked before publishing: signer, packaged files, update.json.

## Repository layout

| Path | What |
|---|---|
| `games/` | The games, one Markdown file each |
| `tvapp/core/` | Plain Kotlin: Markdown parser, blocks, night and session rules, wire, game server, self-update engine |
| `tvapp/app/` | Android TV app: host service, TV screens, music, installer |
| `tvapp/phone/` | Phone pages (plain HTML/CSS/JS), served by the TV; `test/` plays a game end to end |
| `.github/` | `tvapp-check` for branches, `tvapp-release` (every app change on `main` becomes a signed, checked release) |
| `docs/` | Decision log, native-port plan, self-update and release guides, earlier spikes |

## Run it

JDK 17; Android SDK 35 for the app (without one, only `:core` builds).

```sh
cd tvapp
./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug
./gradlew :core:runGame          # game server on :8095 with dev routes, open it on a phone
                                 # (one browser, several players: add ?seat=2, ?seat=3 to the address)
phone/test/run.sh                # whole games on simulated phones (Node + Playwright)
```

## Writing a game

```md
# Most Likely To
players: 3-16

## mostlikely
prompt: Most likely to cry at a TV advert

## mostlikely
prompt: Most likely to start a podcast
```

Supported blocks today: `guess`, `poll`, `mostlikely` ("who's most likely to…", where the
options are the players), `hivemind` (match the room), `quip` (write, then vote for the best;
with `truth:` it's Fib Finder) `fill` (Mad Libs; with `split: true` it's Split the Room) `input` (ours: everyone writes
prompts first, which the rounds after it play), our turn-taking rounds `wavelength`,
`imposter` and `headsup`, and the drawing rounds `pictionary` and `telestrations` (D31). Anything else is reported as unsupported, never
guessed at. The catalog is in `games/` (D31, D32). A game with `rounds: N` in its header plays N rounds picked
at random (Trivia's question bank; edit it in `tvapp/scripts/make-trivia.py`).

## Releases and updates

Every push to `main` that changes the app builds, checks, signs and publishes the next
version as the latest release; TVs pick it up and show **Update ready**. See
[`docs/self-update.md`](docs/self-update.md) and [`docs/releasing.md`](docs/releasing.md).

## Earlier approaches

The console first hosted Doot itself: in the cloud behind Cloudflare (D16), then on the TV
with a WebView, a static Doot build and a CLASP relay. Both worked; the native port (D21)
replaced them for full control over the screens. The spikes are in `docs/spikes/`, the code
in the git history.

## Credits

- [Doot](https://github.com/virgilvox/doot-games) by virgilvox, MIT: the game file format.
- Fonts: Nunito and Inter, SIL Open Font License 1.1.
- Launcher music: ["Jump"](https://opengameart.org/content/jump) by ThePixel, CC0.
