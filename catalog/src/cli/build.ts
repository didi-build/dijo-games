/** pnpm catalog:build: games.yaml + Doot snapshot -> dist/catalog.json (contract v1). */
import { mkdir, writeFile } from 'node:fs/promises'
import { dirname } from 'node:path'
import { checkSync, formatProblems } from '../check.ts'
import { mergeCatalog } from '../merge.ts'
import { loadOverlay } from '../overlay.ts'
import { displayPath, paths } from '../paths.ts'
import { validateCatalog } from '../schema.ts'
import { loadSnapshot } from '../snapshot.ts'

async function main(): Promise<void> {
  const [snapshot, overlay] = await Promise.all([loadSnapshot(paths.snapshot), loadOverlay(paths.overlay)])
  const problems = checkSync(snapshot, overlay)
  if (problems.length) throw new Error(formatProblems(problems, snapshot, overlay))

  const catalog = validateCatalog(mergeCatalog(snapshot, overlay, new Date()))
  await mkdir(dirname(paths.output), { recursive: true })
  await writeFile(paths.output, `${JSON.stringify(catalog, null, 2)}\n`)
  const used = new Set(catalog.games.map((g) => g.shelf))
  console.log(
    `Wrote ${displayPath(paths.output)}: ${catalog.games.length} games on ` +
      `${used.size}/${catalog.shelves.length} shelves, Doot @ ${catalog.doot.commit.slice(0, 12)}.`,
  )
}

main().catch((err: unknown) => {
  console.error(`catalog:build failed.\n${err instanceof Error ? err.message : String(err)}`)
  process.exit(1)
})
