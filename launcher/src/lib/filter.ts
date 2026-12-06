import { fitsPlayers, type CatalogV1, type Game, type Shelf } from './catalog'

/** D14 player chips: Any · 2 · 3 · 4 · 5–8 · 9+. */
export interface PlayerChip {
  id: string
  label: string
  /** Inclusive player-count range; null means "Any". `max` may be Infinity. */
  range: { min: number; max: number } | null
}

export const PLAYER_CHIPS: readonly PlayerChip[] = [
  { id: 'any', label: 'Any', range: null },
  { id: '2', label: '2', range: { min: 2, max: 2 } },
  { id: '3', label: '3', range: { min: 3, max: 3 } },
  { id: '4', label: '4', range: { min: 4, max: 4 } },
  { id: '5-8', label: '5–8', range: { min: 5, max: 8 } },
  { id: '9+', label: '9+', range: { min: 9, max: Number.POSITIVE_INFINITY } },
]

export function chipById(id: string): PlayerChip {
  return PLAYER_CHIPS.find((c) => c.id === id) ?? PLAYER_CHIPS[0]!
}

/**
 * Does the game fit ANY player count in the chip's range?
 * The best witness count is the game's own minimum clamped into the range: if that count
 * doesn't fit, no count in the range does. The final test is the contract's fitsPlayers.
 */
export function fitsChip(game: Game, chip: PlayerChip): boolean {
  if (!chip.range) return true
  const { min, max } = chip.range
  const witness = Math.min(max, Math.max(min, game.players.min))
  return fitsPlayers(game, witness)
}

export interface ShelfRow {
  shelf: Shelf
  games: Game[]
}

export interface LauncherView {
  /** Featured games (non-null `featured`), ascending. */
  featured: Game[]
  /** Shelves in catalog order, empty ones removed. */
  shelves: ShelfRow[]
  /** Every game that passes the filter, in shelf order (Surprise Us! picks from this). */
  all: Game[]
}

export function buildView(catalog: CatalogV1, chip: PlayerChip): LauncherView {
  const visible = catalog.games.filter((g) => fitsChip(g, chip))
  const featured = visible
    .filter((g) => g.featured !== null)
    .sort((a, b) => (a.featured ?? 0) - (b.featured ?? 0))
  const shelves = catalog.shelves
    .map((shelf) => ({ shelf, games: visible.filter((g) => g.shelf === shelf.id) }))
    .filter((row) => row.games.length > 0)
  return { featured, shelves, all: shelves.flatMap((r) => r.games) }
}
