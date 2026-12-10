# CLAUDE.md

Rules for any agent working in this repo. Read `README.md` and `docs/decisions.md` (binding)
first.

## What this is
A living-room party-game console that runs entirely on an Android TV (`tvapp/`). The app
serves **Doot** (MIT, never forked) from local files, runs our own **CLASP relay**, shows a
native launcher (Compose for TV), and updates itself from this repo's GitHub Releases. Phones
join over the home Wi-Fi in their browser.

## Invariants (do not break)
1. **Games are Markdown in Doot's format, played natively** (D21). Doot is being replaced by
   the Kotlin port (`docs/native-port.md`); until its removal lands, don't add new Doot
   dependencies. A `.md` game must keep working in Doot's format: our additions are only new
   header fields (e.g. `players:`). Unsupported blocks are reported, never guessed at.
2. **Secrets are never committed.** The release keystore and its password exist only as
   GitHub secrets (and the owner's backups). The release key is never generated or handled in
   an agent session; throwaway keys for dry runs and tests only.
3. **Releases are signed with the release key** and checked against
   `tvapp/release-cert.sha256` before they publish. A release with a different key would
   download on the TV and then fail to install.
4. **versionCode only goes up.** The release workflow assigns it; never reuse or lower one.
5. **The relay URL follows the client's Host header** (`SiteRules.relayUrlFor`), so the QR code
   and phones always reach the TV's LAN address. Never hard-code an address.
6. **Pinned versions** (Doot, CLASP relay with `tvapp/relay/Cargo.lock`) change only
   deliberately, followed by `pnpm catalog:check` and the TV app's tests.
7. **Every site file must be in the APK** (`tvapp/scripts/check-apk-site.sh`). Android's asset
   packaging can drop files silently.

## Working norms
- Small, readable modules; no clever hacks to satisfy tests.
- Test at the right seam: pure rules as plain Kotlin/TypeScript unit tests (`tvapp/core`,
  `catalog/`); the launcher with Robolectric screen tests driven by D-pad keys; the packaged
  APK's site through the app's own server; release artifacts through the release checks.
  Verify before calling a task done.
- A change to a decision is written into `docs/decisions.md` in the same change.
- Commit messages: plain, imperative, explain why.
