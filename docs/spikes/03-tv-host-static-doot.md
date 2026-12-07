# Spike 03 (S1): Doot as static files plus the relay, over plain http on Wi-Fi

Date: 2026-12-07. Result: **PASS.** This is the core feasibility check for the TV-as-host
idea: the TV would need no Node and no Doot server, and no Doot port is needed.

## Question
Can the Sony Google TV (Android TV) host games for phones on the same Wi-Fi with nothing
but (a) Doot's pages as static files, (b) our CLASP relay binary, and (c) a small embedded
web server?

## What was done
1. **Secure-page check (no HTTPS on a LAN):** grepped Doot (pinned 120cc83) and
   `@clasp-to/core` 4.3.2 for browser APIs that only work on secure pages
   (`crypto.randomUUID`, `crypto.subtle`, `isSecureContext`, service workers,
   `getUserMedia`, Web Share, wake lock).
   - **None are used.** AudioContext and speechSynthesis appear, and both work on `http`.
   - `navigator.clipboard` appears only in "Copy link" buttons, which degrade harmlessly
     on `http` at a LAN IP.
2. **Static build:** `pnpm --filter @doot-games/web generate`, run with:
   - `SESSION_PASSWORD` set (Nitro's prerenderer requires it);
   - the relay URL set to the placeholder `ws://dijo-relay-placeholder.invalid:7330`.

   Output: **about 15 MB, 372 files**, with `200.html` as the SPA fallback. No Doot edits.
3. **Stand-in TV server** (`tv-server.mjs`, Node; the real one will be Kotlin in the APK).
   It serves a file, else `dir/index.html`, else `.html`, else `200.html`. A missing file
   with an extension is a real 404. Its other jobs:
   - **Relay URL:** it rewrites the placeholder (found **only in HTML**, inside Nuxt's
     runtime config) to `ws://<Host header hostname>:7330`, so each device gets the address
     it used to reach the TV.
   - **Blob API:** it replaces Doot's `/api/rooms/<code>/blobs` POST/GET, with the same
     contract: allowed types JSON/PNG/JPEG/WebP, max 5 MiB, `{url}` response.
   - **Session stub:** it answers `/api/auth/get-session` with `null`.
4. **Relay:** the x86_64 `clasp-relay` build, on `0.0.0.0:7330`, with D2 flags.
5. **Tests**, with the browser told to bypass this sandbox's proxy (`--no-proxy-server`).
   The proxy, not the relay, returned 403 at first; a direct upgrade returns 101 with or
   without an Origin. Everything ran at the machine's LAN IP `192.0.2.2`, not localhost.

## Results
| Check | Result |
|---|---|
| `/host/votebox`, `/play/ABCD`, unknown routes | 200 via the static file or the `200.html` fallback |
| Missing asset `/_nuxt/nonexistent.js` | 404 |
| Relay URL as seen via the LAN IP | `ws://192.0.2.2:7330` |
| Relay URL as seen via localhost | `ws://127.0.0.1:7330` |
| Full VoteBox game, TV plus 2 phones, all via LAN IP | **PASS**: 6 rounds in 36 s, results on the TV and both phones |
| Lobby join text and QR | "Join at 192.0.2.2:8090", QR → `192.0.2.2:8090/play/<CODE>` |
| Draw game on a phone (Pixi canvas, WebGL) | Strokes render; "Lock it in" enabled |
| Doot's own `doodlechain-offload-smoke` (3 phones, dense drawings, results over 64 KB) | **PASS**: offloaded through our blob endpoint (1 upload), resolved by a phone, 6 drawings rendered |
| Blob API | Round trip byte-identical; bad type 400; empty 400; over 5 MiB 413 |

## What this means for the TV app
- **No Node on the TV and no Doot port:** the APK ships Doot's static files, the relay
  binary (S2) and a small server (S3).
- **Same-origin, plain http on the LAN works:** phones need the same Wi-Fi, and the router
  must allow device-to-device traffic. Check that on Tuesday.
- **Must:** the TV's WebView loads the site via the TV's **LAN IP**, not 127.0.0.1. Doot
  takes the join text and QR from the page's own URL.
- **Test-harness changes (not product changes)** to Doot's offload smoke:
  - Phones draw in parallel, so dense drawings finish inside the round timer in a slow
    headless browser.
  - A longer wait for the lazily loaded canvas.
  - Its "drew N strokes" counter reads a dev-only Vue internal, so it prints 0 against a
    production build.
- **Not covered by S1** (S2/S3 and the Tuesday device test):
  - the relay on Android ARM;
  - the Kotlin server;
  - WebView behaviour on the TV;
  - router client isolation;
  - fonts when offline (Doot links Google Fonts and falls back to system fonts without
    internet);
  - custom games, which would need Doot's API and database, so they are out of scope for
    the static approach.
