/**
 * SQLite helpers for backup and restore, through the SAME libSQL engine Doot uses.
 *
 * Inside the Doot image the client lives in Nitro's bundled server output, at the
 * absolute path upstream's own docker/predeploy-snapshot.mjs imports. LIBSQL_CLIENT
 * overrides it (host tests point it at an npm-installed @libsql/client).
 */
import { resolve } from 'node:path'
import { pathToFileURL } from 'node:url'

const IMAGE_CLIENT = '/app/.output/server/node_modules/@libsql/client/lib-esm/node.js'

let createClient
async function client(path) {
  if (!createClient) {
    const where = process.env.LIBSQL_CLIENT || IMAGE_CLIENT
    ;({ createClient } = await import(pathToFileURL(where).href))
  }
  return createClient({ url: `file:${path}` })
}

/** Where the live database is: DB_PATH, else Doot's DATABASE_URL (file:...), resolved like Doot does from /app. */
export function liveDbPath(env = process.env) {
  if (env.DB_PATH) return resolve(env.DB_PATH)
  const url = (env.DATABASE_URL || 'file:./.data/doot.sqlite').trim()
  if (!url.startsWith('file:')) throw new Error(`DATABASE_URL is not a local file: database (${url})`)
  return resolve('/app', url.slice('file:'.length))
}

/**
 * Online, transaction-consistent snapshot of `src` into `dest` (VACUUM INTO; upstream's
 * proven approach). Safe while Doot keeps writing: it only takes a read transaction, so
 * it also works on a read-only mount. Never a raw file copy.
 */
export async function snapshot(src, dest) {
  const c = await client(src)
  try {
    // Doot is a separate process: wait for its write locks instead of failing with
    // SQLITE_BUSY (seen in the host test with a concurrent writer).
    await c.execute('PRAGMA busy_timeout = 30000')
    await c.execute(`VACUUM INTO '${dest.replace(/'/g, "''")}'`)
  } finally {
    c.close()
  }
}

/**
 * Full PRAGMA integrity_check plus row counts of Doot's main tables. Throws with a
 * clear message when the file is not a SQLite database, is damaged, or is not Doot's
 * (no `games` table). Returns { users, games }.
 */
export async function verify(path) {
  const c = await client(path)
  try {
    let verdict
    try {
      const r = await c.execute('PRAGMA integrity_check')
      verdict = r.rows.map((row) => Object.values(row)[0]).join('; ')
    } catch (err) {
      throw new Error(`SQLite check failed: ${err.message}`)
    }
    if (verdict !== 'ok') throw new Error(`integrity_check failed: ${verdict.slice(0, 300)}`)
    const count = async (table) => {
      const r = await c.execute(`SELECT count(*) AS n FROM "${table}"`).catch(() => null)
      return r ? Number(r.rows[0].n) : null
    }
    const games = await count('games')
    if (games === null) throw new Error('no "games" table: this is not a Doot database')
    return { users: await count('user'), games }
  } finally {
    c.close()
  }
}
