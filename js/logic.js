// Dealer Desk shared logic: lists, deal math, attention rules, approval rules.
// The same file is used by the website (web/js/logic.js) and the assistant connector
// (functions/logic.js). Keep the two copies identical; `npm test` in functions checks it.

export const VEHICLE_STATUS = { available: 'Available', pending: 'Pending deal', sold: 'Sold' };
export const TITLE = { in_hand: 'Title in hand', missing: 'Title missing', at_dmv: 'Title at DMV / in process' };
export const CUST_STATUS = { lead: 'Lead', active: 'Working', sold: 'Sold', lost: 'Lost' };
export const DEAL_TYPE = { cash: 'Cash', finance: 'Outside finance', bhph: 'BHPH (in-house)', wholesale: 'Wholesale' };
export const STAGE = { pending: 'Pending', needs_financing: 'Sold, needs financing', in_transit: 'Contract in transit', sold: 'Sold / funded', cancelled: 'Dead deal' };
export const TITLE_WORK = { '': 'Not started', waiting: 'Waiting on title', sent: 'Sent to county', done: 'Title issued' };
export const CUST_TYPE = { individual: 'Individual', business: 'Business' };
export const ID_TYPE = { dl: 'Driver license / state ID', passport: 'Passport', military: 'U.S. military ID', other: 'Other ID' };
export const SALE_TYPE = { retail: 'Retail', wholesale: 'Wholesale', both: 'Retail or wholesale' };
export const CONDITION = { '': '—', excellent: 'Excellent', good: 'Good', fair: 'Fair', rough: 'Rough' };
export const INSPECTION = { '': 'Not checked', passed: 'Passed', needed: 'Needs inspection', na: 'Not required' };
export const SOURCE = { '': '—', auction: 'Auction', trade: 'Trade-in', street: 'Bought from a person', dealer: 'From a dealer', repo: 'Repossession', other: 'Other' };
// Texas title and registration lines on a deal: [field, label, counts as a government fee].
export const FEE_LINES = [['license_fee', 'License fee', true], ['reg_fee', 'Registration fee', true], ['title_fee', 'Certificate of title', true],
  ['deputy_fee', 'Deputy service fee', true], ['plate_fee', 'License plate fee', true], ['proc_fee', 'Processing and handling', true],
  ['mobility_fee', 'Mobility fund', true], ['insp_fee', 'Inspection program replacement fee', true], ['emissions_fee', 'Emissions inspection fee', true],
  ['rb_fee', 'Road and bridge fee', true], ['ev_fee', 'EV fee', true], ['lender_fee', 'Lender processing fee', false]];
export const FEE_KEYS = FEE_LINES.map(f => f[0]);
export const FREQ = { monthly: 'Monthly', semimonthly: 'Semi-monthly', biweekly: 'Bi-weekly', weekly: 'Weekly' };
export const WARRANTY = { as_is: 'As is, no dealer warranty', implied: 'Implied warranties only' };
export const BRAND = { '': 'Clean (no brand)', rebuilt: 'Rebuilt salvage', salvage: 'Salvage', flood: 'Flood damage' };

// Every field the car, customer and deal forms can save. A field missing here is silently lost on save,
// so tools/webtest/logic.test.mjs fails when a form has a field that isn't listed.
export const VEHICLE_FIELDS = ['stock', 'vin', 'year', 'make', 'model', 'trim', 'body', 'engine', 'color', 'int_color', 'miles', 'condition',
  'status', 'sale_type', 'location', 'price', 'special_price', 'msrp', 'min_down', 'cost', 'recon', 'pack', 'write_down',
  'title', 'brand', 'warranty', 'inspection', 'key_code', 'sold_date', 'acquired', 'source', 'pay_method',
  'seller_name', 'seller_phone', 'seller_address', 'public_description', 'notes'];
// What the credit application asks beyond who the person is. Never a Social Security number: that is written on the
// printed form or typed in the lender's own site.
export const RES_TYPE = { own: 'Owns', rent: 'Rents', other: 'Other' };
export const PAY_PERIOD = { weekly: 'Weekly', biweekly: 'Bi-weekly', semimonthly: 'Semi-monthly', monthly: 'Monthly', yearly: 'Yearly' };
export const REF_FIELDS = [1, 2, 3, 4].flatMap(i => [`ref${i}_name`, `ref${i}_phone`, `ref${i}_rel`]);
export const CREDIT_FIELDS = ['res_type', 'res_time', 'res_payment', 'landlord', 'prev_address', 'prev_res_time',
  'employer', 'job_title', 'job_time', 'employer_address', 'employer_phone', 'income', 'pay_period', 'next_payday',
  'prev_employer', 'prev_job_time', 'other_income', 'other_income_amount', ...REF_FIELDS];
export const CUSTOMER_FIELDS = ['ctype', 'company', 'first', 'middle', 'last', 'phone', 'home_phone', 'work_phone', 'email', 'dob',
  'street', 'city', 'county', 'state', 'zip', 'id_type', 'dl_number', 'dl_state', 'dl_issued', 'dl_expiry',
  'ein', 'gdn', 'status', 'source', 'lead_type', 'sales_rep', 'follow_up', 'follow_up_note', 'notes', ...CREDIT_FIELDS];
export const DEAL_FIELDS = ['deal_no', 'customer_id', 'cobuyer_id', 'vehicle_id', 'type', 'stage', 'date', 'salesperson', 'lender', 'lender_address', 'price', 'doc_fee',
  'tax_rate', 'inv_tax_rate', ...FEE_KEYS, 'title_fees', 'service_contract', 'gap', 'other_fees',
  'trade_vin', 'trade_year', 'trade_make', 'trade_model', 'trade_miles', 'trade_allowance', 'trade_payoff', 'trade_desc',
  'trade_body', 'trade_color', 'trade_title', 'trade_plate', 'payoff_lender', 'payoff_phone', 'payoff_address', 'payoff_good',
  'ins_company', 'ins_policy', 'ins_date', 'ins_agent', 'ins_phone', 'ins_deductible', 'we_owe',
  'cash_down', 'apr', 'target_payment', 'term', 'frequency', 'first_due', 'back_gross', 'amount_financed', 'payment',
  'total_sale_price', 'title_work', 'title_number', 'title_state', 'title_county', 'title_due', 'title_filed', 'title_done',
  'tax_status', 'vit_type', 'note_sold', 'repo_date', 'repo_value', 'notes'];
export const NUMBER_FIELDS = new Set(['year', 'miles', 'cost', 'recon', 'price', 'special_price', 'msrp', 'min_down', 'pack', 'write_down',
  'doc_fee', 'tax_rate', 'inv_tax_rate', ...FEE_KEYS, 'title_fees', 'service_contract', 'gap', 'other_fees',
  'trade_year', 'trade_miles', 'trade_allowance', 'trade_payoff', 'cash_down', 'apr', 'target_payment',
  'term', 'back_gross', 'amount_financed', 'payment', 'total_sale_price', 'repo_value', 'res_payment', 'income', 'other_income_amount', 'ins_deductible']);

// Only managers change what a car cost, and only managers change a sold deal (staff can still follow its title).
// firestore.rules has the same two lists.
export const COST_FIELDS = ['cost', 'recon', 'pack', 'write_down'];
export const AFTER_SALE_FIELDS = ['title_work', 'title_number', 'title_state', 'title_county', 'title_due', 'title_filed', 'title_done', 'notes'];

// Assistants can change anything else directly. These wait for the owner's OK:
// money on a car, its title, and marking it sold. Every deal change counts as money.
export const VEHICLE_NEEDS_OK = new Set(['cost', 'recon', 'price', 'special_price', 'msrp', 'min_down', 'pack', 'write_down', 'status', 'title', 'sold_date']);
export function needsApproval(collection, changes, isNew) {
  if (collection === 'deals') return true;
  if (collection === 'vehicles') {
    if (isNew) return Object.keys(changes).some(k => VEHICLE_NEEDS_OK.has(k) && k !== 'status' && changes[k] !== '' && changes[k] != null)
      || (changes.status && changes.status !== 'available') || (changes.title && changes.title !== 'in_hand' && changes.title !== 'missing');
    return Object.keys(changes).some(k => VEHICLE_NEEDS_OK.has(k));
  }
  return false;
}

export function clean(fields, input) {
  const out = {};
  for (const k of fields) {
    if (input[k] === undefined) continue;
    let v = input[k];
    if (NUMBER_FIELDS.has(k)) v = v === '' || v === null ? 0 : Number(v);
    else v = v === null ? '' : String(v).trim();
    if (NUMBER_FIELDS.has(k) && !Number.isFinite(v)) continue;
    if (k === 'vin' && v) v = v.toUpperCase().replace(/[^A-Z0-9]/g, '');
    out[k] = v;
  }
  return out;
}

/** Numbers that can't be right, as readable messages. Empty is fine; blank fields save as 0. */
export function badNumbers(fields, input) {
  const out = [];
  const label = k => (FEE_LINES.find(f => f[0] === k) || [])[1] || k.replace(/_/g, ' ').replace(/^./, c => c.toUpperCase());
  const maxYear = new Date().getFullYear() + 2;
  for (const k of fields) {
    if (!NUMBER_FIELDS.has(k)) continue;
    const raw = input[k];
    if (raw === undefined || raw === null || raw === '') continue;
    const v = Number(raw);
    if (!Number.isFinite(v)) out.push(`${label(k)} isn't a number`);
    else if (v === 0) continue;
    else if ((k === 'year' || k === 'trade_year') && (v < 1900 || v > maxYear || !Number.isInteger(v))) out.push(`${label(k)} ${raw} isn't a model year`);
    else if (v < 0 && k !== 'back_gross') out.push(`${label(k)} can't be negative`);
    else if (['tax_rate', 'inv_tax_rate'].includes(k) && v > 20) out.push(`${label(k)} of ${v}% is too high`);
    else if (k === 'apr' && v > 100) out.push(`APR of ${v}% is too high`);
    else if (k === 'term' && (v > 600 || !Number.isInteger(v))) out.push('Number of payments should be a whole number up to 600');
    else if (v > 9999999) out.push(`${label(k)} is too large`);
  }
  return out;
}

/** Deleted records stay in the database so they can be brought back; everything else skips them. */
export const isLive = r => !!r && !r.deleted;
export const live = list => (list || []).filter(isLive);

export const today = () => {
  const d = new Date();
  return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
};
export const monthStart = () => today().slice(0, 8) + '01';

export function daysInStock(v) {
  if (!v?.acquired) return 0;
  const end = v.status === 'sold' && v.sold_date ? v.sold_date : today();
  const ms = Date.parse(end) - Date.parse(v.acquired);
  return Number.isFinite(ms) ? Math.max(0, Math.round(ms / 86400000)) : 0;
}

export function attentionReason(v, days = 60) {
  if (v.status === 'sold') return '';
  const r = [];
  if (v.title === 'missing') r.push('title missing');
  if (!(v.price > 0)) r.push('no price');
  const d = daysInStock(v);
  if (d >= days) r.push(d + ' days in stock');
  if (!v.vin) r.push('no VIN');
  return r.join(', ');
}

export function vehicleName(v) {
  if (!v) return 'Vehicle';
  return [v.year || '', v.make, v.model, v.trim].filter(Boolean).join(' ') || 'Vehicle';
}
export function customerName(c) {
  if (!c) return 'Customer';
  if (c.ctype === 'business' && c.company) return c.company;
  return [c.first, c.last].filter(Boolean).join(' ') || c.company || 'Customer';
}

export function summary({ vehicles: allVehicles, customers, deals }, attentionDays = 60) {
  const ms = monthStart();
  const t = today();
  // A sold deal keeps its car's cost even if the car was deleted later.
  const vById = Object.fromEntries(allVehicles.map(v => [v.id, v]));
  const vehicles = live(allVehicles);
  customers = live(customers); deals = live(deals);
  const open = vehicles.filter(v => v.status !== 'sold');
  // A delivered car is a sale even while the lender's money is on its way, the same as in the tax reports.
  const soldMonth = deals.filter(d => ['sold', 'in_transit'].includes(d.stage) && (d.date || '') >= ms && d.date.slice(0, 7) === ms.slice(0, 7));
  return {
    pendingDeals: deals.filter(d => d.stage === 'pending').length,
    contractsInTransit: deals.filter(d => d.stage === 'in_transit').length,
    soldThisMonth: soldMonth.length,
    grossThisMonth: r2(soldMonth.reduce((s, d) => {
      const v = vById[d.vehicle_id] || {};
      return s + gross(d, v).front;
    }, 0)),
    activeInventory: open.length,
    needsAttention: open.filter(v => attentionReason(v, attentionDays)).length,
    missingTitles: vehicles.filter(v => v.title === 'missing').length,
    openLeads: customers.filter(c => c.status === 'lead').length,
    followUpsDue: customers.filter(c => c.follow_up && c.follow_up <= t && c.status !== 'lost' && c.status !== 'sold').length,
  };
}

// ---------- Deal math (same formulas as the phone app and In-House Finance) ----------

export const r2 = n => Math.round(n * 100) / 100;
export function perYear(freq) {
  return freq === 'weekly' ? 52 : freq === 'biweekly' ? 26 : freq === 'semimonthly' ? 24 : 12;
}
/** Periods in a 365-day year for figuring interest: the contract earns 1/365 a day, so 7 or 14 days exactly. */
const rateYear = freq => freq === 'weekly' ? 365 / 7 : freq === 'biweekly' ? 365 / 14 : perYear(freq);
export function paymentAmount(principal, apr, n, freq) {
  if (n <= 0 || principal <= 0) return 0;
  const i = apr / 100 / rateYear(freq);
  if (i === 0) return Math.ceil(principal / n * 100) / 100;
  const pmt = principal * i / (1 - Math.pow(1 + i, -n));
  return Math.ceil(pmt * 100 - 1e-9) / 100;
}
export function termForPayment(principal, apr, payment, freq) {
  if (payment <= 0 || principal <= 0) return 0;
  const i = apr / 100 / rateYear(freq);
  if (i === 0) return Math.ceil(principal / payment);
  if (payment <= principal * i) return -1;
  return Math.ceil(-Math.log(1 - principal * i / payment) / Math.log(1 + i) - 1e-9);
}
export function amortize(principal, apr, n, freq, payment) {
  const i = apr / 100 / rateYear(freq);
  let bal = principal;
  const rows = [];
  for (let p = 0; p < n; p++) {
    const interest = r2(bal * i);
    let pmt = payment;
    let princ = r2(pmt - interest);
    if (p === n - 1 || princ > bal) { princ = r2(bal); pmt = r2(princ + interest); }
    bal = r2(bal - princ);
    rows.push({ n: p + 1, payment: pmt, interest, principal: princ, balance: bal });
    if (bal <= 0) break;
  }
  return rows;
}

/** d uses the deal field names (price, doc_fee, tax_rate, ...). */
/** Title, registration and other state fees on a deal: the sum of the fee lines, or title_fees when no line is filled. */
export function govFees(d) {
  const lines = FEE_LINES.filter(f => f[2]).reduce((s, f) => s + (Number(d[f[0]]) || 0), 0);
  return r2(lines > 0 ? lines : Number(d.title_fees) || 0);
}
/** Front, back and total gross of a deal; v is the car (cost, recon and pack). */
export function gross(d, v = {}) {
  const front = r2((Number(d.price) || 0) + (Number(d.doc_fee) || 0) - (Number(v.cost) || 0) - (Number(v.recon) || 0) - (Number(v.pack) || 0));
  const back = r2(Number(d.back_gross) || 0);
  return { front, back, total: r2(front + back) };
}
export const TAX_EXEMPT = ['out_of_state', 'resale'];
export const isFinanced = type => type === 'finance' || type === 'bhph';

/** d uses the deal field names (price, doc_fee, tax_rate, ...). */
export function desk(d) {
  const num = k => Number(d[k]) || 0;
  const freq = d.frequency || 'monthly';
  const financed = d.type ? isFinanced(d.type) : true;
  const price = num('price');
  const trade = num('trade_allowance');
  const r = {};
  r.salesTax = d.type === 'wholesale' || TAX_EXEMPT.includes(d.tax_status) ? 0 : r2(Math.max(0, price - trade) * num('tax_rate') / 100);
  // Dealer, fleet and repeat in-house sales carry no unit property tax (Tax Code 23.122(b)), so buyers aren't charged for it.
  r.inventoryTax = d.type === 'wholesale' || ['FL', 'DL', 'SS'].includes(d.vit_type) ? 0 : r2(price * num('inv_tax_rate') / 100);
  r.govFees = govFees(d);
  r.lenderFee = num('lender_fee');
  r.totalCashPrice = r2(price + num('doc_fee') + r.salesTax + r.inventoryTax + r.govFees + r.lenderFee + num('service_contract') + num('gap') + num('other_fees'));
  const netTrade = trade - num('trade_payoff');
  r.negativeEquity = Math.max(0, -netTrade);
  r.totalDown = r2(num('cash_down') + Math.max(0, netTrade));
  r.amountFinanced = r2(r.totalCashPrice + r.negativeEquity - num('cash_down') - Math.max(0, netTrade));
  r.paymentTooLow = false;
  r.owedToBuyer = Math.max(0, r2(-r.amountFinanced));
  if (!financed || r.amountFinanced <= 0) {
    Object.assign(r, { term: 0, payment: 0, lastPayment: 0, totalOfPayments: 0, financeCharge: 0 });
    r.totalSalePrice = r2(r.totalCashPrice + r.negativeEquity);
    return r;
  }
  const target = num('target_payment');
  let n = num('term');
  if (target > 0) {
    n = termForPayment(r.amountFinanced, num('apr'), target, freq);
    if (n < 0 || n > 600) { r.paymentTooLow = true; n = Math.max(1, num('term')); }
  }
  n = Math.max(1, n);
  r.payment = target > 0 && !r.paymentTooLow ? r2(target) : paymentAmount(r.amountFinanced, num('apr'), n, freq);
  const sched = amortize(r.amountFinanced, num('apr'), n, freq, r.payment);
  r.term = sched.length;
  r.lastPayment = sched.length ? sched[sched.length - 1].payment : 0;
  r.totalOfPayments = r2(sched.reduce((s, x) => s + x.payment, 0));
  r.financeCharge = r2(r.totalOfPayments - r.amountFinanced);
  r.totalSalePrice = r2(r.totalOfPayments + r.totalDown);
  return r;
}

// ---------- VIN ----------

const VIN_MAP = { A: 1, B: 2, C: 3, D: 4, E: 5, F: 6, G: 7, H: 8, J: 1, K: 2, L: 3, M: 4, N: 5, P: 7, R: 9, S: 2, T: 3, U: 4, V: 5, W: 6, X: 7, Y: 8, Z: 9 };
const VIN_W = [8, 7, 6, 5, 4, 3, 2, 10, 0, 9, 8, 7, 6, 5, 4, 3, 2];
/** '' when the VIN looks right, otherwise what's wrong with it. */
export function vinProblem(vin) {
  vin = (vin || '').toUpperCase();
  if (vin.length !== 17) return 'A VIN has 17 characters; this one has ' + vin.length + '.';
  if (/[IOQ]/.test(vin)) return 'VINs never use the letters I, O or Q.';
  if (!/^[A-HJ-NPR-Z0-9]{17}$/.test(vin)) return 'The VIN has characters that aren\'t letters or numbers.';
  let sum = 0;
  for (let i = 0; i < 17; i++) {
    const ch = vin[i];
    sum += (/\d/.test(ch) ? Number(ch) : VIN_MAP[ch]) * VIN_W[i];
  }
  const check = sum % 11 === 10 ? 'X' : String(sum % 11);
  return vin[8] === check ? '' : 'The check digit doesn\'t match; one character may be mistyped.';
}

export async function decodeVin(vin, fetchFn = fetch) {
  const url = 'https://vpic.nhtsa.dot.gov/api/vehicles/DecodeVinValues/' + encodeURIComponent(vin) + '?format=json';
  const res = await fetchFn(url);
  if (!res.ok) throw new Error('VIN lookup failed (' + res.status + ')');
  const r = ((await res.json()).Results || [])[0] || {};
  const engine = [r.DisplacementL ? Number(r.DisplacementL).toFixed(1) + 'L' : '', r.EngineCylinders ? r.EngineCylinders + '-cyl' : '', r.FuelTypePrimary || '']
    .filter(Boolean).join(' ');
  return {
    vin: vin.toUpperCase(), year: Number(r.ModelYear) || 0, make: titleCase(r.Make || ''), model: r.Model || '',
    trim: r.Trim || r.Series || '', body: r.BodyClass || '', engine, error: r.ErrorCode && r.ErrorCode !== '0' ? r.ErrorText : '',
  };
}
function titleCase(s) {
  return s.length > 3 ? s.toLowerCase().replace(/\b\w/g, c => c.toUpperCase()) : s;
}
