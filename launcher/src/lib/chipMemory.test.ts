import { describe, expect, it } from 'vitest'
import { CHIP_STORAGE_KEY, loadChipId, saveChipId } from './chipMemory'

function memoryStorage() {
  const data = new Map<string, string>()
  return {
    data,
    getItem: (k: string) => data.get(k) ?? null,
    setItem: (k: string, v: string) => void data.set(k, v),
  }
}

const throwing = {
  getItem: (): string | null => {
    throw new Error('SecurityError')
  },
  setItem: (): void => {
    throw new Error('QuotaExceededError')
  },
}

describe('chip memory', () => {
  it('round-trips the selected chip', () => {
    const s = memoryStorage()
    saveChipId('5-8', s)
    expect(s.data.get(CHIP_STORAGE_KEY)).toBe('5-8')
    expect(loadChipId(s)).toBe('5-8')
  })

  it('defaults to Any when nothing is stored', () => {
    expect(loadChipId(memoryStorage())).toBe('any')
  })

  it('ignores an unknown stored value', () => {
    const s = memoryStorage()
    s.setItem(CHIP_STORAGE_KEY, '7½')
    expect(loadChipId(s)).toBe('any')
  })

  it('works without storage', () => {
    expect(loadChipId(null)).toBe('any')
    expect(() => saveChipId('2', null)).not.toThrow()
  })

  it('survives storage that throws', () => {
    expect(loadChipId(throwing)).toBe('any')
    expect(() => saveChipId('2', throwing)).not.toThrow()
  })

  it('falls back to Any in Node, where sessionStorage does not exist', () => {
    expect(loadChipId()).toBe('any')
    expect(() => saveChipId('3')).not.toThrow()
  })
})
