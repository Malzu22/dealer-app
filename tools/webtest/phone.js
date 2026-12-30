// The website's pages the way the phone app runs them: the real app code and the phone's own js/fb.js, in Node on jsdom,
// with a small stand-in for the phone's records (Site.java has its own tests). Run: node tools/webtest/phone.js
import { JSDOM, VirtualConsole } from 'jsdom';
import fs from 'node:fs';
import path from 'node:path';
import { registerHooks } from 'node:module';
import { pathToFileURL } from 'node:url';

const HERE = path.dirname(new URL(import.meta.url).pathname), WEB = path.join(HERE, '../../web'), PHONE = path.join(HERE, '../../app/src/main/assets/phone/fb.js');
let fails = 0, count = 0;
const check = (ok, msg) => { count++; console.log((ok ? 'PASS ' : 'FAIL ') + msg); if (!ok) fails++; };
const errors = [], vc = new VirtualConsole();
vc.on('jsdomError', e => { if (!/not implemented/i.test(e.message)) errors.push(e.message); });
const dom = new JSDOM(fs.readFileSync(path.join(WEB, 'index.html'), 'utf8').replace(/<script type="module".*?<\/script>/, ''), { url: 'https://appassets.androidplatform.net/index.html#/taxes', pretendToBeVisual: true, virtualConsole: vc });
const w = dom.window, G = (k, v) => Object.defineProperty(globalThis, k, { value: v, configurable: true, writable: true });
G('window', w); G('dispatchEvent', w.dispatchEvent.bind(w));
for (const k of ['document', 'location', 'history', 'localStorage', 'navigator', 'MutationObserver', 'HTMLElement', 'HTMLAnchorElement', 'Event', 'KeyboardEvent', 'FileReader']) G(k, w[k]);
let answer = true; const dialogs = [];
G('confirm', m => { dialogs.push(m); return answer; }); G('prompt', () => 'Typed wrong'); w.scrollTo = () => {};
URL.createObjectURL = () => 'blob:x'; w.URL.createObjectURL = URL.createObjectURL;
G('fetch', async u => String(u).startsWith('file:') ? new Response(fs.readFileSync(new URL(u))) : new Response('', { status: 404 }));
process.on('unhandledRejection', e => errors.push('unhandled: ' + (e?.stack || e)));

// ---------- a phone ----------
const today = new Date(), iso = d => new Date(d - d.getTimezoneOffset() * 60000).toISOString().slice(0, 10), T0 = iso(today), ago = n => iso(new Date(today - n * 864e5));
const tables = {
  vehicles: [['p1', { stock: 'A1001', vin: 'WMWXP7C55K2A12345', year: 2019, make: 'Mini', model: 'Cooper', miles: 41000, cost: 9000, recon: 500, price: 13900, status: 'sold', title: 'in_hand', acquired: ago(90), sold_date: ago(40), photos: [], deleted: 0 }],
    ['p2', { stock: 'A1002', year: 2017, make: 'Ford', model: 'Focus', cost: 4000, recon: 0, price: 7900, status: 'available', title: 'in_hand', acquired: ago(20), photos: [], deleted: Date.now() }]],
  customers: [['p1', { first: 'Ana', last: 'Lopez', phone: '210-555-0111', status: 'sold', deleted: 0 }]],
  deals: [['p1', { deal_no: '101', type: 'bhph', stage: 'sold', date: ago(40), customer_id: 'p1', vehicle_id: 'p1', price: 13900, doc_fee: 150, tax_rate: 6.25, title_fees: 0, cash_down: 3000, apr: 18, term: 24, frequency: 'monthly', first_due: ago(10), deleted: 0 }]],
  notes: [], payments: [], expenses: [], taxperiods: [],
};
let n = 10, dealer = { name: 'Lone Star Motors', city: 'San Antonio', state: 'TX', docFee: 150, taxRate: 6.25, invTaxRate: 0.1942, fees: {}, addons: { crm: true, lenders: true, credit: true }, idleMinutes: 15 };
let ses = { linked: false, uid: 'phone', email: '', name: 'Phone app', dealer: 'phone', dealerName: 'Lone Star Motors', role: 'owner' };
const did = { opened: [], printed: [], closed: 0, title: '', shown: 0, remote: [] }, online = {};
const put = (o, k, v) => { const p = k.split('.'); p.slice(0, -1).forEach(x => { o = o[x] ??= {}; }); o[p.at(-1)] = v; };
w.PhoneApp = {
  session: () => JSON.stringify(ses), dealer: () => JSON.stringify(dealer), rows: t => JSON.stringify(tables[t]), newId: () => 'new' + (++n),
  saveDealer: j => { for (const [k, v] of Object.entries(JSON.parse(j))) put(dealer, k, v); return '{}'; },
  save: (t, id, mode, j) => {
    const d = JSON.parse(j); let r = tables[t].find(x => x[0] === id);
    if (!r && mode !== 'set' && mode !== 'merge') return JSON.stringify({ code: 'not-found' });
    if (!r) tables[t].push(r = [t === 'taxperiods' ? id : 'p' + (++n), {}]);
    if (mode === 'set') r[1] = {};
    for (const [k, v] of Object.entries(d)) put(r[1], k, v);
    return JSON.stringify({ id: r[0] });
  },
  remote: (id, j) => { const a = JSON.parse(j); did.remote.push(a); setTimeout(() => w.__phoneDone(id, online[a.op] ? online[a.op](a) : { code: 'unavailable', message: 'offline' }), 5); },
  open: (k, id) => did.opened.push([k, id]), title: t => { did.title = t; }, shown: () => { did.shown++; }, close: () => { did.closed++; }, copy: t => { did.copied = t; }, print: t => did.printed.push(t), file: (...a) => { did.file = a; },
};
const phoneFb = pathToFileURL(PHONE).href;
registerHooks({ resolve: (s, c, next) => s === './fb.js' ? { url: phoneFb, shortCircuit: true, format: 'module' } : next(s, c) });
const $ = (s, el = w.document) => el.querySelector(s), $$ = (s, el = w.document) => [...el.querySelectorAll(s)];
const wait = (ms = 40) => new Promise(r => setTimeout(r, ms)), text = (el = w.document.body) => el.textContent.replace(/\s+/g, ' ');
const top = () => $$('.modal-back').at(-1), go = async h => { w.location.hash = '#/' + h; await wait(60); };
const set = (k, v) => { const i = $(`[name="${k}"]`, top() || w.document); i.value = v; i.dispatchEvent(new w.Event('input', { bubbles: true })); i.dispatchEvent(new w.Event('change', { bubbles: true })); };
const click = async s => { const b = typeof s === 'string' ? $(s) : s; if (!b) throw new Error('nothing to click: ' + s); b.click(); await wait(60); };
const L = await import(pathToFileURL(path.join(WEB, 'js/logic.js')).href);
for (const k of new Set([...L.DEAL_FIELDS, 'amount', 'late_fee', 'slug'])) if (!(k in w.HTMLFormElement.prototype)) Object.defineProperty(w.HTMLFormElement.prototype, k, { get() { return this.elements.namedItem(k) || undefined; } });
await import(pathToFileURL(path.join(WEB, 'js/app.js')).href);
await wait(500);

// ---------- money ----------
if (process.env.DBG) console.log(did, text($('#main')).slice(0, 200));
check(/Coming up/.test(text($('#main'))) && did.title === 'Taxes' && did.shown > 0, 'Taxes opens on the phone\'s records');
await go('taxes/setup'); set('factor_' + T0.slice(0, 4), '0.00194164'); await click('#ts');
check(dealer.vit?.[T0.slice(0, 4)]?.factor === 0.00194164, 'the tax factor is saved in the phone\'s settings');
await go('taxes/expenses'); set('amount', '1200'); set('vendor', 'Landlord'); await click('#ea');
check(tables.expenses.length === 1 && tables.expenses[0][1].amount === 1200 && !('rev' in tables.expenses[0][1]), 'an expense is saved on the phone');
check(/1 expense/.test(text($('#main'))) && /Landlord/.test(text($('#main'))), 'and shows in the list');
await go('accounts');
check(/Ana Lopez/.test(text($('#main'))) && /Open accounts/.test(text($('#main'))), 'the in-house account shows');
await go('money/p1');
check(!!top() && /Money received · Deal 101/.test(text(top())), 'money received opens for one deal');
set('amount', '600'); set('method', 'cash'); await click('#madd');
check(tables.payments.length === 1 && tables.payments[0][1].deal_id === 'p1' && tables.payments[0][1].amount === 600, 'a payment is saved on the phone');
check(/\$600\.00/.test(text($('#mlist'))) && /Payoff today/.test(text($('#mlist'))), 'and the balance and payoff show');
await click($$('[data-r]')[0]);
check(/PAYMENT RECEIPT/.test(text($('.pf-view'))), 'its receipt opens'); await click('#pf-print');
check(did.printed[0] === 'Receipt', 'and goes to the phone\'s printer');
check(w.__phoneBack() === true && !$('.pf-view') && !!top(), 'Back closes the receipt first');
await click($$('[data-v]')[0]);
check(tables.payments[0][1].void === true && tables.payments[0][1].void_reason === 'Typed wrong', 'a payment can be voided with a reason');
check(w.__phoneBack() === true && !top(), 'Back closes the window'); await wait(500);
check(did.closed === 1, 'and the phone goes back to the deal');
const last = T0.slice(5, 7) === '01' ? `${+T0.slice(0, 4) - 1}-12` : `${T0.slice(0, 4)}-${String(+T0.slice(5, 7) - 1).padStart(2, '0')}`;
await go('taxes/vit/' + last);
check(/Inventory tax/.test(text($('#main'))), 'the monthly inventory tax opens');
await click('#tclose');
check(tables.taxperiods.length === 1 && tables.taxperiods[0][0] === 'vit-' + last && tables.taxperiods[0][1].closed === true, 'closing a month is saved under its own name');
await click('#topen'); check(tables.taxperiods.length === 1 && tables.taxperiods[0][1].closed === false, 'and it can be opened again');
await go('taxes/vit/' + ago(40).slice(0, 7)); const row = $('[data-deal]'); if (row) await click(row);
check(!row || did.opened.at(-1)?.join() === 'deal,p1', 'a deal in a report opens the phone\'s own deal screen');
await click('#tform'); check(/pf-off|img/.test($('.pf-view').innerHTML), 'the county form opens filled in'); w.__phoneBack();

// ---------- paperwork ----------
await go('check/p1'); check(/usually needs/.test(text(top())), 'the paperwork check opens for a deal'); w.__phoneBack(); await wait(500);
await go('car/p1'); check(/Window sticker/i.test(text(top())), 'window sticker and mirror tags open for a car');
await click('[data-form="window_sticker"]'); check(/2019 Mini Cooper/i.test(text($('.pf-view'))), 'the sticker has the car on it');
w.__phoneBack(); await wait(500); check(did.closed === 3, 'closing it goes back to the car');
await go('deleted'); check(/Focus/.test(text($('#main'))), 'a deleted car is listed');
await click('[data-back]'); check(!tables.vehicles[1][1].deleted, 'and comes back');

// ---------- office, not connected ----------
await go('lenders'); check(/lender portals/.test(text($('#main'))), 'Lenders opens'); set('routeone_id', 'R1'); await click('#save');
check(dealer.lenders?.routeone_id === 'R1', 'and saves');
await go('credit'); check(/Credit checks/.test(text($('#main'))), 'Credit checks opens');
await go('settings'); check(/Title and state fees/.test(text($('#main'))), 'settings open');
check(!did.remote.length, 'nothing went online on a phone that isn\'t connected');

// ---------- office, connected ----------
ses = { linked: true, uid: 'u1', email: 'o@lot.test', name: 'Omar', dealer: 'phone', dealerName: 'Lone Star Motors', role: 'owner' };
online.list = a => ({ data: a.path.endsWith('/members') ? [['u1', { uid: 'u1', name: 'Omar', email: 'o@lot.test', role: 'owner' }], ['u2', { uid: 'u2', name: 'Sam', email: 's@lot.test', role: 'sales' }]]
  : a.path.endsWith('/approvals') ? [['a1', { status: 'pending', collection: 'vehicles', docId: 'p2', changes: { price: 7500 }, before: { price: 7900 }, assistant: 'Claude', created: Date.now() }]] : [] });
online.write = () => ({}); online.dealer = a => { for (const [k, v] of Object.entries(a.data)) put(dealer, k, v); return {}; };
w.__phoneChanged(); await wait();
await go('team'); await wait(80); check(/Sam/.test(text($('#mem'))), 'Team lists the people'); await click('#inv'); set('email', 'New@Lot.test'); await click('#send');
check(did.remote.some(a => a.op === 'write' && a.path === 'invites/new@lot.test' && a.mode === 'set'), 'an invite is sent');
const before = did.remote.length; online.list = () => ({ code: 'unavailable', message: 'No internet right now.' });
await go('accounts'); await go('team'); await wait(80); check(did.remote.length > before && /couldn't be shown/.test(text($('#main'))), 'without internet Team says so');
await go('settings'); set('docFee', '175'); await click('#save');
check(did.remote.some(a => a.op === 'dealer' && a.data.docFee === 175) && dealer.docFee === 175, 'shared settings are saved online');
check(!did.remote.some(a => a.path?.includes('/activity') && /^(added|changed) (payment|expense)/.test(a.data?.tool)), 'the log isn\'t written twice');
check(!errors.length, 'no page errors' + (errors.length ? ': ' + errors.slice(0, 3).join(' | ') : ''));
console.log(fails ? `\n${fails} OF ${count} FAILED` : `\nALL ${count} PASSED`);
process.exit(fails ? 1 : 0);
