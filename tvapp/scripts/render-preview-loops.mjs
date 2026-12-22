#!/usr/bin/env node
// Renders the launcher's living "moment of play" previews (D34) from docs/design/prototype.html
// into the app as seamless loops: res/raw/preview_<art>_loop.webp (animated WebP, same size and
// framing as the still drawable-nodpi/preview_<art>.png, which stays as the fallback).
// Every preview motion in the prototype repeats within LOOP_MS, so frame 0 follows the last.
// Run after changing a preview in docs/design:  node tvapp/scripts/render-preview-loops.mjs
// Needs Playwright with Chromium, ffmpeg with libwebp, and network access to Google Fonts.
import { createRequire } from 'node:module';
const { chromium } = createRequire(import.meta.url)('playwright');
import { mkdirSync, mkdtempSync, rmSync, statSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
const out = join(root, 'tvapp/app/src/main/res/raw');
mkdirSync(out, { recursive: true });
const ART = ['fake_out', 'heads_up', 'most_likely', 'doodle_dash', 'quip_clash', 'mixed_signals', 'trivia', 'wavelength'];
const LOOP_MS = 4800;
const FPS = 20;
const frames = LOOP_MS * FPS / 1000;

const browser = await chromium.launch();
const page = await browser.newPage({ deviceScaleFactor: 1.5 });
await page.setViewportSize({ width: 1400, height: 1000 });
await page.goto(pathToFileURL(join(root, 'docs/design/prototype.html')).href);
await page.evaluate(() => document.fonts.ready);
// As for the stills (render-stickers.mjs), but the blob's own animations keep running.
await page.addStyleTag({ content: `*:not(#cast *),*:not(#cast *)::before,*:not(#cast *)::after{animation:none!important}
  *,*::before,*::after{transition:none!important}
  html,body,main,.screen,.stage,.view{background:transparent!important}
  .sun,#confetti,.tv{background:transparent!important}
  #home>:not(#cast){visibility:hidden!important}
  .tv{padding:0!important;box-shadow:none!important}.screen{width:1280px!important;height:720px!important}#stage{transform:none!important}` });

for (let i = 0; i < ART.length; i++) {
  if (i) await page.keyboard.press('ArrowRight');
  await page.waitForTimeout(300);
  const r = await page.locator('#cast').boundingBox();
  const clip = { x: r.x - 10, y: r.y - 10, width: r.width + 20, height: r.height + 24 };
  const dir = mkdtempSync(join(tmpdir(), 'preview-'));
  await page.evaluate(() => document.querySelectorAll('#cast').forEach(c => c.getAnimations({ subtree: true }).forEach(a => a.pause())));
  for (let f = 0; f < frames; f++) {
    const t = f * 1000 / FPS;
    await page.evaluate((t) => document.querySelector('#cast').getAnimations({ subtree: true }).forEach(a => { a.currentTime = t; }), t);
    await page.screenshot({ path: join(dir, `f${String(f).padStart(3, '0')}.png`), omitBackground: true, clip });
  }
  const file = join(out, `preview_${ART[i]}_loop.webp`);
  execFileSync('ffmpeg', ['-v', 'error', '-y', '-framerate', String(FPS), '-i', join(dir, 'f%03d.png'),
    '-c:v', 'libwebp_anim', '-lossless', '0', '-quality', '70', '-compression_level', '6', '-loop', '0', '-pix_fmt', 'yuva420p', file]);
  rmSync(dir, { recursive: true });
  console.log(`${file} (${Math.round(statSync(file).size / 1024)} KB)`);
}
await browser.close();
