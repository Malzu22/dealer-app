// The real website code with the real Firebase library against the local Auth and Firestore emulators:
// one person in the app (jsdom) and a second one working at the same time. Nothing here can reach a live project.
// Run: npx firebase emulators:exec --only auth,firestore --project demo-dealer-desk "node tools/webtest/emulator.test.mjs"
import 'fake-indexeddb/auto';
import { JSDOM, VirtualConsole } from 'jsdom';
import fs from 'node:fs';
import path from 'node:path';
import { createRequire, registerHooks } from 'node:module';
import { pathToFileURL } from 'node:url';
import { initializeApp } from 'firebase/app';
import * as A from 'firebase/auth';
import * as S from 'firebase/firestore';

const HERE = path.dirname(new URL(import.meta.url).pathname), WEB = path.join(HERE, '../../web'), PROJ = 'demo-dealer-desk';
let fails = 0, count = 0;
const check = (ok, m) => { count++; console.log((ok ? 'PASS ' : 'FAIL ') + m); if (!ok) fails++; };
const wait = ms => new Promise(r => setTimeout(r, ms));
const until = async (f, ms = 8000) => { const t = Date.now(); for (;;) { let r; try { r = await f(); } catch { r = false; } if (r) return r; if (Date.now() - t > ms) return false; await wait(60); } };
const refused = p => p.then(() => false, e => /permission|PERMISSION/.test(e.code + e.message));
// the emulator's admin door: sees everything, skips the rules
const AUTH = 'http://127.0.0.1:9099', FS = 'http://127.0.0.1:8080';
await fetch(`${AUTH}/emulator/v1/projects/${PROJ}/accounts`, { method: 'DELETE', headers: { Authorization: 'Bearer owner' } });
await fetch(`${FS}/emulator/v1/projects/${PROJ}/databases/(default)/documents`, { method: 'DELETE' });
const val = v => 'mapValue' in v ? obj(v.mapValue.fields) : 'arrayValue' in v ? (v.arrayValue.values || []).map(val) : 'integerValue' in v ? Number(v.integerValue) : Object.values(v)[0];
const obj = f => Object.fromEntries(Object.entries(f || {}).map(([k, v]) => [k, val(v)]));
const admin = async p => { const r = await fetch(`${FS}/v1/projects/${PROJ}/databases/(default)/documents/${p}?pageSize=300`, { headers: { Authorization: 'Bearer owner' } }); const j = await r.json(); return j.documents ? j.documents.map(d => ({ id: d.name.split('/').pop(), ...obj(d.fields) })) : j.fields ? obj(j.fields) : r.ok ? [] : null; };
const confirmEmail = async email => { const j = await (await fetch(`${AUTH}/emulator/v1/projects/${PROJ}/oobCodes`)).json(); const c = j.oobCodes.filter(o => o.email === email && o.requestType === 'VERIFY_EMAIL').at(-1); await fetch(c.oobLink); };

const errors = [], vc = new VirtualConsole(); let reloads = 0;
vc.on('jsdomError', e => { if (/navigation/i.test(e.message)) reloads++; else if (!/not implemented/i.test(e.message)) errors.push(e.message); });
const dom = new JSDOM('<!doctype html><body><div id="app"></div></body>', { url: 'http://localhost:5000/', pretendToBeVisual: true, virtualConsole: vc }), w = dom.window;
const G = (k, v) => Object.defineProperty(globalThis, k, { value: v, configurable: true, writable: true });
for (const k of ['document', 'location', 'history', 'localStorage', 'sessionStorage', 'navigator', 'MutationObserver', 'HTMLElement', 'KeyboardEvent', 'XMLHttpRequest']) G(k, w[k]);
G('window', w); G('self', w); w.indexedDB = indexedDB; w.scrollTo = () => {};
let dialogs = [], answer = true; G('confirm', m => { dialogs.push(m); return answer; }); w.confirm = globalThis.confirm;
G('createImageBitmap', async () => ({ width: 1200, height: 900 }));
w.HTMLCanvasElement.prototype.getContext = () => ({ fillRect() {}, drawImage() {} }); w.HTMLCanvasElement.prototype.toDataURL = function () { return 'data:image/jpeg;base64,' + Buffer.from('x'.repeat(this.width > 500 ? 200000 : 3000)).toString('base64'); };
const downloads = []; URL.createObjectURL = b => { downloads.push(b); return 'blob:x'; }; URL.revokeObjectURL = () => {}; w.HTMLAnchorElement.prototype.click = function () { if (!this.download) this.dispatchEvent(new w.MouseEvent('click', { bubbles: true, cancelable: true })); };
G('FileReader', class { readAsArrayBuffer(b) { b.arrayBuffer().then(r => { this.result = r; this.onload?.({ target: this }); }); } });
const real = globalThis.fetch;
G('fetch', async (req, o) => { const u = String(req?.url || req); if (u.startsWith('file:')) return new Response(fs.readFileSync(new URL(u))); if (!/^(data:|http:\/\/(localhost|127\.0\.0\.1))/.test(u)) throw new Error('blocked: ' + u); return real(req, o); }); w.fetch = globalThis.fetch;
process.on('unhandledRejection', e => errors.push('unhandled: ' + (e?.stack || e)));
// Never the live settings: with no config the site uses the demo project on localhost.
registerHooks({ load: (u, c, next) => u.endsWith('/firebase-config.js') ? { format: 'module', source: 'export const FIREBASE_CONFIG = null;', shortCircuit: true } : next(u, c) });
w.JSZip = createRequire(import.meta.url)(path.join(WEB, 'vendor/jszip.min.js'));
const L = await import(pathToFileURL(path.join(WEB, 'js/logic.js')).href);
for (const k of new Set([...L.VEHICLE_FIELDS, ...L.CUSTOMER_FIELDS, ...L.DEAL_FIELDS, 'pw', 'pw2', 'slug', 'email', 'role'])) if (!(k in w.HTMLFormElement.prototype)) Object.defineProperty(w.HTMLFormElement.prototype, k, { get() { return this.elements.namedItem(k) || undefined; } });

const $ = (s, el = w.document) => el.querySelector(s), $$ = (s, el = w.document) => [...el.querySelectorAll(s)], top = () => $$('.modal-back').at(-1), text = (el = w.document.body) => el.textContent.replace(/\s+/g, ' ');
const set = (n, v) => { const i = $(`[name="${n}"]`, top() || w.document); i.value = v; for (const t of ['input', 'change']) i.dispatchEvent(new w.Event(t, { bubbles: true })); };
const go = async h => { w.location.hash = '#/' + h; await wait(60); };
const save = async () => { $('#save', top()).click(); return until(() => !top()); };

const { config } = await import(pathToFileURL(path.join(WEB, 'js/fb.js')).href);
check(config.projectId === PROJ, 'the test uses the demo project');
await import(pathToFileURL(path.join(WEB, 'js/app.js')).href);
check(await until(() => $('#email')), 'sign-in page opens with the real library');
$('#swap').click(); $('#name').value = 'Olivia Owner'; $('#email').value = 'owner@a.test'; $('#pw').value = 'password-1'; $('#go').click();
check(await until(() => $('#verify')), 'owner signs up'); set('name', 'A Motors'); $('#make').click();
check(await until(() => /A Motors/.test($('.cl-name')?.textContent || '')), 'creates the dealership: ' + ($('#err')?.textContent || ''));
const did = (await admin('dealers'))[0].id, P = 'dealers/' + did;

await go('inventory'); $('#add').click(); for (const [k, v] of Object.entries({ vin: 'WMWXP7C55K2A12345', make: 'Mini', model: 'Cooper', year: '2019', price: '15900', special_price: '14900', cost: '11000', key_code: 'K9' })) set(k, v);
await $('#pf', top()).onchange({ target: { files: [new File(['a'], 'a.jpg'), new File(['b'], 'b.jpg')] } });
check(await save(), 'car saves with 2 photos'); let car = (await admin(P + '/vehicles'))[0]; check(car.key_code === 'K9' && car.special_price === 14900 && !!car.rev && car.photos.length === 2, 'car on the server has its new fields, photos and the server time');
await go('customers'); $('#add').click(); set('first', 'Ana'); set('last', 'Lopez'); set('county', 'Bexar'); check(await save(), 'customer saves'); const cust = (await admin(P + '/customers'))[0];
await go('deals'); $('#add').click(); set('customer_id', cust.id); set('vehicle_id', car.id); set('trade_make', 'Ford'); set('trade_allowance', '900'); check(await save(), 'deal saves'); let deal = (await admin(P + '/deals'))[0];
check(deal.trade_make === 'Ford' && deal.title_fee === 33 && deal.price === 14900, 'deal on the server has trade-in and fee lines'); check(await until(async () => (await admin(P + '/vehicles'))[0].status === 'pending'), 'car is held by the deal');

// a second person, on their own device
const app2 = initializeApp({ apiKey: 'demo', projectId: PROJ }, 'two'), au2 = A.initializeAuth(app2, { persistence: A.inMemoryPersistence }), db2 = S.initializeFirestore(app2, { localCache: S.memoryLocalCache() });
A.connectAuthEmulator(au2, AUTH, { disableWarnings: true }); S.connectFirestoreEmulator(db2, '127.0.0.1', 8080);
await go('team'); await until(() => $('#inv')); $('#inv').click(); set('email', 'sam@a.test'); set('role', 'sales'); $('#send', top()).click(); check(await until(() => !top()), 'owner invites sales');
const u2 = (await A.createUserWithEmailAndPassword(au2, 'sam@a.test', 'password-2')).user, ref = (...p) => S.doc(db2, 'dealers', did, ...p);
const join = () => S.setDoc(ref('members', u2.uid), { uid: u2.uid, email: 'sam@a.test', name: 'Sam', role: 'sales', dealerId: did, dealerName: 'A Motors', joined: Date.now() });
check(await refused(join()), 'can\'t join before confirming the email'); await A.sendEmailVerification(u2); await confirmEmail('sam@a.test'); await u2.reload(); await u2.getIdToken(true); await join(); check(true, 'joins after confirming');
const st = d => ({ ...d, updated: Date.now(), updated_by: 'Sam', rev: S.serverTimestamp() });
await go('inventory'); $('#main tr.click').click(); await S.setDoc(ref('vehicles', car.id), st({ price: 15500, color: 'Green' }), { merge: true }); await wait(400);
set('miles', '41000'); await save(); car = (await admin(P + '/vehicles'))[0]; check(car.price === 15500 && car.color === 'Green' && car.miles === 41000, 'two people editing one car keep both changes');
$('#main tr.click').click(); await S.setDoc(ref('vehicles', car.id), st({ price: 15000 }), { merge: true }); await wait(400); dialogs = []; answer = false; set('price', '16000'); await save(); answer = true; check(/Sam changed this/.test(dialogs[0]) && (await admin(P + '/vehicles'))[0].price === 15000, 'a real clash asks and keeps theirs on Cancel');
check(await refused(S.setDoc(ref('vehicles', car.id), st({ cost: 1 }), { merge: true })) && await refused(S.deleteDoc(ref('customers', cust.id))) && await refused(S.setDoc(ref('deals', deal.id), st({ deleted: 5 }), { merge: true })), 'sales can\'t change cost, erase or delete');

const carNow = async () => (await admin(P + '/vehicles')).find(v => v.id === car.id); // the trade-in joins the stock when the deal is sold
await go('deals'); $('#main tr.click').click(); set('stage', 'sold'); await save(); check(await until(async () => (await carNow()).status === 'sold' && (await admin(P + '/customers'))[0].status === 'sold'), 'sold deal marks car and buyer sold');
$('#main tr.click').click(); $('#del', top()).click(); await until(() => !top()); check(await until(async () => (await carNow()).status === 'available') && (await admin(P + '/deals'))[0].deleted > 0, 'deleting the deal frees the car and keeps the record');
await go('settings'); $('[data-back]').click(); check(await until(async () => !(await admin(P + '/deals'))[0].deleted && (await carNow()).status === 'sold' && (await admin(P + '/customers'))[0].status === 'sold'), 'bringing it back works on the server');

$('#bk').click(); await until(() => /^Saved/.test($('#bkmsg')?.textContent || ''), 15000); check(/2 cars, 1 customers, 1 deals and 2 photos/.test($('#bkmsg')?.textContent || ''), 'backup made: ' + $('#bkmsg')?.textContent);
const snap = async () => JSON.stringify(await Promise.all(['vehicles', 'customers', 'deals', 'photos'].map(async c => (await admin(`${P}/${c}`)).map(({ rev, updated, updated_by, ...x }) => Object.entries(x).sort()).sort())));
const before = await snap(); for (const c of ['vehicles', 'customers', 'deals', 'photos']) for (const r of await admin(`${P}/${c}`)) await real(`${FS}/v1/projects/${PROJ}/databases/(default)/documents/${P}/${c}/${r.id}`, { method: 'DELETE', headers: { Authorization: 'Bearer owner' } });
await wait(400); await go('settings'); const rs = $('#rs'); Object.defineProperty(rs, 'files', { value: [downloads.at(-1)] }); rs.dispatchEvent(new w.Event('change')); await until(() => $('#rgo', top())); $('#rgo', top()).click(); const shut = await until(() => !top(), 15000), after = await snap(), rowsOf = x => JSON.parse(x).map(l => l.map(Object.fromEntries)), was = rowsOf(before), is = rowsOf(after);
const lost = was.flatMap((l, i) => l.flatMap(r => { const n = is[i].find(q => q.id === r.id); return !n ? [`${r.id} is missing`] : [...new Set([...Object.keys(r), ...Object.keys(n)])].filter(k => JSON.stringify(r[k]) !== JSON.stringify(n[k])).map(k => `${['car', 'customer', 'deal', 'photo'][i]} ${k}: was ${JSON.stringify(r[k])}, now ${JSON.stringify(n[k])}`.slice(0, 200)); }));
check(shut && !lost.length && after === before, 'after wiping the server, restore brings back every record and photo exactly ' + lost.join('; '));

$('#ppf').pw.value = $('#ppf').pw2.value = 'new-password-3'; $('#setpw').click(); check(await until(() => /changed/i.test($('#pwmsg').textContent)), 'password changes: ' + $('#pwmsg').textContent);
await go('team'); await until(() => $('[data-role]')); const sel = $('[data-role]'); sel.value = 'manager'; sel.dispatchEvent(new w.Event('change')); check(await until(async () => (await admin(`${P}/members/${u2.uid}`)).role === 'manager'), 'owner makes Sam a manager');
await S.updateDoc(ref('vehicles', car.id), st({ cost: 12000 })); check(true, 'who can then change cost');
await go('team'); await until(() => $('#mem [data-rm]')); $('#mem [data-rm]').click(); check(await until(async () => refused(S.getDocs(S.collection(db2, 'dealers', did, 'vehicles')))), 'removed, Sam loses access right away');
check((await admin(P + '/activity')).every(a => a.uid), 'every log entry has the person\'s id');

// demoted owner: make Sam owner on the server, then remove Olivia while her screen is open
await real(`${FS}/v1/projects/${PROJ}/databases/(default)/documents/${P}/members/${(await admin(P + '/members'))[0].id}`, { method: 'DELETE', headers: { Authorization: 'Bearer owner' } });
check(await until(() => /no longer have access/.test(text())), 'a removed person\'s screen closes with the real rules');
check(errors.length === 0, 'no page errors ' + errors.join(' | '));
console.log(fails ? `\n${fails} of ${count} FAILED` : `\nALL ${count} PASSED`); process.exit(fails ? 1 : 0);
