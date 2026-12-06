/**
 * DOM glue for remote/keyboard navigation. All decisions live in lib/spatial.ts; this file
 * only reads geometry, moves focus and scrolls.
 *
 * Markup contract: a `[data-nav-row]` element groups `[data-nav-item]` focusables (buttons
 * or links, so Enter activates them natively). Rows are read in DOM order inside the
 * current scope (the open dialog, else the page, which carries `data-nav-page`).
 */
import { onBeforeUnmount, onMounted } from 'vue'
import { directionFromKey, isBackKey, move, type Extent } from '../lib/spatial'

interface Options {
  /** The element whose rows are navigable right now. */
  scope: () => HTMLElement | null
  /** Called on a Back key; return true if it was handled (e.g. a dialog closed). */
  onBack: () => boolean
}

export function prefersReducedMotion(): boolean {
  return typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches
}

function readRows(scope: HTMLElement): HTMLElement[][] {
  return Array.from(scope.querySelectorAll<HTMLElement>('[data-nav-row]')).map((row) =>
    Array.from(row.querySelectorAll<HTMLElement>('[data-nav-item]')).filter(
      (el) => el.getClientRects().length > 0,
    ),
  )
}

/**
 * Focus an element and bring it into view. 'page' centres its row vertically and scrolls
 * the row sideways just enough; 'page-top' (the first row) returns the page to the top;
 * 'none' is for dialogs, which must not scroll the page underneath.
 */
export function focusItem(el: HTMLElement, scroll: 'page' | 'page-top' | 'none' = 'page'): void {
  el.focus({ preventScroll: true })
  if (scroll === 'none') return
  const behavior: ScrollBehavior = prefersReducedMotion() ? 'auto' : 'smooth'
  if (scroll === 'page-top') {
    window.scrollTo({ top: 0, behavior })
  } else {
    el.scrollIntoView({ block: 'center', inline: 'nearest', behavior })
  }
}

/** Focus the scope's preferred starting item (`[data-nav-default]`), else its first item. */
export function focusDefault(scope: HTMLElement | null): boolean {
  if (!scope) return false
  const el =
    scope.querySelector<HTMLElement>('[data-nav-default]') ??
    readRows(scope).find((r) => r.length > 0)?.[0]
  if (!el) return false
  el.focus({ preventScroll: true })
  return true
}

export function useSpatialNav(options: Options): void {
  let anchorX: number | undefined
  let lastFocused: Element | null = null

  function onKeydown(e: KeyboardEvent) {
    if (e.altKey || e.ctrlKey || e.metaKey) return

    if (isBackKey(e)) {
      if (options.onBack()) e.preventDefault()
      return
    }

    const dir = directionFromKey(e.key)
    const scope = options.scope()
    if (!dir || !scope) return
    e.preventDefault()

    const rows = readRows(scope)
    const active = document.activeElement
    const row = rows.findIndex((items) => items.some((el) => el === active))
    if (row < 0) {
      focusDefault(scope)
      anchorX = undefined
      return
    }
    const col = rows[row]!.findIndex((el) => el === active)

    // A mouse click or tap moved focus since our last move: the old anchor is stale.
    if (active !== lastFocused) anchorX = undefined

    const extents: Extent[][] = rows.map((items) =>
      items.map((el) => {
        const r = el.getBoundingClientRect()
        return { left: r.left, right: r.right }
      }),
    )
    const next = move(extents, { row, col }, dir, anchorX)
    if (!next) return

    const target = rows[next.pos.row]![next.pos.col]!
    anchorX = next.anchorX
    const isPage = scope.hasAttribute('data-nav-page')
    focusItem(target, !isPage ? 'none' : next.pos.row === 0 ? 'page-top' : 'page')
    lastFocused = target
  }

  onMounted(() => window.addEventListener('keydown', onKeydown))
  onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown))
}
