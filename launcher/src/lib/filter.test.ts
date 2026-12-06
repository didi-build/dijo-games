import { describe, expect, it } from 'vitest'
import sample from '../fixtures/catalog.sample.json'
import { fitsPlayers, parseCatalog, type Game } from './catalog'
import { PLAYER_CHIPS, buildView, chipById, fitsChip } from './filter'

const catalog = parseCatalog(sample)

function game(min: number, max: number | null, extra: Partial<Game> = {}): Game {
  return {
    id: `g-${min}-${max}`,
    kind: 'doot',
    name: 'G',
    blurb: '',
    shelf: 'laughs',
    tags: [],
    featured: null,
    players: { min, max, bestWith: null },
    cover: '/covers/g.jpg',
    host: '/host/g',
    ...extra,
  }
}

describe('player chips', () => {
  it('are exactly Any · 2 · 3 · 4 · 5–8 · 9+ (D14)', () => {
    expect(PLAYER_CHIPS.map((c) => c.label)).toEqual(['Any', '2', '3', '4', '5–8', '9+'])
  })

  it('falls back to Any for an unknown id', () => {
    expect(chipById('nope').id).toBe('any')
  })

  it('single-count chips match fitsPlayers exactly', () => {
    for (const id of ['2', '3', '4']) {
      const chip = chipById(id)
      for (const g of catalog.games) expect(fitsChip(g, chip)).toBe(fitsPlayers(g, Number(id)))
    }
  })

  it('a range chip shows games that fit ANY count in the range', () => {
    const r58 = chipById('5-8')
    expect(fitsChip(game(3, null), r58)).toBe(true) // fits all
    expect(fitsChip(game(8, null), r58)).toBe(true) // fits only 8
    expect(fitsChip(game(9, null), r58)).toBe(false) // too few seats... min above range
    expect(fitsChip(game(2, 5), r58)).toBe(true) // fits only 5
    expect(fitsChip(game(2, 4), r58)).toBe(false) // max below range
    expect(fitsChip(game(6, 7), r58)).toBe(true) // inside range
  })

  it('9+ is open-ended and respects a maximum', () => {
    const nine = chipById('9+')
    expect(fitsChip(game(3, null), nine)).toBe(true)
    expect(fitsChip(game(2, 10), nine)).toBe(true)
    expect(fitsChip(game(2, 8), nine)).toBe(false)
    expect(fitsChip(game(40, null), nine)).toBe(true)
  })

  it('agrees with brute force over the contract predicate', () => {
    for (const chip of PLAYER_CHIPS) {
      if (!chip.range) continue
      const hi = Number.isFinite(chip.range.max) ? chip.range.max : 60
      for (let min = 1; min <= 12; min++) {
        for (const max of [null, 1, 2, 3, 4, 5, 8, 10, 12]) {
          if (max !== null && max < min) continue
          const g = game(min, max)
          let brute = false
          for (let n = chip.range.min; n <= hi; n++) brute ||= fitsPlayers(g, n)
          expect(fitsChip(g, chip), `${chip.id} ${min}-${max}`).toBe(brute)
        }
      }
    }
  })
})

describe('buildView', () => {
  it('Any shows every game on its shelf, featured ascending', () => {
    const view = buildView(catalog, chipById('any'))
    expect(view.all).toHaveLength(28)
    expect(view.shelves.map((s) => s.shelf.id)).toEqual(catalog.shelves.map((s) => s.id))
    expect(view.featured.map((g) => g.id)).toEqual(['quip-clash', 'faker', 'sketch-spot', 'wavelength'])
  })

  it('chip 2 hides games whose minimum is above 2 and drops empty shelves', () => {
    const view = buildView(catalog, chipById('2'))
    expect(view.all.length).toBeGreaterThan(0)
    expect(view.all.every((g) => g.players.min <= 2)).toBe(true)
    // Laughs and Draw games all need 3+, so those shelves disappear.
    expect(view.shelves.map((s) => s.shelf.id)).not.toContain('laughs')
    expect(view.shelves.map((s) => s.shelf.id)).not.toContain('draw')
    expect(view.featured).toEqual([])
  })

  it('9+ drops quiz-or-die (max 10 still fits 9 and 10)', () => {
    const view = buildView(catalog, chipById('9+'))
    expect(view.all.map((g) => g.id)).toContain('quiz-or-die')
    const capped = { ...catalog, games: catalog.games.map((g) => (g.id === 'quiz-or-die' ? { ...g, players: { ...g.players, max: 8 } } : g)) }
    expect(buildView(capped, chipById('9+')).all.map((g) => g.id)).not.toContain('quiz-or-die')
  })

  it('renders custom games like any other game', () => {
    const custom = game(2, null, { id: 'custom:abc', kind: 'custom', shelf: 'quiz', featured: 0, host: '/host/g/abc' })
    const view = buildView({ ...catalog, games: [...catalog.games, custom] }, chipById('any'))
    expect(view.featured[0]?.id).toBe('custom:abc')
    expect(view.shelves.find((s) => s.shelf.id === 'quiz')?.games.map((g) => g.id)).toContain('custom:abc')
  })

  it('ignores games on unknown shelves rather than crashing', () => {
    const stray = game(2, null, { id: 'stray', shelf: 'nowhere' })
    const view = buildView({ ...catalog, games: [stray] }, chipById('any'))
    expect(view.shelves).toEqual([])
  })
})

describe('parseCatalog', () => {
  it('rejects other versions', () => {
    expect(() => parseCatalog({ version: 2, shelves: [], games: [] })).toThrow()
    expect(() => parseCatalog(null)).toThrow()
  })
})
