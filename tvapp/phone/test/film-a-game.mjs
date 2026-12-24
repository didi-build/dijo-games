// Not a check: three phones play one case of Fake Out at a human pace (visible typing, pauses
// to read), after the TV plays its How to play, each filmed, against the game server that GameVideoTest runs alongside the TV.
// Run by tvapp/scripts/game-video.sh, which puts the TV and the phones side by side.
//
//   BASE=http://127.0.0.1:8097 OUT=<dir> node tvapp/phone/test/film-a-game.mjs
import { mkdirSync, writeFileSync, renameSync } from 'node:fs';
import { createRequire } from 'node:module';

const { chromium } = createRequire(import.meta.url)('playwright');
const BASE = process.env.BASE || 'http://127.0.0.1:8097';
const OUT = process.env.OUT || '/tmp/game-video';
mkdirSync(OUT, { recursive: true });

const browser = await chromium.launch();
const phones = {};
const starts = {};
const pause = (ms) => new Promise((r) => setTimeout(r, ms));
const see = (page, text, timeout = 20000) => page.getByText(text, { exact: false }).first().waitFor({ timeout });
const shows = async (page, text) => (await page.getByText(text, { exact: false }).count()) > 0;
const tv = (path) => fetch(BASE + path, { method: 'POST' }).then((r) => r.text());

/** A tap a person would make: a short look first, then the press. */
async function tap(page, label) {
  await pause(700);
  await page.getByRole('button', { name: label, exact: true }).first().click();
}

/** Typing as a person does, a letter at a time. */
async function type(page, selector, text) {
  await page.locator(selector).first().click();
  await page.locator(selector).first().pressSequentially(text, { delay: 110 });
}

/** Each phone its own colour, so the three are told apart on the TV. */
const COLOURS = { Ama: 'iris', Kwesi: 'sky', Leo: 'mint' };

async function join(name) {
  const ctx = await browser.newContext({ viewport: { width: 390, height: 844 }, hasTouch: true, recordVideo: { dir: OUT, size: { width: 390, height: 844 } } });
  const page = await ctx.newPage();
  starts[name] = Date.now();
  phones[name] = { page, ctx };
  await page.goto(BASE);
  await see(page, "That's me, join");
  await pause(1200);
  await page.locator(`.swatch[data-color="${COLOURS[name]}"]`).click();
  await pause(500);
  await page.locator('#name').fill('');
  await type(page, '#name', name);
  await tap(page, "That's me, join");
  await see(page, `You're here, ${name}`);
  return page;
}

const CLUES = ['gravy', 'roast', 'Christmas', 'oven', 'stuffing', 'feathers', 'carve', 'leftovers', 'wishbone'];
const FAKE_CLUES = ['tasty', 'dinner', 'golden'];

try {
  await tv('/__dev/close');
  const ama = await join('Ama');
  await pause(800);
  const kwesi = await join('Kwesi');
  await pause(800);
  const leo = await join('Leo');
  const all = { Ama: ama, Kwesi: kwesi, Leo: leo };
  await pause(3000);

  // The TV's remote picks Fake Out, and plays How to play on the game page while the phones wait.
  await tv('/__dev/pick/imposter');
  for (const p of Object.values(all)) await see(p, "I'm in");
  await pause(3500);
  await tv('/__dev/howtoplay');
  for (let i = 0; i < 1200; i++) {
    if ((await fetch(BASE + '/__dev/tutorial').then((r) => r.text())) === 'done') break;
    await pause(100);
  }
  // Then everyone's in.
  await pause(2000);
  for (const p of Object.values(all)) { await tap(p, "I'm in"); await pause(900); }
  await see(ama, 'Start game');
  await pause(2500);
  await tap(ama, 'Start game');

  // One case: the secret word (or the imposter's hint), three turns of clues, a vote, a steal.
  await see(ama, 'Case 1 of 3');
  await pause(4000);
  let imposter = null;
  for (const [n, p] of Object.entries(all)) if (await shows(p, "You're the imposter")) imposter = n;
  let clue = 0, fake = 0;
  for (let turn = 1; turn <= 3; turn++) {
    for (let said = 0; said < 3; said++) {
      let speaker = null;
      for (let tries = 0; tries < 100 && !speaker; tries++) {
        for (const [n, p] of Object.entries(all)) if (await shows(p, 'Your turn')) speaker = n;
        if (!speaker) await pause(100);
      }
      if (!speaker) throw new Error(`nobody's turn (turn ${turn})`);
      await pause(1500);
      const word = speaker === imposter ? FAKE_CLUES[fake++ % FAKE_CLUES.length] : CLUES[clue++ % CLUES.length];
      await type(all[speaker], '#answer', word);
      await tap(all[speaker], 'Send clue');
      await pause(1800);
    }
    await see(ama, 'Talk it over');
    await pause(3500);
    await tap(ama, turn < 3 ? 'Next turn' : 'Start the vote');
  }
  await see(ama, "Who's the imposter?");
  await pause(2500);
  for (const [n, p] of Object.entries(all)) {
    const pick = n === imposter ? Object.keys(all).find((x) => x !== imposter) : imposter;
    await pause(1200);
    await p.locator('.suspect', { hasText: pick }).click();
  }
  await see(all[imposter], 'You were caught!');
  await pause(3500);
  await type(all[imposter], '#answer', 'turkey');
  await tap(all[imposter], 'Steal it');
  await see(ama, 'The guess is in');
  await pause(2500);
  await tap(ama, 'Reveal the imposter');
  await pause(6000);

  // The driver ends it there: the final results drop in.
  await tap(ama, 'End game now');
  await see(leo, 'Final results');
  await pause(9000);
  await tv('/__dev/done');

  // Close each phone so its video is written, and keep it under the phone's name.
  const meta = { imposter, phones: {} };
  for (const [n, { page, ctx }] of Object.entries(phones)) {
    const video = page.video();
    await ctx.close();
    const file = `${OUT}/phone-${n}.webm`;
    renameSync(await video.path(), file);
    meta.phones[n] = { file, start: starts[n] };
  }
  writeFileSync(`${OUT}/phones.json`, JSON.stringify(meta, null, 2));
  console.log(`filmed: ${Object.keys(phones).join(', ')}; imposter ${imposter}`);
} finally {
  await browser.close();
}
