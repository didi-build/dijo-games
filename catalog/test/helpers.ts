import { parseOverlay, type Overlay, type OverlayInput } from '../src/overlay.ts'
import { parseSnapshot, type DootGame, type Snapshot } from '../src/snapshot.ts'

export const PIN = 'a'.repeat(40)

export function dootGame(id: string, extra: Partial<DootGame> = {}): DootGame {
  return { id, name: id.toUpperCase(), description: `Doot says ${id}.`, minPlayers: 3, maxPlayers: null, flagship: true, ...extra }
}

export function snapshot(games: DootGame[], covers = games.map((g) => `${g.id}.jpg`)): Snapshot {
  return parseSnapshot({ doot: { repo: 'https://example.invalid/doot.git', commit: PIN }, games, covers })
}

export function overlay(input: Partial<OverlayInput> = {}): Overlay {
  return parseOverlay({
    shelves: [
      { id: 'laughs', name: 'Laughs' },
      { id: 'quiz', name: 'Quiz' },
    ],
    ...input,
  })
}
