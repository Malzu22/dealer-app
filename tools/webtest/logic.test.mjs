// Rules of the website that don't need a page: saved fields, deal effects, conflicts, imports and restores.
// Run: node --test tools/webtest/logic.test.mjs
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import * as L from '../../web/js/logic.js';
import * as R from '../../web/js/records.js';
const read = p => readFileSync(new URL('../../' + p, import.meta.url), 'utf8');
const app = read('web/js/app.js');

test('every field on the car, customer and deal forms is in the saved lists', () => {
  const body = (a, b) => app.slice(app.indexOf(a), app.indexOf(b, app.indexOf(a)));
  const names = src => [...new Set([...src.matchAll(/\bfield\('(\w+)'/g), ...src.matchAll(/ name="(\w+)"/g)].map(m => m[1]))];
  const forms = [['car', body('function vehicleForm(', '\nconst formButton'), L.VEHICLE_FIELDS], ['customer', body('function customerForm(', '\n// ----- deals'), L.CUSTOMER_FIELDS],
    ['deal', body('function dealForm(', '\nfunction nextDealNo'), L.DEAL_FIELDS]];
  for (const [what, src, list] of forms) {
    const f = names(src);
    assert.ok(f.length > 20, `${what} form fields found (${f.length})`);
    assert.deepEqual(f.filter(n => !list.includes(n)), [], `${what} form fields that would be lost on save`);
  }
  assert.deepEqual(L.FEE_KEYS.filter(k => !L.DEAL_FIELDS.includes(k) || !L.NUMBER_FIELDS.has(k)), []);
  // number inputs must be saved as numbers
  const nums = [...app.matchAll(/field\('(\w+)', '[^']*', x\.\w+, \{ type: 'number' \}\)/g)].map(m => m[1]);
  assert.ok(nums.length > 15); assert.deepEqual(nums.filter(n => !L.NUMBER_FIELDS.has(n)), []);
});
test('both copies of the shared logic match', () => assert.equal(read('web/js/logic.js'), read('functions/logic.js')));
test('firestore.rules lists the same restricted fields as the website', () => {
  const rules = read('firestore.rules');
  assert.ok(rules.includes('[' + L.COST_FIELDS.map(k => `'${k}'`).join(', ') + ']'));
  assert.ok(rules.includes('[' + [...L.AFTER_SALE_FIELDS, 'updated', 'updated_by', 'rev'].map(k => `'${k}'`).join(', ') + ']'));
});
test('all writes to the shared collections go through the store', () => {
  for (const f of ['web/js/app.js', 'web/js/datacare.js']) assert.doesNotMatch(read(f), /(setDoc|addDoc|updateDoc)\((dref|dcol|ctx\.dref|ctx\.dcol)\('(vehicles|customers|deals|notes|payments)'/, f);
});
test('assistants: every money field on a car waits for approval', () => {
  for (const k of ['cost', 'recon', 'price', 'special_price', 'msrp', 'min_down', 'pack', 'write_down', 'title', 'sold_date']) assert.equal(!!L.needsApproval('vehicles', { [k]: 5 }, false), true, k);
  assert.equal(!!L.needsApproval('vehicles', { special_price: 5 }, true), true);
  assert.equal(!!L.needsApproval('vehicles', { color: 'Red', location: 'A1' }, false), false);
  assert.equal(L.needsApproval('deals', { notes: 'x' }, false), true);
});
test('numbers that can\'t be right', () => {
  const bad = o => L.badNumbers([...new Set([...L.VEHICLE_FIELDS, ...L.DEAL_FIELDS])], o).length;
  for (const o of [{ price: -1 }, { price: 'abc' }, { year: 216 }, { year: 2999 }, { apr: 200 }, { tax_rate: 625 }, { term: 700 }, { term: 2.5 }, { cost: 1e9 }, { title_fee: -3 }]) assert.equal(bad(o), 1, JSON.stringify(o));
  for (const o of [{}, { price: '' }, { price: 0 }, { year: 2019 }, { back_gross: -200 }, { apr: 18 }, { tax_rate: 6.25 }]) assert.equal(bad(o), 0, JSON.stringify(o));
});
test('only changed fields are sent; blank, missing and 0 are the same', () => {
  assert.deepEqual(R.changedFields({ price: 5, color: 'Red', photos: [{ id: 'a' }] }, { price: '5', color: 'Red ', pack: 0, notes: '', trim: 'S', photos: [{ id: 'a' }] }), { trim: 'S' });
  assert.deepEqual(R.changedFields(null, { a: 1 }), { a: 1 });
  assert.deepEqual(R.changedFields({ notes: 'x' }, { notes: '' }), { notes: '' });
});
test('a conflict is only a field both people changed to different values', () => {
  const base = { price: 1, color: 'a' };
  assert.equal(R.conflicts(base, { price: 2, color: 'a' }, { color: 'b' }).length, 0);
  assert.equal(R.conflicts(base, { price: 2, color: 'a' }, { price: 2 }).length, 0);
  assert.deepEqual(R.conflicts(base, { price: 2, color: 'a' }, { price: 3 }).map(c => c.field), ['price']);
});

const cars = (a = 'available', b = 'available') => [{ id: 'A', status: a, sold_date: a === 'sold' ? '2026-12-01' : '' }, { id: 'B', status: b }];
const eff = (before, after, vehicles, deals = [], customers = []) => Object.fromEntries(R.dealEffects(before, after, { vehicles, deals, customers }).map(e => [e.id, e.changes]));
const dl = o => ({ id: 'd', vehicle_id: 'A', stage: 'pending', date: '2026-12-05', ...o });
test('a deal keeps its car in step', () => {
  assert.deepEqual(eff(null, dl(), cars()), { A: { status: 'pending' } });
  assert.deepEqual(eff(null, dl({ stage: 'sold' }), cars()), { A: { status: 'sold', sold_date: '2026-12-05' } });
  assert.deepEqual(eff(dl(), dl({ vehicle_id: 'B' }), cars('pending')), { A: { status: 'available', sold_date: '' }, B: { status: 'pending' } });
  assert.deepEqual(eff(dl({ stage: 'sold' }), dl({ stage: 'sold', vehicle_id: 'B' }), cars('sold')), { A: { status: 'available', sold_date: '' }, B: { status: 'sold', sold_date: '2026-12-05' } });
  assert.deepEqual(eff(dl({ stage: 'sold' }), dl({ stage: 'cancelled' }), cars('sold')), { A: { status: 'available', sold_date: '' } });
  assert.deepEqual(eff(dl({ stage: 'sold' }), dl(), cars('sold')), { A: { status: 'pending', sold_date: '' } });
  assert.deepEqual(eff(dl({ stage: 'sold' }), null, cars('sold')), { A: { status: 'available', sold_date: '' } }, 'deleted');
  assert.deepEqual(eff(dl({ stage: 'cancelled' }), null, cars('pending')), {}, 'deleting a dead deal frees nothing');
});
test('a car another deal still holds isn\'t freed, and one marked sold by hand isn\'t changed', () => {
  const o = dl({ id: 'o' });
  assert.deepEqual(eff(dl(), null, cars('pending'), [dl(), o]), {});
  assert.deepEqual(eff(dl({ stage: 'sold' }), null, cars('sold'), [o]), { A: { status: 'pending', sold_date: '' } });
  assert.deepEqual(eff(dl(), null, cars('sold')), {}, 'sold by hand while a pending deal was on it');
  assert.deepEqual(eff(dl(), null, cars('pending'), [{ ...o, deleted: 5 }]), { A: { status: 'available', sold_date: '' } }, 'deleted deals don\'t hold cars');
});
test('the buyer follows the deal', () => {
  const c = s => [{ id: 'C', status: s }], q = o => dl({ customer_id: 'C', ...o });
  assert.deepEqual(eff(null, q(), [], [], c('lead')), { C: { status: 'active' } });
  assert.deepEqual(eff(q(), q({ stage: 'sold' }), [], [], c('active')), { C: { status: 'sold' } });
  assert.deepEqual(eff(q({ stage: 'sold' }), null, [], [], c('sold')), { C: { status: 'lead' } });
  assert.deepEqual(eff(q({ stage: 'sold' }), null, [], [q({ id: 'x', stage: 'sold' })], c('sold')), {}, 'bought another car before');
});
test('duplicate warnings', () => {
  const vs = [{ id: '1', vin: 'WMWXP7C55K2A12345', stock: '10', status: 'available' }, { id: '2', stock: '11', status: 'sold' }, { id: '3', stock: '12', status: 'available', deleted: 1 }];
  assert.equal(R.vehicleWarnings({ vin: 'wmwxp7c55k2a12345', stock: '10' }, 'n', vs).length, 2);
  assert.equal(R.vehicleWarnings({ vin: '', stock: '11' }, 'n', vs).length, 0, 'a sold car\'s stock number can be used again');
  assert.equal(R.vehicleWarnings({ stock: '12' }, 'n', vs).length, 0);
  assert.equal(R.vehicleWarnings(vs[0], '1', vs).length, 0);
  assert.equal(R.dealWarnings({ deal_no: '5', vehicle_id: 'A' }, 'n', [{ id: 'd', deal_no: '5', vehicle_id: 'A', stage: 'pending' }]).length, 2);
  assert.equal(R.dealWarnings({ deal_no: '6', vehicle_id: 'A' }, 'n', [{ id: 'd', deal_no: '5', vehicle_id: 'A', stage: 'cancelled' }]).length, 0);
});
test('dashboard ignores deleted records but keeps a deleted car\'s cost in the gross', () => {
  const t = L.today();
  const s = L.summary({ vehicles: [{ id: 'A', cost: 1000, recon: 100, deleted: 1, status: 'sold' }, { id: 'B', status: 'available', price: 5, title: 'missing', deleted: 1 }], customers: [{ status: 'lead', deleted: 1 }], deals: [{ stage: 'sold', date: t, vehicle_id: 'A', price: 2000 }, { stage: 'pending', deleted: 1 }] });
  assert.deepEqual([s.grossThisMonth, s.activeInventory, s.missingTitles, s.openLeads, s.pendingDeals], [900, 0, 0, 0, 0]);
});

const phone = o => ({ app: 'Dealer Desk', vehicles: [{ id: 1, vin: '1HGCM82633A004352', make: 'Honda', updated: 100 }], customers: [], deals: [], notes: [], ...o });
const cur = o => ({ vehicles: [], customers: [], deals: [], notes: [], ...o });
test('phone import: matching, newer records, blanks and deleted ones', () => {
  assert.equal(R.planImport(phone(), cur()).writes[0][1], 'phone-v-1');
  assert.equal(R.planImport(phone({ device: 'ab12' }), cur()).writes[0][1], 'phone-ab12-v-1');
  const mine = { id: 'web1', vin: '1HGCM82633A004352', make: 'Honda', color: 'Red', updated: 50, updated_by: 'Ana' };
  let p = R.planImport(phone({ vehicles: [{ id: 1, vin: '1HGCM82633A004352', make: 'Honda', color: '', miles: 9, updated: 100 }] }), cur({ vehicles: [mine] }));
  assert.equal(p.writes[0][1], 'web1', 'same VIN is the same car'); assert.equal('color' in p.writes[0][2], false, 'a blank doesn\'t erase'); assert.equal(p.writes[0][2].miles, 9);
  p = R.planImport(phone(), cur({ vehicles: [{ ...mine, updated: 500, make: 'Acura' }] })); assert.equal(p.writes.length, 0); assert.equal(p.skipped.newer, 1);
  p = R.planImport(phone(), cur({ vehicles: [{ id: 'phone-v-1', vin: '1HGCM82633A004352', deleted: 5 }] })); assert.equal(p.writes.length, 0); assert.equal(p.skipped.deleted, 1);
  p = R.planImport(phone(), cur({ vehicles: [{ id: 'phone-v-1', vin: '2T1BURHE5JC123456', updated_by: 'Phone import' }] })); assert.match(p.writes[0][1], /^phone-v-1-/, 'another phone\'s car 1 is left alone');
  assert.throws(() => R.planImport({ app: 'x' }, cur()), /isn't a Dealer Desk/); assert.throws(() => R.planImport(null, cur()));
});
test('phone import: two cars without VINs stay two cars, and deals follow their own car', () => {
  const p = R.planImport(phone({ vehicles: [{ id: 1, make: 'A', stock: '1' }, { id: 2, make: 'B', stock: '2' }], customers: [{ id: 7, first: 'X' }], deals: [{ id: 1, deal_no: '1', vehicle_id: 2, customer_id: 7 }] }), cur());
  assert.equal(p.writes.length, 4); const d = p.writes.find(w => w[0] === 'deals')[2]; assert.equal(d.vehicle_id, 'phone-v-2'); assert.equal(d.customer_id, 'phone-c-7');
});
test('phone import: payments, expenses and closed periods come in once', () => {
  const b = phone({ deals: [{ id: 3, deal_no: '1', vehicle_id: 1, customer_id: 0 }],
    payments: [{ id: 1, deal_id: 3, customer_id: 0, date: '2026-12-01', amount: 500, kind: 'down', method: 'cash', updated: 5 }, { id: 2, deal_id: 3, date: '2026-12-01', amount: 500, kind: 'down', method: 'cash', updated: 6 }, { id: 3, deal_id: 99, date: '2026-12-01', amount: 1 }],
    expenses: [{ id: 1, date: '2026-12-02', amount: 1200, category: 'rent', vendor: 'Landlord', updated: 5 }],
    taxperiods: [{ id: 1, period: 'vit-2026-11', closed: true, total: 5 }, { id: 2, period: '../x' }] });
  const p = R.planImport(b, cur()), of = c => p.writes.filter(w => w[0] === c);
  assert.equal(of('payments').length, 2, 'two equal payments on one day are two payments; one without its deal stays out');
  assert.equal(of('payments')[0][2].deal_id, 'phone-d-3'); assert.equal('id' in of('payments')[0][2], false);
  assert.equal(of('expenses')[0][2].vendor, 'Landlord'); assert.deepEqual(of('taxperiods'), [['taxperiods', 'vit-2026-11', { closed: true, total: 5 }]]);
  assert.match(R.importSummary(p), /2 payments and 1 expense/);
  const now = cur({}); for (const [c, id, d] of p.writes) (now[c] = now[c] || []).push({ ...d, id, updated_by: 'Phone import' });
  assert.equal(R.planImport(b, now).writes.length, 0, 'the same backup again changes nothing');
  now.payments[0].void = true; now.payments.forEach((x, i) => { x.id = 'web' + i; });
  assert.equal(R.planImport(b, now).writes.filter(w => w[0] === 'payments').length, 0, 'the same money recorded here is not doubled, and a void stays');
});
test('restore: both ways', () => {
  const b = { app: 'Dealer Desk', kind: 'website', records: { vehicles: { a: { price: 1 }, b: { price: 1 }, c: { price: 1 }, d: { price: 1 } } } };
  const now = { vehicles: [{ id: 'a', price: 1, rev: 9 }, { id: 'b', price: 2 }, { id: 'c', price: 1, deleted: 5 }, { id: 'z', price: 7 }] };
  let r = R.planRestore(b, now, 'missing'); assert.deepEqual(r.count, { added: 1, restored: 1, filled: 0, replaced: 0, kept: 1, same: 1 }); assert.deepEqual(r.writes.map(w => w[1]).sort(), ['c', 'd']);
  r = R.planRestore(b, now, 'all'); assert.deepEqual(r.count, { added: 1, restored: 1, filled: 0, replaced: 1, kept: 0, same: 1 }); assert.equal(r.writes.find(w => w[1] === 'b')[2].price, 1);
  assert.throws(() => R.planRestore({ app: 'Dealer Desk' }, now));
  // An erased customer that a late save brought back with only a status gets the rest from the backup; a detail someone emptied stays empty.
  const half = { app: 'Dealer Desk', kind: 'website', records: { customers: { h: { first: 'Ana', last: 'Lopez', phone: '210', email: '', status: 'lead' } } } };
  r = R.planRestore(half, { customers: [{ id: 'h', status: 'sold' }] }); assert.deepEqual(r.writes, [['customers', 'h', { first: 'Ana', last: 'Lopez', phone: '210' }, true]]); assert.equal(r.count.filled, 1);
  r = R.planRestore(half, { customers: [{ id: 'h', first: 'Ana', last: 'Lopez', phone: '', email: '', status: 'sold' }] }); assert.equal(r.writes.length, 0); assert.equal(r.count.kept, 1);
});
test('backup reminder', () => {
  const day = 864e5, n = Date.now();
  assert.equal(R.backupDue({ created: n - 3 * day }, true), false); assert.equal(R.backupDue({ created: n - 9 * day }, true), true);
  assert.equal(R.backupDue({ created: n - 90 * day, lastBackup: n - 2 * day }, true), false); assert.equal(R.backupDue({ created: 0, lastBackup: n - 8 * day }, true), true); assert.equal(R.backupDue({ created: n - 90 * day }, false), false);
});
