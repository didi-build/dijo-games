// Diagnose drawing on the phone against a given BASE (static TV stand-in).
import { createRequire } from 'node:module'
const { chromium } = createRequire('/home/user/research/doot-games/package.json')('playwright')
const BASE = process.argv[2] || 'http://192.0.2.2:8090'
const OUT = '/tmp/claude-0/s/543346787590/scratchpad/probe'
const args = ['--no-sandbox', '--no-proxy-server', ...(process.argv[3] === 'gpu' ? ['--enable-unsafe-swiftshader', '--use-angle=swiftshader'] : [])]
const b = await chromium.launch({ executablePath: '/opt/pw-browsers/chromium', args })
const errs = []
const host = await (await b.newContext({ viewport: { width: 1280, height: 720 } })).newPage()
host.on('console', (m) => { if (m.type() === 'error') errs.push('host: ' + m.text().slice(0, 200)) })
await host.goto(`${BASE}/host/draw`)
await host.waitForSelector('.code', { timeout: 40000 })
const code = (await host.textContent('.code')).trim()
const p = await (await b.newContext({ viewport: { width: 390, height: 780 } })).newPage()
p.on('console', (m) => { if (['error', 'warning'].includes(m.type())) errs.push('phone: ' + m.text().slice(0, 200)) })
p.on('pageerror', (e) => errs.push('phone pageerror: ' + e.message.slice(0, 200)))
await p.goto(`${BASE}/play/${code}`)
await p.fill('input[placeholder="e.g. Robin"]', 'Kojo')
await p.click('button:has-text("Join game")')
await p.waitForSelector('text=You are in', { timeout: 40000 })
await host.click('button:has-text("Start game")')
await host.waitForSelector('button:has-text("Open voting"), button:has-text("Lock voting")', { timeout: 40000 })
if (await host.locator('button:has-text("Open voting")').count()) await host.click('button:has-text("Open voting")')
await p.waitForSelector('.draw-canvas', { timeout: 40000 })
await p.waitForTimeout(1500)
const info = await p.evaluate(() => {
  const c = document.querySelector('.draw-canvas canvas')
  return { hasCanvas: !!c, w: c?.width, h: c?.height, webgl2: !!document.createElement('canvas').getContext('webgl2'), webgl: !!document.createElement('canvas').getContext('webgl') }
})
console.log('canvas info', JSON.stringify(info))
const canvas = p.locator('.draw-canvas canvas')
if (await canvas.count()) {
  const box = await canvas.boundingBox()
  for (let s = 0; s < 5; s++) {
    const y = box.y + box.height * (0.2 + 0.12 * s)
    await p.mouse.move(box.x + box.width * 0.1, y); await p.mouse.down()
    await p.mouse.move(box.x + box.width * 0.9, y + 10, { steps: 20 }); await p.mouse.up()
  }
}
await p.waitForTimeout(500)
const btns = await p.locator('button').allInnerTexts()
console.log('phone buttons', JSON.stringify(btns))
const lock = p.locator('button:has-text("Lock it in")')
console.log('lock button: count', await lock.count(), 'enabled', (await lock.count()) ? await lock.first().isEnabled() : null)
await p.screenshot({ path: `${OUT}/draw-phone.png` })
console.log('errors', JSON.stringify(errs.slice(0, 12), null, 1))
await b.close()
