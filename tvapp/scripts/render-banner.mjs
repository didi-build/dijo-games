// Renders the TV home-screen banner (320x180 dp, drawn at xhdpi: 640x360 px) from the design
// canvas's "TV home banner": night background, the dijo wordmark, three characters. Uses the
// phone's avatar.js and bundled fonts, so the banner matches the app exactly.
//
//   node tvapp/scripts/render-banner.mjs   (writes app/src/main/res/drawable-xhdpi/banner.png)
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { mkdirSync, readFileSync } from 'node:fs';

const { chromium } = createRequire(import.meta.url)('playwright');
const tvapp = join(dirname(fileURLToPath(import.meta.url)), '..');
const phone = join(tvapp, 'phone');
const out = join(tvapp, 'app/src/main/res/drawable-xhdpi');
mkdirSync(out, { recursive: true });

const font = readFileSync(join(phone, 'fonts/nunito-latin.woff2')).toString('base64');
const avatarJs = readFileSync(join(phone, 'avatar.js'), 'utf8');
const html = `<!doctype html><html><head><meta charset="utf-8"><style>
@font-face { font-family: Nunito; src: url(data:font/woff2;base64,${font}) format("woff2"); font-weight: 200 1000; }
html, body { margin: 0; }
#b { position: relative; width: 640px; height: 360px; overflow: hidden; color: #f4f7fa;
  background: radial-gradient(420px 300px at 78% 70%, rgba(142,140,255,.34), transparent 65%), radial-gradient(360px 260px at 10% 10%, rgba(77,163,255,.16), transparent 60%), #06080c; }
.word { position: absolute; left: 52px; top: 50%; transform: translateY(-50%); display: flex; flex-direction: column; gap: 4px; }
.word b { font: 900 148px/0.9 Nunito, sans-serif; letter-spacing: -0.04em; }
.word span { padding-left: 6px; font: 900 30px/1 Nunito, sans-serif; letter-spacing: .18em; color: #b6b5ff; }
.crew { position: absolute; right: 28px; bottom: -22px; width: 250px; height: 260px; }
.crew > div { position: absolute; }
</style><script>${avatarJs}</script></head><body><div id="b">
<div class="word"><b>dijo</b><span>GAMES</span></div>
<div class="crew">
  <div style="left:0;bottom:0;transform:rotate(-8deg)" id="c1"></div>
  <div style="right:0;bottom:4px;transform:rotate(7deg)" id="c2"></div>
  <div style="left:62px;bottom:74px" id="c3"></div>
</div></div>
<script>
const A = window.dijoAvatar;
document.getElementById('c1').innerHTML = A.avatar({ color: 'mint', shape: 'ghost', face: 'silly' }, 118);
document.getElementById('c2').innerHTML = A.avatar({ color: 'mango', shape: 'cat', face: 'wink' }, 124);
document.getElementById('c3').innerHTML = A.avatar({ color: 'iris', shape: 'round', face: 'happy' }, 132);
</script></body></html>`;

const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 640, height: 360 } });
await page.setContent(html);
await page.evaluate(() => document.fonts.ready);
await page.locator('#b').screenshot({ path: join(out, 'banner.png') });
await browser.close();
console.log('wrote', join(out, 'banner.png'));
