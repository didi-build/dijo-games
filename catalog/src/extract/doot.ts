/** Side-effecting helpers around a Doot checkout: clone at the pin, run the probe, list covers. */
import { execFileSync } from 'node:child_process'
import { existsSync, mkdtempSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { PROBE_FILE, PROBE_OUT_ENV, PROBE_SOURCE } from './probe.ts'

const COVERS_DIR = 'apps/web/public/covers'

function run(cmd: string, args: string[], cwd: string, env?: NodeJS.ProcessEnv): string {
  return execFileSync(cmd, args, { cwd, env: { ...process.env, ...env }, encoding: 'utf8', stdio: ['ignore', 'pipe', 'inherit'] })
}

export function headCommit(dootDir: string): string {
  return run('git', ['rev-parse', 'HEAD'], dootDir).trim()
}

/** Shallow-clone `repo` at exactly `commit` into `dir` (must not exist or be empty) and install. */
export function cloneAt(repo: string, commit: string, dir: string): void {
  console.error(`Cloning ${repo} @ ${commit} into ${dir}`)
  run('git', ['init', '--quiet', dir], process.cwd())
  run('git', ['remote', 'add', 'origin', repo], dir)
  run('git', ['fetch', '--quiet', '--depth', '1', 'origin', commit], dir)
  run('git', ['checkout', '--quiet', '--detach', 'FETCH_HEAD'], dir)
  console.error('Installing Doot dependencies (pnpm install --frozen-lockfile)')
  execFileSync('pnpm', ['install', '--frozen-lockfile'], { cwd: dir, stdio: ['ignore', 'inherit', 'inherit'] })
}

/** Raw manifest rows, read through Doot's own Vitest. Leaves the checkout as it found it. */
export function runProbe(dootDir: string): unknown {
  const probe = join(dootDir, PROBE_FILE)
  if (existsSync(probe)) throw new Error(`${probe} already exists; remove it first (left over from a crashed run?)`)
  const outDir = mkdtempSync(join(tmpdir(), 'dijo-catalog-'))
  const out = join(outDir, 'rows.json')
  writeFileSync(probe, PROBE_SOURCE)
  try {
    execFileSync('pnpm', ['exec', 'vitest', 'run', PROBE_FILE, '--no-cache'], {
      cwd: dootDir,
      env: { ...process.env, [PROBE_OUT_ENV]: out },
      stdio: ['ignore', 'inherit', 'inherit'],
    })
    return JSON.parse(readFileSync(out, 'utf8'))
  } finally {
    rmSync(probe, { force: true })
    rmSync(outDir, { recursive: true, force: true })
  }
}

export function listCovers(dootDir: string): string[] {
  return readdirSync(join(dootDir, COVERS_DIR), { withFileTypes: true })
    .filter((e) => e.isFile())
    .map((e) => e.name)
    .sort()
}
