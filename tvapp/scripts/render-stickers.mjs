#!/usr/bin/env node
// Renders the redesign's sticker art (D34) from the locked design into the app's drawables:
//   logo_<art>_stacked.png, logo_<art>_line.png  (from docs/design/logos/logos.json)
//   preview_<art>.png                           (the launcher's "moment of play" blobs, from docs/design/prototype.html)
// Run after changing a logo or a preview in docs/design:  node tvapp/scripts/render-stickers.mjs
// Needs Playwright with Chromium and network access to Google Fonts (the logos' typefaces).
import { createRequire } from 'node:module';
// CommonJS require finds a globally installed Playwright, which an ESM import would not.
const { chromium } = createRequire(import.meta.url)('playwright');
import { readFileSync, mkdirSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
const out = join(root, 'tvapp/app/src/main/res/drawable-nodpi');
mkdirSync(out, { recursive: true });

// Design key -> drawable name, in the prototype's wall order.
const ART = [
  ['FakeOut', 'fake_out'], ['HeadsUp', 'heads_up'], ['MostLikely', 'most_likely'], ['DoodleDash', 'doodle_dash'],
  ['QuipClash', 'quip_clash'], ['MixedSignals', 'mixed_signals'], ['Trivia', 'trivia'], ['Wavelength', 'wavelength'],
];
const FONTS = 'https://fonts.googleapis.com/css2?family=Archivo+Black&family=Bangers&family=Bungee&family=Fredoka:wght@700'
  + '&family=Luckiest+Guy&family=Pacifico&family=Permanent+Marker&family=Righteous&family=Shrikhand&family=Titan+One&display=swap';
// Logo size in design px (the art is drawn at 1.5x of this). Big enough for the game page's hero.
const SIZE = { stacked: 96, line: 120 };

const browser = await chromium.launch();
// 1.5x: the TV draws the 1280-wide design at 1920 px, so this is 1:1 on screen.
const page = await browser.newPage({ deviceScaleFactor: 1.5 });

// Logos: one transparent page per logo and layout.
const logos = JSON.parse(readFileSync(join(root, 'docs/design/logos/logos.json'), 'utf8'));
for (const [key, name] of ART) {
  for (const layout of ['stacked', 'line']) {
    const html = logos[key][layout].replaceAll('${s}', String(SIZE[layout])).replaceAll('${t}', '0');
    await page.setContent(`<!doctype html><link href="${FONTS}" rel="stylesheet"><style>html,body{margin:0;background:transparent}#l{display:inline-block;padding:4px}</style><div id="l">${html}</div>`);
    await page.evaluate(() => document.fonts.ready);
    await page.waitForTimeout(150);
    await page.locator('#l').screenshot({ path: join(out, `logo_${name}_${layout}.png`), omitBackground: true });
  }
}

// Previews: the prototype's blob for each game, on a transparent page, animations stopped.
await page.setViewportSize({ width: 1400, height: 1000 });
await page.goto(pathToFileURL(join(root, 'docs/design/prototype.html')).href);
await page.evaluate(() => document.fonts.ready);
await page.addStyleTag({ content: `*,*::before,*::after{animation:none!important;transition:none!important}
  html,body,main,.screen,.stage,.view{background:transparent!important}
  .sun,#confetti,.tv{background:transparent!important}
  #home>:not(#cast){visibility:hidden!important}
  .draw path{stroke-dashoffset:0!important}
  .tv{padding:0!important;box-shadow:none!important}.screen{width:1280px!important;height:720px!important}#stage{transform:none!important}` });
for (let i = 0; i < ART.length; i++) {
  if (i) await page.keyboard.press('ArrowRight');
  await page.waitForTimeout(250);
  // The blob's tilt and its drop edge reach past its box: grab a little margin around it.
  const r = await page.locator('#cast').boundingBox();
  await page.screenshot({ path: join(out, `preview_${ART[i][1]}.png`), omitBackground: true,
    clip: { x: r.x - 10, y: r.y - 10, width: r.width + 20, height: r.height + 24 } });
}
await browser.close();
console.log(`Wrote ${ART.length * 3} images to ${out}`);
