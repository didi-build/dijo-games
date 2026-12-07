# CLAUDE.md

Rules for any agent working in this repo. Read `README.md`, `docs/decisions.md` (binding)
and `docs/build-plan.md` (your task) first.

## What this is
A living-room party-game console. Games are **Doot** (self-hosted, MIT, never forked); live
state runs through our own **CLASP relay**. The direction is hosting everything on an Android
TV (`tvapp/`, branch `spike-tv-host`, being validated). The invariants below describe the
earlier cloud-hosted stack on `main` (Caddy as the only public entry, with an access gate);
they stay binding for that code until a decision entry replaces them.

## Invariants (do not break)
1. **Never fork or edit Doot.** Build it from upstream at the pinned commit in
   `docs/build-plan.md` (shared context). UX changes go in Caddy redirects or the launcher.
   If code truly must change, a small `patches/*.patch` applied at build time, approved first.
2. **The gate lives in Caddy** (D11). Public: `/play/*`, `/api/rooms/*`, `/_nuxt/*`,
   `/covers/*`, `/audio/*`, `/favicon.svg`, health, `/relay`, `/join`. Everything else needs the
   `dijo_gate` cookie. Don't widen the public list without a decision entry.
3. **Secrets are never committed.** Device keys, gate token, session password, R2 keys and
   deploy keys come from env or CI secrets. `.env.example` holds dummy values only.
4. **Doot runs at the domain root**; our pieces live under prefixes (`/games`, `/relay`, `/join`,
   `/enter`). Launcher APIs, if ever needed, go under `/games/api`.
5. **The relay URL is set at runtime** with `NUXT_PUBLIC_RELAY_URL`; never rely on
   `CLASP_RELAY_URL`.
6. **Pinned versions** (Doot, CLASP relay) change only deliberately, followed by
   `pnpm catalog:check` and the smoke tests.
7. **Cost target $0/month** on a 1 GB e2-micro: build images in CI, not on the VM.

## Working norms
- Small, readable modules; strict TypeScript; no clever hacks to satisfy tests.
- Test at the right seam: pure logic with Vitest; routing with the gate smoke script; the
  whole loop with the Playwright smoke game. Verify before calling a task done.
- Docker may be unavailable in agent sessions: make anything Docker-based runnable in CI.
- A change to a decision is written into `docs/decisions.md` in the same PR.
- Commit messages: plain, imperative, explain why.
