// Game smoke test: one full VoteBox game through the gate (spike 02, run 2).
//
//   node scripts/smoke-game.mjs [base-url]        # default http://localhost:8080
//
// The TV (1920x1080) enters via /enter/$DIJO_KEY_TV and hosts VoteBox; two phones
// (390x844, no cookie) join /play/<CODE> and every round is played to final
// results. Asserts every relay WebSocket went to <base>/relay.
//
// Env: DIJO_KEY_TV (else read from deploy/.env), CHROMIUM_PATH (optional browser
// binary; defaults to /opt/pw-browsers/chromium if present), SMOKE_OUT (screenshot
// dir, default test-results/smoke-game).
import { mkdirSync } from 'node:fs'
import {
  PHONE, T, TV, assert, assertRelaySockets, baseUrl, dumpPages, joinAsPhone, launchBrowser,
  newDevice, playToResults, readEnvFile, root,
} from './smoke-lib.mjs'

const BASE = baseUrl()
const OUT = process.env.SMOKE_OUT || `${root}test-results/smoke-game`
const KEY_TV = process.env.DIJO_KEY_TV || readEnvFile('DIJO_KEY_TV')
const sockets = [] // { who, url }

assert(KEY_TV, 'DIJO_KEY_TV is not set (env or deploy/.env)')
mkdirSync(OUT, { recursive: true })
const browser = await launchBrowser()
const started = Date.now()
try {
  const host = await newDevice(browser, sockets, 'tv', TV)
  await host.goto(`${BASE}/enter/${KEY_TV}`)
  assert(new URL(host.url()).pathname === '/games/', `TV did not land on /games/ (at ${host.url()})`)
  console.log('tv entered via the gate, landed on /games/')

  await host.goto(`${BASE}/host/votebox`)
  await host.waitForSelector('.code', T)
  const code = (await host.textContent('.code')).trim()
  console.log(`room code ${code}`)

  const phones = []
  for (const name of ['Kojo', 'Diadem']) {
    const page = await newDevice(browser, sockets, name, PHONE)
    await joinAsPhone(page, BASE, code, name)
    console.log(`${name} joined`)
    phones.push({ page, name })
  }
  await host.screenshot({ path: `${OUT}/tv-lobby.png` })

  const rounds = await playToResults(host, phones, {
    onRound: async (n) => {
      if (n !== 1) return
      await host.screenshot({ path: `${OUT}/tv-round.png` })
      await phones[0].page.screenshot({ path: `${OUT}/phone-round.png` })
    },
  })
  await host.screenshot({ path: `${OUT}/tv-results.png` })
  for (const { page, name } of phones) await page.screenshot({ path: `${OUT}/phone-${name.toLowerCase()}-results.png` })
  console.log(`results on the TV and both phones after ${rounds} rounds`)

  // Phones played without ever holding the gate cookie.
  for (const { page, name } of phones) {
    const cookies = await page.context().cookies()
    assert(!cookies.some((c) => c.name === 'dijo_gate'), `${name} has a dijo_gate cookie`)
  }

  const relay = assertRelaySockets(sockets, BASE, ['tv', 'Kojo', 'Diadem'])
  console.log(`PASS: ${rounds} rounds in ${Math.round((Date.now() - started) / 1000)}s, all relay sockets at ${relay}`)
} catch (error) {
  console.log(`FAIL: ${String(error.message).split('\n')[0]}`)
  await dumpPages(browser, OUT)
  process.exitCode = 1
} finally {
  await browser.close()
}
