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

### D4. One small VM (2026-12-05; host chosen in D10)
Doot, relay and Caddy on one 1 GB VM. Measured RAM: relay about 10 MB, Doot about 105 MB.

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

### D7. Object storage: Cloudflare R2 (2026-12-06, replaces "MinIO on the VM")
Needed only for relay values over about 58 KB (drawing/photo galleries, big results) and
for editor image uploads. Text-only games don't need it. Doot talks to storage through the
S3 interface (`SPACES_*` env vars, aws4fetch), which R2 supports, so this is
configuration, not code. It keeps the free VM lean and puts blobs and backups off its disk.

### D8. Database: Doot's SQLite file on the VM (2026-12-05)
Zero setup; Doot supports it natively. Cloudflare D1 is not a drop-in replacement (Doot
speaks SQLite/libSQL). Back it up.
"Signed-in account" means one admin login on *my own* Doot instance (stored in the same
SQLite file), needed only to save custom games. Players never sign in.

### D9. v0 can ship without custom games (2026-12-05)
The built-in games need nothing saved. Custom games are a v1 goal before Christmas if time
allows.

### D10. Hosting: Google Cloud free tier, with Cloudflare in front (2026-12-06)
- **Goal:** $0/month. The $6/mo VM was the cost to avoid.
- **Server:** one Google Cloud `e2-micro` in a free-tier US region (1 GB RAM, 30 GB disk,
  1 GB/month outbound). It runs Doot, the relay and Caddy, the exact stack proven in spike
  01. Needs a billing account with a card; stays $0 within the limits.
- **Cloudflare (free plan):** DNS for `didi.build`, proxy in front of `dijo.didi.build`
  (it carries WebSockets), CDN caching of Doot's hashed static assets (`/_nuxt/*`) to keep
  outbound traffic well under 1 GB/month, and R2 (D7). Never cache HTML or anything gated.
- **Rejected:**
  - Cloudflare Workers for Doot/relay: the relay is a long-lived Rust WebSocket server, and
    Doot needs native SQLite and argon2. That would be a rewrite and a deep fork.
  - My k8s cluster: reserved for Foreman-managed projects, and Foreman isn't ready.
  - Oracle Always Free: idle-VM reclaim and capacity problems.
  - Render-style free tiers: they sleep and have no persistent disk.
  - Fly.io: no free tier.
- **To verify at signup:** current e2-micro free-tier terms (eligible regions, outbound
  traffic allowance). Free tiers change.
- **Consequence:** Foreman isn't on the critical path (closes O5).

## Open

| # | Question | Notes |
|---|---|---|
| O1 | Gate design | Allow-list: public = `/play/*`, `/api/rooms/*`, `/_nuxt/*`, static files, health, `/relay`. Secret URL to cookie to redirect. Changing the secret must not require a TV visit. |
| O2 | Fork Doot, or wrap it untouched? | D6 (join text) already needs a Doot edit. Forking costs upstream merges. |
| O3 | Where do launcher categories and tags come from, and how do they stay in sync? | Doot has a server-safe `catalog.ts` with the built-in game list. |
| O4 | How many custom games make v1 feel finished? | |
| O5 | ~~Is Foreman on the critical path?~~ | **Closed by D10:** no. The games don't run on the Foreman cluster. |
| O6 | Remote deploy (PRD spike 2) | e2-micro plus Caddy behind Cloudflare, `wss://` through the proxy, phones on cellular, R2 blobs. Not yet run. |
| O7 | PRD v3 | Fold in D1 to D10 and retire the stick requirements. |
| O8 | TLS between Cloudflare and the VM | Cloudflare origin certificate versus Caddy ACME, with "Full (strict)" mode. Decide during O6. |
