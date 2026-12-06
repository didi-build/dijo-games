# Spike 02: access gate and `/relay` path, with a real game (local)

Date: 2026-12-06. Result: **PASS.** Plain HTTP on localhost; TLS and Cloudflare are not
part of this spike (they're O6/O8).

**Setup:** Caddy 2.8.4 on `:8080` in front of the Doot production build (`:3000`) and
`clasp-relay` (`:7330`). Doot was started with `NUXT_PUBLIC_RELAY_URL=ws://localhost:8080/relay`.
The config tested is [`02-assets/Caddyfile.spike`](02-assets/Caddyfile.spike). It's a
throwaway reference, not production config.

## What was tested

### 1. Access rules (curl matrix): all as intended
| Request | No cookie | With gate cookie |
|---|---|---|
| `/play/ABCD`, `/covers/*`, `/favicon.svg`, `/api/health` | 200 | 200 |
| `/join` (our public join box) | 200 | 200 |
| `/`, `/explore` | 302 → `/join` | 302 → `/games/` (launcher) |
| `/games/` (launcher) | 302 → `/join` | 200 |
| `/host/*`, `/editor/*`, `/login`, `/create`, `/mcp` | 302 → `/join` | 200 (Doot) |
| `/api/games`, other `/api/*` | 403 | 200 (Doot) |
| `/api/auth/get-session` | 200 `null` (answered by Caddy) | 200 (Doot) |
| wrong cookie value | 302 → `/join` | n/a |
| `/enter/<device key>` | 302 → `/games/` plus `Set-Cookie: dijo_gate=…` | same |
| `/enter/<wrong key>` | 302 → `/join` | n/a |

### 2. Relay behind a path prefix: works
`handle_path /relay*` strips the prefix and proxies the WebSocket. Upgrade returned
`101 Switching Protocols`. `@clasp-to/core` connects to `ws://host/relay` with no changes.

### 3. Full game through the gate: PASS (4 of 5 runs; the failure was a test-script race)
- The TV (1920x1080) opened `/enter/<key>`, landed on `/games/`, then hosted VoteBox.
- Two phones (390x844) had **no cookie** and joined via `/play/<CODE>`.
- All 6 rounds were revealed, with results on the TV and both phones.
- All three relay sockets went to `ws://localhost:8080/relay`.
- The one failure: the round auto-locked after both phones answered, and the script tried
  to click "Lock voting" just after it disappeared. Fixed in the script, not a gate or
  Doot problem.

### 4. A phone request the gate first blocked
Doot's layout calls `GET /api/auth/get-session` on every page, including `/play`. With the
first config it returned 403: harmless, but logged as an error on phones. Fix: Caddy
answers `null` for visitors without the cookie, so Doot's auth API stays closed to the
public. Re-probe: zero blocked requests from `/play` or `/join`.

### 5. Doot's own links are handled without editing Doot
- "Pick another game" (`/explore`, in about 7 host views) and "Home" / "Back to start"
  (`/`) go to the launcher with the cookie, or to `/join` without it.
- The TV's "Join at <domain> and enter the code" now works unchanged: typing the domain
  lands on `/join`.

## Measurements (one 6-round VoteBox game, TV plus 2 phones, cold browser caches)

| | TV | Each phone |
|---|---|---|
| Static (`/_nuxt`, covers, fonts): cacheable | about 1.55 MB | about 1.5 MB |
| Dynamic (HTML, API) | about 10 KB | about 20 KB |
| Relay traffic received | about 26 KB | about 55 KB |

**Server cost of the whole game:** CPU about 0.45 s over 37 s (Doot 0.09, relay 0.29,
Caddy 0.06), about 1% of one core. RAM: Doot about 100 MB, Caddy about 46 MB, relay about
11 MB, so **about 160 MB total**.

**What this means for e2-micro (D10):**
- **CPU:** fine. The e2-micro guarantees 0.25 vCPU sustained, and a game uses about 5% of
  that.
- **RAM:** about 160 MB of 1 GB.
- **Outbound traffic, worst case with no CDN:** 11 devices × about 1.6 MB plus relay is
  about 20 MB per game night, about 80 MB for 4 nights a month. That's under the 1 GB
  free allowance **even without Cloudflare caching**. With caching, the VM serves mostly
  dynamic and relay traffic (a few MB per night). Caching is a safety margin, not a
  requirement.
- **Not measured:** drawing and photo games (blobs fetched through `/api/rooms/*/blobs`),
  a cold Doot start on a slow core, and many phones at once.

## Known limits of the gate (accepted at this scale)
- The relay, `/play/*` and `/api/rooms/*` are public by design. Anyone with the relay URL
  and a room code can read that room (Doot's documented soft spot).
- The device key appears in the URL path, so it lands in Caddy and Cloudflare request
  logs. Accept it, or strip that path from logs.
- Shared-secret cookie, not per-user auth. Fine for one TV plus my devices.
