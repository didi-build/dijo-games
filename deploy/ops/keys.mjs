/** Backup object naming, shared by backup and restore: <prefix>doot-<UTC stamp>.sqlite.gz */

export function prefixFromEnv(env = process.env) {
  const p = env.BACKUP_PREFIX ?? 'backups/'
  return p && !p.endsWith('/') ? `${p}/` : p
}

const escape = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')

/** Matches only keys this tool wrote, so retention never touches anything else. */
export function backupPattern(prefix) {
  return new RegExp(`^${escape(prefix)}doot-\\d{8}T\\d{6}Z\\.sqlite\\.gz$`)
}
