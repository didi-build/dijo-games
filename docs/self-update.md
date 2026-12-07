# Self-update

Dijo Games updates itself from this repo's GitHub Releases, with the same design and file
format as dijo-tv (its `docs/ARCHITECTURE.md` §10). Release steps: [`releasing.md`](releasing.md).

## Flow

1. **Check** `https://github.com/didi-build/dijo-games/releases/latest/download/update.json`:
   - when the app starts (process start), as soon as the network is up, however recent the last
     check was. Dijo Games is only open on game nights, so this is the check that matters most;
   - when the app is reopened and no check succeeded in the last 30 min (Android may keep the
     process cached between nights);
   - every 12 h while it runs; after a failure sooner, with backoff (30 s, 1, 2, 5, 15, then 30 min);
   - never while offline (Android's validated-network signal).
2. **No release yet** (404) counts as up to date.
3. **Newer `versionCode`** than the installed app: the APK downloads quietly to
   `files/updates/dijo-games.apk.part`, its SHA-256 is checked against `update.json`, and only then
   it becomes `dijo-games.apk` and Install is offered. A verified APK survives restarts.
4. **Install** happens only when someone chooses it, never during a game. The SHA-256 is checked
   again first; a changed or missing file is deleted and fetched again. Then PackageInstaller with
   `USER_ACTION_NOT_REQUIRED` (Android may still show its dialog).
5. **After the update** the new version reopens itself, only if this app started the update in the
   last 15 min (`MY_PACKAGE_REPLACED` + an "installing" mark). On start it deletes the APK it was
   installed from.

Android also refuses any APK not signed with the installed app's key, so the host need not be
trusted. Self-update only works between builds signed with the same key: spike builds (debug
key) are replaced by one clean install of a release build.

`update.json` (written by `:app:writeUpdateManifest` from the build's own version and the APK's
real SHA-256, never by hand):

```json
{ "versionCode": 4, "versionName": "v4",
  "apkUrl": "https://github.com/didi-build/dijo-games/releases/download/v4/dijo-games-v4.apk",
  "sha256": "<64 lower-case hex>" }
```

## Code

| Where | What |
|---|---|
| `tvapp/core/.../update/` (plain JVM) | `UpdateManifest`, `UpdateFiles`, `UpdateEngine`, `UpdateSync`, `Backoff`, `UrlFetcher`/`UrlFileDownloader` |
| `tvapp/app/.../update/` (Android) | `AppUpdates` (one engine per process, started by `DijoApp`), `PackageInstallerApkInstaller`, `InstallResultReceiver`, `UpdatedReceiver`, `NetworkMonitor` |
| `tvapp/app/build.gradle.kts` | `writeUpdateManifest`, release signing |
| `tvapp/scripts/` | `verify-apk-cert.sh` (pinned key), `check-update-json.sh` (update.json vs APK and URL) |
| `.github/workflows/tvapp-release.yml` | On every app change pushed to `main`: next version, pre-release with the APK + update.json (shipped by marking it latest) |

## What is tested where

| Behaviour | Test |
|---|---|
| up to date, 404, server/network errors, garbage | `UpdateEngineTest` |
| newer version: quiet download, verify, ready across restarts, no re-download | `UpdateEngineTest` |
| bad checksum; failed download, then retry succeeds | `UpdateEngineTest` |
| file changed or gone before install; exact bytes handed over | `UpdateEngineTest` |
| cleanup after the update installs; leftovers; reopen mark and its expiry | `UpdateEngineTest` |
| check at start, 12 h, offline pause, backoff steps, reconnect rules, reopen rule | `UpdateSyncTest` (virtual time) |
| manifest format and rejections | `UpdateManifestTest` |
| real downloader/fetcher: redirects, 404, progress, truncated download | `HttpTest` (local HTTP server) |
| the built update.json + APK through the app's own parser and engine | `ReleaseArtifactsTest` (release workflow, dry run) |
| signer, versionCode, checksum and URL of a release | `verify-apk-cert.sh`, `check-update-json.sh` (release workflow) |

**Only on the TV:** the PackageInstaller session and whether Android 12+ skips the dialog; the
"Install unknown apps" screen; reopening after the update (background start from
`MY_PACKAGE_REPLACED`); the network signal on the TV's Wi-Fi; real GitHub redirects to its
download host.
