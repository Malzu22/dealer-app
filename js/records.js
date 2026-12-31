// Pure rules for saving records: what changed, who else changed it, what a deal does to its car,
// duplicates, and bringing in a phone backup. No database or page code here, so node can test it.
import * as L from './logic.js';

const isNum = k => L.NUMBER_FIELDS.has(k);
/** One form of a value for comparing: blank, missing and 0 (for numbers) are the same thing. */
export function norm(k, v) {
  if (isNum(k)) return Number(v) || 0;
  if (v === undefined || v === null) return '';
  return typeof v === 'object' ? JSON.stringify(v) : String(v).trim();
}
/** Only the fields that differ from the record as it was opened. A new record keeps everything. */
export function changedFields(base, data) {
  if (!base) return { ...data };
  return Object.fromEntries(Object.entries(data).filter(([k, v]) => norm(k, v) !== norm(k, base[k])));
}
/** Fields someone else changed since the record was opened, that this save would overwrite. */
export function conflicts(base, current, changes) {
  if (!base || !current) return [];
  return Object.keys(changes).filter(k => norm(k, current[k]) !== norm(k, base[k]) && norm(k, current[k]) !== norm(k, changes[k]))
    .map(k => ({ field: k, was: base[k], theirs: current[k], mine: changes[k] }));
}

// ---------- duplicates ----------
const same = (a, b) => String(a || '').trim().toUpperCase() === String(b || '').trim().toUpperCase() && String(a || '').trim() !== '';
export function vehicleWarnings(data, id, vehicles) {
  const out = [];
  for (const v of L.live(vehicles)) {
    if (v.id === id) continue;
    if (same(v.vin, data.vin)) out.push(`VIN ${data.vin} is already on ${v.status === 'sold' ? 'a car you sold' : 'a car in inventory'}: ${v.stock ? '#' + v.stock + ' ' : ''}${L.vehicleName(v)}.`);
    if (same(v.stock, data.stock) && v.status !== 'sold') out.push(`Stock number ${data.stock} is already used by ${L.vehicleName(v)}.`);
  }
  return out;
}
export const HOLDS = ['pending', 'needs_financing', 'in_transit'];
const active = d => L.isLive(d) && d.stage !== 'cancelled';
export function dealWarnings(data, id, deals) {
  const out = [];
  if (data.stage === 'cancelled') return out;
  for (const d of L.live(deals)) {
    if (d.id === id) continue;
    if (same(d.deal_no, data.deal_no)) out.push(`Deal number ${data.deal_no} is already used.`);
    if (d.vehicle_id && d.vehicle_id === data.vehicle_id && active(d)) out.push(`This car is already on deal ${d.deal_no ? '#' + d.deal_no : ''} (${L.STAGE[d.stage] || d.stage}).`.replace('  ', ' '));
  }
  return [...new Set(out)];
}
/** Things on a deal that are probably typing mistakes. */
export function dealSanity(d, firstPayment = '', now = L.today()) {
  const out = [], days = Math.round((Date.parse(d.date) - Date.parse(now)) / 864e5);
  if (!d.date) out.push('The deal has no date.');
  else if (days < -730) out.push(`The deal date is ${d.date}, more than two years ago.`);
  else if (days > 31) out.push(`The deal date is ${d.date}, more than a month ahead.`);
  if (d.stage !== 'pending' && !(d.price > 0)) out.push('The selling price is blank.');
  if (d.trade_vin && L.vinProblem(d.trade_vin)) out.push('Trade-in: ' + L.vinProblem(d.trade_vin));
  if (d.type === 'bhph' && firstPayment) out.push(firstPayment);
  if (d.type === 'finance' && ['in_transit', 'sold'].includes(d.stage) && !d.lender) out.push("No lender is entered. The title and the buyer's papers need its name.");
  const back = L.desk(d).owedToBuyer;
  if (back > 0) out.push(`The down payment and trade-in are ${back.toLocaleString('en-US', { style: 'currency', currency: 'USD' })} more than the total price, so you'd owe the buyer that money.`);
  if (L.isFinanced(d.type) && !(L.desk(d).amountFinanced > 0)) out.push("Nothing is left to finance. Change the type to Cash.");
  return out;
}
export function customerWarnings(c, now = L.today()) {
  const out = [], digits = String(c.phone || '').replace(/\D/g, '');
  if (digits && ![10, 11].includes(digits.length)) out.push(`The cell phone has ${digits.length} digits.`);
  const age = c.dob ? (Date.parse(now) - Date.parse(c.dob)) / (365.25 * 864e5) : 40;
  if (age < 18 || age > 110) out.push(`The date of birth makes this customer ${Math.floor(age)} years old.`);
  return out;
}
/** Live, not-dead deals that use a car or a customer. */
export const dealsUsing = (deals, col, id) => L.live(deals).filter(d => d.stage !== 'cancelled'
  && (col === 'vehicles' ? d.vehicle_id === id : d.customer_id === id || d.cobuyer_id === id));

// ---------- what a deal does to its car and buyer ----------
/**
 * before/after: the deal as it was and as it is now (null when new, deleted deals count as gone).
 * Returns [{ col, id, changes }] so the car and the buyer always match the deals on them.
 */
export function dealEffects(before, after, { vehicles = [], customers = [], deals = [] }) {
  const out = [];
  const b = before && active(before) ? before : null, a = after && active(after) ? after : null;
  const selfId = after?.id || before?.id;
  const others = L.live(deals).filter(d => d.id !== selfId && active(d));
  for (const id of new Set([b?.vehicle_id, a?.vehicle_id].filter(Boolean))) {
    const car = vehicles.find(v => v.id === id);
    if (!car) continue;
    const on = [...others.filter(d => d.vehicle_id === id), ...(a?.vehicle_id === id ? [a] : [])];
    const sold = on.find(d => d.stage === 'sold');
    const held = b?.vehicle_id === id;
    let changes = null;
    if (sold) {
      if (car.status !== 'sold') changes = { status: 'sold', sold_date: sold.date || L.today() };
      else if (sold === a && b?.stage === 'sold' && b.date !== a.date && car.sold_date === b.date) changes = { sold_date: a.date || L.today() };
    } else if (on.length) {
      if (car.status === 'available') changes = { status: 'pending' };
      else if (car.status === 'sold' && held && b.stage === 'sold') changes = { status: 'pending', sold_date: '' };
    } else if (held && (car.status === 'pending' || (car.status === 'sold' && b.stage === 'sold'))) changes = { status: 'available', sold_date: '' };
    if (changes) out.push({ col: 'vehicles', id, changes });
  }
  for (const id of new Set([b?.customer_id, a?.customer_id].filter(Boolean))) {
    const c = customers.find(x => x.id === id);
    if (!c) continue;
    const on = [...others.filter(d => d.customer_id === id), ...(a?.customer_id === id ? [a] : [])];
    if (on.some(d => d.stage === 'sold')) { if (c.status !== 'sold') out.push({ col: 'customers', id, changes: { status: 'sold' } }); }
    else if (c.status === 'sold' && b?.customer_id === id && b.stage === 'sold') out.push({ col: 'customers', id, changes: { status: on.length ? 'active' : 'lead' } });
    else if (c.status === 'lead' && on.length) out.push({ col: 'customers', id, changes: { status: 'active' } });
  }
  return out;
}

// ---------- phone backup import ----------
function hash(s) { // FNV-1a, only to make short repeatable ids
  let h = 0x811c9dc5;
  for (const ch of String(s)) { h ^= ch.codePointAt(0); h = Math.imul(h, 0x01000193) >>> 0; }
  return h.toString(36);
}
const vinOf = v => { const s = String(v?.vin || '').toUpperCase(); return s.length === 17 ? s : ''; };
const text = (...a) => a.map(x => String(x ?? '').trim().toLowerCase()).join('|');
const carKey = v => vinOf(v) || text(v.stock, v.year || '', v.make, v.model);
const custKey = c => text(c.first, c.last, String(c.phone || '').replace(/\D/g, '').slice(-10));
/** Works out what a phone backup would write, without touching newer website records or another phone's. */
export function planImport(json, current) {
  if (!json || json.app !== 'Dealer Desk' || !Array.isArray(json.vehicles)) throw new Error('This isn\'t a Dealer Desk phone backup.');
  const pre = 'phone-' + (json.device ? String(json.device).replace(/[^\w-]/g, '').slice(0, 24) + '-' : '');
  const writes = [], skipped = { newer: 0, same: 0, deleted: 0 }, added = { vehicles: 0, customers: 0, deals: 0, notes: 0, payments: 0, expenses: 0, taxperiods: 0 };
  const map = { v: {}, c: {}, d: {} };
  const photos = [];
  const take = (col, letter, rows, fields, keyOf, matchLoose) => {
    const have = current[col] || [], byId = new Map(have.map(r => [r.id, r])), used = new Set();
    for (const row of rows || []) {
      if (!row || row.id === undefined) continue;
      const data = L.clean(fields, row);
      if (col === 'deals') { data.customer_id = map.c[row.customer_id] || ''; data.vehicle_id = map.v[row.vehicle_id] || ''; }
      const key = keyOf(data);
      const plain = `${pre}${letter}-${row.id}`, alt = `${plain}-${hash(key)}`;
      let rec = byId.get(plain);
      if (rec && keyOf(rec) !== key && !(rec.phone_key && rec.phone_key === key)) rec = null; // another phone's record has this number
      rec = rec || byId.get(alt) || matchLoose(data, have, key) || null;
      if (rec && used.has(rec.id)) rec = null;
      const id = rec ? rec.id : byId.has(plain) || used.has(plain) ? alt : plain;
      used.add(id);
      if (letter === 'v') map.v[row.id] = id;
      if (letter === 'c') map.c[row.id] = id;
      if (letter === 'd') map.d[row.id] = id;
      const stamp = Number(row.updated) || 0;
      if (rec) {
        if (rec.deleted) { skipped.deleted++; continue; }
        if (rec.phone_updated && stamp && stamp <= rec.phone_updated) { skipped.same++; continue; }
        const touched = rec.updated_by !== 'Phone import';
        if (touched && (!stamp || (rec.updated || 0) >= stamp)) { skipped.newer++; continue; }
        // A blank on the phone never erases something filled in on the website.
        for (const k of Object.keys(data)) if (norm(k, data[k]) === norm(k, '') && norm(k, rec[k]) !== norm(k, '')) delete data[k];
        const diff = changedFields(rec, data);
        if (!Object.keys(diff).length) { skipped.same++; continue; }
        writes.push([col, id, { ...diff, phone_updated: stamp, phone_key: key }]);
      } else {
        added[col]++;
        writes.push([col, id, { ...data, phone_updated: stamp, phone_key: key }]);
        if (col === 'vehicles' && row.photos) photos.push([id, String(row.photos).split(',').map(s => s.trim()).filter(Boolean)]);
      }
    }
  };
  take('vehicles', 'v', json.vehicles, L.VEHICLE_FIELDS, carKey, (d, have) => vinOf(d) ? have.find(r => vinOf(r) === vinOf(d) && L.isLive(r)) : null);
  take('customers', 'c', json.customers, L.CUSTOMER_FIELDS, custKey, (d, have, key) => key.replace(/\|/g, '') ? have.find(r => custKey(r) === key && L.isLive(r)) : null);
  take('deals', 'd', json.deals, L.DEAL_FIELDS, d => text(d.deal_no, d.vehicle_id), (d, have) => d.vehicle_id ? have.find(r => r.vehicle_id === d.vehicle_id && String(r.deal_no) === String(d.deal_no) && L.isLive(r)) : null);
  const haveNotes = new Set((current.notes || []).map(n => text(n.customer_id, n.date, n.text)));
  for (const n of json.notes || []) {
    const data = { customer_id: map.c[n.customer_id] || '', date: n.date || '', text: n.text || '', by: 'Phone app' };
    const key = text(data.customer_id, data.date, data.text);
    if (!data.customer_id || haveNotes.has(key)) { skipped.same++; continue; }
    haveNotes.add(key); added.notes++;
    writes.push(['notes', 'phone-n-' + hash(key) + '-' + hash(key + '#'), data]);
  }
  // Money only ever adds: a payment or expense already here, voided ones too, is left as it is.
  const money = (col, letter, keyOf, extra) => {
    const left = new Map();
    for (const r of current[col] || []) left.set(keyOf(r), (left.get(keyOf(r)) || 0) + 1);
    const ids = new Set((current[col] || []).map(r => r.id)), count = {};
    for (const row of json[col] || []) {
      const more = extra(row);
      if (!more) { skipped.same++; continue; }
      const { id, updated, ...rest } = row, data = { ...rest, ...more, amount: Number(row.amount) || 0 };
      const key = keyOf(data);
      count[key] = (count[key] || 0) + 1;
      const to = `${pre}${letter}-${row.id}-${hash(key)}`;
      if (ids.has(to) || count[key] <= (left.get(key) || 0)) { skipped.same++; continue; }
      added[col]++;
      writes.push([col, to, data]);
    }
  };
  const cents = r => Math.round((Number(r.amount) || 0) * 100);
  money('payments', 'p', r => text(r.deal_id, r.date, cents(r), r.kind, r.method), row => map.d[row.deal_id] ? { deal_id: map.d[row.deal_id], customer_id: map.c[row.customer_id] || '' } : null);
  money('expenses', 'e', r => text(r.date, cents(r), r.category, r.vendor), () => ({}));
  // A period closed here stays as it was closed here.
  const periods = new Set((current.taxperiods || []).map(p => p.id));
  for (const { id, updated, period, ...p } of json.taxperiods || []) {
    if (!/^[\w-]{3,40}$/.test(period || '') || periods.has(period)) { skipped.same++; continue; }
    added.taxperiods++;
    writes.push(['taxperiods', period, p]);
  }
  return { writes, skipped, added, photos };
}
export function importSummary(p) {
  const n = (k, one, many) => `${k} ${k === 1 ? one : many}`;
  const changed = p.writes.length - Object.values(p.added).reduce((a, b) => a + b, 0);
  return `Added ${n(p.added.vehicles, 'car', 'cars')}, ${n(p.added.customers, 'customer', 'customers')}, ${n(p.added.deals, 'deal', 'deals')} and ${n(p.added.notes, 'note', 'notes')}`
    + (p.added.payments || p.added.expenses ? `, with ${n(p.added.payments, 'payment', 'payments')} and ${n(p.added.expenses, 'expense', 'expenses')}` : '')
    + `${changed ? `; updated ${changed}` : ''}${p.skipped.newer ? `; kept ${p.skipped.newer} that ${p.skipped.newer === 1 ? 'is' : 'are'} newer here` : ''}${p.skipped.deleted ? `; left out ${p.skipped.deleted} you deleted here` : ''}.`;
}

// ---------- backup files ----------
/** The PDFs a deal points to, in its spots or in its jacket. */
export const dealPapers = d => new Set([d, ...Object.values(d?.jacket || {}).map(e => e?.deal)].flatMap(o => Object.values(o?.papers || {})).map(p => p?.id).filter(Boolean));
export const BACKUP_COLS = ['vehicles', 'customers', 'deals', 'notes', 'payments', 'expenses', 'taxperiods'];
const SETTINGS_SKIP = new Set(['id', 'ownerUid', 'created', 'slug', 'siteEnabled', 'lastBackup', 'rev']);
export function settingsOf(dealer) { return Object.fromEntries(Object.entries(dealer || {}).filter(([k]) => !SETTINGS_SKIP.has(k))); }
export function strip(rec) { const { rev, id, ...r } = rec; return r; }
/** Each write is [collection, id, data, merge]. mode 'missing' only adds what's gone: records, deleted records, and
 *  details a record no longer has at all (a late save on an erased record can leave one with only a status). A detail someone emptied stays empty. 'all' puts every record back as it was in the file. */
export function planRestore(backup, current, mode = 'missing') {
  if (!backup || backup.app !== 'Dealer Desk' || backup.kind !== 'website' || !backup.records) throw new Error('This isn\'t a Dealer Desk website backup.');
  const writes = [], count = { added: 0, restored: 0, filled: 0, replaced: 0, kept: 0, same: 0 };
  for (const col of BACKUP_COLS) {
    const have = new Map((current[col] || []).map(r => [r.id, r]));
    for (const [id, data] of Object.entries(backup.records[col] || {})) {
      const now = have.get(id);
      const { updated, updated_by, ...body } = data;
      if (!now) { writes.push([col, id, body, false]); count.added++; continue; }
      const differs = [...new Set([...Object.keys(body), ...Object.keys(strip(now))])]
        .some(k => !['updated', 'updated_by', 'deleted', 'deleted_by'].includes(k) && norm(k, body[k]) !== norm(k, now[k]));
      const gone = Object.fromEntries(Object.entries(body).filter(([k, v]) => !['deleted', 'deleted_by'].includes(k) && now[k] === undefined && norm(k, v) !== norm(k, undefined)));
      if (now.deleted && !data.deleted) { writes.push([col, id, mode === 'all' ? { ...body, deleted: 0 } : { ...gone, deleted: 0 }, mode !== 'all']); count.restored++; }
      else if (!differs) count.same++;
      else if (mode === 'all') { writes.push([col, id, { ...body, deleted: data.deleted || 0 }, false]); count.replaced++; }
      else if (Object.keys(gone).length) { writes.push([col, id, gone, true]); count.filled++; }
      else count.kept++;
    }
  }
  return { writes, count };
}
export const backupDue = (dealer, hasData, now = Date.now()) => hasData && now - (dealer?.lastBackup || dealer?.created || now) > 7 * 864e5;
