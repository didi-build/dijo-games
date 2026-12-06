/**
 * The launcher catalog contract (catalog.json, version 1).
 *
 * Produced by the catalog build (T2) from Doot's pinned game data plus our overlay
 * (catalog/games.yaml). Consumed by the launcher (T3). Changing this shape is a
 * breaking change for both: bump `version` and update both sides in the same PR.
 * Field meanings: docs/catalog-contract.md.
 */
export interface CatalogV1 {
  version: 1
  /** ISO timestamp of the build that produced this file. */
  generatedAt: string
  /** Where the Doot data came from. */
  doot: { commit: string }
  /** Shelves in display order. */
  shelves: Shelf[]
  /** Every visible game. Hidden games are never present. */
  games: Game[]
}

export interface Shelf {
  /** Stable kebab-case id, e.g. "guess-and-bet". */
  id: string
  /** Display name, e.g. "Guess & bet". */
  name: string
}

export interface Game {
  /** Doot plugin id for "doot" games; "custom:<savedId>" for custom games (v1). */
  id: string
  kind: 'doot' | 'custom'
  name: string
  /** One or two sentences for the card and detail panel (overlay blurb, else Doot description). */
  blurb: string
  /** A Shelf.id from `shelves`. */
  shelf: string
  tags: string[]
  /** Lower comes first in the featured row; null = not featured. */
  featured: number | null
  players: {
    /** Minimum players (overlay override, else Doot's minPlayers). */
    min: number
    /** Maximum players, or null for no limit. */
    max: number | null
    /** Sweet-spot range [min, max] if known, else null. */
    bestWith: [number, number] | null
  }
  /** Root-relative cover image URL (16:9), served by Doot, e.g. "/covers/quip-clash.jpg". */
  cover: string
  /** Root-relative URL that starts hosting this game in Doot, e.g. "/host/quip-clash". */
  host: string
}

/** D14: does a game fit a room of n players? */
export function fitsPlayers(game: Game, n: number): boolean {
  return game.players.min <= n && n <= (game.players.max ?? Number.POSITIVE_INFINITY)
}
