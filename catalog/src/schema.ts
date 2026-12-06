/**
 * Runtime validation of catalog.json against the contract (catalog/contract.ts).
 * A compile-time assertion keeps this schema and the CatalogV1 type identical.
 */
import { z } from 'zod'
import type { CatalogV1 } from '../contract.ts'

const rootRelative = z.string().regex(/^\/[^/]/, 'must be a root-relative URL')

const gameSchema = z.strictObject({
  id: z.string().min(1),
  kind: z.enum(['doot', 'custom']),
  name: z.string().min(1),
  blurb: z.string().min(1),
  shelf: z.string().min(1),
  tags: z.array(z.string()),
  featured: z.number().int().nullable(),
  players: z.strictObject({
    min: z.number().int().positive(),
    max: z.number().int().positive().nullable(),
    bestWith: z.tuple([z.number().int().positive(), z.number().int().positive()]).nullable(),
  }),
  cover: rootRelative,
  host: rootRelative,
})

export const catalogV1Schema = z
  .strictObject({
    version: z.literal(1),
    generatedAt: z.iso.datetime(),
    doot: z.strictObject({ commit: z.string().regex(/^[0-9a-f]{40}$/) }),
    shelves: z.array(z.strictObject({ id: z.string().min(1), name: z.string().min(1) })),
    games: z.array(gameSchema),
  })
  .superRefine((catalog, ctx) => {
    const shelfIds = new Set(catalog.shelves.map((s) => s.id))
    if (shelfIds.size !== catalog.shelves.length) {
      ctx.addIssue({ code: 'custom', path: ['shelves'], message: 'shelf ids must be unique' })
    }
    const gameIds = new Set<string>()
    catalog.games.forEach((game, i) => {
      if (gameIds.has(game.id)) {
        ctx.addIssue({ code: 'custom', path: ['games', i, 'id'], message: `duplicate game id "${game.id}"` })
      }
      gameIds.add(game.id)
      if (!shelfIds.has(game.shelf)) {
        ctx.addIssue({ code: 'custom', path: ['games', i, 'shelf'], message: `unknown shelf "${game.shelf}"` })
      }
      const { min, max } = game.players
      if (max !== null && min > max) {
        ctx.addIssue({ code: 'custom', path: ['games', i, 'players'], message: `min ${min} > max ${max}` })
      }
    })
  })

type Equals<A, B> = (<T>() => T extends A ? 1 : 2) extends <T>() => T extends B ? 1 : 2 ? true : false
// Fails to compile if the schema and the contract type drift apart.
const schemaMatchesContract: Equals<z.infer<typeof catalogV1Schema>, CatalogV1> = true
void schemaMatchesContract

/** Throws a readable error unless `data` is a valid CatalogV1. */
export function validateCatalog(data: unknown): CatalogV1 {
  const result = catalogV1Schema.safeParse(data)
  if (!result.success) {
    throw new Error(`catalog.json does not match the contract:\n${z.prettifyError(result.error)}`)
  }
  return result.data
}
