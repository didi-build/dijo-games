/**
 * The sync check (D13): does our overlay still describe Doot's games at the pinned commit?
 * Pure: takes parsed data, returns problems. The CLI prints them and sets the exit code.
 */
import { DOOT_COMMIT } from './doot.ts'
import type { Overlay } from './overlay.ts'
import type { Snapshot } from './snapshot.ts'

export type ProblemCode =
  | 'snapshot-commit'
  | 'missing-overlay'
  | 'unknown-id'
  | 'hidden-and-listed'
  | 'unknown-hidden'
  | 'duplicate-id'
  | 'duplicate-shelf'
  | 'unknown-shelf'
  | 'missing-cover'
  | 'missing-min-players'
  | 'bad-player-range'
  | 'missing-blurb'

export interface Problem {
  code: ProblemCode
  message: string
}

export function checkSync(snapshot: Snapshot, overlay: Overlay, pinnedCommit = DOOT_COMMIT): Problem[] {
  const problems: Problem[] = []
  const report = (code: ProblemCode, message: string): void => {
    problems.push({ code, message })
  }

  if (snapshot.doot.commit !== pinnedCommit) {
    report(
      'snapshot-commit',
      `The Doot snapshot is from ${snapshot.doot.commit}, but the pinned commit is ${pinnedCommit}. ` +
        'Re-run `pnpm catalog:extract` at the pinned commit.',
    )
  }

  const doot = new Map(snapshot.games.map((g) => [g.id, g]))
  const hidden = new Set(overlay.hidden)
  const listed = new Set<string>()
  const shelves = new Set<string>()
  const covers = new Set(snapshot.covers)

  for (const shelf of overlay.shelves) {
    if (shelves.has(shelf.id)) report('duplicate-shelf', `Shelf "${shelf.id}" is defined twice under shelves:.`)
    shelves.add(shelf.id)
  }

  const seenHidden = new Set<string>()
  for (const id of overlay.hidden) {
    if (seenHidden.has(id)) report('duplicate-id', `"${id}" is listed twice under hidden:.`)
    seenHidden.add(id)
    if (!doot.has(id)) {
      report('unknown-hidden', `hidden: names "${id}", which is not a Doot game at this commit. Remove it.`)
    }
  }

  for (const entry of overlay.games) {
    const where = `games: entry "${entry.id}"`
    if (listed.has(entry.id)) report('duplicate-id', `"${entry.id}" has more than one entry under games:.`)
    listed.add(entry.id)
    if (!shelves.has(entry.shelf)) {
      report('unknown-shelf', `${where} uses shelf "${entry.shelf}", which is not defined under shelves:.`)
    }
    const game = doot.get(entry.id)
    if (!game) {
      report('unknown-id', `${where} is not a Doot game at this commit. Check the id or remove the entry.`)
      continue
    }
    if (hidden.has(entry.id)) {
      report('hidden-and-listed', `"${entry.id}" is both under hidden: and under games:. Pick one.`)
    }
    if (!covers.has(`${entry.id}.jpg`)) {
      report('missing-cover', `${where}: Doot has no cover file covers/${entry.id}.jpg.`)
    }
    if (!entry.blurb && !game.description.trim()) {
      report('missing-blurb', `${where}: Doot has no description; add a blurb.`)
    }
    const min = entry.minPlayers ?? game.minPlayers
    if (min === null) {
      report('missing-min-players', `${where}: Doot sets no minPlayers; add a minPlayers override.`)
    } else {
      checkPlayers(where, min, game.maxPlayers, entry.bestWith ?? null, report)
    }
  }

  const seenCustom = new Set<string>()
  for (const entry of overlay.custom) {
    const where = `custom: entry "${entry.savedId}"`
    if (seenCustom.has(entry.savedId)) report('duplicate-id', `${where} appears more than once.`)
    seenCustom.add(entry.savedId)
    if (!shelves.has(entry.shelf)) {
      report('unknown-shelf', `${where} uses shelf "${entry.shelf}", which is not defined under shelves:.`)
    }
    checkPlayers(where, entry.minPlayers, entry.maxPlayers ?? null, entry.bestWith ?? null, report)
  }

  for (const game of snapshot.games) {
    if (listed.has(game.id) || hidden.has(game.id)) continue
    const kind = game.flagship ? 'flagship game' : 'building block (not a flagship)'
    report(
      'missing-overlay',
      `Doot ${kind} "${game.id}" (${game.name}) has no entry in games.yaml. ` +
        'Add it under games: with a shelf, or list it under hidden:.',
    )
  }

  return problems
}

function checkPlayers(
  where: string,
  min: number,
  max: number | null,
  bestWith: [number, number] | null,
  report: (code: ProblemCode, message: string) => void,
): void {
  if (max !== null && min > max) {
    report('bad-player-range', `${where}: minPlayers ${min} is above maxPlayers ${max}.`)
  }
  if (bestWith && (bestWith[0] < min || (max !== null && bestWith[1] > max))) {
    report(
      'bad-player-range',
      `${where}: bestWith [${bestWith.join(', ')}] is outside the playable range ${min}–${max ?? 'no limit'}.`,
    )
  }
}

/** Human-readable report, including the id-level diff between Doot and the overlay. */
export function formatProblems(problems: Problem[], snapshot: Snapshot, overlay: Overlay): string {
  const lines = [`catalog:check failed with ${problems.length} problem(s):`, '']
  for (const p of problems) lines.push(`  ✗ [${p.code}] ${p.message}`)

  const dootIds = new Set(snapshot.games.map((g) => g.id))
  const covered = new Set([...overlay.hidden, ...overlay.games.map((g) => g.id)])
  const onlyDoot = [...dootIds].filter((id) => !covered.has(id)).sort()
  const onlyOverlay = [...covered].filter((id) => !dootIds.has(id)).sort()
  if (onlyDoot.length || onlyOverlay.length) {
    lines.push('', `Diff of game ids (Doot @ ${snapshot.doot.commit.slice(0, 12)} vs games.yaml):`)
    for (const id of onlyDoot) lines.push(`  + ${id}    (in Doot, missing from games.yaml)`)
    for (const id of onlyOverlay) lines.push(`  - ${id}    (in games.yaml, not in Doot)`)
  }
  return lines.join('\n')
}
