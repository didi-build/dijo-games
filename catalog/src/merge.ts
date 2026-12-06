/**
 * Merge Doot's data with our overlay into catalog.json (contract v1). The overlay wins
 * wherever it sets a value; Doot fills in the rest. Run checkSync first: merge assumes
 * the two agree and throws on the first inconsistency it meets.
 */
import type { CatalogV1, Game } from '../contract.ts'
import type { CustomGame, Overlay, OverlayGame } from './overlay.ts'
import type { DootGame, Snapshot } from './snapshot.ts'

export function mergeCatalog(snapshot: Snapshot, overlay: Overlay, generatedAt: Date): CatalogV1 {
  const doot = new Map(snapshot.games.map((g) => [g.id, g]))
  const dootGames = overlay.games.map((entry) => {
    const game = doot.get(entry.id)
    if (!game) throw new Error(`games.yaml entry "${entry.id}" is not a Doot game; run catalog:check`)
    return dootEntry(game, entry)
  })
  return {
    version: 1,
    generatedAt: generatedAt.toISOString(),
    doot: { commit: snapshot.doot.commit },
    shelves: overlay.shelves.map(({ id, name }) => ({ id, name })),
    // Custom games come first (D13: featured first), then Doot games in overlay order.
    games: [...overlay.custom.map(customEntry), ...dootGames],
  }
}

export function dootEntry(game: DootGame, entry: OverlayGame): Game {
  const min = entry.minPlayers ?? game.minPlayers
  if (min === null) throw new Error(`"${game.id}" has no minPlayers; run catalog:check`)
  return {
    id: game.id,
    kind: 'doot',
    name: game.name,
    blurb: entry.blurb ?? game.description,
    shelf: entry.shelf,
    tags: [...entry.tags],
    featured: entry.featured ?? null,
    players: { min, max: game.maxPlayers, bestWith: entry.bestWith ?? null },
    cover: `/covers/${game.id}.jpg`,
    host: `/host/${game.id}`,
  }
}

export function customEntry(entry: CustomGame): Game {
  return {
    id: `custom:${entry.savedId}`,
    kind: 'custom',
    name: entry.name,
    blurb: entry.blurb,
    shelf: entry.shelf,
    tags: [...entry.tags],
    featured: entry.featured ?? null,
    players: { min: entry.minPlayers, max: entry.maxPlayers ?? null, bestWith: entry.bestWith ?? null },
    cover: entry.cover,
    host: `/host/g/${entry.savedId}`,
  }
}
