# Releasing the TV app

Installed apps update themselves from this repo's **latest GitHub Release** (pre-releases and drafts never count): they read
its `update.json` and download the APK it names ([`self-update.md`](self-update.md)). Drafts and
pre-releases are never "latest". Every release must be signed with the same key, or the update
fails on the TV. A release is `v<versionCode>` with two files: `dijo-games-v<code>.apk` and
`update.json`, both made by the workflow, never by hand.

## Keys

| Key | Signs | Where it lives |
|---|---|---|
| Release key (alias `dijo`) | Real releases, built by `tvapp-release` | Created and kept by the owner, off any build machine. In CI only as secrets. |
| Spike key (Android debug key, fingerprint `CC:4E:EC:E3:…:F4:31`) | Spike/test builds (`tvapp-spike`, local `build-apk.sh`) | Owner's backup + secret `DIJO_SPIKE_KEYSTORE_BASE64`. Password `android`, alias `androiddebugkey`. |

Neither key is ever committed. Switching a TV from spike builds to release builds needs one
uninstall and a fresh install (different key).

## One-time setup (owner, on their own computer)

```sh
keytool -genkeypair -keystore dijo-release.p12 -storetype PKCS12 -alias dijo \
  -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=dijo"
base64 < dijo-release.p12 | tr -d '\n'                     # -> secret DIJO_KEYSTORE_BASE64
keytool -list -v -keystore dijo-release.p12 -alias dijo | grep SHA256   # public fingerprint
```

Repository secrets (Settings → Secrets and variables → Actions):

| Secret | Value |
|---|---|
| `DIJO_KEYSTORE_BASE64` | base64 of the release keystore, one line |
| `DIJO_KEYSTORE_PASSWORD` | its password |
| `DIJO_KEY_PASSWORD` | only if the key password differs (a PKCS12 keystore made as above uses the same one, so leave it out) |
| `DIJO_SPIKE_KEYSTORE_BASE64` | base64 of the spike (debug) keystore |

Then commit the release key's SHA-256 fingerprint (public) into
`tvapp/release-cert.sha256`, replacing `UNSET`. The release workflow refuses to run until it
is set, and checks every APK against it.

## Cutting a release

Releases build themselves:

1. **Push to `main`** (any change under `tvapp/`, `theme/`, `launcher/`, `catalog/`, or the
   release workflow). **tvapp-release** takes the next version number after the highest `v<n>`,
   runs the tests, builds the site and relay, signs the APK with the release key, writes
   `update.json` (its `apkUrl` already points at `releases/download/v<n>/...`), and checks the
   signer against `tvapp/release-cert.sha256`, update.json against the APK (versionCode,
   versionName, SHA-256, URL), and both files through the app's own parser and engine.
2. It publishes **`v<n>` as a pre-release**. TVs never see pre-releases.
3. **To ship it:** open the release on GitHub → Edit → untick *Set as a pre-release* → tick
   *Set as the latest release* → Update release. TVs offer it at their next check: when the app
   opens, or within 12 h. Nothing ships without this click: a build that crashed on start could
   never update itself again, so every release gets a human look first.

By hand: Actions → **tvapp-release** → Run workflow (version code optional).

**Dry run:** tick *Dry run*. The APK is signed with a throwaway key made in the runner (the
release secrets are never referenced), and the release is a **pre-release**
`dryrun-<run>-v<code>`, which TVs never see. Use it to inspect the files; delete it after.

**Rollback:** Android refuses a lower versionCode. Republish the old code under a higher one.

Local release builds: set `DIJO_KEYSTORE_FILE` (path) and `DIJO_KEYSTORE_PASSWORD`, then
`./gradlew :app:writeUpdateManifest -PversionCode=<n> -PversionName=v<n> -PapkUrl=<url> -PsiteDir=<site>`
and run both scripts in `tvapp/scripts/`.
