import { describe, expect, it } from 'vitest'
import { validateCatalog } from '../src/schema.ts'

const game = {
  id: 'quip-clash',
  kind: 'doot',
  name: 'Quip Clash',
  blurb: 'Answer a prompt.',
  shelf: 'laughs',
  tags: [],
  featured: null,
  players: { min: 3, max: null, bestWith: null },
  cover: '/covers/quip-clash.jpg',
  host: '/host/quip-clash',
}
const catalog = {
  version: 1,
  generatedAt: '2026-12-06T00:00:00.000Z',
  doot: { commit: 'a'.repeat(40) },
  shelves: [{ id: 'laughs', name: 'Laughs' }],
  games: [game],
}

describe('validateCatalog', () => {
  it('accepts a valid catalog', () => {
    expect(validateCatalog(catalog)).toEqual(catalog)
  })

  it.each([
    ['a wrong version', { ...catalog, version: 2 }, /version/],
    ['an unknown shelf', { ...catalog, games: [{ ...game, shelf: 'nope' }] }, /unknown shelf "nope"/],
    ['a duplicate game', { ...catalog, games: [game, game] }, /duplicate game id/],
    ['an extra field', { ...catalog, games: [{ ...game, extra: 1 }] }, /extra/],
    ['an absolute cover URL', { ...catalog, games: [{ ...game, cover: 'https://x/y.jpg' }] }, /root-relative/],
    ['min above max', { ...catalog, games: [{ ...game, players: { min: 5, max: 4, bestWith: null } }] }, /min 5 > max 4/],
  ])('rejects %s', (_, bad, message) => {
    expect(() => validateCatalog(bad)).toThrow(message)
  })
})
