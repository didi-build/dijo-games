import { describe, expect, it } from 'vitest'
import { mergeCatalog } from '../src/merge.ts'
import { validateCatalog } from '../src/schema.ts'
import { dootGame, overlay, PIN, snapshot } from './helpers.ts'

const when = new Date('2026-12-06T12:00:00Z')

describe('mergeCatalog', () => {
  const snap = snapshot([
    dootGame('plain', { minPlayers: 2, maxPlayers: 10 }),
    dootGame('tuned', { minPlayers: 3 }),
    dootGame('block', { flagship: false }),
  ])

  it('takes everything from Doot when the overlay sets only id and shelf', () => {
    const cat = mergeCatalog(snap, overlay({ hidden: ['tuned', 'block'], games: [{ id: 'plain', shelf: 'quiz' }] }), when)
    expect(cat.games).toEqual([
      {
        id: 'plain',
        kind: 'doot',
        name: 'PLAIN',
        blurb: 'Doot says plain.',
        shelf: 'quiz',
        tags: [],
        featured: null,
        players: { min: 2, max: 10, bestWith: null },
        cover: '/covers/plain.jpg',
        host: '/host/plain',
      },
    ])
    expect(cat).toMatchObject({ version: 1, generatedAt: '2026-12-06T12:00:00.000Z', doot: { commit: PIN } })
    expect(() => validateCatalog(cat)).not.toThrow()
  })

  it('lets the overlay override Doot (blurb, minPlayers) and add tags, featured, bestWith', () => {
    const cat = mergeCatalog(
      snap,
      overlay({
        hidden: ['plain', 'block'],
        games: [{ id: 'tuned', shelf: 'laughs', blurb: 'Ours.', minPlayers: 5, tags: ['bluff'], featured: 2, bestWith: [5, 8] }],
      }),
      when,
    )
    const [game] = cat.games
    expect(game).toMatchObject({ blurb: 'Ours.', tags: ['bluff'], featured: 2 })
    expect(game?.players).toEqual({ min: 5, max: null, bestWith: [5, 8] })
    expect(game?.name).toBe('TUNED') // never overridden
  })

  it('treats explicit nulls in the overlay as "not set"', () => {
    const cat = mergeCatalog(
      snap,
      overlay({ games: [{ id: 'tuned', shelf: 'laughs', blurb: null, minPlayers: null, featured: null, bestWith: null }] }),
      when,
    )
    expect(cat.games[0]).toMatchObject({ blurb: 'Doot says tuned.', featured: null, players: { min: 3, max: null, bestWith: null } })
  })

  it('keeps shelf order and overlay game order, with custom games first', () => {
    const cat = mergeCatalog(
      snap,
      overlay({
        games: [
          { id: 'tuned', shelf: 'laughs' },
          { id: 'plain', shelf: 'quiz' },
        ],
        custom: [{ savedId: 'abc123', name: 'Ours', blurb: 'Family trivia.', shelf: 'quiz', minPlayers: 2, cover: '/covers/plain.jpg', featured: 0 }],
      }),
      when,
    )
    expect(cat.shelves.map((s) => s.id)).toEqual(['laughs', 'quiz'])
    expect(cat.games.map((g) => g.id)).toEqual(['custom:abc123', 'tuned', 'plain'])
    expect(cat.games[0]).toMatchObject({ kind: 'custom', host: '/host/g/abc123', featured: 0, players: { min: 2, max: null } })
    expect(() => validateCatalog(cat)).not.toThrow()
  })

  it('refuses an overlay id Doot does not have', () => {
    expect(() => mergeCatalog(snap, overlay({ games: [{ id: 'ghost', shelf: 'quiz' }] }), when)).toThrow(/ghost/)
  })
})
