/**
 * Nightly Doot database backup: snapshot -> integrity check -> gzip -> upload to the
 * private backup bucket -> read back and compare -> keep the newest BACKUP_KEEP.
 *
 * On the VM: `backup-db.sh` (systemd timer) runs it as the compose `backup` service, in
 * the Doot image with the data volume mounted read-only. On a host:
 *   DB_PATH=./doot.sqlite LIBSQL_CLIENT=.../@libsql/client/lib-esm/node.js \
 *   BACKUP_ENDPOINT=... BACKUP_BUCKET=... BACKUP_ACCESS_KEY_ID=... BACKUP_SECRET_ACCESS_KEY=... \
 *   node backup.mjs
 *
 * Env: BACKUP_* (see s3.mjs), BACKUP_PREFIX (default "backups/"), BACKUP_KEEP (default 14),
 *      DB_PATH or DATABASE_URL, DOOT_PUBLIC_BUCKET (Doot's SPACES_BUCKET, refused as target).
 * Exits non-zero on any failure; nothing is deleted unless the new backup verified.
 */
import { createHash } from 'node:crypto'
import { mkdtempSync, readFileSync, rmSync, statSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { gzipSync } from 'node:zlib'
import { backupPattern, prefixFromEnv } from './keys.mjs'
import { configFromEnv, createS3 } from './s3.mjs'
import { liveDbPath, snapshot, verify } from './sqlite.mjs'

const log = (msg) => console.log(`dijo-backup: ${msg}`)
const sha = (b) => createHash('sha256').update(b).digest('hex')

const cfg = configFromEnv()
// Doot's own bucket may be publicly readable (editor images); backups hold accounts and
// password hashes, so they must live in a separate private bucket.
if (process.env.DOOT_PUBLIC_BUCKET && process.env.DOOT_PUBLIC_BUCKET === cfg.bucket) {
  throw new Error(`BACKUP_BUCKET must not be Doot's bucket (${cfg.bucket}); use a private one`)
}
const prefix = prefixFromEnv()
const keep = Number(process.env.BACKUP_KEEP || 14)
if (!Number.isInteger(keep) || keep < 1) throw new Error(`BACKUP_KEEP must be a positive integer`)
const s3 = createS3(cfg)

const src = liveDbPath()
statSync(src) // fail loudly if the volume or path is wrong, never back up "nothing"
const stamp = new Date().toISOString().replace(/[-:]/g, '').replace(/\.\d{3}Z$/, 'Z') // 20261207T040000Z
const key = `${prefix}doot-${stamp}.sqlite.gz`
const dir = mkdtempSync(join(tmpdir(), 'dijo-backup-'))

try {
  // 1. Snapshot and check it before it leaves the machine.
  const snap = join(dir, 'snapshot.sqlite')
  await snapshot(src, snap)
  const counts = await verify(snap)
  log(`snapshot of ${src}: ${statSync(snap).size} bytes, integrity ok, users=${counts.users} games=${counts.games}`)

  // 2. Upload, then read it back: the stored bytes must be exactly what we sent.
  const gz = gzipSync(readFileSync(snap), { level: 9 })
  await s3.put(key, gz)
  const back = await s3.get(key)
  if (back.length === 0 || back.length !== gz.length || sha(back) !== sha(gz)) {
    throw new Error(`uploaded ${key} does not match: sent ${gz.length} bytes, read back ${back.length}`)
  }
  log(`uploaded and verified ${key} (${gz.length} bytes, sha256 ${sha(gz).slice(0, 12)})`)

  // 3. Retention: newest `keep` of OUR keys stay (timestamps sort lexicographically).
  const ours = (await s3.list(prefix)).map((o) => o.key).filter((k) => backupPattern(prefix).test(k)).sort()
  const kept = ours.slice(-keep)
  if (!kept.includes(key)) throw new Error(`${key} is not among the newest ${keep} backups (clock skew?); pruned nothing`)
  for (const old of ours.slice(0, -keep)) {
    await s3.delete(old)
    log(`pruned ${old}`)
  }
  log(`done: ${kept.length} backup(s) kept, newest ${key}`)
} finally {
  rmSync(dir, { recursive: true, force: true })
}
