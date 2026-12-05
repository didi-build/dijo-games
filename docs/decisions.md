# Decision log

Newest decisions win over the PRD (v2, dated 2026-11-09). Each entry: decision, why,
evidence.

## Settled

### D1. Delivery: a TV app, not a USB stick (2026-12)
The TV opens the games from a TV app or shortcut (separate track). This repo is testable
on its own from a laptop browser plus phones.

### D2. Own CLASP relay, no external relay (2026-12-05)
Run `clasp-relay` (from `lumencanvas/clasp/deploy/relay`) on the same VM.
Flags: `--param-ttl 28800 --signal-ttl 28800` (Doot expects an 8 h TTL; the default is
1 h), no `--auth-port`.
**Evidence:** spike 01, a full VoteBox game (TV plus two phones) on a self-built relay,
with zero traffic to the public relay. **Consequence:** no fallback to the public relay
is needed.

### D3. Point Doot at the relay with `NUXT_PUBLIC_RELAY_URL` at runtime (2026-12-05)
`CLASP_RELAY_URL` is only read at build time. Verified on a production build.

### D4. One VM, about $6/mo class (2026-12-05)
Doot, relay, MinIO and Caddy on one 1 GB VM. Measured RAM: relay about 10 MB, Doot about
105 MB.

### D5. Domain: `dijo.didi.build`, Doot at the root (2026-12-05)
- Doot owns its root paths (`/play`, `/host`, `/api`, `/_nuxt`, and so on). It hard-codes
  about 70 root-absolute paths and has no base-path setting, so moving it under `/games`
  would mean patching Doot.
- `/relay` goes to the CLASP relay (Caddy strips the prefix and proxies the WebSocket).
  One host, one certificate.
- `/games` is our launcher.
- `/api` is Doot's. Any launcher API lives under `/games/api`.

### D6. Players land straight in the game lobby (2026-12-05)
The QR code opens `/play/<CODE>` (Doot already does this). The TV's "Join at <domain> and
enter the code" text gets changed so nobody is sent to the gated home page.

### D7. Object storage: MinIO on the same VM (2026-12-05)
Needed only for relay values over about 58 KB (drawing/photo galleries, big results) and
for editor image uploads. Text-only games don't need it.

### D8. Database: Doot's SQLite file on the VM (2026-12-05)
Zero setup; Doot supports it natively. Cloudflare D1 is not a drop-in replacement (Doot
speaks SQLite/libSQL). Back it up.
"Signed-in account" means one admin login on *my own* Doot instance (stored in the same
SQLite file), needed only to save custom games. Players never sign in.

### D9. v0 can ship without custom games (2026-12-05)
The built-in games need nothing saved. Custom games are a v1 goal before Christmas if time
allows.

## Open

| # | Question | Notes |
|---|---|---|
| O1 | Gate design | Allow-list: public = `/play/*`, `/api/rooms/*`, `/_nuxt/*`, static files, health, `/relay`. Secret URL to cookie to redirect. Changing the secret must not require a TV visit. |
| O2 | Fork Doot, or wrap it untouched? | D6 (join text) already needs a Doot edit. Forking costs upstream merges. |
| O3 | Where do launcher categories and tags come from, and how do they stay in sync? | Doot has a server-safe `catalog.ts` with the built-in game list. |
| O4 | How many custom games make v1 feel finished? | |
| O5 | Is Foreman on the critical path? | The PRD says "build starts after Foreman is up". Confirm. |
| O6 | Remote deploy (PRD spike 2) | VM plus Caddy, `wss://`, phones on cellular. Not yet run. |
| O7 | PRD v3 | Fold in D1 to D9 and retire the stick requirements. |
