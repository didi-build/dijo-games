# CLAUDE.md

Rules for any agent working in this repo. Read `README.md` and `docs/decisions.md` (binding)
first.

## What this is
A living-room party-game console that runs entirely on an Android TV (`tvapp/`). A native
Kotlin engine plays games written as Markdown (`games/*.md`, Doot's format); the TV screens
are Compose for TV; phones join over the home Wi-Fi in their browser (pages in `tvapp/phone`,
served by the TV with a WebSocket). The app updates itself from this repo's GitHub Releases.

## Invariants (do not break)
1. **Games are Markdown, played natively** (D21, D30). No Doot code or build is used, and
   the app never runs on Doot. Doot's round types keep Doot's syntax and rules; we may add
   our own round types (e.g. `## headsup`, `## pictionary`) and header fields (`players:`).
   Unsupported blocks are reported, never guessed at.
2. **Secrets are never committed.** The release keystore and its password exist only as
   GitHub secrets (and the owner's backups). The release key is never generated or handled in
   an agent session; throwaway keys for dry runs and tests only.
3. **Releases are signed with the release key** and checked against
   `tvapp/release-cert.sha256` before they publish. A release with a different key would
   download on the TV and then fail to install.
4. **versionCode only goes up.** The release workflow assigns it; never reuse or lower one.
5. **Answers are withheld.** Phones only ever get a per-phone view (`game/wire/PhoneView`),
   never raw state; a round's answer appears only at its reveal.
6. **Join addresses follow the TV's LAN address** (`LanAddress`), never hard-coded.
7. **Every phone page and game must be in the APK** (`tvapp/scripts/check-apk-assets.sh`).
   Android's asset packaging can drop files silently.

## Working norms
- Small, readable modules; no clever hacks to satisfy tests.
- Test at the right seam: pure rules as plain Kotlin unit tests (`tvapp/core`, injected
  clock); TV screens with Robolectric screen tests driven by D-pad keys; the phone pages by
  playing a whole game (`tvapp/phone/test/run.sh`); release artifacts through the release
  checks.
  Verify before calling a task done.
- A change to a decision is written into `docs/decisions.md` in the same change.
- Game tutorials (captions, narration, scenes, the recorded voice) are changed only by the
  procedure in `docs/tutorials.md`; the `tutorial` skill walks through it.
- Commit messages: plain, imperative, explain why.
