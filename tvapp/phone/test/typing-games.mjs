// End-to-end: Hivemind and Quip Clash (Wave 2a) on three simulated phones against the real
// game server. One round of each, then the driver ends the game. Exits non-zero on failure.
//
//   BASE=http://127.0.0.1:8095 SHOTS=/tmp/shots node tvapp/phone/test/typing-games.mjs
import { mkdirSync } from 'node:fs';
import { createRequire } from 'node:module';

const { chromium } = createRequire(import.meta.url)('playwright');
const BASE = process.env.BASE || 'http://127.0.0.1:8095';
const SHOTS = process.env.SHOTS || '';
if (SHOTS) mkdirSync(SHOTS, { recursive: true });

const browser = await chromium.launch();
const phones = {};
let step = 0;
const see = (page, text) => page.getByText(text, { exact: false }).first().waitFor({ timeout: 5000 });
const tap = (page, label) => page.getByRole('button', { name: label, exact: true }).first().click();
const tv = (path) => fetch(BASE + path, { method: 'POST' }).then((r) => r.text());
const shot = async (name, label) => { if (SHOTS) await phones[name].screenshot({ path: `${SHOTS}/t${String(++step).padStart(2, '0')}-${name}-${label}.png` }); };

async function join(name) {
  const ctx = await browser.newContext({ viewport: { width: 390, height: 844 }, hasTouch: true });
  const page = await ctx.newPage();
  page.on('pageerror', (e) => { throw new Error(`${name}: page error: ${e.message}`); });
  await page.goto(BASE);
  phones[name] = page;
  await page.fill('#name', name);
  await tap(page, "That's me, join");
  await see(page, `You're here, ${name}`);
  return page;
}

/** Types and sends an answer. The last one in closes the round at once, so there's no "Sent" to wait for. */
async function type(page, text, last = false) {
  await page.fill('#answer', text);
  await tap(page, 'Send');
  if (!last) await see(page, 'Sent');
}

async function everyoneIn(gameId, pages) {
  await tv('/__dev/close');
  await tv(`/__dev/pick/${gameId}`);
  for (const p of pages) await see(p, "I'm in");
  for (const p of pages) await tap(p, "I'm in");
  await see(pages[0], 'Start game');
  await tap(pages[0], 'Start game');
}

try {
  await tv('/__dev/close'); // back to the launcher
  const [mira, otto, pia] = [await join('Mira'), await join('Otto'), await join('Pia')];

  // Hivemind: Mira and Otto match ("the batteries!" = "Batteries"), Pia is alone.
  await everyoneIn('hivemind', [mira, otto, pia]);
  await see(mira, 'junk drawer');
  await mira.fill('#answer', 'Batt');
  await shot('Mira', 'hive-typing');
  await type(mira, 'Batteries');
  await see(mira, 'Edit'); // can change it until time runs out
  await type(otto, 'the batteries!');
  await type(pia, 'Takeaway menus', true);
  await see(mira, 'Answers are in');
  await tap(mira, 'Show what the hive said');
  await see(otto, 'You matched the hive');
  await see(otto, '+1');
  await see(pia, 'Nobody else said that');
  await shot('Otto', 'hive-reveal');
  await tap(mira, 'End game now');
  await see(pia, 'Final results');

  // Quip Clash: write, the vote opens by itself, nobody can vote for their own.
  // It starts with the Input round: the same prompt from everyone is played once, as round 1.
  await everyoneIn('quip-clash', [mira, otto, pia]);
  await see(otto, 'Your secret prompt');
  for (const [page, text] of [[mira, 'The worst thing to say on a first date'], [otto, 'the worst thing to say on a first date!'], [pia, 'The worst thing to say on a FIRST DATE']]) {
    await page.locator('[data-blank]').first().fill(text);
    await tap(page, 'Send');
  }
  await see(otto, 'Write your best answer');
  await see(otto, 'first date');
  await type(mira, 'Do you mind if my mum joins?');
  await type(otto, "I've already named our kids");
  await type(pia, 'Is that your real face?', true);
  await see(otto, 'Which answer wins?');
  await shot('Otto', 'quip-vote');
  const own = otto.locator('.option.own');
  if ((await own.count()) !== 1 || !(await own.isDisabled())) throw new Error("Otto's own answer should be the one greyed-out option");
  await mira.locator('.option', { hasText: 'named our kids' }).click();
  await pia.locator('.option', { hasText: 'named our kids' }).click();
  await otto.locator('.option', { hasText: 'real face' }).click();
  await see(mira, 'Votes are in');
  await tap(mira, 'Show who wrote what');
  await see(otto, 'Your answer won the round');
  await see(otto, '+2');
  await see(mira, 'Otto won with'); // everyone wrote, so Mira sees her own +0 and who won
  await shot('Otto', 'quip-reveal');
  await tap(mira, 'See the results').catch(() => tap(mira, 'End game now'));
  await see(otto, 'Final results');
  const board = (await otto.locator('.board li').allInnerTexts()).map((t) => t.replace(/\s+/g, ' ').trim());
  if (!/^1 Otto 2/.test(board[0])) throw new Error(`expected Otto first with 2, got ${board.join(' | ')}`);
  console.log('PASS: Hivemind and Quip Clash on 3 phones');
} catch (e) {
  for (const [name, page] of Object.entries(phones)) if (SHOTS) await page.screenshot({ path: `${SHOTS}/fail-${name}.png` }).catch(() => {});
  console.error('FAIL:', e.message);
  process.exitCode = 1;
} finally {
  await browser.close();
}
