// Saving and loading for one dealership: every write to cars, customers, deals and notes goes through here,
// so each one is stamped, only sends what changed, never hangs offline and explains itself when it fails.
import { db, auth, F } from './fb.js';
import * as L from './logic.js';
import * as R from './records.js';

/** Plain words for the errors people can run into. */
export function explain(e) {
  const c = String(e?.code || '').replace(/^(firestore|auth)\//, '');
  const known = {
    'permission-denied': 'your role at this dealership doesn\'t allow that',
    'resource-exhausted': 'the free database limit for today is used up. It starts again after midnight Pacific time',
    unavailable: 'there\'s no connection to the database right now', 'deadline-exceeded': 'the database took too long to answer',
    unauthenticated: 'you were signed out. Sign in again', 'not-found': 'that record is gone', 'invalid-argument': 'the record is too large or has something the database can\'t keep',
    'network-request-failed': 'there\'s no internet connection', 'wrong-password': 'the email or password is wrong', 'invalid-credential': 'the email or password is wrong',
    'user-not-found': 'the email or password is wrong', 'invalid-login-credentials': 'the email or password is wrong', 'invalid-email': 'that email doesn\'t look right',
    'email-already-in-use': 'that email already has a login. Sign in instead', 'credential-already-in-use': 'that email already has its own login',
    'weak-password': 'use at least 8 characters', 'too-many-requests': 'too many tries. Wait a few minutes', 'popup-closed-by-user': 'the Google window was closed',
    'popup-blocked': 'the browser blocked the Google window. Allow pop-ups for this site', 'requires-recent-login': 'sign in again first',
    'user-disabled': 'this login is turned off',
  };
  return known[c] || String(e?.message || e || 'something went wrong').replace(/^Firebase: /, '');
}

/**
 * Waits for a write to reach the server, but not forever. The database keeps the change on this device
 * and sends it later, so a slow or missing connection gives 'queued' instead of a stuck screen.
 */
export async function settle(promise, onLate, ms = 5000) {
  let done = false;
  const p = Promise.resolve(promise).then(v => { done = true; return { state: 'saved', v }; }, e => { done = true; throw e; });
  const offline = typeof navigator !== 'undefined' && navigator.onLine === false;
  const r = await Promise.race([p, new Promise(res => setTimeout(() => res(null), offline ? 150 : ms))]);
  if (r) return r;
  p.catch(e => { if (done) onLate?.(e); });
  return { state: 'queued' };
}

export function createStore({ S, me, dref, dcol, toast, ask, onVehicle, logActivity }) {
  const late = what => e => toast(`${what} couldn't be saved after all: ${explain(e)}. The change was undone.`, 9000);
  const stamp = data => ({ ...data, updated: Date.now(), updated_by: me(), rev: F.serverTimestamp() });
  const byId = (col, id) => id ? (S.all[col] || []).find(r => r.id === id) || null : null;
  const refresh = () => { for (const k of ['vehicles', 'customers', 'deals']) S.data[k] = L.live(S.all[k]); };
  const THING = { vehicles: 'The car', customers: 'The customer', deals: 'The deal', notes: 'The note' };
  const label = k => k.replace(/_/g, ' ');

  /**
   * Saves a record. base is the record as it was when the form opened: only fields that differ are sent, and if someone
   * else changed the same field in the meantime the person decides which value stays.
   * Returns { id, state: 'saved' | 'queued' | 'same', changes }.
   */
  async function save(col, id, data, { base = null, isNew = !id, quiet = false, deletedOk = false } = {}) {
    let changes = isNew ? { ...data } : R.changedFields(base, data);
    if (!isNew && base) {
      const now = byId(col, id);
      if (now?.deleted && !deletedOk) throw new Error('someone deleted this while you had it open. Bring it back from Settings, Recently deleted');
      const clash = R.conflicts(base, now, changes);
      if (clash.length) {
        const show = v => v === undefined || v === '' || v === null ? 'blank' : String(typeof v === 'object' ? 'changed' : v).slice(0, 60);
        const mine = ask(`${now.updated_by || 'Someone'} changed this while you had it open:\n\n`
          + clash.slice(0, 8).map(c => `${label(c.field)}: theirs ${show(c.theirs)}, yours ${show(c.mine)}`).join('\n')
          + '\n\nOK keeps yours. Cancel keeps theirs. Your other changes are saved either way.');
        if (!mine) for (const c of clash) delete changes[c.field];
      }
      if (!Object.keys(changes).length) return { id, state: 'same', changes };
    }
    const ref = id ? dref(col, id) : F.doc(dcol(col));
    const { state } = await settle(F.setDoc(ref, stamp(changes), { merge: true }), late(THING[col] || 'That'));
    logActivity((isNew ? 'added ' : 'changed ') + col.replace(/s$/, ''), JSON.stringify(R.strip({ ...changes, photos: undefined })).slice(0, 300));
    if (col === 'vehicles') onVehicle(ref.id, { ...(byId(col, ref.id) || {}), ...changes });
    if (state === 'queued' && !quiet) toast('No connection right now. Saved on this device; it will sync when you\'re back online.', 6000);
    return { id: ref.id, state, changes };
  }

  /** Delete keeps the record, marked deleted, so Settings can bring it back. */
  async function remove(col, id) {
    const r = await settle(F.setDoc(dref(col, id), stamp({ deleted: Date.now(), deleted_by: me() }), { merge: true }), late('The delete'));
    logActivity('deleted ' + col.replace(/s$/, ''), id);
    return r;
  }
  async function restore(col, id) {
    const r = await settle(F.setDoc(dref(col, id), stamp({ deleted: 0, deleted_by: '' }), { merge: true }), late('The restore'));
    logActivity('restored ' + col.replace(/s$/, ''), id);
    if (col === 'vehicles') onVehicle(id, { ...(byId(col, id) || {}), deleted: 0 });
    return r;
  }
  /** Keeps the car and the buyer in step with a deal that was just saved, deleted or restored. */
  async function afterDeal(before, after) {
    for (const e of R.dealEffects(before, after, S.all)) await save(e.col, e.id, e.changes, { base: byId(e.col, e.id), quiet: true, deletedOk: true });
  }
  /** Puts a printed pack in a deal's jacket, or takes one out (null). Only that one entry is touched. */
  async function jacket(dealId, id, entry) {
    const r = await settle(F.updateDoc(dref('deals', dealId), stamp({ ['jacket.' + id]: entry || null })), late('The deal jacket'));
    logActivity(entry ? 'saved in deal jacket' : 'removed from deal jacket', entry ? `${entry.name}, deal ${entry.deal.deal_no || ''}` : dealId);
    return r;
  }
  /** Puts the dealership's own PDFs in a deal's spots, or empties them (null). The other spots aren't touched. */
  async function papers(dealId, spots, did) {
    const r = await settle(F.updateDoc(dref('deals', dealId), stamp(Object.fromEntries(Object.entries(spots).map(([k, v]) => ['papers.' + k, v || null])))), late('The PDF'));
    logActivity('deal papers', `${did}, deal ${byId('deals', dealId)?.deal_no || ''}`);
    return r;
  }
  async function addNote(data) {
    return settle(F.setDoc(F.doc(dcol('notes')), stamp({ by: me(), date: L.today(), at: Date.now(), ...data })), late('The note'));
  }
  /** Many records at once (imports and restores): [collection, id, data, merge]. */
  async function bulk(writes, progress = () => {}, who) {
    let i = 0;
    while (i < writes.length) {
      const b = F.writeBatch(db);
      let n = 0, size = 0; // a batch can hold 500 writes and 10 MB
      for (; i < writes.length && n < 200 && size < 4e6; i++, n++) {
        const [col, id, data, merge = true] = writes[i];
        size += JSON.stringify(data).length;
        b.set(dref(col, id), { ...stamp(data), ...(who ? { updated_by: who } : {}) }, merge ? { merge: true } : {});
      }
      await b.commit();
      progress(i, writes.length);
    }
  }
  return { save, jacket, papers, remove, restore, afterDeal, addNote, bulk, byId, refresh, stamp };
}

/** Signs out and clears this device's copy of the data, without losing changes that haven't been sent. */
export async function signOutClean(ask, { idle = false } = {}) {
  const sent = await Promise.race([F.waitForPendingWrites(db).then(() => true, () => false), new Promise(r => setTimeout(() => r(false), 4000))]);
  if (!sent && !idle && !ask('Some changes haven\'t reached the server yet.\n\nOK signs out and keeps them on this device; they\'ll be sent the next time you sign in here. Cancel stays signed in.')) return false;
  await F.signOut(auth);
  if (sent) await clearLocal();
  return true;
}
export async function clearLocal() {
  localStorage.setItem('dd.clear', '1');
  try { await F.terminate(db); await F.clearIndexedDbPersistence(db); localStorage.removeItem('dd.clear'); } catch { /* cleared on the next load */ }
}
