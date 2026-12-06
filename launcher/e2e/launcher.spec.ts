/**
 * Keyboard-only (TV remote) checks against the built launcher with the fixture catalog.
 * No mouse is used anywhere in these tests.
 */
import { expect, test, type Page } from '@playwright/test'

const shots = 'test-results/screenshots'

async function ready(page: Page) {
  await page.goto('/games/')
  await expect(page.locator('[data-nav-default]')).toBeFocused()
  await page.evaluate(() => document.fonts.ready)
}

/** The data-* attribute of the focused element, or of its row's section. */
async function focused(page: Page) {
  return page.evaluate(() => {
    const el = document.activeElement as HTMLElement | null
    return {
      gameId: el?.dataset.gameId ?? null,
      chip: el?.dataset.chip ?? null,
      shelf: el?.closest<HTMLElement>('[data-shelf]')?.dataset.shelf ?? null,
    }
  })
}

async function settle(page: Page) {
  // Let smooth scrolling finish and lazy covers decode before a screenshot.
  await page.waitForTimeout(600)
  await page.waitForFunction(() =>
    Array.from(document.images)
      .filter((img) => {
        const r = img.getBoundingClientRect()
        return r.bottom > 0 && r.top < innerHeight && r.right > 0 && r.left < innerWidth
      })
      .every((img) => img.complete),
  )
}

test('remote: open a game in the 3rd shelf, Host links to Doot, Back closes', async ({ page }) => {
  await ready(page)
  const shelves = await page.locator('section[data-shelf]:not([data-shelf="featured"])').evaluateAll((els) =>
    els.map((el) => (el as HTMLElement).dataset.shelf!),
  )
  const third = shelves[2]!

  for (let i = 0; i < 10 && (await focused(page)).shelf !== third; i++) await page.keyboard.press('ArrowDown')
  expect((await focused(page)).shelf).toBe(third)
  await page.keyboard.press('ArrowRight')
  const { gameId, shelf } = await focused(page)
  expect(shelf).toBe(third)
  expect(gameId).toBeTruthy()
  await expect(page.locator(`[data-game-id="${gameId}"]`)).toBeInViewport()

  await page.keyboard.press('Enter')
  const dialog = page.getByRole('dialog')
  await expect(dialog).toBeVisible()
  const host = dialog.locator('[data-host]')
  await expect(host).toBeFocused()
  await expect(host).toHaveAttribute('href', `/host/${gameId}`)

  // Remote focus stays trapped in the dialog: Right goes to Back, Down goes nowhere.
  await page.keyboard.press('ArrowRight')
  await expect(dialog.locator('[data-back]')).toBeFocused()
  await page.keyboard.press('ArrowDown')
  await expect(dialog.locator('[data-back]')).toBeFocused()
  await page.keyboard.press('ArrowLeft')
  await settle(page)
  await page.screenshot({ path: `${shots}/detail-1080.png` })

  await page.keyboard.press('Escape')
  await expect(dialog).toHaveCount(0)
  expect((await focused(page)).gameId).toBe(gameId)
})

test('remote: Backspace and webOS Back (461) also close the detail', async ({ page }) => {
  await ready(page)
  await page.keyboard.press('Enter')
  await expect(page.getByRole('dialog')).toBeVisible()
  await page.keyboard.press('Backspace')
  await expect(page.getByRole('dialog')).toHaveCount(0)

  await page.keyboard.press('Enter')
  await expect(page.getByRole('dialog')).toBeVisible()
  await page.evaluate(() =>
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Unidentified', keyCode: 461, bubbles: true })),
  )
  await expect(page.getByRole('dialog')).toHaveCount(0)
})

test('remote: chip "2" hides every game that needs more than 2 players', async ({ page }) => {
  await ready(page)
  await settle(page)
  await page.screenshot({ path: `${shots}/home-1080.png` })

  await page.keyboard.press('ArrowUp')
  expect((await focused(page)).chip).toBe('any')
  for (let i = 0; i < 6 && (await focused(page)).chip !== '2'; i++) await page.keyboard.press('ArrowRight')
  expect((await focused(page)).chip).toBe('2')
  await page.keyboard.press('Enter')
  await expect(page.locator('[data-chip="2"]')).toHaveAttribute('aria-pressed', 'true')

  const cards = page.locator('[data-game-id]')
  await expect(cards.first()).toBeVisible()
  const players = await cards.evaluateAll((els) =>
    els.map((el) => ({ min: Number((el as HTMLElement).dataset.min), max: (el as HTMLElement).dataset.max })),
  )
  expect(players.length).toBeGreaterThan(0)
  for (const p of players) {
    expect(p.min).toBeLessThanOrEqual(2)
    if (p.max) expect(Number(p.max)).toBeGreaterThanOrEqual(2)
  }
  await settle(page)
  await page.screenshot({ path: `${shots}/filtered-1080.png` })

  // Down from the chips lands in the first remaining shelf.
  await page.keyboard.press('ArrowDown')
  expect((await focused(page)).gameId).toBeTruthy()
})

test('remote: Surprise Us! opens a game from the current filter, not the same twice', async ({ page }) => {
  await ready(page)
  await page.keyboard.press('ArrowUp')
  for (let i = 0; i < 6 && (await focused(page)).chip !== '2'; i++) await page.keyboard.press('ArrowRight')
  await page.keyboard.press('Enter')
  for (let i = 0; i < 8; i++) await page.keyboard.press('ArrowRight')
  await expect(page.locator('[data-surprise]')).toBeFocused()

  let last = ''
  for (let i = 0; i < 6; i++) {
    await page.keyboard.press('Enter')
    const dialog = page.getByRole('dialog')
    const id = (await dialog.getAttribute('data-detail'))!
    expect(id).not.toBe(last)
    const min = await page.locator(`[data-game-id="${id}"]`).first().getAttribute('data-min')
    expect(Number(min)).toBeLessThanOrEqual(2)
    const href = await dialog.locator('[data-host]').getAttribute('href')
    expect(href).toBe(`/host/${id}`)
    last = id
    await page.keyboard.press('Escape')
    await expect(page.locator('[data-surprise]')).toBeFocused()
  }
})

for (const size of [
  { name: '720', width: 1280, height: 720 },
  { name: 'phone', width: 390, height: 844 },
]) {
  test(`screenshots at ${size.width}x${size.height}`, async ({ page }) => {
    await page.setViewportSize({ width: size.width, height: size.height })
    await ready(page)
    await settle(page)
    await page.screenshot({ path: `${shots}/home-${size.name}.png` })

    await page.keyboard.press('ArrowUp')
    for (let i = 0; i < 6 && (await focused(page)).chip !== '2'; i++) await page.keyboard.press('ArrowRight')
    await page.keyboard.press('Enter')
    await settle(page)
    await page.screenshot({ path: `${shots}/filtered-${size.name}.png` })
    for (let i = 0; i < 2; i++) await page.keyboard.press('ArrowDown')
    await page.keyboard.press('ArrowRight')

    await page.keyboard.press('Enter')
    await expect(page.getByRole('dialog')).toBeVisible()
    await settle(page)
    await page.screenshot({ path: `${shots}/detail-${size.name}.png` })
  })
}

test('remote: the chosen chip survives leaving the launcher and coming back', async ({ page }) => {
  await ready(page)
  await page.keyboard.press('ArrowUp')
  for (let i = 0; i < 6 && (await focused(page)).chip !== '3'; i++) await page.keyboard.press('ArrowRight')
  await page.keyboard.press('Enter')
  await expect(page.locator('[data-chip="3"]')).toHaveAttribute('aria-pressed', 'true')

  // A full page load elsewhere and back, like Host -> Doot -> "Pick another game".
  await page.goto('/host/stub')
  await ready(page)
  await expect(page.locator('[data-chip="3"]')).toHaveAttribute('aria-pressed', 'true')
  await expect(page.locator('[data-chip="any"]')).toHaveAttribute('aria-pressed', 'false')
})
