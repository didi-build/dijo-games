# Spike 01: Doot architecture, own relay, and gate paths

> Superseded detail: the relay is now at the path `dijo.didi.build/relay`, not its own
> subdomain (decision D5 in `docs/decisions.md`). Local paths below refer to the research
> sandbox.

Date: 2026-12-05. Sources: `virgilvox/doot-games` @ 120cc83 (ARCHITECTURE.md, CLAUDE.md,
docs/, code), `lumencanvas/clasp` @ a78a96e (deploy/relay), and a local run of Doot.

## Answers

### (a) Can Doot point at my own relay? YES, proven live (see "Run 2" below).
- The browser picks the relay from Nuxt public runtime config `relayUrl`
  (`apps/web/nuxt.config.ts`), defaulting to `wss://relay.clasp.to`.
- CLASP ships a standalone relay: `lumencanvas/clasp/deploy/relay` (Rust).
  Image `ghcr.io/lumencanvas/clasp-relay:latest`, WebSocket on 7330, health on 7360.
  It lives in the same monorepo that publishes `@clasp-to/core@4.3.2`, the version Doot
  uses, which is a good sign for protocol compatibility.
- Doot's `docs/deploy.md` says "stand up a self-hosted relay and point `CLASP_RELAY_URL`
  at it". Doot's CLAUDE.md lists a self-hosted relay as a non-goal for *their* v1, so it is
  supported in principle but not tested by them.
- **Gotcha 1, the relay URL: use `NUXT_PUBLIC_RELAY_URL` at runtime (verified).**
  `CLASP_RELAY_URL` is read inside `nuxt.config.ts` at build time. Setting
  `NUXT_PUBLIC_RELAY_URL=ws://localhost:7330` on the *production build* at runtime made it
  serve `relayUrl:"ws://localhost:7330"`, so one image can target any relay.
- **Gotcha 2, TTL.** The relay's default `--param-ttl` is 3600 s (1 h). Doot publishes
  with an 8 h TTL. Run the relay with `--param-ttl 28800 --signal-ttl 28800` so a long
  game night doesn't lose room state.
- Run it without `--auth-port`. Doot connects anonymously.

### (b) URL paths (from `app/pages`, `server/api`, the Caddyfile)
Public, for players:
- `/play/<ROOM>`: join page and player room. No auth, no storage.
- `/api/rooms/<code>/blobs` and `/api/rooms/<code>/blobs/<id>`: phones upload and fetch
  large drawings and photos here.
- `/_nuxt/*` and static files (`/favicon.svg`, images): shared JS and CSS.
- `/api/health`, `/api/ready`, `/api/client-errors`: harmless, keep open.
- `/watch/<code>`: audience view. Open or gated, our choice.
- The relay: its own host, e.g. `wss://relay.<domain>`. It **must be public** (see c).

Gated, behind the secret:
- `/` (the home page lists games and links Explore and Create), `/explore`, `/create`,
  `/game/*`, `/g/*`, `/host/*`, `/editor/*`, `/decks*`, `/playlists`, `/mine`, `/saved`,
  `/u/*`, `/login`, `/account`, `/admin`, `/forgot-password`, `/reset-password`,
  `/connect`, `/oauth/*`, `/mcp`, `/.well-known/oauth-*`.
- `/api/*` except the public ones above, including `/api/auth/*` and `/api/games`.

**Gotcha 3, the join instruction points at `/`.** The host screen says "Join at
<domain> and enter the code", which sends players to the home page we plan to gate.
The QR goes straight to `/play/<CODE>`, which works. People typing the code need a
public entry point, for example a tiny join page of ours at `/` for visitors without
the secret cookie. This is a gate-design decision.

### (c) Does the browser talk to the relay directly? Yes.
The host page (TV) and every phone open their own WebSocket to the relay
(`HostRoom`, `PlayerRoom`, the probe in `play/[room].vue`). The app server is not in
the live path. Consequences:
- The relay has to be reachable by anyone with a room code, so the gate can't cover it.
- Live game traffic doesn't touch Caddy's path gate at all. The gate only protects pages
  and APIs.
- Accepted soft spot, documented by Doot: someone who knows the relay URL and a room code
  can read that room's relay values. Fine at our scale.

### (d) Sign-in and sessions
- better-auth with httpOnly sealed cookies, served under `/api/auth/*`. Cookies are
  host-only. Saving a game needs a session. Hosting and playing never do.
- An admin account works inside the gate as long as `/login` and `/api/auth/*` are
  reachable once the gate cookie is set. No conflict.

## Also answered
- **S3 versus SQLite:** game definitions are SQLite only. Object storage (`SPACES_*`, any
  S3-compatible store, e.g. MinIO on the same VM) is used for (1) image uploads in the
  editor and (2) ephemeral blobs, meaning relay values over about 58 KB, such as
  drawing/photo galleries and big results screens. **Text-only games don't need it.**
  Drawing and photo games (Sketch Spot, Doodle Chain, photovote) can fail at results in a
  lively room without it ("Ephemeral storage is not configured", 501).
- **Database file:** `.data/doot.sqlite` in dev (the folder must exist, otherwise a 500
  error). Production uses `DATABASE_URL`.

## Local run (what I actually did)
- `pnpm install` and `pnpm dev` worked (Node 22, pnpm 10.10). After creating `.data/`,
  every route answered 200: `/`, `/explore`, `/create`, `/login`, `/host/quip-clash`,
  `/play/ABCD`, `/api/games`, `/api/health`.
- In headless Chromium, `/host/votebox` rendered the lobby, minted room code `3UU7`, and
  showed the QR and the join link `/play/3UU7`. It then tried `wss://relay.clasp.to` and
  failed **because this sandbox's proxy blocks WebSocket upgrades**, not because of Doot.
- Run 1 couldn't finish a game (the public relay was unreachable from this sandbox). Run 2
  below used my own relay instead.

## Run 2: own relay, full game (PASS)
- Built `clasp-relay` from `lumencanvas/clasp/deploy/relay` (`cargo build --release`,
  2.5 min). Ran it as `clasp-relay --ws-port 7330 --health-port 7360 --param-ttl 28800
  --signal-ttl 28800`, with no auth.
- Ran the Doot **production build** (`node .output/server/index.mjs`) with only
  `NUXT_PUBLIC_RELAY_URL=ws://localhost:7330` and `SESSION_PASSWORD` set.
- Playwright: a TV-sized host (1920x1080) plus two phones (390x844, "Kojo" and "Diadem")
  played a full VoteBox game (room TCR8, 6 rounds). Both phones joined, locked in answers,
  and every round revealed. Final results showed on the TV ("Diadem & Kojo tie for the
  win") and on each phone (personal result plus leaderboard).
- Every relay socket went to `ws://localhost:7330/`, none to the public relay. No relay
  errors.
- Memory after the game: relay **about 10 MB**, Doot Node server **about 105 MB**. A
  1 GB VM fits Doot, the relay, MinIO and Caddy.
- Test script limitation: it only answers choice rounds, so the rating rounds got no
  answers ("0 ratings cast"). This is not a Doot problem.
- Still untested: phones on cellular over `wss://` behind Caddy (that's PRD spike 2,
  remote deploy), and drawing games with MinIO blobs.

## What this means for the PRD
- Spike 1 ("Own relay") **passed**. The relay-fallback question is no longer urgent: the
  own relay works, so "no external relay" can stand.
- The gate is an allow-list: public = `/play/*`, `/api/rooms/*`, `/_nuxt/*`, static
  files, health. Everything else needs the secret. The relay sits on its own public host.
