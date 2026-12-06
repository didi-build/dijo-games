/**
 * Spatial navigation math for a TV remote, kept free of the DOM so it can be unit-tested.
 *
 * The focus graph is a list of rows (top to bottom); each row is a list of items (left to
 * right) described by their horizontal extent on screen. Left/right moves within a row and
 * stops at the ends. Up/down moves to the nearest non-empty row and picks the item closest
 * to an "anchor" x, which is kept across vertical moves so going down and back up lands
 * where you started, the way TV launchers behave.
 */
export type Direction = 'left' | 'right' | 'up' | 'down'

export interface Extent {
  left: number
  right: number
}

export interface Pos {
  row: number
  col: number
}

export interface Move {
  pos: Pos
  /** Horizontal position to aim for on the next vertical move. */
  anchorX: number
}

const center = (e: Extent) => (e.left + e.right) / 2

/** Index of the item in the row closest to x (an item that spans x wins outright). */
export function closestCol(items: readonly Extent[], x: number): number {
  let best = 0
  let bestDist = Number.POSITIVE_INFINITY
  items.forEach((item, i) => {
    const dist = x >= item.left && x <= item.right ? 0 : Math.abs(center(item) - x)
    if (dist < bestDist) {
      best = i
      bestDist = dist
    }
  })
  return best
}

export function move(
  rows: readonly (readonly Extent[])[],
  from: Pos,
  dir: Direction,
  anchorX?: number,
): Move | null {
  const row = rows[from.row]
  const here = row?.[from.col]
  if (!row || !here) return null

  if (dir === 'left' || dir === 'right') {
    const col = from.col + (dir === 'left' ? -1 : 1)
    const target = row[col]
    return target ? { pos: { row: from.row, col }, anchorX: center(target) } : null
  }

  const step = dir === 'up' ? -1 : 1
  for (let r = from.row + step; r >= 0 && r < rows.length; r += step) {
    const items = rows[r]!
    if (items.length === 0) continue
    const x = anchorX ?? center(here)
    return { pos: { row: r, col: closestCol(items, x) }, anchorX: x }
  }
  return null
}

/** Map a keyboard event to a direction (also covers TV remotes, which send arrow keys). */
export function directionFromKey(key: string): Direction | null {
  switch (key) {
    case 'ArrowLeft':
      return 'left'
    case 'ArrowRight':
      return 'right'
    case 'ArrowUp':
      return 'up'
    case 'ArrowDown':
      return 'down'
    default:
      return null
  }
}

/** Back on a remote: Escape, Backspace, or LG webOS's Back (keyCode 461). */
export function isBackKey(e: { key: string; keyCode?: number }): boolean {
  return e.key === 'Escape' || e.key === 'Backspace' || e.key === 'GoBack' || e.keyCode === 461
}
