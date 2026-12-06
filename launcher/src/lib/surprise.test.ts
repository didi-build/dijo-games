import { describe, expect, it } from 'vitest'
import sample from '../fixtures/catalog.sample.json'
import { parseCatalog, type Game } from './catalog'
import { buildView, chipById } from './filter'
import { pickSurprise } from './surprise'

const catalog = parseCatalog(sample)

/** A deterministic PRNG so the property test is repeatable. */
function seeded(seed: number): () => number {
  let s = seed
  return () => {
    s = (s * 1103515245 + 12345) % 2 ** 31
    return s / 2 ** 31
  }
}

describe('pickSurprise', () => {
  it('never repeats the last pick twice in a row', () => {
    const games = catalog.games
    const rnd = seeded(42)
    let last: string | null = null
    for (let i = 0; i < 500; i++) {
      const pick: Game = pickSurprise(games, last, rnd)!
      expect(pick.id).not.toBe(last)
      last = pick.id
    }
  })

  it('does not repeat even when random() always lands on the last pick', () => {
    const games = catalog.games.slice(0, 3)
    expect(pickSurprise(games, games[0]!.id, () => 0)!.id).toBe(games[1]!.id)
  })

  it('only picks from the current filter', () => {
    const view = buildView(catalog, chipById('2'))
    const allowed = new Set(view.all.map((g) => g.id))
    const rnd = seeded(7)
    let last: string | null = null
    for (let i = 0; i < 200; i++) {
      const pick: Game = pickSurprise(view.all, last, rnd)!
      expect(allowed.has(pick.id)).toBe(true)
      last = pick.id
    }
  })

  it('reaches every game eventually', () => {
    const rnd = seeded(1)
    const seen = new Set<string>()
    let last: string | null = null
    for (let i = 0; i < 1000; i++) last = pickSurprise(catalog.games, last, rnd)!.id
    for (let i = 0; i < 1000; i++) seen.add((last = pickSurprise(catalog.games, last, rnd)!.id))
    expect(seen.size).toBe(catalog.games.length)
  })

  it('handles one game (may repeat) and none', () => {
    const one = catalog.games.slice(0, 1)
    expect(pickSurprise(one, one[0]!.id)!.id).toBe(one[0]!.id)
    expect(pickSurprise([], null)).toBeNull()
  })

  it('is safe if random() returns 1', () => {
    expect(pickSurprise(catalog.games, null, () => 1)).not.toBeNull()
  })
})
