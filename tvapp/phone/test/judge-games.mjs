// End-to-end: Fib Finder, Mad Libs and Split the Room (Wave 2b) on three simulated phones
// against the real game server. One round of each, then the driver ends the game.
//
//   BASE=http://127.0.0.1:8095 SHOTS=/tmp/shots node tvapp/phone/test/judge-games.mjs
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
const shot = async (name, label) => { if (SHOTS) await phones[name].screenshot({ path: `${SHOTS}/j${String(++step).padStart(2, '0')}-${name}-${label}.png` }); };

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

async function fillBlanks(page, words, last = false) {
  const boxes = page.locator('[data-blank]');
  for (let i = 0; i < words.length; i++) await boxes.nth(i).fill(words[i]);
  await tap(page, 'Send');
  if (!last) await see(page, 'Sent');
}

try {
  await tv('/__dev/close');
  const [mira, otto, pia] = [await join('Mira'), await join('Otto'), await join('Pia')];

  // Fib Finder: Mira types the real answer by accident and is told so.
  await everyoneIn('fib-finder', [mira, otto, pia]);
  await see(mira, 'Write a believable fake answer');
  await mira.fill('#answer', 'Guinea pig');
  await tap(mira, 'Send my fake');
  await see(mira, "That's the real answer!");
  await mira.fill('#answer', 'goldfish');
  await tap(mira, 'Send my fake');
  await see(mira, 'Sent');
  await shot('Mira', 'fib-write');
  await otto.fill('#answer', 'sock'); await tap(otto, 'Send my fake'); await see(otto, 'Sent');
  await pia.fill('#answer', 'cactus'); await tap(pia, 'Send my fake');
  await see(otto, 'Which one is true?');
  await shot('Otto', 'fib-vote');
  await mira.locator('.option', { hasText: 'guinea pig' }).click(); // finds the truth
  await otto.locator('.option', { hasText: 'goldfish' }).click();   // fooled by Mira
  await pia.locator('.option', { hasText: 'goldfish' }).click();    // fooled by Mira
  await see(mira, 'Votes are in');
  await tap(mira, 'Show the truth');
  await see(mira, 'You found the truth');
  await see(mira, '+4');
  await see(otto, 'fooled nobody');
  await shot('Mira', 'fib-reveal');
  await tap(mira, 'End game now');
  await see(pia, 'Final results');

  // Mad Libs: blanks filled blind, then the story vote.
  await everyoneIn('mad-libs', [mira, otto, pia]);
  await see(otto, 'Fill in the blanks');
  if (await otto.getByText('At my wedding').count()) throw new Error('the story must stay hidden while filling');
  await shot('Otto', 'madlib-fill');
  await fillBlanks(mira, ['goose', 'fish fingers', 'moonwalk']);
  await fillBlanks(otto, ['grandma', 'candles', 'yodel']);
  await fillBlanks(pia, ['DJ', 'rings', 'crawl'], true);
  await see(pia, 'Funniest story wins');
  await shot('Pia', 'madlib-vote');
  await pia.locator('.option', { hasText: 'goose' }).click();
  await otto.locator('.option', { hasText: 'goose' }).click();
  await mira.locator('.option', { hasText: 'grandma' }).click();
  await tap(mira, 'Show who wrote what');
  await see(mira, 'Your answer won the round');
  await tap(mira, 'End game now');
  await see(pia, 'Final results');

  // Split the Room: finish the dilemma, then yes or no on the others.
  await everyoneIn('split-the-room', [mira, otto, pia]);
  await see(mira, 'Finish the dilemma');
  await fillBlanks(mira, ['shave your head']);
  await fillBlanks(otto, ['eat a live spider']);
  await fillBlanks(pia, ['move to Antarctica'], true);
  await see(mira, 'Would you? Vote yes or no on each');
  await shot('Mira', 'split-vote');
  const yn = async (page, text, v) => page.locator('.card', { hasText: text }).getByRole('button', { name: v, exact: true }).click();
  await yn(mira, 'spider', 'No'); await see(mira, '1 left to answer'); await yn(mira, 'Antarctica', 'Yes');
  await yn(otto, 'shave', 'Yes'); await see(otto, '1 left to answer'); await yn(otto, 'Antarctica', 'No');
  await yn(pia, 'shave', 'No'); await see(pia, '1 left to answer'); await yn(pia, 'spider', 'No');
  await see(mira, 'Votes are in');
  await tap(mira, 'Show how the room split');
  await see(mira, 'Your dilemma');
  await see(mira, '+3'); // shave your head: 1 yes, 1 no
  await shot('Mira', 'split-reveal');
  console.log('PASS: Fib Finder, Mad Libs and Split the Room on 3 phones');
} catch (e) {
  for (const [name, page] of Object.entries(phones)) if (SHOTS) await page.screenshot({ path: `${SHOTS}/fail-${name}.png` }).catch(() => {});
  console.error('FAIL:', e.message);
  process.exitCode = 1;
} finally {
  await browser.close();
}
