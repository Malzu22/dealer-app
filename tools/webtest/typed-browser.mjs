// The typed-in check in a real browser (Chromium): real typing, a real page reload, and the real print to PDF.
// Run: node tools/webtest/typed-browser.mjs   (PDFs and pictures go to tools/webtest/shots). See typed-core.mjs.
import { chromium } from 'playwright';
import fs from 'node:fs';
import path from 'node:path';
import { run, readPrinted, DEALS } from './typed-core.mjs';
const HERE = path.dirname(new URL(import.meta.url).pathname), WEB = path.join(HERE, '../../web'), SHOTS = path.join(HERE, 'shots'), errors = [];
fs.mkdirSync(SHOTS, { recursive: true });
let fails = 0; const check = (ok, m) => { console.log((ok ? 'PASS ' : 'FAIL ') + m); if (!ok) fails++; };
const TYPES = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json', '.svg': 'image/svg+xml', '.png': 'image/png', '.woff2': 'font/woff2', '.ttf': 'font/ttf' };
const browser = await chromium.launch(), ctx = await browser.newContext({ viewport: { width: 1360, height: 950 } });
await ctx.route('**/*', route => {
  const u = new URL(route.request().url()); if (u.hostname !== 'dealer.test') return route.abort();
  if (u.pathname === '/js/firebase-config.js') return route.fulfill({ contentType: 'text/javascript', body: 'export const FIREBASE_CONFIG = null;' }); // never the live project
  if (u.pathname === '/__/firebase/init.json') return route.fulfill({ contentType: 'application/json', body: '{"projectId":"test"}' });
  if (u.pathname === '/vendor/firebase.js') return route.fulfill({ contentType: 'text/javascript', body: fs.readFileSync(path.join(HERE, 'mockfirebase.js')) });
  let f = path.join(WEB, u.pathname); if (!fs.existsSync(f) || fs.statSync(f).isDirectory()) f = path.join(WEB, 'index.html');
  route.fulfill({ contentType: TYPES[path.extname(f)] || 'application/octet-stream', body: fs.readFileSync(f) });
});
const page = await ctx.newPage(); page.on('pageerror', e => errors.push(e.message)); page.on('dialog', d => d.accept()); page.setDefaultTimeout(8000);
const wait = (ms = 60) => page.waitForTimeout(ms), windows = () => page.locator('.modal-back').count();
const top = async s => (await windows()) ? page.locator('.modal-back').last().locator(s) : page.locator('#app ' + s);
const shot = n => page.screenshot({ path: path.join(SHOTS, n + '.png') });
const pdf = async n => { await page.evaluate(() => Promise.all([...document.querySelectorAll('.pf-view img')].map(i => i.decode().catch(() => {})))); await page.pdf({ path: path.join(SHOTS, n + '.pdf'), preferCSSPageSize: true, printBackground: true }); };
const closeAll = async () => { while (await windows()) { await page.locator('.modal-back').last().locator('[data-close]').first().click(); await wait(30); } };
let forms = 0;
const ui = {
  async start(o) { await page.goto('https://dealer.test/'); await page.evaluate(() => localStorage.clear()); await page.reload(); await page.click('text=Continue with Google'); await page.waitForSelector('#make'); await ui.fill(o); await page.click('#make'); await page.waitForSelector('.shell'); await wait(200); },
  async go(h) { await page.evaluate(x => { location.hash = '#/' + x; }, h); await wait(120); },
  async click(s) { await (await top(s)).first().click(); await wait(); },
  async fill(o) {
    for (const [k, v] of Object.entries(o)) {
      const i = (await top(`[name="${k}"]`)).first();
      await i.evaluate(e => { const d = e.closest('details'); if (d && !d.open) d.open = true; });
      if (await i.evaluate(e => e.tagName) === 'SELECT') await i.selectOption(v);
      else if (await i.evaluate(e => ['date', 'number'].includes(e.type) || e.tagName === 'TEXTAREA')) await i.fill(v);
      else { await i.fill(''); await i.pressSequentially(v); } // one key at a time, as a person types
    }
  },
  async choose(n, t) { const s = (await top(`[name="${n}"]`)).first(), v = await s.evaluate((e, t) => [...e.options].find(o => o.textContent.includes(t))?.value, t); if (!v) throw new Error('not in the list: ' + t); await s.selectOption(v); await wait(); },
  async save() { if (await windows() && ++forms) await shot('60-typed-' + String(forms).padStart(2, '0')); await ui.click('#save'); await wait(200); if (await windows()) throw new Error('did not save: ' + await page.locator('.toast').allTextContents()); },
  async reload() { await page.reload(); if (await page.locator('text=Continue with Google').count()) await page.click('text=Continue with Google'); await page.waitForSelector('.shell'); await wait(300); },
  async open(where, t) { await closeAll(); await ui.go('dashboard'); await ui.go(where); await page.locator('#main tr.click', { hasText: t }).first().click(); await wait(150); },
  openDeal: t => ui.open('deals', t), openCustomer: t => ui.open('customers', t),
  async value(n) { return (await top(`[name="${n}"]`)).first().inputValue(); },
  async pay(n) { await ui.click('#money'); await wait(150); await ui.fill({ kind: 'down', amount: n, method: 'cash' }); await ui.click('#madd'); await wait(200); await ui.click('[data-close]'); },
  async offered() {
    await ui.click('#forms'); await wait(150); await ui.click('#go'); await wait(200); await pdf('typed-pack-' + (++packs)); await page.click('#pf-close'); // the pack the app picks for this deal
    await ui.click('#forms'); await ui.click('[data-t="lib"]'); const l = await (await top('[data-lk]:not([disabled])')).evaluateAll(a => a.map(i => i.dataset.lk)); await ui.click('[data-close]'); return l;
  },
  async printed(k) { await ui.click('#forms'); await ui.click('[data-t="lib"]'); await (await top(`[data-lk="${k}"]`)).check(); await ui.click('#go'); await page.waitForSelector('.pf-view .pf-form'); const r = await page.evaluate(`(${readPrinted})(document)`); await page.click('#pf-close'); await wait(30); return r; },
};
let packs = 0;
try { await run(ui, check); } catch (e) { check(false, 'stopped: ' + (e.stack || e)); await shot('69-typed-stopped'); }
check(packs === DEALS.length, `printed the pack of all ${DEALS.length} typed deals to PDF`); check(!errors.length, 'no page errors ' + errors.join(' | ').slice(0, 800));
await browser.close(); console.log(fails ? `\n${fails} FAILED` : '\nTYPED CHECK IN A REAL BROWSER PASSED'); process.exit(fails ? 1 : 0);
