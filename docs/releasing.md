# Releasing the TV app

Installed apps update themselves from this repo's **latest published GitHub Release**
(tag `v<versionCode>`, one APK attached; drafts and pre-releases are ignored). Every release
must be signed with the same key, or the update fails on the TV.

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

1. Actions → **tvapp-release** → Run workflow → version code (higher than the last one).
   (The Run button appears once the workflow file is on the default branch.)
2. CI builds the site and relay, signs the APK, checks the signature against
   `tvapp/release-cert.sha256` and the version code, and attaches it to a **draft** release.
3. Review the draft, then **Publish**. TVs pick it up the next time the launcher opens.

Local release builds work the same way: set `DIJO_KEYSTORE_FILE` (path) and
`DIJO_KEYSTORE_PASSWORD`, run `./gradlew :app:assembleRelease -PversionCode=<n> -PsiteDir=<site>`,
then `tvapp/scripts/verify-apk-cert.sh <apk> "$(cat tvapp/release-cert.sha256)"`.
