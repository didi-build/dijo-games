# TV test runbook (Dec 7–8): is native worth it, and do updates work?

Two questions tonight, plus the update flow:

1. **Launcher:** does the web launcher feel bad enough on the TV that it must be native?
   (Compare the two tiles: **dijo games** = web, **dijo native** = Kotlin.)
2. **Doot games:** are they laggy on the TV? If so, does turning the glass blur off (or the
   whole theme) fix it, or would they need deeper work? We do *not* port them pre-emptively.
3. **Updates:** can the app update itself, and what does the person at the TV have to click?

Work through the stages in order. Each step says what to do and what to **write down**.
Photos of the TV screen are great evidence; take them freely.

## The files

| File | What it is | When |
|---|---|---|
| `1-dijo-v1.apk` | The app: web launcher, native launcher, Doot with our theme, FPS meter, phone switches | Install first |
| `2-dijo-v2-update.apk` | Same app, version 2 | Stage F, first self-update |
| `3-dijo-v3-update.apk` | Same app, version 3 | Stage F, second self-update |
| `9-standin-troubleshoot.apk` | Diagnostics page instead of the games | Only if the relay won't work (stage G) |
| `SHA256SUMS` | Checksums | Optional |

All four are signed with the same key, so updates between them work.

## Before you go (at home, ~10 min)

- Laptop: put the four APKs in one folder, e.g. `~/dijo`.
- Laptop: check `adb version` works (Android platform-tools). If not: install platform-tools.
- Laptop: check `python3 --version` works (it serves the update files in stage F).
- Phone: charged; you'll use it as a player and as the remote control panel.
- A second phone (or a friend's) makes stage D much better: Doot needs 2+ players for most games.

---

## Stage A: set up and install (~10 min)

**A1. Write down the TV facts.** TV: Settings → System → About.
- Write down: **model**, **Android TV OS version**, **build**.

**A2. Developer mode** (needed for adb, harmless otherwise). In About, click *Android TV OS
build* 7 times. Then Settings → System → Developer options → turn on **USB debugging**.

**A3. Remove any older dijo.** Settings → Apps → *dijo games* → Uninstall, if it's there.
(An old v2 would block installing v1.)

**A4. Install `1-dijo-v1.apk`.** Either way works; adb also gives us crash logs.
- *Send files to TV:* send the APK from the laptop or phone, open it on the TV, and allow
  "install unknown apps" for Send files to TV when asked.
- *adb:* laptop and TV on the same Wi-Fi.
  `adb connect <TV-IP>:5555` (accept on the TV), then `adb install 1-dijo-v1.apk`.
  (Google TV 12+ may need *Wireless debugging* → *Pair with code*: `adb pair <TV-IP>:<port> <code>`, then `adb connect <TV-IP>:<other-port>`.)
- Write down: which method worked, and any error text.

**A5.** Go to the TV home screen → Apps. You should see **two tiles: dijo games** (navy)
and **dijo native** (black with a purple shape).
- Write down: both tiles there? yes/no.

## Stage B: does the basic machinery work? (~5 min)

**B1.** Open **dijo games**. For the first 30 s a bar at the bottom shows
`http://<TV-IP>:8090 · server up · relay healthy`.
- Write down / photo: the bar. **Note the TV-IP**, you'll need it.

**B2. Phone control panel.** On your phone (same Wi-Fi) open `http://<TV-IP>:8090/__tv/`
and keep that tab open all night. It has the **look** and **FPS** switches and shows status.
- Write down / screenshot the status box: `relayHealthy`, `abi`, `android`, `model`.

If `relayHealthy` is false or the bar says relay DOWN, go to **stage G** first.

## Stage C: launcher feel, web vs native (the main question, ~10 min)

**C1.** On the phone panel press **FPS meter on**. A small `NN fps · worst NN ms` badge
appears at the top of the TV. 60 fps and a worst under ~35 ms is smooth; dips to 30 fps or
worst times of 100+ ms are visible stutter.

**C2. Web launcher.** Open **dijo games**. Use the remote for ~1 minute: move along a shelf,
down through all shelves, change the player chip, open a game and back.
- Write down: smoothness **1–5**; does focus react *instantly* to each key press?
  FPS while moving (typical and lowest), worst ms.

**C3. Native launcher.** Press Home, open **dijo native**. Do exactly the same.
- Write down: smoothness **1–5**; instant? FPS typical/lowest, worst ms.

**C4. Hold-to-scroll.** In both: hold Right on the Quiz shelf for 3 s.
- Write down: does focus keep up, or keep moving after you let go?

**C5. Your verdict.** Which feels better, by how much, and why? (e.g. "native is buttery,
web lags ~0.3 s after each press": that sentence is exactly what we need.)

## Stage D: Doot games on the TV (second question, ~20 min)

FPS meter stays on. The look switches on the phone panel change the TV within ~2 s,
mid-game, no reload.

**D1. Host and join.** From **dijo native**, open *Over / Under* → **Host game**. Join from
your phone (and a second phone) by **scanning the QR** on the TV.
- Write down: QR scan joined straight into the lobby? time from scan to "you're in".

**D2. Play 2 rounds with Full glass** (panel: **Full glass**).
- Write down: smoothness 1–5 on the TV; FPS during the countdown and the reveal; any
  stutter when screens change.

**D3. Same game, No blur** (panel: **No blur**). Play a round.
- Write down: smoothness 1–5, FPS. Does it look noticeably worse without blur?

**D4. Same game, Doot original** (panel: **Doot original**). Play a round.
- Write down: smoothness 1–5, FPS. (This is Doot without any of our styling: the baseline.)

**D5. A drawing game.** Back on the launcher → *Draw* shelf → host a drawing game, play a
round with both phones (Full glass).
- Write down: drawings appear on the TV? smooth? FPS while drawings show up.

**D6. Phones.** How did the phones feel as controllers (they run the same pages)?
- Write down: any lag between tapping on the phone and the TV reacting.

Set the panel back to **Full glass** when done.

## Stage E: does it survive real life? (~10 min, mostly waiting)

**E1. Home mid-lobby.** Host a game, join with a phone, press Home on the TV, wait until the
screen saver starts (or 5 min). Come back to dijo.
- Write down: game still there? phone still connected? Panel status still answers?

**E2. Back out.** Press Back until the app closes.
- Write down: phone shows disconnected? (expected)

## Stage F: updates (~10 min)

**F1. Serve the update files.** On the laptop, in the APK folder:
`python3 -m http.server 8000`. Find the laptop's IP (macOS: `ipconfig getifaddr en0`).
- Check from the phone: `http://<laptop-IP>:8000/` lists the files.

**F2. First self-update (v1 → v2).** On the TV open **dijo native** → **TV tools** (top
right). Move to the URL box, type `http://<laptop-IP>:8000/2-dijo-v2-update.apk`, then
**Install APK from URL**.
- Write down **every screen and every click**, in order. Expected: a one-time "allow dijo to
  install unknown apps" screen (allow it, press Back, press Install again), then the system
  "update this app?" dialog, then the app closes.
- Reopen dijo. On the phone panel the status should say `0.1.2-spike` / versionCode 2.

**F3. Second self-update (v2 → v3).** Same as F2 with `3-dijo-v3-update.apk`.
- Write down: did it ask for confirmation again, or install without the dialog?
  (Android 12+ may skip it the second time.) Status should then say `0.1.3-spike`.

**F4.** Stop the server on the laptop (Ctrl+C).

## Stage G: only if something is broken

- **Relay DOWN / unhealthy** (B1/B2): with adb, run `adb logcat -d -s dijo-relay dijo-host AndroidRuntime > relay.txt`
  and bring me the file. Then install `9-standin-troubleshoot.apk`
  (uninstall dijo first), open **dijo games**, press *Connect to relay*, and photograph the page.
- **App crashes:** `adb logcat -d -s AndroidRuntime dijo-web dijo-host > crash.txt`.
- **Phones can't open the TV address:** the Wi-Fi may isolate devices (guest network or
  "AP isolation"). Check that the phone and TV are on the same network name.

---

## Bring back (copy this, fill it in)

```
A1 TV: model ____  Android TV OS ____  build ____
A4 install method: ____  problems: ____
B2 status: relayHealthy __  abi ____  android __

C2 web launcher:    smooth _/5  instant? __  fps typical __ lowest __  worst __ ms
C3 native launcher: smooth _/5  instant? __  fps typical __ lowest __  worst __ ms
C4 hold-to-scroll: web ____  native ____
C5 verdict: ____

D1 QR join: works? __  seconds __
D2 full glass:    smooth _/5  fps __  worst __ ms  notes ____
D3 no blur:       smooth _/5  fps __  worst __ ms  looks worse? __
D4 Doot original: smooth _/5  fps __  worst __ ms
D5 drawing game: works? __  smooth _/5  fps __
D6 phones: ____

E1 survives Home/screen saver? __   E2 phones disconnect on close? __

F2 v1→v2 screens/clicks: ____  ended on 0.1.2? __
F3 v2→v3 dialog again? __  ended on 0.1.3? __

Anything else odd: ____
```

## What the answers decide

- **C** decides the launcher: if native is clearly better, the launcher moves to native
  Kotlin (the web launcher stays only as a reference).
- **D** decides the games: if Full glass is smooth, nothing to do. If only No blur is smooth,
  we ship without blur on the TV. If even Doot original is laggy, the TV's WebView is the
  limit, and we look at options (lighter TV pages, or porting specific games) with real numbers.
- **F** decides the update design (how many clicks Kojo will see per update).
