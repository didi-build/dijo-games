// Renders the TV home-screen banner (320x180 dp, drawn at xhdpi: 640x360 px) in the sunny
// style (D40): cream ground, sun blobs, confetti, the dijo wordmark with its pink pop shadow and
// three outlined characters. Uses the phone's avatar.js and bundled fonts, so the banner matches
// the app exactly.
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
#b { position: relative; width: 640px; height: 360px; overflow: hidden; background: #fff4d6; color: #1b1530; }
#b > div { position: absolute; }
.word { left: 48px; top: 84px; }
.word b { display: block; font: 900 148px/0.9 Nunito, sans-serif; letter-spacing: -0.04em; text-shadow: 10px 10px 0 #ff8fc7; }
.word span { display: block; margin: 14px 0 0 8px; font: 900 30px/1 Nunito, sans-serif; letter-spacing: .18em; color: #5b2be0; }
.blob { border-radius: 50%; }
.dot { width: 14px; height: 14px; border-radius: 50%; }
.bar { width: 10px; height: 34px; border-radius: 6px; }
</style><script>${avatarJs}</script></head><body><div id="b">
<div class="blob" style="right:-60px;bottom:-90px;width:420px;height:360px;background:#ffd23f"></div>
<div class="blob" style="left:-80px;top:-90px;width:260px;height:220px;background:#ffe27a"></div>
<div class="bar" style="left:66px;top:62px;background:#8bc34a;transform:rotate(40deg)"></div>
<div class="bar" style="left:42px;top:150px;background:#5b2be0;transform:rotate(15deg)"></div>
<div class="bar" style="left:368px;top:88px;background:#5eead4;transform:rotate(25deg)"></div>
<div class="dot" style="left:484px;top:12px;background:#ff5d73"></div>
<div class="dot" style="left:204px;top:272px;background:#5b2be0"></div>
<div class="dot" style="left:300px;top:40px;background:#ff8a3d"></div>
<div class="word"><b>dijo</b><span>GAMES</span></div>
<div style="right:150px;bottom:6px;transform:rotate(-8deg)" id="c1"></div>
<div style="right:24px;bottom:12px;transform:rotate(7deg)" id="c2"></div>
<div style="right:82px;bottom:104px" id="c3"></div>
</div>
<script>
const A = window.dijoAvatar, INK = '#1b1530';
document.getElementById('c1').innerHTML = A.avatar({ color: 'mint', shape: 'ghost', face: 'silly' }, 118, 'all', INK);
document.getElementById('c2').innerHTML = A.avatar({ color: 'mango', shape: 'cat', face: 'wink' }, 124, 'all', INK);
document.getElementById('c3').innerHTML = A.avatar({ color: 'iris', shape: 'round', face: 'happy' }, 132, 'all', INK);
</script></body></html>`;

const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 640, height: 360 } });
await page.setContent(html);
await page.evaluate(() => document.fonts.ready);
await page.locator('#b').screenshot({ path: join(out, 'banner.png') });
await browser.close();
console.log('wrote', join(out, 'banner.png'));
