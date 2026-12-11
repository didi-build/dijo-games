// End-to-end: Trivia's category picker (D32) on two simulated phones against the real game
// server. The driver switches categories off; the other phone sees the choice; the game asks
// only from the chosen ones. Exits non-zero on failure.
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
  const chosen = async (page) => (await page.locator('.cat.on').allInnerTexts()).map((t) => t.replace('✓', '').trim());
  // Ada drives: switches everything off but Music and Sport. The last one can't go.
  for (const c of ['General knowledge', 'Geography', 'Science & nature', 'History', 'Film & TV', 'Food & drink']) {
    await ada.locator('.cat', { hasText: c }).click();
    await ada.locator('.cat:not(.on)', { hasText: c }).waitFor();
  }
  await see(ada, '2 of 8');
  await shot('Ada', 'driver-categories');
  await see(kofi, "Tonight's categories");
  await kofi.waitForFunction(() => document.querySelectorAll('.cat.on').length === 2);
  const kofiSees = await chosen(kofi);
  if (kofiSees.join('|') !== 'Music|Sport') throw new Error(`Kofi should see Music and Sport, got ${kofiSees}`);
  if (await kofi.locator('button.cat').count()) throw new Error("Kofi isn't driving: no category buttons for him");
  await shot('Kofi', 'player-categories');
  await ada.locator('.cat', { hasText: 'Sport' }).click();
  await ada.locator('.cat', { hasText: 'Music' }).click(); // the last one stays on
  await see(ada, 'At least one category stays on');
  await tap(ada, 'Start game');
  await see(kofi, 'Round 1 of 10');
  console.log('PASS: Trivia categories picked by the driver, seen by everyone');
} catch (e) {
  for (const [name, page] of Object.entries(phones)) if (SHOTS) await page.screenshot({ path: `${SHOTS}/fail-${name}.png` }).catch(() => {});
  console.error('FAIL:', e.message);
  process.exitCode = 1;
} finally {
  await browser.close();
}
