// End-to-end: Wavelength, Imposter and Heads Up (Wave 3, D31; Imposter's clues D41) on three simulated phones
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

  // ---- Imposter (D41): everyone writes at once, twice; a vote; a caught imposter steals it ----
  await everyoneIn('imposter', [mira, otto, pia]);
  await see(mira, 'Case 1 of 3');
  let imposter = null;
  for (const [n, p] of Object.entries(all)) if (await shows(p, "You're the imposter")) imposter = n;
  if (!imposter) throw new Error('nobody is the imposter');
  if (!(await shows(all[imposter], 'Your hint'))) throw new Error('the imposter should see the hint in round 1');
  const [a, b] = Object.keys(all).filter((n) => n !== imposter);
  const secret = (await all[a].locator('.secret .big').innerText()).trim();
  if ((await all[b].locator('.secret .big').innerText()).trim() !== secret) throw new Error('both players should see the same word');
  if ((await all[imposter].locator('.secret').innerText()).includes(secret)) throw new Error("the imposter's phone shows the word");
  // Round 1: all three boxes are open at once. A clue that says the word is refused.
  for (const p of Object.values(all)) await see(p, 'Everyone writes now');
  await all[a].fill('#answer', `${secret.toLowerCase()} time`);
  await tap(all[a], 'Send clue');
  await see(all[a], 'No saying the word');
  await shot(a, 'imp-writing');
  await all[a].fill('#answer', 'clue-a1');
  await tap(all[a], 'Send clue');
  await see(all[a], 'Waiting for 2 more');
  await shot(a, 'imp-sent');
  // The imposter sends; b only types. Time runs out (the dev route), and b's typing still counts.
  await all[imposter].fill('#answer', 'clue-i1');
  await tap(all[imposter], 'Send clue');
  await all[b].locator('#answer').pressSequentially('half-b1', { delay: 20 });
  await all[b].waitForTimeout(900); // the draft goes a moment after typing stops
  // (Checked on the imposter's phone: whoever wrote clue-a1 rightly sees it as "Your clue".)
  if (await shows(all[imposter], 'clue-a1')) throw new Error('a clue showed before the round closed');
  await tv('/__dev/timeup');
  await see(mira, 'Talk it over');
  for (const c of ['clue-a1', 'clue-i1', 'half-b1']) await see(mira, c);
  await shot('Wren', 'imp-talk');
  await tap(mira, 'Next round');
  // Round 2: no hint for the imposter now; everyone sends, and the round closes by itself.
  await see(all[imposter], 'Everyone writes now');
  if (await shows(all[imposter], 'Your hint')) throw new Error('the hint is only for round 1');
  for (const [n, p] of Object.entries(all)) { await p.fill('#answer', `clue-${n}2`); await tap(p, 'Send clue'); }
  await see(mira, 'Talk it over');
  const list = await mira.locator('.clues').innerText();
  for (const c of ['clue-a1', 'half-b1', 'clue-i1', `clue-${a}2`, `clue-${b}2`, `clue-${imposter}2`]) if (!list.includes(c)) throw new Error(`clues: ${list}`);
  await tap(mira, 'Start the vote');
  await see(mira, "Who's the imposter?");
  await shot(imposter === 'Wren' ? 'Otto' : 'Wren', 'imp-vote');
  for (const [n, p] of Object.entries(all)) {
    const pick = n === imposter ? Object.keys(all).find((x) => x !== imposter) : imposter;
    await p.locator('.suspect', { hasText: pick }).click();
  }
  await see(all[imposter], 'You were caught!');
  await shot(imposter, 'imp-steal');
  await all[imposter].fill('#answer', `the ${secret}!`);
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
