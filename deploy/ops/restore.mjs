/**
 * Restore steps for a Doot database backup. `restore-db.sh` drives them on the VM (as
 * the compose `restore` service: Doot image, data volume read-write, user node):
 *
 *   node restore.mjs list                        newest first, with sizes
 *   node restore.mjs fetch <key|latest> <staged>  download, gunzip, verify -> <staged>
 *   node restore.mjs swap <staged> <stamp>        live DB -> *.pre-restore-<stamp>, staged -> live
 *
 * <staged> is relative to the live DB's directory (the volume), so `swap` is a same-
 * filesystem rename. `fetch` runs while Doot is up; only `swap` needs Doot stopped.
 * Env: as backup.mjs (BACKUP_*, DB_PATH or DATABASE_URL, LIBSQL_CLIENT).
 */
import { existsSync, mkdirSync, renameSync, rmSync, writeFileSync } from 'node:fs'
import { basename, dirname, join } from 'node:path'
import { gunzipSync } from 'node:zlib'
import { backupPattern, prefixFromEnv } from './keys.mjs'
import { configFromEnv, createS3 } from './s3.mjs'
import { liveDbPath, verify } from './sqlite.mjs'

const log = (msg) => console.log(`dijo-restore: ${msg}`)
const fail = (msg) => {
  console.error(`dijo-restore: ERROR: ${msg}`)
  process.exit(2)
}

const live = liveDbPath()
const dataDir = dirname(live)
const inVolume = (rel) => {
  if (!rel || rel.startsWith('/') || rel.split('/').includes('..')) fail(`bad path: ${rel}`)
  return join(dataDir, rel)
}

async function backups() {
  const prefix = prefixFromEnv()
  const s3 = createS3(configFromEnv())
  const list = (await s3.list(prefix)).filter((o) => backupPattern(prefix).test(o.key))
  return { s3, prefix, list: list.sort((a, b) => (a.key < b.key ? 1 : -1)) } // newest first
}

const [cmd, ...args] = process.argv.slice(2)

if (cmd === 'list') {
  const { list } = await backups()
  for (const o of list) console.log(`${o.key}\t${o.size}`)
  log(`${list.length} backup(s)`)
} else if (cmd === 'fetch') {
  const [want, staged] = args
  if (!want || !staged) fail('usage: fetch <key|latest> <staged>')
  const { s3, prefix, list } = await backups()
  const key = want === 'latest' ? list[0]?.key : want
  if (!key) fail(`no backups under ${prefix}`)
  if (!backupPattern(prefix).test(key)) fail(`not a backup key: ${key} (expected ${prefix}doot-<stamp>.sqlite.gz)`)

  const gz = await s3.get(key)
  let raw
  try {
    raw = gunzipSync(gz)
  } catch (err) {
    fail(`${key} is corrupt: not valid gzip (${err.message}); nothing changed`)
  }
  const out = inVolume(staged)
  mkdirSync(dirname(out), { recursive: true })
  writeFileSync(out, raw)
  try {
    const c = await verify(out)
    log(`fetched ${key} -> ${out} (${raw.length} bytes, integrity ok, users=${c.users} games=${c.games})`)
  } catch (err) {
    rmSync(out, { force: true })
    fail(`${key} is corrupt: ${err.message}; nothing changed`)
  }
} else if (cmd === 'swap') {
  const [staged, stamp] = args
  if (!staged || !/^\d{8}T\d{6}Z$/.test(stamp ?? '')) fail('usage: swap <staged> <YYYYMMDDTHHMMSSZ>')
  const from = inVolume(staged)
  if (!existsSync(from)) fail(`staged file missing: ${from}`)
  await verify(from).catch((err) => fail(`staged file failed verification: ${err.message}`))
  // Keep the current DB and its side files. A leftover -journal/-wal next to the
  // restored file would be replayed INTO it and corrupt it (upstream restore notes).
  for (const suffix of ['', '-journal', '-wal', '-shm']) {
    const f = `${live}${suffix}`
    if (existsSync(f)) {
      renameSync(f, `${f}.pre-restore-${stamp}`)
      log(`kept ${basename(f)} as ${basename(f)}.pre-restore-${stamp}`)
    }
  }
  renameSync(from, live)
  log(`restored ${basename(from)} -> ${live}`)
} else {
  fail('usage: restore.mjs list | fetch <key|latest> <staged> | swap <staged> <stamp>')
}
