// Dealer Desk printable forms for the website. The same forms the phone app draws (Docs.java),
// filled from the deal, the car, the buyer and the dealership settings. Each form prints on
// letter paper from the browser (Print or Save as PDF). Signature lines stay blank.
import * as L from './logic.js';
import { odometerNeeded, firstDueDate } from './compliance.js';

const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const money = n => (Number(n) || 0).toLocaleString('en-US', { style: 'currency', currency: 'USD' });
const num = n => { n = Number(n) || 0; return Number.isInteger(n) ? String(n) : n.toFixed(2); };
const empty = s => s === undefined || s === null || String(s).trim() === '';
/** Escapes the text, then turns **words** into bold. */
const md = s => esc(s).replace(/\*\*(.+?)\*\*/g, '<b>$1</b>');
const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
export function nice(iso) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso || '');
  return m ? `${MONTHS[+m[2] - 1]} ${+m[3]}, ${m[1]}` : (iso || '');
}
function addDays(iso, n) {
  const d = new Date((iso || L.today()) + 'T12:00:00');
  d.setDate(d.getDate() + n);
  return d.toISOString().slice(0, 10);
}
/** The i-th due date (0 = first), same rules as the phone app. */
export function dueDate(first, freq, i) {
  if (freq === 'weekly') return addDays(first, 7 * i);
  if (freq === 'biweekly') return addDays(first, 14 * i);
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(first || '');
  if (!m) return first;
  const anchor = +m[3];
  const months = freq === 'semimonthly' ? Math.floor(i / 2) : i;
  const t = new Date(Date.UTC(+m[1], +m[2] - 1 + months, 1));
  const last = new Date(Date.UTC(t.getUTCFullYear(), t.getUTCMonth() + 1, 0)).getUTCDate();
  t.setUTCDate(Math.min(anchor, last));
  const base = t.toISOString().slice(0, 10);
  return freq === 'semimonthly' && i % 2 === 1 ? addDays(base, 15) : base;
}

// ---------- Which forms exist ----------

export const FORMS = {
  buyers_guide_dd: ['Buyers Guide (Dealer Desk layout)', 'Same wording as the FTC form, in large type'],
  bill_of_sale: ["Buyer's order and bill of sale", 'Price, fees, tax, trade and what\'s due'],
  cash_bos: ['Bill of sale (cash deal)', 'One page: what was sold, for how much, and who signs'],
  purchase_agreement: ['Purchase agreement (cash deal)', 'Three pages: price, terms and what the buyer initials'],
  own_bos: ['Bill of sale (your PDF)', 'The one you print from DealerCenter: DC-TX-CASH-BOS'],
  own_odo: ['Odometer disclosure (your PDF)', 'The one you print from DealerCenter: DC-Multi-ODS'],
  own_mvpa: ['Purchase agreement (your PDF)', 'The one you print from DealerCenter: DC-TX-MVPA, 3 pages'],
  brand_ack: ['Rebuilt or branded title disclosure', 'Buyer signs that the car has a rebuilt, salvage or flood title'],
  odometer: ['Odometer disclosure', 'Federal mileage statement'],
  odometer_trade: ['Trade-in odometer disclosure', 'Mileage statement for the car traded in'],
  credit_app: ['Credit application', 'Job, income and references for in-house financing'],
  credit_denial: ['Credit denial notice', 'Tells an applicant why in-house credit was turned down (federal sample form C-1)'],
  cosigner_notice: ['Notice to cosigner', 'What a cosigner takes on; give it before they sign (16 CFR 444.3)'],
  contract: ['Retail installment contract', 'In-house financing with the Truth in Lending box'],
  schedule: ['Payment schedule', 'Every payment with its due date'],
  privacy: ['Privacy notice', 'How you use the buyer\'s information (in-house financing)'],
  receipt: ['Payment receipt', 'Down payment or payment in full'],
  trade_equity: ['Trade-in equity disclosure', 'What the trade is worth against what is owed on it, before a financed contract'],
  trade_payoff: ['Trade-in payoff authorization', 'Buyer lets you pay off the loan on the trade'],
  insurance: ['Agreement to provide insurance', 'Buyer agrees to keep the car insured'],
  airbag: ['Airbag disclosure', 'What the dealer knows about the airbags and recalls'],
  contact_consent: ['Contact consent', 'How the buyer agrees to be called, texted or emailed'],
  optional_products: ['Optional products disclosure', 'Service contract and GAP are optional'],
  as_is: ['As-is acknowledgement', 'Buyer\'s signed as-is or warranty statement'],
  we_owe: ['We Owe', 'What the dealer still owes the buyer after the sale'],
  title_worksheet: ['Title worksheet', 'Details to enter in webDEALER or on Form 130-U (internal)'],
  recap: ['Deal recap', 'Internal: cost, gross and numbers (not for the buyer)'],
  purchase_order: ['Dealer purchase order (buying a car)', 'When you buy a car from a person or a trade'],
  brand_sign: ['Rebuilt vehicle window notice', 'Notice for the car window that it was rebuilt from salvage'],
  window_sticker: ['Window sticker', 'Price, miles and details for the car window'],
  hang_tag: ['Mirror hang tags', 'Four tags per page with stock #, car, miles and price'],
};
// Spots in a pack for a PDF the dealership printed somewhere else for this deal (web/js/papers.js). Dealer Desk has no
// wording of its own for these: a spot prints the file that was added to the deal, as it is, or nothing.
export const OWN = ['own_bos', 'own_odo', 'own_mvpa'];
export const ownPaper = (d, k) => { const p = OWN.includes(k) ? d?.papers?.[k] : null; return p?.id ? p : null; };
export const ownShort = { own_bos: 'bill of sale', own_odo: 'odometer disclosure', own_mvpa: 'purchase agreement' };
/** The spots in this pack that still wait for their PDF. */
export const ownMissing = (keys, d) => keys.filter(k => OWN.includes(k) && !ownPaper(d, k));
// Links for forms that aren't filled in here.
export const LINKS = {
  tx_all: ['All TxDMV forms', 'https://www.txdmv.gov/forms'],
  tx_ptax: ['All Comptroller property tax forms', 'https://comptroller.texas.gov/taxes/property-tax/forms/'],
};
// The official state, county and federal forms, listed in tools/forms/official.json and built by
// tools/forms/build.py: a picture of each page and where each box is. Filled in on top of the picture.
export const OFFICIAL = await fetch(new URL('../forms/official.json', import.meta.url)).then(r => r.ok ? r.json() : {}).catch(() => ({}));
const isOfficial = k => k in OFFICIAL;
// The words of the purchase agreement, shared with the phone app (tools/forms/agreement.json).
const AGREEMENT = await fetch(new URL('../forms/agreement.json', import.meta.url)).then(r => r.ok ? r.json() : null).catch(() => null);
/** Goes up when the wording of Dealer Desk's own forms changes, so an old copy in a deal jacket says so. */
export const EDITION = 1;

// The forms library, by category, in the order they show.
export const CATS = ['Title and registration', 'Buyers Guide', 'Sale', 'Disclosures', 'Trade-in', 'Financing', 'For the car', 'Internal', 'Plates and permits', 'Taxes and IRS', 'Salvage and export', 'County tax offices', 'Boats'];
const CAT_OF = {
  tx_130u: 0, tx_poa: 0, tx_poa_co: 0, tx_vtn: 0, tx_repo: 0, tx_rebuilt: 0, title_worksheet: 7,
  buyers_guide: 1,
  own_bos: 2, own_odo: 2, own_mvpa: 2, bill_of_sale: 2, cash_bos: 2, purchase_agreement: 2, receipt: 2, we_owe: 2, as_is: 2, insurance: 2,
  odometer: 3, airbag: 3, contact_consent: 3, optional_products: 3, brand_ack: 3,
  trade_equity: 4, odometer_trade: 4, trade_payoff: 4, tx_poa_trade: 4, tx_vtn_trade: 4,
  credit_app: 5, credit_denial: 5, cosigner_notice: 5, contract: 5, schedule: 5, privacy: 5,
  window_sticker: 6, hang_tag: 6, purchase_order: 6, brand_sign: 6, recap: 7,
};
// Official forms not placed above go by their own category, in the order of tools/forms/official.json.
export const LIBRARY = [...Object.keys(CAT_OF).filter(k => FORMS[k] || OFFICIAL[k]), ...Object.keys(OFFICIAL).filter(k => !(k in CAT_OF) && !OFFICIAL[k].report)];
export const catOf = k => CATS[CAT_OF[k]] || OFFICIAL[k]?.cat || 'Other';
export const formName = k => OFFICIAL[k]?.short || FORMS[k]?.[0] || LINKS[k]?.[0] || 'Form';
/** Whether a search finds a form: every word typed starts a word in its name, note or category ("we owe" isn't "power"). */
export const finds = (k, q) => { const plain = s => ' ' + s.toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim(), t = plain(formName(k) + ' ' + formNote(k) + ' ' + catOf(k)); return plain(q).trim().split(' ').every(w => !w || t.includes(' ' + w)); };
export const formNote = k => OFFICIAL[k] ? 'Official form, filled in' : FORMS[k]?.[1] || '';
/** Forms that need a co-buyer, a trade-in or a saved deal print only when the deal has one. */
const NEEDS = { odometer: 'miles', odometer_trade: 'tradeMiles', trade_equity: 'tradeFin', tx_poa_co: 'cobuyer', tx_survivor: 'cobuyer', cosigner_notice: 'cobuyer', tx_salvage_ack: 'salvage', tx_14312: 'out_of_state', tx_14313: 'wholesale', tx_poa_trade: 'tradeOld', tx_repo: 'repo', tx_130u: 'texas', brand_sign: 'rebuilt', optional_products: 'any', tx_vtn_trade: 'trade', trade_payoff: 'payoff',
  cash_bos: 'cash', purchase_agreement: 'cash', contract: 'bhph', schedule: 'bhph', brand_ack: 'brand', tx_rebuilt: 'brand' };
export const tradeName = d => [+d.trade_year || '', d.trade_make, d.trade_model].filter(Boolean).join(' ') || d.trade_desc || 'Trade-in';
export const hasTrade = d => !!d && ((!empty(d.trade_desc) && String(d.trade_desc) !== '0') || !empty(d.trade_vin) || +d.trade_allowance > 0 || +d.trade_year > 0 || !empty(d.trade_make));
function applies(k, x) {
  // An odometer disclosure is only asked for when the car needs one, but one that was added prints. The deal screen (x.spots)
  // shows its spot for every car.
  if (OWN.includes(k)) return !!x.d && !x.blank && (k !== 'own_odo' || !!x.spots || !!ownPaper(x.d, k) || applies('odometer', x));
  const n = NEEDS[k];
  if (!n || x.blank) return !['deal', 'bhph'].includes(n) || !x.blank;
  if (n === 'any') return true;
  if (n === 'bhph' || n === 'cash') return x.d?.type === n;
  if (n === 'repo') return x.v.source === 'repo';
  if (n === 'rebuilt') return x.v.brand === 'rebuilt';
  if (n === 'salvage') return x.v.brand === 'salvage';
  if (n === 'out_of_state') return x.d?.tax_status === 'out_of_state';
  if (n === 'wholesale') return x.d?.type === 'wholesale' || x.d?.tax_status === 'resale';
  // A buyer taking the car out of Texas, or another dealer, doesn't title it here.
  if (n === 'texas') return !x.d || (x.d.type !== 'wholesale' && x.d.tax_status !== 'out_of_state');
  if (n === 'cobuyer') return !!x.co;
  if (n === 'trade') return hasTrade(x.d);
  if (n === 'payoff') return +x.d?.trade_payoff > 0;
  // Model years 2010 and older need no odometer statement; 2011 and newer do, for 20 years (49 CFR 580.17).
  const sale = +(x.d?.date || L.today()).slice(0, 4);
  if (n === 'miles') return odometerNeeded(x.v.year, sale);
  if (n === 'tradeMiles') return hasTrade(x.d) && odometerNeeded(x.d.trade_year, sale);
  // The plain VTR-271 can't assign a title that needs an odometer statement (2011 and newer).
  if (n === 'tradeOld') return hasTrade(x.d) && +x.d.trade_year > 0 && !odometerNeeded(x.d.trade_year, sale);
  if (n === 'tradeFin') return hasTrade(x.d) && L.isFinanced(x.d.type);
  if (n === 'deal') return !!x.d;
  if (n === 'brand') return !!x.v.brand;
  return true;
}

// ---------- Print packs ----------
// A pack is a named, ordered list of forms. These are the starting packs; each dealership can change them and
// make its own (mine: true), which print exactly the forms that were picked.
const CASH_ITEMS = ['tx_130u', ...OWN, 'buyers_guide', 'tx_poa', 'tx_poa_co'];
export const DEFAULT_PACKS = [
  { id: 'cash_clean', name: 'Cash deal, clean title', for: 'cash', items: CASH_ITEMS },
  { id: 'cash_rebuilt', name: 'Cash deal, rebuilt title', for: 'cash', brand: true, items: [...CASH_ITEMS, 'brand_ack'] },
  { id: 'finance', name: 'Finance pack', for: 'finance', items: ['tx_130u', 'buyers_guide', 'tx_poa', 'tx_poa_co', 'odometer', 'insurance', 'contact_consent', 'we_owe'] },
  { id: 'bhph', name: 'BHPH deal pack', for: 'bhph', items: ['credit_app', 'bill_of_sale', 'trade_equity', 'contract', 'schedule', 'privacy', 'receipt', 'tx_130u', 'tx_poa', 'tx_poa_co', 'insurance', 'odometer', 'airbag', 'contact_consent', 'optional_products', 'buyers_guide', 'we_owe'] },
  { id: 'wholesale', name: 'Wholesale pack', for: 'wholesale', items: ['bill_of_sale', 'odometer', 'tx_14313', 'tx_poa', 'tx_vtn'] },
];
/** Goes up when the starting packs change, so a dealership that saved its packs before gets the change, once. */
export const PACKS_V = 4;
// Starting packs that were replaced. One that was never changed goes away; one that was changed stays.
const OLD_PACKS = {
  cash: 'bill_of_sale receipt tx_poa_co tx_poa tx_130u insurance odometer airbag optional_products contact_consent buyers_guide we_owe',
  trade: 'tx_130u bill_of_sale as_is odometer odometer_trade trade_payoff tx_poa_trade tx_vtn_trade buyers_guide tx_poa tx_repo',
  basic: 'tx_130u bill_of_sale odometer buyers_guide tx_poa',
};
const TO_OWN = { cash_bos: 'own_bos', odometer: 'own_odo', purchase_agreement: 'own_mvpa' };
export const packsOf = dealer => {
  let list = Array.isArray(dealer?.packs) && dealer.packs.length ? dealer.packs : DEFAULT_PACKS;
  if (list !== DEFAULT_PACKS && !(dealer.packsV >= 3)) list = [...DEFAULT_PACKS.filter(p => p.id.startsWith('cash_') && !list.some(o => o.id === p.id)), ...list.filter(p => OLD_PACKS[p.id] !== (p.items || []).join(' '))];
  // Before version 4 the cash packs held Dealer Desk's own bill of sale, odometer disclosure and purchase agreement.
  if (list !== DEFAULT_PACKS && !(dealer.packsV >= 4)) list = list.map(p => p.mine || p.for !== 'cash' ? p : { ...p, items: (p.items || []).map(k => TO_OWN[k] || k) });
  return list.map(p => ({ ...p, items: [...new Set((p.items || []).map(k => k === 'buyers_guide_dd' ? 'buyers_guide' : k))].filter(k => FORMS[k] || OFFICIAL[k]) }));
};
/** The pack that fits a deal: the newest one the dealership made for its type, else the starting one, and on a cash deal
 *  the one for a clean or a branded title. */
export function packFor(dealer, d, v) {
  const fits = packsOf(dealer).filter(p => p.for === d?.type), branded = !!v?.brand;
  return fits.filter(p => p.mine).at(-1) || fits.find(p => !!p.brand === branded) || fits[0] || packsOf(dealer)[0];
}

/** The forms in a pack for this deal, in order: skips forms the deal doesn't need, adds the trade-in
 *  odometer statement and the title brand disclosure when they're missing. */
export function packItems(items, x, mine = false) {
  // A second power of attorney is the same empty page.
  const fit = l => l.filter(k => applies(k, x) && !(x.blank && ['tx_poa_co', 'tx_poa_trade'].includes(k) && l.includes('tx_poa')));
  if (mine) return fit(items); // a pack someone made prints what they picked, nothing added
  const d = x.d, cash = d?.type === 'cash' && !x.blank;
  // On a cash deal those are the dealership's own PDFs, also in a pack from before there were spots for them.
  const l = [...new Set(items.flatMap(k => k === 'bill_of_sale' && cash ? ['own_bos', 'own_mvpa'] : [k]))];
  if (hasTrade(d) && (l.includes('odometer') || l.includes('own_odo')) && !l.includes('odometer_trade')) l.splice(Math.max(l.indexOf('odometer'), l.indexOf('own_odo')) + 1, 0, 'odometer_trade');
  if (!x.blank && x.v.brand && !l.includes('brand_ack')) { const at = Math.max(l.indexOf('bill_of_sale'), l.indexOf('purchase_agreement'), l.indexOf('own_mvpa')); l.splice(at < 0 ? Math.min(1, l.length) : at + 1, 0, 'brand_ack'); }
  // Papers this deal can't go without, added at the end when the pack doesn't have them.
  if (d && !x.blank) {
    const fin = L.isFinanced(d.type), ws = d.type === 'wholesale';
    const must = [!ws && !l.includes('buyers_guide_dd') && 'buyers_guide', ...(cash ? [!l.includes('cash_bos') && 'own_bos', !l.includes('purchase_agreement') && 'own_mvpa'] : ['bill_of_sale']), !ws && !l.includes('odometer') && (cash ? 'own_odo' : 'odometer'), !ws && 'tx_130u', fin && 'credit_app', d.type === 'bhph' && 'contract', fin && 'privacy', (+d.gap > 0 || +d.service_contract > 0) && 'optional_products', hasTrade(d) && 'odometer_trade', +d.trade_payoff > 0 && 'trade_payoff', x.v.source === 'repo' && 'tx_repo',
      ws && 'tx_14313', !ws && d.tax_status === 'out_of_state' && 'tx_14312', x.v.brand === 'salvage' && 'tx_salvage_ack'];
    for (const k of must) if (k && !l.includes(k)) k === 'bill_of_sale' || k === 'own_bos' ? l.unshift(k) : l.push(k);
  }
  if (hasTrade(d) && L.isFinanced(d.type) && !l.includes('trade_equity')) { const at = l.indexOf('contract'); l.splice(at < 0 ? l.length : at, 0, 'trade_equity'); }
  if (!x.blank && d && !l.includes('receipt') && !l.includes('cash_bos') && !l.includes('own_bos') && receivedAtSale(x) > 0) l.push('receipt');
  if (!x.blank && d && l.includes('receipt') && receiptAmount(x) <= 0) l.splice(l.indexOf('receipt'), 1);
  return fit(l);
}

/** Forms to offer on a deal, one at a time. */
export function dealForms(d, v) {
  const x = { d, v: v || {}, co: d?.cobuyer_id ? {} : null, blank: false };
  return LIBRARY.filter(k => k !== 'window_sticker' && k !== 'hang_tag' && k !== 'purchase_order' && k !== 'brand_sign' && !(OWN.includes(k) && !ownPaper(d, k)) && !(k === 'bill_of_sale' && d?.type === 'cash') && applies(k, x));
}

// ---------- What the forms are filled from ----------

/** x: { d: deal|null, v: vehicle, c: customer, dealer, blank }. */
export function context({ deal = null, vehicle = {}, customer = {}, cobuyer = null, dealer = {}, blank = false, payments = null }) {
  const x = { d: deal, v: vehicle || {}, c: customer || {}, co: cobuyer, p: dealer || {}, blank, pays: payments };
  x.r = deal ? L.desk(deal) : null;
  return x;
}
const D = {
  name: x => x.p.name || 'Dealer',
  address: x => { const a = x.p.street || ''; const c = cityLine(x.p.city, x.p.state, x.p.zip); return [a, c].filter(Boolean).join(', '); },
  buyer: x => x.c.ctype === 'business' && x.c.company ? x.c.company : [x.c.first, x.c.middle, x.c.last].filter(Boolean).join(' '),
  cobuyer: x => x.co ? (x.co.ctype === 'business' && x.co.company ? x.co.company : [x.co.first, x.co.middle, x.co.last].filter(Boolean).join(' ')) : '',
  cobuyerAddress: x => x.co ? [x.co.street, cityLine(x.co.city, x.co.state, x.co.zip)].filter(Boolean).join(', ') : '',
  trade: x => { const d = x.d || {}; return (String(d.trade_desc) !== '0' && d.trade_desc) || [+d.trade_year || '', d.trade_make, d.trade_model].filter(Boolean).join(' '); },
  buyerAddress: x => [x.c.street, cityLine(x.c.city, x.c.state, x.c.zip)].filter(Boolean).join(', '),
  dealNo: x => x.d?.deal_no || '',
  date: x => x.d ? nice(x.d.date) : (x.blank ? '' : nice(L.today())),
  miles: x => +x.v.miles > 0 ? Number(x.v.miles).toLocaleString('en-US') : '',
  year: x => +x.v.year > 0 ? String(x.v.year) : '',
  car: x => [D.year(x), x.v.make, x.v.model].filter(Boolean).join(' '),
  freq: x => (L.FREQ[x.d?.frequency] || '').toLowerCase(),
  firstDue: x => x.d?.first_due || firstDueDate(x.d?.date || L.today(), x.d?.frequency),
  dl: x => [x.c.dl_number, x.c.dl_state].filter(Boolean).join(' / '),
};
function cityLine(city, state, zip) {
  return [[city, state].filter(Boolean).join(', '), zip].filter(Boolean).join(' ');
}
const m = (x, n) => x.blank && !(Number(n) || 0) ? '' : money(n);

// ---------- Building blocks ----------

function boxes(labels, values, widths) {
  return `<div class="pf-row">${labels.map((l, i) => `<div class="pf-cell" style="flex:${widths[i]}"><div class="pf-l">${esc(l)}</div><div class="pf-v">${esc(values[i] ?? '')}</div></div>`).join('')}</div>`;
}
const bar = t => `<div class="pf-bar">${esc(t)}</div>`;
const r2 = L.r2;
const p = (t, size) => `<p class="pf-p" ${size ? `style="font-size:${size}pt"` : ''}>${md(t)}</p>`;
const check = (on, t, size) => `<div class="pf-check" ${size ? `style="font-size:${size}pt"` : ''}><span class="pf-box">${on ? '✕' : ''}</span><span>${md(t)}</span></div>`;
const notice = (t, size) => `<div class="pf-notice"${size ? ` style="font-size:${size}pt"` : ''}>${md(t)}</div>`;
const sigs = (a, ad, b, bd) => `<div class="pf-sigs">${sig(a, ad)}${sig(b, bd)}</div>`;
const sig = (l, d) => l ? `<div class="pf-sig"><div class="pf-line"></div><div class="pf-sl"><span>${esc(l)}</span>${d ? `<span>${esc(d)}</span>` : ''}</div></div>` : '<div class="pf-sig"></div>';
const line = (label, value, bold) => `<div class="pf-money ${bold ? 'b' : ''}"><span>${md(label)}</span><span>${esc(value)}</span></div>`;
const kv = (k, v) => `<div class="pf-kv"><span>${esc(k)}</span><span>${esc(empty(v) ? '—' : v)}</span></div>`;
const gap = (h = 6) => `<div style="height:${h}pt"></div>`;

function header(x, title) {
  const contact = [x.p.phone, x.p.email].filter(Boolean).join('  ·  ');
  return `<div class="pf-head"><div><div class="pf-dealer">${esc(D.name(x))}</div>
    ${D.address(x) ? `<div>${esc(D.address(x))}</div>` : ''}${contact ? `<div>${esc(contact)}</div>` : ''}
    ${x.p.license ? `<div>Dealer license (GDN): ${esc(x.p.license)}</div>` : ''}</div>
    <div class="pf-title"><div>${esc(title)}</div>${D.dealNo(x) ? `<span>Deal #${esc(D.dealNo(x))}</span>` : ''}<span>Date: ${esc(D.date(x))}</span></div></div>`;
}
function vehicleBoxes(x) {
  const model = [x.v.model, x.v.trim].filter(Boolean).join(' ');
  return boxes(['YEAR', 'MAKE', 'MODEL', 'BODY', 'COLOR'], [D.year(x), x.v.make, model, x.v.body, x.v.color], [1, 2, 3, 2, 2])
    + boxes(['VEHICLE IDENTIFICATION NUMBER (VIN)', 'STOCK #', 'ODOMETER (MILES)'], [x.v.vin, x.v.stock, D.miles(x)], [5, 2, 3]);
}
function warrantyLine(x) {
  if (x.d?.type === 'wholesale') return '**Sold as is, dealer to dealer:** The seller gives no warranty on this vehicle and the buyer will pay for any repairs after the sale.';
  return x.v.warranty === 'implied'
    ? '**Warranty:** The dealer gives no written warranty on this vehicle. Implied warranties under Texas law apply, as shown on the Buyers Guide.'
    : '**Sold as is:** The dealer gives no warranty on this vehicle and the buyer will pay for any repairs after the sale, as shown on the Buyers Guide ("As Is – No Dealer Warranty").';
}
const form = (body, foot, cls = '') => `<section class="pf-form ${cls}">${body}${foot ? `<div class="pf-foot">${esc(foot)}</div>` : ''}</section>`;
const footFor = (x, what) => [D.name(x), D.dealNo(x) ? 'Deal #' + D.dealNo(x) : '', what].filter(Boolean).join('  ·  ');

// ---------- The forms ----------

// Notices whose words are set by law. Don't reword them. Sources: Finance Code 348.006, 348.102(d), 348.112, 348.205;
// 16 CFR 433.2 and 455.3; 7 TAC 86.101; 43 TAC 215.160 (read December 27, 2026).
export const LEGAL = {
  // 16 CFR 444.3(c): the whole notice, on a page of its own with nothing else on it.
  cosigner: "You are being asked to guarantee this debt. Think carefully before you do. If the borrower doesn't pay the debt, you will have to. Be sure you can afford to pay if you have to, and that you want to accept this responsibility.\n\nYou may have to pay up to the full amount of the debt if the borrower does not pay. You may also have to pay late fees or collection costs, which increase this amount.\n\nThe creditor can collect this debt from you without first trying to collect from the borrower. The creditor can use the same collection methods against you that can be used against the borrower, such as suing you, garnishing your wages, etc. If this debt is ever in default, that fact may become a part of your credit record.\n\nThis notice is not the contract that makes you liable for the debt.",
  // 12 CFR 1002.9(b)(1), and the credit report wording of sample form C-1 (appendix C to part 1002).
  ecoa: "The federal Equal Credit Opportunity Act prohibits creditors from discriminating against credit applicants on the basis of race, color, religion, national origin, sex, marital status, age (provided the applicant has the capacity to enter into a binding contract); because all or part of the applicant's income derives from any public assistance program; or because the applicant has in good faith exercised any right under the Consumer Credit Protection Act. The federal agency that administers compliance with this law concerning this creditor is the Federal Trade Commission, Consumer Response Center, 600 Pennsylvania Avenue NW, Washington, DC 20580.",
  denialReport: "Our credit decision was based in whole or in part on information obtained in a report from the consumer reporting agency listed below. You have a right under the Fair Credit Reporting Act to know the information contained in your credit file at the consumer reporting agency. The reporting agency played no part in our decision and is unable to supply specific reasons why we have denied credit to you. You also have a right to a free copy of your report from the reporting agency, if you request it no later than 60 days after you receive this notice. In addition, if you find that any information contained in the report you receive is inaccurate or incomplete, you have the right to dispute the matter with the reporting agency.",
  denialScore: "We also obtained your credit score from the consumer reporting agency and used it in making our credit decision. Your credit score is a number that reflects the information in your consumer report. Your credit score can change, depending on how the information in your consumer report changes.",
  denialOutside: "Our credit decision was based in whole or in part on information obtained from an affiliate or from an outside source other than a consumer reporting agency. Under the Fair Credit Reporting Act, you have the right to make a written request, no later than 60 days after you receive this notice, for disclosure of the nature of this information.",
  docFee: 'A DOCUMENTARY FEE IS NOT AN OFFICIAL FEE. A DOCUMENTARY FEE IS NOT REQUIRED BY LAW, BUT MAY BE CHARGED TO BUYERS FOR HANDLING DOCUMENTS RELATING TO THE SALE. A DOCUMENTARY FEE MAY NOT EXCEED A REASONABLE AMOUNT AGREED TO BY THE PARTIES. THIS NOTICE IS REQUIRED BY LAW.',
  buyersGuide: 'The information you see on the window form for this vehicle is part of this contract. Information on the window form overrides any contrary provisions in the contract of sale.',
  holder: 'ANY HOLDER OF THIS CONSUMER CREDIT CONTRACT IS SUBJECT TO ALL CLAIMS AND DEFENSES WHICH THE DEBTOR COULD ASSERT AGAINST THE SELLER OF GOODS OR SERVICES OBTAINED PURSUANT HERETO OR WITH THE PROCEEDS HEREOF. RECOVERY HEREUNDER BY THE DEBTOR SHALL NOT EXCEED AMOUNTS PAID BY THE DEBTOR HEREUNDER.',
  toBuyer: 'NOTICE TO THE BUYER--DO NOT SIGN THIS CONTRACT BEFORE YOU READ IT OR IF IT CONTAINS ANY BLANK SPACES. YOU ARE ENTITLED TO A COPY OF THE CONTRACT YOU SIGN. UNDER THE LAW YOU HAVE THE RIGHT TO PAY OFF IN ADVANCE THE FULL AMOUNT DUE AND UNDER CERTAIN CONDITIONS MAY OBTAIN A PARTIAL REFUND OF THE FINANCE CHARGE. KEEP THIS CONTRACT TO PROTECT YOUR LEGAL RIGHTS.',
  noLiability: 'THIS CONTRACT DOES NOT INCLUDE INSURANCE COVERAGE FOR PERSONAL LIABILITY AND PROPERTY DAMAGE CAUSED TO OTHERS.',
  copy: 'I AGREE TO THE TERMS OF THIS CONTRACT. WHEN I SIGN THE CONTRACT, I WILL RECEIVE THE COMPLETED CONTRACT. IF NOT, I UNDERSTAND THAT A COPY WILL BE MAILED TO ME WITHIN A REASONABLE TIME.',
  occc: 'The Office of Consumer Credit Commissioner (OCCC) is a state agency, and it enforces certain laws that apply to this contract. If a complaint or question cannot be resolved by contacting the creditor, consumers can contact the OCCC to file a complaint or ask a general credit-related question. OCCC address: 2601 N. Lamar Blvd., Austin, Texas 78705. Phone: (800) 538-1579. Fax: (512) 936-7610. Website: occc.texas.gov. E-mail: consumer.complaints@occc.texas.gov.',
  equity: "If the EQUITY amount is NEGATIVE, the value the retail seller is offering you for your trade-in motor vehicle is less than what you currently owe on your trade-in. The amount of negative equity may be further reduced by the amount of any cash down payment and manufacturer's rebate and may be included in the amount financed under your retail installment contract as an itemized charge.",
};

const F = {};
/** The buyer's own copy of the Buyers Guide has a signature line. The words and the place are set by 16 CFR 455.2(f); nothing else may be added. */
const saleCopy = x => !!x.d && !x.blank && x.d.type !== 'wholesale';
const BG_ACK = 'I hereby acknowledge receipt of the Buyers Guide at the closing of this sale.';

F.buyers_guide_dd = x => {
  const implied = x.v.warranty === 'implied';
  const left = [['Frame & Body', 'Frame-cracks, corrective welds, or rusted through', 'Dog tracks—bent or twisted frame'],
    ['Engine', 'Oil leakage, excluding normal seepage', 'Cracked block or head', 'Belts missing or inoperable', 'Knocks or misses related to camshaft lifters and push rods', 'Abnormal exhaust discharge'],
    ['Transmission & Drive Shaft', 'Improper fluid level or leakage, excluding normal seepage', 'Cracked or damaged case which is visible', 'Abnormal noise or vibration caused by faulty transmission or drive shaft', 'Improper shifting or functioning in any gear', 'Manual clutch slips or chatters'],
    ['Differential', 'Improper fluid level or leakage, excluding normal seepage', 'Cracked or damaged housing which is visible', 'Abnormal noise or vibration caused by faulty differential'],
    ['Cooling System', 'Leakage including radiator', 'Improperly functioning water pump'],
    ['Electrical System', 'Battery leakage', 'Improperly functioning alternator, generator, battery, or starter'],
    ['Fuel System', 'Visible leakage'], ['Inoperable Accessories', 'Gauges or warning devices', 'Air conditioner', 'Heater & Defroster']];
  const right = [['Brake System', 'Failure warning light broken', 'Pedal not firm under pressure (DOT spec.)', 'Not enough pedal reserve (DOT spec.)', 'Does not stop vehicle in straight line (DOT spec.)', 'Hoses damaged', 'Drum or rotor too thin (Mfgr. Specs)', 'Lining or pad thickness less than 1/32 inch', 'Power unit not operating or leaking', 'Structural or mechanical parts damaged'], ['Air Bags'],
    ['Steering System', 'Too much free play at steering wheel (DOT specs.)', 'Free play in linkage more than 1/4 inch', 'Steering gear binds or jams', 'Front wheels aligned incorrectly (DOT specs.)', 'Power unit belts cracked or slipping', 'Power unit fluid level improper'],
    ['Suspension System', 'Ball joint seals damaged', 'Structural parts bent or damaged', 'Stabilizer bar disconnected', 'Spring broken', 'Shock absorber mounting loose', 'Rubber bushings damaged or missing', 'Radius rod damaged or missing', 'Shock absorber leaking or functioning improperly'],
    ['Tires', 'Tread depth less than 2/32 inch', 'Sizes mismatched', 'Visible damage'], ['Wheels', 'Visible cracks, damage or repairs', 'Mounting bolts loose or missing'], ['Exhaust System', 'Leakage', 'Catalytic Converter']];
  const col = g => g.map(([h, ...items]) => `<div class="pf-defect"><b>${esc(h)}</b>${items.map(i => `<div>${esc(i)}</div>`).join('')}</div>`).join('');
  return form(`<div class="pf-bg">BUYERS GUIDE</div>
    ${p('**IMPORTANT:** Spoken promises are difficult to enforce. Ask the dealer to put all promises in writing. Keep this form.')}
    ${boxes(['VEHICLE MAKE', 'MODEL', 'YEAR', 'VEHICLE IDENTIFICATION NUMBER (VIN)'], [x.v.make, [x.v.model, x.v.trim].filter(Boolean).join(' '), D.year(x), x.v.vin], [20, 27, 11, 42])}
    ${boxes(['DEALER STOCK NUMBER (Optional)', ''], [x.v.stock, ''], [40, 60])}
    ${gap()}${bar('WARRANTIES FOR THIS VEHICLE:')}
    ${implied ? check(true, '**IMPLIED WARRANTIES ONLY**', 12) + p('This means that the dealer does not make any specific promises to fix things that need repair when you buy the vehicle or after the time of sale. But, state law “implied warranties” may give you some rights to have the dealer take care of serious problems that were not apparent when you bought the vehicle.')
      : check(true, '**AS IS – NO DEALER WARRANTY**', 13) + p('**THE DEALER DOES NOT PROVIDE A WARRANTY FOR ANY REPAIRS AFTER SALE.**', 10.5)}
    ${check(false, '**DEALER WARRANTY**', 13)}
    <div style="margin-left:18pt">${check(false, '**FULL WARRANTY.**')}${check(false, '**LIMITED WARRANTY.** The dealer will pay ____% of the labor and ____% of the parts for the covered systems that fail during the warranty period. Ask the dealer for a copy of the warranty, and for any documents that explain warranty coverage, exclusions, and the dealer’s repair obligations. Implied warranties under your state’s laws may give you additional rights.')}</div>
    ${boxes(['SYSTEMS COVERED:', 'DURATION:'], ['', ''], [60, 40])}
    ${gap()}${bar('NON-DEALER WARRANTIES FOR THIS VEHICLE:')}
    ${check(false, '**MANUFACTURER’S WARRANTY STILL APPLIES.** The manufacturer’s original warranty has not expired on some components of the vehicle.')}
    ${check(false, '**MANUFACTURER’S USED VEHICLE WARRANTY APPLIES.**')}${check(false, '**OTHER USED VEHICLE WARRANTY APPLIES.**')}
    ${p('Ask the dealer for a copy of the warranty document and an explanation of warranty coverage, exclusions, and repair obligations.', 9)}
    ${check(!!x.p.serviceContracts || +x.d?.service_contract > 0, '**SERVICE CONTRACT.** A service contract on this vehicle is available for an extra charge. Ask for details about coverage, deductible, price, and exclusions. If you buy a service contract within 90 days of your purchase of this vehicle, implied warranties under your state’s laws may give you additional rights.')}
    ${gap()}${p('**ASK THE DEALER IF YOUR MECHANIC CAN INSPECT THE VEHICLE ON OR OFF THE LOT.**', 10)}
    ${p('**OBTAIN A VEHICLE HISTORY REPORT AND CHECK FOR OPEN SAFETY RECALLS.** For information on how to obtain a vehicle history report, visit ftc.gov/usedcars. To check for open safety recalls, visit safercar.gov. You will need the vehicle identification number (VIN) shown above to make the best use of the resources on these sites.')}
    ${p('**SEE OTHER SIDE** for important additional information, including a list of major defects that may occur in used motor vehicles.')}
    ${p('**Si el concesionario gestiona la venta en español, pídale una copia de la Guía del Comprador en español.**')}
    <div class="pf-break"></div>
    ${p('**Here is a list of some major defects that may occur in used vehicles.**', 11)}
    <div class="pf-cols"><div>${col(left)}</div><div>${col(right)}</div></div>
    ${boxes(['DEALER NAME', 'ADDRESS'], [D.name(x), D.address(x)], [40, 60])}
    ${boxes(['TELEPHONE', 'EMAIL'], [x.p.phone, x.p.email], [40, 60])}
    ${saleCopy(x) ? `<div class="pf-row"><div class="pf-cell" style="flex:44"><div class="pf-l">FOR COMPLAINTS AFTER SALE, CONTACT:</div><div class="pf-v">${esc(x.p.complaints ?? '')}</div></div><div class="pf-cell" style="flex:56">
      <div class="pf-ack">${BG_ACK}</div><div class="pf-ackline"><span>Buyer's signature</span><span>Date</span></div></div></div>` : boxes(['FOR COMPLAINTS AFTER SALE, CONTACT:'], [x.p.complaints], [1])}
    ${gap()}${p('**IMPORTANT:** The information on this form is part of any contract to buy this vehicle. Removal of this label before consumer purchase (except for purpose of test-driving) violates federal law (16 C.F.R. 455).')}`);
};

/** The price, line by line, down to what is due. */
function priceRows(x) {
  const d = x.d || {}, r = x.r || L.desk({}), fin = L.isFinanced(d.type);
  const trade = +d.trade_allowance || 0, payoff = +d.trade_payoff || 0;
  let rows = line('Cash price of vehicle', m(x, d.price));
  if (+d.doc_fee > 0) rows += line('Documentary fee', money(d.doc_fee));
  rows += line(d.type === 'wholesale' || L.TAX_EXEMPT.includes(d.tax_status) ? `Sales tax (exempt: ${d.type === 'wholesale' || d.tax_status === 'resale' ? 'resale, Form 14-313' : 'leaving Texas, Form 14-312'})` : `Sales tax (${num(d.tax_rate)}% of ${money(Math.max(0, (+d.price || 0) - trade))}${trade ? ', price less trade-in' : ''})`, m(x, r.salesTax));
  if (r.inventoryTax > 0) rows += line(`Dealer's inventory tax (${+(+d.inv_tax_rate).toFixed(4)}%)`, money(r.inventoryTax));
  const lines = L.FEE_LINES.filter(([k, , gov]) => gov && +d[k] > 0);
  if (lines.length) lines.forEach(([k, label]) => { rows += line(label, money(d[k])); });
  else if (+d.title_fees > 0) rows += line('Title, license and registration fees', money(d.title_fees));
  if (+d.lender_fee > 0) rows += line('Lender processing fee', money(d.lender_fee));
  if (+d.service_contract > 0) rows += line('Service contract', money(d.service_contract));
  if (+d.gap > 0) rows += line('GAP', money(d.gap));
  if (+d.other_fees > 0) rows += line('Other fees', money(d.other_fees));
  rows += line('Total cash price', m(x, r.totalCashPrice), true);
  if (r.negativeEquity > 0) rows += line('Plus trade-in payoff above allowance', money(r.negativeEquity));
  if (trade > 0) rows += line('Less net trade-in (allowance minus payoff)', money(-Math.max(0, trade - payoff)));
  if (+d.cash_down > 0) rows += line('Less cash down payment', money(-d.cash_down));
  const bal = Math.max(0, r.amountFinanced);
  rows += fin ? line('Unpaid balance to be financed', m(x, bal), true) + p(d.type === 'bhph' ? 'Financed by the dealer under a separate retail installment contract.'
    : 'Financed through ' + (d.lender || 'a lender') + ' under a separate contract.', 9) : r.owedToBuyer > 0 ? line('Due from the dealer to the buyer', money(r.owedToBuyer), true) : line('Balance due at signing', m(x, bal), true);
  return rows;
}
const tradeBoxes = x => { const d = x.d || {}; return hasTrade(d) ? gap() + bar('TRADE-IN') + boxes(['TRADE-IN (YEAR, MAKE, MODEL)', 'ALLOWANCE', 'PAYOFF'], [D.trade(x), money(+d.trade_allowance || 0), money(+d.trade_payoff || 0)], [56, 22, 22]) + (d.trade_vin ? boxes(['TRADE-IN VIN', 'TRADE-IN MILES'], [d.trade_vin, +d.trade_miles > 0 ? Number(d.trade_miles).toLocaleString('en-US') : ''], [70, 30]) : '') : ''; };
const buyerBoxes = x => boxes(['BUYER NAME', 'PHONE', 'EMAIL'], [D.buyer(x), x.c.phone, x.c.email], [45, 22, 33])
  + boxes(['ADDRESS', 'DRIVER LICENSE # / STATE'], [D.buyerAddress(x), D.dl(x)], [65, 35])
  + boxes(['CO-BUYER NAME', 'CO-BUYER ADDRESS'], [D.cobuyer(x), D.cobuyerAddress(x)], [45, 55]);

F.bill_of_sale = x => {
  const d = x.d || {}, rows = priceRows(x);
  return form(`${header(x, "BUYER'S ORDER AND BILL OF SALE")}${bar('BUYER')}
    ${buyerBoxes(x)}
    ${x.c.gdn ? boxes(['BUYING DEALER LICENSE (GDN)'], [x.c.gdn], [1]) : ''}
    ${gap()}${bar('VEHICLE')}${vehicleBoxes(x)}
    ${x.v.brand ? boxes(['TITLE BRAND'], [brandName(x.v.brand)], [1]) : ''}
    ${tradeBoxes(x)}
    ${gap()}${bar('PRICE AND PAYMENT')}${rows}${gap(8)}
    ${+d.doc_fee > 0 ? p('**' + LEGAL.docFee + '**', 9) : ''}
    ${p(warrantyLine(x), 9)}
    ${x.d?.type === 'wholesale' ? '' : p('**' + LEGAL.buyersGuide + '**', 9)}
    ${x.d?.type === 'wholesale' ? '' : p('I hereby acknowledge receipt of the Buyers Guide at the closing of this sale.', 9)}
    ${sigs('Buyer', 'Date', 'Co-buyer', 'Date')}${sigs('Dealer representative', 'Date', 'Printed name and title', '')}`, footFor(x, "Buyer's order and bill of sale"), 'pf-tight');
};

// Both cash deal papers below are Dealer Desk's own, written from what Texas and federal law ask for: 43 TAC 215.144 (sales
// records), Finance Code 348.006 (doc fee notice), 16 CFR 455.3 (window form), Business and Commerce Code 2.312 to 2.316 (title and warranties).
/** One page each: a trade, a title brand or long names leave less room, so the lines of money go in two columns. Type sizes stay the same. */
const snug = x => 'pf-snug' + (hasTrade(x.d) || x.v.brand || ['service_contract', 'gap', 'other_fees', 'lender_fee'].some(k => +x.d?.[k] > 0) || Math.max(D.buyer(x).length, D.cobuyer(x).length) > 40 || D.buyerAddress(x).length > 55 ? ' pf-packed' : '');
F.cash_bos = x => {
  const d = x.d || {};
  return form(`${header(x, 'BILL OF SALE')}
    ${p('For the price below, the seller sells the vehicle described here to the buyer and transfers its title to the buyer on the date above.', 10)}
    ${bar('SELLER (DEALER)')}${boxes(['SELLER NAME', 'SELLER ADDRESS', 'DEALER LICENSE (GDN)'], [x.p.name || '', D.address(x), x.p.license], [34, 46, 20])}
    ${gap()}${bar('BUYER')}${buyerBoxes(x)}
    ${gap()}${bar('VEHICLE SOLD')}${vehicleBoxes(x)}${x.v.brand ? boxes(['TITLE BRAND'], [brandName(x.v.brand)], [1]) : ''}
    ${tradeBoxes(x)}
    ${gap()}${bar('PRICE AND PAYMENT')}<div class="pf-rows">${priceRows(x)}</div>${gap(8)}
    ${+d.doc_fee > 0 ? p('**' + LEGAL.docFee + '**', 8.5) : ''}
    ${p('**Title:** The seller states that it has the right to sell this vehicle and that it is free of liens.', 9.5)}
    ${p(warrantyLine(x), 9.5)}
    ${sigs('Buyer', 'Date', 'Co-buyer', 'Date')}${sigs('For the seller', 'Date', 'Printed name and title', '')}`, footFor(x, 'Bill of sale'), snug(x));
};

/** Which parts of the agreement this deal needs. */
const agreeWhen = (w, x) => !w || { as_is: x.v.warranty !== 'implied', implied: x.v.warranty === 'implied', trade: hasTrade(x.d), brand: !!x.v.brand, texas: x.d?.tax_status !== 'out_of_state', out_of_state: x.d?.tax_status === 'out_of_state' }[w];
const initials = (t, co) => `<div class="pf-init"><div>${md(t)}</div><span>Buyer</span>${co ? '<span>Co-buyer</span>' : ''}</div>`;
F.purchase_agreement = x => {
  const d = x.d || {}, A = AGREEMENT;
  if (!A) return form(p('The purchase agreement did not load. Check the internet connection and load the page again.'));
  const co = !!x.co || x.blank, foot = n => [footFor(x, 'Purchase agreement'), `Page ${n} of 3`].join('  ·  ');
  const top = n => `<div class="pf-cont"><b>PURCHASE AGREEMENT</b><span>${esc([D.dealNo(x) ? 'Deal #' + D.dealNo(x) : '', D.car(x), x.v.vin].filter(Boolean).join('  ·  '))}</span></div>`;
  let n = 0;
  const terms = list => list.filter(t => agreeWhen(t.when, x)).map(t => { const s = `**${++n}. ${t.h}.** ${t.t.replace('{brand}', brandName(x.v.brand))}`; return t.box ? notice(s, 10) : p(s, 10); }).join('');
  const last = co => `<div class="pf-inits">${initials('Initials for this page', co)}</div>`;
  return form(`${header(x, 'PURCHASE AGREEMENT')}${p(A.intro, 9.5)}
    ${bar('BUYER')}${buyerBoxes(x)}
    ${gap()}${bar('VEHICLE')}${vehicleBoxes(x)}${x.v.brand ? boxes(['TITLE BRAND'], [brandName(x.v.brand)], [1]) : ''}
    ${tradeBoxes(x)}
    ${gap()}${bar('PRICE AND PAYMENT')}<div class="pf-rows">${priceRows(x)}</div>${gap(8)}
    ${+d.doc_fee > 0 ? p('**' + LEGAL.docFee + '**', 8.5) : ''}
    ${p('**' + LEGAL.buyersGuide + '**', 9)}${last(co)}`, foot(1), snug(x))
  + form(`${top(2)}${bar('TERMS')}${terms(A.page2)}${last(co)}`, foot(2), 'pf-terms')
  + form(`${top(3)}${bar('TERMS, CONTINUED')}${terms(A.page3)}
    ${gap()}${bar('THE BUYER INITIALS EACH LINE')}${A.initials.filter(t => agreeWhen(t.when, x)).map(t => initials(t.t, co)).join('')}
    ${gap()}${bar('SIGNATURES')}${p(`**${A.sign}**`, 10)}
    ${sigs('Buyer', 'Date', 'Co-buyer', 'Date')}${sigs('For the Dealer', 'Date', 'Printed name and title', '')}`, foot(3), 'pf-terms');
};

F.odometer = (x, trade = false) => {
  const miles = trade ? (+x.d?.trade_miles > 0 ? Number(x.d.trade_miles).toLocaleString('en-US') : '') : D.miles(x);
  const dealer = [D.name(x), D.address(x)], buyer = [[D.buyer(x), D.cobuyer(x)].filter(Boolean).join(' and '), D.buyerAddress(x)];
  return form(`<div class="pf-big">${trade ? 'ODOMETER DISCLOSURE STATEMENT · TRADE-IN' : 'ODOMETER DISCLOSURE STATEMENT'}</div>
    ${p('Federal law (and State law, if applicable) requires that you state the mileage upon transfer of ownership. Failure to complete or providing a false statement may result in fines and/or imprisonment.', 10)}
    ${p(`I, ${(trade ? D.buyer(x) : D.name(x)) || '______________________________'} (transferor's name, print), state that the odometer now reads ${miles || '________'} (no tenths) miles and to the best of my knowledge that it reflects the actual mileage of the vehicle described below, unless one of the following statements is checked.`, 10)}
    ${check(false, '(1) I hereby certify that to the best of my knowledge the odometer reading reflects the amount of mileage in excess of its mechanical limits.', 10)}
    ${check(false, '(2) I hereby certify that the odometer reading is NOT the actual mileage and should not be relied upon. **WARNING – ODOMETER DISCREPANCY.**', 10)}
    ${gap()}${bar(trade ? 'VEHICLE TRADED IN' : 'VEHICLE')}
    ${trade ? boxes(['YEAR, MAKE, MODEL', 'BODY', 'COLOR'], [D.trade(x), x.d?.trade_body, x.d?.trade_color], [60, 20, 20]) + boxes(['VEHICLE IDENTIFICATION NUMBER (VIN)', 'TITLE #', 'PLATE'], [x.d?.trade_vin, x.d?.trade_title, x.d?.trade_plate], [50, 25, 25]) : vehicleBoxes(x)}
    ${gap()}${bar('TRANSFEROR (SELLER)')}${boxes(['NAME', 'ADDRESS'], trade ? buyer : dealer, [40, 60])}
    ${boxes(['DATE OF TRANSFER'], [D.date(x)], [1])}${sigs("Transferor's signature", 'Date signed', 'Printed name', '')}
    ${bar('TRANSFEREE (BUYER)')}${boxes(['NAME', 'ADDRESS'], trade ? dealer : buyer, [40, 60])}
    ${sigs("Transferee's signature", 'Date', 'Printed name', '')}
    ${p('The seller checks a box above only if it applies. Leave both boxes empty when the mileage shown is the actual mileage.', 8.5)}`,
  footFor(x, trade ? 'Trade-in odometer disclosure' : 'Odometer disclosure statement'));
};
F.odometer_trade = x => F.odometer(x, true);

F.we_owe = x => {
  const w = [6, 54, 20, 20];
  const owed = String(x.d?.we_owe || '').split('\n').map(s => s.trim()).filter(Boolean);
  let rows = boxes(['#', 'WHAT IS OWED', 'COST PAID BY', 'PROMISED BY (DATE)'], ['1', owed[0], '', ''], w);
  for (let i = 2; i <= Math.max(7, owed.length); i++) rows += boxes(['', '', '', ''], [String(i), owed[i - 1], '', ''], w);
  return form(`${header(x, 'WE OWE')}${boxes(['BUYER NAME', 'PHONE'], [D.buyer(x), x.c.phone], [65, 35])}${vehicleBoxes(x)}
    ${p('List everything the dealer agreed to do or provide after the sale, such as repairs, a second key or detailing. If nothing is owed, write NONE on the first line.')}
    ${bar('ITEMS OWED')}${rows}${gap()}${check(false, 'Nothing is owed on this sale.', 10)}
    ${sigs('Buyer', 'Date', 'Co-buyer', 'Date')}${sigs('Dealer representative', 'Date', 'Printed name and title', '')}`, footFor(x, 'We Owe'));
};

F.insurance = x => {
  const d = x.d, fin = d && L.isFinanced(d.type);
  const lien = !d ? '' : d.type === 'bhph' ? D.name(x) : (d.lender || '');
  return form(`${header(x, 'AGREEMENT TO PROVIDE INSURANCE')}${boxes(['BUYER NAME', 'ADDRESS'], [D.buyer(x), D.buyerAddress(x)], [40, 60])}${vehicleBoxes(x)}
    ${p('**Liability insurance.** Texas law requires liability insurance of at least $30,000 for injury to one person, $60,000 for injury to all people in one accident and $25,000 for property damage (30/60/25). I agree to keep at least that coverage on this vehicle from the day I take it.')}
    ${p('**Physical damage insurance (financed vehicles).** If this vehicle is financed, I agree to keep comprehensive and collision coverage, with the lienholder named as loss payee, for as long as I owe money on the contract, and to show proof of it when asked.')}
    ${boxes(['LIENHOLDER / LOSS PAYEE', 'MAXIMUM DEDUCTIBLE'], [fin ? lien : (d?.type ? 'None (cash deal)' : ''), +d?.ins_deductible > 0 ? money(d.ins_deductible) : ''], [70, 30])}
    ${gap()}${bar('MY INSURANCE')}
    ${boxes(['INSURANCE COMPANY', 'POLICY #', 'EFFECTIVE DATE'], [d?.ins_company, d?.ins_policy, nice(d?.ins_date)], [45, 30, 25])}
    ${boxes(['AGENT', 'AGENT PHONE', 'VERIFIED BY (DEALER)'], [d?.ins_agent, d?.ins_phone, ''], [45, 25, 30])}
    ${sigs('Buyer', 'Date', 'Co-buyer', 'Date')}`, footFor(x, 'Agreement to provide insurance'));
};

F.airbag = x => form(`${header(x, 'AIRBAG DISCLOSURE')}${boxes(['BUYER NAME'], [D.buyer(x)], [1])}${vehicleBoxes(x)}
  ${p('The dealer has not taken apart or tested the airbag (supplemental restraint) system. The boxes ticked below show what the dealer knows on the date of sale.')}
  ${check(false, 'The airbag warning light comes on at start-up and then goes off.', 10)}${check(false, 'The airbag warning light stays on or flashes.', 10)}
  ${check(false, 'The dealer knows the airbags were deployed and have been replaced.', 10)}${check(false, 'The dealer does not know whether the airbags have ever been deployed.', 10)}
  ${gap()}${bar('SAFETY RECALLS')}${p('Open recalls checked by VIN at nhtsa.gov/recalls on ______________ (date).')}
  ${check(false, 'No open recalls were found.', 10)}${check(false, 'Open recalls found: ______________________________________________', 10)}
  ${gap()}${p('I have read this disclosure and received a copy.')}${sigs('Buyer', 'Date', 'Dealer representative', 'Date')}`, footFor(x, 'Airbag disclosure'));

F.contact_consent = x => form(`${header(x, 'CONTACT CONSENT')}${boxes(['NAME', 'MOBILE PHONE', 'EMAIL'], [D.buyer(x), x.c.phone, x.c.email], [40, 25, 35])}
  ${p(`You choose how ${x.p.name || 'the dealer'} may contact you. These choices are optional. They are not a condition of buying this vehicle or getting financing, and you can change them any time by telling the dealer. Message and data rates may apply.`)}
  ${check(false, 'Calls and text messages about my vehicle, my account and my payments, at the mobile number above.', 10)}
  ${check(false, 'Emails about my vehicle, my account and my payments.', 10)}
  ${check(false, 'Calls, texts and emails about offers and promotions, which may be sent with automated technology.', 10)}
  ${check(false, 'Please contact me only as needed to complete this sale.', 10)}
  ${sigs('Buyer', 'Date', 'Co-buyer', 'Date')}`, footFor(x, 'Contact consent'));

F.optional_products = x => {
  const w = [46, 18, 18, 18], sc = +x.d?.service_contract || 0, gp = +x.d?.gap || 0;
  return form(`${header(x, 'OPTIONAL PRODUCTS DISCLOSURE')}${boxes(['BUYER NAME'], [D.buyer(x)], [1])}${vehicleBoxes(x)}
    ${p("The products below are optional. You don't have to buy any of them to buy this vehicle or to get financing, and the vehicle's price and your credit approval don't depend on them. Write your initials to accept or decline each one.")}
    ${bar('PRODUCTS')}
    ${boxes(['PRODUCT', 'PRICE', 'ACCEPT (INITIALS)', 'DECLINE (INITIALS)'], ['Service contract', sc > 0 ? money(sc) : '', '', ''], w)}
    ${boxes(['', '', '', ''], ['GAP (debt cancellation)', gp > 0 ? money(gp) : '', '', ''], w)}
    ${boxes(['', '', '', ''], ['Other:', '', '', ''], w)}${boxes(['', '', '', ''], ['Other:', '', '', ''], w)}
    ${line('Total of optional products accepted', m(x, sc + gp))}
    ${sigs('Buyer', 'Date', 'Co-buyer', 'Date')}${sigs('Dealer representative', 'Date', '', '')}`, footFor(x, 'Optional products disclosure'));
};

F.as_is = x => {
  const implied = x.v.warranty === 'implied';
  return form(`${header(x, implied ? 'WARRANTY ACKNOWLEDGEMENT' : 'AS IS · NO DEALER WARRANTY')}${boxes(['BUYER NAME'], [D.buyer(x)], [1])}${vehicleBoxes(x)}
    ${p(warrantyLine(x), 10)}
    ${implied ? '' : p('**AS IS – NO DEALER WARRANTY.** YOU WILL PAY ALL COSTS FOR ANY REPAIRS. The dealer assumes no responsibility for any repairs regardless of any oral statements about the vehicle.', 10)}
    ${p('I had the chance to inspect the vehicle, or have it inspected by a mechanic of my choice, before buying it. I received the Buyers Guide for this vehicle.', 10)}
    ${sigs('Buyer', 'Date', 'Co-buyer', 'Date')}${sigs('Dealer representative', 'Date', '', '')}`, footFor(x, implied ? 'Warranty acknowledgement' : 'As-is acknowledgement'));
};

F.contract = x => {
  const d = x.d, r = x.r;
  const oddLast = r.term > 1 && Math.abs(r.lastPayment - r.payment) >= 0.01;
  const regular = oddLast ? r.term - 1 : r.term;
  const first = D.firstDue(x);
  // Texas allows a late charge only after the 15th day and at most 5% of the payment (Finance Code 348.107).
  const late = `If any payment is not received in full within ${Math.max(15, +x.p.lateDays || 0)} days after it is due, you will pay a late charge of ${+x.p.lateFee > 0 ? money(Math.min(+x.p.lateFee, Math.floor(r.payment * 5 + 1e-6) / 100)) + '.' : '5% of the payment.'}`;
  const tila = [['ANNUAL PERCENTAGE RATE', 'The cost of your credit as a yearly rate.', num(d.apr) + ' %'],
    ['FINANCE CHARGE', 'The dollar amount the credit will cost you.', money(r.financeCharge)],
    ['Amount Financed', 'The amount of credit provided to you or on your behalf.', money(r.amountFinanced)],
    ['Total of Payments', 'The amount you will have paid after you have made all payments as scheduled.', money(r.totalOfPayments)],
    ['Total Sale Price', `The total cost of your purchase on credit, including your down payment of ${money(r.totalDown)}.`, money(r.totalSalePrice)]];
  // Each charge on its own line, in the order Texas's model contract uses (7 TAC 84.808(8)).
  const lined = L.FEE_LINES.some(([k, , gov]) => gov && +d[k] > 0), fee = k => +d[k] || 0;
  const others = [['Net trade-in payoff', r.negativeEquity], ['Debt cancellation (GAP) agreement fee', fee('gap')],
    ['Official fees paid to government agencies', lined ? fee('mobility_fee') + fee('rb_fee') + fee('ev_fee') + fee('proc_fee') + fee('plate_fee') : 0], ["Dealer's inventory tax", r.inventoryTax], ['Sales tax', r.salesTax],
    [lined ? 'Government license and registration fees' : 'Government title, license and registration fees', lined ? fee('license_fee') + fee('reg_fee') : r.govFees], ['Certificate of title fee', lined ? fee('title_fee') : 0],
    ['Government vehicle inspection program replacement fee', lined ? fee('insp_fee') : 0], ['Vehicle emissions inspection fee', lined ? fee('emissions_fee') : 0], ['Deputy service fee', lined ? fee('deputy_fee') : 0],
    ['Documentary fee', fee('doc_fee')], ['Service contract, paid to ______________________', fee('service_contract')], ['Lender processing fee', r.lenderFee], ['Other, paid to ______________ for ______________', fee('other_fees')]]
    .map(([a, v]) => [a, r2(v)]).filter(o => o[1] > 0);
  const contact = D.name(x) + (x.p.phone ? ' at ' + x.p.phone : '');
  return form(`${header(x, 'RETAIL INSTALLMENT CONTRACT')}
    ${boxes(['BUYER', 'ADDRESS'], [D.buyer(x), D.buyerAddress(x)], [40, 60])}
    ${check(true, 'Used vehicle', 9)}${check(x.c.ctype !== 'business', 'Personal, family or household use', 9)}${check(x.c.ctype === 'business', 'Business or commercial use', 9)}
    ${boxes(['CO-BUYER', 'SELLER-CREDITOR'], [D.cobuyer(x), [D.name(x), D.address(x)].filter(Boolean).join(', ')], [40, 60])}
    ${p('You, the Buyer (and Co-Buyer, if any), may buy the vehicle below for cash or on credit. By signing this contract, you choose to buy the vehicle on credit under the agreements in this contract. You agree to pay the Seller-Creditor (called "Seller" in this contract) the Amount Financed and Finance Charge according to the payment schedule below.', 9)}
    ${vehicleBoxes(x)}
    <div class="pf-tila">${tila.map(([h, s, v], i) => `<div class="${i < 2 ? 'b' : ''}"><div class="pf-th">${esc(h)}</div><div class="pf-ts">${esc(s)}</div><div class="pf-tv">${esc(v)}</div></div>`).join('')}</div>
    ${p('**Your payment schedule will be:**')}
    ${boxes(['NUMBER OF PAYMENTS', 'AMOUNT OF PAYMENTS', 'WHEN PAYMENTS ARE DUE'], [String(regular), money(r.payment), cap(D.freq(x)) + ', beginning ' + nice(first)], [22, 25, 53])}
    ${oddLast ? boxes(['NUMBER OF PAYMENTS', 'AMOUNT OF PAYMENTS', 'WHEN PAYMENTS ARE DUE'], ['1', money(r.lastPayment), 'Final payment, ' + nice(dueDate(first, d.frequency, r.term - 1))], [22, 25, 53]) : ''}
    ${p('**Late charge.** ' + late, 9)}${p('**Prepayment.** You may pay all or part of the unpaid balance at any time without penalty.', 9)}
    ${p('**Security interest.** You are giving a security interest in the vehicle being purchased.', 9)}
    ${p('**Additional information:** See the rest of this contract for any additional information about nonpayment, default, any required repayment in full before the scheduled date, prepayment refunds and penalties, and security interest.', 9)}
    ${bar('ITEMIZATION OF AMOUNT FINANCED')}
    ${line('1. Cash price', money(d.price), true)}
    ${line('Gross trade-in allowance', money(d.trade_allowance))}${line('Less payoff by Seller', money(d.trade_payoff))}
    ${line('Net trade-in (if negative, enter 0 and see line 4A)', money(Math.max(0, (+d.trade_allowance || 0) - (+d.trade_payoff || 0))))}
    ${line('Cash', money(d.cash_down))}${line('2. Total down payment', money(r.totalDown), true)}
    ${line('3. Unpaid balance of cash price (1 minus 2)', money((+d.price || 0) - r.totalDown), true)}
    ${p('4. Other charges including amounts paid to others on your behalf (Seller may keep part of these amounts):', 9)}
    ${others.map(([label, v], i) => line(String.fromCharCode(65 + i) + '. ' + label, money(v))).join('')}
    ${+d.doc_fee > 0 ? p('**' + LEGAL.docFee + '**', 8.5) : ''}
    ${line('Total other charges and amounts paid to others', money(r2(others.reduce((s, o) => s + o[1], 0))), true)}
    ${line('5. Amount Financed (3 plus 4)', money(r.amountFinanced), true)}
    ${gap()}${bar('OTHER TERMS')}
    ${p('**Finance charge.** The Seller figures the Finance Charge by the true daily earnings method: each day it earns 1/365 of the Annual Percentage Rate on the unpaid principal balance. Payments go first to finance charge earned, then to principal. The figures above assume you pay on the scheduled days. If you pay early or pay more, your Finance Charge will be less; if you pay late or miss a payment, it will be more.', 8.5)}
    ${p('**Insurance.** You agree to keep the vehicle insured against loss and physical damage until this contract is paid in full, naming the Seller as loss payee. You may use a policy you already have or get one from any insurer authorized to do business in Texas.', 8.5)}
    ${notice('**' + LEGAL.noLiability + '**', 10)}
    ${p('**Default.** You will be in default if you do not pay any payment in full when it is due, or if you break any other promise in this contract. If you default, the Seller may use the remedies Texas law allows, including requiring you to pay the rest of what you owe at once and taking back the vehicle, after giving you any notice and chance to cure that the law requires.', 8.5)}
    ${p("**Title.** The Seller will be shown as lienholder on the vehicle's title until this contract is paid in full.", 8.5)}
    ${p(warrantyLine(x), 8.5)}
    ${notice('In this box only, the word "you" refers to the Buyer. **' + LEGAL.buyersGuide + '**')}
    ${p('**The Annual Percentage Rate may be negotiated with the Seller. The Seller may assign this contract and retain its right to receive a part of the Finance Charge.**', 9)}
    ${notice('**NOTICE: ' + LEGAL.holder + '**', 10)}
    ${notice(`For questions or complaints about this contract, contact ${contact}. ${LEGAL.occc}`)}
    ${notice('**' + LEGAL.toBuyer + '**', 10)}
    <div class="pf-keep">${p('**' + LEGAL.copy + '**', 10)}
    ${sigs('Buyer signs', 'Date', 'Co-buyer signs', 'Date')}${sigs('Seller: ' + D.name(x) + '  By', 'Title', '', '')}</div>`, footFor(x, 'Retail installment contract'), 'pf-legal');
};
const cap = s => s ? s[0].toUpperCase() + s.slice(1) : '';

F.schedule = x => {
  const d = x.d, r = x.r, first = D.firstDue(x);
  const rows = L.amortize(r.amountFinanced, +d.apr || 0, r.term, d.frequency, r.payment);
  return form(`${header(x, 'PAYMENT SCHEDULE')}
    ${boxes(['BUYER', 'VEHICLE', 'VIN'], [D.buyer(x), D.car(x), x.v.vin], [32, 33, 35])}
    ${boxes(['AMOUNT FINANCED', 'APR', 'PAYMENT', 'NUMBER OF PAYMENTS'], [money(r.amountFinanced), num(d.apr) + ' %', money(r.payment) + ' ' + D.freq(x), String(r.term)], [25, 15, 35, 25])}
    <table class="pf-table"><thead><tr><th>#</th><th>Due date</th><th>Payment</th><th>Interest</th><th>Principal</th><th>Balance</th></tr></thead><tbody>
    ${rows.map(w => `<tr><td>${w.n}</td><td>${esc(nice(dueDate(first, d.frequency, w.n - 1)))}</td><td>${money(w.payment)}</td><td>${money(w.interest)}</td><td>${money(w.principal)}</td><td>${money(w.balance)}</td></tr>`).join('')}
    </tbody></table>
    ${p('Dates and amounts assume each payment is made on its due date. Paying early lowers the interest; paying late raises it.', 8.5)}`, footFor(x, 'Payment schedule'));
};

F.title_worksheet = x => {
  const d = x.d || {}, r = x.r || L.desk({});
  const lien = d.type === 'bhph' ? kv('First lienholder', D.name(x)) + kv('Lienholder address', D.address(x)) + kv('Date of lien', D.date(x))
    : d.type === 'finance' ? kv('First lienholder', d.lender || "(lender's name and address from the contract)") + kv('Date of lien', D.date(x))
      : kv('First lienholder', 'None (cash deal)');
  return form(`${header(x, 'TITLE APPLICATION WORKSHEET')}
    ${p("Worksheet for entering the title application in webDEALER or on the official Form 130-U from txdmv.gov. Check each item against the title and the buyer's ID. This page is not a state form.", 9)}
    ${bar('VEHICLE')}${kv('VIN', x.v.vin)}${kv('Year / make / model', [D.car(x), x.v.trim].filter(Boolean).join(' '))}${kv('Body style', x.v.body)}
    ${kv('Major color', x.v.color)}${kv('Odometer reading', D.miles(x))}${kv('Title brand', brandName(x.v.brand) || 'None')}${kv('Stock #', x.v.stock)}
    ${bar('APPLICANT (BUYER)')}${kv('Name', D.buyer(x))}${kv('ID / driver license', D.dl(x))}${kv('License expires', nice(x.c.dl_expiry))}
    ${kv('Date of birth', nice(x.c.dob))}${kv('Mailing address', D.buyerAddress(x))}${x.c.county ? kv('County', x.c.county) : ''}${kv('Phone / email', [x.c.phone, x.c.email].filter(Boolean).join('  '))}
    ${bar('SALE AND TAX')}${kv('Date of sale', D.date(x))}${kv('Sales price', money(d.price))}
    ${kv('Trade-in allowance', +d.trade_allowance > 0 ? money(d.trade_allowance) + '  (' + D.trade(x) + ')' : 'None')}
    ${kv('Taxable amount', money(Math.max(0, (+d.price || 0) - (+d.trade_allowance || 0))))}${kv('Tax rate', num(d.tax_rate) + ' %')}
    ${kv('Motor vehicle sales tax', money(r.salesTax))}${kv('Title and registration fees', money(r.govFees))}
    ${bar('LIENHOLDER')}${lien}
    ${bar('SELLER')}${kv('Dealer', D.name(x))}${kv('Dealer license (GDN)', x.p.license)}${kv('Address', D.address(x))}`, footFor(x, 'Title worksheet (internal)'));
};

F.recap = x => {
  const d = x.d, r = x.r, fin = L.isFinanced(d.type);
  const days = x.v.acquired ? L.daysInStock(x.v) : 0;
  return form(`${header(x, 'DEAL RECAP')}
    ${kv('Buyer', D.buyer(x) + (x.c.phone ? '  ·  ' + x.c.phone : ''))}${x.co ? kv('Co-buyer', D.cobuyer(x)) : ''}${d.salesperson ? kv('Salesperson', d.salesperson) : ''}${kv('Vehicle', ('#' + (x.v.stock || '') + '  ' + D.car(x)).trim())}
    ${kv('Deal type', (L.DEAL_TYPE[d.type] || '') + (d.lender ? ' (' + d.lender + ')' : ''))}${kv('Stage', L.STAGE[d.stage] || '')}${kv('Days in stock', String(days))}
    ${bar('FRONT END')}${line('Sale price', money(d.price))}${line('Vehicle cost', money(-(+x.v.cost || 0)))}${line('Recon / repairs', money(-(+x.v.recon || 0)))}
    ${line('Front gross', money(L.gross(d, x.v).front), true)}
    ${+d.trade_allowance > 0 ? line('Trade allowance (' + D.trade(x) + ')', money(d.trade_allowance)) : ''}${line('Doc fee', money(d.doc_fee))}
    ${bar('PRODUCTS AND FINANCING')}${line('Service contract (sale price)', money(d.service_contract))}${line('GAP (sale price)', money(d.gap))}${line('Cash down', money(d.cash_down))}
    ${fin ? line('Amount financed', money(r.amountFinanced)) + kv('APR / term', num(d.apr) + ' %  ·  ' + r.term + ' payments, ' + D.freq(x)) + line('Payment', money(r.payment))
      + line('Finance charge (interest over the term)', money(r.financeCharge)) + line('Total of payments', money(r.totalOfPayments))
      : line('Total collected', money(r.totalCashPrice + r.negativeEquity))}
    ${d.notes ? bar('NOTES') + p(d.notes, FILL.size) : ''}`, footFor(x, 'Deal recap (internal, not for the buyer)'));
};

// ---------- New forms (Dec 2026) ----------

export const REBUILT_WORDS = 'This motor vehicle has been repaired, rebuilt or, reconstructed after formerly being titled as a salvage motor vehicle.';
export const BRAND = L.BRAND;
const brandName = b => b ? BRAND[b] || b : '';
function brandAckText(b, who = '') {
  if (b === 'salvage') return 'I am aware at the time of purchase that this motor vehicle has a SALVAGE title. It is a damaged vehicle. It may not be registered or driven on public roads until it is repaired, inspected and issued a rebuilt title.';
  if (b === 'flood') return "I am aware at the time of purchase that this motor vehicle's title is branded FLOOD DAMAGE, meaning the vehicle has been damaged by water.";
  return `I, ${who || '______________________________'}, acknowledge that at the time of purchase, I am aware that this vehicle has been repaired, rebuilt, or reconstructed and was formerly titled as a salvage motor vehicle.`;
}

F.trade_equity = x => {
  const d = x.d || {}, r = x.r || L.desk({}), allow = +d.trade_allowance || 0, owe = +d.trade_payoff || 0, eq = r2(allow - owe), b = x.blank;
  const row = (k, v) => `<div class="pf-money"><span>${md(k)}</span><span>${esc(v)}</span></div>`;
  return form(`<div class="pf-big">Texas Disclosure of Equity in Trade-in Motor Vehicle</div>
    ${row('Valid as of (date)', D.date(x))}${row('Buyer(s)', [D.buyer(x), D.cobuyer(x)].filter(Boolean).join(' and '))}${row('Date', D.date(x))}
    ${gap()}${bar('TRADE-IN MOTOR VEHICLE')}
    ${boxes(['MAKE', 'MODEL', 'YEAR', 'VIN'], [d.trade_make || (d.trade_year ? '' : D.trade(x)), d.trade_model, d.trade_year || '', d.trade_vin], [20, 25, 12, 43])}
    ${row("Dealership's trade-in allowance", b ? '' : money(allow))}${row('Amount owed on the trade-in', b ? '' : money(owe))}
    ${row('**EQUITY amount** (allowance minus amount owed)', b ? '' : money(eq))}
    <div style="display:flex;gap:28pt">${check(!b && eq >= 0, '**POSITIVE**', 10)}${check(!b && eq < 0, '**NEGATIVE**', 10)}</div>
    ${p(LEGAL.equity, 10)}
    ${gap()}${bar('VEHICLE YOU ARE BUYING')}${row('Cash price of vehicle', m(x, d.price))}${row('Amount financed', m(x, r.amountFinanced))}
    ${sigs('Buyer', 'Date', 'Co-buyer', 'Date')}${sigs('Dealer', 'Date', 'Printed name', '')}
    ${boxes(['DEALERSHIP', 'ADDRESS', 'PHONE'], [D.name(x), D.address(x), x.p.phone], [34, 44, 22])}`, footFor(x, 'Trade-in equity disclosure'));
};
F.brand_ack = x => {
  const b = x.v.brand || 'rebuilt';
  return form(`${header(x, b === 'rebuilt' ? 'REBUILT VEHICLE DISCLOSURE' : 'TITLE BRAND DISCLOSURE')}
    ${boxes(['BUYER NAME', 'ADDRESS'], [D.buyer(x), D.buyerAddress(x)], [40, 60])}${vehicleBoxes(x)}${boxes(['TITLE BRAND'], [brandName(b)], [1])}
    ${gap(10)}${p('**' + brandAckText(b, D.buyer(x)) + '**', 14)}
    ${p("**Buyer's acknowledgement:** By signing below, I confirm I read this disclosure before I bought the vehicle.", 14)}
    ${sigs('Buyer signs here (separate signature)', 'Date', 'Co-buyer signs here', 'Date')}${sigs('Dealer representative', 'Date', '', '')}
    ${p('The buyer keeps the signed original. The dealer keeps a copy with the sale records. Texas rule 43 TAC 215.160 requires this signed acknowledgement, in 14-point type or larger, when a dealer sells a vehicle that was formerly titled as salvage.', 9)}`,
  footFor(x, 'Title brand disclosure'));
};

F.brand_sign = x => {
  const b = x.v.brand || 'rebuilt';
  const words = b === 'rebuilt' ? REBUILT_WORDS : b === 'salvage'
    ? 'This motor vehicle has a salvage title. It may not be registered or driven on public roads until it is repaired, inspected and issued a rebuilt title.'
    : 'This motor vehicle has a title branded flood damage.';
  return form(`<div class="pf-sign"><div class="pf-sign-h">${esc(b === 'rebuilt' ? 'REBUILT SALVAGE VEHICLE' : 'TITLE BRAND: ' + brandName(b).toUpperCase())}</div>
    <div class="pf-sign-w">${esc(words)}</div>
    <div class="pf-sign-c">${esc(D.car(x))}${x.v.stock ? '   ·   Stock ' + esc(x.v.stock) : ''}<br>VIN ${esc(x.v.vin || '_________________________')}</div>
    ${p('Post where it can be read from outside the vehicle while it is offered for sale (43 TAC 215.160).', 9)}</div>`);
};

F.purchase_order = x => {
  const cost = x.blank || !(+x.v.cost > 0) ? '' : money(x.v.cost);
  return form(`${header(x, 'VEHICLE PURCHASE ORDER')}
    ${p('The dealer named above (the Buyer) agrees to buy, and the Seller agrees to sell, the vehicle below on these terms.')}
    ${bar('SELLER')}${boxes(['SELLER NAME', 'PHONE'], [x.v.seller_name, x.v.seller_phone], [65, 35])}
    ${boxes(['ADDRESS', 'ID / DRIVER LICENSE # AND STATE'], [x.v.seller_address, ''], [60, 40])}
    ${bar('VEHICLE')}${vehicleBoxes(x)}${boxes(['TITLE # / STATE', 'TITLE BRAND', 'KEYS'], ['', brandName(x.v.brand), ''], [45, 35, 20])}
    ${bar('PRICE AND PAYMENT')}
    ${boxes(['PURCHASE PRICE', 'DATE OF PURCHASE', 'PAID BY (CHECK # / CASH / OTHER)'], [cost, x.blank ? '' : nice(x.v.acquired), x.v.pay_method], [30, 30, 40])}
    ${boxes(['LIENHOLDER TO BE PAID OFF (IF ANY)', 'PAYOFF AMOUNT', 'NET PAID TO SELLER'], ['', '', ''], [50, 25, 25])}
    ${p("**Seller's statements.** The Seller states that the Seller owns the vehicle and has the right to sell it; that the title is or will be signed over to the Buyer free of liens except any lien listed above, which will be paid from the purchase price; and that the Seller knows of no title brand (salvage, rebuilt, flood) or odometer problem except as written here: ____________________________________________.", 9)}
    ${p("The Seller also signs an odometer disclosure statement. The Buyer keeps a copy of the Seller's photo ID and of the title, front and back, with this order.", 9)}
    ${sigs('Seller', 'Date', 'Co-seller', 'Date')}${sigs('For the Buyer (dealer)', 'Date', 'Printed name and title', '')}`,
  [D.name(x), x.v.stock ? 'Stock ' + x.v.stock : '', 'Dealer purchase order'].filter(Boolean).join('  ·  '));
};

export function receiptAmount(x) {
  if (!x.d || !x.r) return 0;
  const fin = L.isFinanced(x.d.type);
  return fin ? +x.d.cash_down || 0 : (+x.d.cash_down || 0) + Math.max(0, x.r.amountFinanced);
}
/** Money already recorded on the deal for this receipt: what was paid at the sale, not later contract payments. */
export function receivedAtSale(x) {
  const fin = L.isFinanced(x.d?.type), l = L.live(x.pays || []).filter(p => !p.void && (fin ? ['down', 'refund'].includes(p.kind) : true));
  return L.r2(l.reduce((s, p) => s + (p.kind === 'refund' ? -1 : 1) * (+p.amount || 0), 0));
}
F.receipt = x => {
  const pay = x.pay, due = x.blank ? 0 : receiptAmount(x), amt = x.blank ? 0 : pay ? +pay.amount : receivedAtSale(x), fin = L.isFinanced(x.d?.type), refund = pay?.kind === 'refund';
  const used = [...new Set((x.pays || []).filter(p => !p.void && !p.deleted && p.kind !== 'refund' && (!fin || p.kind === 'down')).map(p => p.method))], how = pay?.method || (amt > 0 && used.length === 1 ? used[0] : '');
  const what = { payment: 'Contract payment', down: 'Down payment', part: 'Part payment', full: 'Payment in full', payoff: 'Contract payoff', other: pay?.note || 'Payment', refund: 'Refund to the buyer' };
  const why = x.blank ? '' : pay ? (what[pay.kind] || 'Payment') + (x.owes > 0.004 ? `. ${money(x.owes)} still due` : '') : fin ? 'Down payment' : amt <= 0 ? '' : amt >= due - 0.005 ? 'Payment in full' : `Part payment. ${money(due - amt)} still due`;
  return form(`${header(x, refund ? 'REFUND RECEIPT' : 'PAYMENT RECEIPT')}${boxes([refund ? 'REFUNDED TO' : 'RECEIVED FROM', 'PHONE'], [D.buyer(x), x.c.phone], [65, 35])}${vehicleBoxes(x)}
    ${pay || x.blank ? boxes([refund ? 'AMOUNT REFUNDED' : 'AMOUNT RECEIVED', 'FOR'], [amt > 0 ? money(amt) : '', why], [35, 65])
      : boxes(['DUE AT THE SALE', 'AMOUNT RECEIVED', 'FOR'], [money(due), amt > 0 ? money(amt) : '', why], [25, 30, 45])}
    ${pay ? boxes(['DATE RECEIVED', 'RECEIVED BY', 'LATE FEE INCLUDED', 'BALANCE AFTER THIS PAYMENT'], [nice(pay.date), pay.by || '', +pay.late_fee ? money(pay.late_fee) : 'None', x.balance === undefined ? '' : money(x.balance)], [22, 30, 22, 26]) : ''}
    ${check(how === 'cash', 'Cash', 10)}${check(how === 'cashiers' || how === 'money_order', "Cashier's check or money order #______________", 10)}${check(how === 'check', 'Personal check #______________', 10)}
    ${check(how === 'card', 'Card (last 4 digits only) ________', 10)}${check(how === 'ach' || how === 'other', 'Other: ______________________________', 10)}
    ${p("**Cash over $10,000.** If the dealer receives more than $10,000 in cash for one sale (or related payments), the dealer must file IRS Form 8300 within 15 days. For a car sale, cash includes currency and cashier's checks, bank drafts and money orders of $10,000 or less.", 9)}
    ${refund ? sigs('Received by (buyer)', 'Date', 'Dealer', 'Date') : sigs('Received by (dealer)', 'Date', 'Buyer', 'Date')}`, footFor(x, 'Payment receipt'));
};

F.trade_payoff = x => {
  const est = x.blank ? 0 : +x.d?.trade_payoff || 0;
  return form(`${header(x, 'TRADE-IN PAYOFF AUTHORIZATION')}
    ${boxes(['OWNER OF THE TRADE-IN', 'PHONE'], [D.buyer(x), x.c.phone], [65, 35])}${boxes(['ADDRESS'], [D.buyerAddress(x)], [1])}
    ${bar('TRADE-IN')}${boxes(['YEAR, MAKE, MODEL', 'VIN'], [D.trade(x), x.d?.trade_vin || ''], [50, 50])}
    ${bar('LOAN TO BE PAID OFF')}${boxes(['LIENHOLDER', 'PHONE'], [x.d?.payoff_lender, x.d?.payoff_phone], [65, 35])}${boxes(['LIENHOLDER ADDRESS', 'LOAN / ACCOUNT #'], [x.d?.payoff_address, ''], [60, 40])}
    ${boxes(['ESTIMATED PAYOFF', 'GOOD THROUGH', 'VERIFIED WITH (NAME, DATE)'], [est > 0 ? money(est) : '', nice(x.d?.payoff_good), ''], [30, 25, 45])}
    ${p(`I authorize ${D.name(x)} to get the payoff amount from the lienholder above and to pay off that loan as part of this sale. I authorize the lienholder to release the payoff amount and the title to the dealer.`)}
    ${p("The estimated payoff is part of this deal. If the lienholder's actual payoff is higher, I will pay the difference to the dealer within ____ days after the dealer tells me. If it is lower, the dealer will refund the difference to me, unless the lienholder refunds it to me directly.")}
    ${p('Until the payoff is received by the lienholder, I remain responsible for my payments on that loan.')}
    ${sigs('Owner', 'Date', 'Co-owner', 'Date')}${sigs('Dealer representative', 'Date', '', '')}`, footFor(x, 'Trade-in payoff authorization'));
};

F.privacy = x => {
  const n = D.name(x);
  const no = ['For our marketing purposes (to offer our products and services to you)', 'For joint marketing with other financial companies',
    "For our affiliates' everyday business purposes: information about your transactions and experiences",
    "For our affiliates' everyday business purposes: information about your creditworthiness", 'For our affiliates to market to you', 'For nonaffiliates to market to you'];
  const w = [60, 20, 20];
  return form(`<div style="text-align:right;font-size:8pt">Rev. 12/2026</div>${boxes(['FACTS'], ['WHAT DOES ' + n.toUpperCase() + ' DO WITH YOUR PERSONAL INFORMATION?'], [1])}
    ${p('**Why?** Financial companies choose how they share your personal information. Federal law gives consumers the right to limit some but not all sharing. Federal law also requires us to tell you how we collect, share, and protect your personal information. Please read this notice carefully to understand what we do.', 10)}
    ${p('**What?** The types of personal information we collect and share depend on the product or service you have with us. This information can include: Social Security number and income; account balances and payment history; credit history and credit scores. When you are no longer our customer, we continue to share your information as described in this notice.', 10)}
    ${p(`**How?** All financial companies need to share customers' personal information to run their everyday business. In the section below, we list the reasons financial companies can share their customers' personal information; the reasons ${n} chooses to share; and whether you can limit this sharing.`, 10)}
    ${boxes(['REASONS WE CAN SHARE YOUR PERSONAL INFORMATION', 'DO WE SHARE?', 'CAN YOU LIMIT THIS SHARING?'], ['For our everyday business purposes (process your transactions, maintain your account, respond to court orders and legal investigations, or report to credit bureaus)', 'Yes', 'No'], w)}
    ${no.map(r => boxes(['', '', ''], [r, 'No', "We don't share"], w)).join('')}
    ${kv('Questions?', `Call ${x.p.phone || '_______________'} or visit us at ${D.address(x) || 'the dealership'}.`)}
    <div class="pf-break"></div>${bar('WHAT WE DO')}
    ${p('**How do we protect your personal information?** To protect your personal information from unauthorized access and use, we use security measures that comply with federal law. These measures include computer safeguards and secured files and buildings.', 10)}
    ${p('**How do we collect your personal information?** We collect your personal information, for example, when you apply for financing, give us your income information, provide employment information, give us your contact information, or make a payment. We also collect your personal information from others, such as credit bureaus.', 10)}
    ${p("**Why can't you limit all sharing?** Federal law gives you the right to limit only sharing for affiliates' everyday business purposes (information about your creditworthiness), affiliates from using your information to market to you, and sharing for nonaffiliates to market to you. State laws and individual companies may give you additional rights to limit sharing.", 10)}
    ${bar('DEFINITIONS')}
    ${p(`**Affiliates:** companies related by common ownership or control. ${n} has no affiliates that share your information.`, 10)}
    ${p(`**Nonaffiliates:** companies not related by common ownership or control. ${n} does not share with nonaffiliates so they can market to you.`, 10)}
    ${p(`**Joint marketing:** a formal agreement between nonaffiliated financial companies that together market financial products or services to you. ${n} doesn't jointly market.`, 10)}
    ${sigs('Received by buyer', 'Date', '', '')}`, [n, 'Privacy notice'].join('  ·  '));
};

F.credit_app = x => {
  const rw = [35, 25, 40], c = x.c.ctype === 'business' ? {} : x.c, co = x.co || {}, cash = v => +v > 0 ? money(v) : '', per = q => L.PAY_PERIOD[q.pay_period] || '';
  return form(`${header(x, 'CREDIT APPLICATION')}${bar('APPLICANT')}
    ${boxes(['FULL NAME', 'DATE OF BIRTH', 'SOCIAL SECURITY #'], [D.buyer(x), nice(x.c.dob), ''], [50, 20, 30])}
    ${boxes(['DRIVER LICENSE # / STATE', 'PHONE', 'EMAIL'], [D.dl(x), x.c.phone, x.c.email], [35, 25, 40])}
    ${boxes(['HOME ADDRESS', 'TIME THERE'], [D.buyerAddress(x), c.res_time], [75, 25])}
    ${boxes(['OWN / RENT / OTHER', 'MONTHLY RENT OR MORTGAGE', 'LANDLORD OR MORTGAGE CO. / PHONE'], [L.RES_TYPE[c.res_type], cash(c.res_payment), c.landlord], [20, 25, 55])}
    ${boxes(['PREVIOUS ADDRESS (IF LESS THAN 2 YEARS)', 'TIME THERE'], [c.prev_address, c.prev_res_time], [75, 25])}
    ${bar('EMPLOYMENT AND INCOME')}
    ${boxes(['EMPLOYER', 'POSITION', 'TIME THERE'], [c.employer, c.job_title, c.job_time], [45, 30, 25])}${boxes(['EMPLOYER ADDRESS', 'EMPLOYER PHONE'], [c.employer_address, c.employer_phone], [65, 35])}
    ${boxes(['GROSS INCOME', 'PAID (WEEKLY / BI-WEEKLY / MONTHLY)', 'NEXT PAYDAY'], [cash(c.income), per(c), nice(c.next_payday)], [30, 40, 30])}
    ${boxes(['PREVIOUS EMPLOYER (IF LESS THAN 2 YEARS)', 'TIME THERE'], [c.prev_employer, c.prev_job_time], [75, 25])}
    ${boxes(['OTHER INCOME AND SOURCE (optional)', 'AMOUNT'], [c.other_income, cash(c.other_income_amount)], [70, 30])}
    ${p("You don't have to list alimony, child support or separate maintenance income unless you want it counted.", 8)}
    ${bar('REFERENCES (NOT LIVING WITH YOU)')}
    ${[1, 2, 3, 4].map(i => boxes(i > 1 ? ['', '', ''] : ['NAME', 'PHONE', 'RELATIONSHIP / CITY'], [[i + '.', c[`ref${i}_name`]].filter(Boolean).join(' '), c[`ref${i}_phone`], c[`ref${i}_rel`]], rw)).join('')}
    ${bar('CO-APPLICANT (IF ANY)')}${boxes(['FULL NAME', 'DATE OF BIRTH', 'PHONE'], x.co ? [D.cobuyer(x), nice(x.co.dob), x.co.phone] : ['', '', ''], [50, 20, 30])}${boxes(['EMPLOYER', 'GROSS INCOME'], [[co.employer, co.job_title].filter(Boolean).join(', '), [cash(co.income), per(co).toLowerCase()].filter(Boolean).join(' ')], [70, 30])}
    ${p(`I certify that the information in this application is true and complete. I authorize ${D.name(x)} to check my credit, employment and references, and to share this application with companies that may finance or buy my contract. If my application is denied, I may ask for the reasons.`, 8.5)}
    ${notice('**Equal Credit Opportunity Act notice:** ' + LEGAL.ecoa)}
    ${sigs('Applicant', 'Date', 'Co-applicant', 'Date')}`, footFor(x, 'Credit application'));
};

export const DENIAL_REASONS = ["Credit application incomplete", "Insufficient number of credit references provided", "Unacceptable type of credit references provided", "Unable to verify credit references", "Temporary or irregular employment", "Unable to verify employment", "Length of employment", "Income insufficient for amount of credit requested", "Excessive obligations in relation to income", "Unable to verify income", "Length of residence", "Temporary residence", "Unable to verify residence", "No credit file", "Limited credit experience", "Poor credit performance with us", "Delinquent past or present credit obligations with others", "Collection action or judgment", "Garnishment or attachment", "Foreclosure or repossession", "Bankruptcy", "Number of recent inquiries on credit bureau report", "Value or type of collateral not sufficient", "Other, specify: ______________________"];
F.credit_denial = x => {
  const col = l => `<div>${l.map(r => check(false, r, 8.5)).join('')}</div>`;
  return form(`${header(x, 'NOTICE OF CREDIT DENIAL')}
    ${p('**Statement of Credit Denial, Termination or Change**', 10)}
    ${boxes(['DATE OF THIS NOTICE', "APPLICANT'S NAME", "APPLICANT'S ADDRESS"], ['', D.buyer(x), D.buyerAddress(x)], [18, 34, 48])}
    ${boxes(['DESCRIPTION OF ACCOUNT, TRANSACTION, OR REQUESTED CREDIT', 'DESCRIPTION OF ACTION TAKEN'], [D.car(x) ? 'Financing to buy a ' + D.car(x) : '', ''], [60, 40])}
    ${bar('PART I: PRINCIPAL REASON(S) FOR CREDIT DENIAL, TERMINATION, OR OTHER ACTION TAKEN CONCERNING CREDIT')}
    ${p('This section must be completed in all instances.', 8.5)}
    <div class="pf-cols">${col(DENIAL_REASONS.slice(0, 12))}${col(DENIAL_REASONS.slice(12))}</div>
    ${bar('PART II: DISCLOSURE OF USE OF INFORMATION OBTAINED FROM AN OUTSIDE SOURCE')}
    ${p('This section should be completed if the credit decision was based in whole or in part on information that has been obtained from an outside source.', 8.5)}
    ${check(false, LEGAL.denialReport, 8.5)}
    ${boxes(['REPORTING AGENCY NAME', 'ADDRESS', 'TOLL-FREE TELEPHONE NUMBER'], ['', '', ''], [30, 45, 25])}
    ${check(false, LEGAL.denialScore, 8.5)}
    ${boxes(['YOUR CREDIT SCORE', 'DATE', 'SCORES RANGE FROM A LOW OF / TO A HIGH OF', 'KEY FACTORS THAT ADVERSELY AFFECTED YOUR SCORE'], ['', '', '', ''], [15, 13, 32, 40])}
    ${check(false, LEGAL.denialOutside, 8.5)}
    ${boxes(["IF YOU HAVE ANY QUESTIONS REGARDING THIS NOTICE, CONTACT", 'ADDRESS', 'TELEPHONE NUMBER'], [x.p.name || '', D.address(x), x.p.phone], [35, 43, 22])}
    ${notice('**Notice:** ' + LEGAL.ecoa)}`, footFor(x, 'Credit denial notice'), 'pf-tight');
};
// Nothing else may be on this page: no dealership name, no deal number, no signature lines.
F.cosigner_notice = () => form(`<div class="pf-big">NOTICE TO COSIGNER</div>${LEGAL.cosigner.split('\n\n').map(t => p(t, 12)).join(gap(8))}`);

function cover(x, title, items) {
  return form(`${header(x, title.toUpperCase())}
    ${boxes(['BUYER', 'VEHICLE', 'STOCK #'], [[D.buyer(x), D.cobuyer(x)].filter(Boolean).join(' and '), D.car(x), x.v.stock], [40, 40, 20])}
    ${boxes(['VIN', 'DEAL TYPE'], [x.v.vin, x.d ? L.DEAL_TYPE[x.d.type] || '' : ''], [60, 40])}
    ${bar('IN THIS PACK, IN ORDER')}
    ${items.map((k, i) => check(false, `**${i + 1}. ${formName(k)}**` + (OWN.includes(k) ? (ownPaper(x.d, k) ? '  Your own PDF.' : '  NOT ADDED YET. Print it separately.') : isOfficial(k) ? '  Official form' : k === 'brand_ack' ? '  Buyer signs it separately and gets the original.' : ''), 10)).join('')}
    ${p("Tick each form once it's signed. Signature lines are left blank for the people signing.", 9)}`,
  footFor(x, title + ' checklist'));
}

// ---------- Official forms, filled in ----------

const MONTH_DAY = iso => { const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso || ''); return m ? `${m[2]}/${m[3]}/${m[1]}` : ''; };
const plain = n => (Number(n) || 0) ? (Number(n) || 0).toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 }) : '';
/** The same details cut up the way some forms ask for them: first and last name, city and ZIP, area code. */
function more(x, c, d, dl, fin) {
  const biz = c.ctype === 'business', phone = String(c.phone || '').replace(/\D/g, '').replace(/^1(?=\d{10}$)/, ''), line2 = o => [o.city, [o.state, o.zip].filter(Boolean).join(' ')].filter(Boolean).join(', ');
  const iso = MONTH_DAY(d.date) ? d.date : x.blank ? '' : L.today(), allow = +d.trade_allowance || 0, owed = +d.trade_payoff || 0, trade = hasTrade(d), plain0 = n => trade ? plain(n) || '0.00' : '';
  const own = d.type === 'bhph', lender = d.type === 'finance';
  return {
    buyer_first: biz ? D.buyer(x) : c.first, buyer_middle: biz ? '' : c.middle, buyer_last: biz ? '' : c.last, buyer_mi: biz ? '' : (c.middle || '').slice(0, 1), buyer_first_only: biz ? '' : c.first, buyer_last_or_company: biz ? D.buyer(x) : c.last,
    buyer_city: c.city, buyer_state: c.state, buyer_zip: c.zip, buyer_city_line2: line2(c), buyer_gdn: c.gdn, buyer_ein: biz ? c.ein : '', buyer_area: phone.length === 10 ? phone.slice(0, 3) : '', buyer_phone7: phone.length === 10 ? phone.slice(3, 6) + '-' + phone.slice(6) : c.phone,
    buyer_dob: biz ? '' : MONTH_DAY(c.dob).replace(/\D/g, ''), buyer_dob_us: biz ? '' : MONTH_DAY(c.dob), buyer_name_address: [D.buyer(x), D.buyerAddress(x)].filter(Boolean).join(', '), out_state: String(c.state || '').toUpperCase() === 'TX' ? '' : c.state,
    id_type_name: biz || empty(c.dl_number) ? '' : { passport: 'Passport', military: 'US Military ID' }[c.id_type] || 'Driver license', id_state: biz ? '' : c.dl_state, id_expiry: biz ? '' : MONTH_DAY(c.dl_expiry), buyer_dl_only: biz ? '' : c.dl_number,
    dealer_city: dl.city, dealer_state: dl.state, dealer_zip: dl.zip, dealer_city_line2: line2(dl),
    seller_name: x.v.seller_name, acquired_date: MONTH_DAY(x.v.acquired), cost_plain: plain(x.v.cost), sale_price: plain(d.price), price_whole: +d.price > 0 ? Math.round(d.price).toLocaleString('en-US') : '', car: x.blank ? '' : D.car(x),
    // Who holds the lien: the dealership on its own contract, else the lender.
    lh_name: own ? D.name(x) : lender ? d.lender : '', lh_address: own ? D.address(x) : lender ? d.lender_address : '', lh_phone: own ? dl.phone : '', lh_email: own ? dl.email : '',
    trade_plate: d.trade_plate, trade_mmy: trade ? [d.trade_make, d.trade_model, +d.trade_year || ''].filter(Boolean).join(' / ') || D.trade(x) : '', equity_allow: plain0(allow), equity_owed: plain0(owed), equity_amount: plain0(r2(allow - owed)), amount_financed: fin && x.r ? plain(x.r.amountFinanced) : '',
    date_day: iso ? String(+iso.slice(8)) : '', date_month: iso ? new Date(iso + 'T12:00:00Z').toLocaleDateString('en-US', { month: 'long', timeZone: 'UTC' }) : '', date_yy: iso.slice(2, 4),
  };
}
function values(x) {
  const c = x.c, co = x.co || {}, pdl = x.p, d = x.d || {};
  const cityCounty = (o, county) => [[o.city, county || o.county].filter(Boolean).join(', '), [o.state, o.zip].filter(Boolean).join(' ')].filter(Boolean).join(', ');
  const fin = L.isFinanced(d.type);
  const price = +d.price || 0, trade = +d.trade_allowance || 0, taxable = Math.max(0, price - trade);
  const v = {
    vin: x.v.vin, year: D.year(x), make: x.v.make, model: x.v.model, body: x.v.body, color: x.v.color,
    miles_plain: +x.v.miles > 0 ? String(Math.round(x.v.miles)) : '',
    buyer_name: D.buyer(x), buyer_street: c.street, buyer_city_line: cityCounty(c), buyer_address: D.buyerAddress(x), buyer_county: c.county,
    buyer_phone: c.phone, buyer_email: c.email, id_number: c.ctype === 'business' ? c.ein || '' : c.dl_number, dl_state: c.ctype !== 'business' && (!c.id_type || c.id_type === 'dl') ? c.dl_state : '', passport_from: c.id_type === 'passport' ? c.dl_state : '',
    cobuyer_name: D.cobuyer(x), cobuyer_street: co.street, cobuyer_city_line: x.co ? cityCounty(co) : '', cobuyer_date: x.co ? MONTH_DAY(d.date) : '',
    dealer_name: D.name(x), dealer_street: pdl.street, dealer_city_line: cityCounty(pdl), dealer_address: D.address(x),
    dealer_city_state: [pdl.city, pdl.state].filter(Boolean).join(', '), dealer_license: pdl.license, dealer_phone: pdl.phone, dealer_email: pdl.email,
    complaints: pdl.complaints || [D.name(x), pdl.phone].filter(Boolean).join(', '),
    lienholder: !fin ? 'NONE' : d.type === 'bhph' ? [D.name(x), D.address(x)].filter(Boolean).join(', ') : [d.lender, d.lender_address].filter(Boolean).join(', '),
    lien_date: fin ? MONTH_DAY(d.date) : '',
    // A car this dealership took back on its own contract: the dealership is the lienholder.
    ...(x.v.repo_deal ? { repo_name: D.name(x), repo_phone: pdl.phone, repo_email: pdl.email, repo_address: D.address(x), repo_date: MONTH_DAY(x.v.acquired) } : {}),
    trade_vin: d.trade_vin, trade_year: d.trade_year ? String(d.trade_year) : '', trade_make: d.trade_make, trade_model: d.trade_model, trade_body: d.trade_body,
    trade_line: hasTrade(d) ? [d.trade_year || '', d.trade_make, d.trade_vin].filter(Boolean).join('   ') || d.trade_desc : '',
    price: d.type === 'wholesale' ? '' : plain(price), trade_allowance: trade ? plain(trade) : '', taxable: d.type === 'wholesale' ? '' : plain(taxable),
    tax_625: d.type === 'wholesale' || L.TAX_EXEMPT.includes(d.tax_status) ? '' : plain(Math.round(taxable * 6.25) / 100),
    tax_due: d.type === 'wholesale' || L.TAX_EXEMPT.includes(d.tax_status) || d.tax_status === 'deferred' ? '' : plain(Math.round(taxable * 6.25) / 100),
    tax_exempt_reason: d.tax_status === 'deferred' ? `Seller-financed sale. Permit ${pdl.sfPermit || '___________'}` : '',
    date: MONTH_DAY(d.date) || (x.blank ? '' : MONTH_DAY(L.today())),
    ...more(x, c, d, pdl, fin),
  };
  if (x.blank) for (const k of Object.keys(v)) if (!/^dealer_|^complaints/.test(k)) v[k] = '';
  return v;
}
function condition(c, x) {
  const d = x.d || {}, c0 = x.c || {};
  if (c === 'always') return true;
  if (x.blank) return false;
  if (c === 'individual') return c0.ctype !== 'business';
  if (c === 'business') return c0.ctype === 'business';
  if (c === 'dl') return c0.ctype !== 'business' && (!c0.id_type || c0.id_type === 'dl') && !empty(c0.dl_number);
  if (c === 'passport') return c0.ctype !== 'business' && c0.id_type === 'passport';
  if (c === 'military') return c0.ctype !== 'business' && c0.id_type === 'military';
  if (c === 'odo_exempt') return +x.v.year > 0 && !odometerNeeded(x.v.year, +(d.date || L.today()).slice(0, 4));
  if (c === 'tax_exempt') return d.tax_status === 'deferred';
  if (c === 'trade') return hasTrade(d);
  if (c === 'sale') return +d.price > 0 && d.type !== 'wholesale';
  if (c === 'financed') return L.isFinanced(d.type);
  if (c === 'equity_pos') return hasTrade(d) && (+d.trade_allowance || 0) >= (+d.trade_payoff || 0);
  if (c === 'equity_neg') return hasTrade(d) && (+d.trade_allowance || 0) < (+d.trade_payoff || 0);
  if (c === 'service_contracts') return !!x.p.serviceContracts || +d.service_contract > 0;
  return false;
}
// Everything filled in prints in one font and one size, never bold, on the official forms and on ours.
export const FILL = { font: 'Dealer Form', size: 10 };
/** How wide each letter of the font is, from space to ~, in thousandths of its size. */
const WIDE = [278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278, 556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556, 1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778, 667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556, 333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556, 556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584];
const textWidth = (s, size = FILL.size) => [...s].reduce((n, ch) => n + (WIDE[ch.codePointAt(0) - 32] ?? 667), 0) * size / 1000;
/** Fits a detail in its box: the same height as the rest, with the letters set closer when it's long. Only what still
 *  can't fit gets smaller, so nothing is cut off. The phone app does the same (OfficialForms.java). */
export function fitText(s, w) {
  const room = w - 3, full = textWidth(s);
  if (full <= room) return { size: FILL.size, squeeze: 1 };
  const k = room / full;
  return k >= 0.62 ? { size: FILL.size, squeeze: k } : { size: Math.max(4, FILL.size * k / 0.62), squeeze: 0.62 };
}
function overlay(f, text) {
  const [l, t, w, h] = f.r, s = String(text), at = (x, wide, body, css = '') => `<div class="pf-ov" style="left:${x.toFixed(1)}pt;top:${t}pt;width:${wide.toFixed(1)}pt;height:${h}pt;padding-bottom:${h < 14 ? 0.8 : Math.min(4, h * 0.14).toFixed(1)}pt${css}">${body}</div>`;
  if (f.c) return [...s.replace(/\s/g, '')].slice(0, f.c).map((ch, i) => at(l + w / f.c * i, w / f.c, esc(ch), ';justify-content:center;padding-left:0;padding-right:0')).join('');
  const { size, squeeze } = fitText(s, w);
  return at(l, w, squeeze === 1 ? esc(s) : `<span style="transform:scaleX(${squeeze.toFixed(3)})">${esc(s)}</span>`, size === FILL.size ? '' : `;font-size:${size.toFixed(1)}pt`);
}
function official(key, x, extra) {
  const o = OFFICIAL[key];
  if (!o) return '';
  const vals = { ...values(x), ...extra };
  const fill = t => t.replace(/\{(\w+)\}/g, (_, k) => vals[k] ?? '').replace(/^[\s,]+|[\s,]+$/g, '');
  const pages = extra?.only || (x.v.warranty === 'implied' && o.pages_implied ? o.pages_implied : o.pages);
  const sale = o.notes && saleCopy(x);
  return pages.map(pg => `<section class="pf-form pf-off"><img src="${esc(o.img[pg])}" alt="${esc(o.title)}">
    ${o.fields.filter(f => f.p === pg).map(f => { const t = fill(f.t); return t ? overlay(sale && f.ws ? { ...f, r: [f.r[0], f.r[1], f.ws, f.r[3]] } : f, t) : ''; }).join('')}
    ${sale ? o.notes.filter(n => n.p === pg).map(n => `<div class="pf-note" style="left:${n.x}pt;top:${n.y - n.s}pt;font-size:${n.s}pt">${esc(n.t)}</div>`).join('') : ''}
    ${o.checks.filter(c => c.p === pg && condition(c.c, x)).map(c => `<div class="pf-ov pf-x" style="left:${c.r[0]}pt;top:${c.r[1]}pt;width:${c.r[2]}pt;height:${c.r[3]}pt;font-size:${(c.r[3] * 0.9).toFixed(1)}pt">X</div>`).join('')}
  </section>`).join('');
}

const FILL_ROWS = 19; // sales on one page of Form 50-246
/** The county's inventory tax forms, filled in from the tax report: 50-246 for a month, 50-244 for a year. */
export function taxForm(dealer, kind, r) {
  const x = context({ deal: null, vehicle: {}, customer: {}, dealer }), by = r.byType, two = n => (Number(n) || 0).toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  const sums = { business_start: (dealer?.businessStart || '') > `${kind === 'vit' ? r.period.slice(0, 4) : r.taxYear}-01-01` ? MONTH_DAY(dealer.businessStart) : '' };
  for (const k of Object.keys(by)) { sums['u_' + k] = String(by[k].units); sums['a_' + k] = two(by[k].amount); }
  if (kind === 'vity') return official('tx_50244', x, { ...sums, vit_year: String(r.taxYear), vit_value: two(r.value) });
  const sheets = Math.max(1, Math.ceil(r.rows.length / FILL_ROWS)), pages = String(sheets + 2);
  const top = { ...sums, vit_month: new Date(r.period + '-15T12:00:00Z').toLocaleDateString('en-US', { month: 'long', timeZone: 'UTC' }), vit_year: r.period.slice(0, 4), vit_factor: r.factor ? r.factor.toFixed(8).replace(/0+$/, '') : '', page: '1', pages };
  return official('tx_50246', x, { ...top, only: [0] }) + Array.from({ length: sheets }, (_, n) => {
    const rows = r.rows.slice(n * FILL_ROWS, (n + 1) * FILL_ROWS), v = {};
    rows.forEach((w, i) => Object.assign(v, Object.fromEntries(Object.entries({ date: MONTH_DAY(w.date), year: w.year, make: w.make, vin: w.vin, buyer: w.buyer, type: w.type, price: two(w.price), tax: two(w.tax) }).map(([k, a]) => [`s${i + 1}_${k}`, String(a ?? '')]))));
    return official('tx_50246', x, { ...top, ...v, vit_page_total: two(rows.reduce((s, w) => s + Math.round((w.tax || 0) * 100), 0) / 100), only: [1] });
  }).join('') + official('tx_50246', x, { ...top, only: [2] });
}

// ---------- For the car window ----------

F.window_sticker = x => {
  const v = x.v, price = +v.special_price > 0 ? v.special_price : v.price;
  const specs = [['Miles', D.miles(x)], ['Engine', v.engine], ['Body', v.body], ['Color', [v.color, v.int_color].filter(Boolean).join(' / ')], ['VIN', v.vin], ['Stock #', v.stock]].filter(s => !empty(s[1]));
  return form(`<div class="pf-ws"><div class="pf-ws-d">${esc(D.name(x))}</div>
    <div class="pf-ws-car">${esc(D.year(x))} ${esc(v.make || '')}<br>${esc([v.model, v.trim].filter(Boolean).join(' '))}</div>
    ${+price > 0 ? `<div class="pf-ws-price">${esc(money(price).replace(/\.00$/, ''))}</div>` : ''}
    ${+v.special_price > 0 && +v.price > +v.special_price ? `<div class="pf-ws-was">Was ${esc(money(v.price).replace(/\.00$/, ''))}</div>` : ''}
    <table class="pf-ws-t">${specs.map(([k, val]) => `<tr><td>${esc(k)}</td><td>${esc(val)}</td></tr>`).join('')}</table>
    ${p(v.warranty === 'implied' ? 'Implied warranties only. See the Buyers Guide on this window.' : 'Sold as is, no dealer warranty. See the Buyers Guide on this window.', 11)}
    <div class="pf-ws-foot">${esc([x.p.phone, D.address(x)].filter(Boolean).join('   ·   '))}</div>
    <div class="pf-ws-small">Price does not include tax, title, license, registration or the documentary fee${+x.p.docFee > 0 ? ' of ' + esc(money(x.p.docFee)) : ''}.</div></div>`);
};
F.hang_tag = x => {
  const v = x.v, price = +v.special_price > 0 ? v.special_price : v.price;
  const tag = `<div class="pf-tag"><div class="pf-tag-hole"></div><div class="pf-tag-stock">#${esc(v.stock || '')}</div>
    <div class="pf-tag-car">${esc(D.year(x))} ${esc(v.make || '')}<br>${esc([v.model, v.trim].filter(Boolean).join(' '))}</div>
    <div class="pf-tag-miles">${D.miles(x) ? esc(D.miles(x)) + ' miles' : ''}</div>
    <div class="pf-tag-price">${+price > 0 ? esc(money(price).replace(/\.00$/, '')) : ''}</div><div class="pf-tag-d">${esc(D.name(x))}</div></div>`;
  return form(`<div class="pf-tags">${tag.repeat(4)}</div>`);
};

/** HTML for one form. */
export function build(key, x) {
  if (OWN.includes(key)) return (x.own?.[ownPaper(x.d, key)?.id] || []).map(src => `<section class="pf-form pf-own"><img src="${esc(src)}" alt="${esc(formName(key))}"></section>`).join('');
  if (isOfficial(key)) return official(key, x);
  if (key === 'buyers_guide') return F.buyers_guide_dd(x);
  if (NEEDS[key] === 'deal' && !x.d) return form(`<p class="pf-p">This form is made from a saved deal.</p>`);
  return F[key] ? F[key](x) : '';
}
/** HTML for several forms in order, with a checklist on top when there's more than one. */
export function buildMany(keys, x, title = 'Forms') {
  const items = keys.filter(k => FORMS[k] || OFFICIAL[k] || k === 'buyers_guide');
  return (items.length > 1 ? cover(x, title, items) : '') + items.filter((k, i) => { const p = ownPaper(x.d, k); return !p || items.findIndex(o => ownPaper(x.d, o)?.id === p.id) === i; }).map(k => build(k, x)).join(''); // one PDF that holds several papers prints once
}

/** A blank context: nothing filled in but the dealership. */
export function blankContext(dealer, type = '', brand = '') {
  const d = { deal_no: '', date: '', type, frequency: 'monthly', term: 1 };
  return context({ deal: d, vehicle: { warranty: 'as_is', brand }, customer: {}, dealer, blank: true });
}

// ---------- The deal jacket ----------
// A printed pack is kept on its deal as the details it was filled with, so it opens and prints again the same way even
// after the car, the buyer or the deal has changed. The signed paper is still the record.
export const JACKET_MAX = 20;
const JACKET_DEALER = ['name', 'street', 'city', 'county', 'state', 'zip', 'phone', 'email', 'license', 'complaints', 'serviceContracts', 'docFee', 'lateFee', 'lateDays', 'sfPermit'];
/** What the jacket keeps: never costs, notes or pictures, and job and income only with a credit application. */
export function jacketEntry(x, items, name, by, at = Date.now()) {
  const pick = (o, skip) => o ? Object.fromEntries(Object.entries(o).filter(([k, v]) => !empty(v) && !skip.includes(k))) : null;
  const own = ['id', 'rev', 'updated', 'updated_by', 'deleted', 'deleted_by', 'photos', 'notes', 'phone_updated', 'phone_key'];
  const cost = items.includes('recap') || items.includes('purchase_order') ? [] : L.COST_FIELDS, person = [...own, 'follow_up', 'follow_up_note', ...(items.includes('credit_app') ? [] : L.CREDIT_FIELDS)];
  const e = { name, items, at, by, ed: EDITION, deal: pick(x.d, [...own, 'jacket', 'back_gross']), vehicle: pick(x.v, [...own, ...cost, 'key_code']), customer: pick(x.c, person),
    dealer: Object.fromEntries(JACKET_DEALER.filter(k => !empty(x.p[k])).map(k => [k, x.p[k]])) };
  if (x.co) e.cobuyer = pick(x.co, person);
  if (x.pays?.length) e.pays = x.pays.map(y => pick(y, own));
  return JSON.parse(JSON.stringify(e));
}
/** The papers in a jacket, newest first. */
export const jacketOf = deal => Object.entries(deal?.jacket || {}).filter(([, e]) => e && Array.isArray(e.items) && e.deal).map(([id, e]) => ({ ...e, id })).sort((a, b) => (b.at || 0) - (a.at || 0));
export const jacketContext = e => context({ deal: e.deal, vehicle: e.vehicle || {}, customer: e.customer || {}, cobuyer: e.cobuyer || null, dealer: e.dealer || {}, payments: e.pays || [] });
const steady = o => Array.isArray(o) ? o.map(steady) : o && typeof o === 'object' ? Object.fromEntries(Object.keys(o).sort().map(k => [k, steady(o[k])])) : o;
/** Printing the same papers with the same details again doesn't put a second copy in. */
export const jacketSame = (a, b) => { const f = ({ id, at, by, ...r }) => JSON.stringify(steady(r)); return f(a) === f(b); };

// ---------- Print view ----------

const asset = f => new URL('../fonts/' + f, import.meta.url).href;
const CSS = `
@font-face{font-family:'Dealer Form';src:url(${asset('LiberationSans-Regular.ttf')});font-weight:400}
@font-face{font-family:'Dealer Form';src:url(${asset('LiberationSans-Bold.ttf')});font-weight:700}
.pf-view{position:fixed;inset:0;z-index:1000;background:#e5e7eb;overflow:auto;color:#000}
.pf-bar-top{position:sticky;top:0;display:flex;gap:8px;align-items:center;padding:10px 16px;background:#1B1E23;color:#fff;z-index:2}
.pf-bar-top b{flex:1;font-size:15px}
.pf-bar-top button{font:600 14px Archivo,system-ui;color:#1B1E23;background:#fff;padding:8px 14px;border-radius:8px;border:0;cursor:pointer}
.pf-bar-top .go{background:#FFC627;color:#1B1E23}
.pf-pages{padding:16px 0 40px}
.pf-form{background:#fff;width:8.5in;min-height:11in;margin:0 auto 16px;padding:.45in .5in;box-sizing:border-box;font:9.5pt/1.32 'Dealer Form',Arial,Helvetica,sans-serif;box-shadow:0 2px 10px rgba(0,0,0,.15);position:relative}
.pf-form p.pf-p{margin:3pt 0}
.pf-head{display:flex;justify-content:space-between;gap:20px;margin-bottom:8pt}
.pf-title{text-align:right;display:flex;flex-direction:column}.pf-title div{font-size:12pt;font-weight:700}
.pf-row{display:flex;margin-top:-1px}
.pf-cell{border:1px solid #000;margin-left:-1px;padding:1.5pt 4pt;min-width:0}
.pf-l{font-size:6.5pt;color:#333;text-transform:uppercase;letter-spacing:.02em}
.pf-v{min-height:13pt;overflow-wrap:anywhere}
.pf-bar{background:#000;color:#fff;font-weight:700;font-size:9pt;padding:2pt 5pt;margin:7pt 0 3pt}
.pf-check{display:flex;gap:6pt;margin:3pt 0;align-items:flex-start}
.pf-box{flex:none;width:10pt;height:10pt;border:1px solid #000;font-size:8pt;line-height:10pt;text-align:center;margin-top:1pt}
.pf-notice{border:1.5px solid #000;padding:4pt 6pt;margin:5pt 0;font-size:8.5pt}
.pf-sigs{display:flex;gap:24pt;margin-top:18pt}
.pf-sig{flex:1}.pf-line{border-bottom:1px solid #000;height:16pt}
.pf-sl{display:flex;justify-content:space-between;font-size:7.5pt;color:#333;margin-top:1pt}
.pf-money{display:flex;justify-content:space-between;border-bottom:1px dotted #999;padding:1.5pt 0}.pf-money.b{font-weight:700}
.pf-kv{display:flex;gap:10pt;padding:1.5pt 0;border-bottom:1px solid #eee}.pf-kv span:first-child{width:170px;color:#555;font-size:9pt;flex:none}
.pf-tila{display:flex;border:2px solid #000;margin:6pt 0}.pf-tila>div{flex:1;border-left:1px solid #000;padding:3pt}.pf-tila>div:first-child{border-left:0}
.pf-tila .b{border:2px solid #000}.pf-th{font-weight:700;font-size:8pt}.pf-ts{font-size:7pt;min-height:30pt}
.pf-table{width:100%;border-collapse:collapse;margin-top:8pt}.pf-table th{font-size:8.5pt}.pf-table th,.pf-table td{text-align:right;padding:1.5pt 4pt;border-bottom:1px solid #ddd}
.pf-table th:nth-child(-n+2),.pf-table td:nth-child(-n+2){text-align:left}.pf-table tr:nth-child(even) td{background:#f3f4f6}
.pf-tight{padding:.35in .5in .3in;line-height:1.22}.pf-tight .pf-bar{margin:4pt 0 2pt;padding:1.5pt 5pt}.pf-tight .pf-money{padding:.7pt 0}.pf-tight p.pf-p{margin:2pt 0;font-size:8.3pt!important}.pf-tight .pf-sigs{margin-top:6pt}.pf-tight .pf-v{min-height:12pt}
.pf-legal .pf-l,.pf-legal .pf-ts,.pf-legal .pf-sl,.pf-legal .pf-foot{font-size:8pt}.pf-legal .pf-th{font-size:8.5pt}
.pf-foot{position:absolute;left:.5in;right:.5in;bottom:.22in;font-size:7pt;color:#555;border-top:1px solid #ccc;padding-top:2pt}
.pf-bg{font-size:32pt;font-weight:800;margin-bottom:4pt}
.pf-big{font-size:17pt;font-weight:700;margin-bottom:6pt}
.pf-cols{display:flex;gap:20pt;margin:6pt 0}.pf-cols>div{flex:1}.pf-defect{margin-bottom:4pt;font-size:8.5pt}.pf-defect div{margin-left:8pt}
.pf-own{padding:0;height:11in;overflow:hidden;display:flex;align-items:center;justify-content:center}.pf-own img{max-width:100%;max-height:100%;display:block}
.pf-break{break-after:page;height:0}
/* Everything filled in: one font, one size, never bold (FILL). */
.pf-v,.pf-tv,.pf-head>div:first-child,.pf-title span,.pf-kv span:last-child,.pf-money span:last-child,.pf-table td{font:400 10pt/1.2 'Dealer Form',Arial,Helvetica,sans-serif}
.pf-form.pf-off{padding:0;height:11in;overflow:hidden}
.pf-note{position:absolute;white-space:nowrap;line-height:1.1;color:#000}
.pf-snug .pf-sigs{margin-top:11pt}.pf-snug .pf-bar{margin:5pt 0 2pt}
.pf-packed{padding:.36in .5in .3in}.pf-packed .pf-rows{columns:2;column-gap:14pt;line-height:1.2}.pf-packed .pf-money{padding:.7pt 0;break-inside:avoid;gap:8pt}.pf-packed .pf-l{line-height:1.12}.pf-packed .pf-bar{margin:3pt 0 2pt;padding:1.5pt 5pt}.pf-packed .pf-sigs{margin-top:7pt}.pf-packed p.pf-p{margin:2pt 0;line-height:1.25}
.pf-terms p.pf-p{margin:0 0 6.5pt}.pf-terms .pf-notice{margin:2pt 0 8pt}
.pf-cont{display:flex;justify-content:space-between;gap:12pt;border-bottom:1px solid #000;padding-bottom:3pt;font-size:10pt}
.pf-init{display:flex;gap:10pt;align-items:flex-end;padding:3pt 0;font-size:10pt;break-inside:avoid}.pf-init>div{flex:1}
.pf-init span{flex:none;width:58pt;border-top:1px solid #000;font-size:7.5pt;color:#333;margin-top:15pt}
.pf-inits{position:absolute;left:.5in;right:.5in;bottom:.36in}.pf-inits .pf-init>div{text-align:right;font-size:8.5pt}
.pf-ack{font-size:7pt}.pf-ackline{display:flex;justify-content:space-between;font-size:6.5pt;color:#333;border-top:1px solid #000;margin-top:15pt}.pf-ackline span:last-child{width:30%}
.pf-off img{position:absolute;left:0;top:0;width:8.5in;height:11in}
.pf-ov{position:absolute;display:flex;align-items:flex-end;padding:0 2pt 1.5pt;box-sizing:border-box;white-space:nowrap;overflow:hidden;font:400 10pt/1 'Dealer Form',Arial,Helvetica,sans-serif;color:#000}
.pf-ov span{transform-origin:0 100%;flex:none}
.pf-ov.pf-x{align-items:center;justify-content:center;padding:0;font-weight:700}
.pf-ws{text-align:center;padding-top:.3in}.pf-ws-d{font-size:16pt;font-weight:700;letter-spacing:.02em}
.pf-ws-car{font-size:34pt;font-weight:800;line-height:1.1;margin:.35in 0 .25in}.pf-ws-price{font-size:64pt;font-weight:800;line-height:1}
.pf-ws-was{font-size:16pt;text-decoration:line-through;color:#555;margin-top:6pt}
.pf-ws-t{margin:.4in auto .25in;font-size:15pt;border-collapse:collapse;min-width:60%}.pf-ws-t td{padding:5pt 10pt;border-bottom:1px solid #bbb;text-align:left}.pf-ws-t td:first-child{color:#555;width:30%}
.pf-ws-foot{font-size:13pt;font-weight:600;margin-top:.4in}.pf-ws-small{font-size:8.5pt;color:#444;margin-top:.25in}
.pf-tags{display:grid;grid-template-columns:1fr 1fr;gap:.25in;height:100%}
.pf-tag{border:1.5px dashed #888;border-radius:10pt;padding:.55in .2in .2in;text-align:center;position:relative;height:4.7in;box-sizing:border-box}
.pf-tag-hole{position:absolute;top:.15in;left:50%;width:.55in;height:.28in;margin-left:-.275in;border:1.5px solid #888;border-radius:20pt}
.pf-tag-stock{font-size:30pt;font-weight:800}.pf-tag-car{font-size:16pt;font-weight:700;margin:.15in 0}.pf-tag-miles{font-size:13pt}
.pf-tag-price{font-size:30pt;font-weight:800;margin-top:.2in}.pf-tag-d{font-size:9pt;color:#555;margin-top:.2in}
.pf-sign{text-align:center;padding-top:.6in}.pf-sign-h{font-size:30pt;font-weight:800;margin-bottom:.4in}
.pf-sign-w{font-size:28pt;font-weight:700;line-height:1.25;margin-bottom:.5in}.pf-sign-c{font-size:15pt;margin-bottom:.4in}
@media screen and (max-width:900px){.pf-form{transform-origin:top left;margin-left:8px}}
@media print{
  @page{size:letter;margin:0}
  html,body{background:#fff!important}
  body>*:not(.pf-view){display:none!important}
  .pf-view{position:static;background:#fff;overflow:visible}
  .pf-bar-top{display:none}.pf-pages{padding:0}
  .pf-form{box-shadow:none;margin:0;break-after:page;zoom:1!important;-webkit-box-decoration-break:clone;box-decoration-break:clone}
  .pf-notice,.pf-sigs,.pf-row,.pf-tila,.pf-keep{break-inside:avoid}.pf-bar{break-after:avoid}
  .pf-form:last-child{break-after:auto}
}`;

/** Shows the forms over the page, with Print and Close. */
export function show(title, html) {
  if (!document.getElementById('pf-css')) {
    const s = document.createElement('style');
    s.id = 'pf-css'; s.textContent = CSS; document.head.append(s);
  }
  document.querySelector('.pf-view')?.remove();
  const v = document.createElement('div');
  v.className = 'pf-view';
  v.innerHTML = `<div class="pf-bar-top"><b>${esc(title)}</b><button class="go" id="pf-print">Print or save as PDF</button><button id="pf-close">Close</button></div>
    <div class="pf-pages">${html}</div>`;
  document.body.append(v);
  const prevTitle = document.title;
  v.querySelector('#pf-print').onclick = () => { document.title = title; window.print(); document.title = prevTitle; };
  v.querySelector('#pf-close').onclick = () => v.remove();
  const fit = () => {
    const w = v.clientWidth - 16, pageW = 816;
    v.querySelectorAll('.pf-form').forEach(f => { f.style.zoom = w < pageW ? String(w / pageW) : ''; });
  };
  fit();
  window.addEventListener('resize', fit, { once: true });
  return v;
}
