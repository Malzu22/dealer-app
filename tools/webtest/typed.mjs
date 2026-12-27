// The typed-in check without a browser: node tools/webtest/typed.mjs. See typed-core.mjs.
import { JSDOM, VirtualConsole } from 'jsdom';
import fs from 'node:fs';
import path from 'node:path';
import { registerHooks } from 'node:module';
import { pathToFileURL } from 'node:url';
import { run, readPrinted } from './typed-core.mjs';
const HERE = path.dirname(new URL(import.meta.url).pathname), WEB = path.join(HERE, '../../web'), errors = [];
let fails = 0; const check = (ok, m) => { console.log((ok ? 'PASS ' : 'FAIL ') + m); if (!ok) fails++; };
const vc = new VirtualConsole(); vc.on('jsdomError', e => { if (!/not implemented/i.test(e.message)) errors.push(e.message); });
const w = new JSDOM(fs.readFileSync(path.join(WEB, 'index.html'), 'utf8').replace(/<script type="module".*?<\/script>/, ''), { url: 'https://dealer.test/', pretendToBeVisual: true, virtualConsole: vc }).window;
const G = (k, v) => Object.defineProperty(globalThis, k, { value: v, configurable: true, writable: true });
for (const k of ['document', 'location', 'history', 'localStorage', 'sessionStorage', 'navigator', 'MutationObserver', 'HTMLElement', 'Event', 'KeyboardEvent']) G(k, w[k]);
G('window', w); G('confirm', () => true); w.confirm = globalThis.confirm; w.scrollTo = () => {}; w.print = () => {};
G('fetch', async u => String(u).startsWith('file:') ? new Response(fs.readFileSync(new URL(u))) : new Response('', { status: 503 }));
process.on('unhandledRejection', e => errors.push(String(e?.stack || e)));
const mock = pathToFileURL(path.join(HERE, 'mockfirebase.js')).href;
registerHooks({ resolve: (s, c, next) => s.endsWith('vendor/firebase.js') ? { url: mock, shortCircuit: true } : next(s, c) });
const L = await import(pathToFileURL(path.join(WEB, 'js/logic.js')).href);
for (const k of new Set([...L.VEHICLE_FIELDS, ...L.CUSTOMER_FIELDS, ...L.DEAL_FIELDS, 'pw', 'slug', 'email', 'role', 'amount', 'late_fee'])) if (!(k in w.HTMLFormElement.prototype)) Object.defineProperty(w.HTMLFormElement.prototype, k, { get() { return this.elements.namedItem(k) || undefined; } });
await import(pathToFileURL(path.join(WEB, 'js/app.js')).href);
const wait = (ms = 40) => new Promise(r => setTimeout(r, ms)), $$ = (s, el = w.document) => [...el.querySelectorAll(s)], top = () => $$('.modal-back').at(-1) || w.document;
const find = s => $$(s, top())[0], put = (i, v) => { i.value = v; if (i.value !== String(v)) throw new Error(`${i.name} did not take ${v}`); i.dispatchEvent(new w.Event('input', { bubbles: true })); i.dispatchEvent(new w.Event('change', { bubbles: true })); };
const ui = {
  async start(o) { await wait(); const F = await import(mock); await F.signInWithPopup(); await wait(); await ui.fill(o); find('#make').click(); await wait(80); },
  async go(h) { w.location.hash = '#/' + h; await wait(); },
  async click(s) { find(s).click(); await wait(); },
  async fill(o) { for (const [k, v] of Object.entries(o)) { const i = find(`[name="${k}"]`); if (!i || i.type === 'hidden') throw new Error('no box for ' + k); put(i, v); } await wait(); },
  async choose(n, t) { const s = find(`[name="${n}"]`), o = [...s.options].find(x => x.textContent.includes(t)); if (!o) throw new Error('not in the list: ' + t); put(s, o.value); await wait(); },
  async save() { find('#save').click(); await wait(80); if ($$('.modal-back').length) throw new Error('did not save: ' + (w.document.querySelector('.toast')?.textContent || '')); },
  async reload() { await ui.go('dashboard'); },
  async open(page, t) { while ($$('.modal-back').length) { $$('[data-close]', top())[0].click(); await wait(10); } await ui.go('dashboard'); await ui.go(page); const r = $$('#main tr.click').find(x => x.textContent.includes(t)); if (!r) throw new Error('not listed: ' + t); r.click(); await wait(); },
  openDeal: t => ui.open('deals', t), openCustomer: t => ui.open('customers', t),
  async value(n) { return find(`[name="${n}"]`)?.value; },
  async pay(n) { await ui.click('#money'); await wait(60); await ui.fill({ kind: 'down', amount: n, method: 'cash' }); await ui.click('#madd'); await wait(80); await ui.click('[data-close]'); if ($$('.modal-back').length !== 1) throw new Error('money window: ' + top().textContent.slice(0, 200)); },
  async offered() { await ui.click('#forms'); await ui.click('[data-t="lib"]'); const l = $$('[data-lk]:not([disabled])', top()).map(i => i.dataset.lk); await ui.click('[data-close]'); return l; },
  async printed(k) { await ui.click('#forms'); await ui.click('[data-t="lib"]'); const i = find(`[data-lk="${k}"]`); i.checked = true; i.dispatchEvent(new w.Event('change', { bubbles: true })); await ui.click('#go'); const r = readPrinted(w.document); w.document.querySelector('#pf-close').click(); await wait(10); return r; },
};
try { await run(ui, check); } catch (e) { check(false, 'stopped: ' + (e.stack || e)); }
check(!errors.length, 'no page errors ' + errors.join(' | ').slice(0, 800));
console.log(fails ? `\n${fails} FAILED` : '\nTYPED CHECK PASSED'); process.exit(fails ? 1 : 0);
