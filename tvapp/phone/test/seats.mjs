import { createRequire } from 'node:module';
const { chromium } = createRequire(import.meta.url)('playwright');
// One laptop, several players: `?seat=N` gives each tab its own identity (for trying games alone).
const BASE = process.env.BASE || "http://127.0.0.1:8095";
const b = await chromium.launch(); const ctx = await b.newContext(); // ONE browser profile, shared storage
await fetch(BASE + '/__dev/close', { method: 'POST' }); // back to the launcher
const names = ['Tab A', 'Tab B', 'Tab C'];
const pages = [];
for (const [i, n] of names.entries()) {
  const p = await ctx.newPage(); await p.goto(`${BASE}/?seat=${i + 1}`);
  await p.fill('#name', n); await p.getByRole('button', { name: "That's me, join" }).click();
  await p.getByText(`You're here, ${n}`).waitFor({ timeout: 5000 }); pages.push(p);
}
for (const n of names.slice(1)) await pages[0].locator('.person', { hasText: n }).waitFor({ timeout: 5000 });
await pages[1].reload(); await pages[1].getByText("You're here, Tab B").waitFor({ timeout: 5000 });
console.log('PASS: 3 seats in one browser, each its own player; reload keeps the seat');
await b.close();
