// Inside the phone app this file stands in for the website's js/fb.js. The website's own pages then run on the
// phone's saved records (Site.java), with or without internet. Only team, website and approval pages go online.
const N = window.PhoneApp;
const parse = s => s ? JSON.parse(s) : null;
const LOCAL = new Set(['vehicles', 'customers', 'deals', 'notes', 'payments', 'expenses', 'taxperiods']);
let ses = parse(N.session());
const ROOT = () => 'dealers/' + ses.dealer;
const fail = (code, message) => Object.assign(new Error(message || code), { code });
const later = f => setTimeout(f, 0);

// ---------- calls that need the internet ----------
let seq = 0;
const waiting = new Map();
const remote = args => new Promise((res, rej) => { const id = String(++seq); waiting.set(id, [res, rej]); N.remote(id, JSON.stringify(args)); });
window.__phoneDone = (id, r) => {
  const w = waiting.get(id); waiting.delete(id);
  if (w) r.code ? w[1](fail(r.code, r.message)) : w[0](r.data);
};

// ---------- where a path lives ----------
const join = (base, parts) => [base?.path, ...parts].filter(Boolean).join('/');
function place(path) {
  const p = path.split('/');
  if (p[0] === 'dealers' && p[1] === ses.dealer) {
    if (p.length === 2) return { kind: 'dealer' };
    if (LOCAL.has(p[2])) return { kind: 'local', col: p[2], id: p[3] };
    if (p[2] === 'members' && p[3] === ses.uid) return { kind: 'me' };
    if (p[2] === 'activity') return { kind: 'activity' };
  }
  return { kind: 'remote' };
}
const snap = (path, d) => ({ id: path.split('/').pop(), ref: { kind: 'doc', path }, exists: () => d !== undefined && d !== null, data: () => d && structuredClone(d), metadata: { fromCache: false } });
const list = (base, rows) => ({ docs: rows.map(([id, d]) => snap(base + '/' + id, d)), size: rows.length, metadata: { fromCache: false } });
const me = () => ({ uid: ses.uid, email: ses.email, name: ses.name, role: ses.role, dealerId: ses.dealer, dealerName: ses.dealerName });
const dealer = () => { const d = parse(N.dealer()); delete d.idleMinutes; return d; }; // signing out when idle is for shared computers

const cache = new Map();
function rows(col) {
  if (!cache.has(col)) cache.set(col, parse(N.rows(col)));
  return cache.get(col);
}
function filtered(q) {
  let r = rows(place(q.path).col);
  for (const c of q.cs || []) {
    if (c.t === 'where') r = r.filter(([, d]) => d[c.f] === c.v);
    if (c.t === 'order') r = [...r].sort((a, b) => (a[1][c.f] > b[1][c.f] ? 1 : a[1][c.f] < b[1][c.f] ? -1 : 0) * (c.dir === 'desc' ? -1 : 1));
    if (c.t === 'limit') r = r.slice(0, c.k);
  }
  return r;
}
async function readList(q) {
  if (q.kind === 'group') return list('members', [[ses.uid, me()]]);
  if (place(q.path).kind === 'local') return list(q.path, filtered(q));
  if (!ses.linked) return list(q.path, []);
  const w = (q.cs || []).find(c => c.t === 'where'), o = (q.cs || []).find(c => c.t === 'order'), l = (q.cs || []).find(c => c.t === 'limit');
  return list(q.path, await remote({ op: 'list', path: q.path, ...(w ? { field: w.f, value: w.v } : {}), ...(o ? { order: o.f, desc: o.dir === 'desc' } : {}), ...(l ? { limit: l.k } : {}) }));
}
async function readDoc(path) {
  const p = place(path);
  if (p.kind === 'dealer') return snap(path, dealer());
  if (p.kind === 'me') return snap(path, me());
  if (p.kind === 'local') return snap(path, rows(p.col).find(([id]) => id === p.id)?.[1]);
  return snap(path, ses.linked ? await remote({ op: 'get', path }) : undefined);
}

// ---------- saving ----------
const LOGGED = /^(added|changed|deleted|restored) (vehicle|customer|deal|note|payment|expense)$/; // the sync writes these itself
async function write(mode, path, data) {
  const p = place(path);
  if (p.kind === 'local') {
    const { rev, updated, updated_by, ...d } = data;
    const r = parse(N.save(p.col, p.id || '', mode, JSON.stringify(d)));
    if (r.code) throw fail(r.code, r.message);
    changed();
    return r.id;
  }
  if (p.kind === 'dealer') {
    if (ses.linked) await remote({ op: 'dealer', data });
    else { const r = parse(N.saveDealer(JSON.stringify(data))); if (r.code) throw fail(r.code, r.message); }
    return changed();
  }
  if (p.kind === 'activity') { if (ses.linked && !LOGGED.test(data.tool)) await remote({ op: 'write', mode: 'create', path, data }); return; }
  if (!ses.linked) throw fail('failed', 'this part needs your Dealer Desk website. Connect it in Settings');
  await remote({ op: 'write', mode, path, data });
  refetch(path);
}

// ---------- staying up to date ----------
const subs = new Set();
function fire(s) {
  if (!subs.has(s)) return;
  const p = s.q.kind === 'group' ? null : place(s.q.path);
  if (p && ['local', 'dealer', 'me'].includes(p.kind)) {
    try {
      const v = p.kind === 'dealer' ? dealer() : p.kind === 'me' ? me() : s.q.kind === 'doc' ? rows(p.col).find(([id]) => id === p.id)?.[1] : filtered(s.q);
      const now = JSON.stringify(v) ?? '';
      if (now === s.last) return;
      s.last = now;
      s.cb(s.q.kind === 'doc' ? snap(s.q.path, v) : list(s.q.path, v));
    } catch (e) { s.err?.(e); }
    if (SHOWN.has(p.col)) { SHOWN.delete(p.col); if (!SHOWN.size) later(() => APP.loaded()); }
    return;
  }
  // Approvals and leads are only asked for when their page is open.
  if (/\/(approvals|leads)$/.test(s.q.path) && !location.hash.startsWith('#/' + s.q.path.split('/').pop())) return later(() => subs.has(s) && s.cb(list(s.q.path, [])));
  (s.q.kind === 'doc' ? readDoc(s.q.path) : readList(s.q)).then(v => subs.has(s) && s.cb(v), e => subs.has(s) && s.err?.(e));
}
const SHOWN = new Set(['vehicles', 'customers', 'deals']);
const changed = () => { cache.clear(); later(() => [...subs].forEach(s => { const k = s.q.path && place(s.q.path).kind; if (k !== 'remote' && k !== 'activity') fire(s); })); };
const refetch = path => { const col = path.split('/').slice(0, -1).join('/'); [...subs].forEach(s => { if (s.q.path === col || s.q.path === path) fire(s); }); };
window.__phoneChanged = () => { ses = parse(N.session()); changed(); };

const nothing = () => {};
const signIn = async () => { throw fail('failed', 'sign in from the phone app\'s Settings'); };
export const F = {
  doc: (a, ...p) => { const path = join(a, p); return a?.kind === 'col' && !p.length ? { kind: 'doc', path: a.path + '/', id: '', fresh: true } : { kind: 'doc', path, id: path.split('/').pop() }; },
  collection: (db, ...p) => ({ kind: 'col', path: join(db, p) }),
  collectionGroup: () => ({ kind: 'group' }),
  where: (f, op, v) => ({ t: 'where', f, v }), orderBy: (f, dir = 'asc') => ({ t: 'order', f, dir }), limit: k => ({ t: 'limit', k }),
  query: (c, ...cs) => ({ ...c, cs }), serverTimestamp: () => 0,
  getDoc: r => readDoc(r.path), getDocs: readList,
  // A new record's number comes from the phone, and the page reads it from the ref afterwards.
  setDoc: async (r, d, o) => {
    const p = place(r.path);
    if (r.fresh && p.kind !== 'local') { r.id = N.newId(); r.path += r.id; }
    const id = await write(o?.merge && !r.fresh ? 'merge' : 'set', r.path, d);
    if (r.fresh && p.kind === 'local') { r.id = id; r.path += id; }
  },
  addDoc: async (c, d) => { const r = F.doc(c); await F.setDoc(r, d); return r; },
  updateDoc: (r, d) => write('update', r.path, d), deleteDoc: r => write('delete', r.path, {}),
  writeBatch: () => { const ops = []; return { set: (r, d, o) => ops.push(() => F.setDoc(r, d, o)), commit: async () => { for (const op of ops) await op(); } }; },
  onSnapshot: (q, cb, err) => { const s = { q, cb, err }; subs.add(s); later(() => fire(s)); return () => subs.delete(s); },
  waitForPendingWrites: async () => {}, terminate: async () => {}, clearIndexedDbPersistence: async () => {},
  onAuthStateChanged: (a, cb) => { later(() => cb(auth.currentUser)); return nothing; },
  GoogleAuthProvider: class {}, EmailAuthProvider: { credential: nothing }, signOut: async () => {},
  signInWithPopup: signIn, signInWithEmailAndPassword: signIn, createUserWithEmailAndPassword: signIn, sendPasswordResetEmail: signIn, updateProfile: signIn,
  updatePassword: signIn, linkWithCredential: signIn, reauthenticateWithPopup: signIn, reauthenticateWithCredential: signIn, sendEmailVerification: signIn,
};
export const config = { projectId: 'phone' };
export const app = {}, storage = {}, db = { path: '' };
export const auth = { currentUser: { uid: ses.uid, email: ses.email, displayName: ses.name, emailVerified: true, providerData: [] } };

// ---------- things a browser does and an app has to do itself ----------
window.print = () => N.print(document.title);
Object.defineProperty(navigator, 'onLine', { get: () => true }); // saving here never needs the internet
Object.defineProperty(navigator, 'clipboard', { value: { writeText: async t => N.copy(t) } });
const blobs = new Map(), makeUrl = URL.createObjectURL.bind(URL), clickLink = HTMLAnchorElement.prototype.click;
URL.createObjectURL = b => { const u = makeUrl(b); blobs.set(u, b); return u; };
HTMLAnchorElement.prototype.click = function () {
  const b = this.download && blobs.get(this.href);
  if (!b) return clickLink.call(this);
  const r = new FileReader();
  r.onload = () => N.file(this.download, b.type.split(';')[0] || 'application/octet-stream', String(r.result).split(',')[1] || '');
  r.readAsDataURL(b);
};
const css = document.createElement('link'); css.rel = 'stylesheet'; css.href = '/phone/phone.css'; document.head.append(css);
document.documentElement.classList.add('in-app');

/** The phone's Back button. Returns true when something on the page closed. */
window.__phoneBack = () => {
  const forms = document.querySelector('.pf-view'), top = [...document.querySelectorAll('.modal-back')].at(-1);
  if (forms) { forms.remove(); return true; }
  if (top) { (top.querySelector('[data-close]') || top).click(); return true; }
  return false;
};

let ready = false, api = null;
const solo = {}; // pages that are one window over nothing: closing it goes back to the phone's screen
const APP = globalThis.DealerPhone = {
  site: 'https://malzu22.github.io/dealer-app/',
  open: (kind, id) => N.open(kind, id),
  syncSite: () => remote({ op: 'publish' }),
  loaded() { ready = true; if (api?.S.dealer) window.dispatchEvent(new Event('hashchange')); },
  ready(a) {
    api = a;
    const { S, VIEWS, byId } = a;
    VIEWS.leads = a.leads; VIEWS.deleted = a.deleted;
    const one = (name, col, show) => { VIEWS[name] = (main, [id]) => {
      const rec = ready && byId(col, id);
      if (!rec) { main.innerHTML = `<p class="muted">${ready ? 'That record isn\'t on this phone.' : 'Loading…'}</p>`; return; }
      main.innerHTML = '';
      if (solo.open === location.hash) return;
      solo.open = location.hash; show(rec);
    }; };
    one('money', 'deals', a.money); one('check', 'deals', a.check); one('creditapp', 'deals', a.creditApp); one('car', 'vehicles', a.car);
    const TITLES = { money: 'Money received', check: 'Paperwork check', creditapp: 'Credit application', car: 'Window sticker and tags' };
    let timer = 0;
    new MutationObserver(() => {
      const page = location.hash.slice(2), h = TITLES[page.split('/')[0]] || (page.startsWith('taxes/expenses') && 'Expenses') || document.querySelector('.main .head h1')?.textContent; if (h) N.title(h);
      const d = document.querySelector('#main'); if (d && ready) N.shown();
      clearTimeout(timer);
      // Closing the last window of such a page goes back to the deal or the car.
      if (solo.open === location.hash && !document.querySelector('.modal-back, .pf-view')) timer = setTimeout(() => N.close(), 400);
    }).observe(document.body, { childList: true, subtree: true });
  },
};
