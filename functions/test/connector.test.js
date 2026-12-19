import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { readFileSync } from 'node:fs';
import { Client } from '@modelcontextprotocol/sdk/client/index.js';
import { StreamableHTTPClientTransport } from '@modelcontextprotocol/sdk/client/streamableHttp.js';
import { fakeDb } from './fakedb.js';
import { _setDb, _app, hashKey } from '../index.js';

const db = fakeDb();
_setDb(db);
const KEY = 'dd_' + 'a'.repeat(48), OFF = 'dd_' + 'b'.repeat(48), OTHER = 'dd_' + 'c'.repeat(48);
let server, base;

before(async () => {
  await db.doc('dealers/D1').set({ name: 'Rush Motors', slug: 'rush', addons: { assistants: true }, attentionDays: 60 });
  await db.doc('dealers/D2').set({ name: 'Other Lot', addons: { assistants: true } });
  await db.doc('assistantKeys/' + hashKey(KEY)).set({ dealerId: 'D1', name: 'Claude', enabled: true });
  await db.doc('assistantKeys/' + hashKey(OFF)).set({ dealerId: 'D1', name: 'ChatGPT', enabled: false });
  await db.doc('assistantKeys/' + hashKey(OTHER)).set({ dealerId: 'D2', name: 'Claude', enabled: true });
  await db.doc('dealers/D1/vehicles/v1').set({ stock: '1001', vin: '1HGCM82633A004352', year: 2018, make: 'Mini', model: 'Cooper', price: 12900, cost: 8000, recon: 500, status: 'available', title: 'in_hand', acquired: '2026-12-01' });
  await db.doc('dealers/D1/vehicles/v2').set({ stock: '1002', year: 2015, make: 'Honda', model: 'Civic', price: 0, status: 'available', title: 'missing', acquired: '2026-01-01' });
  await db.doc('dealers/D1/customers/c1').set({ first: 'Ana', last: 'Lopez', phone: '210-555-0101', status: 'lead' });
  await db.doc('dealers/D2/vehicles/x1').set({ stock: '9', make: 'Ford', model: 'F-150', price: 30000, status: 'available' });
  server = http.createServer((req, res) => {
    let body = '';
    req.on('data', c => body += c);
    req.on('end', () => {
      req.path = new URL(req.url, 'http://x').pathname;
      req.body = body ? JSON.parse(body) : undefined;
      res.set = (k, v) => res.setHeader(k, v);
      res.status = c => { res.statusCode = c; return res; };
      res.json = o => { res.setHeader('content-type', 'application/json'); res.end(JSON.stringify(o)); };
      _app(req, res).catch(e => { res.statusCode = 500; res.end(String(e)); });
    });
  });
  await new Promise(r => server.listen(0, r));
  base = 'http://127.0.0.1:' + server.address().port;
});
after(() => server.close());

async function connect(key) {
  const c = new Client({ name: 'test', version: '1' });
  await c.connect(new StreamableHTTPClientTransport(new URL(base + '/mcp/' + key)));
  return c;
}
const call = async (c, name, args = {}) => {
  const r = await c.callTool({ name, arguments: args });
  return { ...r, json: (() => { try { return JSON.parse(r.content[0].text); } catch { return r.content[0].text; } })() };
};

test('shared logic copies match', () => {
  assert.equal(readFileSync(new URL('../logic.js', import.meta.url), 'utf8'), readFileSync(new URL('../../web/js/logic.js', import.meta.url), 'utf8'));
});

test('wrong or turned-off keys are refused', async () => {
  for (const k of ['nope', OFF, 'dd_' + 'z'.repeat(48)]) {
    const r = await fetch(base + '/mcp/' + k, { method: 'POST', headers: { 'content-type': 'application/json', accept: 'application/json, text/event-stream' }, body: '{}' });
    assert.equal(r.status, 401);
  }
});

test('lists tools and reads the right dealership only', async () => {
  const c = await connect(KEY);
  const tools = (await c.listTools()).tools.map(t => t.name);
  for (const t of ['dashboard', 'search_inventory', 'save_vehicle', 'save_deal', 'add_note', 'calculate_payment']) assert.ok(tools.includes(t), t);
  const dash = (await call(c, 'dashboard')).json;
  assert.equal(dash.dealership, 'Rush Motors');
  assert.equal(dash.activeInventory, 2);
  assert.equal(dash.missingTitles, 1);
  const inv = (await call(c, 'search_inventory', { query: 'mini' })).json;
  assert.equal(inv.count, 1);
  assert.equal(inv.cars[0].car, '2018 Mini Cooper');
  const att = (await call(c, 'search_inventory', { needs_attention: true })).json;
  assert.deepEqual(att.cars.map(x => x.id), ['v2']);
  assert.match(att.cars[0].attention, /title missing/);
  const all = (await call(c, 'search_inventory')).json;
  assert.ok(!all.cars.some(x => x.id === 'x1'), 'never sees another dealership');
  await c.close();
});

test('everyday changes save; money, titles and deals wait for approval', async () => {
  const c = await connect(KEY);
  const nc = (await call(c, 'save_customer', { changes: { first: 'Sam', last: 'Ali', phone: '210-555-0199', follow_up: '2026-12-20' } })).json;
  assert.equal(nc.saved, true);
  const saved = (await db.doc('dealers/D1/customers/' + nc.id).get()).data();
  assert.equal(saved.first, 'Sam'); assert.equal(saved.status, 'lead'); assert.equal(saved.updated_by, 'Claude');
  assert.equal((await call(c, 'add_note', { customer_id: 'c1', text: 'Wants a Mini under 15k' })).json.saved, true);
  assert.equal((await call(c, 'save_vehicle', { id: 'v1', changes: { color: 'Red', miles: 64000 } })).json.saved, true);
  assert.equal((await db.doc('dealers/D1/vehicles/v1').get()).data().color, 'Red');

  const price = (await call(c, 'save_vehicle', { id: 'v1', changes: { price: 11900 }, reason: 'Aged unit' })).json;
  assert.equal(price.waiting_for_approval, true);
  assert.equal((await db.doc('dealers/D1/vehicles/v1').get()).data().price, 12900, 'price unchanged until approved');
  const sold = (await call(c, 'save_vehicle', { id: 'v1', changes: { status: 'sold' } })).json;
  assert.equal(sold.waiting_for_approval, true);
  const title = (await call(c, 'save_vehicle', { id: 'v2', changes: { title: 'in_hand' } })).json;
  assert.equal(title.waiting_for_approval, true);
  const deal = (await call(c, 'save_deal', { changes: { customer_id: 'c1', vehicle_id: 'v1', price: 12900, cash_down: 2000, apr: 18, term: 24 } })).json;
  assert.equal(deal.waiting_for_approval, true);
  const ap = (await db.collection('dealers/D1/approvals').get()).docs.map(d => d.data());
  assert.equal(ap.length, 4);
  assert.ok(ap.every(a => a.status === 'pending' && a.assistant === 'Claude'));
  assert.deepEqual(ap.find(a => a.changes.price === 11900).before, { price: 12900 });
  assert.equal((await db.collection('dealers/D1/deals').get()).size, 0, 'no deal created without approval');
  const act = (await db.collection('dealers/D1/activity').get()).docs.map(d => d.data());
  assert.ok(act.length >= 6 && act.every(a => a.who === 'Claude'));
  await c.close();
});

test('deal math and VIN check', async () => {
  const c = await connect(KEY);
  const r = (await call(c, 'calculate_payment', { price: 10000, tax_rate: 6.25, doc_fee: 150, cash_down: 2000, apr: 18, term: 24 })).json;
  assert.equal(r.salesTax, 625);
  assert.equal(r.amountFinanced, 8775);
  assert.equal(r.payment, 438.09, "rounds up like the phone app");
  const bad = (await call(c, 'save_vehicle', { id: 'nope', changes: { color: 'x' } }));
  assert.equal(bad.isError, true);
  await c.close();
});

test('a key for another dealership only sees that dealership', async () => {
  const c = await connect(OTHER);
  const inv = (await call(c, 'search_inventory')).json;
  assert.deepEqual(inv.cars.map(x => x.id), ['x1']);
  await c.close();
});
