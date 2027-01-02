// Not a check: three phones play a game at a human pace (visible typing, pauses to read), after
// the TV plays its How to play, each filmed, against the game server that GameVideoTest runs alongside the TV.
// Run by tvapp/scripts/game-video.sh, which puts the TV and the phones side by side.
//
//   BASE=http://127.0.0.1:8097 OUT=<dir> GAME=<game id> node tvapp/phone/test/film-a-game.mjs
import { mkdirSync, writeFileSync, renameSync } from 'node:fs';
import { createRequire } from 'node:module';

const { chromium } = createRequire(import.meta.url)('playwright');
const BASE = process.env.BASE || 'http://127.0.0.1:8097';
const OUT = process.env.OUT || '/tmp/game-video';
const GAME = process.env.GAME || 'imposter';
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
const COLOURS = { Ama: 'iris', Kwesi: 'sky', Leo: 'mint', Maya: 'mango' };
/** Who plays: the tutorials' cast, four for the games that need four. */
const CAST = GAME === 'telestrations' ? ['Ama', 'Kwesi', 'Leo', 'Maya'] : ['Ama', 'Kwesi', 'Leo'];
/** WATCHER=Maya: one more phone that just watches, and reacts on the TV now and then. */
const WATCHER = process.env.WATCHER && !CAST.includes(process.env.WATCHER) ? process.env.WATCHER : '';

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

// Fake Out's word is random (D41): clues that fit most words, and the imposter's vaguer ones.
const CLUES = ['classic', 'everyday', 'popular', 'fun', 'weekend', 'colourful'];
const FAKE_CLUES = ['nice', 'normal'];
let secretWord = '';

/** A doodle a person might draw, as pen strokes on a 0..1 square, drawn on the phone's pad. */
const DOODLES = {
  snowman: [[...Array(21)].map((_, i) => [0.5 + 0.17 * Math.cos(i / 20 * 2 * Math.PI), 0.68 + 0.17 * Math.sin(i / 20 * 2 * Math.PI)]),
    [...Array(17)].map((_, i) => [0.5 + 0.11 * Math.cos(i / 16 * 2 * Math.PI), 0.37 + 0.11 * Math.sin(i / 16 * 2 * Math.PI)]),
    [[0.46, 0.34], [0.465, 0.345]], [[0.54, 0.34], [0.545, 0.345]], [[0.5, 0.39], [0.6, 0.41], [0.5, 0.42]],
    [[0.38, 0.22], [0.62, 0.22]], [[0.42, 0.22], [0.42, 0.1], [0.58, 0.1], [0.58, 0.22]]],
  tree: [[[0.45, 0.9], [0.45, 0.62], [0.55, 0.62], [0.55, 0.9]],
    [[0.5, 0.12], [0.28, 0.42], [0.38, 0.42], [0.22, 0.64], [0.78, 0.64], [0.62, 0.42], [0.72, 0.42], [0.5, 0.12]]],
  sun: [[...Array(25)].map((_, i) => [0.5 + 0.2 * Math.cos(i / 24 * 2 * Math.PI), 0.5 + 0.2 * Math.sin(i / 24 * 2 * Math.PI)]),
    ...[...Array(8)].map((_, i) => { const a = i / 8 * 2 * Math.PI; return [[0.5 + 0.27 * Math.cos(a), 0.5 + 0.27 * Math.sin(a)], [0.5 + 0.4 * Math.cos(a), 0.5 + 0.4 * Math.sin(a)]]; })],
  house: [[[0.2, 0.85], [0.2, 0.45], [0.8, 0.45], [0.8, 0.85], [0.2, 0.85]], [[0.15, 0.48], [0.5, 0.15], [0.85, 0.48]], [[0.43, 0.85], [0.43, 0.62], [0.57, 0.62], [0.57, 0.85]]],
  person: [[...Array(17)].map((_, i) => [0.5 + 0.1 * Math.cos(i / 16 * 2 * Math.PI), 0.22 + 0.1 * Math.sin(i / 16 * 2 * Math.PI)]),
    [[0.5, 0.32], [0.5, 0.62]], [[0.3, 0.42], [0.5, 0.45], [0.7, 0.38]], [[0.5, 0.62], [0.36, 0.88]], [[0.5, 0.62], [0.64, 0.88]]],
  fish: [[[0.2, 0.5], [0.35, 0.33], [0.6, 0.3], [0.75, 0.5], [0.6, 0.7], [0.35, 0.67], [0.2, 0.5]], [[0.75, 0.5], [0.9, 0.35], [0.9, 0.65], [0.75, 0.5]], [[0.32, 0.45], [0.33, 0.46]]],
};

/** Draws a doodle on the page's pad, stroke by stroke, at drawing speed. */
async function doodle(page, name, strokePause = 250) {
  const box = await page.locator('canvas.drawpad').boundingBox();
  for (const stroke of DOODLES[name]) {
    const [x0, y0] = stroke[0];
    await page.mouse.move(box.x + x0 * box.width, box.y + y0 * box.height);
    await page.mouse.down();
    for (const [x, y] of stroke.slice(1)) await page.mouse.move(box.x + x * box.width, box.y + y * box.height, { steps: 4 });
    await page.mouse.up();
    await pause(strokePause);
  }
}

/** How each game is played, once it's started; returns a note for the log. */
const answer = () => fetch(BASE + '/__dev/answer').then((r) => r.json());

/** Trivia Escape (D36): who gets each room question wrong, by question, and how each Lock goes. */
const ESCAPE_WRONG = [['Leo'], ['Kwesi'], ['Ama'], [], [], ['Leo'], [], [], [], []];

const PLAYS = {
  async trivia(all) {
    const names = Object.keys(all);
    const driverTap = async (label) => { await all.Ama.getByRole('button', { name: label, exact: true }).first().waitFor({ timeout: 60000 }); await pause(1800); await tap(all.Ama, label); };
    for (let q = 0; q < 10; q++) {
      await all.Ama.locator('.option').first().waitFor({ timeout: 60000 });
      await pause(4500);
      const { correct } = await answer();
      for (const n of names) {
        await pause(1100);
        const wrong = ESCAPE_WRONG[q].includes(n);
        await all[n].locator('.option').nth(wrong ? (correct + 1) % 4 : correct).click();
      }
      await driverTap('Reveal the answer');
      await pause(5500);
      await driverTap('Next');
      if (!ESCAPE_WRONG[q].length) continue;
      // The Lock: whoever was wrong (and alive) faces it.
      await pause(2500);
      const lock = await answer();
      const who = ESCAPE_WRONG[q].find((n) => all[n]);
      const p = all[who];
      if (lock.type === 'door') {
        const safe = q > 0; // the first door is the trap; later ones they get through
        for (const n of names.filter((x) => x !== who)) { await pause(1500); await all[n].locator('.esc-door').nth(1).click(); }
        await pause(2500);
        await p.locator('.esc-door').nth(safe ? 0 : 1).click();
      } else if (lock.type === 'code') {
        await pause(2500);
        for (const k of String(lock.answer)) { await p.locator(`.esc-key[data-k="${k}"]`).click(); await pause(450); }
        await pause(900);
        await p.locator('.esc-key.go').click();
      } else if (lock.type === 'scramble') {
        await pause(2500);
        // First the letters as they come (not the word): it shakes. Then the right order.
        for (let i = 0; i < lock.letters.length; i++) { await p.locator('.esc-tile').nth(i).click(); await pause(350); }
        await see(p, 'Not quite');
        await pause(1800);
        const used = new Set();
        for (const ch of lock.word) {
          const i = [...lock.letters].findIndex((c, k) => c === ch && !used.has(k));
          used.add(i);
          await p.locator('.esc-tile').nth(i).click();
          await pause(450);
        }
      }
      await driverTap('Reveal the Lock');
      await pause(6000);
      await driverTap('Next');
    }
    // The Run: Ama taps every right one, Kwesi slips once, Leo gets most.
    for (let r = 0; r < 8; r++) {
      const chip = all.Ama.locator('button.esc-chip').first();
      if (!(await chip.waitFor({ timeout: 30000 }).then(() => true).catch(() => false))) break;
      await pause(4000);
      const { correct } = await answer();
      const wrong = [0, 1, 2, 3, 4, 5].filter((i) => !correct.includes(i));
      const PICKS = { Ama: correct, Kwesi: [correct[0], wrong[0]], Leo: correct.slice(0, 2) };
      for (const n of names) {
        for (const i of PICKS[n]) { await all[n].locator('button.esc-chip').nth(i).click(); await pause(500); }
        await pause(400);
        await all[n].locator('[data-act="esc-run-go"]').click();
        await pause(900);
      }
      await driverTap('Show the answers');
      await pause(6000);
      if (await shows(all.Ama, 'Final results')) break;
      await driverTap('Next');
    }
    return '';
  },


  async imposter(all) {
    // One case (D41): the secret word (or the imposter's hint), two rounds where everyone writes
    // at once, a vote, a steal. The word is random, so the clues are ones that fit most words.
    await see(all.Ama, 'Case 1 of 3');
    await pause(4000);
    let imposter = null;
    for (const [n, p] of Object.entries(all)) if (await shows(p, "You're the imposter")) imposter = n;
    const knower = Object.keys(all).find((n) => n !== imposter);
    secretWord = (await all[knower].locator('.secret .big').innerText()).trim();
    let clue = 0, fake = 0;
    for (let turn = 1; turn <= 2; turn++) {
      await see(all.Ama, 'Everyone writes now');
      for (const [n, p] of Object.entries(all)) {
        await pause(1400);
        const word = n === imposter ? FAKE_CLUES[fake++ % FAKE_CLUES.length] : CLUES[clue++ % CLUES.length];
        await type(p, '#answer', word);
        await tap(p, 'Send clue');
      }
      await see(all.Ama, 'Talk it over');
      await pause(4000);
      await tap(all.Ama, turn < 2 ? 'Next round' : 'Start the vote');
    }
    await see(all.Ama, "Who's the imposter?");
    await pause(2500);
    for (const [n, p] of Object.entries(all)) {
      const pick = n === imposter ? Object.keys(all).find((x) => x !== imposter) : imposter;
      await pause(1200);
      await p.locator('.suspect', { hasText: pick }).click();
    }
    await see(all[imposter], 'You were caught!');
    await pause(3500);
    await type(all[imposter], '#answer', secretWord.toLowerCase());
    await tap(all[imposter], 'Steal it');
    await see(all.Ama, 'The guess is in');
    await pause(2500);
    await tap(all.Ama, 'Reveal the imposter');
    await pause(6000);
    await tap(all.Ama, 'End game now');
    return `imposter ${imposter}`;
  },
  // Doodle Dash: everyone writes two things to draw; then each takes a turn drawing one, live on
  // the TV, while the others race to guess it on their phones (a wrong guess first, sometimes).
  async pictionary(all) {
    const WRITE = { Ama: ['House', 'Snowman'], Kwesi: ['Sun', 'Tree'], Leo: ['Fish', 'Snowman'] };
    const WRONG = { House: 'Shed', Snowman: 'Ghost', Sun: 'Flower', Tree: 'Arrow', Fish: 'Lemon' };
    await see(all.Ama, 'Write two things', 30000).catch(() => {});
    await pause(3000);
    await Promise.all(Object.entries(all).map(async ([n, p], i) => {
      await pause(i * 900);
      const boxes = p.locator('[data-blank]');
      for (let k = 0; k < 2; k++) { await boxes.nth(k).click(); await boxes.nth(k).pressSequentially(WRITE[n][k], { delay: 110 }); await pause(400); }
      await tap(p, 'Send');
    }));
    const names = Object.keys(all);
    for (const drawer of names) {
      const d = all[drawer];
      await see(d, `${drawer}, you're drawing!`, 90000);
      await pause(3000);
      // Pick a word with a doodle (the others wrote them), else the first offered.
      const offered = await d.locator('.word-choice b').allInnerTexts();
      const pick = Math.max(0, offered.findIndex((w) => DOODLES[w.trim().toLowerCase()]));
      const word = offered[pick].trim();
      await d.locator('.word-choice').nth(pick).click();
      await see(d, 'only you see it');
      const [first, second] = names.filter((n) => n !== drawer);
      const guess = async (n, text) => { await type(all[n], '#answer', text); await tap(all[n], 'Guess'); };
      await Promise.all([
        DOODLES[word.toLowerCase()] ? doodle(d, word.toLowerCase(), 900) : pause(6000),
        (async () => { await pause(4500); if (WRONG[word]) { await guess(first, WRONG[word]); await pause(2500); } await guess(first, word.toLowerCase()); })(),
        (async () => { await pause(10000); await guess(second, word.toLowerCase()); })(),
      ]);
      await pause(4500);
    }
    await see(all.Ama, 'Everyone has drawn', 90000);
    await pause(5000);
    await tap(all.Ama, (await shows(all.Ama, 'End game now')) ? 'End game now' : 'See the results');
    return '';
  },

  // Mixed Signals: everyone writes, then the phones pass round (draw, guess, draw, guess), all at
  // once; then the driver shows each chain step by step and everyone votes its funniest moment.
  async telestrations(all) {
    const names = Object.keys(all);
    const each = (fn) => Promise.all(names.map((n, i) => pause(i * 700).then(() => fn(n, all[n], i))));
    const PROMPTS = { Kwesi: 'A penguin at the beach', Leo: 'Grandma on a skateboard', Maya: 'A sleepy dragon' };
    const GUESSES = [['a sunny day', 'my new house', 'a man waving', 'a happy fish'], ['the sun', 'a little shed', 'someone dancing', 'a goldfish']];
    const DRAW = ['sun', 'house', 'person', 'fish'];
    await see(all.Ama, 'Write something to draw');
    await pause(3000);
    await each(async (n, p) => {
      if (n === 'Ama') { await pause(1200); await p.locator('[data-act="tel-suggest"]').first().click(); }
      else await type(p, '#answer', PROMPTS[n]);
      await tap(p, 'Start my chain');
    });
    for (let s = 1; s <= 4; s++) {
      await each(async (n, p, i) => {
        if (s % 2 === 1) {
          await see(p, 'Draw this', 60000);
          await pause(2000);
          await doodle(p, DRAW[(i + s) % DRAW.length]);
          await tap(p, 'Done');
        } else {
          await see(p, 'What is this?', 60000);
          await pause(2500);
          await type(p, '#answer', GUESSES[(s / 2) - 1][(i + s) % 4]);
          await tap(p, 'Send guess');
        }
      });
    }
    // The reveal: each chain, a step at a time, then a vote on its funniest moment.
    for (let chain = 0; chain < names.length; chain++) {
      await see(all.Kwesi, 'Watch', 60000);
      await pause(2000);
      for (let k = 0; k < 4; k++) { await tap(all.Ama, 'Show the next step'); await pause(2600); }
      await tap(all.Ama, 'Vote on this chain');
      await see(all.Kwesi, 'Funniest moment');
      await pause(2000);
      await each(async (n, p, i) => {
        const tiles = p.locator('.moment:not([disabled])');
        const count = await tiles.count();
        await pause(800);
        if (count) await tiles.nth((i + chain) % count).click();
      });
      const next = chain < names.length - 1 ? 'Next chain' : 'See the scores';
      await see(all.Ama, next);
      await pause(4000);
      await tap(all.Ama, next);
    }
    await see(all.Kwesi, 'Votes for your moments', 60000);
    await pause(5000);
    await tap(all.Ama, (await shows(all.Ama, 'End game now')) ? 'End game now' : 'See the results');
    return '';
  },

  // Most Likely To: everyone secretly writes two prompts; then each round everyone votes for who
  // fits it best, the driver shows the room's pick, and at the end who got called out most.
  async 'most-likely-to'(all) {
    const WRITE = { Ama: ['cry at a wedding', 'adopt five cats'], Kwesi: ['sleep through an alarm', 'win a dance-off'], Leo: ['eat dessert first', 'talk to plants'] };
    // Who each player votes for, round by round: a clear pick, a self-vote, a three-way tie, a repeat.
    const VOTES = [
      { Ama: 'Leo', Kwesi: 'Leo', Leo: 'Ama' },
      { Ama: 'Kwesi', Kwesi: 'Kwesi', Leo: 'Ama' },
      { Ama: 'Leo', Kwesi: 'Ama', Leo: 'Kwesi' },
      { Ama: 'Kwesi', Kwesi: 'Leo', Leo: 'Kwesi' },
    ];
    await see(all.Ama, 'Your secret prompts');
    await pause(3000);
    await Promise.all(Object.entries(all).map(async ([n, p], i) => {
      await pause(i * 900);
      const boxes = p.locator('[data-blank]');
      for (let k = 0; k < 2; k++) { await boxes.nth(k).click(); await boxes.nth(k).pressSequentially(WRITE[n][k], { delay: 100 }); await pause(500); }
      await tap(p, 'Send');
    }));
    for (let r = 0; r < VOTES.length; r++) {
      await all.Ama.locator('.nominee').first().waitFor({ timeout: 60000 });
      await pause(3500);
      for (const [n, p] of Object.entries(all)) {
        await pause(1300);
        const pick = VOTES[r][n] === n ? 'You' : VOTES[r][n];
        await p.locator('.nominee', { hasText: pick }).first().click();
      }
      await see(all.Ama, 'Votes are in');
      await pause(2000);
      await tap(all.Ama, 'Show who the room picked');
      await pause(6500);
      await tap(all.Ama, r < VOTES.length - 1 ? 'Next round' : 'End game now');
    }
    return '';
  },

  // Quip Clash: everyone writes a secret prompt; each round everyone answers one, votes for the
  // funniest (never their own), and the driver shows who wrote what.
  async 'quip-clash'(all) {
    const PROMPTS = { Ama: 'A terrible name for a boat', Kwesi: 'The worst superpower to have', Leo: 'What your cat is really thinking' };
    // Each player's answer to each prompt (the game plays them in its own order).
    const ANSWERS = {
      boat: { Ama: 'Unsinkable II', Kwesi: 'The Leaky Biscuit', Leo: 'Captain Soggy' },
      superpower: { Ama: 'Sneezing glitter', Kwesi: 'Always knowing the time', Leo: 'Talking to pigeons only' },
      cat: { Ama: 'You are my servant now', Kwesi: 'Feed me or else', Leo: 'I knocked it off on purpose' },
    };
    const ROUNDS = 3;
    // Which of the other answers each player votes for, round by round (0 or 1).
    const PICK = [{ Ama: 1, Kwesi: 0, Leo: 0 }, { Ama: 0, Kwesi: 1, Leo: 1 }, { Ama: 1, Kwesi: 1, Leo: 0 }];
    await see(all.Ama, 'Your secret prompt');
    await pause(3000);
    await Promise.all(Object.entries(all).map(async ([n, p], i) => {
      await pause(i * 900);
      const box = p.locator('[data-blank]').first();
      await box.click();
      await box.pressSequentially(PROMPTS[n], { delay: 90 });
      await tap(p, 'Send');
    }));
    for (let r = 0; r < ROUNDS; r++) {
      await see(all.Ama, 'Write your best answer', 60000);
      const asked = (await all.Ama.locator('#app').innerText()).toLowerCase();
      const answers = ANSWERS[Object.keys(ANSWERS).find((k) => asked.includes(k))];
      await pause(3000);
      await Promise.all(Object.entries(all).map(async ([n, p], i) => {
        await pause(i * 1200);
        await type(p, '#answer', answers[n]);
        await tap(p, 'Send');
      }));
      await see(all.Ama, 'Which answer wins?', 30000);
      await pause(3500);
      for (const [n, p] of Object.entries(all)) {
        await pause(1400);
        await p.locator('.option:not(.own)').nth(PICK[r][n]).click();
      }
      await see(all.Ama, 'Votes are in');
      await pause(2000);
      await tap(all.Ama, 'Show who wrote what');
      await pause(7000);
      await tap(all.Ama, r < ROUNDS - 1 ? 'Next round' : 'End game now');
    }
    return '';
  },

  // Wavelength: each round one player sees the secret target on the scale and gives a clue that
  // fits it; the others turn their dials; the driver shows the target and the points.
  async wavelength(all) {
    // A clue for each scale, for a target low, in the middle, or high on it.
    const CLUES = {
      'Cold': ['Ice cream', 'A cup of tea', 'Lava'],
      'Underrated': ['Naps', 'Pizza', 'Avocado toast'],
      'Useless': ['A chocolate teapot', 'A spork', 'Duct tape'],
      'Normal pet': ['A goldfish', 'A rabbit', 'A tarantula'],
      'Bad movie': ['Sharknado', 'A rom-com', 'The Lion King'],
    };
    const ROUNDS = 3;
    for (let r = 0; r < ROUNDS; r++) {
      // Whoever's phone says they're the clue-giver this round.
      let giver = null;
      for (let t = 0; t < 300 && !giver; t++) {
        for (const [n, p] of Object.entries(all)) if (await shows(p, "You're the clue-giver")) giver = n;
        if (!giver) await pause(100);
      }
      if (!giver) throw new Error(`no clue-giver (round ${r + 1})`);
      const g = all[giver];
      await pause(3500);
      const at = parseFloat((await g.locator('.scale .pin.target').first().getAttribute('style')).match(/left:\s*([\d.]+)%/)[1]);
      const left = (await g.locator('.scale .ends span').first().innerText()).trim();
      const clue = (CLUES[left] || ['Not much', 'Somewhere in the middle', 'Very much'])[at < 34 ? 0 : at < 67 ? 1 : 2];
      await type(g, '#answer', clue);
      await tap(g, 'Send clue');
      // The others turn their dials: one close to the target, one further off.
      const guessers = Object.keys(all).filter((n) => n !== giver);
      await pause(2500);
      for (const [k, n] of guessers.entries()) {
        const p = all[n];
        await see(p, clue, 30000);
        await pause(1800);
        const aim = Math.max(2, Math.min(98, Math.round(at + (k === 0 ? 4 : -17) * (at > 50 ? 1 : -1))));
        const dial = p.locator('[data-dial]').first();
        // Turn it in a few steps, as a thumb would; the last dial in closes the round, so it's set once.
        const steps = k < guessers.length - 1 ? [Math.round((50 + aim) / 2), aim] : [aim];
        for (const v of steps) { await dial.fill(String(v)); await pause(450); }
      }
      await see(all.Ama, 'Dials are in', 60000);
      await pause(2000);
      await tap(all.Ama, 'Show the target');
      await pause(7000);
      await tap(all.Ama, r < ROUNDS - 1 ? 'Next round' : 'End game now');
    }
    return '';
  },

  // Heads Up: each player takes the hot seat for a timed turn; the others see the word on their
  // phones and help, and the hot seat taps Got it (or Pass) as they guess.
  async 'heads-up'(all) {
    const order = Object.keys(all);
    // Each player guesses at their own pace, so the turns end with different scores.
    const pace = { Ama: 3100, Kwesi: 4300, Leo: 2500 };
    for (const name of order) {
      const seat = all[name];
      await see(seat, `${name}, you're up!`, 90000);
      await pause(2500);
      await tap(seat, 'Start my turn');
      await see(seat, 'Guess out loud!');
      for (let k = 0; ; k++) {
        await pause(pace[name] + (k % 3) * 700);
        const label = k % 4 === 3 ? 'Pass' : 'Got it!';
        const button = seat.getByRole('button', { name: label, exact: true }).first();
        if (!(await button.isVisible().catch(() => false))) break;
        await button.click().catch(() => {});
      }
    }
    await see(all.Ama, 'Words got', 90000);
    await pause(4000);
    // One round, then the driver ends it.
    await tap(all.Ama, (await shows(all.Ama, 'End game now')) ? 'End game now' : 'See the results');
    return '';
  },
};

try {
  await tv('/__dev/close');
  const all = {};
  for (const name of CAST) { all[name] = await join(name); await pause(800); }
  const watcher = WATCHER ? await join(WATCHER) : null;
  const ama = all.Ama;
  await pause(2200);

  // The TV's remote picks the game, and plays How to play on the game page while the phones wait.
  await tv(`/__dev/pick/${GAME}`);
  for (const p of Object.values(all)) await see(p, "I'm in");
  if (watcher) { await see(watcher, 'Just watch'); await tap(watcher, 'Just watch'); }
  await pause(3500);
  await tv('/__dev/howtoplay');
  for (let i = 0; i < 1200; i++) {
    if ((await fetch(BASE + '/__dev/tutorial').then((r) => r.text())) === 'done') break;
    await pause(100);
  }
  // Then everyone's in, and the driver (Ama, first to join) starts it.
  await pause(2000);
  for (const p of Object.values(all)) { await tap(p, "I'm in"); await pause(900); }
  await see(ama, 'Start game');
  await pause(2500);
  await tap(ama, 'Start game');

  // The watcher reacts every few seconds: laughs, cheers, claps, a side-eye.
  let reacting = !!watcher;
  const reactions = (async () => {
    const order = [0, 2, 4, 0, 5, 1];
    for (let k = 0; reacting; k++) {
      await pause(6500);
      const b = watcher.locator('[data-act="react"]');
      if (reacting && await b.count()) await b.nth(order[k % order.length]).click().catch(() => {});
    }
  })();
  const note = await PLAYS[GAME](all);
  reacting = false;
  await reactions;

  // The final results drop in.
  await all.Leo.getByText(/Final results|The verdicts/i).first().waitFor({ timeout: 30000 });
  await pause(9000);
  await tv('/__dev/done');

  // Close each phone so its video is written, and keep it under the phone's name.
  const meta = { game: GAME, note, phones: {} };
  for (const [n, { page, ctx }] of Object.entries(phones)) {
    const video = page.video();
    await ctx.close();
    const file = `${OUT}/phone-${n}.webm`;
    renameSync(await video.path(), file);
    meta.phones[n] = { file, start: starts[n] };
  }
  writeFileSync(`${OUT}/phones.json`, JSON.stringify(meta, null, 2));
  console.log(`filmed ${GAME}: ${Object.keys(phones).join(', ')}${note ? `; ${note}` : ''}`);
} finally {
  await browser.close();
}
