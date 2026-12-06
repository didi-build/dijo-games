/**
 * The catalog as the launcher sees it. Types and the D14 predicate come from the shared
 * contract (owned by the catalog build); this module only loads and sanity-checks the file.
 */
export type { CatalogV1, Game, Shelf } from '../../../catalog/contract'
export { fitsPlayers } from '../../../catalog/contract'
import type { CatalogV1 } from '../../../catalog/contract'

/** catalog.json lives next to index.html, so it follows the base path (/games/ in production). */
export function catalogUrl(base: string): string {
  return `${base.endsWith('/') ? base : `${base}/`}catalog.json`
}

export function parseCatalog(data: unknown): CatalogV1 {
  const c = data as Partial<CatalogV1> | null
  if (!c || c.version !== 1 || !Array.isArray(c.shelves) || !Array.isArray(c.games)) {
    throw new Error('catalog.json is not a version 1 catalog')
  }
  return c as CatalogV1
}

export async function loadCatalog(url: string, fetchFn: typeof fetch = fetch): Promise<CatalogV1> {
  const res = await fetchFn(url, { cache: 'no-cache' })
  if (!res.ok) throw new Error(`Could not load the games (HTTP ${res.status})`)
  return parseCatalog(await res.json())
}
