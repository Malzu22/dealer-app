// Dealer Desk assistant connector (MCP).
// Each assistant (Claude, ChatGPT, ...) gets its own secret connector address from the
// dealership's Assistants page: https://<site>/mcp/<key>. The key decides which dealership
// it works for. Assistants can read everything and make everyday changes; money, titles,
// marking a car sold and every deal change are sent to the dealership's Approvals page.
import { onRequest } from 'firebase-functions/v2/https';
import { initializeApp } from 'firebase-admin/app';
import { getFirestore, FieldValue } from 'firebase-admin/firestore';
import { McpServer } from '@modelcontextprotocol/sdk/server/mcp.js';
import { StreamableHTTPServerTransport } from '@modelcontextprotocol/sdk/server/streamableHttp.js';
import { createHash } from 'node:crypto';
import { z } from 'zod';
import * as L from './logic.js';

let _db = null;
const getDb = () => _db ??= (initializeApp(), getFirestore());
export const _setDb = x => { _db = x; };

export const hashKey = key => createHash('sha256').update(String(key)).digest('hex');

async function whoIs(key) {
  if (!key || key.length < 20) return null;
  const snap = await getDb().doc('assistantKeys/' + hashKey(key)).get();
  if (!snap.exists) return null;
  const a = snap.data();
  if (!a.enabled) return null;
  const dealer = await getDb().doc('dealers/' + a.dealerId).get();
  if (!dealer.exists || dealer.data().addons?.assistants === false) return null;
  return { ...a, keyHash: snap.id, dealer: { id: dealer.id, ...dealer.data() } };
}

const text = obj => ({ content: [{ type: 'text', text: typeof obj === 'string' ? obj : JSON.stringify(obj, null, 1) }] });
const fail = msg => ({ content: [{ type: 'text', text: msg }], isError: true });

const COLS = { vehicles: L.VEHICLE_FIELDS, customers: L.CUSTOMER_FIELDS.filter(k => !L.CREDIT_FIELDS.includes(k)), deals: L.DEAL_FIELDS };

export function buildServer(who) {
  const base = getDb().doc('dealers/' + who.dealer.id);
  const col = name => base.collection(name);
  const by = { assistant: who.name, assistantId: who.keyHash };

  const log = (tool, detail) => col('activity').add({ at: Date.now(), who: who.name, kind: 'assistant', tool, detail: String(detail || '').slice(0, 500) })
    .catch(() => {});
  // Deleted records stay in the database so the dealership can bring them back; assistants never see them.
  // Nor do they see a customer's job, income or references.
  const rows = s => s.docs.map(d => { const { rev, ...x } = d.data(); for (const k of L.CREDIT_FIELDS) delete x[k]; return { id: d.id, ...x }; });
  const all = async name => L.live(rows(await col(name).get()));
  const one = async (name, id) => {
    const s = await col(name).doc(String(id)).get();
    const [x] = s.exists ? rows({ docs: [s] }) : [];
    return L.isLive(x) ? x : null;
  };
  // Every write carries the server's own time, which the phone app uses to find what changed.
  const stamp = data => ({ ...data, updated: Date.now(), updated_by: who.name, rev: FieldValue.serverTimestamp() });

  const server = new McpServer({ name: 'dealer-desk', version: '1.0.0' }, {
    instructions: `You are connected to Dealer Desk for ${who.dealer.name}. You are "${who.name}". ` +
      'Read anything. Customers, notes and non-money car details save right away. Prices, costs, recon, lot pack, title status, ' +
      'marking cars sold and any deal change go to the owner as an approval request; tell the user it is waiting for their OK.',
  });

  const tool = (name, description, shape, fn) => server.registerTool(name, { description, inputSchema: shape }, async args => {
    try {
      const r = await fn(args || {});
      log(name, JSON.stringify(args || {}));
      return r;
    } catch (e) {
      return fail('Error: ' + (e.message || e));
    }
  });

  tool('dashboard', 'Dealership dashboard: pending deals, contracts in transit, sales and gross this month, inventory, cars needing attention, missing titles, leads and follow-ups due.', {}, async () => {
    const [vehicles, customers, deals] = await Promise.all([all('vehicles'), all('customers'), all('deals')]);
    return text({ dealership: who.dealer.name, ...L.summary({ vehicles, customers, deals }, who.dealer.attentionDays || 60) });
  });

  tool('search_inventory', 'List or search cars. Filter by text (stock, VIN, year, make, model, color) and status (available, pending, sold).', {
    query: z.string().optional(), status: z.enum(['available', 'pending', 'sold']).optional(), needs_attention: z.boolean().optional(),
  }, async ({ query, status, needs_attention }) => {
    const days = who.dealer.attentionDays || 60;
    const q = (query || '').toLowerCase();
    const rows = (await all('vehicles')).filter(v => (!status || v.status === status)
      && (!q || [v.stock, v.vin, v.year, v.make, v.model, v.trim, v.color].join(' ').toLowerCase().includes(q))
      && (!needs_attention || L.attentionReason(v, days)))
      .map(v => ({ id: v.id, stock: v.stock, vin: v.vin, car: L.vehicleName(v), color: v.color, miles: v.miles, price: v.price,
        cost: v.cost, recon: v.recon, status: v.status, title: v.title, days_in_stock: L.daysInStock(v), attention: L.attentionReason(v, days) }));
    return text({ count: rows.length, cars: rows.slice(0, 200) });
  });

  tool('get_vehicle', 'Everything about one car, with its deals.', { id: z.string() }, async ({ id }) => {
    const v = await one('vehicles', id);
    if (!v) return fail('No car with that id.');
    const deals = L.live(rows(await col('deals').where('vehicle_id', '==', id).get()));
    const { photos, ...car } = v; // photos are pictures saved in the database; just count them
    return text({ ...car, photo_count: Array.isArray(photos) ? photos.length : 0, days_in_stock: L.daysInStock(v), deals });
  });

  tool('search_customers', 'List or search customers and leads by name, phone or email; filter by status (lead, active, sold, lost) or follow-ups due.', {
    query: z.string().optional(), status: z.enum(['lead', 'active', 'sold', 'lost']).optional(), follow_up_due: z.boolean().optional(),
  }, async ({ query, status, follow_up_due }) => {
    const q = (query || '').toLowerCase().replace(/[^a-z0-9@. ]/g, '');
    const t = L.today();
    const rows = (await all('customers')).filter(c => (!status || c.status === status)
      && (!q || [c.first, c.last, c.phone, c.email].join(' ').toLowerCase().replace(/[^a-z0-9@. ]/g, '').includes(q))
      && (!follow_up_due || (c.follow_up && c.follow_up <= t && !['sold', 'lost'].includes(c.status))))
      .map(c => ({ id: c.id, name: L.customerName(c), phone: c.phone, email: c.email, status: c.status, follow_up: c.follow_up, follow_up_note: c.follow_up_note }));
    return text({ count: rows.length, customers: rows.slice(0, 200) });
  });

  tool('get_customer', 'Everything about one customer: details, notes and deals.', { id: z.string() }, async ({ id }) => {
    const c = await one('customers', id);
    if (!c) return fail('No customer with that id.');
    const [notes, deals] = await Promise.all([
      col('notes').where('customer_id', '==', id).get(), col('deals').where('customer_id', '==', id).get()]);
    return text({ ...c, notes: L.live(rows(notes)), deals: L.live(rows(deals)) });
  });

  tool('list_deals', 'List deals, optionally by stage (pending, needs_financing, in_transit, sold, cancelled).', {
    stage: z.enum(['pending', 'needs_financing', 'in_transit', 'sold', 'cancelled']).optional(),
  }, async ({ stage }) => {
    const [deals, vehicles, customers] = await Promise.all([all('deals'), all('vehicles'), all('customers')]);
    const v = Object.fromEntries(vehicles.map(x => [x.id, x]));
    const c = Object.fromEntries(customers.map(x => [x.id, x]));
    return text(deals.filter(d => !stage || d.stage === stage).map(d => ({
      id: d.id, deal_no: d.deal_no, date: d.date, stage: d.stage, type: d.type, customer: c[d.customer_id] ? L.customerName(c[d.customer_id]) : '',
      car: v[d.vehicle_id] ? L.vehicleName(v[d.vehicle_id]) : '', price: d.price, payment: d.payment, term: d.term, frequency: d.frequency,
    })));
  });

  tool('get_deal', 'Everything about one deal with its numbers worked out.', { id: z.string() }, async ({ id }) => {
    const d = await one('deals', id);
    return d ? text({ ...d, numbers: L.desk(d) }) : fail('No deal with that id.');
  });

  tool('calculate_payment', 'Work a deal: sales tax, amount financed, payment and term. Nothing is saved.', {
    price: z.number(), type: z.enum(['cash', 'bhph', 'finance']).optional(), doc_fee: z.number().optional(), tax_rate: z.number().optional(),
    title_fees: z.number().optional(), service_contract: z.number().optional(), gap: z.number().optional(), other_fees: z.number().optional(),
    trade_allowance: z.number().optional(), trade_payoff: z.number().optional(), cash_down: z.number().optional(), apr: z.number().optional(),
    term: z.number().optional(), target_payment: z.number().optional(), frequency: z.enum(['monthly', 'semimonthly', 'biweekly', 'weekly']).optional(),
  }, async a => text(L.desk({ type: 'bhph', term: 36, ...a })));

  tool('decode_vin', 'Decode a VIN with the free NHTSA database (year, make, model, trim, body, engine).', { vin: z.string() }, async ({ vin }) => {
    const v = vin.toUpperCase().replace(/[^A-Z0-9]/g, '');
    const problem = L.vinProblem(v);
    const r = await L.decodeVin(v);
    return text({ ...r, warning: problem });
  });

  const changeSchema = { id: z.string().optional().describe('Leave out to add a new one'), changes: z.record(z.any()).describe('Field names and new values'), reason: z.string().optional() };

  async function save(collection, { id, changes, reason }) {
    const fields = COLS[collection];
    const c = L.clean(fields, changes || {});
    if (!Object.keys(c).length) return fail('No known fields to change. Fields: ' + fields.join(', '));
    const bad = L.badNumbers(fields, changes || {});
    if (bad.length) return fail('Check these numbers: ' + bad.join('; ') + '.');
    const existing = id ? await one(collection, id) : null;
    if (id && !existing) return fail('No record with that id.');
    if (L.needsApproval(collection, c, !id)) {
      const before = existing ? Object.fromEntries(Object.keys(c).map(k => [k, existing[k] ?? ''])) : null;
      const ref = await col('approvals').add({ collection, docId: id || null, changes: c, before, reason: reason || '', status: 'pending', created: Date.now(), ...by });
      return text({ saved: false, waiting_for_approval: true, approval_id: ref.id, message: 'Sent to the owner for approval. It changes nothing until they approve it on the Approvals page.' });
    }
    const data = stamp(c);
    if (id) {
      await col(collection).doc(id).set(data, { merge: true });
      return text({ saved: true, id });
    }
    if (collection === 'vehicles') Object.assign(data, { status: 'available', title: c.title || 'in_hand', acquired: c.acquired || L.today(), ...c });
    if (collection === 'customers') Object.assign(data, { status: c.status || 'lead', source: c.source || who.name });
    const ref = await col(collection).add(data);
    return text({ saved: true, id: ref.id });
  }

  tool('save_vehicle', 'Add a car or change one. Fields: ' + L.VEHICLE_FIELDS.join(', ') + '. Changes to ' + [...L.VEHICLE_NEEDS_OK].join(', ') + ' go to the owner for approval.', changeSchema, a => save('vehicles', a));
  tool('save_customer', 'Add a customer or lead, or change one. Fields: ' + COLS.customers.join(', ') + '. Dates are YYYY-MM-DD.', changeSchema, a => save('customers', a));
  tool('save_deal', 'Propose a new deal or a change to one. Always goes to the owner for approval. Fields: ' + L.DEAL_FIELDS.join(', ') + '. customer_id and vehicle_id are ids from the search tools.', changeSchema, a => save('deals', a));

  tool('add_note', 'Add a note to a customer\'s file (a call, a visit, what they want).', { customer_id: z.string(), text: z.string() }, async ({ customer_id, text: t }) => {
    if (!(await one('customers', customer_id))) return fail('No customer with that id.');
    await col('notes').add(stamp({ customer_id, date: L.today(), text: t.slice(0, 4000), by: who.name, at: Date.now() }));
    return text({ saved: true });
  });

  tool('list_approvals', 'Requests waiting for the owner, and recent answers.', {}, async () => {
    const s = await col('approvals').orderBy('created', 'desc').limit(30).get();
    return text(s.docs.map(d => ({ id: d.id, ...d.data() })));
  });

  tool('website_leads', 'New leads sent in from the dealership\'s website.', {}, async () => {
    const slug = who.dealer.slug;
    if (!slug) return text([]);
    const s = await getDb().collection('sites/' + slug + '/leads').orderBy('at', 'desc').limit(50).get();
    return text(s.docs.map(d => ({ id: d.id, ...d.data() })));
  });

  return server;
}

const app = async (req, res) => {
  res.set('Access-Control-Allow-Origin', '*');
  res.set('Access-Control-Allow-Headers', 'content-type, mcp-session-id, mcp-protocol-version, authorization');
  res.set('Access-Control-Allow-Methods', 'POST, GET, DELETE, OPTIONS');
  if (req.method === 'OPTIONS') return res.status(204).end();
  const parts = req.path.split('/').filter(Boolean);
  const key = parts[parts.length - 1] === 'mcp' ? '' : parts[parts.length - 1];
  const who = await whoIs(key);
  if (!who) return res.status(401).json({ error: 'This connector address is wrong or turned off. Make a new one on the Assistants page.' });
  if (req.method !== 'POST') return res.status(405).json({ jsonrpc: '2.0', error: { code: -32000, message: 'Use POST' }, id: null });
  getDb().doc('assistantKeys/' + who.keyHash).update({ lastUsed: Date.now() }).catch(() => {});
  const server = buildServer(who);
  const transport = new StreamableHTTPServerTransport({ sessionIdGenerator: undefined, enableJsonResponse: true });
  res.on('close', () => { transport.close(); server.close(); });
  await server.connect(transport);
  await transport.handleRequest(req, res, req.body);
};

export const mcp = onRequest({ region: 'us-central1', cors: false, memory: '256MiB', timeoutSeconds: 60 }, app);
export { app as _app, FieldValue };
