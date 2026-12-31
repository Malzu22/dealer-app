import { auth, db, F } from './fb.js';
import * as KEYS from './keys.js';
import { config as FBCONFIG } from './fb.js';
// Works on Firebase Hosting and on GitHub Pages (where the site sits in a folder).
// The phone app shows some of these pages on the phone's own records. It sets this before the page starts (app/src/main/assets/phone/fb.js).
const PHONE = globalThis.DealerPhone || null;
const siteUrl = slug => new URL('site.html?s=' + encodeURIComponent(slug), PHONE?.site || location.href.split('#')[0]).href;
const connectorUrl = key => `https://us-central1-${FBCONFIG.projectId}.cloudfunctions.net/mcp/${key}`;
import * as L from './logic.js';
import * as FM from './forms.js';
import * as PP from './papers.js';
import * as R from './records.js';
import { createStore, explain, settle, signOutClean, clearLocal } from './store.js';
import * as TX from './taxui.js';
import * as T from './tax.js';
import * as CP from './compliance.js';
import * as DC from './datacare.js';

// ---------- tiny helpers ----------
const $ = (s, el = document) => el.querySelector(s);
const $$ = (s, el = document) => [...el.querySelectorAll(s)];
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const money = n => (Number(n) || 0).toLocaleString('en-US', { style: 'currency', currency: 'USD' });
const money0 = n => (Number(n) || 0).toLocaleString('en-US', { style: 'currency', currency: 'USD', maximumFractionDigits: 0 });
const opts = (map, cur) => Object.entries(map).map(([k, v]) => `<option value="${k}" ${k === cur ? 'selected' : ''}>${esc(v)}</option>`).join('');
const pill = (map, k) => k ? `<span class="pill ${esc(k)}">${esc(map[k] || k)}</span>` : '';
function toast(msg, ms = 0) {
  $$('.toast').forEach(x => x.remove());
  const t = document.createElement('div');
  t.className = 'toast'; t.setAttribute('role', 'status'); t.textContent = msg; document.body.append(t);
  setTimeout(() => t.remove(), ms || Math.max(2600, String(msg).length * 60));
}
function field(name, label, value = '', { type = 'text', wide = false, options = null, attrs = '' } = {}) {
  const v = value ?? '';
  let input;
  if (options) input = `<select name="${name}" ${attrs}>${opts(options, v)}</select>`;
  else if (type === 'textarea') input = `<textarea name="${name}" ${attrs}>${esc(v)}</textarea>`;
  else input = `<input name="${name}" type="${type}" value="${esc(v)}" ${type === 'number' ? 'step="any"' : ''} ${attrs}>`;
  return `<label class="f ${wide ? 'wide' : ''}">${esc(label)}${input}</label>`;
}
function readForm(form) {
  const o = {};
  for (const el of form.elements) if (el.name) o[el.name] = el.type === 'checkbox' ? el.checked : el.value;
  return o;
}
function modal(html, mount) {
  const back = document.createElement('div');
  back.className = 'modal-back';
  back.innerHTML = `<div class="modal">${html}</div>`;
  const close = () => { back.remove(); document.removeEventListener('keydown', onKey); };
  // Typing that hasn't been saved: ask before throwing it away.
  const leave = () => {
    if (back.dataset.dirty && !confirm('You have changes that aren\'t saved. Close without saving them?')) return false;
    close(); return true;
  };
  const onKey = e => { if (e.key === 'Escape' && $$('.modal-back').at(-1) === back) { e.preventDefault(); leave(); } };
  document.addEventListener('keydown', onKey);
  const typed = e => { if (e.target.closest('#vf, #cf, #df, #pkf')) back.dataset.dirty = '1'; };
  back.addEventListener('input', typed); back.addEventListener('change', typed);
  back.addEventListener('mousedown', e => { if (e.target === back) leave(); });
  document.body.append(back);
  $$('[data-close]', back).forEach(b => b.onclick = leave);
  mount?.(back, close, leave);
  return close;
}
/** Runs a button's work once at a time: no double saves, and errors are shown instead of swallowed. */
function busy(btn, fn, what = 'save') {
  if (!btn) return;
  btn.onclick = async e => {
    if (btn.dataset.busy) return;
    btn.dataset.busy = '1'; btn.disabled = true;
    try { await fn(e); } catch (x) { console.error(x); toast(`Couldn't ${what}: ${explain(x)}.`, 8000); }
    delete btn.dataset.busy; btn.disabled = false;
  };
}
const ask = m => confirm(m);
/** Shows warnings one time and lets the person go on or go back. */
const okWith = list => !list.length || ask(list.join('\n') + '\n\nSave anyway?');
function newKey() {
  const b = crypto.getRandomValues(new Uint8Array(24));
  return 'dd_' + [...b].map(x => x.toString(16).padStart(2, '0')).join('');
}
async function sha256(s) {
  const h = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(s));
  return [...new Uint8Array(h)].map(x => x.toString(16).padStart(2, '0')).join('');
}
// ---------- brand ----------
let logoN = 0;
/** The Dealer Desk mark: a key tag shaped like a D, threaded on a key ring. */
function logo(ring = '#fff') {
  const id = 'ddk' + (++logoN);
  return `<svg viewBox="0 0 64 64" aria-hidden="true"><defs><mask id="${id}" maskUnits="userSpaceOnUse"><rect width="64" height="64" fill="#fff"/><circle cx="17.5" cy="19.5" r="4" fill="#000"/><path d="M25.5 24.5h8.5a7.5 7.5 0 0 1 0 15h-8.5z" fill="#000"/></mask></defs><circle cx="11" cy="13" r="9" fill="none" stroke="${ring}" stroke-width="2.6"/><path d="M13 10h21a22 22 0 0 1 0 44H13a5 5 0 0 1-5-5V15a5 5 0 0 1 5-5z" fill="#FFC627" mask="url(#${id})"/></svg>`;
}
const ICONS = {
  dashboard: '<path d="M4.5 16.5a7.5 7.5 0 1 1 15 0"/><path d="m12 16.5 3.5-4.5"/><circle cx="12" cy="16.5" r="1.2"/><path d="M3 20h18"/>',
  inventory: '<path d="M5 16.5H3.5V13l2-4.6A2 2 0 0 1 7.3 7.2h9.4a2 2 0 0 1 1.8 1.2l2 4.6v3.5H19"/><path d="M9 16.5h6"/><circle cx="7" cy="16.5" r="2"/><circle cx="17" cy="16.5" r="2"/><path d="M4 12.5h16"/>',
  accounts: '<rect x="3" y="6" width="18" height="12.5" rx="2.2"/><path d="M3 10.2h18M7 15h4"/>',
  taxes: '<path d="M6 3.5h12v17l-2.4-1.6-2.4 1.6-2.4-1.6-2.4 1.6L6 20.5z"/><path d="M9 8h6M9 11.5h6M9 15h3"/>',
  customers: '<circle cx="12" cy="8" r="3.6"/><path d="M5 20a7 7 0 0 1 14 0"/>',
  deals: '<path d="M7 3.5h7l4.5 4.5v12.5H7z"/><path d="M14 3.5V8h4.5"/><path d="M10 12.5h5.5M10 16h3.5"/>',
  forms: '<path d="M7 9V3.5h10V9"/><rect x="3.5" y="9" width="17" height="8" rx="2"/><path d="M7 14h10v6.5H7z"/>',
  approvals: '<path d="M12 3.5 19 6v5.5c0 4.3-3 7.6-7 9-4-1.4-7-4.7-7-9V6z"/><path d="m9 12 2.2 2.2L15.5 10"/>',
  website: '<circle cx="12" cy="12" r="8.5"/><path d="M3.5 12h17M12 3.5c2.4 2.4 3.6 5.2 3.6 8.5s-1.2 6.1-3.6 8.5c-2.4-2.4-3.6-5.2-3.6-8.5S9.6 5.9 12 3.5z"/>',
  lenders: '<path d="M3.5 9.5 12 4l8.5 5.5"/><path d="M5.5 10v7M10 10v7M14 10v7M18.5 10v7"/><path d="M3.5 20h17"/>',
  credit: '<rect x="3" y="5.5" width="18" height="13" rx="2.2"/><path d="M3 10h18M7 15h4"/>',
  assistants: '<path d="M4.5 6.5a2 2 0 0 1 2-2h11a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H11l-4.5 3.5v-3.5h0a2 2 0 0 1-2-2z"/><path d="M12 7.8l.9 1.9 1.9.9-1.9.9-.9 1.9-.9-1.9-1.9-.9 1.9-.9z"/>',
  team: '<circle cx="9" cy="8.5" r="3.2"/><path d="M3.5 19.5a5.5 5.5 0 0 1 11 0"/><circle cx="16.5" cy="9.5" r="2.6"/><path d="M15.5 14.2a4.6 4.6 0 0 1 5 4.8"/>',
  settings: '<path d="M4 7h10M18 7h2M4 17h4M12 17h8"/><circle cx="16" cy="7" r="2"/><circle cx="10" cy="17" r="2"/>',
  title: '<path d="M6 3.5h12v17H6z"/><path d="M9 8h6M9 11.5h6M9 15h3"/>',
  clock: '<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>',
  phone: '<path d="M6.5 3.5h3l1.5 4-2 1.5a11 11 0 0 0 6 6l1.5-2 4 1.5v3a2 2 0 0 1-2 2A16 16 0 0 1 4.5 5.5a2 2 0 0 1 2-2z"/>',
  truck: '<path d="M3.5 6.5h10v9h-10zM13.5 9.5h4l3 3v3h-7"/><circle cx="7" cy="17" r="1.8"/><circle cx="17" cy="17" r="1.8"/>',
  check: '<path d="m5 12.5 4.5 4.5L19 7.5"/>',
  menu: '<path d="M4 7h16M4 12h16M4 17h16"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
};
const icon = k => `<svg class="i" viewBox="0 0 24 24" aria-hidden="true">${ICONS[k] || ''}</svg>`;
const initials = s => String(s || '?').trim().split(/\s+/).slice(0, 2).map(w => w[0]).join('').toUpperCase();
/** 2026-12-19 → Dec 19 (adds the year when it isn't this year). */
function niceDate(iso) {
  if (!iso || !/^\d{4}-\d{2}-\d{2}/.test(iso)) return iso || '';
  const d = new Date(iso.slice(0, 10) + 'T12:00:00');
  const o = { month: 'short', day: 'numeric' };
  if (d.getFullYear() !== new Date().getFullYear()) o.year = 'numeric';
  return d.toLocaleDateString('en-US', o);
}
const slugify = s => String(s || '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '').slice(0, 40);

// ---------- state ----------
const S = { user: null, memberships: [], dealer: null, role: null, data: { vehicles: [], customers: [], deals: [], approvals: [], leads: [] },
  all: { vehicles: [], customers: [], deals: [] }, unsub: [], notices: {} };
const root = $('#app');
const dref = (...p) => F.doc(db, 'dealers', S.dealer.id, ...p);
const dcol = name => F.collection(db, 'dealers', S.dealer.id, name);
const addon = k => S.dealer?.addons?.[k] !== false && !!S.dealer?.addons?.[k];
const isManager = () => ['owner', 'manager'].includes(S.role);
const me = () => S.user.displayName || S.user.email;
const logActivity = (tool, detail) => F.addDoc(dcol('activity'), { at: Date.now(), who: me(), uid: S.user.uid, kind: 'person', tool, detail: String(detail).slice(0, 500) }).catch(() => {});
// S.all has every record, deleted ones included; S.data has only the live ones.
const store = createStore({ S, me, dref, dcol, toast, ask, logActivity, onVehicle: (id, v) => { if (!PHONE) publishSoon(id, v); } }); // the phone sends cars to the public site itself
const byId = store.byId;
const care = () => ({ S, dref, dcol, store, toast, ask, modal, logActivity, uploadPhoto });
/** A message that stays at the top of every page until it's cleared. */
function notice(key, text) {
  if ((S.notices[key] || '') === (text || '')) return;
  if (text) S.notices[key] = text; else delete S.notices[key];
  drawNotices();
}
function drawNotices() {
  const el = $('#notices'); if (!el) return;
  el.innerHTML = Object.values(S.notices).map(t => `<div class="card warn-text" role="alert">${esc(t)}</div>`).join('');
}
const OFFLINE = 'You\'re offline. Keep working: changes are saved on this device and sync when you\'re back online. Don\'t clear this browser until then.';
window.addEventListener('offline', () => notice('net', OFFLINE));
window.addEventListener('online', () => { notice('net', ''); publishWaiting(); });
if (navigator.onLine === false) S.notices.net = OFFLINE;
window.addEventListener('beforeunload', e => { if ($('.modal-back[data-dirty]') || S.formDirty) { e.preventDefault(); e.returnValue = ''; } });
window.addEventListener('unhandledrejection', e => { console.error(e.reason); if (S.dealer) toast('Something didn\'t work: ' + explain(e.reason) + '.', 7000); });
async function leaveApp(opts) {
  try { if (await signOutClean(ask, opts)) location.reload(); } catch (e) { toast('Couldn\'t sign out: ' + explain(e)); }
}

// ---------- sign in ----------
F.onAuthStateChanged(auth, async user => {
  S.unsub.forEach(u => u()); S.unsub = [];
  S.user = user;
  if (!user) { S.dealer = null; DC.watchIdle(0); $$('.modal-back').forEach(m => m.remove()); return signInView(); }
  try { await loadMemberships(); } catch (e) { return troubleView(e); }
  if (!S.memberships.length) return startView();
  const saved = localStorage.getItem('dd.dealer');
  const pick = S.memberships.find(m => m.dealerId === saved) || S.memberships[0];
  await openDealer(pick.dealerId);
});

function troubleView(e) {
  root.innerHTML = gate(`<div class="auth"><h2>Couldn't open Dealer Desk</h2><p>${esc(explain(e))}.</p>
    <div class="actions"><button class="btn left" id="out">Sign out</button><button class="btn primary" id="again">Try again</button></div></div>`);
  $('#again').onclick = () => location.reload(); $('#out').onclick = () => leaveApp();
}

/** Sign-in and setup screens: the lot on the left, the form on the right. */
function gate(formHtml, wide = false) {
  return `<div class="gate">
    <section class="gate-brand">
      <div class="brand">${logo()}<b>Dealer Desk</b></div>
      <h1>Run the whole lot from one desk.</h1>
      <p>Inventory, deals, printed deal packs, your website and your team, together in one place.</p>
      <ul class="gate-facts">
        <li><span class="t-ico">${icon('inventory')}</span>Every car with photos, VIN decode and days on the lot</li>
        <li><span class="t-ico">${icon('deals')}</span>Deal desk with payments and filled-in deal packs</li>
        <li><span class="t-ico">${icon('website')}</span>A website for your lot that sends leads to your CRM</li>
      </ul>
    </section>
    <section class="gate-form ${wide ? 'wide' : ''}">${formHtml}</section>
  </div>`;
}

function signInView(mode = 'in') {
  root.innerHTML = gate(`<div class="auth">
    <h2>${mode === 'in' ? 'Sign in' : 'Create your login'}</h2>
    <p>${mode === 'in' ? 'Welcome back. Sign in to your dealership.' : 'Then start your dealership, or join one that invited you.'}</p>
    <div class="stack">
      <button class="btn" id="google"><svg class="g-logo" viewBox="0 0 24 24" aria-hidden="true"><path fill="#4285F4" d="M23.5 12.3c0-.8-.1-1.6-.2-2.3H12v4.5h6.5a5.6 5.6 0 0 1-2.4 3.6v3h3.9c2.2-2.1 3.5-5.1 3.5-8.8z"/><path fill="#34A853" d="M12 24c3.2 0 6-1.1 7.9-2.9l-3.9-3c-1.1.7-2.4 1.2-4 1.2-3.1 0-5.7-2.1-6.6-4.9h-4v3.1A12 12 0 0 0 12 24z"/><path fill="#FBBC05" d="M5.4 14.4a7.2 7.2 0 0 1 0-4.7V6.6h-4a12 12 0 0 0 0 10.8z"/><path fill="#EA4335" d="M12 4.8c1.7 0 3.3.6 4.5 1.8l3.4-3.4A12 12 0 0 0 1.4 6.6l4 3.1C6.3 6.9 8.9 4.8 12 4.8z"/></svg>Continue with Google</button>
      <div class="or">or with email</div>
      ${mode === 'up' ? '<input id="name" class="input" placeholder="Your name" autocomplete="name">' : ''}
      <input id="email" class="input" type="email" placeholder="Email" autocomplete="email">
      <input id="pw" class="input" type="password" placeholder="Password" autocomplete="${mode === 'in' ? 'current-password' : 'new-password'}">
      <button class="btn primary" id="go">${mode === 'in' ? 'Sign in' : 'Create login'}</button>
      <div class="err" id="err"></div>
      <div class="swap">${mode === 'in'
        ? 'New here? <a href="#" id="swap">Create a login</a><br><a href="#" id="reset">Forgot your password?</a>'
        : 'Already have a login? <a href="#" id="swap">Sign in</a>'}</div>
    </div></div>`);
  const err = m => $('#err').textContent = m;
  const why = sessionStorage.getItem('dd.why'); if (why) { err(why); sessionStorage.removeItem('dd.why'); }
  $('#google').onclick = () => F.signInWithPopup(auth, new F.GoogleAuthProvider()).catch(e => err(explain(e)));
  $('#swap').onclick = e => { e.preventDefault(); signInView(mode === 'in' ? 'up' : 'in'); };
  $('#reset')?.addEventListener('click', e => {
    e.preventDefault();
    F.sendPasswordResetEmail(auth, $('#email').value).then(() => err('Reset email sent.')).catch(x => err(explain(x)));
  });
  $('#go').onclick = async () => {
    try {
      if (mode === 'in') await F.signInWithEmailAndPassword(auth, $('#email').value, $('#pw').value);
      else {
        if ($('#pw').value.length < 8) return err('Use a password with at least 8 characters.');
        const nm = $('#name').value.trim();
        const c = await F.createUserWithEmailAndPassword(auth, $('#email').value, $('#pw').value);
        F.sendEmailVerification(c.user).catch(() => {});
        if (nm) await F.updateProfile(c.user, { displayName: nm });
      }
    } catch (e) { err(explain(e)); }
  };
}

async function loadMemberships() {
  const s = await F.getDocs(F.query(F.collectionGroup(db, 'members'), F.where('uid', '==', S.user.uid)));
  if (!s.docs.length && s.metadata?.fromCache) throw { code: 'unavailable' }; // offline with nothing saved here yet
  S.memberships = s.docs.map(d => d.data());
}

async function myInvite() {
  if (!S.user.email || !S.user.emailVerified) return null;
  const s = await F.getDoc(F.doc(db, 'invites', S.user.email.toLowerCase())).catch(() => null);
  return s?.exists() ? s.data() : null;
}

async function startView() {
  S.starting = true; // live data must not redraw over this screen
  const inv = await myInvite();
  root.innerHTML = gate(`<div class="auth">
    <h2>Welcome${S.user.displayName ? ', ' + esc(S.user.displayName.split(' ')[0]) : ''}</h2>
    ${S.memberships.length ? `<p><a href="#" id="backto">Back to ${esc(S.memberships[0].dealerName || 'your dealership')}</a></p>` : ''}
    ${inv ? `<div class="card" style="margin:14px 0 18px"><b>${esc(inv.dealerName)}</b> invited you to join as ${esc(inv.role)}.
      <div class="actions" style="margin-top:12px"><button class="btn primary" id="join">Join ${esc(inv.dealerName)}</button></div></div>
      <p>Or start your own dealership:</p>` : DC.verifyNote(S.user) + '<p>Set up your dealership. You\'ll be its owner and can invite your team next.</p>'}
    <form class="form" id="f" style="grid-template-columns:1fr 1fr">
      ${field('name', 'Dealership name', '', { wide: true, attrs: 'required' })}
      ${field('phone', 'Phone')}${field('city', 'City')}${field('state', 'State', 'TX')}${field('zip', 'ZIP')}
      ${field('street', 'Street address', '', { wide: true })}
    </form>
    <div class="err" id="err"></div>
    <div class="actions"><button class="btn left" id="out">Sign out</button><button class="btn primary" id="make">Create dealership</button></div>
  </div>`, true);
  $('#out').onclick = () => leaveApp();
  DC.bindVerify(root, () => { S.user = auth.currentUser || S.user; startView(); });
  $('#backto')?.addEventListener('click', e => { e.preventDefault(); openDealer(S.dealer?.id || S.memberships[0].dealerId); });
  $('#join')?.addEventListener('click', async () => {
    try {
      await F.setDoc(F.doc(db, 'dealers', inv.dealerId, 'members', S.user.uid), {
        uid: S.user.uid, email: S.user.email.toLowerCase(), name: S.user.displayName || '', role: inv.role,
        dealerId: inv.dealerId, dealerName: inv.dealerName, joined: Date.now() });
      await F.deleteDoc(F.doc(db, 'invites', S.user.email.toLowerCase()));
      await loadMemberships(); await openDealer(inv.dealerId);
    } catch (e) { $('#err').textContent = 'Couldn\'t join: ' + explain(e) + '.'; }
  });
  busy($('#make'), async () => {
    const v = readForm($('#f'));
    if (!v.name.trim()) return $('#err').textContent = 'Give the dealership a name.';
    try {
      const id = await createDealer(v);
      await loadMemberships(); await openDealer(id);
    } catch (e) { $('#err').textContent = 'Couldn\'t create it: ' + explain(e) + '.'; }
  });
}

async function createDealer(v) {
  const ref = F.doc(F.collection(db, 'dealers'));
  await F.setDoc(ref, {
    name: v.name.trim(), phone: v.phone || '', street: v.street || '', city: v.city || '', state: v.state || '', zip: v.zip || '',
    ownerUid: S.user.uid, created: Date.now(), attentionDays: 60, docFee: 150, taxRate: 6.25,
    addons: { crm: true, website: false, assistants: true, lenders: false }, lenders: {},
  });
  await F.setDoc(F.doc(db, 'dealers', ref.id, 'members', S.user.uid), {
    uid: S.user.uid, email: (S.user.email || '').toLowerCase(), name: S.user.displayName || '', role: 'owner',
    dealerId: ref.id, dealerName: v.name.trim(), joined: Date.now() });
  return ref.id;
}

// ---------- open a dealership and keep its data live ----------
async function openDealer(id) {
  S.starting = false;
  S.unsub.forEach(u => u()); S.unsub = []; S.money = null; // payments and expenses load again with the dealership
  localStorage.setItem('dd.dealer', id);
  const m = S.memberships.find(x => x.dealerId === id);
  S.role = m?.role || 'sales';
  S.all = { vehicles: [], customers: [], deals: [] }; S.data = { ...S.data, vehicles: [], customers: [], deals: [], approvals: [], leads: [] };
  for (const k of Object.keys(S.notices)) if (k !== 'net') delete S.notices[k];
  const trouble = what => e => {
    console.error(what, e);
    notice('load', `Couldn't load ${what}: ${explain(e)}. What you see may be incomplete; reload the page to try again.`);
  };
  const first = new Promise((res, rej) => {
    S.unsub.push(F.onSnapshot(F.doc(db, 'dealers', id), s => { if (!s.exists()) return; S.dealer = { id: s.id, ...s.data() }; DC.watchIdle(S.dealer.idleMinutes, () => leaveApp({ idle: true })); res(); render(); },
      e => { rej(e); if (S.dealer?.id === id) (/permission-denied/.test(e.code || '') ? lostAccess(id) : trouble('your dealership')(e)); }));
  });
  try { await first; } catch (e) { return /permission-denied/.test(e.code || '') ? lostAccess(id) : troubleView(e); }
  // Your own membership: a role change shows right away, and being removed closes the dealership.
  S.unsub.push(F.onSnapshot(F.doc(db, 'dealers', id, 'members', S.user.uid), s => {
    if (!s.exists()) { if (!s.metadata?.fromCache) lostAccess(id); return; }
    if (s.data().role !== S.role) { S.role = s.data().role; render(); }
  }, e => (/permission-denied/.test(e.code || '') ? lostAccess(id) : trouble('your access')(e))));
  for (const name of ['vehicles', 'customers', 'deals']) {
    S.unsub.push(F.onSnapshot(dcol(name), s => { S.all[name] = s.docs.map(d => ({ ...d.data(), id: d.id })); store.refresh(); render(); }, trouble(name === 'vehicles' ? 'your cars' : 'your ' + name)));
  }
  S.unsub.push(F.onSnapshot(F.query(dcol('approvals'), F.orderBy('created', 'desc'), F.limit(100)), s => {
    S.data.approvals = s.docs.map(d => ({ id: d.id, ...d.data() })); render(); }, trouble('approvals')));
  watchLeads();
  if (!location.hash) location.hash = '#/dashboard';
  render();
}
/** Removed from the dealership (or it's gone): close it and clear this device's copy. */
let losing = false;
async function lostAccess(id) {
  if (losing || !S.user) return;
  losing = true;
  const name = S.dealer?.id === id ? S.dealer.name : S.memberships.find(m => m.dealerId === id)?.dealerName;
  S.unsub.forEach(u => u()); S.unsub = []; S.dealer = null; S.all = { vehicles: [], customers: [], deals: [] }; store.refresh();
  $$('.modal-back').forEach(m => m.remove());
  localStorage.removeItem('dd.dealer');
  root.innerHTML = gate(`<div class="auth"><h2>You no longer have access</h2><p>Your access to <b>${esc(name || 'this dealership')}</b> was removed. Ask the owner if that's a mistake.</p>
    <div class="actions"><button class="btn primary" id="go">Continue</button></div></div>`);
  $('#go').onclick = () => location.reload();
  await clearLocal();
}
let leadsUnsub = null;
function watchLeads() {
  leadsUnsub?.(); leadsUnsub = null; S.data.leads = [];
  if (!S.dealer.slug) return;
  leadsUnsub = F.onSnapshot(F.query(F.collection(db, 'sites', S.dealer.slug, 'leads'), F.orderBy('at', 'desc'), F.limit(100)),
    s => { S.data.leads = s.docs.map(d => ({ id: d.id, ...d.data() })); render(); }, () => {});
  S.unsub.push(() => leadsUnsub?.());
}

let lastHash = location.hash;
window.addEventListener('hashchange', () => {
  if (S.formDirty && location.hash !== lastHash) {
    if (!ask('You have settings that aren\'t saved. Leave this page without saving them?')) { history.replaceState(null, '', lastHash || '#/dashboard'); return; }
    S.formDirty = false;
  }
  lastHash = location.hash; render(true);
});
// Typing in a page form (Settings, Website...) isn't thrown away when live data redraws the page.
for (const ev of ['input', 'change']) root.addEventListener(ev, e => { if (e.target.closest('.main form') && !e.target.closest('#ao, [data-skipdirty]')) S.formDirty = true; });

// ---------- page frame ----------
const PAGES = [
  ['dashboard', 'Dashboard'], ['inventory', 'Inventory'], ['customers', 'Customers', 'crm'], ['deals', 'Deals'],
  ['forms', 'Forms'], ['accounts', 'In-house accounts'], ['taxes', 'Taxes'], ['approvals', 'Approvals'], ['website', 'Website', 'website'], ['lenders', 'Lenders', 'lenders'], ['credit', 'Credit', 'credit'],
  ['assistants', 'AI assistants', 'assistants'], ['team', 'Team'], ['settings', 'Settings & add-ons'],
];
let lastRoute = '';
let renderQueued = false;
function render(force) {
  if (!S.dealer || S.starting) return;
  if ((document.querySelector('.modal-back') || S.formDirty) && !force) { renderQueued = true; return; }
  S.formDirty = false; renderQueued = false;
  const route = (location.hash.slice(2) || 'dashboard').split('/');
  const page = route[0];
  const scroll = page === lastRoute ? window.scrollY : 0;
  lastRoute = page;
  const pending = S.data.approvals.filter(a => a.status === 'pending').length;
  const newLeads = S.data.leads.filter(l => !l.handled).length;
  const filterState = keepFilters();
  const groups = [['dashboard', 'inventory', 'customers', 'deals', 'accounts', 'forms'], ['taxes', 'approvals', 'lenders', 'credit', 'team'], ['website', 'assistants'], ['settings']];
  const byKey = Object.fromEntries(PAGES.map(p => [p[0], p]));
  const link = k => {
    const p = byKey[k];
    if (!p || (p[2] && !addon(p[2])) || (k === 'taxes' && !isManager()) || (k === 'accounts' && !TX.hasAccounts(S))) return '';
    const n = k === 'approvals' ? pending : k === 'customers' ? newLeads : 0;
    return `<a href="#/${k}" class="${k === page ? 'on' : ''}" ${k === page ? 'aria-current="page"' : ''}>${icon(k)}<span>${p[1]}</span>${n ? `<span class="badge">${n}</span>` : ''}</a>`;
  };
  const navHtml = groups.map(g => g.map(link).join('')).filter(Boolean).join('<hr>');
  const place = [S.dealer.city, S.dealer.state].filter(Boolean).join(', ');
  root.innerHTML = `<div class="shell">
    <aside class="side" id="side">
      <a class="brand" href="#/dashboard">${logo()}<b>Dealer Desk</b></a>
      <div class="lotcard"><span class="ini">${esc(initials(S.dealer.name))}</span><div>
        ${S.memberships.length > 1 ? `<select id="pick" aria-label="Dealership">${S.memberships.map(m => `<option value="${m.dealerId}" ${m.dealerId === S.dealer.id ? 'selected' : ''}>${esc(m.dealerName)}</option>`).join('')}</select>`
          : `<div class="nm">${esc(S.dealer.name)}</div>`}
        <div class="sub">${esc(place || 'Your dealership')}</div></div></div>
      <nav class="nav">${navHtml}</nav>
      <div class="foot">
        <div class="who"><span class="av">${esc(initials(me()))}</span><div><div class="nm">${esc(me())}</div><div class="sub">${esc(S.role)}</div></div></div>
        <div class="foot-links"><button id="signout">Sign out</button><button id="newdealer">New dealership</button></div>
      </div>
    </aside>
    <main class="main"><div id="notices"></div><div id="main"></div></main></div>`;
  $('#signout').onclick = () => leaveApp();
  $('#newdealer').onclick = () => startView();
  $('#pick')?.addEventListener('change', e => openDealer(e.target.value));
  const main = $('#main');
  drawNotices();
  try { Promise.resolve((VIEWS[page] || VIEWS.dashboard)(main, route.slice(1))).catch(e => pageError(main, e)); } catch (e) { pageError(main, e); }
  restoreFilters(filterState);
  window.scrollTo(0, scroll);
}
function pageError(main, e) {
  console.error(e);
  if (!main.isConnected) return;
  main.innerHTML = head('Something went wrong') + `<div class="card"><p>This page couldn't be shown: ${esc(explain(e))}. Your data is safe.</p><div class="actions" style="justify-content:flex-start"><button class="btn primary" onclick="location.reload()">Reload</button></div></div>`;
}
/** Sorting text that may be missing or not text at all. */
const by = (k, desc) => (a, b) => (desc ? -1 : 1) * String(a?.[k] ?? '').localeCompare(String(b?.[k] ?? ''));
function head(title, buttons = '', sub = '') {
  return `<div class="head"><button class="btn menu-btn" aria-label="Menu" onclick="document.getElementById('side').classList.toggle('open')">${icon('menu')}</button><h1>${esc(title)}</h1>${buttons}${sub ? `<div class="sub">${sub}</div>` : ''}</div>`;
}
// Keep what was typed in search boxes when live data redraws the page.
function keepFilters() {
  const st = {};
  $$('[data-keep]').forEach(el => st[el.dataset.keep] = el.value);
  const a = document.activeElement;
  if (a?.dataset?.keep) st.__focus = a.dataset.keep;
  return st;
}
function restoreFilters(st) {
  if (st.__focus) { const el = $(`[data-keep="${st.__focus}"]`); if (el) { el.focus(); el.setSelectionRange?.(9999, 9999); } }
}
const UI = {};
const ui = (k, d) => UI[k] ?? d;

// ---------- views ----------
const VIEWS = {};

VIEWS.dashboard = main => {
  const days = S.dealer.attentionDays || 60;
  const k = L.summary(S.all, days);
  const waiting = S.data.approvals.filter(a => a.status === 'pending').length;
  const recent = [...S.data.deals].sort(by('date', true)).slice(0, 6);
  const due = S.data.customers.filter(c => c.follow_up && c.follow_up <= L.today() && !['sold', 'lost'].includes(c.status)).slice(0, 8);
  const now = new Date();
  const month = now.toLocaleDateString('en-US', { month: 'long' });
  // Odometer readouts: each digit sits in its own wheel, like the mileage on a dash.
  const odo = (str, pad = 0) => {
    const t = String(str).padStart(pad, '0');
    let lead = true;
    return `<div class="odo" aria-hidden="true">${[...t].map((ch, i) => {
      if (!/\d/.test(ch)) return `<i>${esc(ch)}</i>`;
      const last = i === t.length - 1;
      const zero = lead && ch === '0' && pad && !last; if (ch !== '0') lead = false;
      return `<span class="${zero ? 'zero' : ''}">${ch}</span>`;
    }).join('')}</div>`;
  };
  // Gauge: average days on the lot for cars in stock, against the attention limit.
  const open = S.data.vehicles.filter(v => v.status !== 'sold');
  const avg = open.length ? Math.round(open.reduce((s, v) => s + L.daysInStock(v), 0) / open.length) : 0;
  const max = Math.max(days * 1.5, 30);
  const ang = f => Math.PI * (1 - Math.min(1, Math.max(0, f)));
  const pt = (f, r) => [100 + r * Math.cos(ang(f)), 100 - r * Math.sin(ang(f))];
  const arc = (f0, f1, r) => { const [x0, y0] = pt(f0, r), [x1, y1] = pt(f1, r); return `M${x0.toFixed(1)} ${y0.toFixed(1)}A${r} ${r} 0 0 1 ${x1.toFixed(1)} ${y1.toFixed(1)}`; };
  const fWarn = (days * .5) / max, fBad = days / max;
  const [nx, ny] = pt(avg / max, 64);
  const ticks = Array.from({ length: 11 }, (_, i) => { const [a, b] = pt(i / 10, 84), [c, d] = pt(i / 10, i % 5 ? 79 : 74); return `<path d="M${a.toFixed(1)} ${b.toFixed(1)}L${c.toFixed(1)} ${d.toFixed(1)}" stroke="#5F6873" stroke-width="${i % 5 ? 1.5 : 2.2}"/>`; }).join('');
  const gauge = `<svg viewBox="0 0 200 164" role="img" aria-label="Cars average ${avg} days on the lot">
      <path d="${arc(0, 1, 92)}" stroke="#2E333B" stroke-width="10" fill="none" stroke-linecap="round"/>
      <path d="${arc(0, fWarn, 92)}" stroke="#3FAF77" stroke-width="10" fill="none" stroke-linecap="round"/>
      <path d="${arc(fWarn, fBad, 92)}" stroke="#FFC627" stroke-width="10" fill="none"/>
      <path d="${arc(fBad, 1, 92)}" stroke="#E5574B" stroke-width="10" fill="none" stroke-linecap="round"/>
      ${ticks}
      <path d="M100 100L${nx.toFixed(1)} ${ny.toFixed(1)}" stroke="#fff" stroke-width="3" stroke-linecap="round"/>
      <circle cx="100" cy="100" r="7" fill="#fff"/><circle cx="100" cy="100" r="3" fill="#1B1E23"/>
      <text x="100" y="142" text-anchor="middle" class="g-num">${avg}</text>
      <text x="100" y="161" text-anchor="middle" class="g-cap">average days on the lot</text>
    </svg>`;
  const todo = [
    ['deals/pending', 'deals', 'Pending deals', k.pendingDeals, 'hot'],
    ['deals/in_transit', 'truck', 'Contracts in transit', k.contractsInTransit, 'hot'],
    ['approvals', 'approvals', 'Waiting for your approval', waiting, 'hot'],
    ['inventory/missing', 'title', 'Missing titles', k.missingTitles, 'bad'],
    ['inventory/attention', 'clock', 'Cars needing attention', k.needsAttention, 'hot'],
    ...(addon('crm') ? [['customers/due', 'phone', 'Follow-ups due', k.followUpsDue, 'hot'], ['customers/lead', 'customers', 'Open leads', k.openLeads, '']] : []),
  ];
  // Tax dates in the next two weeks, and titles to file this week (or already late).
  const taxSoon = isManager() ? TX.upcoming(S.dealer).slice(0, 3) : [];
  const titlesDue = T.titleDeadlines(S.all).filter(t => t.late || t.due <= T.addDays(L.today(), 7));
  if (titlesDue.length) todo.unshift([isManager() ? 'taxes' : 'deals/sold', 'title', titlesDue.some(t => t.late) ? 'Titles to file, some are late' : 'Titles to file this week', titlesDue.length, 'bad']);
  const behind = TX.hasAccounts(S) ? TX.pastDue(taxCtx()).length : 0;
  if (behind) todo.unshift(['accounts', 'phone', 'In-house customers behind on payments', behind, 'bad']);
  const needBackup = S.role === 'owner' && R.backupDue(S.dealer, S.all.vehicles.length + S.all.customers.length + S.all.deals.length > 0);
  const anyTodo = needBackup || taxSoon.length || todo.some(t => t[3] > 0);
  main.innerHTML = `<div class="head mob"><button class="btn menu-btn" aria-label="Menu" onclick="document.getElementById('side').classList.toggle('open')">${icon('menu')}</button><span class="mob-brand">${logo('#1B1E23')}<b>Dealer Desk</b></span></div>
    <section class="cluster" aria-label="Today at ${esc(S.dealer.name)}">
      <div class="cl-intro">
        <div class="cl-date">${now.toLocaleDateString('en-US', { weekday: 'long', month: 'long', day: 'numeric' })}</div>
        <h1 class="cl-name">${esc(S.dealer.name)}</h1>
        <div class="cl-actions"><button class="btn" id="nd">${icon('plus')}New deal</button><button class="btn ghost" id="nv">Add car</button></div>
      </div>
      <div class="readout" data-go="deals/sold" title="See sold deals">
        ${odo(k.soldThisMonth, 3)}
        <div class="lbl"><b>${k.soldThisMonth} ${k.soldThisMonth === 1 ? 'car' : 'cars'} sold</b> in ${month}</div>
      </div>
      <div class="readout" data-go="deals/sold" title="See sold deals">
        ${odo(money0(k.grossThisMonth))}
        <div class="lbl"><b>Front gross</b> in ${month}</div>
      </div>
      <div class="gauge" data-go="inventory" title="See inventory">
        ${gauge}
        <div class="lbl"><b>${k.activeInventory} ${k.activeInventory === 1 ? 'car' : 'cars'} in stock</b>${k.needsAttention ? `, ${k.needsAttention} ${k.needsAttention === 1 ? 'needs' : 'need'} attention` : ''}</div>
      </div>
    </section>
    <div class="dash">
      <div class="card"><h2>Needs you today</h2>
        <ul class="todo">${todo.map(([href, ic, label, n, tone]) => `<li class="${n ? tone : 'calm'}"><a href="#/${href}"><span class="t-ico">${icon(ic)}</span><span class="t-txt">${label}</span><span class="t-n">${n}</span></a></li>`).join('')}
          ${taxSoon.map(t => `<li class="hot"><a href="#/taxes"><span class="t-ico">${icon('taxes')}</span><span class="t-txt">${esc(t.title)}, due ${esc(niceDate(t.due))}</span></a></li>`).join('')}
          ${needBackup ? `<li class="hot" id="bkdue"><a href="#/settings"><span class="t-ico">${icon('check')}</span><span class="t-txt">${S.dealer.lastBackup ? 'Last backup was ' + Math.floor((Date.now() - S.dealer.lastBackup) / 864e5) + ' days ago. Save a new one' : 'Save your first backup'}</span></a></li>` : ''}</ul>
        ${anyTodo ? '' : `<div class="allclear">${icon('check')}Nothing waiting. The lot is in good shape.</div>`}
      </div>
      <div class="dash-side">
        <div class="card"><h2>Latest deals <a class="more" href="#/deals">All deals</a></h2>${recent.length ? `<table><tbody>${recent.map(d => dealRow(d, true)).join('')}</tbody></table>` : '<div class="empty">No deals yet. Start one with New deal.</div>'}</div>
        ${addon('crm') ? `<div class="card"><h2>Follow-ups due <a class="more" href="#/customers/due">All follow-ups</a></h2>${due.length ? `<table><tbody>${due.map(c => `<tr class="click" data-c="${c.id}"><td><b>${esc(L.customerName(c))}</b></td><td class="muted" style="white-space:normal">${esc(c.follow_up_note || '')}</td><td class="num">${esc(niceDate(c.follow_up))}</td></tr>`).join('')}</tbody></table>` : '<div class="empty">No calls to make today.</div>'}</div>`
          : '<div class="card"><h2>Getting started</h2><p class="muted">Add your cars, then work deals. Turn on add-ons like the CRM, your website and AI assistants in Settings & add-ons.</p></div>'}
      </div>
    </div>`;
  $('#nd').onclick = () => dealForm();
  $('#nv').onclick = () => vehicleForm();
  $$('[data-go]', main).forEach(el => el.onclick = () => location.hash = '#/' + el.dataset.go);
  $$('[data-d]', main).forEach(r => r.onclick = () => dealForm(S.data.deals.find(d => d.id === r.dataset.d)));
  $$('[data-c]', main).forEach(r => r.onclick = () => customerForm(S.data.customers.find(c => c.id === r.dataset.c)));
};

// ----- taxes -----
const taxCtx = () => ({ S, dref, dcol, store, toast, ask, modal, field, readForm, busy, head, me, logActivity, saveSettings, nextStock, redraw: () => { if (/^#\/(taxes|accounts|dashboard|$)/.test(location.hash || '#/')) render(); },
  openDeal: id => { if (PHONE) return PHONE.open('deal', id); const d = byId('deals', id); if (d) dealForm(d); } });
VIEWS.taxes = (main, route) => TX.view(taxCtx(), main, route);
VIEWS.accounts = main => TX.accounts(taxCtx(), main);

// ----- inventory -----
VIEWS.inventory = (main, [preset]) => {
  if (preset && UI.invPreset !== preset) { UI.invPreset = preset; UI.invStatus = preset === 'sold' ? 'sold' : 'open'; UI.invFlag = preset; }
  const status = ui('invStatus', 'open'), flag = ui('invFlag', ''), q = (ui('invQ', '')).toLowerCase();
  const days = S.dealer.attentionDays || 60;
  const rows = S.data.vehicles.filter(v => (status === 'all' || (status === 'open' ? v.status !== 'sold' : v.status === status))
    && (flag !== 'attention' || L.attentionReason(v, days)) && (flag !== 'missing' || v.title === 'missing')
    && (!q || [v.stock, v.vin, v.year, v.make, v.model, v.trim, v.color].join(' ').toLowerCase().includes(q)))
    .sort(by('acquired'));
  main.innerHTML = head('Inventory', `<button class="btn primary" id="add">Add car</button>`) + `
    <div class="filters">
      <input data-keep="invQ" id="q" placeholder="Search stock, VIN, make, model, color" value="${esc(ui('invQ', ''))}">
      <div class="seg">${[['open', 'In stock'], ['pending', 'Pending'], ['sold', 'Sold'], ['all', 'All']].map(([k, t]) => `<button data-s="${k}" class="${status === k ? 'on' : ''}">${t}</button>`).join('')}</div>
      <select id="flag"><option value="">Every car</option><option value="attention" ${flag === 'attention' ? 'selected' : ''}>Needs attention</option><option value="missing" ${flag === 'missing' ? 'selected' : ''}>Missing title</option></select>
    </div>
    <div class="table-wrap"><table><thead><tr><th>Stock</th><th>Vehicle</th><th class="num">Miles</th><th class="num">Price</th><th class="num">Cost + recon</th><th class="num">Days</th><th>Status</th><th>Title</th></tr></thead>
    <tbody>${rows.map(v => {
      const why = L.attentionReason(v, days);
      return `<tr class="click" data-v="${v.id}"><td>${v.stock ? `<span class="tag">${esc(v.stock)}</span>` : ''}</td><td class="veh"><div class="vcell">${v.photos?.length ? `<img class="thumb" src="${esc(photoSrc(v.photos[0]))}" alt="">` : `<span class="thumb none">${icon('inventory')}</span>`}<div><b>${esc(L.vehicleName(v))}</b>${v.color ? `<div class="muted small">${esc(v.color)}</div>` : ''}${v.vin ? `<div class="vin">${esc(v.vin)}</div>` : ''}${why ? `<div class="warn-text">${esc(why)}</div>` : ''}</div></div></td><td class="num">${(Number(v.miles) || 0).toLocaleString()}</td><td class="num">${money0(v.price)}</td>
        <td class="num">${money0((+v.cost || 0) + (+v.recon || 0))}</td><td class="num">${L.daysInStock(v)}</td><td>${pill(L.VEHICLE_STATUS, v.status)}</td><td>${pill(L.TITLE, v.title)}</td></tr>`;
    }).join('')}</tbody></table>${rows.length ? '' : '<div class="empty">No cars here.</div>'}</div>`;
  $('#add').onclick = () => vehicleForm();
  $('#q').oninput = e => { UI.invQ = e.target.value; render(true); };
  $$('[data-s]', main).forEach(b => b.onclick = () => { UI.invStatus = b.dataset.s; render(true); });
  $('#flag').onchange = e => { UI.invFlag = e.target.value; render(true); };
  $$('[data-v]', main).forEach(r => r.onclick = () => vehicleForm(S.data.vehicles.find(v => v.id === r.dataset.v)));
};

function vehicleForm(v = null) {
  const x = v || { status: 'available', title: 'in_hand', acquired: L.today(), warranty: 'as_is', stock: nextStock() };
  const carId = v?.id || F.doc(dcol('vehicles')).id;
  let photos = Array.isArray(x.photos) ? [...x.photos] : [];
  const removed = [];
  const deals = v ? S.data.deals.filter(d => d.vehicle_id === v.id) : [];
  modal(`<h2>${v ? esc(L.vehicleName(v)) : 'Add a car'}</h2>
    <form class="form" id="vf">
      ${field('vin', 'VIN', x.vin, { attrs: 'maxlength="17" style="text-transform:uppercase"' })}
      <div style="display:flex;align-items:flex-end"><button type="button" class="btn" id="decode">Decode VIN</button></div>
      ${field('stock', 'Stock #', x.stock)}${field('year', 'Year', x.year, { type: 'number' })}${field('make', 'Make', x.make)}${field('model', 'Model', x.model)}
      ${field('trim', 'Trim', x.trim)}${field('body', 'Body', x.body)}${field('engine', 'Engine', x.engine)}${field('color', 'Exterior color', x.color)}
      ${field('int_color', 'Interior color', x.int_color)}${field('miles', 'Miles', x.miles, { type: 'number' })}${field('condition', 'Condition', x.condition || '', { options: L.CONDITION })}
      ${field('status', 'Status', x.status, { options: L.VEHICLE_STATUS })}${field('sale_type', 'Sell as', x.sale_type || 'retail', { options: L.SALE_TYPE })}${field('location', 'Location on the lot', x.location)}
      <div class="f wide sec">Price</div>
      ${field('price', 'Asking price', x.price, { type: 'number' })}${field('special_price', 'Special price', x.special_price, { type: 'number' })}
      ${field('msrp', 'MSRP', x.msrp, { type: 'number' })}${field('min_down', 'Minimum down', x.min_down, { type: 'number' })}
      <div class="f wide sec">Cost</div>
      ${field('cost', 'Purchase cost', x.cost, { type: 'number' })}${field('recon', 'Recon and repairs', x.recon, { type: 'number' })}
      ${field('pack', 'Lot pack', x.pack, { type: 'number' })}${field('write_down', 'Write-down', x.write_down, { type: 'number' })}
      <div class="f wide" id="costline"></div>
      <div class="f wide sec">Title and paperwork</div>
      ${field('title', 'Title', x.title, { options: L.TITLE })}${field('brand', 'Title brand', x.brand || '', { options: L.BRAND })}
      ${field('warranty', 'Warranty', x.warranty, { options: L.WARRANTY })}${field('inspection', 'State inspection', x.inspection || '', { options: L.INSPECTION })}
      ${field('key_code', 'Key code', x.key_code)}${field('sold_date', 'Sold date', x.sold_date, { type: 'date' })}
      <div class="f wide sec">Bought from</div>
      ${field('acquired', 'Date bought', x.acquired, { type: 'date' })}${field('source', 'Source', x.source || '', { options: L.SOURCE })}${field('pay_method', 'Paid by (check #, wire, floor plan)', x.pay_method)}
      ${field('seller_name', 'Seller or auction', x.seller_name)}${field('seller_phone', 'Seller phone', x.seller_phone, { type: 'tel' })}
      ${field('seller_address', 'Seller address', x.seller_address, { wide: true })}
      ${field('notes', 'Notes', x.notes, { type: 'textarea', wide: true })}
    </form>
    <div class="warn-text" id="vinmsg"></div>
    <h3>Photos</h3><div class="photos" id="ph"></div>
    <div class="actions" style="justify-content:flex-start;margin-top:8px">
      <label class="btn">Upload photos<input type="file" id="pf" accept="image/*" multiple hidden></label>
      <button type="button" class="btn" id="dbx">From Dropbox</button><button type="button" class="btn" id="gdrive">From Google Drive</button>
      <span class="muted" id="phmsg" style="align-self:center;font-size:12px">On a phone, Upload photos also opens Google Drive, Dropbox, OneDrive and iCloud.</span></div>
    ${deals.length ? `<h3>Deals</h3><table><tbody>${deals.map(d => dealRow(d, true)).join('')}</tbody></table>` : ''}
    ${v?.updated_by ? `<p class="muted" style="font-size:12px">Last changed by ${esc(v.updated_by)}</p>` : ''}
    <div class="actions">${v && isManager() ? '<button class="btn danger left" id="del">Delete</button>' : ''}<button class="btn" id="carforms">Print</button>${v ? '<button class="btn" id="deal">Start a deal</button>' : ''}
      <button class="btn" data-close>Cancel</button><button class="btn primary" id="save">Save</button></div>`, (el, close, leave) => {
    const f = $('#vf', el);
    // Sales staff see costs but only managers change them on a car that's already in.
    if (v && !isManager()) for (const k of L.COST_FIELDS) if (f[k]) { f[k].readOnly = true; f[k].title = 'Only a manager can change this'; }
    const drawPhotos = () => {
      $('#ph', el).innerHTML = photos.map((p, i) => `<div class="ph"><img src="${esc(photoSrc(p))}" alt=""><button type="button" data-rmph="${i}" title="Remove">×</button>${i === 0 ? '<span>Main</span>' : `<button type="button" class="main" data-main="${i}">Make main</button>`}</div>`).join('') || '<p class="muted">No photos yet.</p>';
      $$('[data-rmph]', el).forEach(b => b.onclick = () => { removed.push(...photos.splice(+b.dataset.rmph, 1)); el.dataset.dirty = '1'; drawPhotos(); });
      $$('[data-main]', el).forEach(b => b.onclick = () => { const [p] = photos.splice(+b.dataset.main, 1); photos.unshift(p); el.dataset.dirty = '1'; drawPhotos(); });
    };
    drawPhotos();
    const addFiles = async files => {
      const msg = $('#phmsg', el);
      let i = 0;
      for (const file of files) {
        if (photos.length >= MAX_PHOTOS) { msg.textContent = `A car can have up to ${MAX_PHOTOS} photos.`; return; }
        msg.textContent = `Uploading ${++i} of ${files.length}…`;
        try { photos.push(await uploadPhoto(carId, file, photos.length > 0)); el.dataset.dirty = '1'; drawPhotos(); }
        catch (e) { msg.textContent = 'Couldn\'t upload a photo: ' + explain(e); return; }
      }
      msg.textContent = files.length + (files.length === 1 ? ' photo added. ' : ' photos added. ') + 'Save the car to keep them.';
    };
    $('#pf', el).onchange = e => addFiles([...e.target.files]);
    $('#dbx', el).onclick = () => pickDropbox(addFiles);
    $('#gdrive', el).onclick = () => pickGoogleDrive(addFiles);
    const costLine = () => {
      const v = readForm(f), total = (+v.cost || 0) + (+v.recon || 0) + (+v.pack || 0), price = +v.special_price > 0 ? +v.special_price : +v.price || 0;
      $('#costline', el).innerHTML = total || price ? `<span class="muted">Total cost <b>${money(total)}</b>${price ? ` · Price ${money(price)} · Potential profit <b>${money(price - total)}</b>` : ''}${+S.dealer.docFee ? ` · All-in with doc fee ${money(price + (+S.dealer.docFee))}` : ''}</span>` : '';
    };
    f.addEventListener('input', costLine); costLine();
    const check = () => { const p = f.vin.value ? L.vinProblem(f.vin.value.toUpperCase()) : ''; $('#vinmsg', el).textContent = p; };
    f.vin.oninput = check; check();
    $('#decode', el).onclick = async () => {
      const vin = f.vin.value.toUpperCase().replace(/[^A-Z0-9]/g, '');
      $('#vinmsg', el).textContent = 'Looking up…';
      try {
        const r = await L.decodeVin(vin);
        for (const k of ['year', 'make', 'model', 'trim', 'body', 'engine']) if (r[k]) f[k].value = r[k];
        $('#vinmsg', el).textContent = r.error ? 'NHTSA: ' + r.error : L.vinProblem(vin);
      } catch (e) { $('#vinmsg', el).textContent = 'Couldn\'t reach the VIN database: ' + e.message; }
    };
    busy($('#save', el), async () => {
      const raw = readForm(f), data = L.clean(L.VEHICLE_FIELDS, raw);
      const bad = L.badNumbers(L.VEHICLE_FIELDS, raw);
      if (bad.length) return toast(bad.join('. ') + '.');
      if (!data.vin && !data.make && !data.model) return toast('Add a VIN, or the make and model');
      if (data.status === 'sold' && !data.sold_date) data.sold_date = L.today();
      if (data.status !== 'sold' && data.sold_date) data.sold_date = '';
      const held = v && R.dealsUsing(S.data.deals, 'vehicles', v.id)[0];
      const warn = !v || data.vin !== v.vin || data.stock !== v.stock ? R.vehicleWarnings(data, carId, S.data.vehicles) : [];
      if (held && data.status !== v.status) warn.push(`This car is on deal #${held.deal_no || ''} (${L.STAGE[held.stage]}). Changing its status here doesn't change the deal.`);
      if (!okWith(warn)) return;
      if (photos.length || v?.photos?.length) data.photos = await bigMain(photos);
      const r = await store.save('vehicles', carId, data, { base: v, isNew: !v });
      if (r.changes.photos) removed.forEach(dropPhoto);
      close(); if (r.state !== 'queued') toast(r.state === 'same' ? 'Nothing changed' : 'Car saved');
    });
    busy($('#del', el), async () => {
      const on = R.dealsUsing(S.data.deals, 'vehicles', v.id);
      if (!ask((on.length ? `This car is on ${on.map(d => `deal #${d.deal_no || ''} (${L.STAGE[d.stage] || d.stage})`).join(' and ')}. The deal stays, with this car on it, but the car leaves your inventory.\n\n` : '')
        + 'Delete this car? You can bring it back from Settings, Recently deleted.')) return;
      await store.remove('vehicles', v.id); unpublish(v.id).catch(() => {}); close(); toast('Car deleted');
    }, 'delete it');
    $('#deal', el)?.addEventListener('click', () => { if (leave()) dealForm(null, { vehicle_id: v.id, price: v.price }); });
    $('#carforms', el).onclick = () => carForms({ ...(v || {}), ...L.clean(L.VEHICLE_FIELDS, readForm(f)) });
  });
}
const formButton = k => `<button class="btn" data-form="${k}"><b>${esc(FM.formName(k))}</b><span>${esc(FM.formNote(k))}</span></button>`;
// Forms made from a car alone: window sticker, hang tags, Buyers Guide, purchase order, title brand notice.
function carForms(car) {
  const keys = ['window_sticker', 'hang_tag', 'buyers_guide', 'buyers_guide_es', 'purchase_order', 'tx_certcopy', 'tx_sof', ...(car.brand ? ['brand_sign', 'tx_rebuilt', 'tx_salvage_title'] : [])];
  modal(`<h2>Print for ${esc(L.vehicleName(car))}</h2>
    <div class="formlist">${keys.map(formButton).join('')}</div>
    <div class="actions"><button class="btn" data-close>Close</button></div>`, (el, close) => {
    $$('[data-form]', el).forEach(b => b.onclick = () => {
      const x = FM.context({ vehicle: car, dealer: S.dealer });
      close();
      FM.show(FM.formName(b.dataset.form) + ' · ' + L.vehicleName(car), FM.build(b.dataset.form, x));
    });
  });
}
const NEED_NOTE = { ...Object.fromEntries(FM.OWN.map(k => [k, 'Add your PDF on the deal, under Paperwork'])), cash_bos: 'For a cash deal', purchase_agreement: 'For a cash deal', tx_poa_co: 'Add a co-buyer to the deal', tx_poa_trade: 'Add a trade-in', tx_vtn_trade: 'Add a trade-in', odometer_trade: 'Add a trade-in',
  trade_payoff: 'Add a trade payoff', brand_ack: 'Car has no title brand', tx_rebuilt: 'Car has no title brand', tx_survivor: 'Add a co-buyer to the deal', cosigner_notice: 'Add the cosigner to the deal as co-buyer', tx_salvage_ack: 'For a car with a salvage title',
  tx_14312: 'For a buyer taking the car out of Texas', tx_14313: 'For a sale to another dealer', trade_equity: 'For a financed deal with a trade-in' };
/** Shows forms to print, with the deal's own PDFs in their places. */
async function showForms(title, keys, x, name) {
  try { x = await PP.ready(papersCtx(), keys, x); } catch (e) { toast('Not printed: ' + explain(e), 9000); return false; }
  FM.show(title, FM.buildMany(keys, x, name));
  return true;
}
const papersCtx = () => ({ dref, dcol, store, me, toast });
/** Prints a pack from a deal and keeps it in the deal's jacket. */
async function printPack(deal, x, pk) {
  const keys = FM.packItems(pk.items, x, pk.mine);
  if (!keys.length) { toast(`None of the forms in "${pk.name}" fit this deal`); return false; }
  const left = FM.ownMissing(keys, x.d);
  if (left.length && !ask(`Still to add: ${left.map(k => FM.ownShort[k]).join(', ')}.\n\nPrint the rest without ${left.length === 1 ? 'it' : 'them'}?`)) return false;
  if (!await showForms(pk.name + (deal.deal_no ? ' · Deal #' + deal.deal_no : ''), keys, x, pk.name)) return false;
  toJacket(deal, FM.jacketEntry(x, keys, pk.name, me()));
  logActivity('print forms', 'deal ' + (deal.deal_no || ''));
  return true;
}
const dealContext = (deal, payments = []) => FM.context({ deal, vehicle: byId('vehicles', deal.vehicle_id) || {}, customer: byId('customers', deal.customer_id) || {}, cobuyer: byId('customers', deal.cobuyer_id), dealer: S.dealer, payments });
/** What was really received on a deal, once. */
const paidOn = id => !id ? Promise.resolve([]) : new Promise(done => { let stop = null, over = false; stop = F.onSnapshot(F.query(dcol('payments'), F.where('deal_id', '==', id)), s => { over = true; stop?.(); done(s.docs.map(q => ({ ...q.data(), id: q.id }))); }, () => done([])); if (over) stop(); });
const savePackList = list => saveSettings({ packs: list, packsV: FM.PACKS_V }, 'Pack saved');
/** Adds a pack, or puts a changed one back in its place. */
const keepPack = pk => { const l = FM.packsOf(S.dealer), i = l.findIndex(o => o.id === pk.id); i < 0 ? l.push(pk) : l[i] = pk; return savePackList(l); };
// Print screen for a deal: a whole pack, or single forms.
function printDialog(deal, startTab = 'packs', startPack = '') {
  const car = byId('vehicles', deal.vehicle_id) || {};
  const cust = byId('customers', deal.customer_id) || {};
  const co = byId('customers', deal.cobuyer_id);
  let x = dealContext(deal);
  const tail = deal.deal_no ? ' · Deal #' + deal.deal_no : '';
  const checkNow = () => CP.check({ deal, vehicle: car, customer: cust, cobuyer: co, dealer: S.dealer, cash: T.cashWatch(S.all, x.pays)[0]?.total || 0 });
  let checks = checkNow(); const fixes = checks.filter(c => c.state === 'fix').length;
  const best = FM.packFor(S.dealer, deal, car);
  const packs = FM.packsOf(S.dealer).sort((p, q) => (q.id === best?.id) - (p.id === best?.id) || !!q.mine - !!p.mine);
  const jacket = () => FM.jacketOf(byId('deals', deal.id));
  const offered = FM.dealForms(deal, car);
  const picked = [];
  let packOn = packs.some(p => p.id === startPack) ? startPack : best?.id;
  let tab = startTab, q = '', cat = '';
  modal(`<h2>Print · ${esc(L.customerName(cust))}${co ? ' and ' + esc(L.customerName(co)) : ''}</h2>
    <p class="muted" style="margin-top:-4px">${esc(L.vehicleName(car))}${tail}. Filled in from the deal, the car, the buyer and your dealership. Signature lines stay blank.</p>
    <div class="seg" id="ptabs" style="margin-bottom:12px"><button data-t="packs" class="on">Packs</button><button data-t="lib">Single forms</button><button data-t="check">Paperwork check${fixes ? ` <span class="badge">${fixes}</span>` : ''}</button>${deal.id ? '<button data-t="jacket" id="jtab">Deal jacket</button>' : ''}</div>
    <div id="pbody"></div>
    <div class="actions">${S.role === 'owner' ? '<button class="btn left" id="mkpack">Make my own pack</button>' : ''}<button class="btn" data-close>Close</button><button class="btn primary" id="go">Print</button></div>`, (el, close) => {
    const body = $('#pbody', el);
    // Receipts print what was really received, so the deal's payments load first.
    if (deal.id) {
      const stop = F.onSnapshot(F.query(dcol('payments'), F.where('deal_id', '==', deal.id)), s => { if (!el.isConnected) return stop(); x = { ...x, pays: s.docs.map(q => ({ ...q.data(), id: q.id })) }; checks = checkNow(); draw(); }, () => {});
      S.unsub.push(() => stop());
    }
    const draw = () => {
      $$('#ptabs button', el).forEach(b => b.classList.toggle('on', b.dataset.t === tab));
      if ($('#mkpack', el)) { $('#mkpack', el).style.display = tab === 'packs' || tab === 'lib' ? '' : 'none'; $('#mkpack', el).textContent = tab === 'lib' && picked.length ? `Save ${picked.length === 1 ? 'this form' : 'these ' + picked.length + ' forms'} as a pack` : 'Make my own pack'; }
      $('#go', el).style.display = tab === 'check' || tab === 'jacket' ? 'none' : '';
      if ($('#jtab', el)) $('#jtab', el).textContent = 'Deal jacket' + (jacket().length ? ' ' + jacket().length : '');
      if (tab === 'check') {
        const inPack = new Set(packs.filter(pk => pk.id === packOn).flatMap(pk => FM.packItems(pk.items, x, pk.mine))), own = { bill_of_sale: 'own_bos', odometer: 'own_odo' }, has = id => inPack.has(id) || (id === 'buyers_guide' && inPack.has('buyers_guide_dd')) || (inPack.has(own[id]) && !!FM.ownPaper(x.d, own[id]));
        const tag = c => c.state === 'fix' ? '<span class="pill missing">Fix</span>' : c.state === 'ok' ? '<span class="pill sold">Done</span>' : c.state === 'todo' ? '<span class="pill">To do</span>' : inPack.has(own[c.id]) && !has(c.id) ? '<span class="pill pending">Add your PDF</span>' : has(c.id) ? '<span class="pill sold">In the pack</span>' : '<span class="pill pending">Not in the pack</span>';
        body.innerHTML = `<p class="muted">What a Texas deal like this usually needs. Read from the state and federal rules on December 27, 2026. It's a checklist, not legal advice.</p>` + ['Fix first', 'Prints from Dealer Desk', 'Done outside Dealer Desk'].map(g => { const l = checks.filter(c => c.group === g); return l.length ? `<div class="pcat">${g}</div>${l.map(c => `<div class="prow"><div style="flex:1"><b>${esc(c.title)}</b><div class="muted" style="font-size:13px">${esc(c.note)}${c.rule ? ` <span style="white-space:nowrap">(${esc(c.rule)})</span>` : ''}</div></div>${tag(c)}</div>`).join('')}` : ''; }).join('');
      } else if (tab === 'jacket') {
        const list = jacket();
        body.innerHTML = `<p class="muted">Each pack you print from this deal is kept here with the details it was printed with. Keep the signed papers too.</p><div class="plist">${list.map(e => `<div class="prow"><div style="flex:1"><b>${esc(e.name)}</b><div class="muted" style="font-size:13px">${esc(new Date(e.at).toLocaleString('en-US', { dateStyle: 'medium', timeStyle: 'short' }))}${e.by ? ' · ' + esc(e.by) : ''} · ${e.items.length} forms${e.ed !== FM.EDITION ? ' · wording of some forms has changed since' : ''}</div></div>
          ${isManager() ? `<button type="button" class="linkbtn" data-jd="${esc(e.id)}">Remove</button>` : ''}<button type="button" class="btn small" data-jo="${esc(e.id)}">Open</button></div>`).join('') || '<div class="empty">Nothing here yet. Print a pack and it is saved here.</div>'}</div>`;
        $$('[data-jo]', body).forEach(b => b.onclick = async () => { const e = list.find(y => y.id === b.dataset.jo); if (await showForms(e.name + tail, e.items, FM.jacketContext(e), e.name)) close(); });
        $$('[data-jd]', body).forEach(b => b.onclick = async () => {
          const e = list.find(y => y.id === b.dataset.jd);
          if (!ask(`Remove "${e.name}" from this deal's jacket? This can't be undone. The deal itself stays.`)) return;
          try { await store.jacket(deal.id, e.id, null); const has = byId('deals', deal.id) || deal; await PP.tidy(papersCtx(), { ...has, jacket: { ...has.jacket, [e.id]: null } }, Object.values(e.deal.papers || {}).filter(Boolean)); toast('Removed from the deal jacket'); draw(); } catch (err) { toast("It wasn't removed: " + explain(err)); }
        });
      } else if (tab === 'packs') {
        body.innerHTML = `<div class="plist">${packs.map(pk => {
          const items = FM.packItems(pk.items, x, pk.mine), left = pk.items.filter(k => !items.includes(k));
          return `<div class="prow"><label class="check"><input type="radio" name="pk" data-pk="${esc(pk.id)}" ${pk.id === packOn ? 'checked' : ''}><div><b>${esc(pk.name)}</b><span>${items.length} form${items.length === 1 ? '' : 's'}${pk.lender ? ' · ' + esc(pk.lender) : ''}</span></div></label>
            ${pk.id === best?.id ? '<span class="pill sold">Fits this deal</span>' : ''}${pk.mine ? '<span class="pill">My pack</span>' : ''}<button type="button" class="linkbtn" data-show>What's in it</button>
            ${pk.mine && S.role === 'owner' ? `<button type="button" class="linkbtn" data-ped="${esc(pk.id)}">Edit</button><button type="button" class="linkbtn" data-prm="${esc(pk.id)}">Delete</button>` : ''}
            <ol hidden>${items.map(k => `<li>${esc(FM.formName(k))}${FM.ownMissing([k], x.d).length ? ' <span class="pill pending">Not added</span>' : ''}</li>`).join('')}</ol>${pk.mine && left.length ? `<div class="muted" style="flex-basis:100%;font-size:12.5px">Not for this deal, so left out: ${left.map(k => esc(FM.formName(k))).join(', ')}</div>` : ''}</div>`;
        }).join('')}</div>`;
        $$('[data-ped]', body).forEach(b => b.onclick = () => packEditor(packs.find(p => p.id === b.dataset.ped), async pk => { await keepPack(pk); close(); printDialog(deal, 'packs', pk.id); }));
        $$('[data-prm]', body).forEach(b => b.onclick = async () => { const pk = packs.find(p => p.id === b.dataset.prm); if (!ask(`Delete the pack "${pk.name}"? The forms and the deal jackets stay.`)) return; await savePackList(FM.packsOf(S.dealer).filter(p => p.id !== pk.id)); close(); printDialog(deal); });
        $$('[data-show]', body).forEach(b => b.onclick = () => { const ol = b.parentElement.querySelector('ol'); ol.hidden = !ol.hidden; b.textContent = ol.hidden ? "What's in it" : 'Hide'; });
        $$('[data-pk]', body).forEach(c => c.onchange = () => { if (c.checked) packOn = c.dataset.pk; });
      } else {
        const list = FM.LIBRARY.filter(k => !(k === 'bill_of_sale' && deal.type === 'cash') && (!cat || FM.catOf(k) === cat) && FM.finds(k, q));
        body.innerHTML = `<div class="filters" style="margin-bottom:10px"><input id="lq" class="search" placeholder="Search forms" value="${esc(q)}">
          <select id="lc"><option value="">All categories</option>${FM.CATS.map(c => `<option ${c === cat ? 'selected' : ''}>${esc(c)}</option>`).join('')}</select></div>
          <div class="plist">${FM.CATS.filter(c => list.some(k => FM.catOf(k) === c)).map(c => `<div class="pcat">${esc(c)}</div>` + list.filter(k => FM.catOf(k) === c).map(k => {
            const ok = offered.includes(k) || ['window_sticker', 'hang_tag', 'purchase_order'].includes(k) || (k === 'brand_sign' && car.brand);
            const n = picked.indexOf(k);
            return `<label class="check lrow ${ok ? '' : 'off'}"><input type="checkbox" data-lk="${k}" ${n >= 0 ? 'checked' : ''} ${ok ? '' : 'disabled'}><div><b>${esc(FM.formName(k))}</b><span>${esc(ok ? FM.formNote(k) : NEED_NOTE[k] || '')}</span></div>${n >= 0 ? `<em>${n + 1}</em>` : ''}</label>`;
          }).join('')).join('') || '<div class="empty">No forms match.</div>'}</div>`;
        const lq = $('#lq', body);
        lq.oninput = () => { q = lq.value.trim().toLowerCase(); draw(); const i = $('#lq', body); i.focus(); i.setSelectionRange(i.value.length, i.value.length); };
        $('#lc', body).onchange = e => { cat = e.target.value; draw(); };
        $$('[data-lk]', body).forEach(c => c.onchange = () => { const k = c.dataset.lk; const i = picked.indexOf(k); i >= 0 ? picked.splice(i, 1) : picked.push(k); draw(); });
      }
    };
    $$('#ptabs button', el).forEach(b => b.onclick = () => { tab = b.dataset.t; draw(); });
    draw();
    $('#go', el).onclick = async () => {
      if (tab === 'packs') {
        const pk = packs.find(p => p.id === packOn);
        if (!pk) return toast('Choose a pack to print');
        if (await printPack(deal, x, pk)) close();
        return;
      } else {
        if (!picked.length) return toast('Tick the forms to print');
        if (!await showForms((picked.length === 1 ? FM.formName(picked[0]) : picked.length + ' forms') + tail, picked, x, 'Forms')) return;
        close();
      }
      logActivity('print forms', 'deal ' + (deal.deal_no || ''));
    };
    $('#mkpack', el)?.addEventListener('click', () => packEditor(null, async pk => { await keepPack(pk); close(); printDialog(deal, 'packs', pk.id); }, tab === 'lib' ? picked : [], deal.type));
  });
}
/** Keeps a printed pack in its deal's jacket. A deal that isn't saved yet has no jacket. */
async function toJacket(deal, entry) {
  const now = deal.id && byId('deals', deal.id);
  if (!now) return toast('Save the deal first to keep its papers in the deal jacket', 5000);
  const have = FM.jacketOf(now), old = have.find(e => FM.jacketSame(e, entry));
  if (!old && have.length >= FM.JACKET_MAX) return toast(`This deal's jacket is full (${FM.JACKET_MAX}). Remove an old one to save this one.`, 7000);
  if (!isManager() && now.stage === 'sold') return old ? undefined : toast('This deal is sold, so a manager has to print it to save it in the deal jacket', 6000);
  try {
    const r = await store.jacket(deal.id, old?.id || 'j' + entry.at.toString(36) + Math.random().toString(36).slice(2, 5), entry);
    toast(r.state === 'queued' ? "Saved on this device. It goes in the deal jacket when you're back online." : 'Saved in the deal jacket');
  } catch (e) { toast('Not saved in the deal jacket: ' + explain(e), 7000); }
}
// Make or change a pack: search the forms, tick them, put them in order, name it.
function packEditor(pack, done, start = [], type = '') {
  const items = [...(pack?.items || start)], mine = !pack || !!pack.mine;
  modal(`<h2>${pack ? 'Change this pack' : 'Make my own pack'}</h2>
    <form class="form" id="pkf">${field('name', 'Pack name', pack?.name || '', { attrs: 'placeholder="For example: My cash deal"' })}${field('for', 'Pick it for me on', pack?.for || '', { options: { '': 'No deal, I choose it myself', ...Object.fromEntries(Object.entries(L.DEAL_TYPE).map(([k, n]) => [k, n + ' deals'])) } })}
      <input type="hidden" name="lender" value="${esc(pack?.lender || '')}"></form>
    <div class="pkmake"><div><h3>1. Find and tick forms</h3><input id="pkq" class="search" placeholder="Search forms, like title or odometer" autocomplete="off"><div class="plist" id="pkl"></div></div>
      <div><h3>2. Print order <span class="muted" id="pkn"></span></h3><ol class="pkitems" id="pki"></ol></div></div>
    <p class="muted" style="font-size:12.5px">${mine ? 'This pack prints these forms and no others. A form the deal can\'t use, like a co-buyer form with no co-buyer, is left out.' : 'This is a starting pack, so papers the deal has to have are still added when it prints.'}</p>
    <div class="actions"><button class="btn" data-close>Cancel</button><button class="btn primary" id="pksave">Save pack</button></div>`, (el, close) => {
    const order = () => {
      $('#pkn', el).textContent = items.length ? `· ${items.length} form${items.length === 1 ? '' : 's'}` : '';
      $('#pki', el).innerHTML = items.map((k, i) => `<li><span>${esc(FM.formName(k))}</span><button type="button" class="btn small" data-up="${i}" ${i ? '' : 'disabled'} aria-label="Move up" title="Move up">↑</button><button type="button" class="btn small" data-dn="${i}" ${i < items.length - 1 ? '' : 'disabled'} aria-label="Move down" title="Move down">↓</button><button type="button" class="btn small" data-rm="${i}" aria-label="Take out" title="Take out">×</button></li>`).join('') || '<li class="muted" style="list-style:none">Tick a form and it shows here.</li>';
      const move = (i, to) => { [items[to], items[i]] = [items[i], items[to]]; touched(); };
      $$('[data-up]', el).forEach(b => b.onclick = () => move(+b.dataset.up, +b.dataset.up - 1));
      $$('[data-dn]', el).forEach(b => b.onclick = () => move(+b.dataset.dn, +b.dataset.dn + 1));
      $$('[data-rm]', el).forEach(b => b.onclick = () => { items.splice(+b.dataset.rm, 1); touched(); });
    };
    const choices = () => {
      const list = FM.LIBRARY.filter(k => FM.finds(k, $('#pkq', el).value));
      $('#pkl', el).innerHTML = FM.CATS.filter(c => list.some(k => FM.catOf(k) === c)).map(c => `<div class="pcat">${esc(c)}</div>` + list.filter(k => FM.catOf(k) === c).map(k => `<label class="check lrow"><input type="checkbox" data-pf="${k}" ${items.includes(k) ? 'checked' : ''}><div><b>${esc(FM.formName(k))}</b><span>${esc(FM.formNote(k))}</span></div></label>`).join('')).join('') || '<div class="empty">No forms match.</div>';
      $$('[data-pf]', el).forEach(c => c.onchange = () => { const k = c.dataset.pf, i = items.indexOf(k); if (c.checked && i < 0) items.push(k); else if (!c.checked && i >= 0) items.splice(i, 1); el.dataset.dirty = '1'; order(); });
    };
    const touched = () => { el.dataset.dirty = '1'; order(); choices(); };
    $('#pkq', el).oninput = choices;
    $('#pkf', el).onsubmit = e => e.preventDefault();
    order(); choices();
    busy($('#pksave', el), async () => {
      const v = readForm($('#pkf', el));
      if (!v.name.trim()) return toast('Give the pack a name');
      if (!items.length) return toast('Tick at least one form');
      if (FM.packsOf(S.dealer).some(p => p.id !== pack?.id && p.name.toLowerCase() === v.name.trim().toLowerCase())) return toast('There is already a pack with that name');
      await done({ ...(pack?.brand ? { brand: true } : {}), ...(mine ? { mine: true } : {}), id: pack?.id || 'p' + Date.now().toString(36), name: v.name.trim(), for: v.for, lender: v.lender.trim(), items });
      close();
    });
  });
}
// ---------- photos ----------
// Photos live in the database, so the site runs on Firebase's free plan (no Cloud Storage).
// Each photo is shrunk in the browser to a JPEG under Firestore's 1 MB document limit and saved
// as its own document in dealers/{id}/photos. The car keeps a small thumbnail of each photo for
// lists. Older photos saved as Storage links ({ url, path }) still show.
const MAX_PHOTOS = 20;
const MAX_PHOTO_CHARS = 900000; // base64 data URL, leaves room under the 1 MiB document limit
async function toJpeg(src, max, quality) {
  const img = await createImageBitmap(src);
  const scale = Math.min(1, max / Math.max(img.width, img.height));
  const c = document.createElement('canvas');
  c.width = Math.max(1, Math.round(img.width * scale)); c.height = Math.max(1, Math.round(img.height * scale));
  const g = c.getContext('2d');
  g.fillStyle = '#fff'; g.fillRect(0, 0, c.width, c.height);
  g.drawImage(img, 0, 0, c.width, c.height);
  img.close?.();
  return c.toDataURL('image/jpeg', quality);
}
async function fitJpeg(src) {
  for (const [max, q] of [[1400, 0.8], [1200, 0.72], [1000, 0.66], [800, 0.6], [640, 0.55]]) {
    const d = await toJpeg(src, max, q);
    if (d.length <= MAX_PHOTO_CHARS) return d;
  }
  throw new Error('it is too large to save');
}
/** The main photo shows large in lists; the others only need a small tile, which keeps cars quick to load. */
async function bigMain(photos) {
  const m = photos[0];
  if (!m?.small || !m.id) return photos;
  try { const full = await photoFull(m); return [{ id: m.id, thumb: await toJpeg(await (await fetch(full)).blob(), 280, 0.7) }, ...photos.slice(1)]; } catch { return photos; }
}
async function uploadPhoto(carId, file, small = false) {
  let data, thumb;
  try { data = await fitJpeg(file); thumb = small ? await toJpeg(file, 140, 0.6) : await toJpeg(file, 280, 0.7); }
  catch (e) { throw new Error(`${file.name || 'this file'} couldn't be read as a picture (JPG or PNG work best)`); }
  const ref = F.doc(dcol('photos'));
  await settle(F.setDoc(ref, { carId, data, at: Date.now(), by: me() }), e => toast('A photo couldn\'t be saved: ' + explain(e), 8000));
  return small ? { id: ref.id, thumb, small: true } : { id: ref.id, thumb };
}
const photoSrc = p => (p && (p.thumb || p.url)) || '';
const photoCache = new Map();
function photoFull(p) {
  if (!p.id) return Promise.resolve(p.url || '');
  if (!photoCache.has(p.id)) photoCache.set(p.id, F.getDoc(dref('photos', p.id)).then(s => s.data()?.data || p.thumb || '').catch(() => p.thumb || ''));
  return photoCache.get(p.id);
}
function dropPhoto(p) { if (p?.id) F.deleteDoc(dref('photos', p.id)).catch(() => {}); }
const loadScript = (src, attrs = {}) => new Promise((res, rej) => {
  if ([...document.scripts].some(s => s.src === src)) return res();
  const s = document.createElement('script'); s.src = src; Object.assign(s, attrs);
  for (const [k, v] of Object.entries(attrs)) if (k.startsWith('data-') || k === 'id') s.setAttribute(k, v);
  s.onload = res; s.onerror = () => rej(new Error('Couldn\'t load ' + src)); document.head.append(s);
});
async function urlsToFiles(items) {
  const out = [];
  for (const it of items) {
    const r = await fetch(it.url, it.headers ? { headers: it.headers } : undefined);
    if (!r.ok) throw new Error('download failed (' + r.status + ')');
    const b = await r.blob();
    out.push(new File([b], it.name || 'photo.jpg', { type: b.type || 'image/jpeg' }));
  }
  return out;
}
async function pickDropbox(done) {
  if (!KEYS.DROPBOX_APP_KEY) return toast('Dropbox isn\'t set up yet. Use Upload photos for now: it opens Dropbox on a phone.');
  try {
    await loadScript('https://www.dropbox.com/static/api/2/dropins.js', { id: 'dropboxjs', 'data-app-key': KEYS.DROPBOX_APP_KEY });
    window.Dropbox.choose({ linkType: 'direct', multiselect: true, extensions: ['images'],
      success: async files => done(await urlsToFiles(files.map(f => ({ url: f.link, name: f.name })))) });
  } catch (e) { toast(e.message); }
}
async function pickGoogleDrive(done) {
  if (!KEYS.GOOGLE_API_KEY || !KEYS.GOOGLE_CLIENT_ID) return toast('Google Drive isn\'t set up yet. Use Upload photos for now: it opens Google Drive on a phone.');
  try {
    await Promise.all([loadScript('https://apis.google.com/js/api.js'), loadScript('https://accounts.google.com/gsi/client')]);
    await new Promise(r => window.gapi.load('picker', r));
    const token = await new Promise((res, rej) => window.google.accounts.oauth2.initTokenClient({
      client_id: KEYS.GOOGLE_CLIENT_ID, scope: 'https://www.googleapis.com/auth/drive.file',
      callback: t => t.error ? rej(new Error(t.error)) : res(t.access_token) }).requestAccessToken());
    const P = window.google.picker;
    new P.PickerBuilder().setOAuthToken(token).setDeveloperKey(KEYS.GOOGLE_API_KEY)
      .addView(new P.DocsView(P.ViewId.DOCS_IMAGES).setIncludeFolders(true)).enableFeature(P.Feature.MULTISELECT_ENABLED)
      .setCallback(async d => {
        if (d.action !== P.Action.PICKED) return;
        done(await urlsToFiles(d.docs.map(x => ({ url: `https://www.googleapis.com/drive/v3/files/${x.id}?alt=media`, name: x.name, headers: { Authorization: 'Bearer ' + token } }))));
      }).build().setVisible(true);
  } catch (e) { toast('Google Drive: ' + e.message); }
}

function nextStock() {
  const n = S.data.vehicles.map(v => parseInt(String(v.stock).replace(/\D/g, ''), 10)).filter(Number.isFinite);
  return String((n.length ? Math.max(...n) : 1000) + 1);
}

// ----- website publishing -----
// Publishing runs after a save, never holds it up, and catches up when the internet is back.
const waiting = new Set(JSON.parse(localStorage.getItem('dd.publish') || '[]'));
const keepWaiting = () => localStorage.setItem('dd.publish', JSON.stringify([...waiting]));
function publishSoon(id, v) {
  if (!addon('website') || !S.dealer.slug) return;
  if (navigator.onLine === false) { waiting.add(id); return keepWaiting(); }
  publishCar(id, v).then(() => { if (waiting.delete(id)) keepWaiting(); }, e => { waiting.add(id); keepWaiting(); toast('Saved, but your website couldn\'t be updated yet: ' + explain(e) + '.', 7000); });
}
function publishWaiting() { if (S.dealer) for (const id of [...waiting]) { const v = byId('vehicles', id); if (v) publishSoon(id, v); else { waiting.delete(id); keepWaiting(); } } }
const PUBLIC_CAR = ['stock', 'vin', 'year', 'make', 'model', 'trim', 'body', 'engine', 'color', 'miles', 'price', 'status', 'warranty'];
async function publishCar(id, v) {
  if (!addon('website') || !S.dealer.slug) return;
  const ref = F.doc(db, 'sites', S.dealer.slug, 'cars', id);
  if (v.deleted || v.status === 'sold' || !(v.price > 0)) return unpublish(id);
  const photos = (Array.isArray(v.photos) ? v.photos : []).filter(Boolean).slice(0, MAX_PHOTOS);
  // Public copies of the photos live in sites/{slug}/photos so visitors never read dealer data.
  const sitePhotos = F.collection(db, 'sites', S.dealer.slug, 'photos');
  const have = new Set();
  for (const d of (await F.getDocs(F.query(sitePhotos, F.where('carId', '==', id)))).docs) {
    if (photos.some(p => p.id === d.id)) have.add(d.id); else await F.deleteDoc(d.ref).catch(() => {});
  }
  for (const p of photos) if (p.id && !have.has(p.id)) {
    const data = await photoFull(p);
    if (data) await F.setDoc(F.doc(sitePhotos, p.id), { carId: id, data });
  }
  const pub = Object.fromEntries(PUBLIC_CAR.map(k => [k, v[k] ?? '']));
  pub.description = v.public_description || '';
  pub.photos = photos.map(p => p.id || p.url);
  // A sharper picture for the car's card, made from the main photo.
  const old = (await F.getDoc(ref).catch(() => null))?.data() || {};
  const main = photos[0];
  if (!main) { pub.cover = ''; pub.coverOf = ''; }
  else if (!main.id) { pub.cover = main.url; pub.coverOf = main.url; }
  else if (old.coverOf === main.id && old.cover) { pub.cover = old.cover; pub.coverOf = main.id; }
  else {
    const full = await photoFull(main);
    pub.cover = main.thumb || '';
    if (full) try { pub.cover = await toJpeg(await (await fetch(full)).blob(), 720, 0.72); } catch { /* keep the thumbnail */ }
    pub.coverOf = main.id;
  }
  await F.setDoc(ref, { ...pub, updated: Date.now() });
}
async function unpublish(id) {
  if (!S.dealer.slug) return;
  await F.deleteDoc(F.doc(db, 'sites', S.dealer.slug, 'cars', id)).catch(() => {});
  const left = await F.getDocs(F.query(F.collection(db, 'sites', S.dealer.slug, 'photos'), F.where('carId', '==', id))).catch(() => null);
  for (const d of left?.docs || []) await F.deleteDoc(d.ref).catch(() => {});
}

// ----- customers / CRM -----
VIEWS.customers = (main, [preset]) => {
  if (preset && UI.cPreset !== preset) { UI.cPreset = preset; UI.cTab = preset === 'leads' ? 'web' : 'list'; UI.cStatus = ['lead', 'active', 'sold', 'lost'].includes(preset) ? preset : preset === 'due' ? 'due' : ''; }
  const tab = ui('cTab', 'list');
  const st = ui('cStatus', ''), q = ui('cQ', '').toLowerCase();
  const t = L.today();
  const rows = S.data.customers.filter(c => (!st || (st === 'due' ? c.follow_up && c.follow_up <= t && !['sold', 'lost'].includes(c.status) : c.status === st))
    && (!q || [c.company, c.first, c.last, c.phone, c.home_phone, c.email, c.dl_number].join(' ').toLowerCase().includes(q)))
    .sort((a, b) => (b.updated || 0) - (a.updated || 0));
  const newLeads = S.data.leads.filter(l => !l.handled).length;
  main.innerHTML = head('Customers', `<button class="btn primary" id="add">Add customer</button>`) + `
    ${S.dealer.slug && addon('website') ? `<div class="seg" style="margin-bottom:12px"><button data-t="list" class="${tab === 'list' ? 'on' : ''}">Customers</button><button data-t="web" class="${tab === 'web' ? 'on' : ''}">Website leads${newLeads ? ' (' + newLeads + ')' : ''}</button></div>` : ''}
    ${tab === 'web' ? webLeads() : `
    <div class="filters"><input data-keep="cQ" id="q" placeholder="Search name, phone, email" value="${esc(ui('cQ', ''))}">
      <select id="st"><option value="">Everyone</option>${opts(L.CUST_STATUS, st)}<option value="due" ${st === 'due' ? 'selected' : ''}>Follow-up due</option></select></div>
    <div class="table-wrap"><table><thead><tr><th>Name</th><th>Phone</th><th>Email</th><th>Status</th><th>Source</th><th>Follow-up</th></tr></thead><tbody>
    ${rows.map(c => `<tr class="click" data-c="${c.id}"><td><b>${esc(L.customerName(c))}</b></td><td>${esc(c.phone)}</td><td>${esc(c.email)}</td><td>${pill(L.CUST_STATUS, c.status)}</td>
      <td class="muted">${esc(c.source)}</td><td>${c.follow_up ? `<span class="${c.follow_up <= t ? 'warn-text' : ''}">${esc(c.follow_up)}</span> <span class="muted">${esc(c.follow_up_note || '')}</span>` : ''}</td></tr>`).join('')}
    </tbody></table>${rows.length ? '' : '<div class="empty">No customers here.</div>'}</div>`}`;
  $('#add').onclick = () => customerForm();
  $$('[data-t]', main).forEach(b => b.onclick = () => { UI.cTab = b.dataset.t; render(true); });
  $('#q')?.addEventListener('input', e => { UI.cQ = e.target.value; render(true); });
  $('#st')?.addEventListener('change', e => { UI.cStatus = e.target.value; render(true); });
  $$('[data-c]', main).forEach(r => r.onclick = () => customerForm(S.data.customers.find(c => c.id === r.dataset.c)));
  bindLeads(main);
};
function bindLeads(main) {
  $$('[data-lead]', main).forEach(b => busy(b, async () => {
    const l = S.data.leads.find(x => x.id === b.dataset.lead);
    const [first, ...rest] = (l.name || '').split(' ');
    const { id } = await store.save('customers', null, { first, last: rest.join(' '), phone: l.phone || '', email: l.email || '', status: 'lead', source: 'Website',
      follow_up: L.today(), follow_up_note: l.car ? 'Asked about ' + l.car : 'Website lead', notes: l.message || '' });
    await F.updateDoc(F.doc(db, 'sites', S.dealer.slug, 'leads', l.id), { handled: true, customerId: id });
    toast('Added to customers');
  }));
  $$('[data-done]', main).forEach(b => busy(b, () => F.updateDoc(F.doc(db, 'sites', S.dealer.slug, 'leads', b.dataset.done), { handled: true })));
}
function webLeads() {
  const rows = S.data.leads;
  if (!rows.length) return '<div class="card empty">No leads from your website yet.</div>';
  return `<div class="table-wrap tw"><table><thead><tr><th>When</th><th>Name</th><th>Phone</th><th>Email</th><th>Car</th><th>Message</th><th></th></tr></thead><tbody>
    ${rows.map(l => `<tr><td>${new Date(l.at).toLocaleString()}</td><td><b>${esc(l.name)}</b></td><td>${esc(l.phone)}</td><td>${esc(l.email)}</td><td>${esc(l.car || '')}</td>
      <td style="white-space:normal;max-width:280px">${esc(l.message || '')}</td><td>${l.handled ? '<span class="pill active">Handled</span>'
      : `<button class="btn small primary" data-lead="${l.id}">Add to customers</button> <button class="btn small" data-done="${l.id}">Dismiss</button>`}</td></tr>`).join('')}
    </tbody></table></div>`;
}

function customerForm(c = null, after) {
  const x = c || { status: 'lead', state: S.dealer.state || 'TX', source: 'Walk-in' };
  modal(`<h2>${c ? esc(L.customerName(c)) : 'Add a customer'}</h2>
    <form class="form" id="cf">
      ${field('ctype', 'Customer type', x.ctype || 'individual', { options: L.CUST_TYPE })}${field('company', 'Business name', x.company, { attrs: 'data-biz' })}
      ${field('first', 'First name', x.first)}${field('middle', 'Middle', x.middle)}${field('last', 'Last name', x.last)}
      ${field('phone', 'Cell phone', x.phone, { type: 'tel' })}${field('home_phone', 'Home phone', x.home_phone, { type: 'tel' })}${field('work_phone', 'Work phone', x.work_phone, { type: 'tel' })}
      ${field('email', 'Email', x.email, { type: 'email' })}${field('dob', 'Date of birth', x.dob, { type: 'date' })}
      ${field('street', 'Street', x.street, { wide: true })}${field('city', 'City', x.city)}${field('county', 'County', x.county)}${field('state', 'State', x.state)}${field('zip', 'ZIP', x.zip)}
      ${field('id_type', 'ID type', x.id_type || 'dl', { options: L.ID_TYPE })}${field('dl_number', 'ID number', x.dl_number)}${field('dl_state', 'ID state', x.dl_state)}${field('ein', 'Company EIN', x.ein, { attrs: 'data-biz' })}${field('gdn', 'Dealer license, if a dealer', x.gdn, { attrs: 'data-biz' })}
      ${field('dl_issued', 'ID issued', x.dl_issued, { type: 'date' })}${field('dl_expiry', 'ID expires', x.dl_expiry, { type: 'date' })}
      ${field('status', 'Status', x.status, { options: L.CUST_STATUS })}${field('source', 'Lead source', x.source)}${field('lead_type', 'Lead type', x.lead_type || '', { options: { '': '—', walk_in: 'Walk-in', phone: 'Phone', internet: 'Internet', referral: 'Referral', repeat: 'Repeat customer' } })}
      ${field('sales_rep', 'Sales rep', x.sales_rep || me())}
      ${addon('crm') ? field('follow_up', 'Follow up on', x.follow_up, { type: 'date' }) + field('follow_up_note', 'Follow-up note', x.follow_up_note) : ''}
      <details class="f wide fees" id="creditbox" data-person><summary>Credit application: home, job, income and references</summary><div class="form">
        ${field('res_type', 'Home', x.res_type || '', { options: { '': 'Not set', ...L.RES_TYPE } })}${field('res_time', 'Time at this address', x.res_time, { attrs: 'placeholder="2 years 3 months"' })}${field('res_payment', 'Monthly rent or mortgage', x.res_payment, { type: 'number' })}
        ${field('landlord', 'Landlord or mortgage company, and phone', x.landlord, { wide: true })}
        ${field('prev_address', 'Previous address, if here less than 2 years', x.prev_address, { wide: true })}${field('prev_res_time', 'Time at previous address', x.prev_res_time)}
        <div class="f wide sec">Job and income</div>
        ${field('employer', 'Employer', x.employer)}${field('job_title', 'Position', x.job_title)}${field('job_time', 'Time at this job', x.job_time)}
        ${field('employer_address', 'Employer address', x.employer_address, { wide: true })}${field('employer_phone', 'Employer phone', x.employer_phone, { type: 'tel' })}
        ${field('income', 'Gross income (before taxes)', x.income, { type: 'number' })}${field('pay_period', 'Paid', x.pay_period || '', { options: { '': 'Not set', ...L.PAY_PERIOD } })}${field('next_payday', 'Next payday', x.next_payday, { type: 'date' })}
        ${field('prev_employer', 'Previous employer, if here less than 2 years', x.prev_employer)}${field('prev_job_time', 'Time at previous job', x.prev_job_time)}
        ${field('other_income', 'Other income and its source (optional)', x.other_income)}${field('other_income_amount', 'Other income amount', x.other_income_amount, { type: 'number' })}
        <p class="muted wide" style="margin:0">Nobody has to list alimony, child support or separate maintenance unless they want it counted. Write the Social Security number on the printed form. Dealer Desk doesn't keep it.</p>
        <div class="f wide sec">References, not living with them</div>
        ${[1, 2, 3, 4].map(i => field(`ref${i}_name`, `Reference ${i}`, x[`ref${i}_name`]) + field(`ref${i}_phone`, 'Phone', x[`ref${i}_phone`], { type: 'tel' }) + field(`ref${i}_rel`, 'Relationship and city', x[`ref${i}_rel`])).join('')}</div></details>
      ${field('notes', 'Notes', x.notes, { type: 'textarea', wide: true })}
    </form>
    ${c && addon('crm') ? `<h3>Activity</h3><div style="display:flex;gap:8px"><input id="nt" class="btn" style="flex:1;font-weight:400" placeholder="Add a note: call, visit, what they want…"><button class="btn" id="addnote">Add note</button></div><ul class="notes" id="notes"><li class="muted">Loading…</li></ul>` : ''}
    ${c ? `<h3>Deals</h3>${S.data.deals.filter(d => d.customer_id === c.id).map(d => `<table><tbody>${dealRow(d, true)}</tbody></table>`).join('') || '<p class="muted">None yet.</p>'}` : ''}
    <div class="actions">${c && isManager() ? '<button class="btn danger left" id="del">Delete</button>' : ''}${c && addon('credit') && S.dealer.credit?.prequalUrl ? '<button class="btn" id="prequal">Send credit pre-qual link</button>' : ''}${c ? '<button class="btn" id="deal">Start a deal</button>' : ''}
      <button class="btn" data-close>Cancel</button><button class="btn primary" id="save">Save</button></div>`, async (el, close, leave) => {
    $('#prequal', el)?.addEventListener('click', () => sendPrequal(c));
    const f = $('#cf', el);
    const biz = () => $$('[data-biz]', el).forEach(i => { i.closest('label').style.display = f.ctype.value === 'business' ? '' : 'none'; }); $('#creditbox', el).style.display = f.ctype.value === 'business' ? 'none' : '';
    f.ctype.onchange = biz; biz();
    busy($('#save', el), async () => {
      const data = L.clean(L.CUSTOMER_FIELDS, readForm(f));
      if (!data.first && !data.last && !data.company) return toast('Add a name first');
      if (!okWith(R.customerWarnings(data))) return;
      if (!c) {
        const key = x => [x.first, x.last, String(x.phone || '').replace(/\D/g, '').slice(-10)].join('|').toLowerCase();
        const twin = S.data.customers.find(x => key(x) === key(data) || (data.dl_number && x.dl_number === data.dl_number && x.dl_state === data.dl_state));
        if (twin && !ask(`${L.customerName(twin)} is already a customer. Add another one anyway?`)) return;
      }
      const r = await store.save('customers', c?.id, data, { base: c });
      close(); if (r.state !== 'queued') toast(r.state === 'same' ? 'Nothing changed' : 'Customer saved'); after?.(r.id, data);
    });
    busy($('#del', el), async () => {
      const on = R.dealsUsing(S.data.deals, 'customers', c.id);
      if (!ask((on.length ? `${L.customerName(c)} is on ${on.map(d => `deal #${d.deal_no || ''} (${L.STAGE[d.stage] || d.stage})`).join(' and ')}. The deal stays and still prints with this name.\n\n` : '')
        + 'Delete this customer? You can bring them back from Settings, Recently deleted.')) return;
      await store.remove('customers', c.id); close(); toast('Customer deleted');
    }, 'delete it');
    $('#deal', el)?.addEventListener('click', () => { if (leave()) dealForm(null, { customer_id: c.id }); });
    if (c && addon('crm')) {
      const load = async () => {
        const s = await F.getDocs(F.query(dcol('notes'), F.where('customer_id', '==', c.id)));
        const ns = L.live(s.docs.map(d => d.data())).sort((a, b) => (b.at || 0) - (a.at || 0) || String(b.date || '').localeCompare(String(a.date || '')));
        if ($('#notes', el)) $('#notes', el).innerHTML = ns.map(n => `<li>${esc(n.text)}<br><small>${esc(n.date)}${n.by ? ' · ' + esc(n.by) : ''}</small></li>`).join('') || '<li class="muted">No notes yet.</li>';
      };
      load().catch(e => { if ($('#notes', el)) $('#notes', el).innerHTML = `<li class="warn-text">Couldn't load notes: ${esc(explain(e))}</li>`; });
      busy($('#addnote', el), async () => {
        const t = $('#nt', el).value.trim(); if (!t) return;
        await store.addNote({ customer_id: c.id, text: t.slice(0, 4000) });
        $('#nt', el).value = ''; await load();
      }, 'add the note');
    }
  });
}

// ----- deals -----
function dealRow(d, compact) {
  const c = byId('customers', d.customer_id), v = byId('vehicles', d.vehicle_id);
  return `<tr class="click" data-d="${d.id}"><td class="muted dno">${d.deal_no ? '#' + esc(d.deal_no) : ''}</td><td class="dt">${esc(niceDate(d.date))}</td><td><b>${esc(c ? L.customerName(c) : '—')}</b></td>
    <td>${esc(v ? L.vehicleName(v) : '—')}</td>${compact ? '' : `<td>${esc(L.DEAL_TYPE[d.type] || '')}</td>`}<td class="num">${money0(d.price)}</td>
    ${compact ? '' : `<td class="num">${d.payment ? money(d.payment) + ' ' + esc((L.FREQ[d.frequency] || '').toLowerCase()) : ''}</td>`}<td>${pill(L.STAGE, d.stage)}</td></tr>`;
}
VIEWS.deals = (main, [preset]) => {
  if (preset && UI.dPreset !== preset) { UI.dPreset = preset; UI.dStage = preset; }
  const stage = ui('dStage', '');
  const rows = S.data.deals.filter(d => !stage || d.stage === stage).sort(by('date', true));
  main.innerHTML = head('Deals', `<button class="btn primary" id="add">New deal</button>`) + `
    <div class="filters"><div class="seg">${[['', 'All'], ...Object.entries(L.STAGE)].map(([k, t]) => `<button data-s="${k}" class="${stage === k ? 'on' : ''}">${t}</button>`).join('')}</div></div>
    <div class="table-wrap"><table><thead><tr><th>Deal #</th><th>Date</th><th>Customer</th><th>Vehicle</th><th>Type</th><th class="num">Price</th><th class="num">Payment</th><th>Stage</th></tr></thead>
    <tbody>${rows.map(d => dealRow(d)).join('')}</tbody></table>${rows.length ? '' : '<div class="empty">No deals here.</div>'}</div>`;
  $('#add').onclick = () => dealForm();
  $$('[data-s]', main).forEach(b => b.onclick = () => { UI.dStage = b.dataset.s; render(true); });
  $$('[data-d]', main).forEach(r => r.onclick = () => dealForm(S.data.deals.find(d => d.id === r.dataset.d)));
};

// Texas fee lines a new deal starts with, unless the dealership set its own in Settings.
const TX_FEES = { title_fee: 33, reg_fee: 78, plate_fee: 10, insp_fee: 7.5 };
const feeDefaults = () => ({ ...Object.fromEntries(L.FEE_KEYS.map(k => [k, 0])), ...(S.dealer.fees || TX_FEES) });
function dealForm(d = null, preset = {}) {
  const x = d || { type: 'cash', stage: 'pending', date: L.today(), frequency: 'monthly', term: 24, apr: 18,
    doc_fee: S.dealer.docFee ?? 150, tax_rate: S.dealer.taxRate ?? 6.25, inv_tax_rate: T.vitRate(S.dealer, L.today().slice(0, 4)), ...feeDefaults(),
    salesperson: me(), deal_no: nextDealNo(), ...preset };
  // The car and people already on this deal stay in the lists even if they were sold or deleted since.
  const vehicles = S.all.vehicles.filter(v => (L.isLive(v) && v.status !== 'sold') || v.id === x.vehicle_id);
  const custOpts = (cur, none) => `<option value="">${none}</option>` + S.all.customers.filter(c => L.isLive(c) || c.id === cur).sort((a, b) => L.customerName(a).localeCompare(L.customerName(b))).map(c => `<option value="${c.id}" ${c.id === cur ? 'selected' : ''}>${esc(L.customerName(c))}${c.phone ? ' · ' + esc(c.phone) : ''}</option>`).join('');
  const carOpts = `<option value="">Pick a car…</option>` + vehicles.map(v => `<option value="${v.id}" ${v.id === x.vehicle_id ? 'selected' : ''}>#${esc(v.stock)} ${esc(L.vehicleName(v))} · ${money0(v.price)}</option>`).join('');
  const feeFields = L.FEE_LINES.map(([k, label]) => field(k, label, x[k], { type: 'number' })).join('');
  const hasTradeIn = FM.hasTrade(x);
  modal(`<h2>${d ? 'Deal ' + esc(d.deal_no || '') : 'New deal'}</h2>
    <div class="desk"><form class="form" id="df">
      <div class="f wide sec"><i>1</i>Buyer and car</div>
      <label class="f wide">Buyer <div style="display:flex;gap:6px"><select name="customer_id" style="flex:1">${custOpts(x.customer_id, 'Pick a customer…')}</select><button type="button" class="btn small" id="newc">New</button></div></label>
      <label class="f wide">Car <select name="vehicle_id">${carOpts}</select></label>
      ${field('type', 'How are they paying?', x.type, { options: L.DEAL_TYPE })}<label class="f">Co-buyer <select name="cobuyer_id">${custOpts(x.cobuyer_id, 'No co-buyer')}</select></label>
      <div class="fin-only" style="display:contents">${field('lender', 'Lender', x.lender)}${field('lender_address', "Lender's address (for the title)", x.lender_address)}</div>
      <div class="f wide sec"><i>2</i>Price</div>
      ${field('price', 'Selling price', x.price, { type: 'number' })}${field('cash_down', 'Cash down', x.cash_down, { type: 'number' })}
      ${field('doc_fee', 'Doc fee', x.doc_fee, { type: 'number' })}${field('tax_rate', 'Sales tax %', x.tax_rate, { type: 'number' })}
      <details class="f wide fees"><summary>Title, registration and state fees <b id="feesum"></b></summary><div class="form">${feeFields}</div></details>
      <details class="f wide fees" ${hasTradeIn ? 'open' : ''}><summary>Trade-in</summary><div class="form">
        ${field('trade_vin', 'Trade VIN', x.trade_vin, { attrs: 'maxlength="17" style="text-transform:uppercase"' })}${field('trade_year', 'Year', x.trade_year, { type: 'number' })}
        ${field('trade_make', 'Make', x.trade_make)}${field('trade_model', 'Model', x.trade_model)}${field('trade_miles', 'Miles', x.trade_miles, { type: 'number' })}
        ${field('trade_allowance', 'Allowance', x.trade_allowance, { type: 'number' })}${field('trade_payoff', 'Payoff', x.trade_payoff, { type: 'number' })}
        ${field('trade_body', 'Body', x.trade_body)}${field('trade_color', 'Color', x.trade_color)}${field('trade_title', 'Title #', x.trade_title)}${field('trade_plate', 'Plate', x.trade_plate)}
        ${field('payoff_lender', 'Payoff goes to (lienholder)', x.payoff_lender)}${field('payoff_phone', 'Lienholder phone', x.payoff_phone, { type: 'tel' })}${field('payoff_address', 'Lienholder address', x.payoff_address, { wide: true })}${field('payoff_good', 'Payoff good through', x.payoff_good, { type: 'date' })}
        <input type="hidden" name="trade_desc" value="${esc(x.trade_desc || '')}">
        <div style="display:flex;align-items:flex-end"><button type="button" class="btn small" id="tdecode">Decode trade VIN</button></div></div></details>
      <details class="f wide fees" ${+x.service_contract || +x.gap || +x.other_fees ? 'open' : ''}><summary>Service contract, GAP and other fees</summary><div class="form">
        ${field('service_contract', 'Service contract', x.service_contract, { type: 'number' })}${field('gap', 'GAP', x.gap, { type: 'number' })}${field('other_fees', 'Other fees', x.other_fees, { type: 'number' })}</div></details>
      <input type="hidden" name="title_fees" value="${esc(x.title_fees ?? '')}">
      <div class="fin-f" style="display:contents">
      ${field('apr', 'APR %', x.apr, { type: 'number' })}${field('term', 'Number of payments', x.term, { type: 'number' })}
      ${field('frequency', 'Pay schedule', x.frequency, { options: L.FREQ })}${field('target_payment', 'Or pick a payment', x.target_payment, { type: 'number' })}
      ${field('first_due', 'First payment due', x.first_due, { type: 'date' })}${field('back_gross', 'Back-end gross (reserve, products)', x.back_gross, { type: 'number' })}</div>
      <div class="f wide sec"><i>3</i>Paperwork</div>
      <div class="f wide paper"><div id="papers"></div><input type="file" id="ownpdf" accept="application/pdf,.pdf" hidden>
        <div class="paper-act"><button type="button" class="btn primary" id="printpack">${icon('forms')} Print the paperwork</button><button type="button" class="btn" id="forms">Other packs and forms</button>
        ${d ? `<button type="button" class="btn" id="jacket">Deal jacket${FM.jacketOf(d).length ? ' ' + FM.jacketOf(d).length : ''}</button>` : ''}${d && addon('lenders') && L.isFinanced(x.type) ? '<button type="button" class="btn" id="credit">Credit application</button>' : ''}${d ? '<button type="button" class="btn" id="money">Money received</button>' : ''}</div></div>
      <div class="f wide sec"><i>4</i>Finish the sale</div>
      ${field('stage', 'Where is this deal?', x.stage, { options: L.STAGE })}${field('date', 'Sale date', x.date, { type: 'date' })}
      <details class="f wide fees" ${x.title_work ? 'open' : ''}><summary>After the sale: title</summary><div class="form">
        ${field('title_work', 'Title status', x.title_work || '', { options: L.TITLE_WORK })}${field('title_number', 'Title #', x.title_number)}${field('title_state', 'Title state', x.title_state || 'TX')}${field('title_county', 'County it is filed in', x.title_county)}
        ${field('title_due', 'File title by', x.title_due, { type: 'date' })}${field('title_filed', 'Filed with the county on', x.title_filed, { type: 'date' })}${field('title_done', 'Title issued on', x.title_done, { type: 'date' })}${field('note_sold', 'In-house contract sold on', x.note_sold, { type: 'date' })}</div></details>
      <details class="f wide fees"><summary>Buyer's insurance and We Owe</summary><div class="form">
        ${field('ins_company', 'Insurance company', x.ins_company)}${field('ins_policy', 'Policy #', x.ins_policy)}${field('ins_date', 'Effective date', x.ins_date, { type: 'date' })}
        ${field('ins_agent', 'Agent', x.ins_agent)}${field('ins_phone', 'Agent phone', x.ins_phone, { type: 'tel' })}${field('ins_deductible', 'Maximum deductible you allow', x.ins_deductible, { type: 'number' })}
        ${field('we_owe', 'We Owe: what you still owe the buyer, one per line', x.we_owe, { type: 'textarea', wide: true })}</div></details>
      <details class="f wide fees"><summary>Deal number, salesperson and tax settings</summary><div class="form">
        ${field('deal_no', 'Deal #', x.deal_no)}${field('salesperson', 'Salesperson', x.salesperson)}
        ${field('tax_status', 'Sales tax is', x.tax_status || '', { options: T.TAX_STATUS })}${field('inv_tax_rate', 'Inventory tax (VIT) %', x.inv_tax_rate, { type: 'number' })}${field('vit_type', 'Inventory tax type', x.vit_type || '', { options: { '': 'Work it out from the deal', ...T.VIT_TYPES } })}</div></details>
      ${field('notes', 'Notes', x.notes, { type: 'textarea', wide: true })}
    </form><div class="sum" id="sum"></div></div>
    <div class="actions">${d && isManager() ? '<button class="btn danger left" id="del">Delete</button>' : ''}
      <button class="btn" data-close>Cancel</button><button class="btn primary" id="save">Save deal</button></div>`, (el, close) => {

    const f = $('#df', el);
    let autoDue = x.title_due && x.title_due === CP.titleDue(x) ? x.title_due : '';
    let autoVit = x.vit_type === 'SS' && T.autoType(S.all, x) === 'SS' ? 'SS' : '';
    const fin = () => L.isFinanced(f.type.value);
    const sync = () => {
      const v = readForm(f);
      const lines = L.FEE_LINES.filter(l => l[2]).reduce((s2, [k]) => s2 + (+v[k] || 0), 0);
      if (lines > 0 || !d) f.title_fees.value = L.r2(lines);
      f.trade_desc.value = [+v.trade_year || '', v.trade_make, v.trade_model].filter(Boolean).join(' ') || (v.trade_vin || String(x.trade_desc) === '0' ? '' : x.trade_desc || '');
      $('#feesum', el).textContent = money(L.govFees(readForm(f)));
      $$('.fin-only .f', el).forEach(n => { n.style.display = f.type.value === 'finance' ? '' : 'none'; });
      $$('.fin-f .f', el).forEach(n => { n.style.display = fin() ? '' : 'none'; });
    };
    // What the paperwork check would flag, right on the deal while it's being worked.
    const fixList = v => {
      if (!v.customer_id || !v.vehicle_id) return '';
      const l = CP.check({ deal: { ...x, ...v, payment: L.desk(v).payment }, vehicle: byId('vehicles', v.vehicle_id) || {}, customer: byId('customers', v.customer_id) || {}, cobuyer: byId('customers', v.cobuyer_id), dealer: S.dealer }).filter(c => c.state === 'fix');
      return l.length ? `<hr><div class="fixes"><b>Check before you print</b><ul>${l.map(c => `<li title="${esc(c.note)}">${esc(c.title)}</li>`).join('')}</ul></div>` : '';
    };
    // Step 3: the pack this deal prints, and what is in it.
    const papers = (v, car) => {
      const pk = FM.packFor(S.dealer, v, car), ready = v.customer_id && v.vehicle_id && pk;
      $('#printpack', el).style.display = ready ? '' : 'none';
      $('#papers', el).innerHTML = !ready ? '<p class="muted">Pick a buyer and a car, and the right papers show here.</p>'
        : (c => paperList(pk, FM.packItems(pk.items, { ...c, spots: true }, pk.mine), FM.packItems(pk.items, c, pk.mine), now()))(dealContext({ ...x, ...v, papers: now()?.papers }));
    };
    // The dealership's own PDFs on this deal. They save on their own, apart from the rest of the form.
    const now = () => { const o = d && (byId('deals', d.id) || d); return o && { ...o, papers: { ...o.papers, ...just } }; };
    let just = {}; // what was just added or taken out, before the database says so
    let spots = [], reopen = false; // a new deal is saved first, then opens again to take the PDFs
    // keys: what to show. asked: what this deal prints, so a spot that is only in keys may stay empty.
    const paperList = (pk, keys, asked, deal) => {
      const left = FM.ownMissing(asked, deal), empty = FM.ownMissing(keys, deal), used = {};
      const row = k => {
        if (!FM.OWN.includes(k)) return `<li><span>${esc(FM.formName(k))}</span></li>`;
        const p = FM.ownPaper(deal, k), first = p && used[p.id]; if (p && !first) used[p.id] = k;
        return `<li class="own ${p ? 'has' : left.includes(k) ? 'no' : ''}"><span>${esc(FM.formName(k).replace(' (your PDF)', ''))}<small>${p ? (first ? `In the same PDF as the ${FM.ownShort[first]}` : `${esc(p.name)} · ${p.pages} page${p.pages === 1 ? '' : 's'}`) : esc(FM.formNote(k)) + (left.includes(k) ? '' : '. Optional: a car this old doesn\'t need one')}</small></span>
          ${p ? `<button type="button" class="linkbtn" data-oo="${k}">Open</button><button type="button" class="linkbtn" data-or="${k}">Remove</button>` : `<button type="button" class="btn small" data-oa="${k}">Add PDF</button>`}</li>`;
      };
      return `<b>${esc(pk.name)}</b>${left.length ? `<p class="need">${left.length === 1 ? '1 paper' : left.length + ' papers'} still to add. Print ${left.length === 1 ? 'it' : 'them'} in DealerCenter for this deal, save as PDF, and add ${left.length === 1 ? 'it' : 'them'} here.</p>` : ''}
        <ol class="paperlist">${keys.map(row).join('')}</ol>${empty.length > 1 ? `<button type="button" class="btn small" data-oa="${empty.join(' ')}">${empty.length === 3 ? 'One PDF has all three' : 'One PDF has both'}</button>` : ''}`;
    };
    $('#papers', el).onclick = async e => {
      const b = e.target.closest('[data-oa],[data-oo],[data-or]'); if (!b) return;
      if (!d) { reopen = true; return $('#save', el).click(); }
      if (b.dataset.oa) { spots = b.dataset.oa.split(' '); $('#ownpdf', el).value = ''; return $('#ownpdf', el).click(); }
      const k = b.dataset.oo || b.dataset.or, p = FM.ownPaper(now(), k); if (!p) return;
      try {
        if (b.dataset.oo) return await PP.open(papersCtx(), p);
        const same = FM.OWN.filter(o => FM.ownPaper(now(), o)?.id === p.id);
        if (!ask(`Take "${p.name}" out of this deal?${same.length > 1 ? ` It holds the ${same.map(o => FM.ownShort[o]).join(', ')}.` : ''} Packs you already printed keep their copy in the deal jacket.`)) return;
        await PP.remove(papersCtx(), d.id, same); just = { ...just, ...Object.fromEntries(same.map(o => [o, null])) }; calc(); toast('Taken out');
      } catch (err) { toast(explain(err), 9000); }
    };
    $('#ownpdf', el).onchange = async e => {
      const file = e.target.files[0]; if (!file) return;
      try {
        toast('Adding ' + file.name + '…', 30000);
        const pdf = await PP.readPdf(file);
        const line = await PP.add(papersCtx(), d.id, spots, pdf); just = { ...just, ...Object.fromEntries(spots.map(o => [o, line])) }; calc(); toast(`${file.name} is on this deal`);
      } catch (err) { toast(`${file.name} wasn't added: ${explain(err)}`, 9000); }
    };
    const calc = () => {
      sync();
      const v = readForm(f);
      const r = L.desk(v);
      const car = byId('vehicles', v.vehicle_id);
      const g = L.gross(v, car || {});
      $('#sum', el).innerHTML = `
        <div class="row"><span>Selling price</span><b>${money(v.price)}</b></div>
        ${+v.doc_fee ? `<div class="row"><span>Doc fee</span><span>${money(v.doc_fee)}</span></div>` : ''}
        <div class="row"><span>Sales tax</span><span>${money(r.salesTax)}</span></div>
        ${r.inventoryTax ? `<div class="row"><span>Inventory tax</span><span>${money(r.inventoryTax)}</span></div>` : ''}
        <div class="row"><span>Title and state fees</span><span>${money(r.govFees)}</span></div>
        ${r.lenderFee ? `<div class="row"><span>Lender fee</span><span>${money(r.lenderFee)}</span></div>` : ''}
        <div class="row"><span>Total cash price</span><b>${money(r.totalCashPrice)}</b></div>
        <div class="row"><span>Total down</span><span>${money(r.totalDown)}</span></div>
        ${r.negativeEquity ? `<div class="row"><span>Negative equity</span><span>${money(r.negativeEquity)}</span></div>` : ''}<hr>
        ${fin() ? `<div class="row"><span>Amount financed</span><b>${money(r.amountFinanced)}</b></div>
        <div class="big">${money(r.payment)}<span class="muted" style="font-size:13px;font-weight:600"> ${esc((L.FREQ[v.frequency] || '').toLowerCase())}</span></div>
        <div class="row"><span>Payments</span><span>${r.term}${r.lastPayment && r.lastPayment !== r.payment ? ` (last ${money(r.lastPayment)})` : ''}</span></div>
        <div class="row"><span>Finance charge</span><span>${money(r.financeCharge)}</span></div>
        <div class="row"><span>Total of payments</span><span>${money(r.totalOfPayments)}</span></div>
        ${r.paymentTooLow ? '<p class="warn-text">That payment doesn\'t cover the interest.</p>' : ''}`
        : r.owedToBuyer ? `<div class="row warn-text"><span>You owe the buyer</span><b>${money(r.owedToBuyer)}</b></div>` : `<div class="row"><span>${f.type.value === 'wholesale' ? 'Due from buyer' : 'Balance due'}</span><b>${money(Math.max(0, r.amountFinanced))}</b></div>`}
        <div class="row"><span>Total sale price</span><b>${money(r.totalSalePrice)}</b></div>
        ${car ? `<hr><div class="row"><span>Front gross</span><b>${money(g.front)}</b></div>${g.back ? `<div class="row"><span>Back gross</span><span>${money(g.back)}</span></div><div class="row"><span>Total gross</span><b>${money(g.total)}</b></div>` : ''}` : ''}${fixList(v)}`;
      papers(v, car);
      return r;
    };
    f.oninput = calc; f.onchange = e => {
      const n = e.target.name;
      if (n === 'vehicle_id') { const car = byId('vehicles', e.target.value); if (car?.price) f.price.value = +car.special_price > 0 ? car.special_price : car.price; }
      if (n === 'type' && !d) {
        const ws = e.target.value === 'wholesale', def = feeDefaults();
        f.doc_fee.value = ws ? 0 : S.dealer.docFee ?? 150;
        L.FEE_KEYS.forEach(k => { f[k].value = ws ? 0 : def[k] || ''; });
        f.tax_status.value = ws ? 'resale' : e.target.value === 'bhph' && S.dealer.sfPermit ? 'deferred' : '';
      }
      // A car leaving Texas isn't titled or registered here, so those fees come off.
      if (n === 'tax_status' && e.target.value === 'out_of_state') for (const k of ['license_fee', 'reg_fee', 'title_fee', 'deputy_fee', 'proc_fee', 'mobility_fee', 'insp_fee', 'emissions_fee', 'rb_fee', 'ev_fee']) f[k].value = '';
      // An in-house car that comes back and is sold in-house again the same year carries no inventory tax.
      if (['vehicle_id', 'type', 'date'].includes(n) && (!f.vit_type.value || f.vit_type.value === autoVit)) {
        const v = readForm(f); f.vit_type.value = autoVit = v.vehicle_id && v.date && T.autoType(S.all, { ...v, id: d?.id }) === 'SS' ? 'SS' : '';
      }
      // The day to file the title by follows the deal until someone types their own.
      if (['stage', 'type', 'date', 'tax_status'].includes(n) && (!f.title_due.value || f.title_due.value === autoDue)) {
        const v = readForm(f), sold = ['sold', 'needs_financing', 'in_transit'].includes(v.stage) && v.type !== 'wholesale' && v.tax_status !== 'out_of_state';
        f.title_due.value = autoDue = sold ? CP.titleDue({ ...v, date: v.date || L.today() }) : '';
      }
      calc();
    };
    calc();
    $('#tdecode', el).onclick = async () => {
      const vin = f.trade_vin.value.toUpperCase().replace(/[^A-Z0-9]/g, '');
      if (vin.length !== 17) return toast('Enter the 17-character trade VIN');
      try { const r = await L.decodeVin(vin); if (r.year) f.trade_year.value = r.year; if (r.make) f.trade_make.value = r.make; if (r.model) f.trade_model.value = r.model; calc(); }
      catch (e) { toast('Couldn\'t reach the VIN database'); }
    };
    $('#newc', el).onclick = () => customerForm(null, (id, data) => {
      setTimeout(() => {
        const c = byId('customers', id) || data;
        if (c) { el.dataset.dirty = '1'; f.customer_id.insertAdjacentHTML('beforeend', `<option value="${id}" selected>${esc(L.customerName(c))}</option>`); f.cobuyer_id.insertAdjacentHTML('beforeend', `<option value="${id}">${esc(L.customerName(c))}</option>`); }
        f.customer_id.value = id;
      }, 300);
    });
    const collect = () => {
      const v = readForm(f), r = calc();
      if (v.cobuyer_id === v.customer_id) v.cobuyer_id = '';
      return L.clean(L.DEAL_FIELDS, { ...v, amount_financed: r.amountFinanced, payment: L.isFinanced(v.type) ? r.payment : 0, term: L.isFinanced(v.type) ? r.term : 0, total_sale_price: r.totalSalePrice });
    };
    busy($('#save', el), async () => {
      const v = readForm(f), again = reopen; reopen = false;
      if (!v.customer_id || !v.vehicle_id) return toast('Pick a buyer and a car');
      const bad = L.badNumbers(L.DEAL_FIELDS, v);
      if (bad.length) return toast(bad.join('. ') + '.');
      if (L.isFinanced(v.type) && !(+v.term > 0) && !(+v.target_payment > 0)) return toast('Enter the number of payments');
      const data = collect();
      if (d && !isManager() && d.stage === 'sold') {
        const locked = Object.keys(R.changedFields(d, data)).filter(k => !L.AFTER_SALE_FIELDS.includes(k));
        if (locked.length) return toast('This deal is sold. Only a manager can change its ' + locked.slice(0, 3).map(k => k.replace(/_/g, ' ')).join(', ') + '.');
      }
      const warn = R.dealWarnings(data, d?.id, S.data.deals);
      const car = byId('vehicles', data.vehicle_id);
      warn.push(...R.dealSanity(data, CP.firstPaymentOff(data)));
      if (d?.stage === 'sold' && data.stage === 'sold' && ['price', 'cash_down', 'trade_allowance', 'apr', 'term'].some(k => (+d[k] || 0) !== (+data[k] || 0))) warn.push('This deal is already sold. Changing its numbers means the signed papers no longer match. Print and sign them again.');
      if (car?.deleted) warn.push('This car was deleted from inventory.');
      if (car?.acquired && data.date && data.stage !== 'pending' && data.stage !== 'cancelled' && data.date < car.acquired) warn.push(`The sale date is before the day this car was bought (${car.acquired}).`);
      if (d?.stage === 'sold' && data.stage !== 'sold') warn.push(`This undoes a sold deal. The car goes back to ${data.stage === 'cancelled' ? 'available' : 'pending'}.`);
      if (!okWith(warn)) return;
      const before = d ? { ...byId('deals', d.id) || d } : null;
      const r = await store.save('deals', d?.id, data, { base: d });
      await store.afterDeal(before, { ...(before || {}), ...r.changes, id: r.id });
      close(); if (r.state !== 'queued') toast(again ? 'Deal saved. Now add your PDFs' : r.state === 'same' ? 'Nothing changed' : 'Deal saved');
      await tradeToStock({ ...data, id: r.id }, before);
      if (again && byId('deals', r.id)) dealForm(byId('deals', r.id));
    });
    busy($('#del', el), async () => {
      const car = byId('vehicles', d.vehicle_id);
      if (!ask(`Delete deal #${d.deal_no || ''}${d.stage === 'sold' ? ', which is marked sold' : ''}?${car && d.stage !== 'cancelled' ? ` ${L.vehicleName(car)} goes back to available.` : ''} You can bring the deal back from Settings, Recently deleted.`)) return;
      await store.remove('deals', d.id); await store.afterDeal(d, null); close(); toast('Deal deleted');
    }, 'delete it');
    $('#money', el)?.addEventListener('click', () => TX.moneyDialog(taxCtx(), { ...d, ...collect() }));
    $('#credit', el)?.addEventListener('click', () => creditApp({ ...(d || {}), ...readForm(f) }));
    $('#jacket', el)?.addEventListener('click', () => printDialog({ ...now(), ...collect() }, 'jacket'));
    busy($('#printpack', el), async () => {
      const deal = { ...(now() || {}), ...collect() };
      await printPack(deal, dealContext(deal, await paidOn(d?.id)), FM.packFor(S.dealer, deal, byId('vehicles', deal.vehicle_id)));
    }, 'print it');
    $('#forms', el).onclick = () => {
      const v = readForm(f);
      if (!v.customer_id || !v.vehicle_id) return toast('Pick a buyer and a car first');
      printDialog({ ...(now() || {}), ...collect() });
    };
  });
}
/** A trade on a sold deal becomes a car in inventory, at what it was taken in for. */
async function tradeToStock(d, was = null) {
  if (!['sold', 'in_transit'].includes(d.stage) || !FM.hasTrade(d)) return;
  const vin = String(d.trade_vin || '').toUpperCase();
  const had = S.data.vehicles.find(v => v.from_deal === d.id);
  if (had && was && (+was.trade_allowance || 0) !== (+d.trade_allowance || 0) && (+had.cost || 0) === (+was.trade_allowance || 0) && isManager()
    && ask(`The trade-in allowance changed. Change the cost of ${L.vehicleName(had)} in inventory to ${money(d.trade_allowance)} too?`)) await store.save('vehicles', had.id, { cost: +d.trade_allowance || 0 }, { base: had });
  if (S.all.vehicles.some(v => v.from_deal === d.id || (vin && v.vin === vin && L.isLive(v) && v.status !== 'sold'))) return;
  if (!ask(`Add the trade-in to inventory?\n\n${FM.tradeName(d)}, at a cost of ${money(d.trade_allowance)}. Change the cost on the car if it was worth less than the allowance.`)) return;
  await store.save('vehicles', null, { ...L.clean(L.VEHICLE_FIELDS, { stock: nextStock(), vin, year: d.trade_year, make: d.trade_make || (d.trade_year ? '' : d.trade_desc), model: d.trade_model, body: d.trade_body, color: d.trade_color, miles: d.trade_miles, cost: d.trade_allowance, status: 'available', title: +d.trade_payoff > 0 ? 'missing' : 'in_hand', source: 'trade', acquired: d.date, warranty: 'as_is', seller_name: L.customerName(byId('customers', d.customer_id) || {}) }), from_deal: d.id }, { isNew: true });
  toast('Trade-in added to inventory');
}
function nextDealNo() {
  const n = S.data.deals.map(d => parseInt(String(d.deal_no).replace(/\D/g, ''), 10)).filter(Number.isFinite);
  return String((n.length ? Math.max(...n) : 100) + 1);
}
// ----- approvals -----
VIEWS.approvals = main => {
  const tab = ui('aTab', 'pending');
  const rows = S.data.approvals.filter(a => tab === 'pending' ? a.status === 'pending' : a.status !== 'pending');
  const label = a => {
    const rec = byId(a.collection, a.docId);
    const what = a.collection === 'vehicles' ? 'car' : a.collection === 'deals' ? 'deal' : 'customer';
    const name = rec ? (a.collection === 'vehicles' ? L.vehicleName(rec) : a.collection === 'deals' ? 'deal ' + (rec.deal_no || '') : L.customerName(rec))
      : a.collection === 'vehicles' ? L.vehicleName(a.changes || {}) : '';
    return (a.docId ? 'Change ' : 'New ') + what + (name ? ': ' + name : '');
  };
  main.innerHTML = head('Approvals') + `
    <p class="muted">Assistants can read everything and update customers and car details. Money, titles, marking cars sold and deals wait here for ${isManager() ? 'your' : 'a manager\'s'} OK.</p>
    <div class="seg" style="margin-bottom:12px"><button data-t="pending" class="${tab === 'pending' ? 'on' : ''}">Waiting</button><button data-t="done" class="${tab === 'done' ? 'on' : ''}">Answered</button></div>
    ${rows.map(a => `<div class="card"><div style="display:flex;justify-content:space-between;gap:10px;flex-wrap:wrap"><h2 style="margin:0">${esc(label(a))}</h2>
      <span class="muted">${esc(a.assistant)} · ${new Date(a.created).toLocaleString()}</span></div>
      ${a.reason ? `<p>“${esc(a.reason)}”</p>` : ''}
      <table class="diff"><thead><tr><th>Field</th>${a.before ? '<th>Now</th>' : ''}<th>${a.before ? 'Change to' : 'Value'}</th></tr></thead><tbody>
      ${Object.entries(a.changes || {}).map(([k, v]) => `<tr><td>${esc(k.replace(/_/g, ' '))}</td>${a.before ? `<td class="muted">${esc(fmtVal(k, a.before[k]))}</td>` : ''}<td><b>${esc(fmtVal(k, v))}</b></td></tr>`).join('')}
      </tbody></table>
      ${a.status === 'pending' ? (isManager() ? `<div class="actions"><button class="btn" data-deny="${a.id}">Deny</button><button class="btn good" data-ok="${a.id}">Approve</button></div>` : '')
        : `<p>${pill({ approved: 'Approved', denied: 'Denied' }, a.status)} <span class="muted">by ${esc(a.decidedBy || '')}</span></p>`}
    </div>`).join('') || '<div class="card empty">Nothing waiting.</div>'}`;
  $$('[data-t]', main).forEach(b => b.onclick = () => { UI.aTab = b.dataset.t; render(true); });
  $$('[data-ok]', main).forEach(b => busy(b, () => decide(S.data.approvals.find(a => a.id === b.dataset.ok), true)));
  $$('[data-deny]', main).forEach(b => busy(b, () => decide(S.data.approvals.find(a => a.id === b.dataset.deny), false)));
};
function fmtVal(k, v) {
  if (v === undefined || v === null || v === '') return '—';
  if (k === 'status') return L.VEHICLE_STATUS[v] || L.STAGE[v] || L.CUST_STATUS[v] || v;
  if (k === 'stage') return L.STAGE[v] || v;
  if (k === 'title') return L.TITLE[v] || v;
  if (k === 'customer_id') { const c = byId('customers', v); return c ? L.customerName(c) : v; }
  if (k === 'vehicle_id') { const c = byId('vehicles', v); return c ? L.vehicleName(c) : v; }
  if (['price', 'cost', 'recon', 'doc_fee', 'cash_down', 'payment', 'amount_financed', 'trade_allowance', 'trade_payoff', 'gap', 'service_contract', 'title_fees', 'other_fees', 'target_payment', 'total_sale_price', 'special_price', 'msrp', 'min_down', 'pack', 'write_down', 'back_gross', ...L.FEE_KEYS].includes(k)) return money(v);
  return String(v);
}
async function decide(a, ok) {
  if (!a) return;
  try {
    if (ok) {
      let data = { ...a.changes };
      const now = byId(a.collection, a.docId);
      if (a.docId && !L.isLive(now)) return toast('That record was deleted, so there\'s nothing to change. Deny the request instead.');
      const moved = now && a.before ? Object.keys(a.changes).filter(k => R.norm(k, now[k]) !== R.norm(k, a.before[k]) && R.norm(k, now[k]) !== R.norm(k, a.changes[k])) : [];
      if (moved.length && !ask(`Changed since the assistant asked: ${moved.map(k => `${k.replace(/_/g, ' ')} is now ${fmtVal(k, now[k])}`).join(', ')}.\n\nApprove the assistant's value anyway?`)) return;
      if (a.collection === 'deals') {
        const base = a.docId ? byId('deals', a.docId) || {} : { type: 'bhph', stage: 'pending', date: L.today(), frequency: 'monthly', deal_no: nextDealNo(),
          doc_fee: S.dealer.docFee ?? 150, tax_rate: S.dealer.taxRate ?? 6.25, inv_tax_rate: T.vitRate(S.dealer, L.today().slice(0, 4)), ...feeDefaults() };
        // One title and license amount from an assistant replaces the separate fee lines.
        if ('title_fees' in data && !L.FEE_KEYS.some(k => k in data)) for (const f of L.FEE_LINES) if (f[2]) data[f[0]] = 0;
        const full = { ...base, ...data };
        full.title_fees = L.govFees(full); data.title_fees = full.title_fees;
        const r = L.desk(full);
        data = { ...(a.docId ? {} : base), ...data, amount_financed: r.amountFinanced, payment: L.isFinanced(full.type) ? r.payment : 0, term: L.isFinanced(full.type) ? r.term : 0, total_sale_price: r.totalSalePrice };
      }
      if (a.collection === 'vehicles' && !a.docId) data = { status: 'available', title: 'in_hand', acquired: L.today(), ...data };
      if (a.collection === 'vehicles' && data.status === 'sold' && !data.sold_date) data.sold_date = L.today();
      const r = await store.save(a.collection, a.docId, data, { base: now });
      if (a.collection === 'deals') await store.afterDeal(now, { ...(now || {}), ...data, id: r.id });
    }
    await settle(F.updateDoc(dref('approvals', a.id), { status: ok ? 'approved' : 'denied', decidedBy: me(), decided: Date.now() }));
    logActivity(ok ? 'approved' : 'denied', a.assistant + ': ' + a.collection);
    toast(ok ? 'Approved and saved' : 'Denied');
  } catch (e) { toast('Couldn\'t save: ' + explain(e)); }
}

// ----- website add-on -----
VIEWS.website = main => {
  const slug = S.dealer.slug || slugify(S.dealer.name);
  const live = S.dealer.slug && S.dealer.siteEnabled;
  const url = siteUrl(slug);
  main.innerHTML = head('Website') + `
    <div class="card"><h2>Your inventory website</h2>
      <p class="muted">Cars that are in stock and have a price show on your site with their year, make, model, miles and price. Cost, recon and customer info never show. Visitors can ask about a car, and it lands in Customers → Website leads.</p>
      <form class="form" id="wf">
        ${field('slug', 'Web address', slug, { attrs: `${S.dealer.slug ? 'readonly' : ''} pattern="[a-z0-9-]{3,40}"` })}
        ${field('tagline', 'Headline', S.dealer.tagline || 'Quality used cars, honest prices')}
        ${field('hours', 'Hours', S.dealer.hours || 'Mon–Sat 10am–7pm')}
        ${field('about', 'About you', S.dealer.about || '', { type: 'textarea', wide: true })}
      </form>
      <p>Address: <a href="${esc(url)}" target="_blank" id="sitelink">${esc(url)}</a> ${live ? '<span class="pill active">Live</span>' : '<span class="pill">Off</span>'}</p>
      <div class="actions">${live ? '<button class="btn" id="off">Take site offline</button>' : ''}<button class="btn" id="sync">Republish all cars</button><button class="btn primary" id="pub">${live ? 'Save' : 'Publish site'}</button></div>
    </div>`;
  const f = $('#wf');
  f.slug.oninput = () => { f.slug.value = slugify(f.slug.value); $('#sitelink').textContent = siteUrl(f.slug.value); };
  const publish = async enabled => {
    const v = readForm(f);
    const s = S.dealer.slug || slugify(v.slug);
    if (s.length < 3) return toast('Pick a longer web address');
    const site = { dealerId: S.dealer.id, enabled, name: S.dealer.name, phone: S.dealer.phone || '', street: S.dealer.street || '', city: S.dealer.city || '',
      state: S.dealer.state || '', zip: S.dealer.zip || '', prequalUrl: addon('credit') && S.dealer.credit?.onSite ? S.dealer.credit.prequalUrl || '' : '', tagline: v.tagline, hours: v.hours, about: v.about, updated: Date.now() };
    try {
      if (!S.dealer.slug) {
        const exists = await F.getDoc(F.doc(db, 'sites', s)).then(x => x.exists()).catch(() => true);
        if (exists) return toast('That web address is taken. Try another.');
      }
      await F.setDoc(F.doc(db, 'sites', s), site);
      await F.updateDoc(dref(), { slug: s, siteEnabled: enabled, tagline: v.tagline, hours: v.hours, about: v.about });
      S.dealer.slug = s; S.dealer.siteEnabled = enabled; S.formDirty = false; watchLeads();
      if (enabled) await syncSite();
      toast(enabled ? 'Website published' : 'Website offline');
    } catch (e) { toast('Couldn\'t publish: ' + explain(e)); }
  };
  busy($('#pub'), () => publish(true), 'publish');
  $('#off')?.addEventListener('click', () => publish(false));
  busy($('#sync'), async () => { await syncSite(); toast('Cars republished'); }, 'republish');
};
async function syncSite() {
  if (PHONE) return PHONE.syncSite();
  if (!S.dealer.slug) return;
  const existing = await F.getDocs(F.collection(db, 'sites', S.dealer.slug, 'cars'));
  const keep = new Set();
  for (const v of S.data.vehicles) { await publishCar(v.id, v); if (v.status !== 'sold' && v.price > 0) keep.add(v.id); }
  for (const d of existing.docs) if (!keep.has(d.id)) await unpublish(d.id);
}

// ----- lenders add-on (RouteOne / Dealertrack) -----
VIEWS.lenders = main => {
  const l = S.dealer.lenders || {};
  main.innerHTML = head('Lenders') + `
    <div class="card"><h2>Your lender portals</h2>
      <p class="muted">Each dealership uses its own RouteOne and Dealertrack accounts. Save your dealer numbers here. On any financed deal, <b>Credit application</b> builds the full application from the deal and customer, ready to send in your portal.</p>
      <form class="form" id="lf">
        ${field('routeone_id', 'RouteOne dealer ID', l.routeone_id)}${field('dealertrack_id', 'Dealertrack dealer ID', l.dealertrack_id)}
        ${field('other', 'Other lenders you use (one per line)', l.other, { type: 'textarea', wide: true })}
      </form>
      <div class="actions"><a class="btn" href="https://www.routeone.net" target="_blank" rel="noopener">Open RouteOne</a><a class="btn" href="https://www.dealertrack.com" target="_blank" rel="noopener">Open Dealertrack</a><button class="btn primary" id="save">Save</button></div>
      <p class="muted" style="font-size:12px">Sending straight into RouteOne or Dealertrack with one click needs Dealer Desk to be an approved partner with them. Until then, the credit application is built here and copied or downloaded into your portal.</p>
    </div>
    <div class="card"><h2>Financed deals</h2>${S.data.deals.filter(d => d.type !== 'cash' && d.stage !== 'cancelled').map(d => `<table><tbody>${dealRow(d, true)}</tbody></table>`).join('') || '<p class="muted">No financed deals yet.</p>'}</div>`;
  $('#save').onclick = async () => { await saveSettings({ lenders: readForm($('#lf')) }); };
  $$('[data-d]', main).forEach(r => r.onclick = () => creditApp(S.data.deals.find(d => d.id === r.dataset.d)));
};
function creditApp(d) {
  const c = byId('customers', d.customer_id) || {}, v = byId('vehicles', d.vehicle_id) || {};
  const r = L.desk(d);
  const app = {
    dealer: { name: S.dealer.name, phone: S.dealer.phone, address: [S.dealer.street, S.dealer.city, S.dealer.state, S.dealer.zip].filter(Boolean).join(', '),
      routeone_id: S.dealer.lenders?.routeone_id || '', dealertrack_id: S.dealer.lenders?.dealertrack_id || '' },
    applicant: { first: c.first, middle: c.middle, last: c.last, dob: c.dob, phone: c.phone, email: c.email, street: c.street, city: c.city, state: c.state, zip: c.zip,
      dl_number: c.dl_number, dl_state: c.dl_state, dl_expiry: c.dl_expiry },
    home_job_and_income: Object.fromEntries(L.CREDIT_FIELDS.map(k => [k, k === 'res_type' ? L.RES_TYPE[c[k]] || '' : k === 'pay_period' ? L.PAY_PERIOD[c[k]] || '' : c[k] ?? ''])),
    vehicle: { vin: v.vin, year: v.year, make: v.make, model: v.model, trim: v.trim, miles: v.miles, stock: v.stock, condition: 'Used' },
    structure: { cash_price: +d.price || 0, doc_fee: +d.doc_fee || 0, sales_tax: r.salesTax, title_fees: r.govFees, service_contract: +d.service_contract || 0,
      gap: +d.gap || 0, trade_allowance: +d.trade_allowance || 0, trade_payoff: +d.trade_payoff || 0, cash_down: +d.cash_down || 0,
      amount_financed: r.amountFinanced, apr: +d.apr || 0, term: r.term, payment: r.payment, frequency: d.frequency, lender: d.lender || '' },
  };
  const rows = (t, o) => `<h3>${t}</h3><table>${Object.entries(o).map(([k, val]) => `<tr><td class="muted">${esc(k.replace(/_/g, ' '))}</td><td><b>${esc(typeof val === 'number' && !['term', 'apr', 'year', 'miles'].includes(k) ? money(val) : val ?? '')}</b></td></tr>`).join('')}</table>`;
  const missing = ['first', 'last', 'dob', 'phone', 'street', 'city', 'state', 'zip'].filter(k => !c[k]);
  modal(`<h2>Credit application · deal ${esc(d.deal_no || '')}</h2>
    ${missing.length ? `<p class="warn-text">Missing for the lender: ${missing.join(', ')}. Add them on the customer. The Social Security number is typed in your lender's site, not here.</p>` : '<p class="muted">The Social Security number is typed in your lender\'s site. Dealer Desk doesn\'t keep it.</p>'}
    <div class="grid2"><div>${rows('Applicant', app.applicant)}${rows('Home, job and income', Object.fromEntries(Object.entries(app.home_job_and_income).filter(([, val]) => val !== '')))}</div><div>${rows('Vehicle', app.vehicle)}${rows('Deal structure', app.structure)}</div></div>
    <div class="actions"><button class="btn" id="copy">Copy all</button><button class="btn" id="json">Download file</button><button class="btn" onclick="window.print()">Print</button><button class="btn primary" data-close>Done</button></div>`, el => {
    const txt = Object.entries(app).map(([s, o]) => s.toUpperCase() + '\n' + Object.entries(o).map(([k, val]) => `${k.replace(/_/g, ' ')}: ${val ?? ''}`).join('\n')).join('\n\n');
    $('#copy', el).onclick = () => navigator.clipboard.writeText(txt).then(() => toast('Copied'));
    $('#json', el).onclick = () => {
      const a = document.createElement('a');
      a.href = URL.createObjectURL(new Blob([JSON.stringify(app, null, 2)], { type: 'application/json' }));
      a.download = `credit-app-${d.deal_no || 'deal'}.json`; a.click();
    };
  });
}

// ----- credit add-on -----
const CREDIT_PROVIDERS = { '700credit': '700Credit (QuickQualify)', isoftpull: 'iSoftpull', cbc: 'CBC / Credit Bureau Connection', other: 'Other' };
VIEWS.credit = main => {
  const c = S.dealer.credit || {};
  main.innerHTML = head('Credit') + `
    <div class="card"><h2>Credit checks</h2>
      <p class="muted">Credit reports come from a credit provider that your dealership signs up with (they check your license and business first; that's the law for pulling credit).
      Most give you a <b>pre-qualification link</b>: the customer fills it in on their phone, it's a soft pull that doesn't hurt their score, and the results go to your provider account. Paste your link here and Dealer Desk sends it to customers and shows it on your website.</p>
      <form class="form" id="crf">
        ${field('provider', 'Your credit provider', c.provider || '700credit', { options: CREDIT_PROVIDERS })}
        ${field('account', 'Your account / dealer number', c.account)}
        ${field('prequalUrl', 'Your pre-qualification link', c.prequalUrl, { type: 'url', wide: true, attrs: 'placeholder="https://…"' })}
        <label class="check wide"><input type="checkbox" name="onSite" ${c.onSite ? 'checked' : ''}><div><b>Show "Get pre-qualified" on my website</b><span>Visitors can check their credit before they come in.</span></div></label>
      </form>
      <div class="actions"><button class="btn primary" id="save">Save</button></div>
      <p class="muted" style="font-size:12px">Full credit reports and hard pulls run inside your provider's portal. Running them from this screen needs your provider's API access, which they turn on after you sign up with them; then it can be connected here.</p>
    </div>
    <div class="card"><h2>Send the link to a customer</h2>${S.data.customers.filter(x => !['sold', 'lost'].includes(x.status)).slice(0, 50).map(x => `<div class="check" style="align-items:center"><div style="flex:1"><b>${esc(L.customerName(x))}</b><span>${esc(x.phone || x.email || 'no phone or email')}</span></div><button class="btn small" data-pq="${x.id}" ${c.prequalUrl ? '' : 'disabled'}>Send link</button></div>`).join('') || '<p class="muted">No customers yet.</p>'}</div>`;
  $('#save').onclick = async () => {
    const v = readForm($('#crf'));
    if (v.prequalUrl && !/^https:\/\//.test(v.prequalUrl)) return toast('The link should start with https://');
    S.formDirty = false;
    await F.updateDoc(dref(), { credit: { provider: v.provider, account: v.account, prequalUrl: v.prequalUrl, onSite: v.onSite } });
    if (S.dealer.slug) await F.updateDoc(F.doc(db, 'sites', S.dealer.slug), { prequalUrl: v.onSite ? v.prequalUrl : '' }).catch(() => {});
    toast('Saved');
  };
  $$('[data-pq]', main).forEach(b => b.onclick = () => sendPrequal(S.data.customers.find(x => x.id === b.dataset.pq)));
};
function sendPrequal(c) {
  const url = S.dealer.credit?.prequalUrl;
  const text = `Hi ${c.first || ''}, this is ${S.dealer.name}. You can check if you pre-qualify here (it won't affect your credit score): ${url}`;
  modal(`<h2>Send pre-qual link to ${esc(L.customerName(c))}</h2><div class="mono">${esc(text)}</div>
    <div class="actions">${c.phone ? `<a class="btn primary" href="sms:${esc(c.phone.replace(/[^\d+]/g, ''))}?&body=${encodeURIComponent(text)}" id="sms">Text it</a>` : ''}
    ${c.email ? `<a class="btn" href="mailto:${esc(c.email)}?subject=${encodeURIComponent('Get pre-qualified at ' + S.dealer.name)}&body=${encodeURIComponent(text)}" id="mail">Email it</a>` : ''}
    <button class="btn" id="cp">Copy</button><button class="btn" data-close>Close</button></div>`, el => {
    $('#cp', el).onclick = () => navigator.clipboard.writeText(text).then(() => toast('Copied'));
    $$('#sms, #mail', el).forEach(a => a.addEventListener('click', () => {
      store.addNote({ customer_id: c.id, text: 'Sent credit pre-qualification link' }).catch(() => {});
    }));
  });
}

// ----- AI assistants add-on -----
VIEWS.assistants = async main => {
  main.innerHTML = head('AI assistants', isManager() ? '<button class="btn primary" id="add">Connect an assistant</button>' : '') + `
    <div class="card"><p>Give each assistant (Claude, ChatGPT and others) its own connector address. They can read your inventory, customers and deals, add customers and notes, and fix car details.
      Prices, costs, titles, marking cars sold and deals come to <a href="#/approvals">Approvals</a> first. Turn any assistant off here and the others keep working.</p>
      <div id="list" class="muted">Loading…</div></div>
    <div class="card"><h2>Recent activity</h2><div id="act" class="muted">Loading…</div></div>`;
  $('#add')?.addEventListener('click', addAssistant);
  const [as, act] = await Promise.all([
    F.getDocs(F.query(F.collection(db, 'assistantKeys'), F.where('dealerId', '==', S.dealer.id))).catch(() => ({ docs: [] })),
    F.getDocs(F.query(dcol('activity'), F.orderBy('at', 'desc'), F.limit(40))),
  ]);
  if (!$('#list')) return;
  $('#list').innerHTML = as.docs.length ? `<table><thead><tr><th>Assistant</th><th>Added</th><th>Last used</th><th>On</th><th></th></tr></thead><tbody>${as.docs.map(d => {
    const a = d.data();
    return `<tr><td><b>${esc(a.name)}</b></td><td>${new Date(a.created).toLocaleDateString()}</td><td>${a.lastUsed ? new Date(a.lastUsed).toLocaleString() : 'Not yet'}</td>
      <td>${a.enabled ? '<span class="pill active">On</span>' : '<span class="pill lost">Off</span>'}</td>
      <td>${isManager() ? `<button class="btn small" data-tog="${d.id}" data-on="${a.enabled ? 1 : 0}">${a.enabled ? 'Turn off' : 'Turn on'}</button> <button class="btn small danger" data-rm="${d.id}">Remove</button>` : ''}</td></tr>`;
  }).join('')}</tbody></table>` : 'No assistants connected yet.';
  $('#act').innerHTML = act.docs.length ? `<table><tbody>${act.docs.map(d => { const a = d.data(); return `<tr><td>${new Date(a.at).toLocaleString()}</td><td><b>${esc(a.who)}</b></td><td>${esc(a.tool)}</td><td class="muted" style="white-space:normal">${esc((a.detail || '').slice(0, 120))}</td></tr>`; }).join('')}</tbody></table>` : 'Nothing yet.';
  $$('[data-tog]').forEach(b => b.onclick = async () => { await F.updateDoc(F.doc(db, 'assistantKeys', b.dataset.tog), { enabled: b.dataset.on !== '1' }); render(true); });
  $$('[data-rm]').forEach(b => b.onclick = async () => { if (confirm('Remove this assistant? Its address stops working.')) { await F.deleteDoc(F.doc(db, 'assistantKeys', b.dataset.rm)); render(true); } });
};
function addAssistant() {
  modal(`<h2>Connect an assistant</h2>
    <form class="form" id="af" style="grid-template-columns:1fr">${field('name', 'Which assistant?', 'Claude', { attrs: 'list="anames"' })}
    <datalist id="anames"><option>Claude</option><option>ChatGPT</option><option>Gemini</option><option>Claude Duet</option><option>Copilot</option></datalist></form>
    <div id="out"></div>
    <div class="actions"><button class="btn" data-close>Close</button><button class="btn primary" id="make">Make its address</button></div>`, el => {
    $('#make', el).onclick = async () => {
      const name = $('#af', el).elements.name.value.trim() || 'Assistant';
      const key = newKey();
      const hash = await sha256(key);
      await F.setDoc(F.doc(db, 'assistantKeys', hash), { dealerId: S.dealer.id, dealerName: S.dealer.name, name, enabled: true, created: Date.now(), createdBy: me() });
      const url = connectorUrl(key);
      $('#make', el).remove();
      $('#out', el).innerHTML = `<p><b>${esc(name)}</b>'s connector address. Copy it now; it's only shown once.</p><div class="mono" id="u">${esc(url)}</div>
        <div class="actions" style="justify-content:flex-start"><button class="btn" id="cp">Copy</button></div>
        <p class="muted"><b>Claude:</b> Settings → Connectors → Add custom connector, paste the address.<br><b>ChatGPT:</b> Settings → Connectors (developer mode) → Create, paste the address, no authentication.</p>`;
      $('#cp', el).onclick = () => navigator.clipboard.writeText(url).then(() => toast('Copied'));
      logActivity('connected assistant', name);
    };
  });
}

// ----- team -----
VIEWS.team = async main => {
  main.innerHTML = head('Team', isManager() ? '<button class="btn primary" id="inv">Invite someone</button>' : '') + `<div class="card" id="mem">Loading…</div><div class="card" id="pend"></div>`;
  $('#inv')?.addEventListener('click', () => modal(`<h2>Invite to ${esc(S.dealer.name)}</h2>
    <form class="form" id="if">${field('email', 'Their email (the one they sign in with)', '', { type: 'email' })}${field('role', 'Role', 'sales', { options: { sales: 'Sales', manager: 'Manager', ...(S.role === 'owner' ? { owner: 'Owner' } : {}) } })}</form>
    <p class="muted">They sign in to Dealer Desk with that email and tap Join. Signing in with Google is quickest; with a password they confirm their email first.</p>
    <p class="muted"><b>Sales</b> add and work cars, customers and deals. <b>Managers</b> also delete, approve, change costs and change sold deals. <b>Owners</b> also change settings and the team.</p>
    <div class="actions"><button class="btn" data-close>Cancel</button><button class="btn primary" id="send">Invite</button></div>`, (el, close) => {
    $('#send', el).onclick = async () => {
      const v = readForm($('#if', el));
      if (!v.email.includes('@')) return toast('Enter an email');
      if (v.role === 'owner' && S.role !== 'owner') return toast('Only an owner can add owners');
      try { await F.setDoc(F.doc(db, 'invites', v.email.trim().toLowerCase()), { dealerId: S.dealer.id, dealerName: S.dealer.name, role: v.role, invitedBy: me(), at: Date.now() }); }
      catch (e) { return toast(/permission-denied/.test(e.code || '') ? 'Couldn\'t invite them. That email may have an invite waiting from another dealership; it frees up after 14 days, or they can sign in and answer it.' : 'Couldn\'t invite them: ' + explain(e), 8000); }
      close(); toast('Invite saved'); render(true);
    };
  }));
  const [m, inv] = await Promise.all([F.getDocs(dcol('members')), F.getDocs(F.query(F.collection(db, 'invites'), F.where('dealerId', '==', S.dealer.id))).catch(() => ({ docs: [] }))]);
  if (!$('#mem')) return;
  $('#mem').innerHTML = `<h2>People</h2><table><tbody>${m.docs.map(d => { const x = d.data(); return `<tr><td><b>${esc(x.name || x.email)}</b></td><td>${esc(x.email)}</td><td>${S.role === 'owner' && x.uid !== S.user.uid ? `<select data-role="${x.uid}" data-was="${esc(x.role)}" aria-label="Role of ${esc(x.name || x.email)}">${opts({ sales: 'Sales', manager: 'Manager', owner: 'Owner' }, x.role)}</select>` : esc(x.role)}</td>
    <td>${S.role === 'owner' && x.uid !== S.user.uid ? `<button class="btn small danger" data-rm="${x.uid}">Remove</button>` : ''}</td></tr>`; }).join('')}</tbody></table>`;
  $('#pend').innerHTML = `<h2>Invites waiting</h2>${inv.docs.length ? `<table><tbody>${inv.docs.map(d => `<tr><td>${esc(d.id)}</td><td>${esc(d.data().role)}</td><td>${isManager() ? `<button class="btn small" data-ci="${esc(d.id)}">Cancel</button>` : ''}</td></tr>`).join('')}</tbody></table>` : '<p class="muted">None.</p>'}`;
  $$('[data-rm]').forEach(b => b.onclick = async () => { if (confirm('Remove this person? They lose access right away.')) { await F.deleteDoc(dref('members', b.dataset.rm)); logActivity('removed member', b.dataset.rm); render(true); } });
  $$('[data-role]').forEach(b => b.onchange = async () => {
    if (b.value === 'owner' && !ask('Make this person an owner? Owners can change settings, the team and everything else.')) { b.value = b.dataset.was; return; }
    try { await F.updateDoc(dref('members', b.dataset.role), { role: b.value }); logActivity('changed role', b.dataset.role + ' to ' + b.value); b.dataset.was = b.value; toast('Role changed'); }
    catch (e) { b.value = b.dataset.was; toast('Couldn\'t change the role: ' + explain(e)); }
  });
  $$('[data-ci]').forEach(b => b.onclick = async () => { await F.deleteDoc(F.doc(db, 'invites', b.dataset.ci)); render(true); });
};

// ----- settings, add-ons and phone import -----
// ----- forms -----
const hostOf = u => new URL(u).hostname.split('.').slice(-2).join('.');
VIEWS.forms = main => {
  const blank = FM.blankContext(S.dealer);
  const missing = ['license', 'phone', 'street'].filter(k => !S.dealer[k]);
  const packs = FM.packsOf(S.dealer);
  main.innerHTML = head('Forms', '', 'To fill forms from a deal, open the deal and press Print') + `
    ${missing.length ? `<div class="card warn-text">Your dealer license (GDN), phone and address print on every form. Add them in <a href="#/settings">Settings & add-ons</a>.</div>` : ''}
    <div class="card"><h2>Blank print packs</h2><p class="muted">Your dealership is filled in, everything else is left to fill by hand.</p>
      <div class="formlist">${packs.map((pk, i) => `<button class="btn" data-bp="${i}"><b>${esc(pk.name)}</b><span>${pk.items.length} forms</span></button>`).join('')}</div></div>
    ${FM.CATS.map(c => { const ks = FM.LIBRARY.filter(k => FM.catOf(k) === c && !['contract', 'schedule', 'recap', 'title_worksheet', 'window_sticker', 'hang_tag', ...FM.OWN].includes(k));
      return ks.length ? `<div class="card"><h2>${esc(c)}</h2><div class="formlist">${ks.map(k => `<button class="btn" data-blank="${k}"><b>${esc(FM.formName(k))}</b><span>${esc(FM.formNote(k))}</span></button>`).join('')}</div></div>` : ''; }).join('')}
    <div class="card"><h2>Other official forms</h2><p class="muted">These open on the state or IRS website.</p>
      <div class="formlist">${Object.values(FM.LINKS).map(([n, u]) => `<a class="btn" href="${esc(u)}" target="_blank" rel="noopener"><b>${esc(n)}</b><span>${esc(hostOf(u))}</span></a>`).join('')}</div></div>`;
  $$('[data-blank]', main).forEach(b => b.onclick = () => FM.show(FM.formName(b.dataset.blank) + ' (blank)', FM.build(b.dataset.blank, blank)));
  $$('[data-bp]', main).forEach(b => b.onclick = () => { const pk = packs[+b.dataset.bp]; const x = FM.blankContext(S.dealer, pk.for || '', pk.brand ? 'rebuilt' : ''); FM.show(pk.name + ' (blank)', FM.buildMany(FM.packItems(pk.items, x, pk.mine), x, pk.name)); });
};

async function saveSettings(data, msg = 'Saved') {
  S.formDirty = false; // so the page redraws with what was saved
  Object.assign(S.dealer, data);
  const { state } = await settle(F.updateDoc(dref(), data), e => toast('Settings couldn\'t be saved: ' + explain(e), 8000));
  toast(state === 'queued' ? 'Saved on this device; it will sync when you\'re back online.' : msg);
}
VIEWS.settings = main => {
  const d = S.dealer, a = d.addons || {};
  const own = S.role === 'owner';
  const addonRow = (k, t, s) => `<label class="check"><input type="checkbox" name="${k}" ${a[k] ? 'checked' : ''} ${own ? '' : 'disabled'}><div><b>${t}</b><span>${s}</span></div></label>`;
  main.innerHTML = head('Settings & add-ons') + `
    <div class="card"><h2>Add-ons</h2><form id="ao">
      ${addonRow('crm', 'CRM', 'Leads, follow-up reminders and notes on every customer.')}
      ${addonRow('website', 'Website', 'A public inventory website for your lot that sends leads into your CRM.')}
      ${addonRow('lenders', 'Lenders (RouteOne, Dealertrack)', 'Save your lender portal IDs and build credit applications from deals.')}
      ${addonRow('credit', 'Credit checks', 'Send customers your credit pre-qualification link (700Credit, iSoftpull and others) and show it on your website.')}
      ${addonRow('assistants', 'AI assistants', 'Connect Claude, ChatGPT and others to your dealership, with your approval on money.')}
    </form></div>
    <div class="card"><h2>Dealership</h2><form class="form" id="df">
      ${field('name', 'Name', d.name)}${field('phone', 'Phone', d.phone)}${field('street', 'Street', d.street)}${field('city', 'City', d.city)}${field('state', 'State', d.state)}${field('zip', 'ZIP', d.zip)}
      ${field('docFee', 'Default doc fee', d.docFee, { type: 'number' })}${field('taxRate', 'Default sales tax %', d.taxRate, { type: 'number' })}
      ${field('invTaxRate', 'Vehicle inventory tax (VIT) %', d.invTaxRate, { type: 'number' })}
      ${field('attentionDays', 'Flag cars after this many days', d.attentionDays, { type: 'number' })}
      ${field('idleMinutes', 'Sign out when not used for', String(d.idleMinutes || 0), { options: { 0: 'Never', 15: '15 minutes', 30: '30 minutes', 60: '1 hour', 240: '4 hours', 480: '8 hours' } })}
      <div class="f wide" style="margin-top:6px"><b>On your forms</b> <span class="muted" style="font-size:12px">These print on the bill of sale, Buyers Guide, contract and other forms.</span></div>
      ${field('license', 'Dealer license (GDN)', d.license)}${field('county', 'County', d.county)}${field('email', 'Email', d.email, { type: 'email' })}
      ${field('complaints', 'Complaints after sale go to (Buyers Guide)', d.complaints, { wide: true })}
      ${field('lateFee', 'BHPH late charge ($)', d.lateFee, { type: 'number' })}${field('lateDays', 'Late after this many days (Texas: 15 or more)', d.lateDays, { type: 'number' })}
      ${field('occc', 'OCCC license, if you finance in-house', d.occc)}${field('contractOk', 'In-house contract wording', d.contractOk ? 'yes' : 'no', { options: { no: 'Not on file with OCCC yet', yes: 'On file with OCCC' } })}
      ${field('serviceContracts', 'You sell service contracts', d.serviceContracts ? 'yes' : 'no', { options: { no: 'No', yes: 'Yes (ticks the box on the Buyers Guide)' } })}
    </form><div class="actions"><button class="btn primary" id="save" ${own ? '' : 'disabled'}>Save</button></div></div>
    <div class="card"><h2>Title and state fees on new deals</h2><p class="muted">Every new deal starts with these. Change them on a deal when the county charges something different.</p>
      <form class="form" id="feef">${L.FEE_LINES.map(([k, label]) => field(k, label, (d.fees || TX_FEES)[k] ?? '', { type: 'number' })).join('')}</form>
      <div class="actions"><button class="btn primary" id="savefees" ${own ? '' : 'disabled'}>Save fees</button></div></div>
    <div class="card"><h2>Print packs</h2><p class="muted">The forms that print together on a deal, in order. A pack marked for a deal type is picked for those deals.</p>
      <div class="plist" id="packs"></div>
      <div class="actions" style="justify-content:flex-start">${own ? '<button class="btn" id="newpack">New pack</button><button class="btn" id="resetpacks">Go back to the starting packs</button>' : ''}</div></div>
    <div class="card" id="impcard"><h2>Bring in data from the Dealer Desk phone app</h2>
      <p class="muted">On the phone: Settings → Back up. Then pick that file here (.zip or .json). Cars, customers, deals, notes and photos come in. Running it again updates them instead of doubling them, and anything newer here is kept.</p>
      <input type="file" id="imp" accept=".zip,.json"> <span id="impmsg" class="muted" role="status"></span></div>
    ${DC.cards(care())}
    <div class="card" id="csvcard"><h2>Spreadsheets</h2><div class="actions" style="justify-content:flex-start">
      ${['vehicles', 'customers', 'deals'].map(k => `<button class="btn" data-csv="${k}">${k[0].toUpperCase() + k.slice(1)} (CSV)</button>`).join('')}</div></div>`;
  $('#ao').onchange = async e => {
    await F.updateDoc(dref(), { ['addons.' + e.target.name]: e.target.checked });
    toast(e.target.checked ? 'Add-on turned on' : 'Add-on turned off');
  };
  busy($('#save'), async () => {
    const v = readForm($('#df'));
    if (!v.name.trim()) return toast('Give the dealership a name');
    if ([v.docFee, v.taxRate, v.invTaxRate, v.lateFee, v.lateDays, v.attentionDays].some(n => +n < 0) || +v.taxRate > 20 || +v.invTaxRate > 20) return toast('Check the numbers: fees can\'t be negative and tax is a percent');
    if (+v.lateDays > 0 && +v.lateDays < 15) return toast('Texas allows a late charge only after a payment is 15 days late. Set 15 or more.', 6000);
    // This year's factor in Taxes, Setup is the same number, so the deals and the monthly report always agree.
    const yr = L.today().slice(0, 4), vit = d.vit?.[yr]?.factor && +v.invTaxRate > 0 ? { vit: { ...d.vit, [yr]: { factor: Math.round(+v.invTaxRate * 1e6) / 1e8 } } } : {};
    await saveSettings({ ...vit, county: v.county.trim(), occc: v.occc.trim(), contractOk: v.contractOk === 'yes', idleMinutes: +v.idleMinutes || 0, name: v.name.trim(), phone: v.phone, street: v.street, city: v.city, state: v.state, zip: v.zip,
      docFee: +v.docFee || 0, taxRate: +v.taxRate || 0, invTaxRate: +v.invTaxRate || 0, attentionDays: +v.attentionDays || 60,
      license: v.license.trim(), email: v.email.trim(), complaints: v.complaints.trim(), lateFee: +v.lateFee || 0, lateDays: +v.lateDays || 0,
      serviceContracts: v.serviceContracts === 'yes' });
  });
  busy($('#savefees'), async () => {
    const v = readForm($('#feef'));
    const bad = L.badNumbers(L.FEE_KEYS, v);
    if (bad.length) return toast(bad.join('. ') + '.');
    await saveSettings({ fees: Object.fromEntries(L.FEE_KEYS.map(k => [k, +v[k] || 0])) }, 'Fees saved');
  });
  const savePacks = async list => { await savePackList(list); if ($('#packs')) drawPacks(); };
  const drawPacks = () => {
    const list = FM.packsOf(S.dealer);
    $('#packs').innerHTML = list.map((pk, i) => `<div class="prow"><div style="flex:1"><b>${esc(pk.name)}</b>${pk.for ? ` <span class="pill">${esc(L.DEAL_TYPE[pk.for] || pk.for)}</span>` : ''}
      <div class="muted" style="font-size:12.5px">${pk.items.map(k => esc(FM.formName(k))).join(' · ')}</div></div>
      ${own ? `<button class="btn small" data-pe="${i}">Edit</button><button class="btn small" data-pd="${i}">Remove</button>` : ''}</div>`).join('');
    $$('[data-pe]').forEach(b => b.onclick = () => packEditor(list[+b.dataset.pe], pk => { const l = FM.packsOf(S.dealer); l[+b.dataset.pe] = pk; return savePacks(l); }));
    $$('[data-pd]').forEach(b => b.onclick = () => { if (!confirm('Remove this pack?')) return; const l = FM.packsOf(S.dealer); l.splice(+b.dataset.pd, 1); savePacks(l); });
  };
  drawPacks();
  $('#newpack')?.addEventListener('click', () => packEditor(null, pk => savePacks([...FM.packsOf(S.dealer), pk])));
  $('#resetpacks')?.addEventListener('click', () => { if (confirm('Replace your packs with the starting packs?')) savePacks(FM.DEFAULT_PACKS.map(p => ({ ...p }))); });
  $('#imp').onchange = e => importBackup(e.target.files[0]);
  DC.bindCards(care(), main);
  $$('[data-csv]').forEach(b => b.onclick = () => downloadCsv(b.dataset.csv));
};

async function importBackup(file) {
  const msg = t => $('#impmsg') && ($('#impmsg').textContent = t);
  if (!file) return;
  msg('Reading…');
  try {
    const done = await DC.importPhone(care(), file, msg);
    setTimeout(() => msg(done), 100);
    if (addon('website')) setTimeout(() => syncSite().catch(() => {}), 1500);
  } catch (e) { msg('Couldn\'t import: ' + explain(e) + '.'); }
}

function downloadCsv(name) {
  const fields = { vehicles: L.VEHICLE_FIELDS, customers: L.CUSTOMER_FIELDS.filter(k => !L.CREDIT_FIELDS.includes(k)), deals: L.DEAL_FIELDS }[name]; // job and income stay out of spreadsheets
  // A cell that starts like a formula gets a ' so a spreadsheet shows it instead of running it.
  const q = v => { v = String(v ?? ''); if (/^[=+\-@\t\r]/.test(v) && !/^-?\d+(\.\d+)?$/.test(v)) v = "'" + v; return /[",\r\n]/.test(v) ? '"' + v.replace(/"/g, '""') + '"' : v; };
  const csv = [fields.join(','), ...S.data[name].map(r => fields.map(f => q(r[f])).join(','))].join('\n');
  const a = document.createElement('a');
  a.href = URL.createObjectURL(new Blob([csv], { type: 'text/csv' }));
  a.download = `${slugify(S.dealer.name)}-${name}-${L.today()}.csv`; a.click();
}

PHONE?.ready({ S, VIEWS, L, byId, head, esc, toast, leads: main => { main.innerHTML = head('Website leads') + webLeads(); bindLeads(main); },
  deleted: main => { main.innerHTML = head('Recently deleted') + DC.deletedCard(care()); DC.bindCards(care(), main); },
  check: d => printDialog(d, 'check'), car: carForms, creditApp, money: d => TX.moneyDialog(taxCtx(), d) });

// redraw after a modal closes if live data changed meanwhile
new MutationObserver(() => { if (renderQueued && !S.formDirty && !document.querySelector('.modal-back')) { renderQueued = false; render(true); } })
  .observe(document.body, { childList: true });
