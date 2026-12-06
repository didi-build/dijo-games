import { chipById } from './filter'

/**
 * Remembers the selected player chip for this tab, so the round trip to a game and back
 * ("Pick another game" -> /explore -> /games/) keeps the filter. sessionStorage is per tab
 * and per origin, which is exactly one TV session.
 *
 * Storage can be missing or throw (private mode, blocked site data, old TV browsers), so
 * every access is guarded and the launcher simply falls back to "Any".
 */
export const CHIP_STORAGE_KEY = 'dijo.launcher.chip'

type ChipStorage = Pick<Storage, 'getItem' | 'setItem'>

/** The session's Storage, or null if the browser refuses to hand it out. */
export function sessionStore(): ChipStorage | null {
  try {
    return typeof sessionStorage === 'undefined' ? null : sessionStorage
  } catch {
    return null
  }
}

/** The remembered chip id, validated against the chip list; "any" if none or unknown. */
export function loadChipId(storage: ChipStorage | null = sessionStore()): string {
  try {
    return chipById(storage?.getItem(CHIP_STORAGE_KEY) ?? 'any').id
  } catch {
    return 'any'
  }
}

export function saveChipId(id: string, storage: ChipStorage | null = sessionStore()): void {
  try {
    storage?.setItem(CHIP_STORAGE_KEY, id)
  } catch {
    // Quota or privacy settings: the filter just won't survive the round trip.
  }
}
