import { describe, expect, it } from 'vitest'
import { checkSync, formatProblems, type ProblemCode } from '../src/check.ts'
import { parseOverlay, parseOverlayYaml } from '../src/overlay.ts'
import { dootGame, overlay, PIN, snapshot } from './helpers.ts'

const snap = snapshot([dootGame('alpha'), dootGame('beta', { minPlayers: 1, maxPlayers: 4 }), dootGame('block', { flagship: false })])
const good = {
  hidden: ['block'],
  games: [
    { id: 'alpha', shelf: 'laughs' },
    { id: 'beta', shelf: 'quiz' },
  ],
}
const codes = (problems: { code: ProblemCode }[]) => problems.map((p) => p.code)

describe('checkSync', () => {
  it('passes when every Doot game is listed or hidden', () => {
    expect(checkSync(snap, overlay(good), PIN)).toEqual([])
  })

  it('fails when a visible flagship has no overlay entry, naming it', () => {
    const problems = checkSync(snap, overlay({ ...good, games: [{ id: 'alpha', shelf: 'laughs' }] }), PIN)
    expect(codes(problems)).toEqual(['missing-overlay'])
    expect(problems[0]?.message).toMatch(/flagship game "beta" \(BETA\) has no entry in games\.yaml/)
  })

  it('fails when a new Doot building block is neither listed nor hidden', () => {
    expect(codes(checkSync(snap, overlay({ ...good, hidden: [] }), PIN))).toEqual(['missing-overlay'])
  })

  it('fails on an unknown overlay id', () => {
    const problems = checkSync(snap, overlay({ ...good, games: [...good.games, { id: 'ghost', shelf: 'quiz' }] }), PIN)
    expect(codes(problems)).toEqual(['unknown-id'])
    expect(problems[0]?.message).toContain('"ghost" is not a Doot game')
  })

  it('fails on an unknown shelf', () => {
    const problems = checkSync(snap, overlay({ ...good, games: [{ id: 'alpha', shelf: 'laughs' }, { id: 'beta', shelf: 'trivia' }] }), PIN)
    expect(codes(problems)).toEqual(['unknown-shelf'])
    expect(problems[0]?.message).toContain('shelf "trivia"')
  })

  it('fails when an id is both hidden and listed', () => {
    expect(codes(checkSync(snap, overlay({ ...good, hidden: ['block', 'beta'] }), PIN))).toEqual(['hidden-and-listed'])
  })

  it('fails on a stale hidden id', () => {
    expect(codes(checkSync(snap, overlay({ ...good, hidden: ['block', 'gone'] }), PIN))).toEqual(['unknown-hidden'])
  })

  it('fails on duplicate entries and shelves', () => {
    const dup = overlay({
      shelves: [
        { id: 'laughs', name: 'Laughs' },
        { id: 'quiz', name: 'Quiz' },
        { id: 'quiz', name: 'Quiz again' },
      ],
      hidden: ['block'],
      games: [...good.games, { id: 'alpha', shelf: 'quiz' }],
    })
    expect(codes(checkSync(snap, dup, PIN)).sort()).toEqual(['duplicate-id', 'duplicate-shelf'])
  })

  it('fails when a visible game has no cover in the snapshot', () => {
    const noCover = snapshot(snap.games, ['alpha.jpg'])
    const problems = checkSync(noCover, overlay(good), PIN)
    expect(codes(problems)).toEqual(['missing-cover'])
    expect(problems[0]?.message).toContain('covers/beta.jpg')
  })

  it('fails when Doot has no minPlayers and the overlay sets none', () => {
    const noMin = snapshot([dootGame('alpha', { minPlayers: null }), ...snap.games.slice(1)])
    expect(codes(checkSync(noMin, overlay(good), PIN))).toEqual(['missing-min-players'])
    const fixed = overlay({ ...good, games: [{ id: 'alpha', shelf: 'laughs', minPlayers: 2 }, good.games[1]!] })
    expect(checkSync(noMin, fixed, PIN)).toEqual([])
  })

  it('fails when there is neither a blurb nor a Doot description', () => {
    const blank = snapshot([dootGame('alpha', { description: '' }), ...snap.games.slice(1)])
    expect(codes(checkSync(blank, overlay(good), PIN))).toEqual(['missing-blurb'])
  })

  it('fails on impossible player ranges', () => {
    const tooMany = overlay({ ...good, games: [good.games[0]!, { id: 'beta', shelf: 'quiz', minPlayers: 5 }] })
    expect(codes(checkSync(snap, tooMany, PIN))).toEqual(['bad-player-range'])
    const badBest = overlay({ ...good, games: [good.games[0]!, { id: 'beta', shelf: 'quiz', bestWith: [2, 6] }] })
    expect(checkSync(snap, badBest, PIN)[0]?.message).toContain('bestWith [2, 6] is outside the playable range 1–4')
  })

  it('fails when the snapshot is not from the pinned commit', () => {
    expect(codes(checkSync(snap, overlay(good), 'b'.repeat(40)))).toEqual(['snapshot-commit'])
  })

  it('checks custom games too', () => {
    const custom = overlay({
      ...good,
      custom: [{ savedId: 'x1', name: 'X', blurb: 'X.', shelf: 'nope', minPlayers: 3, maxPlayers: 2, cover: '/covers/alpha.jpg' }],
    })
    expect(codes(checkSync(snap, custom, PIN)).sort()).toEqual(['bad-player-range', 'unknown-shelf'])
  })

  it('formats a readable report with an id diff', () => {
    const bad = overlay({ ...good, games: [{ id: 'alpha', shelf: 'laughs' }, { id: 'ghost', shelf: 'quiz' }] })
    const text = formatProblems(checkSync(snap, bad, PIN), snap, bad)
    expect(text).toContain('catalog:check failed with 2 problem(s)')
    expect(text).toContain('+ beta    (in Doot, missing from games.yaml)')
    expect(text).toContain('- ghost    (in games.yaml, not in Doot)')
  })
})

describe('overlay parsing', () => {
  it('rejects unknown keys with the path in the message', () => {
    expect(() => parseOverlay({ shelves: [{ id: 'a', name: 'A' }], games: [{ id: 'x', shelve: 'a' }] })).toThrow(/games\[0\]/)
  })

  it('rejects a reversed bestWith', () => {
    expect(() => parseOverlay({ shelves: [{ id: 'a', name: 'A' }], games: [{ id: 'x', shelf: 'a', bestWith: [8, 4] }] })).toThrow(/low <= high/)
  })

  it('reads YAML and applies defaults', () => {
    const o = parseOverlayYaml('shelves: [{ id: a, name: A }]\ngames:\n  - { id: x, shelf: a }\n')
    expect(o).toEqual({ shelves: [{ id: 'a', name: 'A' }], hidden: [], games: [{ id: 'x', shelf: 'a', tags: [] }], custom: [] })
  })
})
