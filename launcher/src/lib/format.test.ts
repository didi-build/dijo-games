import { describe, expect, it } from 'vitest'
import { bestWithLabel, playersLabel } from './format'

describe('labels', () => {
  it('formats player ranges', () => {
    expect(playersLabel({ min: 3, max: null, bestWith: null })).toBe('3+ players')
    expect(playersLabel({ min: 2, max: 10, bestWith: null })).toBe('2–10 players')
    expect(playersLabel({ min: 2, max: 2, bestWith: null })).toBe('2 players')
    expect(playersLabel({ min: 1, max: 1, bestWith: null })).toBe('1 player')
  })
  it('formats best-with', () => {
    expect(bestWithLabel({ min: 3, max: null, bestWith: [4, 8] })).toBe('Best with 4–8')
    expect(bestWithLabel({ min: 3, max: null, bestWith: null })).toBeNull()
  })
})
