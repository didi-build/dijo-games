// End-to-end: Pictionary and Telestrations (Wave 4, D31) on four simulated phones against the
// real game server, drawing with real pointer strokes. Exits non-zero on failure.
//
//   BASE=http://127.0.0.1:8095 SHOTS=/tmp/shots node tvapp/phone/test/drawing-games.mjs
import { mkdirSync } from 'node:fs';
import { createRequire } from 'node:module';

const { chromium } = createRequire(import.meta.url)('playwright');
const BASE = process.env.BASE || 'http://127.0.0.1:8095';
const SHOTS = process.env.SHOTS || '';
if (SHOTS) mkdirSync(SHOTS, { recursive: true });

const browser = await chromium.launch();
const phones = {};
let step = 0;
const see = (page, text, timeout = 5000) => page.getByText(text, { exact: false }).first().waitFor({ timeout });
const tap = (page, label) => page.getByRole('button', { name: label, exact: true }).first().click();
const tv = (path) => fetch(BASE + path, { method: 'POST' }).then((r) => r.text());
const shot = async (name, label) => { if (SHOTS) await phones[name].screenshot({ path: `${SHOTS}/d${String(++step).padStart(2, '0')}-${name}-${label}.png` }); };
const shows = async (page, text) => (await page.getByText(text, { exact: false }).count()) > 0;

async function join(name) {
  const ctx = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const page = await ctx.newPage();
  page.on('pageerror', (e) => { throw new Error(`${name}: page error: ${e.message}`); });
  await page.goto(BASE);
  phones[name] = page;
  await page.fill('#name', name);
  await tap(page, "That's me, join");
  await see(page, `You're here, ${name}`);
  return page;
}

async function everyoneIn(gameId, pages) {
  await tv('/__dev/close');
  await tv(`/__dev/pick/${gameId}`);
  for (const p of pages) await see(p, "I'm in");
  for (const p of pages) await tap(p, "I'm in");
  await see(pages[0], 'Start game');
  await tap(pages[0], 'Start game');
}

/** Draws a zigzag on the page's pad with the mouse. */
let padX = 0, padY = 0; // where the last scribble's first point should land on the 400 x 300 page
async function scribble(page, strokes = 2) {
  const pad = page.locator('canvas.drawpad');
  const box = await pad.boundingBox();
  [padX, padY] = await pad.evaluate((c) => [Math.round(((30 - c.clientLeft) / c.clientWidth) * 400), Math.round(((30 - c.clientTop) / c.clientHeight) * 300)]);
  for (let s = 0; s < strokes; s++) {
    await page.mouse.move(box.x + 30, box.y + 30 + s * 60);
    await page.mouse.down();
    for (let k = 1; k <= 8; k++) await page.mouse.move(box.x + 30 + k * 35, box.y + 30 + s * 60 + (k % 2 ? 40 : 0), { steps: 3 });
    await page.mouse.up();
  }
}

try {
  await tv('/__dev/close');
  const names = ['Ines', 'Jun', 'Kai', 'Lu'];
  const all = {};
  for (const n of names) all[n] = await join(n);
  const pages = names.map((n) => all[n]);

  // ---- Pictionary: two words each, then everyone draws once; several get it ----
  await everyoneIn('pictionary', pages);
  const words = { Ines: ['Teapot', 'Kite'], Jun: ['Bicycle', 'Moon'], Kai: ['Umbrella', 'Crown'], Lu: ['Banana', 'Anchor'] };
  for (const n of names) {
    const boxes = all[n].locator('[data-blank]');
    await boxes.nth(0).fill(words[n][0]); await boxes.nth(1).fill(words[n][1]);
    await tap(all[n], 'Send');
  }
  for (let turn = 0; turn < 4; turn++) {
    const drawer = names[turn];
    const d = all[drawer];
    await see(d, `${drawer}, you're drawing!`);
    const offered = await d.locator('.word-choice b').allInnerTexts();
    if (offered.length !== 3) throw new Error(`expected 3 words, got ${offered}`);
    if (offered.some((w) => words[drawer].includes(w))) throw new Error(`${drawer} was offered their own word: ${offered}`);
    if (turn === 0) await shot(drawer, 'pic-choose');
    await d.locator('.word-choice').first().click();
    const word = offered[0];
    await see(d, 'only you see it');
    await scribble(d);
    const guessers = names.filter((n) => n !== drawer);
    if (await shows(all[guessers[0]], word)) throw new Error('a guesser can see the word');
    if (turn === 0) {
      await all[guessers[0]].fill('#answer', 'definitely wrong');
      await tap(all[guessers[0]], 'Guess');
      await see(all[guessers[0]], 'Your guesses');
      await shot(drawer, 'pic-draw');
      await shot(guessers[0], 'pic-guess');
    }
    for (const [k, gname] of guessers.entries()) {
      await all[gname].fill('#answer', word.toLowerCase());
      await tap(all[gname], 'Guess');
      if (k < guessers.length - 1) {
        await see(all[gname], 'You got it');
        if (turn === 0 && k === 0) await shot(gname, 'pic-got-it');
      }
    }
  }
  await see(all.Ines, 'Everyone has drawn');
  await shot('Ines', 'pic-summary');
  await tap(all.Ines, 'See the results');
  await see(all.Jun, 'Final results');
  // Guessers answer in name order: 3, 2, 1; each drawer gets 1 per right guess (3).
  // Ines: 3 (drew) + 3 + 3 + 3 = 12; Jun: 3 + 3 + 2 + 2 = 10; Kai: 2 + 2 + 3 + 1 = 8; Lu: 1 + 1 + 1 + 3 = 6.
  const board = (await all.Jun.locator('.board li').allInnerTexts()).map((t) => t.replace(/\s+/g, ' ').trim());
  if (board.join(' | ') !== '1 Ines 12 | 2 Jun 10 | 3 Kai 8 | 4 Lu 6') throw new Error(`unexpected scores: ${board.join(' | ')}`);

  // ---- Telestrations: write, draw, guess, draw, guess; then each chain and a vote ----
  await everyoneIn('telestrations', pages);
  await see(all.Ines, 'Write something to draw');
  await all.Ines.locator('[data-act="tel-suggest"]').first().click();
  await shot('Ines', 'tel-write');
  for (const n of names) {
    if (n !== 'Ines') await all[n].fill('#answer', `${n} at the beach`);
    await tap(all[n], 'Start my chain');
  }
  for (let s = 1; s <= 4; s++) {
    if (s % 2 === 1) {
      for (const n of names) {
        await see(all[n], 'Draw this');
        await scribble(all[n], 1);
        if (s === 1 && n === 'Jun') {
          await shot(n, 'tel-draw');
          // The phone reloads mid-drawing (it slept, the tab was dropped): the pad comes back with
          // the drawing on it, so they carry on rather than drawing over it blind.
          await all.Jun.reload();
          await see(all.Jun, 'Draw this');
          const inked = await all.Jun.locator('canvas.drawpad').evaluate((c) => {
            const d = c.getContext('2d').getImageData(0, 0, c.width, c.height).data;
            let dark = 0;
            for (let i = 0; i < d.length; i += 4) if (d[i] < 100) dark++;
            return dark;
          });
          if (inked < 50) throw new Error(`after a reload the pad should show the drawing so far (${inked} dark pixels)`);
        }
        await tap(all[n], 'Done');
      }
    } else {
      if (s === 2) {
        // A stroke lands where the finger went down (every phone here has the same size pad).
        await see(all.Kai, 'What is this?');
        const first = await all.Kai.locator('.sketch polyline').first().getAttribute('points');
        const [x, y] = first.split(' ')[0].split(',').map(Number);
        if (Math.abs(x - padX) > 3 || Math.abs(y - padY) > 3) throw new Error(`stroke starts at ${x},${y}, finger was at ${padX},${padY}`);
      }
      for (const n of names) {
        await see(all[n], 'What is this?');
        if (s === 2 && n === 'Kai') await shot(n, 'tel-guess');
        await all[n].fill('#answer', `guess ${s} by ${n}`);
        await tap(all[n], 'Send guess');
      }
    }
  }
  for (let chain = 0; chain < 4; chain++) {
    await see(all.Jun, 'Watch');
    for (let k = 0; k < 4; k++) await tap(all.Ines, 'Show the next step');
    await tap(all.Ines, 'Vote on this chain');
    await see(all.Jun, 'Funniest moment');
    if (chain === 0) await shot('Jun', 'tel-vote');
    // Everyone votes for the chain's last guess (Lu's, except in Lu's own chain).
    for (const n of names) {
      const tiles = all[n].locator('.moment:not([disabled])');
      await tiles.last().click();
    }
    await see(all.Ines, chain < 3 ? 'Next chain' : 'See the scores');
    if (chain === 0) await shot('Ines', 'tel-result');
    await tap(all.Ines, chain < 3 ? 'Next chain' : 'See the scores');
  }
  await see(all.Jun, 'Votes for your moments');
  await shot('Jun', 'tel-points');
  console.log('PASS: Pictionary and Telestrations on 4 phones');
} catch (e) {
  for (const [name, page] of Object.entries(phones)) if (SHOTS) await page.screenshot({ path: `${SHOTS}/fail-${name}.png` }).catch(() => {});
  console.error('FAIL:', e.message);
  process.exitCode = 1;
} finally {
  await browser.close();
}
