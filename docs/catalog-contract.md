# Catalog contract (catalog.json v1)

The single interface between the catalog build (T2) and the launcher (T3). The TypeScript
source of truth is [`catalog/contract.ts`](../catalog/contract.ts). This page explains it.

- **Producer:** T2's `pnpm --filter catalog build` writes `catalog/dist/catalog.json` from
  Doot's pinned game data plus `catalog/games.yaml`.
- **Consumer:** the launcher fetches `catalog.json` relative to its base path
  (`/games/catalog.json` in production). During development it uses
  `launcher/src/fixtures/catalog.sample.json`, a real 28-game sample on the D13 shelves.
  Its `featured` and `bestWith` values are made up so every UI state can be exercised.
  Fixture covers are 560px thumbnails of Doot's MIT-licensed cover art.
- **Wiring:** T4 copies the built `catalog.json` into the launcher build.

## Rules
- `shelves` is in display order. Every `game.shelf` is one of its ids. Empty shelves may
  appear; the launcher hides them.
- `games` holds only visible games (hidden ones are filtered out at build time).
- `players.max === null` means no limit. Use `fitsPlayers()` from the contract for D14;
  don't reimplement it.
- `cover` and `host` are root-relative URLs on the same origin (served by Doot).
- `kind: "custom"` games (v1) use `id: "custom:<savedId>"` and `host: "/host/g/<savedId>"`.
  The launcher must already render them like any other game.
- Changing the shape means bumping `version` and updating producer and consumer in the
  same PR.
