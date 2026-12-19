// Dealer Desk shared logic: lists, deal math, attention rules, approval rules.
// The same file is used by the website (web/js/logic.js) and the assistant connector
// (functions/logic.js). Keep the two copies identical; `npm test` in functions checks it.

export const VEHICLE_STATUS = { available: 'Available', pending: 'Pending deal', sold: 'Sold' };
export const TITLE = { in_hand: 'Title in hand', missing: 'Title missing', at_dmv: 'Title at DMV / in process' };
export const CUST_STATUS = { lead: 'Lead', active: 'Working', sold: 'Sold', lost: 'Lost' };
export const DEAL_TYPE = { cash: 'Cash', bhph: 'BHPH (in-house)', finance: 'Outside finance' };
export const STAGE = { pending: 'Pending', in_transit: 'Contract in transit', sold: 'Sold / funded', cancelled: 'Cancelled' };
export const FREQ = { monthly: 'Monthly', semimonthly: 'Semi-monthly', biweekly: 'Bi-weekly', weekly: 'Weekly' };
export const WARRANTY = { as_is: 'As is, no dealer warranty', implied: 'Implied warranties only' };
export const BRAND = { '': 'Clean (no brand)', rebuilt: 'Rebuilt salvage', salvage: 'Salvage', flood: 'Flood damage' };

export const VEHICLE_FIELDS = ['stock', 'vin', 'year', 'make', 'model', 'trim', 'body', 'engine', 'color', 'miles',
  'cost', 'recon', 'price', 'acquired', 'status', 'title', 'sold_date', 'notes', 'warranty', 'brand', 'seller_name', 'seller_address',
  'seller_phone'];
export const CUSTOMER_FIELDS = ['first', 'middle', 'last', 'phone', 'email', 'street', 'city', 'state', 'zip', 'dob',
  'dl_number', 'dl_state', 'dl_expiry', 'source', 'status', 'follow_up', 'follow_up_note', 'notes'];
export const DEAL_FIELDS = ['deal_no', 'customer_id', 'vehicle_id', 'type', 'stage', 'date', 'lender', 'price', 'doc_fee',
  'tax_rate', 'title_fees', 'service_contract', 'gap', 'other_fees', 'trade_allowance', 'trade_payoff', 'trade_desc',
  'cash_down', 'apr', 'target_payment', 'term', 'frequency', 'first_due', 'amount_financed', 'payment',
  'total_sale_price', 'notes'];
export const NUMBER_FIELDS = new Set(['year', 'miles', 'cost', 'recon', 'price', 'doc_fee', 'tax_rate', 'title_fees',
  'service_contract', 'gap', 'other_fees', 'trade_allowance', 'trade_payoff', 'cash_down', 'apr', 'target_payment',
  'term', 'amount_financed', 'payment', 'total_sale_price']);

// Assistants can change anything else directly. These wait for the owner's OK:
// money on a car, its title, and marking it sold. Every deal change counts as money.
export const VEHICLE_NEEDS_OK = new Set(['cost', 'recon', 'price', 'status', 'title', 'sold_date']);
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

export const today = () => {
  const d = new Date();
  return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
};
export const monthStart = () => today().slice(0, 8) + '01';

export function daysInStock(v) {
  if (!v.acquired) return 0;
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
  return [v.year || '', v.make, v.model, v.trim].filter(Boolean).join(' ') || 'Vehicle';
}
export function customerName(c) {
  return [c.first, c.last].filter(Boolean).join(' ') || 'Customer';
}

export function summary({ vehicles, customers, deals }, attentionDays = 60) {
  const ms = monthStart();
  const t = today();
  const vById = Object.fromEntries(vehicles.map(v => [v.id, v]));
  const open = vehicles.filter(v => v.status !== 'sold');
  const soldMonth = deals.filter(d => d.stage === 'sold' && (d.date || '') >= ms);
  return {
    pendingDeals: deals.filter(d => d.stage === 'pending').length,
    contractsInTransit: deals.filter(d => d.stage === 'in_transit').length,
    soldThisMonth: soldMonth.length,
    grossThisMonth: r2(soldMonth.reduce((s, d) => {
      const v = vById[d.vehicle_id] || {};
      return s + (d.price || 0) - (v.cost || 0) - (v.recon || 0);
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
export function paymentAmount(principal, apr, n, freq) {
  if (n <= 0 || principal <= 0) return 0;
  const i = apr / 100 / perYear(freq);
  if (i === 0) return Math.ceil(principal / n * 100) / 100;
  const pmt = principal * i / (1 - Math.pow(1 + i, -n));
  return Math.ceil(pmt * 100 - 1e-9) / 100;
}
export function termForPayment(principal, apr, payment, freq) {
  if (payment <= 0 || principal <= 0) return 0;
  const i = apr / 100 / perYear(freq);
  if (i === 0) return Math.ceil(principal / payment);
  if (payment <= principal * i) return -1;
  return Math.ceil(-Math.log(1 - principal * i / payment) / Math.log(1 + i) - 1e-9);
}
export function amortize(principal, apr, n, freq, payment) {
  const i = apr / 100 / perYear(freq);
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
export function desk(d) {
  const num = k => Number(d[k]) || 0;
  const freq = d.frequency || 'monthly';
  const financed = d.type ? d.type !== 'cash' : true;
  const price = num('price');
  const trade = num('trade_allowance');
  const r = {};
  r.salesTax = r2(Math.max(0, price - trade) * num('tax_rate') / 100);
  r.totalCashPrice = r2(price + num('doc_fee') + r.salesTax + num('title_fees') + num('service_contract') + num('gap') + num('other_fees'));
  const netTrade = trade - num('trade_payoff');
  r.negativeEquity = Math.max(0, -netTrade);
  r.totalDown = r2(num('cash_down') + Math.max(0, netTrade));
  r.amountFinanced = r2(r.totalCashPrice + r.negativeEquity - num('cash_down') - Math.max(0, netTrade));
  r.paymentTooLow = false;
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
