// v0 smoke test: the whole loop against the composed stack (build plan T4).
//
//   node scripts/smoke-v0.mjs [base-url]        # default http://localhost:8080
//
// 1. The TV (1920x1080) opens /enter/$DIJO_KEY_TV and lands on the real launcher at
//    /games/: 7 shelves, 28 cards, real covers; every cover and Host link in the
//    catalog resolves through Caddy.
// 2. Keyboard only: choose the "2" players chip, walk to Over / Under, open its
//    detail, press Host.
// 3. Doot creates the room; two cookie-less phones (390x844) join /play/<CODE> and
//    play every round to final results.
// 4. The TV clicks "Pick another game" (/explore) and must land back on /games/ with
//    the "2" chip still selected.
// 5. Cookie-less: /games/ redirects to /join, and a code typed there opens /play/<code>.
// 6. Every relay WebSocket went to <base>/relay.
//
// Why Over / Under: VoteBox (smoke-game.mjs) is hidden from the catalog, so the
// launcher can't host it. Over / Under is a catalog game built on the same `guess`
// block VoteBox's choice rounds use, so the phone flow (tap an option, "Lock it in")
// is the one smoke-game already proves; unlike VoteBox it has no rating rounds, every
// round needs an answer, it fits 2 players (min 1), and it sits on the 3rd shelf.
//
// Env: DIJO_KEY_TV (else read from deploy/.env), CHROMIUM_PATH (optional browser
// binary; defaults to /opt/pw-browsers/chromium if present), SMOKE_OUT (screenshot
// dir, default test-results/smoke-v0).
import { mkdirSync } from 'node:fs'
import {
  PHONE, T, TV, assert, assertRelaySockets, baseUrl, dumpPages, joinAsPhone, launchBrowser,
  newDevice, playToResults, readEnvFile, root,
} from './smoke-lib.mjs'

const BASE = baseUrl()
const OUT = process.env.SMOKE_OUT || `${root}test-results/smoke-v0`
const KEY_TV = process.env.DIJO_KEY_TV || readEnvFile('DIJO_KEY_TV')
const GAME = 'over-under'
const SHELF = 'guess-and-bet'
const CHIP = '2'
const EXPECT = { shelves: 7, games: 28 }
const sockets = [] // { who, url }

/** What the launcher's keyboard focus is on. */
function focused(page) {
  return page.evaluate(() => {
    const el = document.activeElement
    return {
      gameId: el?.dataset?.gameId ?? null,
      chip: el?.dataset?.chip ?? null,
      shelf: el?.closest?.('[data-shelf]')?.dataset.shelf ?? null,
    }
  })
}

/** Press `key` until `done(focus)` holds, at most `max` times. */
async function pressUntil(page, key, done, max, what) {
  for (let i = 0; i <= max; i++) {
    if (done(await focused(page))) return
    await page.keyboard.press(key)
  }
  throw new Error(`keyboard: could not reach ${what} (focus on ${JSON.stringify(await focused(page))})`)
}

/** Launcher rendered with covers decoded in the viewport (and fonts), for a fair screenshot. */
async function launcherSettled(page) {
  await page.waitForSelector('[data-nav-default]', T)
  await page.evaluate(() => document.fonts.ready)
  await page.waitForFunction(
    () => Array.from(document.images).some((img) => img.complete && img.naturalWidth > 0),
    null,
    T,
  )
  await page.waitForTimeout(600) // smooth scroll
  await page.waitForFunction(() =>
    Array.from(document.images)
      .filter((img) => {
        const r = img.getBoundingClientRect()
        return r.bottom > 0 && r.top < innerHeight && r.right > 0 && r.left < innerWidth
      })
      .every((img) => img.complete),
  )
}

async function selectedChip(page) {
  return page.locator('[data-chip][aria-pressed="true"]').getAttribute('data-chip')
}

assert(KEY_TV, 'DIJO_KEY_TV is not set (env or deploy/.env)')
mkdirSync(OUT, { recursive: true })
const browser = await launchBrowser()
const started = Date.now()
try {
  // 1. TV enters through the gate and sees the real launcher.
  const tv = await newDevice(browser, sockets, 'tv', TV)
  await tv.goto(`${BASE}/enter/${KEY_TV}`)
  assert(new URL(tv.url()).pathname === '/games/', `TV did not land on /games/ (at ${tv.url()})`)
  await launcherSettled(tv)
  const shelves = await tv.locator('section[data-shelf]:not([data-shelf="featured"])').count()
  const cards = await tv.locator('section[data-shelf]:not([data-shelf="featured"]) [data-game-id]').count()
  assert(shelves === EXPECT.shelves, `launcher shows ${shelves} shelves, want ${EXPECT.shelves}`)
  assert(cards === EXPECT.games, `launcher shows ${cards} cards, want ${EXPECT.games}`)
  const covers = await tv.evaluate(() =>
    Array.from(document.images).filter((img) => img.complete && img.naturalWidth > 0).map((img) => img.src),
  )
  assert(covers.some((src) => new URL(src).pathname.startsWith('/covers/')), 'no /covers/* image loaded')
  console.log(`tv on /games/: ${shelves} shelves, ${cards} cards, ${covers.length} covers decoded`)
  await tv.screenshot({ path: `${OUT}/launcher-home.png` })

  // Every cover (public, Doot) and Host link (gated, Doot) in the real catalog resolves.
  const catalog = await (await tv.request.get(`${BASE}/games/catalog.json`)).json()
  assert(catalog.games.length === EXPECT.games, `catalog.json has ${catalog.games.length} games`)
  for (const game of catalog.games) {
    const cover = await tv.request.get(`${BASE}${game.cover}`, { maxRedirects: 0 })
    assert(cover.status() === 200 && cover.headers()['content-type']?.startsWith('image/'),
      `${game.cover}: HTTP ${cover.status()} ${cover.headers()['content-type']}`)
    const host = await tv.request.get(`${BASE}${game.host}`, { maxRedirects: 0 })
    assert(host.status() === 200, `${game.host} with the cookie: HTTP ${host.status()}`)
  }
  console.log(`all ${catalog.games.length} covers and Host links resolve through Caddy`)

  // 2. Keyboard only: chip "2", then Over / Under, then Host.
  await tv.keyboard.press('ArrowUp')
  await pressUntil(tv, 'ArrowRight', (f) => f.chip === CHIP, 6, `chip ${CHIP}`)
  await tv.keyboard.press('Enter')
  assert((await selectedChip(tv)) === CHIP, `chip ${CHIP} is not selected`)
  await pressUntil(tv, 'ArrowDown', (f) => f.shelf === SHELF, 10, `shelf ${SHELF}`)
  // Down keeps the horizontal position, so start from the row's first card.
  const firstInShelf = await tv.locator(`section[data-shelf="${SHELF}"] [data-game-id]`).first().getAttribute('data-game-id')
  await pressUntil(tv, 'ArrowLeft', (f) => f.gameId === firstInShelf, 10, `the start of ${SHELF}`)
  await pressUntil(tv, 'ArrowRight', (f) => f.gameId === GAME, 10, `game ${GAME}`)
  await tv.keyboard.press('Enter')
  const dialog = tv.getByRole('dialog')
  await dialog.waitFor(T)
  assert((await dialog.getAttribute('data-detail')) === GAME, 'detail opened for the wrong game')
  const hostLink = dialog.locator('[data-host]')
  assert((await hostLink.getAttribute('href')) === `/host/${GAME}`, 'Host link is not /host/<id>')
  assert(await hostLink.evaluate((el) => el === document.activeElement), 'Host is not focused in the detail')
  await tv.waitForTimeout(400) // dialog animation
  await tv.screenshot({ path: `${OUT}/launcher-detail.png` })
  console.log(`keyboard: chip ${CHIP} -> ${SHELF} -> ${GAME} detail, pressing Host`)
  await tv.keyboard.press('Enter')
  await tv.waitForURL(`${BASE}/host/${GAME}`, T)

  // 3. Doot creates the room; two phones join by the QR URL and play to results.
  await tv.waitForSelector('.code', T)
  const code = (await tv.textContent('.code')).trim()
  console.log(`room code ${code}`)
  const phones = []
  for (const name of ['Kojo', 'Diadem']) {
    const page = await newDevice(browser, sockets, name, PHONE)
    await joinAsPhone(page, BASE, code, name)
    console.log(`${name} joined`)
    phones.push({ page, name })
  }
  const rounds = await playToResults(tv, phones)
  await tv.screenshot({ path: `${OUT}/tv-results.png` })
  for (const { page, name } of phones) await page.screenshot({ path: `${OUT}/phone-${name.toLowerCase()}-results.png` })
  console.log(`results on the TV and both phones after ${rounds} rounds`)
  for (const { page, name } of phones) {
    const cookies = await page.context().cookies()
    assert(!cookies.some((c) => c.name === 'dijo_gate'), `${name} has a dijo_gate cookie`)
  }

  // 4. "Pick another game" returns to the launcher, filter intact.
  await tv.click('a:has-text("Pick another game")', T)
  await tv.waitForURL(`${BASE}/games/`, T)
  await launcherSettled(tv)
  const chip = await selectedChip(tv)
  assert(chip === CHIP, `back on /games/ with chip ${chip}, want ${CHIP}`)
  const mins = await tv.locator('[data-game-id]').evaluateAll((els) => els.map((el) => Number(el.dataset.min)))
  assert(mins.length > 0 && mins.every((m) => m <= 2), 'launcher is not filtered to 2 players after the round trip')
  await tv.screenshot({ path: `${OUT}/launcher-back.png` })
  console.log(`"Pick another game" -> /explore -> /games/ with chip ${chip} still selected`)

  // 5. Without the cookie: the launcher is gated, and /join leads into the room.
  const guest = await newDevice(browser, sockets, 'guest', PHONE)
  await guest.goto(`${BASE}/games/`)
  assert(new URL(guest.url()).pathname === '/join', `cookie-less /games/ ended at ${guest.url()}`)
  await guest.fill('#code', code.toLowerCase())
  await guest.click('button[type="submit"]')
  await guest.waitForURL(`${BASE}/play/${code}`, T)
  await guest.waitForSelector('input[placeholder="e.g. Robin"]', T)
  console.log(`cookie-less: /games/ -> /join, code ${code} -> /play/${code}`)

  // 6. Live state only ever went through our relay.
  const relay = assertRelaySockets(sockets, BASE, ['tv', 'Kojo', 'Diadem'])
  console.log(`PASS: v0 loop with ${GAME} (${rounds} rounds) in ${Math.round((Date.now() - started) / 1000)}s, all relay sockets at ${relay}`)
} catch (error) {
  console.log(`FAIL: ${String(error.message).split('\n')[0]}`)
  await dumpPages(browser, OUT)
  process.exitCode = 1
} finally {
  await browser.close()
}
