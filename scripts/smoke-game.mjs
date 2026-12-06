// Game smoke test: one full VoteBox game through the gate (spike 02, run 2).
//
//   node scripts/smoke-game.mjs [base-url]        # default http://localhost:8080
//
// The TV (1920x1080) enters via /enter/$DIJO_KEY_TV and hosts VoteBox; two phones
// (390x844, no cookie) join /play/<CODE> and every round is played to final
// results. Asserts every relay WebSocket went to <base>/relay.
//
// Env: DIJO_KEY_TV (else read from deploy/.env), CHROMIUM_PATH (optional browser
// binary), SMOKE_OUT (screenshot dir, default test-results/smoke-game).
import { readFileSync, mkdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { chromium } from 'playwright'

const root = fileURLToPath(new URL('..', import.meta.url))
const BASE = (process.argv[2] || process.env.BASE_URL || 'http://localhost:8080').replace(/\/$/, '')
const OUT = process.env.SMOKE_OUT || `${root}test-results/smoke-game`
const KEY_TV = process.env.DIJO_KEY_TV || readEnvFile('DIJO_KEY_TV')
const T = { timeout: 40_000 }
const MAX_ROUNDS = 20

function readEnvFile(name) {
  try {
    const line = readFileSync(`${root}deploy/.env`, 'utf8').split('\n').findLast((l) => l.startsWith(`${name}=`))
    return line ? line.slice(name.length + 1).trim() : ''
  } catch {
    return ''
  }
}

function assert(ok, message) {
  if (!ok) throw new Error(message)
}

// The relay must be ours, same origin as the site, at /relay (D5).
const expectedRelay = `${BASE.replace(/^http/, 'ws')}/relay`
const sockets = [] // { who, url }

async function newDevice(browser, who, options) {
  const context = await browser.newContext(options)
  const page = await context.newPage()
  page.on('websocket', (ws) => sockets.push({ who, url: ws.url() }))
  page.on('console', (m) => {
    if (m.type() === 'error') console.log(`  [${who} console] ${m.text().slice(0, 160)}`)
  })
  return page
}

async function answerIfAsked(phone, name) {
  try {
    await phone.waitForSelector('.opt', { timeout: 8_000 })
  } catch {
    console.log(`  ${name}: no choice input this round (rating rounds are skipped)`)
    return
  }
  await phone.locator('.opt').first().click()
  await phone.click('button:has-text("Lock it in")')
  await phone.waitForSelector('text=Locked in', { timeout: 15_000 })
  console.log(`  ${name} locked in`)
}

async function playRound(host, phones) {
  await host.waitForSelector('button:has-text("Open voting"), button:has-text("Lock voting")', T)
  if (await host.locator('button:has-text("Open voting")').count()) await host.click('button:has-text("Open voting")')
  await Promise.all(phones.map(({ page, name }) => answerIfAsked(page, name)))
  // Once everyone has answered the round may auto-lock and jump to Reveal, so
  // re-check "Lock voting" right before clicking, with a short timeout.
  await host.waitForSelector('button:has-text("Lock voting"), button:has-text("Reveal")', T)
  const lock = host.locator('button:has-text("Lock voting")')
  if (await lock.count()) await lock.click({ timeout: 3_000 }).catch(() => {})
  await host.click('button:has-text("Reveal")', T)
  await host.waitForSelector('button:has-text("Next round"), button:has-text("Final results")', T)
}

assert(KEY_TV, 'DIJO_KEY_TV is not set (env or deploy/.env)')
mkdirSync(OUT, { recursive: true })
const browser = await chromium.launch({
  ...(process.env.CHROMIUM_PATH ? { executablePath: process.env.CHROMIUM_PATH } : {}),
  args: ['--no-sandbox'],
})
const started = Date.now()
try {
  const host = await newDevice(browser, 'tv', { viewport: { width: 1920, height: 1080 } })
  await host.goto(`${BASE}/enter/${KEY_TV}`)
  assert(new URL(host.url()).pathname === '/games/', `TV did not land on /games/ (at ${host.url()})`)
  console.log('tv entered via the gate, landed on /games/')

  await host.goto(`${BASE}/host/votebox`)
  await host.waitForSelector('.code', T)
  const code = (await host.textContent('.code')).trim()
  console.log(`room code ${code}`)

  const phones = []
  for (const name of ['Kojo', 'Diadem']) {
    const page = await newDevice(browser, name, { viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true })
    await page.goto(`${BASE}/play/${code}`)
    await page.fill('input[placeholder="e.g. Robin"]', name, T)
    await page.click('button:has-text("Join game")')
    await page.waitForSelector('text=You are in', T)
    console.log(`${name} joined`)
    phones.push({ page, name })
  }
  await host.screenshot({ path: `${OUT}/tv-lobby.png` })

  await host.click('button:has-text("Start game")', T)
  let rounds = 0
  while (true) {
    assert(rounds < MAX_ROUNDS, `no final results after ${MAX_ROUNDS} rounds`)
    await playRound(host, phones)
    rounds++
    console.log(`round ${rounds} revealed`)
    if (rounds === 1) {
      await host.screenshot({ path: `${OUT}/tv-round.png` })
      await phones[0].page.screenshot({ path: `${OUT}/phone-round.png` })
    }
    if (await host.locator('button:has-text("Final results")').count()) break
    await host.click('button:has-text("Next round")')
  }
  await host.click('button:has-text("Final results")')
  await host.waitForSelector('text=/that is a wrap|for the win|wins/i', T)
  for (const { page } of phones) await page.waitForSelector('text=/your result|that is a wrap|wins/i', T)
  await host.screenshot({ path: `${OUT}/tv-results.png` })
  for (const { page, name } of phones) await page.screenshot({ path: `${OUT}/phone-${name.toLowerCase()}-results.png` })
  console.log(`results on the TV and both phones after ${rounds} rounds`)

  // Phones played without ever holding the gate cookie.
  for (const { page, name } of phones) {
    const cookies = await page.context().cookies()
    assert(!cookies.some((c) => c.name === 'dijo_gate'), `${name} has a dijo_gate cookie`)
  }

  console.log('relay sockets:')
  for (const s of sockets) console.log(`  ${s.who} -> ${s.url}`)
  for (const who of ['tv', 'Kojo', 'Diadem']) {
    assert(sockets.some((s) => s.who === who), `${who} opened no relay socket`)
  }
  const stray = sockets.filter((s) => !s.url.endsWith('/relay'))
  assert(stray.length === 0, `sockets not ending in /relay: ${stray.map((s) => s.url).join(', ')}`)
  const foreign = sockets.filter((s) => s.url !== expectedRelay)
  assert(foreign.length === 0, `sockets not at ${expectedRelay}: ${foreign.map((s) => s.url).join(', ')}`)

  console.log(`PASS: ${rounds} rounds in ${Math.round((Date.now() - started) / 1000)}s, all relay sockets at ${expectedRelay}`)
} catch (error) {
  console.log(`FAIL: ${String(error.message).split('\n')[0]}`)
  for (const [i, context] of browser.contexts().entries()) {
    const page = context.pages()[0]
    if (!page) continue
    await page.screenshot({ path: `${OUT}/fail-${i}.png` }).catch(() => {})
    const buttons = await page.locator('button').allInnerTexts().catch(() => [])
    console.log(`  page ${i} at ${page.url()}; buttons: ${buttons.join(' | ').slice(0, 300)}`)
  }
  process.exitCode = 1
} finally {
  await browser.close()
}
