// Stand-in launcher logic. This JS file deliberately also contains the placeholder
// "ws://dijo-relay-placeholder.invalid:7330": the server rewrites HTML only (as proven in
// S1), so this string must arrive unchanged; the test suite checks that.
const $ = (id) => document.getElementById(id);
$('origin').textContent = location.origin + '/';
$('join').textContent = location.origin + '/play/';
$('relay').textContent = window.__RELAY__;
$('secure').textContent = String(window.isSecureContext);
$('ua').textContent = navigator.userAgent;
try { localStorage.setItem('dijo-test', '1'); $('storage').textContent = 'ok'; } catch (e) { $('storage').textContent = 'FAILED ' + e; }

$('btn-ws').onclick = () => {
  $('ws').textContent = 'connecting…';
  const ws = new WebSocket(window.__RELAY__);
  const t = setTimeout(() => { $('ws').textContent = 'timeout'; $('ws').className = 'bad'; ws.close(); }, 5000);
  ws.onopen = () => { clearTimeout(t); $('ws').textContent = 'OPEN ' + window.__RELAY__; $('ws').className = 'ok'; setTimeout(() => ws.close(), 1000); };
  ws.onerror = () => { clearTimeout(t); $('ws').textContent = 'error'; $('ws').className = 'bad'; };
};

$('btn-beep').onclick = () => {
  const ctx = new AudioContext(); const o = ctx.createOscillator();
  o.connect(ctx.destination); o.start(); setTimeout(() => o.stop(), 300);
};

// D-pad: arrows move focus between the buttons/links (a real launcher does its own focus).
const focusables = () => [...document.querySelectorAll('nav button, nav a')];
document.addEventListener('keydown', (e) => {
  $('key').textContent = `${e.key} (keyCode ${e.keyCode})`;
  const list = focusables(); const i = list.indexOf(document.activeElement);
  if (e.key === 'ArrowRight' || e.key === 'ArrowDown') { list[(i + 1) % list.length].focus(); e.preventDefault(); }
  if (e.key === 'ArrowLeft' || e.key === 'ArrowUp') { list[(i - 1 + list.length) % list.length].focus(); e.preventDefault(); }
});
