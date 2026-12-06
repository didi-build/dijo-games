/**
 * Doot's game data at the pinned commit, as extracted by `pnpm catalog:extract` and
 * committed as catalog/doot-games.snapshot.json.
 */
import { readFile } from 'node:fs/promises'
import { z } from 'zod'
import { displayPath } from './paths.ts'

export const dootGameSchema = z.strictObject({
  id: z.string().min(1),
  name: z.string().min(1),
  description: z.string(),
  /** Doot manifest minPlayers; null when the manifest leaves it out. */
  minPlayers: z.number().int().positive().nullable(),
  /** Doot manifest maxPlayers; null means no limit. */
  maxPlayers: z.number().int().positive().nullable(),
  /** A ready-to-play "Game From Doot" (vs an editor building block). */
  flagship: z.boolean(),
})

export const snapshotSchema = z.strictObject({
  doot: z.strictObject({ repo: z.string().min(1), commit: z.string().regex(/^[0-9a-f]{40}$/) }),
  games: z.array(dootGameSchema),
  /** File names in apps/web/public/covers/, served by Doot at /covers/<file>. */
  covers: z.array(z.string().min(1)),
})

export type DootGame = z.infer<typeof dootGameSchema>
export type Snapshot = z.infer<typeof snapshotSchema>

export function parseSnapshot(data: unknown, source = 'snapshot'): Snapshot {
  const result = snapshotSchema.safeParse(data)
  if (!result.success) {
    throw new Error(`${source} is not a valid Doot snapshot:\n${z.prettifyError(result.error)}`)
  }
  return result.data
}

export async function loadSnapshot(file: string): Promise<Snapshot> {
  const text = await readFile(file, 'utf8')
  return parseSnapshot(JSON.parse(text), displayPath(file))
}
