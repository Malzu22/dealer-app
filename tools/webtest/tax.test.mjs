// Tax periods and the paperwork checklist, on made-up deals worked out by hand.
// Run: node --test tools/webtest/tax.test.mjs
import { test } from 'node:test';
import assert from 'node:assert/strict';
import * as T from '../../web/js/tax.js';
import { check, maxApr, odometerNeeded } from '../../web/js/compliance.js';
import * as L from '../../web/js/logic.js';

const V = (id, o = {}) => ({ id, stock: id, vin: ('1TESTVIN0000000' + id).slice(-17).padStart(17, '1'), year: 2018, make: 'Test', model: id, cost: 5000, recon: 500, status: 'sold', acquired: '2026-01-15', ...o });
const C = (id, o = {}) => ({ id, first: 'Buyer', last: id, county: 'Bexar', state: 'TX', ...o });
const Dl = (id, veh, cust, date, o = {}) => ({ id, deal_no: id, vehicle_id: veh, customer_id: cust, date, type: 'cash', stage: 'sold', price: 10000, tax_rate: 6.25, inv_tax_rate: 0.2, ...o });
const all = (deals, vehicles, customers) => ({ deals, vehicles: vehicles || [...new Set(deals.map(d => d.vehicle_id))].map(v => V(v)), customers: customers || [...new Set(deals.map(d => d.customer_id))].map(c => C(c)) });
const dealer = { vit: { 2026: { factor: 0.002 } }, businessStart: '2020-05-01', tax: { bhph: true, sfPeriod: 'monthly', payroll: true, entity: 'scorp' } };

test('due dates for 2027 match the calendar worked out from the rules', () => {
  const cal = T.calendar(dealer, '2027-01-01', '2028-01-31');
  const due = (form, period) => cal.find(x => x.form.startsWith(form) && x.period === period)?.due;
  const vit = ['2027-01-11', '2027-02-10', '2027-03-10', '2027-04-12', '2027-05-10', '2027-06-10', '2027-07-12', '2027-08-10', '2027-09-10', '2027-10-11', '2027-11-10', '2027-12-10', '2028-01-10'];
  const sf = ['2027-01-20', '2027-02-22', '2027-03-22', '2027-04-20', '2027-05-20', '2027-06-21', '2027-07-20', '2027-08-20', '2027-09-20', '2027-10-20', '2027-11-22', '2027-12-20', '2028-01-20'];
  let m = '2026-12';
  for (let i = 0; i < 13; i++, m = T.nextMonth(m)) { assert.equal(due('50-246', m), vit[i], 'VIT ' + m); assert.equal(due('14-117', m), sf[i], '14-117 ' + m); }
  assert.equal(due('50-244', '2027'), '2027-02-01');
  assert.deepEqual(['2026-Q4', '2027-Q1', '2027-Q2', '2027-Q3'].map(q => due('941', q)), ['2027-02-01', '2027-04-30', '2027-08-02', '2027-11-01']);
  assert.equal(due('05-102', '2026'), '2027-05-17'); assert.equal(due('1120-S', '2026'), '2027-03-15'); assert.equal(due('1040-ES', '2027-Q4'), '2028-01-18');
  assert.equal(due('OCCC', '2026'), '2027-06-30');
});
test('month: each kind of sale lands in its box and only regular retail sales are taxed', () => {
  const a = all([Dl('1', 'A', 'x', '2026-12-03', { price: 12345.67 }), Dl('2', 'B', 'y', '2026-12-31', { type: 'wholesale', price: 4000 }), Dl('3', 'C', 'z', '2026-11-30'), Dl('4', 'D', 'w', '2027-01-01'),
    Dl('5', 'E', 'q', '2026-12-10', { stage: 'pending' }), Dl('6', 'F', 'r', '2026-12-10', { stage: 'cancelled' }), Dl('7', 'G', 's', '2026-12-10', { deleted: 1 })]);
  const r = T.vitMonth(a, dealer, '2026-12');
  assert.deepEqual(r.rows.map(x => x.deal_no), ['1', '2']);
  assert.deepEqual([r.byType.MV, r.byType.DL], [{ units: 1, amount: 12345.67 }, { units: 1, amount: 4000 }]);
  assert.equal(r.total, 24.69); assert.equal(r.due, '2027-01-11'); assert.match(r.problems.join(), /Deal 5 .*still pending/);
  assert.equal(T.vitMonth(a, {}, '2026-12').total, 0); assert.match(T.vitMonth(a, {}, '2026-12').problems[0], /factor/);
  assert.equal(T.vitMonth(a, { ...dealer, businessStart: '2026-06-01' }, '2026-12').payable, 0);
});
test('a car financed in-house twice in one year is taxed once; five to one buyer is a fleet', () => {
  const re = all([Dl('1', 'A', 'x', '2026-02-01', { type: 'bhph' }), Dl('2', 'A', 'y', '2026-08-01', { type: 'bhph' })]);
  assert.deepEqual(T.sales(re).map(s => s.type), ['MV', 'SS']);
  const f = all([1, 2, 3, 4, 5].map(i => Dl('' + i, 'F' + i, 'fleet', `2026-0${i}-10`)));
  assert.equal(T.vitMonth(f, dealer, '2026-04').byType.MV.units, 1);
  const may = T.vitMonth(f, dealer, '2026-05'); assert.equal(may.byType.FL.units, 1); assert.equal(may.total, 0); assert.match(may.problems.join(), /fifth car/);
  assert.equal(T.vitYear(f, dealer, 2027).byType.FL.units, 5);
});
test('yearly declaration value is retail sales divided by 12', () => {
  const y = T.vitYear(all([1, 2, 3].map(i => Dl('' + i, 'A' + i, 'c' + i, '2026-03-0' + i, { price: 12000 }))), dealer, 2027);
  assert.equal(y.value, 3000); assert.equal(y.due, '2027-02-01'); assert.match(y.problems.join(), /Under five/);
});
const bhph = Dl('9', 'B', 'c', '2026-11-01', { type: 'bhph', price: 10000, trade_allowance: 1000, cash_down: 1500, apr: 0, term: 10, frequency: 'monthly', inv_tax_rate: 0, tax_status: 'deferred', first_due: '2026-12-01', title_filed: '2026-11-20' });
test('in-house ledger: interest by the day, late fees apart, past due counted', () => {
  const d = { ...bhph, apr: 18.25, amount_financed: 7300, payment: 400, term: 24 };
  const l = T.ledger(d, [{ id: 'p', deal_id: '9', date: '2026-12-01', amount: 420, late_fee: 20 }, { id: 'v', deal_id: '9', date: '2026-12-02', amount: 999, void: true }], '2026-12-31');
  assert.equal(l.rows.length, 1); assert.deepEqual([l.interest, l.principal, l.late, l.balance], [109.5, 290.5, 20, 7009.5]); // 7300 × 18.25% ÷ 365 = 3.65 a day × 30
  assert.equal(l.accrued, 105.14); assert.equal(l.pastDue, 0);
  assert.equal(T.ledger(d, [], '2027-01-10').pastDue, 800); assert.equal(T.ledger(d, [], '2027-01-10').daysLate, 40);
});
test('seller-financed tax: comes due with the money and adds up to 6.25% of price less trade', () => {
  const pays = [{ id: 'd', deal_id: '9', kind: 'down', date: '2026-11-01', amount: 1500 }];
  const r = 9000 * 0.0625 + 10000 - 1000 - 1500; // financed at 0%
  for (let i = 0; i < 10; i++) pays.push({ id: 'p' + i, deal_id: '9', kind: 'payment', date: T.dueDate('2026-12-01', 'monthly', i), amount: r / 10 });
  const s = T.sellerFinanced(bhph, pays, C('c'));
  assert.equal(s.taxable, 9000); assert.equal(s.events[0].taxable, 1500);
  assert.ok(Math.abs(s.events.reduce((t, e) => t + e.taxable, 0) - 9000) < 0.02);
  const rep = T.sf117(all([bhph]), pays, { sfPermit: '1' }, '2026-11');
  assert.deepEqual([rep.taxable, rep.line4, rep.discount, rep.total, rep.counties[0].county], [1500, 93.75, 0.47, 93.28, 'Bexar']);
  const sold = T.sellerFinanced({ ...bhph, note_sold: '2026-11-15' }, pays, C('c')); assert.equal(sold.events.find(e => /Contract sold/.test(e.why)).taxable, 7500);
});
test('quarter and year: totals are the sum of their deals, and inventory rolls forward', () => {
  const a = all([Dl('1', 'A', 'x', '2026-10-03', { doc_fee: 150 }), Dl('2', 'B', 'y', '2026-12-20', { type: 'wholesale', price: 4000, inv_tax_rate: 0 }), Dl('3', 'C', 'z', '2026-05-01')],
    [V('A'), V('B'), V('C'), V('S', { status: 'available', cost: 7000, recon: 0, acquired: '2026-11-01' })]);
  const exp = [{ id: 'e', date: '2026-12-01', category: 'rent', amount: 2000, vendor: 'Landlord', method: 'check' }];
  const q = T.results(a, [], exp, dealer, '2026-Q4');
  assert.equal(q.units, 2); assert.equal(q.sales, 14000); assert.equal(q.gross, 14170); assert.equal(q.cost, 11000); assert.equal(q.spent, 2000); assert.equal(q.net, 1170);
  assert.equal(q.beginCost, 11000); assert.equal(q.endCost, 7000); assert.equal(q.purchases, 7000);
  assert.equal(q.vitMonths.length, 3); assert.equal(q.vitOwed, 20);
  const y = T.results(a, [], exp, dealer, '2026'); assert.equal(y.units, 3); assert.equal(y.beginCost + y.purchases - y.endCost, y.cost);
  assert.deepEqual(T.vendors1099(exp, 2026), [{ vendor: 'Landlord', amount: 2000 }]);
});
test('cash over $10,000 is flagged, in one payment or several', () => {
  const a = all([Dl('1', 'A', 'x', '2026-12-01', { price: 12000 })]);
  const w = T.cashWatch(a, [{ id: '1', deal_id: '1', date: '2026-12-01', amount: 6000, method: 'cash' }, { id: '2', deal_id: '1', date: '2026-12-10', amount: 5000, method: 'cash' }]);
  assert.equal(w.length, 1); assert.deepEqual([w[0].total, w[0].date, w[0].due], [11000, '2026-12-10', '2026-12-28']);
  assert.equal(T.cashWatch(a, [{ id: '1', deal_id: '1', date: '2026-12-01', amount: 12000, method: 'check' }]).length, 0);
  assert.equal(T.cashWatch(a, [{ id: '1', deal_id: '1', date: '2026-12-01', amount: 11500, method: 'cashiers' }]).length, 0);
});
test('a closed month shows what changed since', () => {
  const a = all([Dl('1', 'A', 'x', '2026-12-03')]), snap = T.snapshot(T.vitMonth(a, dealer, '2026-12'));
  assert.deepEqual(T.changesSince(snap, T.vitMonth(a, dealer, '2026-12')), []);
  a.deals[0].price = 11000; assert.match(T.changesSince(snap, T.vitMonth(a, dealer, '2026-12')).join(), /\$10,000\.00 to \$11,000\.00/);
});
test('CSV text can not start a formula', () => assert.match(T.csv([['a', 'A']], [{ a: '=1+1' }]), /'=1\+1/));

const has = (l, id) => l.find(x => x.id === id);
test('paperwork checklist follows the kind of deal', () => {
  const p = { license: 'P1', street: '1 A', phone: '1', county: 'Bexar', lateFee: 15, lateDays: 10 }, c = C('c', { street: '1 B', city: 'X', zip: '7', dl_number: '1', dl_expiry: '2028-01-01' }), v = V('A', { miles: 5, year: 2018, vin: '1M8GDM9AXKP042788' });
  const cash = check({ deal: Dl('1', 'A', 'c', '2026-12-01'), vehicle: v, customer: c, dealer: p });
  assert.equal(cash.filter(x => x.state === 'fix').length, 0, JSON.stringify(cash.filter(x => x.state === 'fix')));
  assert.match(has(cash, 'title').title, /Dec 31, 2026/); assert.equal(has(cash, 'emissions').state, 'todo'); assert.ok(!has(cash, 'contract'));
  const own = check({ deal: { ...bhph, date: '2026-12-01', title_filed: '', payment: 200, apr: 40, term: 24 }, vehicle: v, customer: c, dealer: p });
  for (const id of ['apr', 'latefee', 'latedays', 'contract', 'privacy', 'occc', 'trade_equity', 'vtn']) assert.ok(has(own, id), id);
  assert.match(has(own, 'title').title, /Jan 15, 2027/);
  const ws = check({ deal: Dl('1', 'A', 'c', '2026-12-01', { type: 'wholesale' }), vehicle: v, customer: c, dealer: p });
  assert.ok(has(ws, 'tx_14313')); assert.ok(!has(ws, 'buyers_guide'));
  assert.equal(has(check({ deal: Dl('1', 'A', 'c', '2026-12-01'), vehicle: { ...v, year: 2009 }, customer: c, dealer: p }), 'odometer').state, 'ok');
  assert.ok(odometerNeeded(2011, 2030) && !odometerNeeded(2011, 2031) && !odometerNeeded(2010, 2026));
});
test('rate limits match OCCC chart points in the research notes', () => { assert.equal(maxApr(2018, 2026, 0), 0); assert.ok(maxApr(2018, 2026, 24) > 26 && maxApr(2018, 2026, 24) < 28); assert.ok(maxApr(2026, 2026, 60) >= 18); });

test('a repossessed car closes its contract, and its second sale stands on its own', () => {
  const d = { ...bhph, date: '2026-10-01', first_due: '2026-11-01', apr: 18, term: 24, cash_down: 1500, title_filed: '', repo_date: '2026-11-15', repo_value: 4000 };
  const pays = [{ id: 'a', deal_id: '9', date: '2026-10-01', amount: 1500, kind: 'down' }, { id: 'b', deal_id: '9', date: '2026-11-01', amount: 400, kind: 'payment' }];
  const two = Dl('10', 'B2', 'z', '2026-12-05', { type: 'bhph', price: 6000, inv_tax_rate: 0.2 });
  const a = all([d, two], [V('B'), V('B2', { vin: V('B').vin, cost: 4000, recon: 300, source: 'repo', acquired: '2026-11-15', repo_deal: '9' })]);
  const k = L.desk(d), full = { ...d, amount_financed: k.amountFinanced, payment: k.payment, term: k.term };
  const at = T.ledger(full, pays, '2026-11-15'), later = T.ledger(full, pays, '2027-03-01');
  assert.ok(later.repossessed && later.pastDue === 0 && later.payoff === at.payoff);
  // Only money received is taxed: no day-60 rule, nothing on what was never paid.
  const sf = T.sellerFinanced(d, pays); assert.deepEqual(sf.events.map(e => e.why), ['Down payment', 'Payment']); assert.ok(sf.remaining > 0);
  const oct = T.vitMonth(a, dealer, '2026-10'), dec = T.vitMonth(a, dealer, '2026-12');
  assert.equal(oct.total, 20); assert.equal(dec.rows[0].type, 'SS'); assert.equal(dec.total, 0); assert.match(dec.problems.join(), /charged the buyer \$12\.00/);
  assert.equal(T.autoType(a, { ...two, id: undefined }), 'SS');
  const q = T.results(a, pays, [], dealer, '2026-Q4');
  assert.equal(q.cost, 5500 + 4300); assert.equal(q.repos.length, 1);
  assert.equal(q.repos[0].loss, L.r2(at.balance - L.r2(sf.remaining * 0.0625) - 4000)); assert.equal(q.net, L.r2(q.gross - q.cost + q.interest - q.repoLoss));
  assert.equal(q.purchases, L.r2(q.cost + q.endCost - q.beginCost));
  assert.equal(T.occcYear(a, pays, 2026).repossessed, 1);
});
test('a payoff counts as one only when it clears the balance', () => {
  const d = { ...bhph, date: '2026-12-01', title_filed: '2026-12-02', apr: 0 }, part = T.sellerFinanced(d, [{ id: 'p', deal_id: '9', date: '2026-12-10', amount: 1000, kind: 'payoff' }]);
  assert.ok(part.remaining > 0); assert.equal(part.events.at(-1).why, 'Payment');
  const k = L.desk(d), whole = T.sellerFinanced(d, [{ id: 'p', deal_id: '9', date: '2026-12-10', amount: k.amountFinanced, kind: 'payoff' }]); assert.equal(whole.remaining, 0);
});
test('contracts in transit are sales, refunds come off, and too much down is caught', () => {
  const a = all([Dl('1', 'A', 'x', '2026-12-03', { stage: 'in_transit' })], [V('A', { status: 'pending' })]);
  assert.equal(T.inventoryOn(a, '2026-12-31').length, 0);
  assert.equal(T.received([{ kind: 'down', amount: 500 }, { kind: 'refund', amount: 500 }, { kind: 'down', amount: 9, void: true }]), 0);
  assert.equal(L.desk({ type: 'cash', price: 9500, trade_allowance: 15000 }).owedToBuyer, 5500);
  const w = check({ deal: Dl('1', 'A', 'c', '2026-12-01'), vehicle: V('A', { source: 'repo' }), customer: C('c'), dealer: {}, cash: 12000 }); assert.ok(has(w, 'tx_repo') && has(w, 'f8300'));
});
test('a biweekly contract discloses what paying on time really costs, to the cent', () => {
  for (const [frequency, term, k] of [['biweekly', 78, 14], ['weekly', 104, 7]]) {
    const d = { ...bhph, date: '2026-12-10', first_due: T.addDays('2026-12-10', k), trade_allowance: 1000, price: 12500, cash_down: 2000, apr: 17.9, term, frequency, repo_date: '' }, r = L.desk(d);
    const sched = L.amortize(r.amountFinanced, 17.9, r.term, frequency, r.payment), pays = sched.map((s, i) => ({ id: 'p' + i, deal_id: '9', date: T.addDays(d.first_due, k * i), amount: s.payment, kind: 'payment', at: i }));
    const led = T.ledger({ ...d, amount_financed: r.amountFinanced, payment: r.payment, term: r.term }, pays, '2035-01-01');
    assert.ok(Math.abs(led.interest - r.financeCharge) < 0.6, `${led.interest} against ${r.financeCharge}`); assert.ok(led.balance < 1);
  }
});
test('column A is never under column B, and holds the sales taxed at the county', () => {
  const own = { ...bhph, date: '2026-12-01', title_filed: '2026-12-02', repo_date: '' }, a = all([own, Dl('1', 'A', 'x', '2026-12-03', { price: 8000 })]), r = T.sf117(a, [], dealer, '2026-12');
  assert.ok(r.counties[0].receipts >= r.counties[0].taxable + 8000); assert.equal(r.taxable, 1500); assert.equal(r.others.length, 1);
});
test('no inventory tax is charged in a first partial year, and a wrong rate is called out', () => {
  assert.equal(T.vitRate({ ...dealer, businessStart: '2026-03-01' }, 2026), 0); assert.equal(T.vitRate(dealer, 2026), 0.2);
  const a = all([Dl('1', 'A', 'x', '2026-12-03')]);
  assert.match(T.vitMonth(a, { ...dealer, businessStart: '2026-03-01' }, '2026-12').problems.join(), /sends none that year/);
  a.deals[0].inv_tax_rate = 0.1; assert.match(T.vitMonth(a, dealer, '2026-12').problems.join(), /don't match/);
});
