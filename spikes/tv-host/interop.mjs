// Host-side interop check for the TV architecture: a browser (standing in for the TV's
// WebView or a phone) loads the page from the TV web server via a LAN-style IP, gets the
// rewritten relay URL, and opens a WebSocket to the relay binary.
// Usage: node interop.mjs <base-url e.g. http://192.0.2.2:8091> <expected-relay-url>
// CommonJS require so NODE_PATH works (ESM imports ignore it).
import { createRequire } from 'node:module'
const { chromium } = createRequire(import.meta.url)('playwright')

const [base, expectedRelay] = process.argv.slice(2)
// LAN test: the agent sandbox gives Chromium an HTTPS proxy, which Chromium also uses for
// ws:// and which refuses LAN ports (403). Bypass it for the server's host explicitly.
const proxy = process.env.HTTPS_PROXY ? { server: process.env.HTTPS_PROXY, bypass: `${new URL(base).hostname},<local>` } : undefined
const browser = await chromium.launch({ proxy })
const page = await browser.newPage()
const sockets = []
page.on('websocket', (ws) => sockets.push(ws.url()))
let failed = false
const check = (name, ok, detail = '') => { console.log(`${ok ? 'PASS' : 'FAIL'} ${name} ${detail}`); if (!ok) failed = true }

await page.goto(`${base}/games/`)
check('relay URL rewritten for this Host', (await page.textContent('#relay')) === expectedRelay, await page.textContent('#relay'))
await page.click('#btn-ws')
await page.waitForFunction(() => document.getElementById('ws').textContent !== 'connecting…', null, { timeout: 8000 })
const ws = await page.textContent('#ws')
check('WebSocket to relay opens', ws.startsWith('OPEN'), ws)
check('socket went to the rewritten URL', sockets.some((u) => u.startsWith(expectedRelay)), sockets.join(','))

const r = await page.goto(`${base}/play/ABCD`)
check('SPA fallback for /play/ABCD', r.status() === 200 && (await page.textContent('h1')).includes('200.html'))
const miss = await page.goto(`${base}/games/missing.js`)
check('missing asset is 404', miss.status() === 404)

await browser.close()
process.exit(failed ? 1 : 0)
