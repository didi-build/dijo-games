import { fileURLToPath } from 'node:url'

/** Absolute paths inside the catalog package, independent of the working directory. */
const at = (rel: string): string => fileURLToPath(new URL(rel, import.meta.url))

export const paths = {
  overlay: at('../games.yaml'),
  snapshot: at('../doot-games.snapshot.json'),
  output: at('../dist/catalog.json'),
}

/** A path as shown to people: relative to the repo root, e.g. "catalog/games.yaml". */
export function displayPath(abs: string): string {
  const root = at('../../')
  return abs.startsWith(root) ? abs.slice(root.length) : abs
}

/** CLI arguments without the "--" separator that `pnpm run x -- <args>` passes through. */
export const cliArgs = (): string[] => process.argv.slice(2).filter((a) => a !== '--')
