import { describe, expect, it } from 'vitest'
import { fitsPlayers } from '../contract.ts'
import { dootEntry } from '../src/merge.ts'
import { dootGame } from './helpers.ts'

const entry = (extra: { minPlayers?: number } = {}) => ({ id: 'x', shelf: 'quiz', tags: [], ...extra })

describe('fitsPlayers on merged games (D14)', () => {
  it('honours min and max inclusively', () => {
    const game = dootEntry(dootGame('x', { minPlayers: 2, maxPlayers: 10 }), entry())
    expect([1, 2, 10, 11].map((n) => fitsPlayers(game, n))).toEqual([false, true, true, false])
  })

  it('treats a null max as no limit', () => {
    const game = dootEntry(dootGame('x', { minPlayers: 3, maxPlayers: null }), entry())
    expect(game.players.max).toBeNull()
    expect([2, 3, 100, 10_000].map((n) => fitsPlayers(game, n))).toEqual([false, true, true, true])
  })

  it('uses the overlay minPlayers override, not Doot', () => {
    const game = dootEntry(dootGame('x', { minPlayers: 3 }), entry({ minPlayers: 4 }))
    expect(fitsPlayers(game, 3)).toBe(false)
    expect(fitsPlayers(game, 4)).toBe(true)
  })

  it('handles a one-size room (min === max)', () => {
    const game = dootEntry(dootGame('x', { minPlayers: 4, maxPlayers: 4 }), entry())
    expect([3, 4, 5].map((n) => fitsPlayers(game, n))).toEqual([false, true, false])
  })
})
