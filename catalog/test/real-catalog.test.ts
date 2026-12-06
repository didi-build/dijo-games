/** The committed games.yaml against the committed Doot snapshot: D13 exactly, D14 data. */
import { execFile } from 'node:child_process'
import { mkdtemp, readFile, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { promisify } from 'node:util'
import { describe, expect, it } from 'vitest'
import { checkSync } from '../src/check.ts'
import { DOOT_COMMIT } from '../src/doot.ts'
import { mergeCatalog } from '../src/merge.ts'
import { loadOverlay } from '../src/overlay.ts'
import { paths } from '../src/paths.ts'
import { validateCatalog } from '../src/schema.ts'
import { loadSnapshot } from '../src/snapshot.ts'

const D13: [string, string, string[]][] = [
  ['laughs', 'Laughs', ['quip-clash', 'mad-libs', 'backronym', 'open-mic', 'circuit-cypher', 'story-chain']],
  ['quiz', 'Quiz', ['what-you-didnt-know', 'type-the-answer', 'survey', 'quiz-or-die', 'categories']],
  ['guess-and-bet', 'Guess & bet', ['ballpark', 'over-under', 'wager']],
  ['bluff-and-deduce', 'Bluff & deduce', ['fib-finder', 'faker', 'wavelength']],
  ['draw', 'Draw', ['sketch-spot', 'doodle-chain']],
  ['read-the-room', 'Read the room', ['split-room', 'hivemind', 'most-likely', 'would-you-rather', 'spectrum', 'tier-list', 'truth-or-share']],
  ['host-led', 'Host-led', ['bingo', 'call-it']],
]

const [snapshot, overlay] = await Promise.all([loadSnapshot(paths.snapshot), loadOverlay(paths.overlay)])

describe('the real catalog', () => {
  it('is in sync with Doot at the pinned commit', () => {
    expect(snapshot.doot.commit).toBe(DOOT_COMMIT)
    expect(checkSync(snapshot, overlay)).toEqual([])
  })

  it('has the D13 shelves and assignments exactly', () => {
    const cat = validateCatalog(mergeCatalog(snapshot, overlay, new Date()))
    expect(cat.shelves).toEqual(D13.map(([id, name]) => ({ id, name })))
    expect(cat.games).toHaveLength(28)
    for (const [shelf, , ids] of D13) {
      expect(cat.games.filter((g) => g.shelf === shelf).map((g) => g.id)).toEqual(ids)
    }
  })

  it('hides exactly retro-arcade, pit-party and the non-flagship building blocks', () => {
    const blocks = snapshot.games.filter((g) => !g.flagship).map((g) => g.id)
    expect([...overlay.hidden].sort()).toEqual(['pit-party', 'retro-arcade', ...blocks].sort())
  })

  it('carries Doot player counts (only quiz-or-die has a max among visible games)', () => {
    const cat = mergeCatalog(snapshot, overlay, new Date())
    expect(cat.games.filter((g) => g.players.max !== null).map((g) => [g.id, g.players.max])).toEqual([['quiz-or-die', 10]])
  })
})

describe('catalog:check CLI', () => {
  const run = promisify(execFile)
  const checkCli = (overlayFile: string) =>
    run(process.execPath, ['--import', 'tsx', 'src/cli/check.ts', '--overlay', overlayFile], { cwd: join(paths.overlay, '..') })

  it('passes on the committed overlay', async () => {
    const { stdout } = await checkCli(paths.overlay)
    expect(stdout).toContain('catalog:check ok: 28 visible games')
  })

  it('fails readably when an overlay entry is deleted', async () => {
    const yaml = await readFile(paths.overlay, 'utf8')
    const line = '  - { id: wavelength, shelf: bluff-and-deduce }\n'
    expect(yaml).toContain(line)
    const file = join(await mkdtemp(join(tmpdir(), 'catalog-check-')), 'games.yaml')
    await writeFile(file, yaml.replace(line, ''))
    const err = await checkCli(file).then(
      () => null,
      (e: { code: number; stderr: string }) => e,
    )
    expect(err?.code).toBe(1)
    expect(err?.stderr).toContain('[missing-overlay] Doot flagship game "wavelength" (Wavelength) has no entry in games.yaml')
    expect(err?.stderr).toContain('+ wavelength    (in Doot, missing from games.yaml)')
  }, 20_000)
})
