// Shared pieces of the Playwright smoke tests (smoke-game.mjs, smoke-v0.mjs).
import { existsSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { chromium } from 'playwright'

export const root = fileURLToPath(new URL('..', import.meta.url))
export const T = { timeout: 40_000 }
export const TV = { viewport: { width: 1920, height: 1080 } }
export const PHONE = { viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true }

/** Base URL from argv[2], BASE_URL, or the local stack. */
export function baseUrl() {
  return (process.argv[2] || process.env.BASE_URL || 'http://localhost:8080').replace(/\/$/, '')
}

/** KEY=value from deploy/.env, read as data (never sourced). */
export function readEnvFile(name) {
  try {
    const line = readFileSync(`${root}deploy/.env`, 'utf8').split('\n').findLast((l) => l.startsWith(`${name}=`))
    return line ? line.slice(name.length + 1).trim() : ''
  } catch {
    return ''
  }
}

export function assert(ok, message) {
  if (!ok) throw new Error(message)
}

/** CHROMIUM_PATH, else the agent sessions' preinstalled Chromium, else Playwright's own. */
export function launchBrowser() {
  const preinstalled = '/opt/pw-browsers/chromium'
  const executablePath = process.env.CHROMIUM_PATH || (existsSync(preinstalled) ? preinstalled : undefined)
  return chromium.launch({ ...(executablePath ? { executablePath } : {}), args: ['--no-sandbox'] })
}

/** A fresh browser context (own cookies) whose relay sockets are recorded in `sockets`. */
export async function newDevice(browser, sockets, who, options) {
  const context = await browser.newContext(options)
  const page = await context.newPage()
  page.on('websocket', (ws) => sockets.push({ who, url: ws.url() }))
  page.on('console', (m) => {
    if (m.type() === 'error') console.log(`  [${who} console] ${m.text().slice(0, 160)}`)
  })
  return page
}

/** A phone opens the QR URL, enters a name and waits in the lobby. */
export async function joinAsPhone(page, base, code, name) {
  await page.goto(`${base}/play/${code}`)
  await page.fill('input[placeholder="e.g. Robin"]', name, T)
  await page.click('button:has-text("Join game")')
  await page.waitForSelector('text=You are in', T)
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

/**
 * One round of a choice game on Doot's generic host runtime: open voting, every phone
 * picks the first option, lock, reveal. Never waits on a countdown.
 */
export async function playRound(host, phones) {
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

/** Start the game and play every round until the TV and all phones show final results. */
export async function playToResults(host, phones, { maxRounds = 20, onRound } = {}) {
  await host.click('button:has-text("Start game")', T)
  let rounds = 0
  while (true) {
    assert(rounds < maxRounds, `no final results after ${maxRounds} rounds`)
    await playRound(host, phones)
    rounds++
    console.log(`round ${rounds} revealed`)
    if (onRound) await onRound(rounds)
    if (await host.locator('button:has-text("Final results")').count()) break
    await host.click('button:has-text("Next round")')
  }
  await host.click('button:has-text("Final results")')
  await host.waitForSelector('text=/that is a wrap|for the win|wins/i', T)
  for (const { page } of phones) await page.waitForSelector('text=/your result|that is a wrap|wins/i', T)
  return rounds
}

/** Every relay socket went to <base>/relay, and each device opened one. */
export function assertRelaySockets(sockets, base, devices) {
  const expected = `${base.replace(/^http/, 'ws')}/relay`
  console.log('relay sockets:')
  for (const s of sockets) console.log(`  ${s.who} -> ${s.url}`)
  for (const who of devices) assert(sockets.some((s) => s.who === who), `${who} opened no relay socket`)
  const stray = sockets.filter((s) => !s.url.endsWith('/relay'))
  assert(stray.length === 0, `sockets not ending in /relay: ${stray.map((s) => s.url).join(', ')}`)
  const foreign = sockets.filter((s) => s.url !== expected)
  assert(foreign.length === 0, `sockets not at ${expected}: ${foreign.map((s) => s.url).join(', ')}`)
  return expected
}

/** On failure: a screenshot and the visible buttons of every open page. */
export async function dumpPages(browser, out) {
  for (const [i, context] of browser.contexts().entries()) {
    const page = context.pages()[0]
    if (!page) continue
    await page.screenshot({ path: `${out}/fail-${i}.png` }).catch(() => {})
    const buttons = await page.locator('button, a').allInnerTexts().catch(() => [])
    console.log(`  page ${i} at ${page.url()}; buttons/links: ${buttons.join(' | ').slice(0, 300)}`)
  }
}
