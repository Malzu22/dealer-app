// Tax periods for a Texas dealer: month (inventory tax, Form 50-246), quarter, year (Form 50-244 and the
// figures an accountant asks for), seller-financed sales tax (Form 14-117), cash over $10,000 (Form 8300)
// and every due date. Pure math on the dealership's own records, so node can test it.
// Every total is the sum of the lines returned with it, and each line names its deal.
// Rules read Dec 27, 2026: Tax Code 23.121-23.122, 152.002, 152.041, 152.047; 34 TAC 3.74; Forms 50-246,
// 50-244, 14-117; IRS Pub. 509 (2027), Form 8300 instructions. Dealer Desk prepares figures; it files nothing.
import * as L from './logic.js';
import { titleDue } from './compliance.js';

const n = v => Number(v) || 0;
const r2 = v => Math.round((v + Number.EPSILON * Math.sign(v)) * 100) / 100;
const sum = (rows, f) => r2(rows.reduce((s, r) => s + n(typeof f === 'function' ? f(r) : r[f]), 0));

// ---------- dates ----------
const D = iso => new Date(iso + 'T12:00:00Z');
const I = d => d.toISOString().slice(0, 10);
export const addDays = (iso, k) => { const d = D(iso); d.setUTCDate(d.getUTCDate() + k); return I(d); };
export const dayDiff = (a, b) => Math.round((D(b) - D(a)) / 864e5);
const ymd = (y, m, d) => I(new Date(Date.UTC(y, m - 1, d, 12)));
const nth = (y, m, wd, k) => { const f = new Date(Date.UTC(y, m - 1, 1, 12)); return ymd(y, m, 1 + (wd - f.getUTCDay() + 7) % 7 + 7 * (k - 1)); };
const lastMon = (y, m) => { const l = new Date(Date.UTC(y, m, 0, 12)); return ymd(y, m, l.getUTCDate() - (l.getUTCDay() + 6) % 7); };
const observed = iso => { const w = D(iso).getUTCDay(); return w === 6 ? addDays(iso, -1) : w === 0 ? addDays(iso, 1) : iso; };
/** Federal holidays as observed. */
export function federalHolidays(y) {
  return new Set([observed(ymd(y, 1, 1)), observed(ymd(y + 1, 1, 1)), nth(y, 1, 1, 3), nth(y, 2, 1, 3), lastMon(y, 5), observed(ymd(y, 6, 19)), observed(ymd(y, 7, 4)),
    nth(y, 9, 1, 1), nth(y, 10, 1, 2), observed(ymd(y, 11, 11)), nth(y, 11, 4, 4), observed(ymd(y, 12, 25))]);
}
/** Texas legal holidays (Government Code 662.003). Columbus Day isn't one of them. */
function texasHolidays(y) {
  const thanks = nth(y, 11, 4, 4);
  return new Set([ymd(y, 1, 1), nth(y, 1, 1, 3), nth(y, 2, 1, 3), lastMon(y, 5), ymd(y, 7, 4), nth(y, 9, 1, 1), ymd(y, 11, 11), thanks, ymd(y, 12, 25),
    ymd(y, 1, 19), ymd(y, 3, 2), ymd(y, 4, 21), ymd(y, 6, 19), ymd(y, 8, 27), addDays(thanks, 1), ymd(y, 12, 24), ymd(y, 12, 26)]);
}
const irsHolidays = y => new Set([...federalHolidays(y), observed(ymd(y, 4, 16))]); // District of Columbia: Emancipation Day
const weekend = iso => [0, 6].includes(D(iso).getUTCDay());
/** Moves a due date off a weekend or holiday: 'county' (Tax Code 1.06), 'state' (Comptroller) or 'irs'. */
export function nextBusinessDay(iso, rule = 'state') {
  const hol = { county: texasHolidays, state: federalHolidays, irs: irsHolidays }[rule];
  while (weekend(iso) || hol(+iso.slice(0, 4)).has(iso)) iso = addDays(iso, 1);
  return iso;
}
export function workingDaysAfter(iso, k) {
  while (k > 0) { iso = addDays(iso, 1); const y = +iso.slice(0, 4); if (!weekend(iso) && !federalHolidays(y).has(iso) && !texasHolidays(y).has(iso)) k--; }
  return iso;
}
/** '2026-12', '2026-Q4' or '2026' → { from, to, label, year }. */
export function range(period) {
  let m = /^(\d{4})-(\d{2})$/.exec(period);
  if (m) { const y = +m[1], mo = +m[2]; return { from: ymd(y, mo, 1), to: ymd(y, mo + 1, 0), year: y, kind: 'month', label: D(ymd(y, mo, 1)).toLocaleDateString('en-US', { month: 'long', year: 'numeric', timeZone: 'UTC' }) }; }
  m = /^(\d{4})-Q([1-4])$/.exec(period);
  if (m) { const y = +m[1], q = +m[2]; return { from: ymd(y, q * 3 - 2, 1), to: ymd(y, q * 3 + 1, 0), year: y, kind: 'quarter', label: `${['First', 'Second', 'Third', 'Fourth'][q - 1]} quarter ${y}` }; }
  return { from: period + '-01-01', to: period + '-12-31', year: +period, kind: 'year', label: 'Year ' + period };
}
export const monthOf = iso => iso.slice(0, 7);
export const quarterOf = iso => `${iso.slice(0, 4)}-Q${Math.ceil(+iso.slice(5, 7) / 3)}`;
export const prevMonth = m => monthOf(addDays(m + '-01', -1));
export const nextMonth = m => monthOf(addDays(range(m).to, 1));
const inRange = (iso, g) => !!iso && iso >= g.from && iso <= g.to;

// ---------- sales ----------
export const VIT_TYPES = { MV: 'Motor vehicle inventory', FL: 'Fleet (5 or more to one buyer in the year)', DL: 'Sale to a dealer', SS: 'Subsequent sale (dealer-financed again in the same year)' };
export const TAX_STATUS = { '': 'Paid to the county with the title', deferred: 'In-house: paid to the Comptroller as payments come in', out_of_state: 'Exempt: leaving Texas (Form 14-312)', resale: 'Exempt: resale to a dealer (Form 14-313)' };
const SOLD = ['sold', 'in_transit'];
const dated = d => typeof d.date === 'string' && d.date.length === 10;
const carKey = (d, v) => (v?.vin && v.vin.length === 17 ? v.vin.toUpperCase() : '') || d.vehicle_id || '';

/** Every sale with its car, buyer and inventory tax type, oldest first. all: { deals, vehicles, customers }. */
export function sales(all) {
  const V = new Map(all.vehicles.map(v => [v.id, v])), C = new Map(all.customers.map(c => [c.id, c]));
  const rows = L.live(all.deals).filter(d => SOLD.includes(d.stage) && dated(d))
    .map(d => ({ d, v: V.get(d.vehicle_id) || {}, c: C.get(d.customer_id) || {}, date: d.date }))
    .sort((a, b) => a.date.localeCompare(b.date) || String(a.d.deal_no).localeCompare(String(b.d.deal_no), 'en', { numeric: true }));
  const financed = new Map(); // car → years it already had a dealer-financed sale
  for (const s of rows) {
    const y = s.date.slice(0, 4), key = carKey(s.d, s.v) + y;
    const own = s.d.type === 'bhph' && !s.d.note_sold;
    s.type = s.d.vit_type || (s.d.type === 'wholesale' ? 'DL' : own && financed.get(key) ? 'SS' : 'MV');
    s.typeSet = !!s.d.vit_type;
    if (own) financed.set(key, s.d.deal_no || true);
  }
  // Fifth car from inventory to the same buyer in one calendar year makes a fleet.
  const buyers = new Map();
  for (const s of rows) if (s.type === 'MV' && s.d.customer_id) { const k = s.d.customer_id + s.date.slice(0, 4); (buyers.get(k) || buyers.set(k, []).get(k)).push(s); }
  for (const l of buyers.values()) if (l.length >= 5) { const from = monthOf(l[4].date); l.forEach(s => { s.fleetFrom = from; }); }
  return rows;
}
/** The type to report: by month a fleet only shows once the fifth car is sold; for the year all of them count. */
const typeFor = (s, month) => s.type === 'MV' && s.fleetFrom && (!month || month >= s.fleetFrom) ? 'FL' : s.type;

/** The inventory tax type a deal would get by itself: 'SS' for an in-house car already sold in-house this year. */
export const autoType = (all, d) => sales({ ...all, deals: [...all.deals.filter(x => x.id !== d.id), { ...d, id: d.id || '_new', stage: 'sold', vit_type: '', deleted: 0 }] }).find(s => s.d.id === (d.id || '_new'))?.type || 'MV';

// ---------- inventory tax (VIT) ----------
/** The dealer's unit property tax factor for a year: last year's combined rate per $100, divided by 100 and by 12. */
export function vitFactor(dealer, year) {
  const f = dealer?.vit?.[year];
  if (n(f?.factor) > 0) return { factor: n(f.factor), source: 'factor' };
  if (n(f?.rate) > 0) return { factor: n(f.rate) / 1200, source: 'rate' };
  if (n(dealer?.invTaxRate) > 0) return { factor: n(dealer.invTaxRate) / 100, source: 'deal' };
  return { factor: 0, source: 'none' };
}
function vitRows(list, factor, month) {
  return list.map(s => {
    const type = typeFor(s, month);
    return { deal: s.d.id, deal_no: s.d.deal_no || '', date: s.date, year: s.v.year || '', make: s.v.make || '', model: s.v.model || '', vin: s.v.vin || '', buyer: L.customerName(s.c),
      type, price: r2(n(s.d.price)), tax: type === 'MV' ? r2(n(s.d.price) * factor) : 0, reason: type === 'MV' ? '' : VIT_TYPES[type], charged: L.desk(s.d).inventoryTax };
  });
}
const byType = rows => Object.fromEntries(Object.keys(VIT_TYPES).map(t => { const l = rows.filter(r => r.type === t); return [t, { units: l.length, amount: sum(l, 'price') }]; }));

/** The inventory tax % a new deal starts with: the year's factor from Tax setup, or the rate in Settings. None in a dealer's first partial year. */
export function vitRate(dealer, year) {
  const b = dealer?.businessStart || '';
  if (b > year + '-01-01' && +b.slice(0, 4) === +year) return 0;
  return Math.round(vitFactor(dealer, year).factor * 1e8) / 1e6;
}
/** Form 50-246 for one month. */
export function vitMonth(all, dealer, month) {
  const g = range(month), { factor, source } = vitFactor(dealer, g.year);
  const list = sales(all), mine = list.filter(s => inRange(s.date, g));
  const rows = vitRows(mine, factor, month), problems = [];
  if (source === 'none') problems.push(`Add the ${g.year} unit property tax factor in Tax setup. Your county tax office gives it to you each January.`);
  if (source === 'deal') problems.push(`Using the inventory tax rate from Settings (${n(dealer.invTaxRate)}%) as the factor. Check it against the county's ${g.year} factor and save it in Tax setup.`);
  for (const r of rows) {
    const miss = [!r.vin && 'VIN', !r.year && 'model year', !r.make && 'make', r.buyer === 'Customer' && 'buyer', !(r.price > 0) && 'price'].filter(Boolean);
    if (miss.length) problems.push(`Deal ${r.deal_no}: missing ${miss.join(', ')}.`);
  }
  const newThisYear = !!dealer?.businessStart && dealer.businessStart > g.year + '-01-01' && +dealer.businessStart.slice(0, 4) === g.year;
  for (const r of rows) if (!newThisYear && r.reason && r.charged > 0) problems.push(`Deal ${r.deal_no} charged the buyer $${r.charged.toFixed(2)} of inventory tax, but none is due on it (${r.type}). Set "Inventory tax type" on the deal and settle it with the buyer.`);
  for (const s of mine) if (s.fleetFrom === month) { const early = list.filter(x => x.d.customer_id === s.d.customer_id && x.fleetFrom === month && x.date < g.from); if (early.length) problems.push(`${L.customerName(s.c)} bought a fifth car this month, so this year's sales to them are a fleet. ${early.length} were already reported with tax. Ask the county how to correct them.`); }
  for (const d of L.live(all.deals)) if (['pending', 'needs_financing'].includes(d.stage) && inRange(d.date, g)) problems.push(`Deal ${d.deal_no || ''} is dated this month but still ${L.STAGE[d.stage].toLowerCase()}. It isn't counted until it's sold.`);
  // A dealer that wasn't in business on January 1 files each month but may not assign or send unit tax that year (23.122(g)).
  const firstYear = newThisYear;
  if (firstYear) for (const r of rows) { r.tax = 0; r.reason ||= 'Not in business on January 1'; }
  const total = sum(rows, 'tax'), taken = sum(rows.filter(r => firstYear || r.tax > 0), 'charged');
  if (firstYear && taken > 0) problems.push(`Buyers were charged $${taken.toFixed(2)} of inventory tax, but a dealer that opened after January 1 sends none that year. Set the rate on those deals to 0 and settle it with the buyers.`);
  else if (total > 0 && taken > 0 && Math.abs(taken - total) > 0.02 * rows.length) problems.push(`Buyers were charged $${taken.toFixed(2)} but the tax is $${total.toFixed(2)}. The rate on the deals and the ${g.year} factor don't match.`);
  return { period: month, label: g.label, due: nextBusinessDay(addDays(g.to, 10), 'county'), factor, source, rows, byType: byType(rows), total, payable: total, firstYear,
    charged: sum(rows, 'charged'), problems: [...new Set(problems)] };
}
/** Form 50-244 for a tax year: last calendar year's sales, and the market value (retail sales ÷ 12). */
export function vitYear(all, dealer, taxYear) {
  const g = range(String(taxYear - 1));
  const rows = vitRows(sales(all).filter(s => inRange(s.date, g)), vitFactor(dealer, taxYear - 1).factor, null);
  const t = byType(rows), problems = [];
  const units = rows.length;
  if (units < 5) problems.push(`Only ${units} ${units === 1 ? 'sale' : 'sales'} in ${taxYear - 1}. Under five, the appraisal district must report the dealer to TxDMV (Tax Code 23.121(h-1)).`);
  const start = dealer?.businessStart || '';
  if (start > g.from && start <= g.to) problems.push(`You weren't open all of ${taxYear - 1}. Report the months you were; the appraisal district estimates the rest.`);
  return { taxYear, label: `${taxYear} declaration (${taxYear - 1} sales)`, due: nextBusinessDay(taxYear + '-02-01', 'county'), rows, byType: t, value: r2(t.MV.amount / 12), problems };
}

// ---------- money on a contract ----------
export const METHODS = { cash: 'Cash', cashiers: "Cashier's check", money_order: 'Money order', check: 'Personal check', card: 'Card', ach: 'Bank transfer', other: 'Other' };
export const PAY_KINDS = { payment: 'Contract payment', down: 'Down payment', part: 'Part payment', full: 'Payment in full', payoff: 'Contract payoff', other: 'Other', refund: 'Refund to the buyer' };
/** Money in is positive, a refund is negative. */
export const signed = p => p.kind === 'refund' ? -n(p.amount) : n(p.amount);
export const received = l => sum(L.live(l).filter(p => !p.void), signed);
const dealPayments = (payments, id) => L.live(payments).filter(p => p.deal_id === id && !p.void).sort((a, b) => (a.date || '').localeCompare(b.date || '') || (a.at || 0) - (b.at || 0));

/** A deal with the financed amount, payment and term worked out fresh, so every report uses the same contract as the deal screen. */
const full = d => { const r = L.desk(d); return { ...d, amount_financed: r.amountFinanced, payment: r.payment, term: r.term }; };
/** An in-house contract day by day: interest earned on the balance, then principal. Late fees stay apart. */
export function ledger(deal, payments, asOf = L.today()) {
  const apr = n(deal.apr) / 100, rows = [];
  let bal = r2(n(deal.amount_financed)), last = deal.date || asOf, owed = 0;
  const stop = deal.repo_date || '9999'; // no more interest once the car is back
  const accrue = to => { if (to > stop) to = stop; const k = Math.max(0, dayDiff(last, to)); owed += bal * apr / 365 * k; if (to > last) last = to; };
  for (const p of dealPayments(payments, deal.id).filter(x => ['payment', 'payoff'].includes(x.kind || 'payment') && x.date <= asOf)) {
    accrue(p.date);
    const late = Math.min(n(p.late_fee), n(p.amount)), net = r2(n(p.amount) - late);
    const interest = r2(Math.min(net, owed)); owed = Math.max(0, owed - interest);
    const principal = r2(Math.min(bal, net - interest)); bal = r2(bal - principal);
    rows.push({ id: p.id, date: p.date, amount: r2(n(p.amount)), late, interest, principal, over: r2(net - interest - principal), balance: bal, method: p.method, by: p.by });
  }
  accrue(asOf);
  // What should have been paid by now, on the contract's own schedule.
  let dueCount = 0, dueAmount = 0, oldest = '';
  const paid = sum(rows, r => r.amount - r.late);
  const first = deal.first_due || (deal.date ? addDays(deal.date, 30) : asOf);
  const sched = L.amortize(n(deal.amount_financed), n(deal.apr), n(deal.term), deal.frequency, n(deal.payment));
  let run = 0;
  sched.forEach((s, i) => { const due = dueDate(first, deal.frequency, i); if (due > asOf) return; dueCount++; dueAmount = r2(dueAmount + s.payment); run = r2(run + s.payment); if (!oldest && run > paid + 0.005) oldest = due; });
  const repossessed = !!deal.repo_date && deal.repo_date <= asOf;
  const pastDue = bal > 0 && !repossessed ? r2(Math.max(0, dueAmount - paid)) : 0;
  return { rows, repossessed, over: sum(rows, 'over'), balance: bal, accrued: r2(owed), payoff: r2(bal + owed), paid, pastDue, daysLate: pastDue > 0 && oldest ? dayDiff(oldest, asOf) : 0,
    interest: sum(rows, 'interest'), principal: sum(rows, 'principal'), late: sum(rows, 'late') };
}
/** The i-th due date (0 = first); same rule as the printed schedule. */
export function dueDate(first, freq, i) {
  if (freq === 'weekly') return addDays(first, 7 * i);
  if (freq === 'biweekly') return addDays(first, 14 * i);
  const [y, m, d] = first.split('-').map(Number), months = freq === 'semimonthly' ? Math.floor(i / 2) : i;
  const end = new Date(Date.UTC(y, m + months, 0, 12)).getUTCDate();
  const base = ymd(y, m + months, Math.min(d, end));
  return freq === 'semimonthly' && i % 2 ? addDays(base, 15) : base;
}

// ---------- seller-financed sales tax (Form 14-117) ----------
/** Taxable receipts on one in-house contract as money comes in. Interest is spread evenly over the contract (152.047(c)). */
export function sellerFinanced(deal, payments, cust = {}) {
  const r = L.desk(deal), tc = r2(Math.max(0, n(deal.price) - n(deal.trade_allowance)));
  const mine = dealPayments(payments, deal.id), downs = mine.filter(p => p.kind === 'down');
  const events = [];
  let left = tc;
  const take = (date, received, taxable, why) => { taxable = r2(Math.min(left, taxable)); left = r2(left - taxable); events.push({ deal: deal.id, deal_no: deal.deal_no || '', buyer: L.customerName(cust), county: deal.title_county || cust.county || '', date, received: r2(received), taxable, tax: r2(taxable * 0.0625), why }); };
  const down = downs.length ? downs : n(deal.cash_down) > 0 ? [{ date: deal.date, amount: deal.cash_down }] : [];
  const downTotal = Math.min(tc, sum(down, 'amount'));
  const ratio = r.totalOfPayments > 0 ? (tc - downTotal) / r.totalOfPayments : 0;
  const closes = new Set(ledger(full(deal), payments, '9999-12-31').rows.filter(x => x.balance <= 0).map(x => x.id));
  const steps = [...down.map(p => ({ date: p.date, k: 'down', p })), ...mine.filter(p => ['payment', 'payoff'].includes(p.kind || 'payment')).map(p => ({ date: p.date, k: 'pay', p }))];
  const ends = [deal.note_sold && { date: deal.note_sold, k: 'end', why: 'Contract sold: all remaining tax is due' }];
  const day60 = deal.date ? addDays(deal.date, 60) : '';
  // Nothing more is owed on a car that was taken back: tax is only on what the buyer paid (34 TAC 3.74).
  if (day60 && !(deal.title_filed && deal.title_filed <= day60) && day60 < L.today() && !(deal.repo_date && deal.repo_date <= day60)) ends.push({ date: day60, k: 'end', why: 'Title not applied for by day 60: all remaining tax is due' });
  steps.push(...ends.filter(Boolean));
  steps.sort((a, b) => a.date.localeCompare(b.date) || (a.k === 'end' ? 1 : 0) - (b.k === 'end' ? 1 : 0));
  for (const s of steps) {
    if (s.k === 'end') { if (left > 0) take(s.date, 0, left, s.why); continue; }
    const amount = n(s.p.amount) - n(s.p.late_fee);
    // A payoff settles the car's whole remaining price, even when it's less than the scheduled total.
    if (s.k === 'down') take(s.date, amount, amount, 'Down payment');
    else { const off = s.p.kind === 'payoff' && (s.p.id === undefined || closes.has(s.p.id)); take(s.date, amount, off ? left : amount * ratio, off ? 'Contract payoff' : 'Payment'); }
  }
  return { taxable: tc, ratio, events, remaining: left };
}
/** Form 14-117 for a month or quarter: one row per county. */
export function sf117(all, payments, dealer, period) {
  const g = range(period), C = new Map(all.customers.map(c => [c.id, c])), rows = [], problems = [];
  const deals = L.live(all.deals).filter(d => SOLD.includes(d.stage) && d.type === 'bhph' && d.tax_status === 'deferred');
  for (const d of deals) rows.push(...sellerFinanced(d, payments, C.get(d.customer_id)).events.filter(e => inRange(e.date, g)));
  if (deals.length && !dealer?.sfPermit) problems.push('Add your seller-financed sales tax permit number in Tax setup.');
  for (const d of L.live(all.deals)) if (d.type === 'bhph' && SOLD.includes(d.stage) && inRange(d.date, g) && !d.tax_status) problems.push(`Deal ${d.deal_no || ''} is in-house and marked as sales tax paid to the county. If you're paying as payments come in, change "Sales tax" on the deal.`);
  if (rows.some(r => !r.county)) problems.push('Some contracts have no title county. Add it on the deal or the customer.');
  // Column A also has the sales whose tax went to the county with the title, without that tax. It doesn't change what is due.
  const others = sales(all).filter(s => inRange(s.date, g) && s.d.type !== 'wholesale' && s.d.tax_status !== 'out_of_state' && !(s.d.type === 'bhph' && s.d.tax_status === 'deferred'))
    .map(s => ({ deal: s.d.id, deal_no: s.d.deal_no || '', date: s.date, buyer: L.customerName(s.c), county: s.d.title_county || s.c.county || '', amount: r2(L.desk(s.d).totalCashPrice - L.desk(s.d).salesTax) }));
  const cty = r => r.county || '(no county)';
  const counties = rows.length ? [...new Set([...rows, ...others].map(cty))].sort().map(c => { const l = rows.filter(r => cty(r) === c), paid = l.filter(e => e.received > 0); return { county: c, receipts: r2(Math.max(sum(paid, 'received') - sum(paid, 'tax'), sum(paid, 'taxable')) + sum(others.filter(o => cty(o) === c), 'amount')), taxable: sum(l, 'taxable') }; }) : [];
  const taxable = sum(counties, 'taxable'), line4 = r2(taxable * 0.0625), discount = r2(line4 * 0.005);
  return { period, label: g.label, due: nextBusinessDay(addDays(g.to, 20), 'state'), rows: rows.sort((a, b) => a.date.localeCompare(b.date)), others, counties, receipts: sum(counties, 'receipts'), taxable, line4, discount, total: r2(line4 - discount), problems };
}

// ---------- 6.25% sales tax on each deal ----------
export function salesTaxRows(all, g) {
  return sales(all).filter(s => inRange(s.date, g)).map(s => {
    const r = L.desk(s.d), taxable = r2(Math.max(0, n(s.d.price) - n(s.d.trade_allowance)));
    const status = s.d.type === 'wholesale' ? 'resale' : s.d.tax_status || '';
    const exempt = ['out_of_state', 'resale'].includes(status);
    const warn = workingDaysAfter(s.date, 20), due = titleDue(s.d);
    return { deal: s.d.id, deal_no: s.d.deal_no || '', date: s.date, buyer: L.customerName(s.c), car: L.vehicleName(s.v), price: r2(n(s.d.price)), trade: r2(n(s.d.trade_allowance)), taxable: exempt ? 0 : taxable,
      tax: exempt ? 0 : r.salesTax, expected: exempt ? 0 : r2(taxable * 0.0625), status, filed: s.d.title_filed || s.d.title_done || '', warn: warn < due ? warn : due, due };
  });
}
/** Sold deals whose title and tax still have to go to the county. */
export function titleDeadlines(all, today = L.today()) {
  return salesTaxRows(all, { from: '0000', to: '9999' }).filter(r => !['resale', 'out_of_state'].includes(r.status) && !r.filed && !['sent', 'done'].includes((all.deals.find(d => d.id === r.deal) || {}).title_work))
    .map(r => ({ ...r, late: today > r.due, soon: today >= addDays(r.warn, -7) })).sort((a, b) => a.due.localeCompare(b.due));
}

// ---------- cash over $10,000 (Form 8300) ----------
export function cashWatch(all, payments) {
  const V = new Map(all.deals.map(d => [d.id, d])), C = new Map(all.customers.map(c => [c.id, c])), out = [];
  const by = new Map();
  for (const p of L.live(payments)) {
    if (p.void || p.kind === 'refund') continue;
    const d = V.get(p.deal_id); if (!d) continue;
    const isCash = p.method === 'cash' || (['cashiers', 'money_order'].includes(p.method) && n(p.amount) <= 10000 && n(d.price) > 10000);
    if (isCash) { const k = d.customer_id || d.id; (by.get(k) || by.set(k, []).get(k)).push({ ...p, deal_no: d.deal_no }); }
  }
  for (const [id, l] of by) {
    l.sort((a, b) => a.date.localeCompare(b.date));
    let start = 0, total = 0;
    for (let i = 0; i < l.length; i++) {
      total += n(l[i].amount);
      while (dayDiff(l[start].date, l[i].date) > 365) total -= n(l[start++].amount);
      if (total > 10000) { out.push({ customer: id, buyer: L.customerName(C.get(id)), date: l[i].date, total: r2(total), deals: [...new Set(l.slice(start, i + 1).map(x => x.deal_no))].join(', '), due: nextBusinessDay(addDays(l[i].date, 15), 'irs') }); total = 0; start = i + 1; }
    }
  }
  return out.sort((a, b) => b.date.localeCompare(a.date));
}

// ---------- quarter and year ----------
/** Expense categories, with the Schedule C (2026) line each one belongs on. */
export const EXPENSES = { advertising: ['Advertising', '8'], auto: ['Shop and company vehicle', '9'], commissions: ['Commissions and fees', '10'], contract: ['Contract labor (not employees)', '11'], insurance: ['Insurance', '15'],
  interest: ['Interest (floor plan, loans)', '16'], legal: ['Legal and accounting', '17'], office: ['Office and software', '18'], rent: ['Rent or lease', '20'], repairs: ['Building and equipment repairs', '21'], supplies: ['Supplies', '22'],
  taxes: ['Taxes and licenses (inventory tax, dealer license)', '23'], travel: ['Travel', '24a'], meals: ['Meals', '24b'], utilities: ['Utilities and phone', '25'], wages: ['Wages', '26'], bank: ['Bank and card fees', '27'], other: ['Other', '27'] };
const costOf = v => r2(n(v.cost) + n(v.recon));
/** Cars owned at the end of a day, at cost. Cost and recon are as recorded today. */
export function inventoryOn(all, iso) {
  const sold = new Map(); // car → last sale date that still stands
  for (const s of sales(all)) if (s.d.vehicle_id) sold.set(s.d.vehicle_id, s.date);
  return L.live(all.vehicles).filter(v => (v.acquired || '0000') <= iso).filter(v => { const d = sold.get(v.id) || (v.status === 'sold' ? v.sold_date : ''); const returned = v.status === 'available' && d && d <= iso && iso >= L.today().slice(0, 8) + '01'; return (!(d && d <= iso) || returned) && !(v.status === 'sold' && !d); })
    .map(v => { const back = sold.has(v.id) && sold.get(v.id) <= iso; return { id: v.id, stock: v.stock || '', car: L.vehicleName(v) + (back ? ' (came back)' : ''), vin: v.vin || '', acquired: v.acquired || '', cost: back ? 0 : r2(n(v.cost)), recon: back ? 0 : r2(n(v.recon)), total: back ? 0 : costOf(v), back }; })
    .sort((a, b) => String(a.acquired).localeCompare(String(b.acquired)));
}
/** Sales, cost, interest, expenses and taxes for a quarter or a year. */
export function results(all, payments, expenses, dealer, period) {
  const g = range(period), list = sales(all).filter(s => inRange(s.date, g));
  // A car that came back and sold again under the same record: its cost was already deducted with the first sale.
  const firstSale = new Map(); for (const s of sales(all)) if (s.d.vehicle_id && !firstSale.has(s.d.vehicle_id)) firstSale.set(s.d.vehicle_id, s.d.id);
  const again = [];
  const rows = list.map(s => { const r = L.desk(s.d), repeat = !!s.d.vehicle_id && firstSale.get(s.d.vehicle_id) !== s.d.id; if (repeat) again.push(s.d.deal_no); const products = r2(n(s.d.service_contract) + n(s.d.gap)); return { deal: s.d.id, deal_no: s.d.deal_no || '', date: s.date, type: s.d.type, buyer: L.customerName(s.c), car: L.vehicleName(s.v), vin: s.v.vin || '',
    price: r2(n(s.d.price)), doc: r2(n(s.d.doc_fee)), products, other: r2(n(s.d.other_fees)), backGross: r2(n(s.d.back_gross)), vitCharged: r.inventoryTax, cost: repeat ? 0 : costOf(s.v), noCost: !repeat && !(n(s.v.cost) > 0), salesTax: r.salesTax, financed: s.d.type === 'bhph' ? r.amountFinanced : 0 }; });
  const begin = inventoryOn(all, addDays(g.from, -1)), end = inventoryOn(all, g.to);
  const interestRows = [];
  const C = new Map(all.customers.map(c => [c.id, c]));
  for (const d of L.live(all.deals).filter(x => x.type === "bhph" && SOLD.includes(x.stage) && dated(x))) for (const p of ledger(full(d), payments, g.to).rows) if (inRange(p.date, g)) interestRows.push({ deal: d.id, deal_no: d.deal_no || '', buyer: L.customerName(C.get(d.customer_id)), date: p.date, amount: p.amount, interest: p.interest, principal: p.principal, late: p.late });
  const exp = L.live(expenses).filter(e => inRange(e.date, g)).sort((a, b) => a.date.localeCompare(b.date));
  const byCat = Object.entries(EXPENSES).map(([k, [label, line]]) => ({ cat: k, label, line, amount: sum(exp.filter(e => (e.category || 'other') === k), 'amount') })).filter(x => x.amount);
  const months = [];
  for (let m = monthOf(g.from); m <= monthOf(g.to); m = nextMonth(m)) months.push(vitMonth(all, dealer, m));
  const gross = sum(rows, r => r.price + r.doc + r.products + r.other + r.vitCharged), cost = sum(rows, 'cost');
  // Cars taken back: what the buyer still owed on the car, less what it was worth, less sales tax that never came due.
  const repos = [];
  for (const d of L.live(all.deals)) if (d.type === 'bhph' && SOLD.includes(d.stage) && inRange(d.repo_date, g)) {
    const owed = ledger(full(d), payments, d.repo_date).balance;
    const tax = d.tax_status === 'deferred' && !d.note_sold ? r2(sellerFinanced(d, payments).remaining * 0.0625) : 0, value = n(d.repo_value);
    repos.push({ deal: d.id, deal_no: d.deal_no || '', date: d.repo_date, buyer: L.customerName(C.get(d.customer_id)), owed, tax, value, loss: value > 0 ? r2(owed - tax - value) : 0 });
  }
  const repoLoss = sum(repos, 'loss');
  const interest = sum(interestRows, 'interest'), late = sum(interestRows, 'late'), spent = sum(exp, 'amount');
  const beginCost = sum(begin, 'total'), endCost = sum(end, 'total'), purchases = r2(cost + endCost - beginCost);
  const problems = [];
  const noCost = rows.filter(r => r.noCost).length;
  if (noCost) problems.push(`${noCost} sold ${noCost === 1 ? 'car has' : 'cars have'} no purchase cost, so profit is overstated.`);
  if (end.some(v => !v.cost)) problems.push(`${end.filter(v => !v.cost).length} cars in stock have no purchase cost.`);
  if (all.vehicles.some(v => L.isLive(v) && v.status === 'sold' && !v.sold_date && !list.some(s => s.d.vehicle_id === v.id) && !sales(all).some(s => s.d.vehicle_id === v.id))) problems.push('Some cars are marked sold with no deal and no sold date. They are left out of sales and inventory.');
  if (again.length) problems.push(`Deal ${again.join(', ')} sold a car that had been sold before. Its cost was deducted with the first sale, so it's $0 here. Ask your accountant what the car was worth when it came back.`);
  for (const x of repos) if (!(x.value > 0)) problems.push(`Deal ${x.deal_no} was repossessed with no value for the car, so its loss isn't counted.`);
  if (repos.length) problems.push('Repossessions: have your accountant check the car values and the loss on what was still owed.');
  const back = end.filter(v => v.back);
  if (back.length) problems.push(`${back.length} ${back.length === 1 ? 'car in stock was' : 'cars in stock were'} sold before and came back. ${back.length === 1 ? 'It shows' : 'They show'} at $0 until your accountant sets a value.`);
  if (!exp.length) problems.push('No expenses entered for this period, so the bottom line is before expenses.');
  return { period, label: g.label, rows, units: rows.length, sales: sum(rows, 'price'), docFees: sum(rows, 'doc'), products: sum(rows, 'products'), otherFees: sum(rows, 'other'), vitCharged: sum(rows, 'vitCharged'), gross, cost,
    grossProfit: r2(gross - cost), interestRows, interest, late, principal: sum(interestRows, 'principal'), expenses: exp, byCat, spent, repos, repoLoss, net: r2(gross - cost + interest + late - repoLoss - spent),
    salesTax: sum(rows, 'salesTax'), vitMonths: months.map(m => ({ period: m.period, label: m.label, total: m.total, due: m.due })), vitOwed: sum(months, 'total'),
    begin, end, beginCost, endCost, purchases, financedCount: rows.filter(r => r.type === 'bhph').length, financedAmount: sum(rows, 'financed'), problems };
}
/** Payments to people who may need a 1099. The threshold is set by year: $600 through 2025, $2,000 for 2026, $2,100 for 2027. */
export const threshold1099 = y => y <= 2025 ? 600 : y === 2026 ? 2000 : 2100;
export function vendors1099(expenses, year) {
  const by = new Map();
  for (const e of L.live(expenses)) if (String(e.date || '').startsWith(String(year)) && ['contract', 'commissions', 'rent', 'legal'].includes(e.category) && e.vendor && e.method !== 'card') by.set(e.vendor.trim(), r2((by.get(e.vendor.trim()) || 0) + n(e.amount)));
  return [...by].map(([vendor, amount]) => ({ vendor, amount })).filter(x => x.amount >= threshold1099(year)).sort((a, b) => b.amount - a.amount);
}
/** OCCC yearly report (7 TAC 84.710): contracts made in the year, and contracts still open on December 31. */
export function occcYear(all, payments, year) {
  const g = range(String(year)), made = L.live(all.deals).filter(d => d.type === 'bhph' && SOLD.includes(d.stage) && inRange(d.date, g));
  const open = L.live(all.deals).filter(d => d.type === 'bhph' && SOLD.includes(d.stage) && d.date <= g.to && !(d.note_sold && d.note_sold <= g.to)).map(d => ({ d, l: ledger(full(d), payments, g.to) }));
  const serviced = open.filter(x => x.l.balance > 0 || x.l.rows.some(r => inRange(r.date, g)));
  return { year, due: `${year + 1}-06-30`, made: made.length, madeAmount: sum(made, d => L.desk(d).amountFinanced), serviced: serviced.length, repossessed: L.live(all.deals).filter(d => d.type === 'bhph' && inRange(d.repo_date, g)).length, servicedBalance: sum(serviced.filter(x => !x.l.repossessed), x => x.l.balance) };
}

// ---------- what's due ----------
/** Filings with their due dates. on: { bhph, payroll, salesPermit, entity } from Tax setup. */
export function calendar(dealer, from, to) {
  const o = dealer?.tax || {}, out = [], add = (due, title, form, period, kind, note = '') => { if (due >= from && due <= to) out.push({ due, title, form, period, kind, note }); };
  for (let y = +from.slice(0, 4) - 1; y <= +to.slice(0, 4); y++) {
    for (let m = 1; m <= 12; m++) {
      const p = `${y}-${String(m).padStart(2, '0')}`, g = range(p);
      add(nextBusinessDay(addDays(g.to, 10), 'county'), `Inventory tax for ${g.label}`, '50-246', p, 'vit', 'File even with no sales');
      if (o.bhph && o.sfPeriod === 'monthly') add(nextBusinessDay(addDays(g.to, 20), 'state'), `Seller-financed sales tax for ${g.label}`, '14-117', p, 'sf', 'File even with nothing to report');
      if (o.salesPermit === 'monthly') add(nextBusinessDay(addDays(g.to, 20), 'state'), `Sales tax on parts and repairs for ${g.label}`, '01-117', p, 'st');
    }
    for (let q = 1; q <= 4; q++) {
      const p = `${y}-Q${q}`, g = range(p);
      if (o.bhph && o.sfPeriod !== 'monthly') add(nextBusinessDay(addDays(g.to, 20), 'state'), `Seller-financed sales tax, ${g.label.toLowerCase()}`, '14-117', p, 'sf', 'File even with nothing to report');
      if (o.salesPermit === 'quarterly') add(nextBusinessDay(addDays(g.to, 20), 'state'), `Sales tax on parts and repairs, ${g.label.toLowerCase()}`, '01-117', p, 'st');
      if (o.payroll) add(nextBusinessDay(range(monthOf(addDays(g.to, 1))).to, 'irs'), `Payroll tax, ${g.label.toLowerCase()}`, '941', p, 'fed');
      if (o.payroll) add(nextBusinessDay(range(monthOf(addDays(g.to, 1))).to, 'state'), `Texas unemployment tax and wage report, ${g.label.toLowerCase()}`, 'TWC C-3', p, 'state');
    }
    const Y = String(y);
    add(nextBusinessDay(`${y + 1}-02-01`, 'county'), `Yearly inventory declaration for ${y + 1}`, '50-244', String(y + 1), 'vity', 'To the appraisal district, copy to the tax office');
    add(nextBusinessDay(`${y + 1}-01-31`, 'irs'), `1099s to contractors and landlords${o.payroll ? ' and W-2s to employees' : ''}, and cash statements for ${y}`, o.payroll ? '1099-NEC, 1099-MISC, W-2, 940, 8300' : '1099-NEC, 1099-MISC, 8300', Y, 'fed');
    if (o.bhph) add(`${y + 1}-06-30`, `OCCC yearly report for ${y}`, 'OCCC portal', Y, 'occc');
    if (o.bhph) add(`${y}-12-01`, `OCCC license renewal fee for ${y + 1}`, 'NMLS', Y, 'occc', 'OCCC\'s website says renewals close Dec 31');
    const ent = o.entity || '';
    if (ent !== 'sole') add(nextBusinessDay(`${y + 1}-05-15`, 'state'), `Franchise tax information report ${y + 1}`, '05-102', Y, 'state', 'Due even when no tax is owed');
    if (ent === 'ccorp') { add(nextBusinessDay(`${y + 1}-04-15`, 'irs'), `Income tax return for ${y}`, '1120', Y, 'fed'); for (const [i, md] of ['04-15', '06-15', '09-15', '12-15'].entries()) add(nextBusinessDay(`${y}-${md}`, 'irs'), `Estimated income tax ${y}, payment ${i + 1}`, 'EFTPS', `${y}-Q${i + 1}`, 'fed'); }
    else {
      if (ent === 'scorp' || ent === 'partnership') add(nextBusinessDay(`${y + 1}-03-15`, 'irs'), `Income tax return for ${y}`, ent === 'scorp' ? '1120-S' : '1065', Y, 'fed');
      add(nextBusinessDay(`${y + 1}-04-15`, 'irs'), `Personal income tax return for ${y}`, '1040', Y, 'fed');
      for (const [i, d] of [`${y}-04-15`, `${y}-06-15`, `${y}-09-15`, `${y + 1}-01-15`].entries()) add(nextBusinessDay(d, 'irs'), `Estimated income tax ${y}, payment ${i + 1}`, '1040-ES', `${y}-Q${i + 1}`, 'fed');
    }
  }
  return out.sort((a, b) => a.due.localeCompare(b.due) || a.title.localeCompare(b.title));
}

// ---------- closing a period ----------
/** What a closed period remembers, so later edits to its deals show up. */
export const snapshot = rep => ({ total: rep.total ?? rep.net ?? rep.value ?? 0, lines: (rep.rows || []).map(r => ({ deal: r.deal, deal_no: r.deal_no, price: r.price ?? r.received ?? 0, tax: r.tax ?? 0, type: r.type || '', date: r.date })) });
export function changesSince(snap, rep) {
  if (!snap) return [];
  const now = new Map(snapshot(rep).lines.map(l => [l.deal + l.date, l])), was = new Map((snap.lines || []).map(l => [l.deal + l.date, l])), out = [];
  const $ = v => n(v).toLocaleString('en-US', { style: 'currency', currency: 'USD' });
  for (const [k, l] of now) { const w = was.get(k); if (!w) out.push(`Deal ${l.deal_no} was added (${$(l.price)}).`); else if (n(w.price) !== n(l.price)) out.push(`Deal ${l.deal_no} price went from ${$(w.price)} to ${$(l.price)}.`); else if (w.type !== l.type || n(w.tax) !== n(l.tax)) out.push(`Deal ${l.deal_no} tax went from ${$(w.tax)} to ${$(l.tax)}.`); }
  for (const [k, w] of was) if (!now.has(k)) out.push(`Deal ${w.deal_no} is no longer in this period (${$(w.price)}).`);
  return out;
}
export function csv(cols, rows) {
  const q = v => { let s = String(v ?? ''); if (/^[=+\-@\t]/.test(s) && !/^-?\d+(\.\d+)?$/.test(s)) s = "'" + s; return /[",\n\r]/.test(s) ? '"' + s.replace(/"/g, '""') + '"' : s; };
  return [cols.map(c => q(c[1])).join(','), ...rows.map(r => cols.map(c => q(typeof c[0] === 'function' ? c[0](r) : r[c[0]])).join(','))].join('\r\n') + '\r\n';
}
