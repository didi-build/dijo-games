/**
 * pnpm catalog:extract: write catalog/doot-games.snapshot.json from Doot at the pinned commit.
 *
 *   pnpm catalog:extract --doot-dir <path>   use an existing checkout (pnpm install done)
 *   DOOT_DIR=<path> pnpm catalog:extract      same
 *   pnpm catalog:extract --clone [<dir>]     clone + install Doot at the pin first
 *                                            (default dir: a fresh temp dir)
 *
 * The checkout must be at the pinned commit. Doot itself is never modified: the probe test
 * file is written, run and deleted.
 */
import { mkdtempSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'
import { parseArgs } from 'node:util'
import { DOOT_COMMIT, DOOT_REPO } from '../doot.ts'
import { cloneAt, headCommit, listCovers, runProbe } from '../extract/doot.ts'
import { cliArgs, displayPath, paths } from '../paths.ts'
import { parseSnapshot, type Snapshot } from '../snapshot.ts'

function main(): void {
  const { values, positionals } = parseArgs({
    args: cliArgs(),
    options: { 'doot-dir': { type: 'string' }, clone: { type: 'boolean' } },
    allowPositionals: true,
  })

  let dootDir: string
  if (values.clone) {
    dootDir = resolve(positionals[0] ?? mkdtempSync(join(tmpdir(), 'doot-')))
    cloneAt(DOOT_REPO, DOOT_COMMIT, dootDir)
  } else {
    const dir = values['doot-dir'] ?? process.env.DOOT_DIR
    if (!dir) {
      throw new Error('Say where Doot is: --doot-dir <path>, DOOT_DIR=<path>, or --clone [<dir>].')
    }
    dootDir = resolve(dir)
  }

  const commit = headCommit(dootDir)
  if (commit !== DOOT_COMMIT) {
    throw new Error(`${dootDir} is at ${commit}, but the pinned Doot commit is ${DOOT_COMMIT}.`)
  }

  const rows = runProbe(dootDir)
  const snapshot: Snapshot = parseSnapshot(
    {
      doot: { repo: DOOT_REPO, commit },
      games: rows,
      covers: listCovers(dootDir),
    },
    'extracted Doot data',
  )
  snapshot.games.sort((a, b) => a.id.localeCompare(b.id))
  writeFileSync(paths.snapshot, `${JSON.stringify(snapshot, null, 2)}\n`)
  const flagships = snapshot.games.filter((g) => g.flagship).length
  console.log(
    `Wrote ${displayPath(paths.snapshot)}: ${snapshot.games.length} games (${flagships} flagship), ` +
      `${snapshot.covers.length} covers, Doot @ ${commit.slice(0, 12)}.`,
  )
}

try {
  main()
} catch (err) {
  console.error(`catalog:extract failed: ${err instanceof Error ? err.message : String(err)}`)
  process.exit(1)
}
