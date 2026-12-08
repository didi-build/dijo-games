# dijo

**A living-room party-game console that runs entirely on an Android TV.** Pick a game
with the remote; everyone joins from their phone by scanning a QR code. No accounts, no
cloud server, no app to install on the phones: the TV hosts everything over the home Wi-Fi.

The games come from [Doot](https://github.com/virgilvox/doot-games) (MIT), an open-source
party-game web app with ~30 Jackbox-style games. Live game state runs through a
[CLASP](https://github.com/lumencanvas/clasp) relay. This project is everything around them:
the TV host app, a Netflix-style launcher, a theme, a game catalog, and an update channel.

> **Status: in active development**, running on a real Sony Google TV.

## How it works

```
 Android TV  (one app)                                   phones, same Wi-Fi
 ┌───────────────────────────────────────────────┐
 │ launcher (native, Compose for TV)             │       browser, no install
 │ WebView: Doot host screen  ◄─┐                │   ┌──────────────────────┐
 │                              │                │   │ scan QR ->           │
 │ Ktor web server :8090  ──────┴─ Doot static ──┼──►│ http://<tv>:8090/... │
 │   SPA fallback, relay URL per client,         │   │                      │
 │   blob API, theme injection, /__tv/ tools     │   │                      │
 │ CLASP relay :7330 (Rust, static ARM binary) ◄─┼───┤ live game state (ws) │
 │ foreground service keeps both alive           │   └──────────────────────┘
 └───────────────────────────────────────────────┘
          │ checks for updates
          ▼
   GitHub Releases of this repo (tag v<versionCode>, APK attached)
```

- **Doot without its server.** Doot is a Nuxt app. Its static build turned out to be enough
  for play: the TV app serves it from local files with a small Kotlin server that adds an SPA
  fallback, rewrites the relay address per client (so the QR code points at the TV's LAN
  IP), and implements the one API the games need (image blobs). No Node on the TV.
- **A relay on the TV.** The CLASP relay is cross-compiled as a static musl binary for both
  ARM ABIs and supervised by an Android foreground service.
- **Doot is never forked.** Its look is changed by a stylesheet the server links into each
  page (dark glass theme, bundled fonts); the launcher and catalog sit in front of it.
- **Self-update** from this repo's GitHub Releases: the app compares the latest release's
  tag with its own version and installs the attached APK through Android's PackageInstaller.

## Highlights

- **Measured, not guessed.** Each architectural step started as a spike with a written
  result (`docs/spikes/`): Doot's internals and running it on our own relay; the gate and
  relay path; serving Doot statically from a TV; the Android host.
- **Testing at the right seam.** Pure rules (routing, relay URLs, catalog filters, update
  tags) are plain Kotlin/TypeScript unit tests. The native launcher is driven with D-pad
  key events under Robolectric and rendered to PNGs. Full games are played by Playwright:
  a TV-sized host plus phones, through the real relay.
- **Native vs web, decided on the TV.** The launcher was built both natively (Compose for TV)
  and as a web page, with an on-screen FPS meter and live theme switches for the comparison.
  Native won and the web launcher was removed (D17).

## Repository layout

| Path | What |
|---|---|
| `tvapp/` | Android TV app: `core/` (server, rules, catalog filters, self-update engine; plain JVM, unit-tested) and `app/` (service, launcher, game WebView, installer) |
| `theme/` | The Doot theme: `dijo.css`, test variants, bundled fonts |
| `catalog/` | Game catalog overlay (`games.yaml`: shelves, tags, player counts) merged with Doot's data; drift check against the pinned Doot commit |
| `.github/` | Release workflow (every app change on `main` becomes a signed, checked release) and the shared site/relay build |
| `spikes/tv-host/` | Relay cross-compile and APK build scripts |
| `docs/` | Decision log, self-update and release guides, spike write-ups |

## Run it

**Catalog** (Node 22, pnpm 10):
```sh
pnpm install
pnpm catalog:check && pnpm catalog:test
```

**TV app** (Android SDK 35, JDK 17):
```sh
spikes/tv-host/build-relay-android.sh                  # relay binaries for both ARM ABIs
SITE=<Doot static build> spikes/tv-host/build-apk.sh   # APK with Doot, theme and catalog
cd tvapp && ./gradlew :core:test :app:testDebugUnitTest -PsiteDir=<Doot static build>
```

## Releases and updates

Installed apps update themselves from this repo's latest release: they read its `update.json`,
download the APK it names, verify its SHA-256, and offer Install on the launcher's home screen.
Every push to `main` that changes the app builds, checks, signs and publishes the next version
as the latest release; TVs pick it up on their own. See [`docs/self-update.md`](docs/self-update.md) and [`docs/releasing.md`](docs/releasing.md).

## Earlier approach: cloud-hosted

The first design hosted Doot and the relay on a free Google Cloud VM behind Cloudflare, with
Caddy as the only entry point and an access gate. It worked (spike 02) and was replaced by
hosting on the TV itself: no monthly cost, no public surface, nothing to keep running (D16).
Its code is in the git history.

## Docs

- [`docs/decisions.md`](docs/decisions.md): decision log.
- [`docs/self-update.md`](docs/self-update.md) and [`docs/releasing.md`](docs/releasing.md): updates and releases.
- [`docs/build-plan.md`](docs/build-plan.md): the original (cloud-era) build plan, kept as a record.
- [`docs/spikes/`](docs/spikes/): spike write-ups with results.
- [`CLAUDE.md`](CLAUDE.md): rules for coding agents in this repo.

## Credits

- [Doot](https://github.com/virgilvox/doot-games) by virgilvox, MIT: the games, their art
  and covers. Used unmodified at a pinned commit.
- [CLASP](https://github.com/lumencanvas/clasp) by LumenCanvas: the relay. See its repository
  for its license.
- Fonts: Nunito, Inter and DM Mono, SIL Open Font License 1.1.
- Launcher music: ["Jump"](https://opengameart.org/content/jump) by ThePixel, CC0.
