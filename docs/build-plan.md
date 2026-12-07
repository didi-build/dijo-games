# Build plan (v0)

> **Historical.** This was the plan for the cloud-hosted v0. Hosting moved to the TV (D16)
> and the launcher went native (D17); the cloud and web-launcher code is removed. Kept as a
> record of how the work was split.

Written 2026-12-06. Deadline **2026-12-25**. Every task below is a self-contained prompt for
a coding agent. Paste the whole task, including **Shared context**, into a fresh session on
this repo.

**v0 definition of done:** someone opens the TV app, picks a game from the launcher, friends
join by QR, the game finishes, and "Pick another game" returns to the launcher. Everything
runs on `dijo.didi.build` for $0/month. Custom games are v1 (O4) and get their own plan.

## Order and dependencies

```
 T1 Repo + deploy bundle (local) ──┐
 T2 Catalog data + sync check ─────┼──► T4 Launcher in the bundle, full e2e ──► T5 CI/CD to GHCR
 T3 Launcher UI (mock data ok) ────┘                                              │
                                                                                 ▼
 [you] Google Cloud account ────────────────────────────────► T6 Server bring-up (spike 2)
                                                                                 │
                                                                                 ▼
                                                     T7 Backups + ops ──► T8 Playtest + freeze
 R1 TV-browser check (TV track, as early as possible) ── feeds T3/T4 if the TV's browser is old
```

T1, T2 and T3 can run **in parallel**: T3 works against a mock catalog until T2 lands.
Only T6 needs you.

| Target date | Milestone |
|---|---|
| Dec 9 | T1, T2, T3 merged |
| Dec 11 | T4 (full local e2e) and T5 (images in GHCR) |
| Dec 14 | T6 live on `dijo.didi.build` (needs the GCP account by about Dec 12) |
| Dec 16 | T7 backups and ops |
| Dec 17–21 | Playtests, fixes, v1 custom games if there's time |
| Dec 22 | **Freeze**: only fixes after this |

## Parallel run of T1–T3: branches and file ownership

Each task runs on its own branch from `main` and touches only the paths it owns. Shared
groundwork is already on `main`: root `package.json`, `pnpm-workspace.yaml` (lists
`catalog`, `launcher`), `.gitignore`, `.nvmrc`, `catalog/contract.ts`, and the launcher
fixture.

| Task | Branch | Owns (may create or edit) | Must not touch |
|---|---|---|---|
| T1 | `t1-deploy` | `deploy/**`, `scripts/smoke-*`, `.github/workflows/smoke.yml`, the README "Run locally" section | `catalog/**`, `launcher/**` |
| T2 | `t2-catalog` | `catalog/**` (keep `contract.ts` compatible), `.github/workflows/catalog.yml` | `launcher/**`, `deploy/**` |
| T3 | `t3-launcher` | `launcher/**`, `.github/workflows/launcher.yml` | `catalog/**` (import `catalog/contract.ts` read-only), `deploy/**` |

Root `package.json` scripts: add only a delegating script for your own package, if
anything. Conflicts there are resolved at merge.

## Decision this plan needed (now D15, approved 2026-12-06)

**D15: launcher stack is Vite + Vue 3 + TypeScript (strict), built to static
files that Caddy serves at `/games/`.**
- **Why:** it's the same stack as Doot (one mental model), it builds to plain static files,
  and it has a good test story (Vitest for logic, Playwright for keyboard/remote e2e).
- **Rejected:** a framework with a server (nothing needs one); vanilla TS (more hand-rolled
  focus and state code for a rows-of-cards UI).

---

## Shared context (paste this above every task)

> **Project.** `dijo-games` is a private party-game night: a TV opens a
> Netflix-style launcher at `https://dijo.didi.build/games/`, someone picks a party game, and
> friends join from phones by QR. Games are provided by **Doot** (github.com/virgilvox/doot-games,
> MIT), self-hosted and **never forked**. Live game state goes through our own **CLASP relay**.
>
> **Read first:** `CLAUDE.md`, `docs/decisions.md` (D1–D15 are binding), and
> `docs/spikes/01-*.md` and `docs/spikes/02-*.md` (proven configs and measurements).
>
> **Proven facts (do not re-research):**
> - **Doot:** pinned commit `120cc83c7f3b915036b4b38210b4c4e2baa7fcd2`. Build with its own
>   `docker/Dockerfile`.
>   - It reads the relay URL from **`NUXT_PUBLIC_RELAY_URL` at runtime**; `CLASP_RELAY_URL`
>     is build-time only and must not be relied on.
>   - It needs `SESSION_PASSWORD`. SQLite is the database (folder must exist). S3-compatible
>     storage comes via `SPACES_*` env vars (we use Cloudflare R2).
>   - It hard-codes root paths (`/play`, `/host`, `/api`, `/_nuxt`, `/covers`), so it runs at
>     the domain root.
> - **Relay:** `lumencanvas/clasp`, pinned commit `a78a96e2c96e2b638a41fa5ff6931890157a02df`,
>   crate `deploy/relay` (`clasp-relay` 4.5.0). Run as
>   `clasp-relay --ws-port 7330 --health-port 7360 --param-ttl 28800 --signal-ttl 28800`,
>   with no auth. It sits behind Caddy at `/relay` (prefix stripped).
> - **Gate (D11):** see `docs/spikes/02-assets/Caddyfile.spike` for the proven routing.
>   - Secrets come from env and are never committed.
>   - Public: `/play/*`, `/api/rooms/*`, `/_nuxt/*`, `/covers/*`, `/audio/*`, `/favicon.svg`,
>     health endpoints, `/relay`, `/join`.
>   - `/enter/<device key>` sets cookie `dijo_gate` and redirects to `/games/`.
>   - Without the cookie: pages redirect to `/join`, `/api/*` returns 403, and
>     `/api/auth/get-session` gets `null` from Caddy.
>   - With the cookie: `/` and `/explore` redirect to `/games/`.
> - **Measured cost** of one 6-round game with a TV plus 2 phones: about 0.45 CPU-s, about
>   160 MB RAM total, about 1.6 MB of static files per device, and tens of KB of relay
>   traffic.
>
> **Environment caveat:** in cloud agent sessions the Docker daemon is not started by
> default (start it with `dockerd` in the background). Docker Hub may answer 429, so pull
> base images via `mirror.gcr.io/library/<image>` (make the registry a build arg, defaulting
> to Docker Hub). Builds that fetch from the network need the agent proxy: use
> `--network host` and the CA bundle (`/root/.ccr/README.md`). Anything Docker-based must
> also run in **GitHub Actions**.
> Chromium for Playwright may be preinstalled at `/opt/pw-browsers/chromium`.
>
> **Ground rules:** small, readable modules; no Doot edits (use Caddy or the launcher); no
> secrets in git; every task ends with its verification passing and a short note in
> `docs/` if it changes or adds a decision.

---

## T1. Repo scaffold and local deploy bundle

**Goal.** `docker compose up` brings up Doot, the relay and Caddy (with the D11 gate)
locally. A scripted smoke test plays a full game through the gate.

**Why.** Everything else plugs into this bundle. It turns spikes 01 and 02 into
reproducible config.

**Scope**
- **In:**
  - repo layout;
  - `deploy/` (compose, Caddyfile, Dockerfiles, `.env.example`);
  - `scripts/smoke-game.mjs`;
  - a CI workflow that runs the smoke test.
- **Out:** the launcher UI (Caddy serves a placeholder at `/games/`), the cloud server and
  R2 (local runs have no object storage).

**Approach**
1. **Layout:** `deploy/`, `launcher/` (empty for now), `catalog/`, `scripts/`, `docs/`.
   Root `package.json` with pnpm workspaces, Node 22, pnpm 10.
2. **`deploy/doot/Dockerfile`:** clone Doot at the pinned commit and build it with Doot's
   own Dockerfile stages (or a thin wrapper around them). The commit is a build arg with
   the pinned default.
3. **`deploy/relay/Dockerfile`:** multi-stage Rust build of `deploy/relay` at the pinned
   CLASP commit, with a slim runtime image. (`ghcr.io/lumencanvas/clasp-relay` exists, but
   only the source build at that commit is proven.)
4. **`deploy/Caddyfile`:** production version of `Caddyfile.spike`.
   - Site address and TLS come from env, so local can use `:8080` with `auto_https off`.
   - Device keys: `DIJO_KEY_TV` and `DIJO_KEY_ADMIN` (two matchers, so either can be
     revoked).
   - Cookie: `DIJO_GATE_TOKEN`, with `Secure` when serving HTTPS.
   - Keep the comments that explain each rule.
5. **`deploy/compose.yaml`:** services `doot`, `relay`, `caddy`.
   - Named volume for Doot's SQLite data.
   - `restart: unless-stopped` and healthchecks (Doot `/api/health`, relay `:7360/healthz`).
   - Only Caddy publishes ports.
   - Env from `deploy/.env` (git-ignored); `deploy/.env.example` documents every variable
     with a dummy value.
6. **`scripts/smoke-game.mjs`:** port `docs/spikes` run 2 into the repo.
   - Playwright; the TV (1920x1080) enters via `/enter/$DIJO_KEY_TV`, hosts VoteBox, two
     phones (390x844, no cookie) join `/play/<CODE>`, and every round is played to final
     results.
   - Handle auto-lock: re-check "Lock voting" right before clicking. Assert every relay
     socket URL ends with `/relay`.
   - Also include the curl matrix from spike 02 as `scripts/smoke-gate.sh`.
7. **`.github/workflows/smoke.yml`:** build the images, write a throwaway `.env`, run
   `compose up -d`, wait for health, then run `smoke-gate.sh` and `smoke-game.mjs`. Upload
   screenshots as artifacts.

**Constraints:** no Doot or relay source changes; no secrets in git; Caddy is the only
public entry.

**Done when**
- the CI workflow is green: the gate matrix gives all expected codes and the game reaches
  results on the TV and both phones;
- `README.md` has a 5-line "run locally" section;
- `docs/decisions.md` is unchanged, or notes any deviation.

---

## T2. Catalog data and sync check

**Goal.** A build step produces `catalog.json` for the launcher by merging Doot's game data
(at the pinned commit) with our overlay `catalog/games.yaml`. A check fails the build if
they drift apart.

**Why.** D13 and D14: shelves and player filters must come from data, stay true to Doot,
and survive Doot version bumps.

**Scope**
- **In:**
  - `catalog/games.yaml` (D13 shelves exactly);
  - an extractor for Doot data;
  - the merge, its JSON schema and the sync check;
  - unit tests.
- **Out:** UI, and custom games (leave a typed slot for them).

**Approach**
1. **Extractor:** Doot's server-safe `packages/games/src/catalog.ts` has
   id/name/description/flagship but **no player counts**. Manifests (with
   `minPlayers`/`maxPlayers`) live in `registry.ts`, which imports `.vue` files.
   - Doot's own Vitest config already loads the Vue plugin, and `catalog.test.ts` imports
     `builtinPlugins` from `./registry`.
   - So: check out Doot at the pinned commit, drop a tiny Vitest file into
     `packages/games/src/` that imports `builtinPlugins` and writes
     `{id, name, description, minPlayers, maxPlayers, flagship}` as JSON, and run it with
     Doot's Vitest.
   - Also list the files in `apps/web/public/covers/`.
   - Commit the result as `catalog/doot-games.snapshot.json`, with the Doot commit and the
     cover list recorded inside it.
   - **Do not regex-parse TypeScript.**
2. **Overlay `catalog/games.yaml`:** one entry per visible game: `id`, `shelf`, optional
   `featured` (int order), `tags`, `blurb`, `minPlayers` override, `bestWith: [min,max]`.
   - Shelves, in display order: Laughs, Quiz, Guess & bet, Bluff & deduce, Draw, Read the
     room, Host-led.
   - Use exactly the D13 table.
   - A `hidden` list: `retro-arcade`, `pit-party` and the non-flagship building blocks.
3. **Merge → `catalog/dist/catalog.json`** (shape: `catalog/contract.ts`, v1): for each game, `id`, name, blurb or
   description, shelf, tags, featured, players `{min, max|null, bestWith|null}`,
   `cover: "/covers/<id>.jpg"`, `host: "/host/<id>"`.
   - Shelves array in order. Typed with a TS type and a JSON Schema (or Zod).
4. **Sync check (`pnpm catalog:check`):** fail if
   - a visible flagship is missing from the overlay;
   - an overlay id is unknown or hidden;
   - a shelf is unknown;
   - a cover file is missing in the Doot snapshot's asset list.

   It prints a clear diff. Run it in CI.
5. **Unit tests:** merge precedence (an overlay override beats Doot), the player filter
   predicate (`min <= n <= (max ?? Infinity)`, honouring the override), and check failures.

**Done when**
- `pnpm catalog:build && pnpm catalog:check` is green and produces 28 games on 7 shelves
  matching D13;
- deleting an overlay entry makes the check fail with a readable message;
- tests pass in CI.

---

## T3. Launcher UI (TV-first)

**Goal.** A static Vite + Vue 3 + TS app (D15) at `/games/` that a TV remote can drive.

**Why.** It's the face of the product. It's used from a sofa with a D-pad, not a mouse.

**Scope**
- **In:**
  - shelves (horizontal rows of cover cards);
  - a featured hero;
  - player chips;
  - Surprise Us!;
  - a game detail panel with **Host**;
  - keyboard and remote navigation;
  - responsive laptop and phone layout for testing.
- **Out:** auth (Caddy does it), editing, custom-game creation.

**Behaviour**
- **Data:** load `catalog.json` (relative URL; base path `/games/`), typed by
  `catalog/contract.ts` (see `docs/catalog-contract.md`). In development and tests, use
  `launcher/src/fixtures/catalog.sample.json` and its `covers/`.
- **Player chips** (D14): Any · 2 · 3 · 4 · 5–8 · 9+. They filter every shelf (empty
  shelves hide). For a range chip, show games that fit any count in the range.
- **Surprise Us!:** picks a random game from the current filter and opens its detail.
  Avoid repeating the last pick.
- **Detail:** cover, name, blurb, players (and "best with" if set), shelf. A **Host** button
  navigates to the game's `host` URL (a full page load into Doot). **Back** closes it.
- **Remote/keyboard:**
  - Arrow keys use spatial focus: left/right within a row, up/down between rows, keeping
    the horizontal position.
  - Enter activates. Back = Escape, Backspace, or the webOS Back keycode 461 (Android TV
    sends Escape/Backspace in browsers).
  - Focus is always visible (a thick high-contrast ring plus scale). The focused card
    scrolls into view.
  - No hover-only affordances.
- **10-foot UI:** designed at 1920x1080 and 1280x720, with 5% overscan-safe margins.
  - Minimum 24px text at 1080p.
  - Covers are 16:9 (Doot's art is 16:9 and crop-safe in the middle).
- **Look:** Doot's fonts (Baloo 2 display, Figtree text) on a dark ground, matching the
  review page.
- **Performance:** a static bundle under 300 KB JS gzip. Lazy-load covers. Animations
  respect `prefers-reduced-motion`.

**Tests**
- **Vitest:** the filter, Surprise Us! and spatial-nav logic as pure modules.
- **Playwright at 1920x1080, keyboard only:** navigate to a card in shelf 3, open its
  detail, check that Host's href is `/host/<id>`; then choose chip "2" and check that no
  game with min > 2 is visible.
- Screenshots of home, filtered and detail views as CI artifacts.

**Done when** the tests are green, `pnpm --filter launcher build` outputs static files with
the base path `/games/`, and the screenshots look finished at 1080p and 720p.

---

## T4. Launcher in the bundle, full local e2e

**Goal.** Caddy serves the built launcher at `/games/` (gated), replacing the placeholder.
One e2e covers the whole v0 loop.

**Approach**
1. **Build:** a launcher build stage (in the Caddy image, or a volume) and `file_server` at
   `/games/*` behind the gate.
2. **`scripts/smoke-v0.mjs`:**
   - The TV opens `/enter/<key>` and lands on the launcher.
   - Keyboard-navigate to VoteBox (or pick it via the detail panel) and press Host.
   - The room is created; two phones join by the QR URL, play to results.
   - The TV clicks "Pick another game" (`/explore`) and must land back on `/games/`.
   - A no-cookie visit to `/games/` redirects to `/join`; `/join` plus a code reaches
     `/play/<code>`.
3. Add it to CI.

**Done when** `smoke-v0` is green in CI alongside T1's smoke tests.

---

## T5. CI/CD: images to GHCR, deploy workflow

**Goal.** Pushing to `main` builds the `doot`, `relay` and `caddy`+launcher images, pushes
them to GHCR (private), and, once server secrets exist, deploys over SSH with
`docker compose pull && docker compose up -d`.

**Why.** Remote updates (D1 goal): I push, the TV gets it, nobody visits. And the e2-micro
is too small to build Rust or Nuxt itself.

**Approach**
- **Builds:** GitHub Actions with `docker/build-push-action`, tagged by git SHA plus `main`.
  Cache layers. Doot and relay images rebuild only when their pinned commit or Dockerfile
  changes.
- **Deploy job:** skipped unless `DEPLOY_HOST`, `DEPLOY_USER` and `DEPLOY_SSH_KEY` are set.
  - It copies `deploy/compose.yaml` and the Caddyfile, then pulls and restarts.
  - Health gate: poll `https://dijo.didi.build/api/health` and the relay health. If it
    fails, roll back to the previous tag.
- **The VM pulls from private GHCR** with a read-only token stored as a VM secret.

**Done when** images appear in GHCR on push, the deploy job is present and correctly
skipped, and `docs/ops.md` documents the secrets it needs.

---

## T6. Server bring-up on Google Cloud and Cloudflare (spike 2), **needs you**

**Goal.** v0 live at `https://dijo.didi.build`, $0/month, and verified from phones on
cellular.

**Your steps** (about 30–45 minutes, with me or an agent guiding):
1. **GCP:**
   - Create an e2-micro in a free-tier US region (confirm the current free-tier terms at
     signup), Debian or Ubuntu, 30 GB standard disk.
   - Firewall: allow 80/443 (ideally only from Cloudflare IP ranges).
2. **Cloudflare:**
   - DNS `A dijo` points at the VM IP, proxied (orange cloud).
   - Create the R2 bucket `dijo-games` and an R2 API token scoped to it.
3. **Secrets:**
   - Generate `DIJO_KEY_TV`, `DIJO_KEY_ADMIN`, `DIJO_GATE_TOKEN` and `SESSION_PASSWORD`
     (`openssl rand -hex 24`).
   - Put them in the VM's `deploy/.env`, and the deploy SSH key and GHCR token in GitHub
     secrets.

**Agent steps**
- Install Docker on the VM and add 1 GB swap (e2-micro safety).
- Decide **O8**: Cloudflare origin certificate in Caddy with SSL mode "Full (strict)"
  (recommended: no ACME dance behind the proxy). Record it as a decision.
- Wire R2 into Doot (`SPACES_ENDPOINT=https://<account>.r2.cloudflarestorage.com`,
  `SPACES_REGION=auto`, bucket, keys) and check Doot's presign and blob paths against R2.
- Cloudflare cache rule: cache `/_nuxt/*` and `/covers/*` only. Bypass everything else.
  WebSockets on.
- Run T5's deploy.

**Verification (spike 2 pass criteria)**
- `scripts/smoke-gate.sh` against the live URL: all expected codes.
- `scripts/smoke-v0.mjs` against the live URL: green.
- **Manual:**
  - two real phones **on cellular** join a game;
  - one **drawing game** (Sketch & Spot) reaches results, which proves the R2 blobs;
  - check memory and CPU on the VM during the game (`docker stats`).
- Record the results as `docs/spikes/03-live.md`.

---

## T7. Backups and ops

**Goal.** Losing the VM loses nothing that matters, and problems are visible.

**Approach**
- **Nightly SQLite backup:** run an online `.backup` (or Doot's
  `docker/predeploy-snapshot.mjs` pattern), gzip it, upload it to R2 under `backups/`, and
  keep 14. Do a documented restore drill once.
- **Disk and logs:** Docker log rotation, plus a weekly prune of old images.
- **Monitoring:** a free uptime check on `/api/health` (for example a Cloudflare health
  check or a free monitor) that emails me.
- **`docs/ops.md`:** deploy, roll back, rotate the gate token, revoke a device key, restore
  a backup, bump the Doot commit (and re-run `catalog:check`).

**Done when** a backup object exists in R2, the restore drill is written up, and `ops.md`
covers every procedure above.

---

## T8. Playtest and freeze (Dec 17–22)

- **Real game nights:** at least two, on the real TV path, with different group sizes.
  Note any game that feels wrong at its Doot minimum, and fix it with `minPlayers` or
  `bestWith` overrides in `games.yaml`.
- **Polish:** featured order, blurbs, Surprise Us! weighting.
- **Freeze:** Dec 22. After that, fixes only. Gate token and device keys final. Hand the TV
  URL to the TV track.

---

## R1. TV-browser check (TV track, as early as possible)

The TV runs the Doot host page and our launcher in **its** browser engine (LG webOS
browser or an Android/Google TV WebView). Older engines can break modern JS or CSS.
**Biggest unverified risk in v0.**
- **Ask the TV track:** open `https://doot.games/host/votebox` (the public Doot) on the
  actual TV or box, and report the engine/Chromium version and whether the lobby, QR and a
  round work.
- **If the engine is old:** T3 adds a build target for that Chromium version (Vite
  `build.target`, plus legacy plugin if needed), and Doot's host page compatibility becomes
  a v0 risk to resolve (a streaming box with a modern browser is the fallback, already a TV
  track option).

## Risks

| Risk | Impact | Mitigation |
|---|---|---|
| TV browser too old for Doot or the launcher | TV can't host | R1 early; streaming-box fallback (TV track) |
| GCP account late | No live URL | T1–T5 don't need it; T6 needs about a day |
| e2-micro too small under real load | Lag or OOM | Measured 160 MB / 1% CPU; 1 GB swap; images built in CI |
| R2 incompatible with Doot's S3 use | Drawing games fail at results | Verify in T6; text games are unaffected; MinIO on the VM is the fallback |
| Doot upstream changes | Breakage on bump | Pinned commit; catalog sync check; bump only deliberately |
| Free-tier terms change | Surprise bill | Billing alert at $1; architecture moves to any 1 GB VM unchanged |
