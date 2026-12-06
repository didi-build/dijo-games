/**
 * Our overlay on top of Doot's data: catalog/games.yaml (D13). Shelves, which games are
 * shown and where, tags, featured order, and optional blurb / player overrides.
 */
import { readFile } from 'node:fs/promises'
import { parse } from 'yaml'
import { z } from 'zod'
import { displayPath } from './paths.ts'

const kebab = z.string().regex(/^[a-z0-9]+(?:-[a-z0-9]+)*$/, 'must be kebab-case')
const playerCount = z.number().int().positive()
/** Sweet-spot range [min, max]. */
const bestWith = z
  .tuple([playerCount, playerCount])
  .refine(([lo, hi]) => lo <= hi, 'bestWith must be [low, high] with low <= high')

const shelfSchema = z.strictObject({ id: kebab, name: z.string().min(1) })

/** Fields we may set on any game, Doot or custom. */
const presentation = {
  shelf: kebab,
  tags: z.array(z.string().min(1)).default([]),
  /** Lower comes first in the featured row; absent or null = not featured. */
  featured: z.number().int().nullish(),
  bestWith: bestWith.nullish(),
}

/** One visible Doot game. Anything left out falls back to Doot's data. */
const overlayGameSchema = z.strictObject({
  /** Doot plugin id. */
  id: z.string().min(1),
  ...presentation,
  /** Replaces Doot's description on the card. */
  blurb: z.string().min(1).nullish(),
  /** Overrides Doot's minPlayers where the technical minimum isn't the fun minimum (D14). */
  minPlayers: playerCount.nullish(),
})

/**
 * A custom game: a saved Doot game hosted at /host/g/<savedId> (D9, D13). Not used in v0;
 * the slot exists so the launcher can be built against it.
 */
const customGameSchema = z.strictObject({
  savedId: z.string().regex(/^[A-Za-z0-9_-]+$/, 'must be a URL-safe saved-game id'),
  name: z.string().min(1),
  blurb: z.string().min(1),
  ...presentation,
  minPlayers: playerCount,
  maxPlayers: playerCount.nullish(),
  /** Root-relative cover URL, e.g. "/covers/quip-clash.jpg". */
  cover: z.string().startsWith('/'),
})

export const overlaySchema = z.strictObject({
  /** In display order. */
  shelves: z.array(shelfSchema).min(1),
  /** Doot ids deliberately not shown. */
  hidden: z.array(z.string().min(1)).default([]),
  games: z.array(overlayGameSchema).default([]),
  custom: z.array(customGameSchema).nullish().transform((v) => v ?? []),
})

export type Overlay = z.infer<typeof overlaySchema>
export type OverlayGame = Overlay['games'][number]
export type CustomGame = Overlay['custom'][number]
/** What tests and callers may pass in before defaults are applied. */
export type OverlayInput = z.input<typeof overlaySchema>

export function parseOverlay(data: unknown, source = 'overlay'): Overlay {
  const result = overlaySchema.safeParse(data)
  if (!result.success) {
    throw new Error(`${source} is not a valid overlay:\n${z.prettifyError(result.error)}`)
  }
  return result.data
}

export function parseOverlayYaml(text: string, source = 'overlay'): Overlay {
  return parseOverlay(parse(text, { prettyErrors: true }), source)
}

export async function loadOverlay(file: string): Promise<Overlay> {
  return parseOverlayYaml(await readFile(file, 'utf8'), displayPath(file))
}
