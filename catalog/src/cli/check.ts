/**
 * pnpm catalog:check: fail if games.yaml and Doot's data at the pinned commit disagree,
 * or if the merged result would not satisfy the contract.
 *
 *   --overlay <file>   check another overlay file (default catalog/games.yaml)
 */
import { resolve } from 'node:path'
import { parseArgs } from 'node:util'
import { checkSync, formatProblems } from '../check.ts'
import { mergeCatalog } from '../merge.ts'
import { loadOverlay } from '../overlay.ts'
import { cliArgs, displayPath, paths } from '../paths.ts'
import { validateCatalog } from '../schema.ts'
import { loadSnapshot } from '../snapshot.ts'

async function main(): Promise<boolean> {
  const { values } = parseArgs({ args: cliArgs(), options: { overlay: { type: 'string' } } })
  const overlayFile = values.overlay ? resolve(values.overlay) : paths.overlay
  const [snapshot, overlay] = await Promise.all([loadSnapshot(paths.snapshot), loadOverlay(overlayFile)])

  const problems = checkSync(snapshot, overlay)
  if (problems.length) {
    console.error(formatProblems(problems, snapshot, overlay))
    console.error(`\nFix ${displayPath(overlayFile)} (or re-run catalog:extract after a Doot bump).`)
    return false
  }
  const catalog = validateCatalog(mergeCatalog(snapshot, overlay, new Date()))
  console.log(
    `catalog:check ok: ${catalog.games.length} visible games, ${overlay.hidden.length} hidden, ` +
      `${catalog.shelves.length} shelves, Doot @ ${snapshot.doot.commit.slice(0, 12)}.`,
  )
  return true
}

main().then(
  (ok) => process.exit(ok ? 0 : 1),
  (err: unknown) => {
    console.error(`catalog:check failed.\n${err instanceof Error ? err.message : String(err)}`)
    process.exit(1)
  },
)
