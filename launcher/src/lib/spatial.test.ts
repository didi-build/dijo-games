import { describe, expect, it } from 'vitest'
import { closestCol, directionFromKey, isBackKey, move, type Extent } from './spatial'

/** n items of width w starting at x0 with a gap. */
function row(n: number, x0 = 0, w = 100, gap = 20): Extent[] {
  return Array.from({ length: n }, (_, i) => ({ left: x0 + i * (w + gap), right: x0 + i * (w + gap) + w }))
}

describe('move left/right', () => {
  const rows = [row(4)]
  it('moves within a row', () => {
    expect(move(rows, { row: 0, col: 1 }, 'right')?.pos).toEqual({ row: 0, col: 2 })
    expect(move(rows, { row: 0, col: 1 }, 'left')?.pos).toEqual({ row: 0, col: 0 })
  })
  it('stops at the ends', () => {
    expect(move(rows, { row: 0, col: 0 }, 'left')).toBeNull()
    expect(move(rows, { row: 0, col: 3 }, 'right')).toBeNull()
  })
  it('resets the anchor to the new item', () => {
    expect(move(rows, { row: 0, col: 0 }, 'right', 999)?.anchorX).toBe(170)
  })
})

describe('move up/down', () => {
  it('keeps the horizontal position between rows of different sizes', () => {
    const chips = row(7, 0, 60, 10) // centers 30, 100, 170, ...
    const featured = row(3, 0, 400, 20) // 0-400, 420-820, 840-1240
    const cards = row(6, 0, 200, 20)
    const rows = [chips, featured, cards]
    // chip 6 (x 450..510) → featured card 1 (420..820)
    expect(move(rows, { row: 0, col: 6 }, 'down')?.pos).toEqual({ row: 1, col: 1 })
    // featured card 1 (center 620) → card spanning 620: 660-860 is col 3? 440-640 is col 2
    expect(move(rows, { row: 1, col: 1 }, 'down')?.pos).toEqual({ row: 2, col: 2 })
  })

  it('keeps the anchor across several vertical moves', () => {
    const rows = [row(5), row(1), row(5)]
    const down1 = move(rows, { row: 0, col: 3 }, 'down')!
    expect(down1.pos).toEqual({ row: 1, col: 0 })
    const down2 = move(rows, down1.pos, 'down', down1.anchorX)!
    expect(down2.pos).toEqual({ row: 2, col: 3 })
    const up = move(rows, down2.pos, 'up', down2.anchorX)!
    const up2 = move(rows, up.pos, 'up', up.anchorX)!
    expect(up2.pos).toEqual({ row: 0, col: 3 })
  })

  it('skips empty rows and stops at the top and bottom', () => {
    const rows = [row(2), [], row(2)]
    expect(move(rows, { row: 0, col: 1 }, 'down')?.pos).toEqual({ row: 2, col: 1 })
    expect(move(rows, { row: 0, col: 0 }, 'up')).toBeNull()
    expect(move(rows, { row: 2, col: 0 }, 'down')).toBeNull()
  })

  it('works when a row is scrolled (negative or off-screen positions)', () => {
    const scrolled = row(8, -600)
    const rows = [row(3), scrolled]
    // anchor 50 → the scrolled item covering x=50: items at -600 + i*120 → i=5 spans 0..100
    expect(move(rows, { row: 0, col: 0 }, 'down')?.pos).toEqual({ row: 1, col: 5 })
  })

  it('returns null for an invalid position', () => {
    expect(move([row(2)], { row: 3, col: 0 }, 'down')).toBeNull()
    expect(move([row(2)], { row: 0, col: 9 }, 'left')).toBeNull()
  })
})

describe('closestCol', () => {
  it('prefers an item that spans x, else the nearest center', () => {
    expect(closestCol(row(3), 130)).toBe(1)
    expect(closestCol(row(3), 110)).toBe(0) // in the gap, nearer item 0's center (50) vs 1's (170): 60 vs 60 → first wins
    expect(closestCol(row(3), 5000)).toBe(2)
  })
})

describe('keys', () => {
  it('maps arrows and back keys', () => {
    expect(directionFromKey('ArrowUp')).toBe('up')
    expect(directionFromKey('Enter')).toBeNull()
    expect(isBackKey({ key: 'Escape' })).toBe(true)
    expect(isBackKey({ key: 'Backspace' })).toBe(true)
    expect(isBackKey({ key: 'Unidentified', keyCode: 461 })).toBe(true)
    expect(isBackKey({ key: 'Enter', keyCode: 13 })).toBe(false)
  })
})

