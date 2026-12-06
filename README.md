# dijo-games

The games half of a Christmas gift for Kojo: a private, self-hosted party-game night.
The TV opens a Netflix-style games launcher, someone picks a game, and friends join from
their phones with a QR code or room code.

Hard deadline: **December 25, 2026.**

> Status: **architecture decided, build plan ready** (2026-12-06). See
> [`docs/decisions.md`](docs/decisions.md) and [`docs/build-plan.md`](docs/build-plan.md).

## Scope

**In scope (this repo)**
- Self-hosting [Doot](https://github.com/virgilvox/doot-games) (MIT), the party-game web app.
- My own [CLASP](https://github.com/lumencanvas/clasp) relay for live game state. No
  public relay.
- A Netflix-style launcher in front of Doot: categories, tags, Surprise Us!, game cards
  (description, player count, one-click host). Library = Doot's built-in games plus my
  custom games, with mine featured first.
- An access gate. Only joining a game is public. The launcher, hosting, the builder and
  Doot's own pages need a secret.
- Deployment to one free Google Cloud VM behind Cloudflare, updated remotely. I push, and
  the TV picks up changes without anyone visiting. Target cost: $0/month.

**Out of scope (here)**
- The TV launcher app / home screen on Kojo's LG TV or a streaming box. That's a separate
  track. Its contract with this repo is one stable URL (see below).
- Offline play, retro or fast-input games, and distribution beyond Kojo.

## Architecture (current)

```
 TV (host screen)            phones (players)
   │  https                     │  https: QR -> /play/<CODE>
   ▼                            ▼
 ┌──────── Cloudflare (DNS, proxy, CDN for /_nuxt/*), free ───────────────┐
 └────────────────────────────────────────────────────────────────────────┘
                               │
 ┌──────────── dijo.didi.build (Caddy on GCP e2-micro, free) ─────────────┐
 │ /enter/<key>  TV entry: sets gate cookie -> /games/                    │
 │ /games/*   launcher (ours)        gated                                │
 │ /join      join box (ours)        public: for players who type the URL │
 │ /relay     CLASP relay (wss)      public: TV and phones connect here   │
 │ /play/*    Doot join + lobby      public                               │
 │ /api/rooms/*  Doot blobs          public (drawings/photos from phones) │
 │ /_nuxt/*   Doot assets            public                               │
 │ everything else (Doot host, editor, login, API)   gated                │
 └────────────────────────────────────────────────────────────────────────┘
        │                       │
   Doot (Nuxt, Node)      clasp-relay (Rust)
        │
        ├── SQLite file on the VM (accounts + custom games), backed up
        └── Cloudflare R2 (S3: big play blobs, image uploads)
```

- **Live game state never touches the Doot server.** The TV and phones talk to the relay
  directly. Doot serves pages and stores saved games.
- **One free VM** (Google Cloud e2-micro, 1 GB). Measured: relay about 10 MB, Doot about
  105 MB RAM during a game. Cloudflare caches static assets to stay inside the free
  outbound-traffic limit. Target cost: $0/month.
- **Doot runs at the root of the domain**, because it hard-codes its paths. Our own pieces
  (the launcher, the relay) live under prefixes.

## Run locally

Needs Docker, Node 22 and pnpm 10.
```sh
cp deploy/.env.example deploy/.env          # dummy values work locally; never commit .env
docker compose -f deploy/compose.yaml up -d --build --wait   # http://localhost:8080
scripts/smoke-gate.sh                       # gate matrix (D11)
pnpm install && node scripts/smoke-game.mjs # full VoteBox game through the gate
node scripts/smoke-v0.mjs                   # v0 loop: launcher -> host -> phones -> back
```
TV entry: `http://localhost:8080/enter/<DIJO_KEY_TV>` (the launcher, built into the Caddy image).
Behind a TLS-intercepting proxy, build with `deploy/local/build-behind-proxy.sh`. Screenshots land in `test-results/`.

## Contract with the TV track

The TV app opens one stable URL, `https://dijo.didi.build/enter/<device key>`, on every
launch. The server swaps it for a gate cookie and redirects into the launcher. The cookie
token can be rotated server-side without touching the TV; the device key changes only if
it's revoked. (Proposal P1, proven locally in spike 02.)

## Docs

- [`docs/decisions.md`](docs/decisions.md): decision log (settled and open).
- [`docs/build-plan.md`](docs/build-plan.md): v0 build plan; each task is a ready-to-paste
  agent prompt.
- [`docs/ops.md`](docs/ops.md): CI/CD, deploy, rollback and logs on the VM.
- [`CLAUDE.md`](CLAUDE.md): rules for coding agents in this repo.
- [`docs/spikes/01-doot-architecture-and-own-relay.md`](docs/spikes/01-doot-architecture-and-own-relay.md):
  Doot's routes, the relay, and a full game played on my own relay (passed).
- [`docs/spikes/02-gate-and-relay-path.md`](docs/spikes/02-gate-and-relay-path.md):
  the access gate and `/relay` behind Caddy, a full game through the gate, and
  CPU/RAM/traffic measurements (passed).
- Product requirements: "Game Night Stick: PRD v2" (Claude Doc). Partly stale; this repo's
  decision log wins where they differ.
