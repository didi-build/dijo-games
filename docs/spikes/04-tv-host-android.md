# Spike 04: the Android TV as game host (S2 relay for Android, S3 TV app)

> Status: 2026-12-07. Exploratory. This spike looks at replacing the cloud host
> (D4/D10/D11) with the TV itself. It changes no decision; those stay as they are until a
> decision entry says otherwise.

**Question.** Can the Sony Bravia Google TV (Android TV OS 10–12) serve Doot's static
build (S1) and run our CLASP relay itself, so phones on the same Wi-Fi play with no server
in the cloud? And can the sideloaded app update itself from a container registry?

**Short answer.** Probably yes. Every piece that can run off the TV was built and tested.
The two things left can only be proven on the TV: (1) building the APK, which needs
`dl.google.com` (blocked here), and (2) running the relay under Android's process sandbox.
Tuesday's checklist covers both.

| Part | Result |
|---|---|
| S2: relay for arm64-v8a | **Built**: static ELF aarch64, 10.5 MiB (5.0 MiB deflated in the APK). Ran under qemu-user: `--help`, `/healthz`, WebSocket 101, browser connect. |
| S2: relay for armeabi-v7a | **Built**: static ELF 32-bit ARM EABI5, 9.1 MiB (4.3 MiB deflated). Same checks passed under qemu-user. |
| S2: official `*-linux-android` targets (NDK) | **Not built**: the NDK download is on dl.google.com, which is blocked here. The script has an `ndk` mode for later. |
| S3: server logic (static files, SPA fallback, relay rewrite, Doot API stubs, blob API) | **Done and tested on the JVM**: 19 tests pass, including against the real 15 MB Doot build from S1. |
| S3: server + ARM relay + browser, run together | **PASS** for both ABIs (`spikes/tv-host/interop-test.sh`). |
| S3: Android app (WebView, service, relay supervisor, updater) | **Written. Type-checked** against the Android API 35 framework classes. **APK not built**: the Android Gradle Plugin and SDK are only on dl.google.com. |
| Update from GHCR | **Partly proven**: the anonymous token and manifest requests work from Kotlin. Blob download is blocked here (`pkg-containers.githubusercontent.com`). The install step needs the TV. |

## Architecture on the TV

```
 Sony TV (Android TV OS)                                         phones (same Wi-Fi)
 ┌──────────────────────────────────────────────────────────┐
 │ MainActivity: full-screen WebView                        │
 │   loads http://<TV LAN IP>:8090/games/  ─┐               │
 │ HostService (foreground service)         │               │   http://<TV IP>:8090/play/CODE
 │   Ktor CIO server 0.0.0.0:8090  ◄────────┴───────────────┼── (QR code / join link)
 │     files/site/<ver>/  (Doot static build + launcher)    │
 │     relay placeholder in HTML -> ws://<Host>:7330        │
 │     /api/auth/get-session -> null, /api/rooms/* blobs    │
 │     /__tv/ debug + update                                │
 │   clasp-relay child process 0.0.0.0:7330 (health 7360) ◄─┼── ws://<TV IP>:7330
 │     nativeLibraryDir/libclasprelay.so                    │
 └──────────────────────────────────────────────────────────┘
```

Code: `tvapp/` (Gradle: `:core` is plain Kotlin/JVM, `:app` is Android) and
`spikes/tv-host/` (scripts).

## S2: the CLASP relay for Android

**Build:** `spikes/tv-host/build-relay-android.sh`. It writes
`tvapp/app/src/main/jniLibs/{arm64-v8a,armeabi-v7a}/libclasprelay.so`, which is
git-ignored and built rather than committed. Both ABIs build in about 8 minutes on 4 cores.

- **Source.** The script `git archive`s lumencanvas/clasp @ a78a96e into
  `~/.cache/dijo-tv-relay/`, so the clasp checkout is never touched. It uses this repo's
  `deploy/relay/Cargo.lock` with the default features, which is the build proven in spikes
  01 and 02.
- **TLS.** The relay links OpenSSL even though it never uses TLS on the LAN.
  `cargo tree -i openssl-sys` shows two sources: `native-tls`, via `tokio-tungstenite`
  (a workspace-wide feature in clasp-transport), and `reqwest`, via `clasp-discovery`
  (the default `rendezvous` feature). The fix is one line added to the *copy's*
  `Cargo.toml`: `openssl = { version = "0.10", features = ["vendored"] }`. That builds
  OpenSSL 3.6 from source (`openssl-src`) and links it statically. It is the only change
  to the lockfile.
  - Alternative (not taken): drop `native-tls` from the workspace's tokio-tungstenite and
    build with `--no-default-features --features websocket`. That gives a smaller binary
    with no TLS at all, but it edits upstream's workspace and moves further from the
    proven build.
- **Linking without the NDK.** I used `MODE=musl`. The targets are
  `aarch64-unknown-linux-musl` and `armv7-unknown-linux-musleabihf`, linked by `zig cc`
  through `cargo-zigbuild` (ziglang 0.14.1 and cargo-zigbuild 0.24.1, both from PyPI).
  The result is a **fully static** binary that does not touch bionic. The Linux kernel ABI
  is all it needs, and Android provides that. `MODE=ndk` uses the official
  `aarch64-linux-android` / `armv7-linux-androideabi` targets with NDK clang (API 28). It is
  written from the NDK docs but was **not run**, because dl.google.com is blocked.
- **Verified here.** `file`: `ELF 64-bit LSB executable, ARM aarch64 … statically linked`
  and `ELF 32-bit LSB executable, ARM, EABI5 … statically linked`. Under
  `qemu-{aarch64,arm}-static`: `--version` prints `clasp-relay 4.5.0`, `/healthz` returns
  `ok`, a WebSocket upgrade returns `101`, and Chromium connects (see the interop test).
- **Run flags on the TV** (set in `RelaySupervisor.kt`): `--ws-port 7330 --health-port 7360
  --param-ttl 28800 --signal-ttl 28800 --host 0.0.0.0 --rendezvous-port 0 --drain-timeout 2`.
- **Gotchas found.**
  - On SIGTERM the relay waits `--drain-timeout`, 30 s by default, and keeps its ports
    for that long. A restart then fails to bind. The app passes 2 s and escalates to
    SIGKILL after 3 s.
  - A relay whose port is taken **does not exit**: it logs `Address in use` and keeps
    running. Liveness must therefore come from `/healthz`, not from "process alive". The
    supervisor restarts the relay after 3 failed checks.
- **Risk to test on the TV: seccomp.** Android kills app processes that make a system call
  outside its allow-list (SIGSYS). qemu-user does not emulate that, so the musl binary is
  unproven there. musl plus tokio use common calls (epoll_pwait, getrandom, clone), so I
  expect it to work. If it crashes with signal 31, build with `MODE=ndk`.

## S3: the TV app

### Server (`tvapp/core`, plain JVM, unit-tested)
- **Library: Ktor 3.3 with the CIO engine.** It is pure Kotlin (coroutines and java.nio),
  has no servlet container, is maintained by JetBrains, and is used on Android.
  NanoHTTPD would be smaller, but its last release was in 2016. Ktor's `PartialContent`
  plugin gives HTTP Range requests, so audio can seek.
- **Same behaviour as S1's reference server** (`tv-server.mjs`, which passed a full game
  and the Doodle Chain offload smoke):
  - Lookup order: the file itself, then `dir/index.html`, then `path.html`.
  - A missing path with an extension gets a **404**, never the HTML shell.
  - Any other unknown route gets the SPA shell: `games/index.html` under `/games/`,
    `200.html` everywhere else.
  - In **text/html only**, the placeholder `ws://dijo-relay-placeholder.invalid:7330` is
    rewritten to `ws://<Host header hostname>:7330`. S1 found the placeholder only in HTML.
    JS is served byte-identical; a test asserts that.
  - Hostile or garbled Host headers fall back to `127.0.0.1`.
  - HTML is served with `no-cache` and `Vary: Host`. `/_nuxt/*` is served `immutable`.
- **Doot API.**
  - `GET /api/auth/get-session` returns `null` as JSON.
  - `POST /api/rooms/{code}/blobs` accepts json/png/jpeg/webp bodies of 1 byte to 5 MiB.
    The cap is enforced while reading, so the server never buffers more than the cap.
    It returns 400 or 413 otherwise, and `{"url": …}` on success.
  - `GET …/blobs/{uuid}.{ext}` serves the bytes with `private, max-age=300`.
  - Any other `/api/*` path returns 404.
  - Blobs live on disk in `cacheDir/blobs`. Files older than 24 h are deleted on start and
    on each upload. Android may also clear the cache dir under storage pressure.
- **Tests:** `cd tvapp && ./gradlew :core:test` runs 19 tests. With
  `DOOT_SITE=<S1 site>`, the tests also run against the real Doot build. With
  `GHCR_TEST=1`, they also run the registry network test.

### App (`tvapp/app`)
- **Launcher.** The app declares `LEANBACK_LAUNCHER` (plus `LAUNCHER` for phones and
  emulators) and a 320×180 vector banner. `android.software.leanback` is not required, so
  the APK also installs on a phone for testing.
- **WebView.** Settings: JS on, DOM storage on, autoplay without a gesture,
  `FLAG_KEEP_SCREEN_ON`. Back goes back in the page history, then closes the app.
  Console output goes to `adb logcat -s dijo-web`. `chrome://inspect` works on debug
  builds.
- **The WebView loads `http://<LAN IP>:8090/games/`, not 127.0.0.1.** Doot builds its QR
  code and join link from `window.location` (S1). The IP comes from the active network's
  `LinkProperties`, with an interface scan as fallback. A default-network callback reloads
  the page when the IP changes. With no LAN IP, the app shows an error in the status bar
  and loads via 127.0.0.1, so the TV still works but phones can't join.
  - Side effect: a LAN IP is not a "secure context", so features like `crypto.subtle` are
    unavailable. S1's full game passed in exactly that setting on the phones.
- **Foreground service (`HostService`, type `specialUse`).** It keeps the server and relay
  alive while the screen saver covers the activity. It extracts `assets/www` to
  `files/site/<versionCode>-<lastUpdateTime>/` once per install. Real files give cheap
  existence checks and Range support.
  - Back at the root closes the activity and stops the service. Home does not.
- **Relay supervisor.** It runs `nativeLibraryDir/libclasprelay.so` with the flags above.
  - Why that path: since targetSdk 29, `nativeLibraryDir` is the only app-owned place an
    app may exec() from. `useLegacyPackaging = true` (`extractNativeLibs=true`) makes
    Android unpack the binary there.
  - It captures the last 200 output lines for the debug page, health-checks every 5 s, and
    restarts with backoff from 1 s to 30 s.
  - On Android 10+, the system kills the app's whole process group with the app, so an
    orphaned relay is unlikely.
- **Status.** A one-line bar at the bottom shows URL, server state, relay health, restarts
  and version. It is visible for the first 30 s and toggled with Info, red or Menu.
  `/__tv/` is a debug page (JSON status, relay log, update buttons). `/__tv/status` is
  readable from any laptop on the LAN. The update endpoints only answer the TV itself
  (loopback or its own LAN IP).
- **Cleartext.** `usesCleartextTraffic` plus a network security config that allows it
  everywhere. Everything is LAN http/ws.
- **SDK levels.**
  - minSdk 28 (Android 9) covers every Sony Google TV (Android TV 10–12) and older Bravia
    Android TVs on 9. It lets us use `startForegroundService`, notification channels and
    nativeLibraryDir exec without shims.
  - targetSdk 34. compileSdk 35.
  - Both ARM ABIs are included because many TVs run a 32-bit userspace on a 64-bit CPU.
- **Site in the APK.** The committed stand-in (`tvapp/site-standin/`, which shows the
  rewritten relay URL, WebSocket test, D-pad, autoplay, UA) is used by default. Build with
  `-PsiteDir=/path/to/doot/site` to package the real build. Expected APK size with Doot is
  about 20 MB: 9.5 MB relay, 8 MB site, 2–3 MB Kotlin/Ktor.

### What was verified, and how
- `./gradlew :core:test`: 19/19 pass, including the real S1 Doot build (root and
  `/play/ZZZZ` rewritten for a LAN Host, `_nuxt` JS served as `text/javascript`, 404 for a
  missing asset) and the blob API round trip and rejections.
- `spikes/tv-host/interop-test.sh` runs the ARM relay under qemu, the Kotlin server on the
  JVM, and Chromium against the machine's non-loopback IP. All 5 checks pass for **both**
  `RELAY=qemu-arm64` and `RELAY=qemu-armv7`: relay URL rewritten for that Host, WebSocket
  opens, socket goes to the rewritten URL, SPA fallback, 404.
- Android code: type-checked with kotlinc against Robolectric's `android-all` API 35 jar,
  with BuildConfig/R stubs. This is a check for API and nullability mistakes, not an APK
  build. The scratch project is not committed.
- **Not verified:** `aapt2 dump badging`, the APK's contents, and anything on a device.
  `spikes/tv-host/build-apk.sh` does the badging checks (leanback launchable activity,
  `native-code: 'arm64-v8a' 'armeabi-v7a'`, extractNativeLibs) on any machine with an SDK.

### What blocked the APK build
- `dl.google.com` returns a proxy 403 ("no rule or network setting allows this host").
  - `maven.google.com` *answers*, but every artifact 301-redirects to
    `dl.google.com/dl/android/maven2/…`. So the Android Gradle Plugin, aapt2, the SDK
    platform, build-tools and the NDK are all unreachable.
- `pkg-containers.githubusercontent.com` (where GHCR blob downloads redirect) is also
  blocked.
- I did not work around either block. The user's cloud environment **dijo-tv** allows
  dl.google.com, but this session was created by another session and can't move to it.
  A session started in dijo-tv (or any laptop with Android Studio, or a GitHub Actions
  runner, which ships an SDK) can run `spikes/tv-host/build-apk.sh` as is.

## Self-update from a container registry

**Recommendation: a *public* GHCR package holding the signed APK as an OCI artifact,
with no secrets in the APK.**

- **Publish (CI).** Build a release APK signed with a dedicated key held in a CI secret,
  then run:
  `oras push ghcr.io/didi-build/dijo-tv-apk:<ver> --artifact-type application/vnd.didi.dijo.tv-apk
  --annotation build.didi.dijo.versionCode=<n> --annotation org.opencontainers.image.version=<ver>
  app.apk:application/vnd.android.package-archive`, and tag `latest`. Then set the package
  to **public** in GitHub's package settings; new packages are private.
- **Check (app, `GhcrClient`).**
  1. `GET https://ghcr.io/token?scope=repository:didi-build/dijo-tv-apk:pull` gives an
     anonymous token.
  2. `GET /v2/<repo>/manifests/latest` returns the manifest.
  3. The app finds the APK layer by media type and compares the `versionCode` annotation
     with its own.
  4. `GET /v2/<repo>/blobs/<digest>` answers with a 307 to
     `pkg-containers.githubusercontent.com`. The redirect is followed **without** the
     token, and the sha256 is checked against the digest.
  - Steps 1–2 were proven from Kotlin here against `ghcr.io/lumencanvas/clasp-relay`.
- **Install (app, `Updater`).** `REQUEST_INSTALL_PACKAGES` plus a `PackageInstaller`
  session, with `USER_ACTION_NOT_REQUIRED` requested on Android 12+. Results arrive through
  a broadcast receiver, which launches the system confirmation screen.
  - This is better than `ACTION_VIEW` with a content URI: it reports status, needs no
  FileProvider, and allows silent updates on 12+.
- **Why public.** GHCR allows anonymous pulls only for public packages. A private package
  needs a token in the APK: a classic PAT with `read:packages`, which can read *every*
  package the account can see. Anyone holding the APK file can extract it (`unzip` and
  `strings` are enough). The only defence would be a short-lived token from our own
  server, and that brings back a cloud server. The APK and site contain nothing secret, so
  public costs nothing.
  - To check before publishing: that S1's static build embeds no `SESSION_PASSWORD` (Nuxt
    keeps private runtime config out of generated files, but grep the output).
  - Fallback if public is unacceptable: GitHub Releases on a public repo. It has the same
    trust model and is simpler to download, but it isn't a registry.
- **What Kojo clicks with the remote:**
  1. **Once:** after the first "Install update", Android opens *Install unknown apps* for
     dijo games. Select the toggle, press OK, press Back. On Sony this setting lives at
     Settings → Apps → Security & restrictions → Unknown sources. Some TV builds lack the
     per-app screen; the app then opens app details or Security settings.
  2. **Every update on Android 9–11** (probably also the first one on 12+): a system dialog
     *"Do you want to install an update to this existing application?"*. Select
     **Install**/**Update** and press OK.
  3. Android closes the app to replace it. Open it again from the home screen. An
     auto-relaunch is not possible on Android 10+ because of background activity limits.
  - On Android 12+, once the app has installed itself once (it is then the installer of
    record), later updates can skip the dialog. Test this on the TV.
- **Signing trap.** Updates must use the same signing key. A debug APK is signed with the
  build machine's `~/.android/debug.keystore`. An APK from another machine fails with
  `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, and the app must be uninstalled first. For Tuesday,
  build v1 and v2 on the same machine. Before Christmas, create one release key, store it
  as a CI secret, and never commit it.
- **Suggestion: update the site separately from the APK.** Most changes will be games and
  launcher content. Ship the static site as its own public OCI artifact, which the app
  downloads into `files/site/<digest>/` and switches to. That needs no install dialog,
  because the app swaps its own files. Reserve APK updates for changes to the native
  shell. Not built in this spike.

## Tuesday (Dec 8): install steps

**Before the visit.** On a machine with an Android SDK:
1. `spikes/tv-host/build-relay-android.sh`
2. `SITE=<Doot static build> spikes/tv-host/build-apk.sh`, then copy
   `tvapp/app/build/outputs/apk/debug/app-debug.apk` to `dijo-v1.apk`.
3. `VERSION_CODE=2 SITE=<…> spikes/tv-host/build-apk.sh`, then copy the result to
   `dijo-v2.apk`. Use the **same machine**, so both have the same debug key.
4. Also build a stand-in v1 without `SITE`, as a fallback for isolating problems.

Bring a laptop with `adb` (platform-tools), a USB stick, and a phone.

**Enable developer mode on the TV.** Settings → System → About → tap *Android TV OS
build* 7 times. Then in Settings → System → Developer options, turn on **USB debugging**.
On Google TV 12+, also turn on **Wireless debugging**.

**Install, option A: adb over the network (preferred, gives logs).**
- Android TV 9–11, or Sony with network debugging: `adb connect <TV-IP>:5555` and accept
  the prompt on the TV.
- Google TV 12+ with *Wireless debugging*: open it, choose "Pair device with pairing code",
  run `adb pair <TV-IP>:<pair-port> <code>`, then `adb connect <TV-IP>:<port>`.
- Then: `adb install -r dijo-v1.apk`, followed by
  `adb shell am start -n build.didi.dijo.tv/.MainActivity`.

**Install, option B: USB stick.** Copy the APK to the stick. On the TV, install a file
manager from Play (e.g. *File Commander* or *X-plore*), allow it under Unknown sources,
then open the APK.

**Install, option C: "Send files to TV".** Install the app on the phone and on the TV,
send the APK, then open it with a file manager as in option B.

**Useful while testing:**
- `adb logcat -s dijo-relay dijo-host dijo-web dijo-update AndroidRuntime`
- `curl http://<TV-IP>:8090/__tv/status`
- `adb shell am start -n build.didi.dijo.tv/.MainActivity --es path /__tv/`
- `chrome://inspect` on the laptop
- `adb shell getprop ro.product.cpu.abilist`

## Tuesday: on-device checklist

Write down pass or fail and the details for each step.

| # | Step | Pass if |
|---|---|---|
| 0 | Record facts: Android version (`getprop ro.build.version.release`), `ro.product.cpu.abilist`, TV model, WebView version (UA row on the stand-in page) | written down |
| 1 | Install v1 (any option above) | install succeeds; "dijo games" banner appears in the apps row |
| 2 | Launch from the home screen with the remote | full-screen page within ~5 s; status bar shows `http://<TV-IP>:8090 · server up · relay healthy` |
| 3 | Stand-in page: "Relay URL" row | shows `ws://<TV-IP>:7330` (not the placeholder, not 127.0.0.1) |
| 4 | D-pad: arrows move the yellow focus, OK activates; "Last key" row updates | yes |
| 5 | Press "Connect to relay" | `OPEN ws://<TV-IP>:7330`. **If it fails:** `adb logcat -s dijo-relay`. A SIGSYS / signal 31 crash means seccomp: rebuild with `MODE=ndk` |
| 6 | Press "Play a beep" | sound plays from the TV |
| 7 | Phone on the same Wi-Fi: open `http://<TV-IP>:8090/games/` | page loads; relay row shows the TV IP; "Connect to relay" turns OPEN on the phone |
| 8 | `/play/ABCD` link, and the "Missing asset" link | SPA fallback page shows; missing asset gives a 404 |
| 9 | Laptop: `curl http://<TV-IP>:8090/__tv/status` | JSON with `relayHealthy: true`, correct `abi` |
| 10 | Relay restart: `adb shell run-as build.didi.dijo.tv pkill -f libclasprelay` (or `adb shell kill <pid>` from `ps -A \| grep clasp`) | within ~5 s the status bar shows a restart count of 1 and healthy again |
| 11 | Screen saver: leave the TV idle with the app in the background (Home), then wait past the screen saver delay | `curl /__tv/status` from the laptop still answers; relay healthy |
| 12 | Close: Back until the app exits | within ~5 s `curl …:8090` and `…:7330` refuse connections |
| 13 | (Doot APK) Host a game on the TV, then join from 2 phones by **scanning the QR** | QR and join text show `http://<TV-IP>:8090/play/<CODE>`; a full round plays; Doodle Chain (blob offload) works |
| 14 | Wi-Fi change: switch the TV between Wi-Fi and Ethernet (or renew DHCP) | page reloads with the new IP; QR updates |
| 15 | Self-update: on the laptop run `python3 -m http.server 8000` in the folder holding `dijo-v2.apk`. On the TV open `/__tv/` (via the adb command above or a link) and install from `http://<laptop-IP>:8000/dijo-v2.apk` | first time: unknown-apps screen opens (allow, press Back, retry); then the system install dialog; after Install the app closes; relaunch shows `v0.1.2-spike`. **Write down every screen and click** |
| 16 | Self-update again (rebuild as v3, or reinstall v2 over v1 with adb first) on Android 12+ | note whether the second self-update skips the confirmation dialog |
| 17 | GHCR check button on `/__tv/` | "no APK in didi-build/dijo-tv-apk" or an HTTP 401/404 message until the package exists. The point is that the TV reaches ghcr.io |
| 18 | Uninstall: Settings → Apps → dijo games → Uninstall | removed; no process left on 7330 |

## Risks and open questions
- **Seccomp and the static musl relay** (step 5). If it crashes, the NDK build is the
  fallback and needs dl.google.com.
- **Sony power management.** Some Bravia firmware kills background apps aggressively, and
  "Eco" settings may sleep Wi-Fi. Step 11 checks this. Mitigations: keep the activity in
  front and the screen on (we set `FLAG_KEEP_SCREEN_ON`).
- **WebView version.** Doot needs a modern Chromium. Google TV updates WebView through Play,
  so check the UA (step 0).
- **The TV's IP changes** (DHCP). Phones mid-game lose the relay. Recommend a DHCP
  reservation for the TV on Kojo's router.
- **Client isolation.** Guest Wi-Fi or "AP isolation" stops phones from reaching the TV at
  all. Phones must use the same, non-guest network.
- **Ports 8090/7330/7360.** Assumed free on the TV. The status bar shows the relay as
  unhealthy if they are not.
- **Signing key continuity** (see above). Decide on the release key before the first real
  install.
- **Doot updates now ride the APK or a site artifact.** Under D10, a push reached the TV
  with no visit. Under this pivot, updates need the in-app updater. That is silent only for
  site artifacts, while APK updates need a click.
- **Decisions affected if adopted:** D4/D10 (no VM), D11 (no Caddy gate; the TV is
  LAN-only), D5 (no domain), D7 (blobs on the TV, not R2). These need decision entries
  before the pivot is real.
- **Open:**
  - Is the GHCR package allowed to be public in the `didi-build` org? (Org settings can
    forbid public packages.)
  - Should the app auto-start on TV boot? It would need `RECEIVE_BOOT_COMPLETED`, and
    starting a foreground service from boot is allowed.
