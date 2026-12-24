// End-to-end: Trivia Escape (D32, D36) on two simulated phones against the real game server.
// The driver switches categories off (only their phone shows them), then the two play the whole
// game: room questions, every kind of Lock (door, code, word), ghosts, The Run, the results.
// Exits non-zero on failure.
//
//   BASE=http://127.0.0.1:8095 SHOTS=/tmp/shots node tvapp/phone/test/trivia.mjs
import { mkdirSync } from 'node:fs';
import { createRequire } from 'node:module';

const { chromium } = createRequire(import.meta.url)('playwright');
const BASE = process.env.BASE || 'http://127.0.0.1:8095';
const SHOTS = process.env.SHOTS || '';
if (SHOTS) mkdirSync(SHOTS, { recursive: true });

const browser = await chromium.launch();
const phones = {};
const see = (page, text, timeout = 5000) => page.getByText(text, { exact: false }).first().waitFor({ timeout });
const tap = (page, label) => page.getByRole('button', { name: label, exact: true }).first().click();
const tv = (path) => fetch(BASE + path, { method: 'POST' }).then((r) => r.text());
const shot = async (name, label) => { if (SHOTS) await phones[name].screenshot({ path: `${SHOTS}/q-${name}-${label}.png` }); };

async function join(name) {
  const page = await (await browser.newContext({ viewport: { width: 390, height: 844 } })).newPage();
  page.on('pageerror', (e) => { throw new Error(`${name}: page error: ${e.message}`); });
  await page.goto(BASE);
  phones[name] = page;
  await page.fill('#name', name);
  await tap(page, "That's me, join");
  await see(page, `You're here, ${name}`);
  return page;
}

try {
  await tv('/__dev/close');
  const [ada, kofi] = [await join('Ada'), await join('Kofi')];
  await tv('/__dev/pick/trivia');
  for (const p of [ada, kofi]) { await see(p, "I'm in"); await tap(p, "I'm in"); }
  await see(ada, 'Categories');
  // Ada drives: switches everything off but Music and Sport. The last one can't go.
  for (const c of ['General knowledge', 'Geography', 'Science & nature', 'History', 'Film & TV', 'Food & drink']) {
    await ada.locator('.cat', { hasText: c }).click();
    await ada.locator('.cat:not(.on)', { hasText: c }).waitFor();
  }
  await see(ada, '2 of 8');
  await shot('Ada', 'driver-categories');
  // The categories are the driver's business: Kofi's phone doesn't show them.
  await see(kofi, 'Waiting for Ada to start');
  if (await kofi.locator('.cat').count()) throw new Error("Kofi isn't driving: no categories on his phone");
  await shot('Kofi', 'player-categories');
  await ada.locator('.cat', { hasText: 'Sport' }).click();
  await ada.locator('.cat', { hasText: 'Music' }).click(); // the last one stays on
  await see(ada, 'At least one category stays on');
  await tap(ada, 'Start game');
  await see(kofi, 'The Hall · room 1 of 5');
  await shot('Kofi', 'room-question');
  // Players react too (D39): the 🎉 tab slides out the emoji; the TV takes Kofi's.
  await kofi.locator('.rtab-btn').click();
  await kofi.locator('.rtab.open .reaction').first().waitFor();
  await shot('Kofi', 'react-tray');
  await kofi.locator('.rtab .reaction').first().click();
  await kofi.waitForTimeout(400);
  if (await kofi.getByText("That didn't work").count()) throw new Error("the TV refused a player's reaction");
  await kofi.locator('.rtab-btn').click();
  if (await kofi.locator('.rtab.open').count()) throw new Error('the reaction tab should close again');
  console.log("PASS: Trivia categories picked on the driver's phone only");

  // Play it out. Each phone does whatever its screen asks; Ada drives. Ada always picks the first
  // answer and Kofi the second, so someone is usually wrong and every kind of Lock comes up.
  const seen = new Set();
  const once = async (name, label) => { if (!seen.has(`${name}:${label}`)) { seen.add(`${name}:${label}`); await shot(name, label); } };
  const visible = async (page, sel) => (await page.locator(sel).count()) > 0;
  let finished = false;
  // A time limit, not a step count: a slow machine takes more passes (Locks run their clocks out).
  for (const stop = Date.now() + 360_000; Date.now() < stop && !finished;) {
    for (const [name, page] of [['Ada', ada], ['Kofi', kofi]]) {
      if (await visible(page, '.option:not(.mine):not(.dim)') && !(await visible(page, '.option.mine'))) {
        await page.locator('.option').nth(name === 'Ada' ? 0 : 1).click();
      } else if (await visible(page, '.esc-door:not(.trap)') && !(await visible(page, '.esc-door.mine'))) {
        await once(name, 'lock-door'); seen.add('door');
        await page.locator('.esc-door').first().click();
      } else if (await visible(page, '.esc-door.trap') && !(await visible(page, '.esc-door.mine'))) {
        await once(name, 'lock-trap');
        await page.locator('.esc-door').nth(1).click();
      } else if (await visible(page, '.esc-key') && (await page.locator('.esc-display').innerText()).trim() === '') {
        await once(name, 'lock-code'); seen.add('code');
        for (const k of ['1', '2']) await page.locator(`.esc-key[data-k="${k}"]`).click();
        await page.locator('.esc-key.go').click();
      } else if (await visible(page, '.esc-tile:not(.used)') && !seen.has('scramble')) {
        await once(name, 'lock-scramble'); seen.add('scramble');
        const n = await page.locator('.esc-tile').count();
        for (let i = 0; i < n; i++) await page.locator('.esc-tile').nth(i).click();
        await see(page, 'Not quite. Try again!'); // the letters as jumbled are never the word
        await once(name, 'lock-scramble-wrong');
      } else if (await visible(page, 'button.esc-chip') && !(await visible(page, 'button.esc-chip.on'))) {
        await once(name, 'run'); seen.add('run');
        await page.locator('button.esc-chip').nth(0).click();
        await page.locator('button.esc-chip').nth(name === 'Ada' ? 1 : 2).click();
        await page.locator('[data-act="esc-run-go"]').click();
      }
      if (await visible(page, '.esc-status.ghost')) { await once(name, 'ghost'); seen.add('ghost'); }
      if (await visible(page, 'text=Final results')) finished = true;
    }
    for (const label of ['Reveal the answer', 'Reveal the Lock', 'Show the answers', 'Next']) {
      const b = ada.getByRole('button', { name: label, exact: true });
      if (await b.count()) { await once('Ada', label.toLowerCase().replace(/ /g, '-')); await b.first().click(); break; }
    }
    await ada.waitForTimeout(150);
  }
  if (!finished) throw new Error(`the game didn't finish (seen: ${[...seen].join(', ')})`);
  for (const must of ['door', 'code', 'scramble', 'run']) if (!seen.has(must)) throw new Error(`never saw the ${must} step (seen: ${[...seen].join(', ')})`);
  await see(kofi, 'Final results');
  await shot('Kofi', 'results');
  await shot('Ada', 'results');
  console.log(`PASS: Trivia Escape played through: ${['door', 'code', 'scramble', 'run', 'ghost'].filter((k) => seen.has(k)).join(', ')}`);
} catch (e) {
  for (const [name, page] of Object.entries(phones)) if (SHOTS) await page.screenshot({ path: `${SHOTS}/fail-${name}.png` }).catch(() => {});
  console.error('FAIL:', e.message);
  process.exitCode = 1;
} finally {
  await browser.close();
}
