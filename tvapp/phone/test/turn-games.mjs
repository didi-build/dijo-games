// End-to-end: Wavelength, Imposter and Heads Up (Wave 3, D31) on three simulated phones
// against the real game server. Exits non-zero on failure.
//
//   BASE=http://127.0.0.1:8095 SHOTS=/tmp/shots node tvapp/phone/test/turn-games.mjs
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
const shot = async (name, label) => { if (SHOTS) await phones[name].screenshot({ path: `${SHOTS}/w${String(++step).padStart(2, '0')}-${name}-${label}.png` }); };
const shows = async (page, text) => (await page.getByText(text, { exact: false }).count()) > 0;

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

async function everyoneIn(gameId, pages) {
  await tv('/__dev/close');
  await tv(`/__dev/pick/${gameId}`);
  for (const p of pages) await see(p, "I'm in");
  for (const p of pages) await tap(p, "I'm in");
  await see(pages[0], 'Start game');
  await tap(pages[0], 'Start game');
}

try {
  await tv('/__dev/close');
  const [mira, otto, pia] = [await join('Wren'), await join('Otto'), await join('Pia')];
  const all = { Wren: mira, Otto: otto, Pia: pia };

  // ---- Wavelength: Wren (first in) gives the clue; only Wren sees the target ----
  await everyoneIn('wavelength', [mira, otto, pia]);
  await see(mira, "You're the clue-giver");
  await see(otto, 'Wren is thinking of a clue');
  if (await shows(otto, 'Target')) throw new Error('Otto should not see the target');
  await shot('Wren', 'wl-giver');
  await mira.fill('#answer', 'A cup of tea');
  await tap(mira, 'Send clue');
  await see(otto, 'A cup of tea');
  await otto.locator('[data-dial]').fill('70');
  await see(otto, 'Saved');
  await shot('Otto', 'wl-guess');
  await pia.locator('[data-dial]').fill('30');
  await see(mira, 'Dials are in');
  await tap(mira, 'Show the target');
  await see(otto, 'Target');
  await see(mira, 'Your clue scored');
  await shot('Otto', 'wl-reveal');
  await tap(mira, 'End game now');
  await see(pia, 'Final results');

  // ---- Imposter: 3 turns of clues one at a time, a vote, a caught imposter steals it ----
  await everyoneIn('imposter', [mira, otto, pia]);
  await see(mira, 'Case 1 of 3');
  let imposter = null;
  for (const [n, p] of Object.entries(all)) if (await shows(p, "You're the imposter")) imposter = n;
  if (!imposter) throw new Error('nobody is the imposter');
  if (!(await shows(all[imposter], 'Your hint'))) throw new Error('the imposter should see the hint on turn 1');
  for (const [n, p] of Object.entries(all)) if (n !== imposter && !(await shows(p, 'Turkey'))) throw new Error(`${n} should see the word`);
  let clue = 0;
  for (let turn = 1; turn <= 3; turn++) {
    for (let said = 0; said < 3; said++) {
      // Whose go it is, once every phone agrees (one says "Your turn", the others name them).
      let speaker = null;
      for (let tries = 0; tries < 50 && !speaker; tries++) {
        const mine = [];
        for (const [n, p] of Object.entries(all)) if (await shows(p, 'Your turn')) mine.push(n);
        if (mine.length === 1) {
          let agreed = true;
          for (const [n, p] of Object.entries(all)) if (n !== mine[0] && !(await shows(p, `${mine[0]} is giving a clue`))) agreed = false;
          if (agreed) speaker = mine[0];
        }
        if (!speaker) await mira.waitForTimeout(100);
      }
      if (!speaker) throw new Error(`nobody's turn (turn ${turn})`);
      if (turn === 1 && said === 0 && speaker === imposter) throw new Error('the imposter went first');
      if (turn === 1 && said === 0 && speaker !== imposter) {
        // A clue that says the word is refused.
        await all[speaker].fill('#answer', 'turkey dinner');
        await tap(all[speaker], 'Send clue');
        await see(all[speaker], 'No saying the word');
        await shot(speaker, 'imp-your-turn');
      }
      if (process.env.DEBUG) console.error('speaker', speaker, 'imposter', imposter);
      await all[speaker].fill('#answer', `clue${++clue}`);
      await tap(all[speaker], 'Send clue');
      await see(mira, `clue${clue}`);
      // Every clue sent so far is listed, and nobody was skipped for running out of time.
      const list = await mira.locator('.clues').innerText();
      if ((list.match(/clue\d+/g) || []).length !== clue || /(^|[^\w])·\s*($|·)/m.test(list)) throw new Error(`clues so far: ${list}`);
    }
    await see(mira, 'Talk it over');
    if (turn === 1) await shot('Wren', 'imp-talk');
    await tap(mira, turn < 3 ? 'Next turn' : 'Start the vote');
  }
  await see(mira, "Who's the imposter?");
  await shot(imposter === 'Wren' ? 'Otto' : 'Wren', 'imp-vote');
  for (const [n, p] of Object.entries(all)) {
    const pick = n === imposter ? Object.keys(all).find((x) => x !== imposter) : imposter;
    await p.locator('.suspect', { hasText: pick }).click();
  }
  await see(all[imposter], 'You were caught!');
  await shot(imposter, 'imp-steal');
  await all[imposter].fill('#answer', 'the Turkey!');
  await tap(all[imposter], 'Steal it');
  await see(mira, 'The guess is in');
  await tap(mira, 'Reveal the imposter');
  await see(all[imposter], 'stole it');
  await see(all[imposter], '+2');
  await shot(imposter, 'imp-reveal');
  await tap(mira, 'End game now');
  await see(pia, 'Final results');

  // ---- Heads Up (4-second turns): the hot seat taps; the word is on everyone else's phone ----
  await everyoneIn('heads-up-quick', [mira, otto, pia]);
  await see(mira, "Wren, you're up!");
  await see(otto, 'Wren is up next');
  await shot('Wren', 'hu-ready');
  await tap(mira, 'Start my turn');
  await see(mira, 'Guess out loud!');
  const word = (await otto.locator('.hu-word').innerText()).trim();
  if (!word) throw new Error('Otto should see the word');
  if (await shows(mira, word)) throw new Error('the hot seat must not see the word');
  await shot('Otto', 'hu-helper');
  await tap(mira, 'Got it!');
  await tap(mira, 'Got it!');
  await see(mira, '2 got');
  await shot('Wren', 'hu-seat');
  await see(otto, "Otto, you're up!", 8000); // Wren's 4 seconds ran out
  await see(pia, 'Wren got 2');
  await tap(otto, 'Start my turn');
  await tap(otto, 'Got it!');
  await see(pia, "Pia, you're up!", 8000);
  await tap(mira, 'Skip Pia'); // the driver can skip someone who isn't ready
  await see(otto, 'Words got');
  await shot('Otto', 'hu-round-over');
  await tap(mira, 'See the results');
  await see(otto, 'Final results');
  const board = (await otto.locator('.board li').allInnerTexts()).map((t) => t.replace(/\s+/g, ' ').trim());
  if (!/^1 Wren 2/.test(board[0])) throw new Error(`expected Wren first with 2, got ${board.join(' | ')}`);
  console.log('PASS: Wavelength, Imposter and Heads Up on 3 phones');
} catch (e) {
  for (const [name, page] of Object.entries(phones)) if (SHOTS) await page.screenshot({ path: `${SHOTS}/fail-${name}.png` }).catch(() => {});
  if (process.env.DEBUG) for (const [name, page] of Object.entries(phones)) console.error(name, await page.evaluate(() => [document.querySelectorAll('#answer').length, document.activeElement && document.activeElement.outerHTML.slice(0, 80), document.getElementById('app').innerHTML.length]).catch((x) => String(x)));
  console.error('FAIL:', e.message);
  process.exitCode = 1;
} finally {
  await browser.close();
}
