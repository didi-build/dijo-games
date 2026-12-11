// End-to-end: three phones (and a late fourth) play games/trivia-night.md against the real
// game server (`./gradlew :core:runGame`), in a real browser. The TV's remote is stood in
// for by the server's dev routes. Exits non-zero on the first failure.
//
//   BASE=http://127.0.0.1:8095 SHOTS=/tmp/shots node tvapp/phone/test/play-a-game.mjs
import { mkdirSync } from 'node:fs';
import { createRequire } from 'node:module';

// require() also finds a globally installed Playwright; ESM import only finds a local one.
const { chromium } = createRequire(import.meta.url)('playwright');

const BASE = process.env.BASE || 'http://127.0.0.1:8095';
const SHOTS = process.env.SHOTS || '';
if (SHOTS) mkdirSync(SHOTS, { recursive: true });

const browser = await chromium.launch();
const phones = {};
let step = 0;

async function phone(name) {
  const ctx = await browser.newContext({ viewport: { width: 390, height: 844 }, hasTouch: true });
  const page = await ctx.newPage();
  page.on('pageerror', (e) => { throw new Error(`${name}: page error: ${e.message}`); });
  await page.goto(BASE);
  phones[name] = page;
  return page;
}

async function shot(name, label) {
  if (SHOTS) await phones[name].screenshot({ path: `${SHOTS}/${String(++step).padStart(2, '0')}-${name}-${label}.png` });
}

const see = (page, text) => page.getByText(text, { exact: false }).first().waitFor({ timeout: 5000 });
const tap = (page, label) => page.getByRole('button', { name: label, exact: true }).first().click();
const tv = (path) => fetch(BASE + path, { method: 'POST' }).then((r) => r.text());

async function join(name, swipe) {
  const page = await phone(name);
  await see(page, "That's me, join");
  if (swipe) {
    // Swipe up on the character: the next shape.
    const box = await page.locator('#stage').boundingBox();
    const x = box.x + box.width / 2, y = box.y + box.height / 2;
    await page.mouse.move(x, y); await page.mouse.down();
    await page.mouse.move(x, y - 40, { steps: 4 }); await page.mouse.move(x, y - 90, { steps: 4 });
    await page.mouse.up();
    await page.waitForTimeout(300);
  }
  await page.fill('#name', name);
  await shot(name, 'character');
  await tap(page, "That's me, join");
  await see(page, `You're here, ${name}`);
  return page;
}

try {
  const ama = await join('Ama', true);
  const leo = await join('Leo');
  const sam = await join('Sam');
  await see(ama, '3 here tonight');
  await shot('Ama', 'tonight');

  // The TV picks the game: everyone is asked.
  console.log('pick:', await tv('/__dev/pick/trivia-night'));
  for (const p of [ama, leo, sam]) await see(p, "I'm in");
  await shot('Leo', 'in-or-watch');

  await tap(ama, "I'm in");
  await see(ama, 'Need 1 more');
  await tap(leo, "I'm in");
  await tap(sam, 'Just watch');
  await see(ama, 'Start game');
  await see(leo, 'Waiting for Ama to start');
  await shot('Ama', 'driver-lobby');

  await tap(ama, 'Start game');
  // Round 1: Saturn is right.
  await see(ama, 'Which planet has the most known moons?');
  await see(sam, "You're watching");
  await shot('Ama', 'question');
  await tap(ama, 'Saturn');
  await see(ama, 'Tap another to change it');
  await tap(leo, 'Jupiter');
  await see(ama, 'Answers are in');
  await shot('Ama', 'locked');
  await tap(ama, 'Reveal the answer');
  await see(ama, 'Nice one! +1');
  await see(leo, 'Not this time');
  await shot('Leo', 'reveal-wrong');
  await tap(sam, 'Send 🎉');
  await shot('Sam', 'watching');

  // A late arrival watches.
  const kwesi = await phone('Kwesi');
  await kwesi.fill('#name', 'Kwesi');
  await tap(kwesi, "That's me, join");
  await see(kwesi, "You're watching this one");
  await shot('Kwesi', 'late');

  // The remaining rounds: both answer (option 0), driver reveals and moves on.
  for (let round = 2; round <= 6; round++) {
    await tap(ama, 'Next round').catch(() => tap(ama, 'See the results'));
    await see(ama, `Round ${round} of 6`);
    await ama.locator('.option').first().click();
    await leo.locator('.option').first().click();
    await see(ama, 'Answers are in');
    await tap(ama, 'Reveal the answer');
    await see(ama, round === 6 ? 'See the results' : 'Next round');
  }
  await tap(ama, 'See the results');
  await see(leo, 'Final results');
  await shot('Leo', 'results');
  const board = await leo.locator('.board li').allInnerTexts();
  console.log('results:', board.map((r) => r.replace(/\s+/g, ' ')).join(' | '));
  if (!/^1\s*Ama\s*1/.test(board[0].replace(/\s+/g, ' ').trim())) throw new Error(`expected Ama to win with 1 point, got ${board[0]}`);

  // A reload rejoins as the same person.
  await leo.reload();
  await see(leo, 'Final results');

  // Second game: Most Likely To (the options are the players). Leo opts in first, so Leo drives.
  await tv('/__dev/close');
  console.log('pick:', await tv('/__dev/pick/most-likely-to'));
  for (const p of [ama, leo, sam, kwesi]) await see(p, "I'm in");
  await tap(leo, "I'm in");
  await see(leo, 'Need 2 more');
  for (const p of [ama, sam, kwesi]) await tap(p, "I'm in");
  await see(leo, 'Start game');
  await tap(leo, 'Start game');
  // The Input round: everyone writes two secret prompts; the game plays them first.
  await see(ama, 'Your secret prompts');
  const written = { Ama: ['cry at a TV advert', 'own a llama'], Leo: ['lose their phone', 'become a DJ'], Sam: ['start a band', 'eat cold pizza'], Kwesi: ['move abroad', 'sing in the shower'] };
  for (const [name, page] of [['Ama', ama], ['Leo', leo], ['Sam', sam], ['Kwesi', kwesi]]) {
    const boxes = page.locator('[data-blank]');
    await boxes.nth(0).fill(written[name][0]);
    if (name === 'Ama') { await tap(page, 'Send'); await see(page, 'Fill in every prompt first'); await shot('Ama', 'ml-write'); }
    await boxes.nth(1).fill(written[name][1]);
    await tap(page, 'Send');
    if (name !== 'Kwesi') await see(page, 'Nobody will know which ones are yours');
  }
  await ama.locator('.nominee').first().waitFor({ timeout: 5000 });
  const asked = (await ama.locator('h1.question, .question').first().innerText()).trim();
  const prompt = Object.values(written).flat().find((t) => asked.includes(t));
  if (!prompt) throw new Error(`round 1 should play a player's prompt, got: ${asked}`);
  await shot('Ama', 'ml-pick');
  const nominee = (page, text) => page.locator('.nominee', { hasText: text }).first().click();
  await nominee(ama, 'Leo');
  await see(ama, 'Your vote:');
  await nominee(kwesi, 'Leo');
  await nominee(sam, 'You'); // picking yourself is allowed
  await nominee(leo, 'Ama');
  await see(leo, 'Votes are in');
  await tap(leo, 'Show who the room picked');
  await see(leo, "It's you, Leo");
  await see(ama, 'The room says Leo');
  await see(ama, 'You agreed with the room');
  await shot('Leo', 'ml-reveal-you');
  await shot('Ama', 'ml-reveal');
  await tap(leo, 'End game now');
  await see(ama, 'The verdicts');
  await see(ama, 'Most called out');
  await shot('Ama', 'ml-verdicts');
  const verdict = await ama.locator('.verdicts li').first().innerText();
  if (!verdict.includes(prompt) || !/Leo/.test(verdict)) throw new Error(`expected Leo's verdict on "${prompt}", got ${verdict}`);
  console.log('PASS: a full game on 4 phones, then Most Likely To');
} catch (e) {
  for (const [name, page] of Object.entries(phones)) if (SHOTS) await page.screenshot({ path: `${SHOTS}/fail-${name}.png` }).catch(() => {});
  console.error('FAIL:', e.message);
  process.exitCode = 1;
} finally {
  await browser.close();
}
