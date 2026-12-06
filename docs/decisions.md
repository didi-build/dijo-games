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

### D6. Players land straight in the game lobby (2026-12-05, updated 2026-12-06)
The QR code opens `/play/<CODE>` (Doot already does this). **No Doot edit is needed for
the typed path:** "Join at dijo.didi.build and enter the code" sends players to `/`, which
the gate redirects to our public `/join` box when there's no cookie (spike 02).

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

### D11. Gate: device-key link to a gate cookie, enforced in Caddy (2026-12-06, was P1)
Evidence: spike 02 (curl matrix plus a full game through the gate).
- **Entry:** the TV app opens `https://dijo.didi.build/enter/<device key>`. Caddy sets
  `dijo_gate=<gate token>` (HttpOnly, Secure, SameSite=Lax, 1 year) and redirects to
  `/games/`.
- **Two secrets, so rotation needs no TV visit:**
  - The **gate token** (cookie) can be rotated server-side at any time. The TV opens its
    `/enter` link on every launch, so it picks up the new cookie by itself.
  - **Device keys** are long-lived, one per device (TV, my phone, my laptop), so one can be
    revoked without touching the others. Changing the TV's key is a TV-app config change
    (TV track).
- **Public allow-list:** `/play/*`, `/api/rooms/*`, `/_nuxt/*`, `/covers/*`, `/audio/*`,
  `/favicon.svg`, health endpoints, `/relay`, `/join`.
- **No cookie:**
  - pages redirect to `/join`;
  - other `/api/*` returns 403;
  - `/api/auth/get-session` gets `null` from Caddy (Doot asks on every page).
- **With the cookie:** Doot's `/` and `/explore` redirect to the launcher. Everything else
  passes through to Doot.
- **Secrets live in VM env vars**, never in this repo.
- **Why Caddy and not a Cloudflare Worker:** one place to test, and it runs the same
  locally and in production. Cloudflare stays a dumb proxy and cache.

### D12. Wrap Doot, don't fork it (2026-12-06, was P2)
- Build Doot **from upstream at a pinned commit** with its own Dockerfile, configured only
  by env vars (`NUXT_PUBLIC_RELAY_URL`, `SPACES_*` → R2, `DATABASE_URL`, `SESSION_PASSWORD`,
  `PUBLIC_BASE_URL`).
- All UX adjustments go in Caddy (redirects) and our launcher. Spike 02 showed that every
  change needed so far (join text, "Home", "Pick another game", hiding Explore/Create)
  works without touching Doot.
- **Escape hatch:** if something truly needs Doot code, keep it as a small `patches/*.patch`
  applied at build time on top of the pinned commit. No long-lived fork branch.
- **Why:** no merge burden, upstream fixes are a one-line pin bump, and our code stays in
  our repo.

### D13. Launcher catalog: Doot's data plus our overlay file (2026-12-06, was P3)
- **From Doot, at the pinned commit:** `id`, name, description, `minPlayers`, `maxPlayers`,
  cover `/covers/<id>.jpg`, host link `/host/<id>`.
- **From us, `catalog/games.yaml`:** category, tags, featured order, hidden, optional blurb
  or player override. Custom games point at a saved Doot game (`/host/g/<savedId>`) and are
  featured first.
- **Sync guard (build/CI):** fail if a visible Doot game has no overlay entry, or an
  overlay entry names an unknown id.
- **Hidden:** `retro-arcade`, `pit-party` and the building-block types. That leaves 28
  games, none hidden by choice.
- **One shelf per game** (no game in two rows).
- **Categories (chosen on the review page, then refined):**

| Category | Games |
|---|---|
| Laughs | quip-clash, mad-libs, backronym, open-mic, circuit-cypher, story-chain |
| Quiz | what-you-didnt-know, type-the-answer, survey, quiz-or-die, categories |
| Guess & bet | ballpark, over-under, wager |
| Bluff & deduce | fib-finder, faker, wavelength |
| Draw | sketch-spot, doodle-chain |
| Read the room | split-room, hivemind, most-likely, would-you-rather, spectrum, tier-list, truth-or-share |
| Host-led | bingo, call-it |

Locked 2026-12-06. Trivia is split into Quiz and Guess & bet (was O9). Spectrum moved from
Bluff & deduce to Read the room: it's a crowd-consensus dial with no hidden information.
Wavelength (secret target plus a clue) stays in Bluff & deduce.

### D14. Player-count filter in the launcher (2026-12-06)
Alongside the categories, the launcher can filter to games that fit the number of people
playing.
- **Data:** every game has `minPlayers` from Doot. Only `quiz-or-die` sets a maximum (10).
  Doot has no hard room cap (built for 100+ phones; the host can set an optional soft cap).
- **Rule:** with N players, show games where `minPlayers <= N <= maxPlayers` (no max means
  no limit).
- **Overlay may override** `minPlayers`, and may add a "best with" range, where Doot's
  technical minimum isn't the fun minimum (for example a bluffing game that technically
  starts at 3).
- **UI (was O10):** a row of chips that works with a TV remote: Any · 2 · 3 · 4 · 5–8 · 9+.

### D15. Launcher stack: Vite + Vue 3 + TypeScript, static build (2026-12-06, was P4)
- Built to static files that Caddy serves at `/games/` behind the gate.
- **Why:** same stack as Doot, no server needed, and Vitest plus Playwright for logic and
  remote-navigation tests.
- **Rejected:** a framework with a server; vanilla TS.

## Proposed (awaiting approval)

### P5. TLS between Cloudflare and the VM: origin certificate, Full (strict) (2026-12-06, for O8)
- Caddy serves a **Cloudflare Origin CA certificate** for `dijo.didi.build` only
  (`DIJO_TLS=origin`, already the default in `deploy/compose.prod.yaml`). It's valid for 15
  years and needs no renewal job.
- SSL mode **Full (strict)**, set for this host only with a Cloudflare Configuration Rule, so
  other `didi.build` sites keep their own mode. The same rule turns off Browser Integrity
  Check, Rocket Loader and Email Obfuscation.
- Google's firewall lets 80/443 in **only from Cloudflare's IP ranges**.
- **Why not Caddy ACME:** behind the proxy only the HTTP-01 challenge works, and only
  through Cloudflare. That adds a renewal that can fail silently, for no gain.
- **Why not Cloudflare Tunnel:** it doesn't remove the paid IPv4 address (see P6). It also
  needs a `cloudflared` service and compose changes. Revisit with P6.
- **Evidence:** Cloudflare docs on
  [Origin CA](https://developers.cloudflare.com/ssl/origin-configuration/origin-ca/)
  (free on all plans; recommended when the origin only gets proxied traffic),
  [Full (strict)](https://developers.cloudflare.com/ssl/origin-configuration/ssl-modes/full-strict/)
  and the
  [Configuration Rules settings](https://developers.cloudflare.com/rules/configuration-rules/settings/)
  (an SSL setting per host; 10 rules on the free plan). Steps are in `docs/runbook-t6.md`,
  phase 4.

### P6. Amend D10: the free e2-micro's public IPv4 address costs about $3.65/month (2026-12-06)
- **Finding:** Google bills external IPv4 addresses on VMs at **$0.005/hour**, static or
  ephemeral. The free tier covers only **1 hour a month**, with no exception for the free
  e2-micro. That's about $3.65/month. External IPv6 is free. Cloud NAT would cost more
  (about $1 gateway plus $3.65 IP plus $0.045/GiB). Source:
  [VPC network pricing](https://cloud.google.com/vpc/network-pricing) (read 2026-12-06),
  [Cloud NAT pricing](https://cloud.google.com/nat/pricing).
- **Proposal, Path A (go live, Dec 14):** keep a static IPv4 address, as T5's pipeline
  expects. The $300 free-trial credit pays for it for 90 days, so it's **$0 out of pocket
  until about early March 2027**, then about $3.65/month. Upgrade the billing account to
  paid at signup, so the VM doesn't stop when the trial ends (the credit is kept). Budget
  alert at $5. This is what `docs/runbook-t6.md` does.
- **Proposal, Path B (true $0, after Christmas, needs a spike):** dual-stack VM with
  **external IPv6 only**, Cloudflare proxying an `AAAA` record. GHCR has no IPv6 and GitHub
  runners have no IPv6 (third-party reports), so:
  - images move to **Artifact Registry** in the VM's region (0.5 GB free; same-region
    transfer free; reached via Private Google Access);
  - deploys SSH through **IAP TCP forwarding** (no charge), with GitHub Workload Identity
    Federation.

  That rewrites T5's deploy job. Expected cost $0 if the images stay under 0.5 GB with a
  cleanup policy.
- **Decide:** accept Path A for v0 (about $11 of credit used by March, then $3.65/month),
  and whether Path B is worth a January spike.

### P7. Backups: our nightly job to a private R2 bucket; Doot's built-in backup off (2026-12-06, T7; would become D16)
- **What:** `backup-db.sh` (systemd timer, ~04:00) runs `deploy/ops/backup.mjs` in a one-off
  container of the live Doot image: `VACUUM INTO` through Doot's own libSQL (upstream's
  proven method), `integrity_check`, gzip, upload to `backups/doot-<UTC stamp>.sqlite.gz` in
  a **separate private bucket** with its own bucket-scoped R2 token (`BACKUP_*`), read-back
  check, keep the newest 14. Doot runs with `DOOT_BACKUP_DISABLED=1`.
- **Why:** Doot's built-in backup (hourly, same plugin) writes to Doot's `SPACES_BUCKET`,
  which serves editor images publicly, under timestamped (guessable) keys, and has no
  retention (upstream's own docs report 3,341 piled-up snapshots). R2 has no per-object
  ACL, so a backup with accounts and password hashes must not share a public bucket.
  A dedicated token also means Doot's key can't delete backups.
- **Rejected:** Litestream (libSQL WAL, see upstream docs); raw file copies of the live DB;
  an extra backup image (the Doot image already has Node and libSQL); a bucket lifecycle
  rule alone (fine as a second net, but no integrity check or "newest N" guarantee).

## Open

| # | Question | Notes |
|---|---|---|
| O1 | ~~Gate design~~ | **Closed by D11.** |
| O2 | ~~Fork Doot, or wrap it untouched?~~ | **Closed by D12 (wrap).** |
| O3 | ~~Where do launcher categories and tags come from?~~ | **Closed by D13.** |
| O4 | How many custom games make v1 feel finished? | |
| O5 | ~~Is Foreman on the critical path?~~ | **Closed by D10:** no. The games don't run on the Foreman cluster. |
| O6 | Remote deploy (PRD spike 2) | Routing, gate and `/relay` already proven locally (spike 02). Still to do: e2-micro plus Cloudflare, TLS, `wss://` through the proxy, phones on cellular, R2 blobs. Blocked on the GCP account. Steps: `docs/runbook-t6.md`; results go in `docs/spikes/03-live.md`. |
| O7 | ~~PRD v3~~ | **Done 2026-12-06:** the PRD doc has a "v3 update" table at the top covering D1 to D14. The older text below it stays as history. |
| O8 | TLS between Cloudflare and the VM | Cloudflare origin certificate versus Caddy ACME, with "Full (strict)" mode. Decide during O6. **Proposed: P5** (origin certificate). |
| O9 | ~~Split Trivia~~ | **Closed by D13:** Quiz plus Guess & bet. |
| O10 | ~~Player filter UI~~ | **Closed by D14:** chip row. |
