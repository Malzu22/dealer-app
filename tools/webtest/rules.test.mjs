// Checks firestore.rules against the Firestore emulator with two dealerships, every role, a stranger and an
// account whose email isn't confirmed. Run: node rules.test.mjs  (needs Java)
// FIRESTORE_EMULATOR_JAR points at the emulator jar; without it, it's downloaded once from Google's own bucket.
import { spawn } from 'node:child_process';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { doc, collection, collectionGroup, query, where, getDoc, getDocs, setDoc, updateDoc, deleteDoc, addDoc, writeBatch, serverTimestamp } from 'firebase/firestore';

const HERE = path.dirname(new URL(import.meta.url).pathname), PORT = 8187;
let jar = process.env.FIRESTORE_EMULATOR_JAR;
if (!jar) {
  const v = 'cloud-firestore-emulator-v1.19.8.jar';
  jar = path.join(tmpdir(), 'dd-emulator', v);
  if (!existsSync(jar)) {
    mkdirSync(path.dirname(jar), { recursive: true });
    const r = await fetch('https://storage.googleapis.com/firebase-preview-drop/emulator/' + v);
    if (!r.ok) throw new Error('emulator download failed: ' + r.status);
    writeFileSync(jar, Buffer.from(await r.arrayBuffer()));
  }
}
const emu = spawn('java', ['-jar', jar, '--port', String(PORT), '--host', '127.0.0.1'], { stdio: 'ignore' });
process.on('exit', () => emu.kill());
for (let i = 0; i < 80; i++) { try { await fetch(`http://127.0.0.1:${PORT}/`); break; } catch { await new Promise(r => setTimeout(r, 250)); } }

const env = await initializeTestEnvironment({ projectId: 'demo-dealer-desk',
  firestore: { host: '127.0.0.1', port: PORT, rules: readFileSync(path.join(HERE, '../../firestore.rules'), 'utf8') } });
let fails = 0, n = 0;
const ok = async (name, p) => { n++; try { await assertSucceeds(p); console.log('PASS ' + name); } catch (e) { fails++; console.log('FAIL ' + name + ': ' + String(e.message).split('\n')[0]); } };
const no = async (name, p) => { n++; try { await assertFails(p); console.log('PASS refused: ' + name); } catch (e) { fails++; console.log('FAIL should be refused: ' + name); } };

const user = (uid, email, verified = true) => env.authenticatedContext(uid, { email, email_verified: verified }).firestore();
const own = user('own1', 'own1@a.test'), man = user('man1', 'man1@a.test'), sal = user('sal1', 'sal1@a.test');
const own2 = user('own2', 'own2@b.test'), stranger = user('str', 'str@x.test'), anon = env.unauthenticatedContext().firestore();
const now = Date.now(), rev = serverTimestamp;
const st = d => ({ ...d, updated: now, updated_by: 'x', rev: rev() });

await env.withSecurityRulesDisabled(async c => {
  const db = c.firestore(), put = (p, d) => setDoc(doc(db, p), d);
  await put('dealers/A', { name: 'A Motors', ownerUid: 'own1' }); await put('dealers/B', { name: 'B Motors', ownerUid: 'own2' });
  for (const [d, u, r] of [['A', 'own1', 'owner'], ['A', 'man1', 'manager'], ['A', 'sal1', 'sales'], ['B', 'own2', 'owner']]) await put(`dealers/${d}/members/${u}`, { uid: u, role: r, dealerId: d, email: u });
  await put('dealers/A/vehicles/v1', { price: 100, cost: 50, status: 'available' }); await put('dealers/A/vehicles/v2', { price: 100 });
  await put('dealers/A/customers/c1', { first: 'Ana', dl_number: '1' }); await put('dealers/A/notes/n1', { text: 'x' });
  await put('dealers/A/deals/d1', { stage: 'pending', price: 100 }); await put('dealers/A/deals/d2', { stage: 'sold', price: 100 });
  await put('dealers/A/payments/p1', { amount: 5 }); await put('dealers/A/taxperiods/2026-11', { closed: 1 });
  await put('dealers/A/approvals/a1', { status: 'pending', changes: { price: 1 } }); await put('dealers/A/activity/l1', { who: 'x' });
  await put('dealers/A/photos/p1', { carId: 'v1', data: 'x' });
  await put('assistantKeys/k1', { dealerId: 'A', enabled: true, name: 'Claude' });
  await put('sites/a-motors', { dealerId: 'A', enabled: true }); await put('sites/a-motors/cars/v1', { price: 1 }); await put('sites/a-motors/leads/l1', { name: 'x' });
  await put('sites/b-off', { dealerId: 'B', enabled: false }); await put('sites/b-off/cars/x', { price: 1 });
  await put('invites/new@x.test', { dealerId: 'A', role: 'sales', at: now }); await put('invites/old@x.test', { dealerId: 'A', role: 'sales', at: now - 15 * 864e5 });
});
const d = (db, p) => doc(db, p);

console.log('\n-- each dealership only sees its own');
for (const col of ['vehicles', 'customers', 'deals', 'notes', 'payments', 'taxperiods', 'photos', 'approvals', 'activity', 'members']) {
  await ok(`sales reads ${col}`, getDocs(collection(sal, 'dealers/A/' + col)));
  await no(`another dealership's owner reads ${col}`, getDocs(collection(own2, 'dealers/A/' + col)));
  await no(`a stranger reads ${col}`, getDocs(collection(stranger, 'dealers/A/' + col)));
  await no(`signed-out visitor reads ${col}`, getDocs(collection(anon, 'dealers/A/' + col)));
}
await no('another owner reads the dealership', getDoc(d(own2, 'dealers/A')));
for (const col of ['vehicles', 'customers', 'deals', 'notes', 'payments']) await no(`another owner writes ${col}`, setDoc(d(own2, `dealers/A/${col}/hack`), st({ a: 1 })));
await no('another owner changes a car', updateDoc(d(own2, 'dealers/A/vehicles/v1'), st({ price: 1 })));
await no('another owner changes the dealership', updateDoc(d(own2, 'dealers/A'), { name: 'mine' }));

console.log('\n-- saving');
for (const col of ['vehicles', 'customers', 'deals', 'notes', 'payments']) {
  await ok(`sales adds to ${col}`, setDoc(d(sal, `dealers/A/${col}/new`), st({ a: 1 })));
  await no(`${col} without the server's time`, setDoc(d(sal, `dealers/A/${col}/new2`), { a: 1 }));
  await no(`${col} with a made-up time`, setDoc(d(sal, `dealers/A/${col}/new3`), { a: 1, rev: new Date(2030, 1, 1) }));
}
await ok('sales changes a car price', updateDoc(d(sal, 'dealers/A/vehicles/v1'), st({ price: 90 })));
await no('sales changes a car cost', updateDoc(d(sal, 'dealers/A/vehicles/v1'), st({ cost: 1 })));
await ok('manager changes a car cost', updateDoc(d(man, 'dealers/A/vehicles/v1'), st({ cost: 60 })));
await ok('sales works a pending deal', updateDoc(d(sal, 'dealers/A/deals/d1'), st({ price: 90 })));
await ok('sales marks a deal sold', updateDoc(d(sal, 'dealers/A/deals/d1'), st({ stage: 'sold' })));
await no('sales changes a sold deal', updateDoc(d(sal, 'dealers/A/deals/d2'), st({ price: 1 })));
await no('sales un-sells a deal', updateDoc(d(sal, 'dealers/A/deals/d2'), st({ stage: 'cancelled' })));
await ok('sales follows the title on a sold deal', updateDoc(d(sal, 'dealers/A/deals/d2'), st({ title_work: 'sent' })));
await ok('manager changes a sold deal', updateDoc(d(man, 'dealers/A/deals/d2'), st({ price: 80 })));
await no('sales changes a payment', updateDoc(d(sal, 'dealers/A/payments/p1'), st({ amount: 1 })));
await ok('manager corrects a payment', updateDoc(d(man, 'dealers/A/payments/p1'), st({ amount: 6 })));
await ok('manager adds an expense', setDoc(d(man, 'dealers/A/expenses/e1'), st({ amount: 5 })));
await no('sales reads expenses', getDoc(d(sal, 'dealers/A/expenses/e1')));
await no('sales adds an expense', setDoc(d(sal, 'dealers/A/expenses/e2'), st({ amount: 5 })));
await no('another owner reads expenses', getDoc(d(own2, 'dealers/A/expenses/e1')));
await no('sales reads closed tax periods', getDoc(d(sal, 'dealers/A/taxperiods/2026-11')));
await ok('manager reads closed tax periods', getDoc(d(man, 'dealers/A/taxperiods/2026-11')));
await no('sales closes a tax period', setDoc(d(sal, 'dealers/A/taxperiods/2026-12'), { closed: 1 }));
await ok('manager closes a tax period', setDoc(d(man, 'dealers/A/taxperiods/2026-12'), { closed: 1 }));
await ok('200 records in one batch', (() => { const b = writeBatch(own); for (let i = 0; i < 200; i++) b.set(d(own, `dealers/A/customers/b${i}`), st({ first: 'B' + i })); return b.commit(); })());

console.log('\n-- deleting');
for (const [col, id] of [['vehicles', 'v1'], ['customers', 'c1'], ['deals', 'd1'], ['notes', 'n1']]) {
  await no(`sales marks ${col} deleted`, updateDoc(d(sal, `dealers/A/${col}/${id}`), st({ deleted: now })));
  await no(`sales erases ${col}`, deleteDoc(d(sal, `dealers/A/${col}/${id}`)));
  await ok(`manager marks ${col} deleted`, updateDoc(d(man, `dealers/A/${col}/${id}`), st({ deleted: now, deleted_by: 'm' })));
  await no(`sales brings back ${col}`, updateDoc(d(sal, `dealers/A/${col}/${id}`), st({ deleted: 0 })));
  await ok(`manager brings back ${col}`, updateDoc(d(man, `dealers/A/${col}/${id}`), st({ deleted: 0, deleted_by: '' })));
}
await ok('manager erases a car', deleteDoc(d(man, 'dealers/A/vehicles/v2')));
await no('owner deletes the dealership', deleteDoc(d(own, 'dealers/A')));
await ok('sales adds a photo', setDoc(d(sal, 'dealers/A/photos/p2'), { carId: 'v1', data: 'x' }));
await no('photos are never rewritten', updateDoc(d(sal, 'dealers/A/photos/p2'), { data: 'y' }));

console.log('\n-- approvals and the log');
await no('sales approves', updateDoc(d(sal, 'dealers/A/approvals/a1'), { status: 'approved' }));
await no('manager rewrites the request', updateDoc(d(man, 'dealers/A/approvals/a1'), { changes: { price: 5 } }));
await ok('manager approves', updateDoc(d(man, 'dealers/A/approvals/a1'), { status: 'approved', decidedBy: 'm', decided: now }));
await no('a person makes an approval', setDoc(d(own, 'dealers/A/approvals/a2'), { status: 'pending' }));
await ok('log entry with the real id', addDoc(collection(sal, 'dealers/A/activity'), { uid: 'sal1', kind: 'person', at: now }));
await no('log entry as someone else', addDoc(collection(sal, 'dealers/A/activity'), { uid: 'own1', kind: 'person', at: now }));
await no('log entry posing as an assistant', addDoc(collection(sal, 'dealers/A/activity'), { uid: 'sal1', kind: 'assistant', at: now }));
await no('owner erases the log', deleteDoc(d(own, 'dealers/A/activity/l1')));

console.log('\n-- team');
await ok('someone lists their own dealerships', getDocs(query(collectionGroup(sal, 'members'), where('uid', '==', 'sal1'))));
await no('someone lists another person\'s', getDocs(query(collectionGroup(sal, 'members'), where('uid', '==', 'own2'))));
await no('sales promotes themself', updateDoc(d(sal, 'dealers/A/members/sal1'), { role: 'owner' }));
await no('manager promotes themself', updateDoc(d(man, 'dealers/A/members/man1'), { role: 'owner' }));
await no('manager changes someone\'s role', updateDoc(d(man, 'dealers/A/members/sal1'), { role: 'manager' }));
await ok('owner changes a role', updateDoc(d(own, 'dealers/A/members/sal1'), { role: 'manager' }));
await ok('owner changes it back', updateDoc(d(own, 'dealers/A/members/sal1'), { role: 'sales' }));
await no('owner sets a role that doesn\'t exist', updateDoc(d(own, 'dealers/A/members/sal1'), { role: 'boss' }));
await no('owner moves a member to another dealership', updateDoc(d(own, 'dealers/A/members/sal1'), { dealerId: 'B' }));
await no('sales changes settings', updateDoc(d(sal, 'dealers/A'), { docFee: 1 }));
await no('manager changes settings', updateDoc(d(man, 'dealers/A'), { docFee: 1 }));
await ok('owner changes settings', updateDoc(d(own, 'dealers/A'), { docFee: 1 }));
await no('owner hands the founder spot away', updateDoc(d(own, 'dealers/A'), { ownerUid: 'x' }));

console.log('\n-- invites');
const inv = (r, dealerId = 'A', at = now) => ({ dealerId, role: r, at });
await ok('manager invites sales', setDoc(d(man, 'invites/s1@x.test'), inv('sales')));
await no('manager invites an owner', setDoc(d(man, 'invites/o1@x.test'), inv('owner')));
await ok('owner invites an owner', setDoc(d(own, 'invites/o1@x.test'), inv('owner')));
await no('manager raises a pending invite to owner', setDoc(d(man, 'invites/s1@x.test'), inv('owner')));
await no('sales invites', setDoc(d(sal, 'invites/s2@x.test'), inv('sales')));
await no('invite to someone else\'s dealership', setDoc(d(own2, 'invites/s3@x.test'), inv('owner', 'A')));
await no('another dealership takes over a pending invite', setDoc(d(own2, 'invites/new@x.test'), inv('sales', 'B')));
await no('another dealership reads a pending invite', getDoc(d(own2, 'invites/new@x.test')));
await ok('another dealership replaces one older than 14 days', setDoc(d(own2, 'invites/old@x.test'), inv('sales', 'B')));
await no('an invite dated in the future', setDoc(d(own2, 'invites/f@x.test'), inv('sales', 'B', now + 864e5)));
await ok('the dealership lists its invites', getDocs(query(collection(man, 'invites'), where('dealerId', '==', 'A'))));
await no('invites with an unknown role', setDoc(d(own, 'invites/z@x.test'), inv('boss')));
const mem = (uid, role, dealerId = 'A') => ({ uid, role, dealerId, email: 'new@x.test' });
const unv = user('u9', 'new@x.test', false), ver = user('u9', 'new@x.test', true);
await no('unconfirmed email reads the invite', getDoc(d(unv, 'invites/new@x.test')));
await no('unconfirmed email joins', setDoc(d(unv, 'dealers/A/members/u9'), mem('u9', 'sales')));
await no('a stranger joins', setDoc(d(stranger, 'dealers/A/members/str'), mem('str', 'sales')));
await no('invited person joins with a bigger role', setDoc(d(ver, 'dealers/A/members/u9'), mem('u9', 'owner')));
await no('invited person joins another dealership', setDoc(d(ver, 'dealers/B/members/u9'), mem('u9', 'sales', 'B')));
await no('entry with someone else\'s id inside', setDoc(d(ver, 'dealers/A/members/u9'), mem('own2', 'sales')));
await ok('confirmed email reads the invite', getDoc(d(ver, 'invites/new@x.test')));
await ok('confirmed email joins', setDoc(d(ver, 'dealers/A/members/u9'), mem('u9', 'sales')));
await ok('and clears the invite', deleteDoc(d(ver, 'invites/new@x.test')));
await ok('the new person sees cars', getDocs(collection(ver, 'dealers/A/vehicles')));
await ok('owner removes them', deleteDoc(d(own, 'dealers/A/members/u9')));
await no('a removed person sees cars', getDocs(collection(ver, 'dealers/A/vehicles')));
await no('a removed person comes back', setDoc(d(ver, 'dealers/A/members/u9'), mem('u9', 'sales')));

console.log('\n-- new dealership');
const nu = user('nu', 'nu@x.test', false);
await ok('anyone starts their own', setDoc(d(nu, 'dealers/N'), { name: 'N', ownerUid: 'nu' }));
await ok('and becomes its owner', setDoc(d(nu, 'dealers/N/members/nu'), mem('nu', 'owner', 'N')));
await no('a dealership in someone else\'s name', setDoc(d(nu, 'dealers/N2'), { name: 'N', ownerUid: 'own1' }));
await no('claiming to own someone else\'s', setDoc(d(nu, 'dealers/A/members/nu'), mem('nu', 'owner')));

console.log('\n-- assistants');
await ok('manager lists keys', getDocs(query(collection(man, 'assistantKeys'), where('dealerId', '==', 'A'))));
await no('sales lists keys', getDocs(query(collection(sal, 'assistantKeys'), where('dealerId', '==', 'A'))));
await no('another owner turns a key off', updateDoc(d(own2, 'assistantKeys/k1'), { enabled: false }));
await no('another owner moves a key', updateDoc(d(own2, 'assistantKeys/k1'), { dealerId: 'B' }));
await ok('manager turns a key off', updateDoc(d(man, 'assistantKeys/k1'), { enabled: false }));
await no('another owner removes a key', deleteDoc(d(own2, 'assistantKeys/k1')));
await ok('manager removes a key', deleteDoc(d(man, 'assistantKeys/k1')));

console.log('\n-- public website');
await ok('visitor reads the site', getDoc(d(anon, 'sites/a-motors')));
await ok('visitor reads its cars', getDocs(collection(anon, 'sites/a-motors/cars')));
await no('visitor reads cars of a site that\'s off', getDocs(collection(anon, 'sites/b-off/cars')));
await ok('its own dealership still can', getDocs(collection(own2, 'sites/b-off/cars')));
await no('visitor reads leads', getDocs(collection(anon, 'sites/a-motors/leads')));
await no('another owner reads leads', getDocs(collection(own2, 'sites/a-motors/leads')));
const lead = x => addDoc(collection(anon, 'sites/a-motors/leads'), { name: 'Jo', phone: '210', email: '', message: 'hi', at: now, ...x });
await ok('visitor sends a lead', lead({}));
await no('lead with a huge phone', lead({ phone: '1'.repeat(41) }));
await no('lead with a huge message', lead({ message: 'x'.repeat(2001) }));
await no('lead with a number for email', lead({ email: 5 }));
await no('lead with extra fields', lead({ admin: true }));
await no('lead dated far away', lead({ at: 1 }));
await no('visitor changes a car', setDoc(d(anon, 'sites/a-motors/cars/v1'), { price: 0 }));
await no('another owner takes the web address', setDoc(d(own2, 'sites/a-motors'), { dealerId: 'B', enabled: true }));
await ok('sales publishes a car', setDoc(d(sal, 'sites/a-motors/cars/v9'), { price: 5 }));

await env.cleanup(); emu.kill();
console.log(fails ? `\n${fails} of ${n} FAILED` : `\nALL ${n} RULE CHECKS PASSED`);
process.exit(fails ? 1 : 0);
