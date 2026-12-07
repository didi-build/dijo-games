# Catalog contract (catalog.json v1)

The single interface between the catalog build and the native launcher (D17). The TypeScript
source of truth is [`catalog/contract.ts`](../catalog/contract.ts). This page explains it.

- **Producer:** `pnpm catalog:build` writes `catalog/dist/catalog.json` from Doot's pinned
  game data plus `catalog/games.yaml`.
- **Wiring:** the site build (`.github/actions/tv-site`) puts it at `games/catalog.json` in the
  APK's site.
- **Consumer:** the native launcher reads it from the extracted site
  (`tvapp/app/.../launcher/CatalogSource.kt`) and applies D14's player chips with the same rule
  as `fitsPlayers()` (`tvapp/core/.../launcher/Launcher.kt`, tested in `LauncherTest`).

## Rules
- `shelves` is in display order. Every `game.shelf` is one of its ids. Empty shelves may
  appear; the launcher hides them.
- `games` holds only visible games (hidden ones are filtered out at build time).
- `players.max === null` means no limit. The native launcher's `Players.fits` mirrors
  `fitsPlayers()` from the contract; keep the two in step.
- `cover` and `host` are root-relative URLs on the same origin (served by Doot).
- `kind: "custom"` games (v1) use `id: "custom:<savedId>"` and `host: "/host/g/<savedId>"`.
  The launcher must already render them like any other game.
- Changing the shape means bumping `version` and updating producer and consumer in the
  same PR.
