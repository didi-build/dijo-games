import type { Game } from './catalog'

export function playersLabel(p: Game['players']): string {
  if (p.max === null) return `${p.min}+ players`
  if (p.max === p.min) return `${p.min} ${p.min === 1 ? 'player' : 'players'}`
  return `${p.min}–${p.max} players`
}

export function bestWithLabel(p: Game['players']): string | null {
  if (!p.bestWith) return null
  const [a, b] = p.bestWith
  return a === b ? `Best with ${a}` : `Best with ${a}–${b}`
}
