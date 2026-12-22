#!/usr/bin/env node
// Renders the launcher's UI sounds (D34) from the synth the owner approved in
// docs/design/prototype.html into res/raw OGG files:
//   sfx_move_0..7 (the bubblegum "bloop", one rising note per game), sfx_ok, sfx_back, sfx_open, sfx_close.
// Run after changing a sound:  node tvapp/scripts/render-sounds.mjs   (needs Playwright and ffmpeg)
import { createRequire } from 'node:module';
import { writeFileSync, mkdirSync, rmSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
const { chromium } = createRequire(import.meta.url)('playwright');

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
const out = join(root, 'tvapp/app/src/main/res/raw');
mkdirSync(out, { recursive: true });
const RATE = 44100;

const browser = await chromium.launch();
const page = await browser.newPage();
// The same voices as the prototype, rendered offline.
const renders = await page.evaluate(async (RATE) => {
  async function render(seconds, draw) {
    const a = new OfflineAudioContext(1, Math.ceil(RATE * seconds), RATE);
    draw(a);
    return Array.from((await a.startRendering()).getChannelData(0));
  }
  function tone(a, f1, f2, dur, type, vol, delay = 0) {
    const t0 = delay, o = a.createOscillator(), g = a.createGain();
    o.type = type; o.frequency.setValueAtTime(f1, t0); o.frequency.exponentialRampToValueAtTime(f2, t0 + dur);
    g.gain.setValueAtTime(0.0001, t0); g.gain.exponentialRampToValueAtTime(vol, t0 + 0.012); g.gain.exponentialRampToValueAtTime(0.0001, t0 + dur);
    o.connect(g).connect(a.destination); o.start(t0); o.stop(t0 + dur + 0.02);
  }
  function bloop(a, base) {
    const t0 = 0, o = a.createOscillator(), o2 = a.createOscillator(), g = a.createGain(), g2 = a.createGain(),
      lf = a.createOscillator(), lg = a.createGain(), f = a.createBiquadFilter();
    f.type = 'lowpass'; f.frequency.value = 2600; o.type = 'sine'; o2.type = 'triangle';
    o.frequency.setValueAtTime(base * 0.55, t0); o.frequency.exponentialRampToValueAtTime(base * 1.5, t0 + 0.045); o.frequency.exponentialRampToValueAtTime(base, t0 + 0.16);
    o2.frequency.setValueAtTime(base * 1.1, t0); o2.frequency.exponentialRampToValueAtTime(base * 3, t0 + 0.045); o2.frequency.exponentialRampToValueAtTime(base * 2, t0 + 0.16);
    lf.frequency.value = 16; lg.gain.value = base * 0.05; lf.connect(lg); lg.connect(o.frequency);
    g.gain.setValueAtTime(0.0001, t0); g.gain.exponentialRampToValueAtTime(0.22, t0 + 0.02); g.gain.exponentialRampToValueAtTime(0.0001, t0 + 0.24);
    g2.gain.setValueAtTime(0.0001, t0); g2.gain.exponentialRampToValueAtTime(0.05, t0 + 0.02); g2.gain.exponentialRampToValueAtTime(0.0001, t0 + 0.12);
    o.connect(g); o2.connect(g2); g.connect(f); g2.connect(f); f.connect(a.destination);
    [o, o2, lf].forEach((x) => { x.start(t0); x.stop(t0 + 0.27); });
  }
  const STEPS = [1, 1.125, 1.26, 1.335, 1.5, 1.68, 1.89, 2];
  const r = {};
  for (let i = 0; i < 8; i++) r[`sfx_move_${i}`] = await render(0.3, (a) => bloop(a, 392 * STEPS[i]));
  r.sfx_ok = await render(0.4, (a) => { tone(a, 523, 523, 0.12, 'triangle', 0.16); tone(a, 784, 784, 0.16, 'triangle', 0.14, 0.07); tone(a, 1046, 1046, 0.2, 'sine', 0.08, 0.13); });
  r.sfx_back = await render(0.2, (a) => tone(a, 620, 330, 0.14, 'triangle', 0.15));
  r.sfx_open = await render(0.35, (a) => [392, 523, 659, 784].forEach((f, i) => tone(a, f, f * 1.01, 0.14, 'triangle', 0.11, i * 0.05)));
  r.sfx_close = await render(0.3, (a) => [659, 523, 392].forEach((f, i) => tone(a, f, f * 0.99, 0.12, 'triangle', 0.1, i * 0.05)));
  return r;
}, RATE);
await browser.close();

function wav(samples) {
  const b = Buffer.alloc(44 + samples.length * 2);
  b.write('RIFF', 0); b.writeUInt32LE(36 + samples.length * 2, 4); b.write('WAVE', 8); b.write('fmt ', 12);
  b.writeUInt32LE(16, 16); b.writeUInt16LE(1, 20); b.writeUInt16LE(1, 22); b.writeUInt32LE(RATE, 24);
  b.writeUInt32LE(RATE * 2, 28); b.writeUInt16LE(2, 32); b.writeUInt16LE(16, 34); b.write('data', 36); b.writeUInt32LE(samples.length * 2, 40);
  samples.forEach((s, i) => b.writeInt16LE(Math.max(-32768, Math.min(32767, Math.round(s * 32767))), 44 + i * 2));
  return b;
}
for (const [name, samples] of Object.entries(renders)) {
  const tmp = join(out, `${name}.wav`);
  writeFileSync(tmp, wav(samples));
  execFileSync('ffmpeg', ['-loglevel', 'error', '-y', '-i', tmp, '-c:a', 'libvorbis', '-q:a', '5', join(out, `${name}.ogg`)]);
  rmSync(tmp);
}
console.log(`Wrote ${Object.keys(renders).length} sounds to ${out}`);
