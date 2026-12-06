import type { Game } from './catalog'

/**
 * Surprise Us!: a random game from the current filter, never the same as the last pick
 * (unless it's the only game left). `random` returns [0, 1), like Math.random.
 */
export function pickSurprise(
  games: readonly Game[],
  lastId: string | null,
  random: () => number = Math.random,
): Game | null {
  const pool = games.length > 1 ? games.filter((g) => g.id !== lastId) : games
  if (pool.length === 0) return null
  const i = Math.min(pool.length - 1, Math.floor(random() * pool.length))
  return pool[i]!
}
