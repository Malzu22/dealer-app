// In-browser stand-in for the Firebase SDK used only by tools/webtest. Data lives in localStorage.
const KEY = 'mockfs';
const load = () => new Map(Object.entries(JSON.parse(localStorage.getItem(KEY) || '{}')));
const save = m => localStorage.setItem(KEY, JSON.stringify(Object.fromEntries(m)));
const listeners = new Set();
let n = Date.now();
// Tests can turn these on: offline (writes apply here but never finish), deny (a pattern of paths that refuse writes).
const T = globalThis.__mock ??= { offline: false, deny: null, mails: 0 };
const guard = path => { if (T.deny && T.deny.test(path)) throw Object.assign(new Error('Missing or insufficient permissions.'), { code: 'permission-denied' }); };
const ack = v => T.offline ? new Promise(() => {}) : Promise.resolve(v);
const notify = () => setTimeout(() => listeners.forEach(l => l()), 0);

export const initializeApp = c => ({ c });
// ---- auth ----
let user = JSON.parse(localStorage.getItem('mockuser') || 'null');
const authCbs = [];
const wrap = u => u && Object.assign(Object.create({ reload: async () => { if (T.verifyNext) user.emailVerified = true; }, getIdToken: async () => 't' }), { emailVerified: false, providerData: [{ providerId: 'password' }] }, u);
user = wrap(user);
T.notify = notify;
const setUser = u => { user = wrap(u); localStorage.setItem('mockuser', JSON.stringify(u)); authCbs.forEach(cb => cb(u)); };
export const getAuth = () => ({ get currentUser() { return user; } });
export const connectAuthEmulator = () => {};
export const onAuthStateChanged = (a, cb) => { authCbs.push(cb); setTimeout(() => cb(user), 0); return () => {}; };
export class GoogleAuthProvider {}
export const EmailAuthProvider = { credential: (email, pw) => ({ email, pw }) };
export const linkWithCredential = async u => { u.providerData = [...u.providerData, { providerId: 'password' }]; T.linked = true; return { user: u }; };
export const updatePassword = async () => { T.newPassword = true; };
export const reauthenticateWithPopup = async () => {};
export const reauthenticateWithCredential = async () => {};
export const sendEmailVerification = async () => { T.mails++; };
export const signInWithPopup = async () => setUser({ uid: 'u-google', email: 'owner@rush.test', displayName: 'Mohammed Owner', emailVerified: true, providerData: [{ providerId: 'google.com' }] });
export const signInWithEmailAndPassword = async (a, email) => setUser({ uid: 'u-' + email.replace(/\W/g, ''), email, displayName: '' });
export const createUserWithEmailAndPassword = async (a, email) => { const u = { uid: 'u-' + email.replace(/\W/g, ''), email, displayName: '' }; setUser(u); return { user: u }; };
export const updateProfile = async (u, p) => { Object.assign(user, p); setUser({ ...user }); };
export const sendPasswordResetEmail = async () => {};
export const signOut = async () => setUser(null);
// ---- firestore ----
export const getFirestore = () => ({});
export const initializeFirestore = () => ({});
export const persistentLocalCache = o => o;
export const persistentMultipleTabManager = () => ({});
export const terminate = async () => {};
export const clearIndexedDbPersistence = async () => { T.cleared = true; };
export const waitForPendingWrites = () => ack();
export const connectFirestoreEmulator = () => {};
const join = (base, parts) => [base, ...parts].filter(Boolean).join('/');
export const collection = (db, ...p) => ({ kind: 'col', path: join(db.path, p) });
export const collectionGroup = (db, id) => ({ kind: 'group', id });
export function doc(a, ...p) {
  if (a.kind === 'col' && !p.length) return { kind: 'doc', path: a.path + '/auto' + (++n), id: 'auto' + n };
  const path = join(a.path, p);
  return { kind: 'doc', path, id: path.split('/').pop() };
}
const snap = (path, d) => ({ id: path.split('/').pop(), ref: { kind: 'doc', path }, exists: () => d !== undefined, data: () => d && JSON.parse(JSON.stringify(d)) });
export const getDoc = async r => snap(r.path, load().get(r.path));
export const setDoc = async (r, d, o) => { guard(r.path); const m = load(); m.set(r.path, o?.merge ? { ...(m.get(r.path) || {}), ...d } : { ...d }); save(m); notify(); return ack(); };
export const addDoc = async (c, d) => { const r = doc(c); await setDoc(r, d); return r; };
export const updateDoc = async (r, d) => {
  guard(r.path);
  const m = load(); const cur = m.get(r.path); if (!cur) throw new Error('No document to update');
  for (const [k, v] of Object.entries(d)) { const ks = k.split('.'); let o = cur; ks.slice(0, -1).forEach(x => o = o[x] ??= {}); o[ks.at(-1)] = v; }
  m.set(r.path, cur); save(m); notify(); return ack();
};
export const deleteDoc = async r => { guard(r.path); const m = load(); m.delete(r.path); save(m); notify(); return ack(); };
export const where = (f, op, v) => ({ t: 'where', f, op, v });
export const orderBy = (f, dir = 'asc') => ({ t: 'order', f, dir });
export const limit = k => ({ t: 'limit', k });
export const query = (c, ...cs) => ({ ...c, cs });
export const serverTimestamp = () => Date.now();
function run(q) {
  const m = load();
  let rows = [...m.entries()].filter(([p]) => q.kind === 'group' ? p.split('/').at(-2) === q.id : p.startsWith(q.path + '/') && p.split('/').length === q.path.split('/').length + 1);
  for (const c of q.cs || []) {
    if (c.t === 'where') rows = rows.filter(([, d]) => d[c.f] === c.v);
    if (c.t === 'order') rows.sort((a, b) => (a[1][c.f] > b[1][c.f] ? 1 : -1) * (c.dir === 'desc' ? -1 : 1));
    if (c.t === 'limit') rows = rows.slice(0, c.k);
  }
  return { docs: rows.map(([p, d]) => snap(p, d)), size: rows.length };
}
export const getDocs = async q => run(q);
export function onSnapshot(r, cb) {
  const fire = () => cb(r.kind === 'doc' ? snap(r.path, load().get(r.path)) : run(r));
  listeners.add(fire); setTimeout(fire, 0);
  window.addEventListener('storage', fire);
  return () => { listeners.delete(fire); window.removeEventListener('storage', fire); };
}
export const writeBatch = () => { const ops = []; return { set: (r, d, o) => ops.push(() => setDoc(r, d, o)), commit: async () => { for (const op of ops) await op(); } }; };
// ---- storage ----
export const getStorage = () => ({});
export const connectStorageEmulator = () => {};
export const storageRef = (s, path) => ({ path });
export const uploadBytes = async (r, blob) => { const b = await new Promise(res => { const f = new FileReader(); f.onload = () => res(f.result); f.readAsDataURL(blob); }); localStorage.setItem('file:' + r.path, b); };
export const getDownloadURL = async r => localStorage.getItem('file:' + r.path);
export const deleteObject = async r => localStorage.removeItem('file:' + r.path);
