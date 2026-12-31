// Click-through of the Dealer Desk website without a browser: the real app code runs in Node on jsdom,
// with the in-memory Firebase stand-in. It checks behavior and saved data, not how pages look (run.js does that).
// Run: node tools/webtest/dom.js
import { JSDOM, VirtualConsole } from 'jsdom';
import fs from 'node:fs';
import path from 'node:path';
import { createRequire, registerHooks } from 'node:module';
import { pathToFileURL } from 'node:url';

const HERE = path.dirname(new URL(import.meta.url).pathname), WEB = path.join(HERE, '../../web');
let fails = 0, count = 0, reloads = 0;
const check = (ok, msg) => { count++; console.log((ok ? 'PASS ' : 'FAIL ') + msg); if (!ok) fails++; };
const errors = [];
const vc = new VirtualConsole();
vc.on('jsdomError', e => { if (/navigation/i.test(e.message)) reloads++; else if (!/not implemented/i.test(e.message)) errors.push(e.message); });
const dom = new JSDOM(fs.readFileSync(path.join(WEB, 'index.html'), 'utf8').replace(/<script type="module".*?<\/script>/, ''), { url: 'https://dealer.test/', pretendToBeVisual: true, virtualConsole: vc });
const w = dom.window;
const G = (k, v) => Object.defineProperty(globalThis, k, { value: v, configurable: true, writable: true });
let online = true;
Object.defineProperty(w.navigator, 'onLine', { get: () => online, configurable: true });
Object.defineProperty(w.navigator, 'clipboard', { value: { writeText: async () => {} } });
for (const k of ['document', 'location', 'history', 'localStorage', 'sessionStorage', 'navigator', 'MutationObserver', 'HTMLElement', 'Event', 'KeyboardEvent']) G(k, w[k]);
G('window', w);
let dialogs = [], answer = true;
G('confirm', m => { dialogs.push(m); return typeof answer === 'function' ? answer(m) : answer; }); w.confirm = globalThis.confirm;
G('prompt', () => 'My pack'); w.scrollTo = () => {};
G('createImageBitmap', async () => ({ width: 1200, height: 900 }));
const downloads = [];
URL.createObjectURL = b => { downloads.push(b); return 'blob:x'; }; URL.revokeObjectURL = () => {};
w.HTMLCanvasElement.prototype.getContext = () => ({ fillRect() {}, drawImage() {} });
w.HTMLCanvasElement.prototype.toDataURL = function () { return 'data:image/jpeg;base64,' + Buffer.from(`${this.width}x${this.height}`).toString('base64'); };
w.HTMLAnchorElement.prototype.click = function () { if (!this.download) this.dispatchEvent(new w.MouseEvent('click', { bubbles: true, cancelable: true })); };
G('FileReader', class { readAsArrayBuffer(b) { b.arrayBuffer().then(r => { this.result = r; this.onload?.({ target: this }); }); } });
const realFetch = globalThis.fetch;
G('fetch', async u => {
  u = String(u);
  if (u.startsWith('file:')) return new Response(fs.readFileSync(new URL(u)));
  if (u.startsWith('data:')) return realFetch(u);
  if (u.includes('vpic.nhtsa.dot.gov')) return Response.json({ Results: [{ ModelYear: '2019', Make: 'MINI', Model: 'Cooper S', Trim: 'Hardtop', BodyClass: 'Hatchback', DisplacementL: '2.0', EngineCylinders: '4', FuelTypePrimary: 'Gasoline', ErrorCode: '0' }] });
  return new Response('', { status: 404 });
});
process.on('unhandledRejection', e => errors.push('unhandled: ' + (e?.stack || e)));
const mock = pathToFileURL(path.join(HERE, 'mockfirebase.js')).href;
registerHooks({ resolve: (s, c, next) => s.endsWith('vendor/firebase.js') ? { url: mock, shortCircuit: true } : next(s, c) });
const JSZip = createRequire(import.meta.url)(path.join(WEB, 'vendor/jszip.min.js')); w.JSZip = JSZip;
const cerr = console.error; console.error = (...a) => { if (!globalThis.__quiet) cerr(...a); };

const $ = (s, el = w.document) => el.querySelector(s), $$ = (s, el = w.document) => [...el.querySelectorAll(s)];
const wait = (ms = 30) => new Promise(r => setTimeout(r, ms));
const top = () => $$('.modal-back').at(-1);
const set = (n, v, el = top() || w.document) => { const i = $(`[name="${n}"]`, el); if (!i) throw new Error('no field ' + n); if (i.type === 'checkbox') i.checked = v; else i.value = v; i.dispatchEvent(new w.Event('input', { bubbles: true })); i.dispatchEvent(new w.Event('change', { bubbles: true })); };
const fill = (o, el) => { for (const [k, v] of Object.entries(o)) set(k, v, el); };
const click = async (s, el = w.document) => { const b = typeof s === 'string' ? $(s, el) : s; if (!b) throw new Error('nothing to click: ' + s); b.click(); await wait(); };
const go = async h => { w.location.hash = '#/' + h; await wait(40); };
const text = (el = w.document.body) => el.textContent.replace(/\s+/g, ' ');
const toast = () => $('.toast')?.textContent || '';
const fsAll = () => JSON.parse(w.localStorage.getItem('mockfs') || '{}');
const D = () => Object.keys(fsAll()).find(k => /^dealers\/[^/]+$/.test(k));
const rows = col => Object.entries(fsAll()).filter(([k]) => k.startsWith(`${D()}/${col}/`)).map(([k, d]) => ({ id: k.split('/').pop(), ...d }));
const row = (col, f) => rows(col).find(f);
/** Someone else's change, straight into the database. */
const other = async fn => { const m = fsAll(); fn(m, D()); w.localStorage.setItem('mockfs', JSON.stringify(m)); globalThis.__mock.notify(); await wait(); };
const openRow = async (page, t) => { await go(page); const tr = $$('#main tr.click').find(r => r.textContent.includes(t)); if (!tr) throw new Error(`no row ${t} on ${page}: ` + text($('#main')).slice(0, 300)); await click(tr); };
const formNames = id => [...new Set($$('input,select,textarea', $(id)).map(i => i.name).filter(Boolean))];

const L = await import(pathToFileURL(path.join(WEB, 'js/logic.js')).href);
// jsdom doesn't offer form.fieldname the way browsers do.
for (const k of new Set([...L.VEHICLE_FIELDS, ...L.CUSTOMER_FIELDS, ...L.DEAL_FIELDS, 'amount', 'late_fee', 'pw', 'pw2', 'slug', 'email', 'role']))
  if (!(k in w.HTMLFormElement.prototype)) Object.defineProperty(w.HTMLFormElement.prototype, k, { get() { return this.elements.namedItem(k) || undefined; } });
await import(pathToFileURL(path.join(WEB, 'js/app.js')).href);
await wait();
const T = globalThis.__mock;

// ---------- sign up, confirm email ----------
check(/Sign in/.test(text()), 'sign-in page shows');
await click('#swap'); $('#email').value = 'new@lot.test'; $('#pw').value = 'short'; $('#name').value = 'New Person'; await click('#go');
check(/at least 8/.test($('#err').textContent), 'a short password is refused');
$('#pw').value = 'long-enough'; await click('#go'); await wait();
check(T.mails === 1 && !!$('#verify'), 'signing up sends the confirmation email and explains it');
await click('#verified'); check(/isn't confirmed/.test($('#vmsg')?.textContent || ''), 'joining waits until the email is confirmed');
w.localStorage.setItem('mockfs', JSON.stringify({ 'invites/new@lot.test': { dealerId: 'Z', dealerName: 'Zed Autos', role: 'sales', at: 1 }, 'dealers/Z': { name: 'Zed Autos', ownerUid: 'z' } }));
T.verifyNext = true; await click('#verified'); await wait();
check(/Zed Autos invited you/.test(text()), 'after confirming, the invite shows');
await click('#join'); await wait(60);
check(/Zed Autos/.test($('.cl-name')?.textContent || ''), 'joined the dealership');
await go('settings'); check(!$('#backupcard') && !$('#deletedcard'), 'sales staff don\'t get backup or recently deleted');
await go('team'); check(!$('[data-role]'), 'sales staff can\'t change roles');
// the owner removes them while they're looking at the app
await other(m => { delete m['dealers/Z/members/u-newlottest']; });
await wait(40);
check(/no longer have access/.test(text()) && !$('.shell'), 'a removed person\'s screen closes');
check(T.cleared === true, 'and this device\'s copy is cleared');

// ---------- owner starts fresh ----------
w.localStorage.clear(); w.sessionStorage.clear(); w.location.hash = '#/dashboard'; await wait();
const F = await import(mock);
await F.signInWithPopup(); await wait();
fill({ name: 'Rush Motors', phone: '210-555-0100', city: 'San Antonio', zip: '78212' });
$('#make').click(); $('#make').click(); await wait(60);
check(Object.keys(fsAll()).filter(k => /^dealers\/[^/]+$/.test(k)).length === 1, 'double click makes one dealership');
check(/Rush Motors/.test($('.cl-name')?.textContent || ''), 'dashboard opens for the new dealership');
await go('settings'); await click($('[name=website]')); await wait(); await go('dashboard');

// ---------- every field on every form is kept ----------
const full = (names, special = {}) => { const o = {}; for (const n of names) { const i = $(`[name="${n}"]`, top()); if (!i || i.type === 'hidden') continue; o[n] = special[n] ?? (i.tagName === 'SELECT' ? ([...i.options].map(x => x.value).filter(Boolean).at(-1) || '') : i.type === 'number' ? String(7 + Object.keys(o).length) : i.type === 'date' ? '2026-12-0' + (1 + Object.keys(o).length % 9) : 'T ' + n); } return o; };
const kept = (saved, sent, skip = []) => Object.entries(sent).filter(([k, v]) => !skip.includes(k) && String(saved?.[k] ?? '') !== String(v)).map(([k, v]) => `${k}: sent ${v}, kept ${saved?.[k]}`);
await go('inventory'); await click('#add');
const vf = formNames('#vf'); check(vf.length > 25 && vf.every(n => L.VEHICLE_FIELDS.includes(n)), 'every car field can be saved' + vf.filter(n => !L.VEHICLE_FIELDS.includes(n)));
const car1 = full(vf, { vin: 'WMWXP7C55K2A12345', year: '2019', status: 'available', stock: '1001', price: '15900', special_price: '14900', cost: '11000', recon: '600' });
fill(car1); $('#save', top()).click(); $('#save', top()).click(); await wait(60);
check(rows('vehicles').length === 1, 'double click saves one car ' + toast());
let miss = kept(row('vehicles', () => true), car1, ['sold_date']); check(!miss.length, 'the saved car has every field that was typed ' + miss.join('; '));
check(!!row('vehicles', () => true).rev, 'saves carry the server time');
await go('customers'); await click('#add'); set('ctype', 'business');
const cf = formNames('#cf'); check(cf.every(n => L.CUSTOMER_FIELDS.includes(n)), 'every customer field can be saved' + cf.filter(n => !L.CUSTOMER_FIELDS.includes(n)));
const cus = full(cf, { ctype: 'business', status: 'lead', phone: '210-555-0101' }); fill(cus); await click('#save', top()); await wait(40);
miss = kept(row('customers', () => true), cus); check(!miss.length, 'the saved customer has every field that was typed ' + miss.join('; '));
await click('#add'); fill({ first: 'Ana', last: 'Lopez', phone: '210-555-0199' }); await click('#save', top()); await wait(40);
await go('deals'); await click('#add');
const df = formNames('#df'); check(df.every(n => L.DEAL_FIELDS.includes(n)), 'every deal field can be saved' + df.filter(n => !L.DEAL_FIELDS.includes(n)));
const biz = row('customers', c => c.ctype === 'business'), ana = row('customers', c => c.first === 'Ana'), mini = row('vehicles', () => true);
fill({ vehicle_id: mini.id, type: 'bhph' });
check($('[name=price]', top()).value === '14900', 'picking the car fills the special price');
const deal = full(df, { customer_id: biz.id, cobuyer_id: ana.id, vehicle_id: mini.id, type: 'bhph', stage: 'pending', price: '14900', term: '24', apr: '18', tax_rate: '6.25', inv_tax_rate: '0.2', trade_year: '2010', target_payment: '', trade_allowance: '500', cash_down: '1000', trade_vin: '1HGCM82633A004352', deal_no: '101' });
fill(deal); await click('#save', top()); await wait(60);
miss = kept(row('deals', () => true), deal, ['target_payment']); check(!miss.length, 'the saved deal has every field that was typed ' + miss.join('; '));
check(row('vehicles', () => true).status === 'pending' && row('customers', c => c.id === biz.id).status === 'active', 'the deal holds the car and moves the buyer to working');
await openRow('deals', '#101');
check($('[name=trade_make]', top()).value === 'T trade_make' && $('[name=cobuyer_id]', top()).value === ana.id && $('[name=title_fee]', top()).value === deal.title_fee, 'reopening the deal shows co-buyer, trade-in and fee lines');
await click('#forms', top()); check($$('.modal-back').length === 2 && /and Ana Lopez/.test(text(top())), 'print screen uses the co-buyer');
await click('[data-close]', top()); check($$('.modal-back').length === 1, 'closing a screen with nothing typed doesn\'t ask'); dialogs = [];

// ---------- unsaved typing ----------
set('notes', 'half typed'); answer = false;
w.document.dispatchEvent(new w.KeyboardEvent('keydown', { key: 'Escape' })); await wait();
check(dialogs.length === 1 && !!top(), 'Escape asks before losing typing');
top().dispatchEvent(new w.MouseEvent('mousedown', { bubbles: true })); check(dialogs.length === 2 && !!top(), 'clicking outside asks too');
await click('[data-close]', top()); check(dialogs.length === 3 && !!top(), 'Cancel asks too');
const bu = new w.Event('beforeunload', { cancelable: true }); w.dispatchEvent(bu); check(bu.defaultPrevented, 'leaving the page asks too');
answer = true; await click('[data-close]', top()); check(!top(), 'saying yes closes it'); dialogs = [];

// ---------- two people, one car ----------
await openRow('inventory', '#') .catch(() => {}); if (!top()) { await go('inventory'); await click($('#main tr.click')); }
await other((m, d) => { const k = `${d}/vehicles/${mini.id}`; m[k].price = 15000; m[k].color = 'Blue'; m[k].updated_by = 'Sam'; });
fill({ miles: '42000' }); await click('#save', top()); await wait(40);
let v = row('vehicles', x => x.id === mini.id); check(v.price === 15000 && v.color === 'Blue' && v.miles === 42000, 'saving one field keeps someone else\'s other changes'); check(!dialogs.length, 'and doesn\'t ask when nothing clashes');
await go('inventory'); await click($('#main tr.click'));
await other((m, d) => { Object.assign(m[`${d}/vehicles/${mini.id}`], { price: 13000, updated_by: 'Sam' }); });
answer = false; fill({ price: '14500', color: 'Red' }); await click('#save', top()); await wait(40);
v = row('vehicles', x => x.id === mini.id); check(/Sam changed this/.test(dialogs[0] || '') && v.price === 13000 && v.color === 'Red', 'a clash asks; Cancel keeps theirs and saves the rest'); answer = true; dialogs = [];

// ---------- offline and refused ----------
await go('inventory'); await click($('#main tr.click')); T.offline = true; online = false; w.dispatchEvent(new w.Event('offline'));
check(/You're offline/.test($('#notices').textContent), 'offline shows a message'); fill({ location: 'Row 9' });
$('#save', top()).click(); await wait(500); check(!top() && /Saved on this device/.test(toast()), 'saving offline finishes and says it will sync');
T.offline = false; online = true; w.dispatchEvent(new w.Event('online')); await wait(); check(!$('#notices').textContent, 'the message clears when back online');
await go('inventory'); await click($('#main tr.click')); globalThis.__quiet = true; T.deny = /\/vehicles\//; fill({ location: 'Row 1' }); await click('#save', top()); await wait(40);
check(!!top() && /your role at this dealership doesn't allow that/.test(toast()), 'a refused save keeps the form open and says why'); T.deny = null; globalThis.__quiet = false; await click('[data-close]', top()); dialogs = [];

// ---------- bad numbers and duplicates ----------
await click('#add'); fill({ make: 'Honda', model: 'Civic', year: '216', price: '-5', stock: '1002' }); await click('#save', top()); await wait();
check(!!top() && /model year/.test(toast()) && /negative/.test(toast()), 'impossible numbers are refused');
fill({ year: '2016', price: '8900', stock: '1001', vin: 'WMWXP7C55K2A12345' }); answer = false; await click('#save', top()); await wait();
check(/VIN .* already/.test(dialogs[0] || '') && /Stock number 1001/.test(dialogs[0]) && !!top(), 'duplicate VIN and stock number are flagged'); answer = true; dialogs = [];
fill({ vin: '', stock: '1002', status: 'available', title: 'missing' }); await click('#save', top()); await wait(50); const civic = row('vehicles', x => x.make === 'Honda'); check(!!civic && !dialogs.length, 'fixed car saves without a warning');

// ---------- deals and their cars ----------
await openRow('deals', '#101'); fill({ vehicle_id: civic.id }); await click('#save', top()); await wait(80);
check(row('vehicles', x => x.id === mini.id).status === 'available' && row('vehicles', x => x.id === civic.id).status === 'pending', 'switching the car frees the first one and holds the new one');
await click('#add'); fill({ customer_id: ana.id, vehicle_id: civic.id, deal_no: '101' }); answer = false; dialogs = []; await click('#save', top()); await wait();
check(/Deal number 101/.test(dialogs[0] || '') && /already on deal #101/.test(dialogs[0]), 'same deal number and a car on another deal are flagged'); answer = true; await click('[data-close]', top()); dialogs = [];
await openRow('deals', '#101'); fill({ stage: 'sold' }); await click('#save', top()); await wait(80); v = row('vehicles', x => x.id === civic.id);
check(v.status === 'sold' && !!v.sold_date && row('customers', c => c.id === biz.id).status === 'sold', 'a sold deal marks the car and buyer sold');
await openRow('deals', '#101'); dialogs = []; fill({ stage: 'cancelled' }); await click('#save', top()); await wait(80); v = row('vehicles', x => x.id === civic.id);
check(/undoes a sold deal/.test(dialogs[0] || '') && v.status === 'available' && !v.sold_date, 'cancelling a sold deal puts the car back in stock');
await openRow('deals', '#101'); fill({ stage: 'sold' }); await click('#save', top()); await wait(80);

// ---------- delete and bring back ----------
await openRow('inventory/sold', 'Civic'); dialogs = []; await click('#del', top()); await wait(60);
check(/on deal #101 \(Sold/.test(dialogs[0] || ''), 'deleting a car on a deal says so'); check(row('vehicles', x => x.id === civic.id).deleted > 0 && !/Civic/.test(text($('#main'))), 'a deleted car is hidden, not erased');
await go('deals'); check(/Civic/.test(text($('#main'))), 'its deal still shows the car');
await openRow('deals', '#101'); dialogs = []; await click('#del', top()); await wait(60); check(!rows('deals').some(d => !d.deleted), 'deal deleted');
check(row('vehicles', x => x.id === civic.id).status === 'available', 'deleting the deal releases the car');
await go('settings'); check(/Civic/.test($('#deletedcard').textContent) && /Deal 101/.test($('#deletedcard').textContent), 'both are in Recently deleted');
await click($$('[data-back]').find(b => b.dataset.back.startsWith('vehicles'))); await wait(60); await click($$('[data-back]').find(b => b.dataset.back.startsWith('deals'))); await wait(80);
v = row('vehicles', x => x.id === civic.id); check(!v.deleted && v.status === 'sold' && !row('deals', () => true).deleted, 'bringing them back puts the deal and the sold car back');

// ---------- website never lists deleted cars ----------
await go('website'); await click('#pub'); await wait(120); const slug = fsAll()[D()].slug;
const pub = () => Object.keys(fsAll()).filter(k => k.startsWith(`sites/${slug}/cars/`)).map(k => k.split('/').pop());
check(pub().includes(mini.id) && !pub().includes(civic.id), 'the website lists the car in stock, not the sold one'); dialogs = [];
await openRow('inventory/open', 'Cooper').catch(async () => { await go('inventory'); await click($$('.seg button').find(b => b.dataset.s === 'all')); await click($$('#main tr.click').find(t => t.dataset.v === mini.id)); });
await click('#del', top()); await wait(80); check(!pub().includes(mini.id), 'deleting a car takes it off the website');
await go('settings'); await click($$('[data-back]')[0]); await wait(120); check(pub().includes(mini.id), 'bringing it back republishes it');

// ---------- photos ----------
await go('inventory'); await click($$('.seg button').find(b => b.dataset.s === 'all')); await click($$('#main tr.click').find(t => t.dataset.v === mini.id));
const pic = n => new File([Buffer.from('p')], n + '.jpg', { type: 'image/jpeg' }); await $('#pf', top()).onchange({ target: { files: [pic(1), pic(2)] } }); await click('#save', top()); await wait(80);
v = row('vehicles', x => x.id === mini.id); const size = p => Buffer.from(p.thumb.split(',')[1], 'base64').toString(); check(v.photos.length === 2 && size(v.photos[0]) === '280x210' && size(v.photos[1]) === '140x105', 'main photo gets a large tile, the others small ones');
await click($$('#main tr.click').find(t => t.dataset.v === mini.id)); await click('[data-main]', top()); await click('#save', top()); await wait(80); v = row('vehicles', x => x.id === mini.id); check(size(v.photos[0]) === '280x210', 'making another photo the main one gives it a large tile');

// ---------- backup and restore ----------
await go('dashboard'); check(!$('#bkdue'), 'no backup nag on day one'); await other((m, d) => { m[d].created = Date.now() - 9 * 864e5; }); await go('settings'); await go('dashboard'); check(!!$('#bkdue'), 'the owner is reminded after a week without a backup');
await go('settings'); $('#bk').click(); await wait(400); check(downloads.length === 1 && /Saved 3 cars, 2 customers, 1 deals and 2 photos/.test($('#bkmsg').textContent), 'backup saved: ' + $('#bkmsg').textContent);
const file = downloads.pop(), before = fsAll(); await go('dashboard'); check(!$('#bkdue'), 'the reminder clears');
const zip = await JSZip.loadAsync(Buffer.from(await file.arrayBuffer())), js = JSON.parse(await zip.file('dealer-desk.json').async('string')); check(js.records.deals[Object.keys(js.records.deals)[0]].trade_make === 'T trade_make' && Object.keys(js.photos).length === 2 && !js.settings.ownerUid, 'the file has the records, settings and photos');
await other((m, d) => { for (const k of Object.keys(m)) if (new RegExp(`^${d}/(vehicles|customers|deals|photos)/`).test(k)) delete m[k]; }); await go('inventory'); check(!$('#main tr.click'), 'everything wiped (simulated disaster)');
await go('settings'); const rs = $('#rs'); Object.defineProperty(rs, 'files', { value: [file] }); rs.dispatchEvent(new w.Event('change')); await wait(300); check(/Bring back what's missing/.test(text(top())) && /Adds 6/.test(text(top())), 'restore shows what it would do first');
await click('#rgo', top()); await wait(300); const same = (a, b) => JSON.stringify(Object.entries(a).filter(([k]) => /\/(vehicles|customers|deals|photos)\//.test(k)).map(([k, x]) => { const { rev, updated, updated_by, ...y } = x; return [k, Object.entries(y).sort()]; }).sort()) === JSON.stringify(Object.entries(b).filter(([k]) => /\/(vehicles|customers|deals|photos)\//.test(k)).map(([k, x]) => { const { rev, updated, updated_by, ...y } = x; return [k, Object.entries(y).sort()]; }).sort());
check(same(before, fsAll()), 'restore brings back every record and photo exactly');

// ---------- phone import ----------
const phone = (over = {}) => ({ app: 'Dealer Desk', version: 1, vehicles: [{ id: 1, stock: 'A1001', vin: '1HGCM82633A004399', year: 2003, make: 'Honda', model: 'Accord', price: 5000, updated: 1000, ...over }], customers: [{ id: 1, first: 'Phone', last: 'Buyer', phone: '2105550155', updated: 1000 }], deals: [{ id: 1, deal_no: '1001', customer_id: 1, vehicle_id: 1, price: 5000, updated: 1000 }], notes: [{ id: 1, customer_id: 1, date: '2026-12-01', text: 'called' }] });
const imp = async j => { await go('settings'); const i = $('#imp'); i.onchange({ target: { files: [new File([JSON.stringify(j)], 'b.json')] } }); await wait(250); return $('#impmsg').textContent; };
let m1; check(/Added 1 car, 1 customer, 1 deal and 1 note/.test((m1 = await imp(phone()))), 'phone backup comes in: ' + m1);
let m2 = await imp(phone()); check(/Added 0 cars, 0 customers, 0 deals and 0 notes/.test(m2) && rows('vehicles').length === 4, 'importing it again adds nothing');
await other((m, d) => { const k = Object.keys(m).find(x => x.startsWith(d + '/vehicles/') && m[x].make === 'Honda' && m[x].model === 'Accord'); Object.assign(m[k], { price: 6500, updated: Date.now(), updated_by: 'Ana' }); });
await imp(phone({ updated: 2000, price: 4000 })); check(row('vehicles', x => x.model === 'Accord').price === 6500, 'an older phone copy never overwrites a newer website change');
await imp({ ...phone({ vin: '2T1BURHE5JC123456', make: 'Toyota', model: 'Corolla', stock: 'A1001' }), customers: [{ id: 1, first: 'Second', last: 'Phone', phone: '2105550166' }], deals: [], notes: [] });
check(!!row('vehicles', x => x.model === 'Accord') && !!row('vehicles', x => x.model === 'Corolla') && !!row('customers', x => x.first === 'Phone') && !!row('customers', x => x.first === 'Second'), 'a second phone with the same numbers doesn\'t replace the first one\'s records');

// ---------- money received, paperwork check and taxes ----------
await go('settings'); fill({ license: 'P123', county: 'Bexar', street: '1 Test St', lateFee: '15', lateDays: '10' }, $('#df')); await click('#save'); check(/15 days late/.test(toast()), 'a late fee before 15 days is refused');
set('lateDays', '15', $('#df')); await click('#save'); await wait(60);
await go('taxes'); check(/What's due/.test(text($('#main'))) && /Inventory tax for/.test(text($('#main'))) && /Answer the questions/.test(text($('#main'))), 'the Taxes page lists what is due');
await go('taxes/setup'); const yr = +L.today().slice(0, 4), F1 = 'factor_' + yr;
set(F1, '2.33', $('#tf')); await click('#ts'); check(/0\.0019/.test(toast()), 'a rate typed as the factor is caught');
set(F1, '0.002', $('#tf')); fill({ bhph: 'yes', sfPeriod: 'monthly', entity: 'smllc', payroll: 'yes' }, $('#tf')); await click('#ts'); await wait(60);
check(fsAll()[D()].vit[yr].factor === 0.002 && fsAll()[D()].tax.bhph === true, 'tax setup saves');
const sold = row('deals', x => x.deal_no === '101'), mon = sold.date.slice(0, 7), page = () => text($('#main'));
await other(m => { Object.values(m).forEach(x => { if (x.deal_no === '101') Object.assign(x, { vit_type: '', tax_status: '' }); }); }); await go('taxes/vit/' + mon);
const usd = x => x.toLocaleString('en-US', { style: 'currency', currency: 'USD' }), want = usd(Math.round(sold.price * 0.002 * 100) / 100);
check(page().includes(want + ' due to the county'), 'inventory tax is the price times the factor: ' + want);
await click('#tpr'); check(/Form 50-246/.test(text($('.pf-view'))) && /not a filed return/.test(text($('.pf-view'))), 'the month prints with the form name'); await click('#pf-close');
downloads.length = 0; await click('#tcsv'); check(/VIN/.test(await downloads[0].text()), 'the month saves as a spreadsheet'); downloads.length = 0;
await click('#main tr[data-deal]'); check(!!$('#df', top()), 'a line in the report opens its deal');
await click('#money', top()); await wait(60); fill({ amount: '6000', method: 'cash' }, $('#mf')); await click('#madd'); await wait(60);
fill({ amount: '5000', method: 'cash' }, $('#mf')); await click('#madd'); await wait(60);
check(rows('payments').length === 2 && rows('payments').every(x => x.deal_id && x.rev && x.by), 'money received is saved on the deal'); check(/Form 8300/.test(toast()), 'more than $10,000 in cash is flagged: ' + toast());
await click('[data-v]', top()); await wait(60); check(rows('payments').filter(x => x.void && x.void_reason).length === 1 && /1 payment was voided/.test(text(top())), 'a voided payment stays on record with its reason');
await click('[data-close]', top()); await click('#forms', top()); await click('[data-t=check]', top());
check(/Buyers Guide/.test(text(top())) && /ePLATE/.test(text(top())) && /not legal advice/.test(text(top())), 'the paperwork check lists what the deal needs');
await click('[data-close]', top()); await click('[data-close]', top());
await go('taxes/expenses'); fill({ amount: '500', category: 'rent', vendor: 'Landlord' }, $('#ef')); await click('#ea'); await wait(60); check(rows('expenses').length === 1 && /Landlord/.test(page()), 'an expense is saved');
const qtr = mon.slice(0, 4) + '-Q' + Math.ceil(+mon.slice(5) / 3), broken = t => /NaN|undefined|Invalid Date|Something went wrong/.test(t);
for (const p of ['quarter/' + qtr, 'year/' + yr, 'vity/' + (yr + 1), 'sf/' + mon, 'sf/' + qtr, 'vit/nonsense']) {
  await go('taxes/' + p); check(!broken(page()), 'opens cleanly: ' + p); await click('#tpr'); check(!broken(text($('.pf-view'))), 'prints cleanly: ' + p); await click('#pf-close');
}
const past = (yr - 1) + '-06'; await go('taxes/vit/' + past); check(/no sales were made/.test(page()), 'an empty month still says to file');
await click('#tclose'); await wait(60); check(row('taxperiods', x => x.id === 'vit-' + past)?.closed === true && /Closed/.test(page()), 'a period can be closed');
await click('#topen'); await wait(60); check(row('taxperiods', x => x.id === 'vit-' + past).closed === false, 'and reopened');
const asRole = r => other((m, d) => { const k = Object.keys(m).find(x => x.startsWith(d + '/members/')); m[k].role = r; });
await asRole('sales'); await go('taxes'); check(/for owners and managers/.test(page()) && !$('.nav a[href="#/taxes"]'), 'sales staff do not see taxes'); await asRole('owner');

// ---------- a car sold in-house comes back ----------
await other((m, d) => { const p = { [`${d}/vehicles/rv`]: { stock: 'R9', vin: '1M8GDM9AXKP042788', year: 2018, make: 'Mini', model: 'Cooper', status: 'sold', cost: 5000, miles: 60000, sold_date: L.today() }, [`${d}/customers/rc`]: { first: 'Rae', last: 'Repo', status: 'sold' },
  [`${d}/deals/rd`]: { deal_no: '990', customer_id: 'rc', vehicle_id: 'rv', type: 'bhph', stage: 'sold', date: L.today(), price: 9000, cash_down: 1000, apr: 12, term: 24, frequency: 'monthly' } }; Object.assign(m, p); });
const acct = async () => { await go('accounts'); await wait(40); await click($$('#main tr[data-acc]').find(t => t.dataset.acc === 'rd')); await wait(40); };
await acct(); fill({ amount: '100', kind: 'payoff', method: 'cash' }, $('#mf')); await click('#madd'); await wait(40); check(/The payoff that day is/.test(toast()) && !rows('payments').some(x => x.deal_id === 'rd'), 'a payoff for less than the payoff is refused');
await click('#repo', top()); fill({ value: '4200', miles: '61500' }, $('#rf')); await click('#rs'); await wait(80);
const unit = row('vehicles', x => x.repo_deal === 'rd'), rdeal = () => fsAll()[D() + '/deals/rd'];
check(rdeal().repo_date === L.today() && rdeal().repo_value === 4200 && unit?.cost === 4200 && unit.status === 'available' && unit.source === 'repo' && unit.vin === '1M8GDM9AXKP042788', 'a repossession closes the account and puts the car back in stock');
check(fsAll()[D() + '/vehicles/rv'].status === 'sold' && fsAll()[D() + '/vehicles/rv'].cost === 5000, 'the first sale keeps its car and cost');
await go('accounts'); check(/Repossessed/.test(page()), 'the account shows as repossessed'); await go('taxes/quarter/' + qtr); check(/Loss on repossessed cars/.test(page()) && !broken(page()), 'the loss shows in the quarter');
await acct(); await click('#repo', top()); await wait(80); check(!rdeal().repo_date && row('vehicles', x => x.repo_deal === 'rd').deleted > 0, 'a repossession can be undone');

await other((m, d) => { m[`${d}/vehicles/pv`] = { stock: 'P1', year: 2018, make: 'Mini', model: 'Clubman', status: 'available', cost: 5000 }; m[`${d}/deals/pd`] = { deal_no: '991', customer_id: 'rc', vehicle_id: 'pv', type: 'cash', stage: 'pending', date: L.today(), price: 9000 }; });
await go('deals'); await click($$('.seg button').find(b => b.dataset.s === '')); await click($$('#main tr.click').find(t => t.dataset.d === 'pd')); await click('#money', top()); await wait(40);
fill({ amount: '4000', kind: 'full', method: 'check' }, $('#mf')); await click('#madd'); await wait(60); check(row('payments', x => x.deal_id === 'pd').kind === 'part' && /Still owed ?\$5,000\.00/i.test(text(top())), 'part of the money is never called payment in full, and what is still owed shows');
await click('[data-r]', top()); check(/Part payment\. \$5,000\.00 still due/.test(text($('.pf-view'))), 'its receipt says what is still due'); await click('#pf-close'); await click('[data-close]', top()); await click('[data-close]', top());

// ---------- what the first testers found ----------
{
  const FMx = await import(pathToFileURL(path.join(WEB, 'js/forms.js')).href), CPx = await import(pathToFileURL(path.join(WEB, 'js/compliance.js')).href);
  const base = { deal_no: '7', date: '2026-12-10', stage: 'sold', price: 10000, tax_rate: 6.25, inv_tax_rate: 0.2, doc_fee: 150, cash_down: 500 }, veh = { vin: '1M8GDM9AXKP042788', year: 2018, make: 'M', model: 'X', miles: 9 }, cust = { first: 'A', last: 'B', state: 'TX' };
  const X = (o, v = {}, extra = {}) => FMx.context({ deal: { ...base, ...o }, vehicle: { ...veh, ...v }, customer: cust, dealer: { name: 'Lot' }, ...extra }), pack = x => { const p = FMx.packFor(x.p, x.d, x.v); return FMx.packItems(p.items, x, p.mine); }, html = (k, x) => { const e = w.document.createElement('div'); e.innerHTML = FMx.build(k, x); return e.textContent.replace(/\s+/g, ' '); };
  const CLEAN = ['tx_130u', 'own_bos', 'own_odo', 'own_mvpa', 'buyers_guide', 'tx_poa'], plain = X({ type: 'cash' }, {}, { payments: [{ amount: 500, kind: 'down', method: 'cash' }] }), reb = X({ type: 'cash' }, { brand: 'rebuilt' });
  check(String(pack(plain)) === String(CLEAN), 'a cash deal on a clean title prints the six papers, in order');
  check(String(pack(reb)) === String([...CLEAN, 'brand_ack']) && FMx.packFor({}, reb.d, reb.v).name === 'Cash deal, rebuilt title', 'a rebuilt title adds the rebuilt disclosure');
  const was = [{ id: 'cash', name: 'Cash deal pack', for: 'cash', items: 'bill_of_sale receipt tx_poa_co tx_poa tx_130u insurance odometer airbag optional_products contact_consent buyers_guide we_owe'.split(' ') }, { id: 'basic', name: 'Basic pack', items: ['bill_of_sale', 'buyers_guide_dd', 'we_owe'] }];
  check(FMx.packFor({ packs: was }, plain.d, {}).id === 'cash_clean' && FMx.packsOf({ packs: was }).map(p => p.id).join() === 'cash_clean,cash_rebuilt,basic' && FMx.packsOf({ packs: was, packsV: 4 }).length === 2, 'saved packs from before get the new cash packs once; an old one that was never changed goes, a changed one stays');
  const old = FMx.packItems(FMx.packsOf({ packs: was })[2].items, plain); check(old.join() === 'own_bos,own_mvpa,buyers_guide,we_owe,own_odo,tx_130u' && !FMx.dealForms(plain.d, plain.v).some(k => /^bill_of_sale|_dd$/.test(k)) && !FMx.LIBRARY.includes('buyers_guide_dd') && FMx.dealForms({ type: 'bhph' }, {}).includes('bill_of_sale'), 'an old pack prints the new forms on a cash deal, and the old ones are not offered there ' + old);
  const mine = { id: 'm', name: 'Mine', for: 'cash', mine: true, items: ['we_owe', 'tx_poa_co', 'buyers_guide'] }; check(FMx.packFor({ packsV: 4, packs: [...FMx.DEFAULT_PACKS, mine] }, plain.d, {}).id === 'm' && FMx.packItems(mine.items, plain, true).join() === 'we_owe,buyers_guide', 'a pack someone made is picked first and prints only what they chose');
  const v3 = [{ id: 'cash_clean', name: 'Cash deal, clean title', for: 'cash', items: ['tx_130u', 'cash_bos', 'odometer', 'purchase_agreement', 'buyers_guide', 'tx_poa', 'tx_poa_co'] }, { ...mine, items: ['cash_bos'] }];
  check(FMx.packsOf({ packs: v3, packsV: 3 })[0].items.join() === FMx.DEFAULT_PACKS[0].items.join() && FMx.packsOf({ packs: v3, packsV: 3 })[1].items.join() === 'cash_bos' && FMx.packsOf({ packs: v3, packsV: 4 })[0].items[1] === 'cash_bos', 'saved cash packs trade our own three papers for the PDF spots once, and packs people made stay');
  check(pack(X({ type: 'cash' }, { year: 2009 })).join() === 'tx_130u,own_bos,own_mvpa,buyers_guide,tx_poa' && pack(X({ type: 'cash', papers: { own_odo: { id: 'q', name: 'o.pdf' } } }, { year: 2009 })).includes('own_odo') && !FMx.packItems(FMx.DEFAULT_PACKS[0].items, FMx.blankContext({ name: 'Lot' }, 'cash')).some(k => /^own_/.test(k)), 'an old car is not asked for an odometer paper, one that was added still prints, and blank packs have no spots');
  const pa = html('purchase_agreement', plain), bs = html('cash_bos', plain), own = k => !/nowcom|dealercenter|DC-/i.test(html(k, plain));
  check(/Page 3 of 3/.test(pa) && /MERCHANTABILITY/.test(pa) && /window form for this vehicle is part of this contract/.test(pa) && /DOCUMENTARY FEE IS NOT AN OFFICIAL FEE/.test(pa) && !/Trade-in\./.test(pa) && !/\{/.test(pa), 'the purchase agreement has three pages and the wording the law asks for');
  const pi = html('purchase_agreement', X({ type: 'cash', trade_make: 'T', trade_allowance: 500, tax_status: 'out_of_state' }, { warranty: 'implied', brand: 'rebuilt' })); check(!/MERCHANTABILITY/.test(pi) && /Implied warranties under Texas law apply/.test(pi) && /Trade-in\./.test(pi) && /title brand is: Rebuilt/i.test(pi) && /taking the vehicle out of Texas/.test(pi), 'the agreement follows the warranty, the trade, the title brand and where the car goes');
  check(['cash_bos', 'purchase_agreement', 'odometer'].every(own) && /\$10,150\.00|\$10,000\.00/.test(bs) && /free of liens/.test(bs), 'the cash papers are Dealer Desk\'s own');
  const bg = html('buyers_guide', plain); check(/I hereby acknowledge receipt of the Buyers Guide at the closing of this sale\./.test(bg) && !/hereby acknowledge/.test(html('buyers_guide', FMx.context({ vehicle: veh, dealer: { name: 'Lot' } }))) && !/initial/i.test(bg), 'the buyer\'s copy of the Buyers Guide has the signature line, the one for the window has not');
  const je = FMx.jacketEntry(X({ type: 'cash', jacket: { a: 1 }, notes: 'private' }, { cost: 5, photos: [1] }, { customer: { ...cust, income: 5, notes: 'n' } }), CLEAN, 'P', 'me', 5), again = FMx.jacketContext(je);
  check(!/income|"cost"|private|photos|jacket/.test(JSON.stringify(je)) && html('purchase_agreement', again) === html('purchase_agreement', X({ type: 'cash' })) && FMx.jacketSame(je, { ...je, at: 9, by: 'x', id: 'q' }) && !FMx.jacketSame(je, { ...je, deal: { ...je.deal, price: 1 } }), 'the jacket keeps what the papers need, no costs or notes, and prints them the same');
  const none = X({ type: 'cash', trade_year: 0, trade_miles: 0, trade_desc: '0', trade_allowance: 0 });
  check(!FMx.hasTrade(none.d) && !pack(none).some(k => /trade/.test(k)) && !/TRADE-IN/.test(html('bill_of_sale', none)), 'a deal saved without a trade has no trade papers');
  const tr = X({ type: 'cash', trade_year: 2015, trade_make: 'T', trade_allowance: 2000 }); check(pack(tr).includes('odometer_trade') && !pack(tr).includes('tx_repo') && !pack(tr).includes('tx_poa_trade'), 'a trade pack has the odometer form, not a repossession affidavit or a power of attorney that can\'t be used');
  const fi = pack(X({ type: 'finance', trade_year: 2015, trade_make: 'T', trade_allowance: 2000, trade_payoff: 3000, gap: 500, apr: 10, term: 48 })); check(['bill_of_sale', 'privacy', 'credit_app', 'trade_payoff', 'trade_equity', 'optional_products'].every(k => fi.includes(k)) && !fi.includes('contract'), 'a lender deal\'s pack has every paper it needs and not the in-house contract');
  const oos = X({ type: 'cash', tax_status: 'out_of_state' }); check(L.desk(oos.d).salesTax === 0 && !pack(oos).includes('tx_130u') && /exempt: leaving Texas/.test(html('bill_of_sale', oos)), 'a car leaving Texas isn\'t charged Texas tax or titled here');
  check(L.desk({ ...base, type: 'wholesale' }).inventoryTax === 0 && L.desk({ ...base, type: 'bhph', vit_type: 'SS' }).inventoryTax === 0 && L.desk({ ...base, type: 'cash' }).inventoryTax === 20, 'inventory tax is charged only where it\'s owed');
  check(CPx.firstPaymentOff({ date: '2026-12-26', first_due: '2027-04-26', frequency: 'monthly', term: 24 }) && !CPx.firstPaymentOff({ date: '2026-12-26', first_due: '2027-01-30', frequency: 'monthly', term: 24 }) && CPx.firstPaymentOff({ date: '2026-12-26', first_due: '2026-12-20', frequency: 'monthly', term: 24 }), 'an odd first payment date is flagged');
  check(/Date of statement/.test(html('odometer', none)) === false && /DATE OF TRANSFER/i.test(html('odometer', none)), 'the odometer form has the date of transfer');
  const rc = html('receipt', X({ type: 'bhph', apr: 10, term: 24 }, {}, {})), rp = html('receipt', { ...X({ type: 'bhph', apr: 10, term: 24 }), pay: { amount: 250, method: 'cash', kind: 'payment', date: '2026-12-24', by: 'Sam' }, balance: 9000 }); check(/Down payment/.test(rc) && /DUE AT THE SALE/i.test(rc) && /\$250\.00/.test(rp) && /✕ ?Cash/.test(rp) && /\$9,000\.00/.test(rp), 'a payment gets its own receipt');
  const some = html('receipt', X({ type: 'cash' }, {}, { payments: [{ amount: 5000, kind: 'down', method: 'cash' }, { amount: 99, void: true }] })); check(/\$5,000\.00/.test(some) && /still due/.test(some) && !/Payment in full/.test(some), 'the pack receipt shows what was received, not the price');
  check(/Due from the dealer to the buyer/.test(html('bill_of_sale', X({ type: 'cash', trade_allowance: 20000, trade_make: 'Z' }))) && pack(X({ type: 'cash' }, { source: 'repo' })).includes('tx_repo'), 'money owed back prints, and a repossessed car gets its affidavit');
}

// ---------- the deal jacket ----------
await other((m, d) => { m[`${d}/customers/jc`] = { first: 'Jo', last: 'Jacket', state: 'TX' }; m[`${d}/vehicles/jv`] = { stock: 'J1', year: 2019, make: 'Mini', model: 'Cooper', status: 'pending', cost: 5000, brand: 'rebuilt' }; m[`${d}/deals/jd`] = { deal_no: '992', customer_id: 'jc', vehicle_id: 'jv', type: 'cash', stage: 'pending', date: L.today(), price: 9000 }; });
const jopen = async () => { await go('deals'); await click($$('.seg button').find(b => b.dataset.s === '')); await click($$('#main tr.click').find(t => t.dataset.d === 'jd')); }, jrows = () => Object.values(fsAll()[D() + '/deals/jd'].jacket || {}).filter(Boolean);
await jopen(); await click('#forms', top()); await wait(30); check(/Cash deal, rebuilt title.*Fits this deal/.test(text(top())), 'the rebuilt cash pack is picked for a rebuilt car');
await click('#go', top()); await wait(60); check(jrows().length === 1 && jrows()[0].items.at(-1) === 'brand_ack' && jrows()[0].deal.price === 9000 && !('cost' in jrows()[0].vehicle), 'printing the pack saves it in the deal jacket'); await click('#pf-close');
await jopen(); await click('#forms', top()); await click('#go', top()); await wait(60); check(jrows().length === 1, 'printing the same papers again keeps one copy'); await click('#pf-close');
await other((m, d) => { m[`${d}/vehicles/jv`].model = 'Changed'; m[`${d}/deals/jd`].price = 8000; }); await jopen(); check(/Deal jacket 1/.test(text(top())), 'the deal shows its jacket'); await click('#jacket', top()); await wait(30);
await click('[data-jo]', top()); check(/Cooper/.test(text($('.pf-view'))) && !/Changed/.test(text($('.pf-view'))) && /9,000\.00/.test(text($('.pf-view'))), 'the jacket opens the papers as they were printed'); await click('#pf-close');
await jopen(); await click('#jacket', top()); await wait(30); await click('[data-jd]', top()); await wait(60); check(jrows().length === 0 && fsAll()[D() + '/deals/jd'].price === 8000, 'a manager can take papers out, and the deal stays'); while (top()) await click('[data-close]', top());

// ---------- the dealership's own PDFs on a deal ----------
{
  const fs = await import('node:fs'), PDF = f => fs.readFileSync(path.join(WEB, '../tools/webtest/pdf', f)), pages = b => (Buffer.from(b).toString('latin1').match(/\/Type \/Page /g) || []).length;
  globalThis.__pdfTest = { getDocument: ({ data }) => ({ promise: Buffer.from(data).includes('LOCKED') ? Promise.reject(Object.assign(new Error('x'), { name: 'PasswordException' })) : Promise.resolve({ numPages: pages(data), destroy() {}, getPage: async () => ({ getViewport: ({ scale }) => ({ width: 612 * scale, height: 792 * scale }), render: () => ({ promise: Promise.resolve() }) }) }) }) };
  let made = 0; w.HTMLCanvasElement.prototype.toBlob = function (f) { f(new w.Blob(['x'])); }; URL.createObjectURL = () => 'blob:page' + ++made;
  const file = (name, bytes) => ({ name, size: bytes.length, arrayBuffer: async () => bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.length) });
  const give = async (btn, name, bytes) => { await click(btn, top()); const i = $('#ownpdf', top()); Object.defineProperty(i, 'files', { configurable: true, value: [file(name, bytes)] }); i.dispatchEvent(new w.Event('change', { bubbles: true })); await wait(80); };
  const jd = () => fsAll()[D() + '/deals/jd'], stored = () => Object.entries(fsAll()).filter(([k, v]) => k.startsWith(D() + '/photos/') && v?.paper);
  await jopen(); await give('[data-oa="own_bos"]', 'notes.pdf', Buffer.from('hello')); check(/wasn't added: it isn't a PDF/.test(toast()) && !jd().papers, 'a file that is not a PDF is refused');
  await give('[data-oa="own_bos"]', 'locked.pdf', Buffer.from('%PDF-1.4 LOCKED')); check(/password/.test(toast()) && !stored().length, 'a PDF with a password is refused');
  await give('[data-oa="own_bos"]', 'my-bill.pdf', PDF('example-bill.pdf'));
  check(jd().papers?.own_bos?.name === 'my-bill.pdf' && jd().papers.own_bos.pages === 1 && !!jd().rev && stored().length === 1 && stored()[0][1].carId === 'deal:jd' && Buffer.from(stored()[0][1].data.split(',')[1], 'base64').equals(PDF('example-bill.pdf')), 'my PDF is kept with the deal exactly as it was');
  check(/my-bill\.pdf · 1 page.*2 papers|2 papers still to add.*my-bill\.pdf · 1 page/.test(text($('#papers'))), 'the deal shows it and what is still missing');
  await give('[data-oa="own_odo own_mvpa"]', 'rest.pdf', Buffer.concat([PDF('example-all-three.pdf'), Buffer.alloc(800000, 32)]));
  check(jd().papers.own_odo.id === jd().papers.own_mvpa.id && jd().papers.own_mvpa.parts === 2 && stored().length === 3 && !/still to add/.test(text($('#papers'))) && /In the same PDF as the odometer disclosure/.test(text($('#papers'))), 'one PDF can fill several spots, and a big one is kept in parts');
  dialogs = []; await click('#printpack', top()); await wait(120);
  const seen = $$('.pf-view .pf-form').map(f => f.classList.contains('pf-own') ? 'PDF' : 'form').join(' '); check(!dialogs.length && (seen.match(/PDF/g) || []).length === 6 && /form PDF PDF PDF PDF PDF PDF form/.test(seen) && !/NOT ADDED/.test(text($('.pf-view'))), 'the pack prints my PDFs in their places, each file once ' + seen);
  const packed = jrows().find(e => e.deal.papers); check(packed && packed.deal.papers.own_bos.name === 'my-bill.pdf', 'the jacket remembers which PDFs were printed'); await click('#pf-close');
  await jopen(); await click('[data-or="own_bos"]', top()); await wait(80);
  check(!jd().papers.own_bos && stored().length === 3, 'a PDF taken off the deal stays for the jacket that used it');
  await click('#jacket', top()); await wait(30); await click(`[data-jo="${Object.keys(jd().jacket).find(k => jd().jacket[k]?.deal?.papers)}"]`, top()); await wait(120); check($$('.pf-view .pf-own').length === 6, 'and the jacket still opens with it'); await click('#pf-close');
  await jopen(); await click('#jacket', top()); await wait(30); while ($('[data-jd]', top())) { await click('[data-jd]', top()); await wait(80); } check(stored().length === 2, 'the file goes when nothing uses it any more ' + stored().length); while (top()) await click('[data-close]', top());
  await jopen(); await click('[data-or="own_odo"]', top()); await wait(80); check(!stored().length && !jd().papers.own_mvpa, 'taking out a PDF that filled two spots empties both'); while (top()) await click('[data-close]', top());
  const was = fsAll()[D() + '/vehicles/jv'].year; await other((m, d) => { m[`${d}/vehicles/jv`].year = 2003; }); await jopen(); await wait(30);
  const row = $('[data-oa="own_odo"]', top())?.closest('li'); check(/2 papers still to add/.test(text($('#papers'))) && /Optional: a car this old/.test(text(row)) && !row.classList.contains('no') && !!$('[data-oa="own_bos own_odo own_mvpa"]', top()), 'an old car keeps the odometer spot, marked optional');
  await give('[data-oa="own_odo"]', 'old-odo.pdf', PDF('example-odometer.pdf')); check(jd().papers.own_odo?.name === 'old-odo.pdf' && /2 papers still to add/.test(text($('#papers'))), 'and takes a PDF there');
  await click('[data-or="own_odo"]', top()); await wait(80); while (top()) await click('[data-close]', top()); await other((m, d) => { m[`${d}/vehicles/jv`].year = was; });
}

// ---------- a deal in four steps, and packs people make ----------
await jopen();
check($$('#df .sec i', top()).map(i => i.textContent).join('') === '1234' && /Cash deal, rebuilt title.*3 papers still to add.*130-U.*Bill of sale.*DC-TX-CASH-BOS.*Add PDF.*DC-Multi-ODS.*DC-TX-MVPA.*Buyers Guide/.test(text($('#papers'))), 'the deal goes in four steps and shows its papers');
check(!/attorney|lawyer/i.test(text(top()).replace(/power of attorney/gi, '')), 'no attorney message on a deal');
await click('#printpack', top()); await wait(60); check(/Still to add: bill of sale, odometer disclosure, purchase agreement/.test(dialogs.at(-1)) && !/BILL OF SALE|BUYER'S ORDER|ODOMETER DISCLOSURE STATEMENT|PURCHASE AGREEMENT/.test($('.pf-view').textContent) && /NOT ADDED YET/.test(text($('.pf-view'))) && jrows().length === 1, 'one press prints the pack without our own three papers, says which are missing, and keeps it in the jacket'); check(!/your attorney|lawyer/i.test(text($('.pf-view'))), 'no attorney message on the papers'); await click('#pf-close');
await click('#forms', top()); await wait(30); await click('#mkpack', top());
const look = async q => { const i = $('#pkq', top()); i.value = q; i.dispatchEvent(new w.Event('input', { bubbles: true })); await wait(); }, tick = async k => { const c = $(`[data-pf="${k}"]`, top()); c.checked = !c.checked; c.dispatchEvent(new w.Event('change', { bubbles: true })); await wait(); }, inOrder = () => $$('#pki li span', top()).map(s => s.textContent);
await look('we owe'); check($$('[data-pf]', top()).length === 1, 'searching forms finds the one that was typed'); await tick('we_owe'); await look('odometer'); await tick('odometer'); await look('buyers guide'); await tick('buyers_guide');
await click('[data-up="2"]', top()); check(inOrder().map(n => n.split(' ')[0]).join() === 'We,Buyers,Odometer', 'picked forms can be put in order ' + inOrder());
await click('#pksave', top()); check($('#pksave', top()), 'a pack needs a name'); $('#pkf [name=name]').value = 'Quick cash'; await click('#pksave', top()); await wait(80);
check(!$('#pksave') && /Quick cash.*My pack/.test(text(top())) && $$('[data-pk]', top()).find(i => i.checked)?.parentElement.textContent.includes('Quick cash'), 'the new pack is saved and chosen'); const mineIs = () => fsAll()[D()].packs.find(p => p.name.startsWith('Quick'));
check(mineIs().items.join() === 'we_owe,buyers_guide,odometer' && mineIs().mine === true && fsAll()[D()].packs.length === 6, 'my pack is kept beside the starting ones');
await click('#go', top()); await wait(60); check(jrows().some(e => e.name === 'Quick cash' && e.items.join() === 'we_owe,buyers_guide,odometer') && !/BILL OF SALE/.test(text($('.pf-view'))), 'my pack prints just its forms and goes in the jacket'); await click('#pf-close');
await click('#forms', top()); await wait(30); await click('[data-ped]', top()); $('#pkf [name=name]').value = 'Quick cash 2'; await click('[data-rm="0"]', top()); await click('#pksave', top()); await wait(80); check(mineIs().name === 'Quick cash 2' && mineIs().items.length === 2 && fsAll()[D()].packs.length === 6, 'my pack can be changed');
answer = true; await click('[data-prm]', top()); await wait(80); check(!mineIs() && fsAll()[D()].packs.length === 5, 'my pack can be taken away'); while (top()) await click('[data-close]', top());

// ---------- settings, team, sign-out ----------
await go('settings'); set('name', 'Rush Motors LLC', $('#df')); await other((m, d) => { m[`${d}/customers/zz`] = { first: 'Live', last: 'Update' }; }); check($('#df [name=name]').value === 'Rush Motors LLC', 'live updates don\'t wipe settings being typed');
answer = false; dialogs = []; await go('deals'); check(dialogs.length === 1 && !!$('#df'), 'leaving unsaved settings asks'); answer = true;
await go('settings'); if (!$('#df [name=name]')) await wait(50); set('name', 'Rush Motors LLC', $('#df')); set('idleMinutes', '30', $('#df')); await click('#save'); await wait(60); check(fsAll()[D()].name === 'Rush Motors LLC' && fsAll()[D()].idleMinutes === 30, 'settings and idle sign-out save');
$('#ppf').pw.value = 'phone-pass-1'; $('#ppf').pw2.value = 'phone-pass-1'; await click('#setpw'); check(T.linked === true && /Sign in on the phone app/.test($('#pwmsg').textContent), 'a Google login can get a phone app password');
await other((m, d) => { m[`${d}/members/u2`] = { uid: 'u2', email: 'sam@rush.test', name: 'Sam', role: 'sales', dealerId: d.split('/')[1] }; }); await go('team'); await wait();
const sel = $('[data-role=u2]'); sel.value = 'manager'; sel.dispatchEvent(new w.Event('change')); await wait(); check(fsAll()[D() + '/members/u2'].role === 'manager', 'the owner changes someone\'s role');

// ---------- odd data doesn't break pages ----------
await other((m, d) => { Object.assign(m, { [`${d}/vehicles/odd1`]: {}, [`${d}/vehicles/odd2`]: { year: 'x', price: 'abc', miles: null, photos: 'nope', acquired: 5, status: 'weird', title: null }, [`${d}/customers/odd`]: { first: 7, follow_up: 3 }, [`${d}/deals/odd2`]: { stage: 'sold', date: 12, type: 'bhph', price: 'x' }, [`${d}/deals/odd3`]: { stage: 'sold', date: '2026-12-01', type: 'bhph', price: null, vehicle_id: 'odd2' }, [`${d}/payments/odd`]: { deal_id: 'odd3', amount: 'x' }, [`${d}/deals/odd`]: { date: 9, stage: 'zzz', customer_id: 'gone', vehicle_id: 'gone' }, [`${d}/approvals/odd`]: { status: 'pending', collection: 'vehicles' } }); });
for (const p of ['dashboard', 'inventory', 'customers', 'deals', 'forms', 'approvals', 'website', 'team', 'settings', 'taxes', 'taxes/vit/2026-12', 'taxes/quarter/2026-Q4', 'taxes/year/2026', 'nowhere']) { await go(p); if (/Something went wrong/.test(text($('#main')))) check(false, 'page breaks on odd data: ' + p + ' ' + text($('#main'))); }
check(true, 'all pages open with empty and odd records');
for (const id of ['odd1', 'odd2']) { await go('inventory'); await click($$('.seg button').find(b => b.dataset.s === 'all')); await click($$('#main tr.click').find(t => t.dataset.v === id)); check(!!top(), `odd car ${id} opens`); await click('[data-close]', top()); }
await go('deals'); await click($$('.seg button').find(b => b.dataset.s === '')); await click($$('#main tr.click').find(t => t.dataset.d === 'odd')); check(!!top(), 'odd deal opens'); await click('[data-close]', top());

T.offline = true; answer = false; dialogs = []; $('#signout').click(); await wait(4300); check(/haven't reached the server/.test(dialogs[0] || '') && !!$('.shell'), 'signing out with unsent changes asks first'); T.offline = false; answer = true;
T.cleared = false; $('#signout').click(); await wait(80); check(/Sign in/.test(text()) && T.cleared && reloads > 0, 'signing out clears this device\'s copy');

check(errors.length === 0, 'no page errors' + (errors.length ? ': ' + errors.join(' | ') : ''));
console.log(fails ? `\n${fails} of ${count} FAILED` : `\nALL ${count} PASSED`);
process.exit(fails ? 1 : 0);
