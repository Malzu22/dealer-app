import { auth, db, F } from './fb.js';
import * as KEYS from './keys.js';
import { config as FBCONFIG } from './fb.js';
// Works on Firebase Hosting and on GitHub Pages (where the site sits in a folder).
const siteUrl = slug => new URL('site.html?s=' + encodeURIComponent(slug), location.href.split('#')[0]).href;
const connectorUrl = key => `https://us-central1-${FBCONFIG.projectId}.cloudfunctions.net/mcp/${key}`;
import * as L from './logic.js';
import * as FM from './forms.js';

// ---------- tiny helpers ----------
const $ = (s, el = document) => el.querySelector(s);
const $$ = (s, el = document) => [...el.querySelectorAll(s)];
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const money = n => (Number(n) || 0).toLocaleString('en-US', { style: 'currency', currency: 'USD' });
const money0 = n => (Number(n) || 0).toLocaleString('en-US', { style: 'currency', currency: 'USD', maximumFractionDigits: 0 });
const opts = (map, cur) => Object.entries(map).map(([k, v]) => `<option value="${k}" ${k === cur ? 'selected' : ''}>${esc(v)}</option>`).join('');
const pill = (map, k) => k ? `<span class="pill ${esc(k)}">${esc(map[k] || k)}</span>` : '';
function toast(msg) {
  const t = document.createElement('div');
  t.className = 'toast'; t.textContent = msg; document.body.append(t);
  setTimeout(() => t.remove(), 2600);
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
  const close = () => back.remove();
  back.addEventListener('mousedown', e => { if (e.target === back) close(); });
  document.body.append(back);
  $$('[data-close]', back).forEach(b => b.onclick = close);
  mount?.(back, close);
  return close;
}
function newKey() {
  const b = crypto.getRandomValues(new Uint8Array(24));
  return 'dd_' + [...b].map(x => x.toString(16).padStart(2, '0')).join('');
}
async function sha256(s) {
  const h = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(s));
  return [...new Uint8Array(h)].map(x => x.toString(16).padStart(2, '0')).join('');
}
const slugify = s => String(s || '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '').slice(0, 40);

// ---------- state ----------
const S = { user: null, memberships: [], dealer: null, role: null, data: { vehicles: [], customers: [], deals: [], approvals: [], leads: [] }, unsub: [] };
const root = $('#app');
const dref = (...p) => F.doc(db, 'dealers', S.dealer.id, ...p);
const dcol = name => F.collection(db, 'dealers', S.dealer.id, name);
const addon = k => S.dealer?.addons?.[k] !== false && !!S.dealer?.addons?.[k];
const isManager = () => ['owner', 'manager'].includes(S.role);
const me = () => S.user.displayName || S.user.email;
const logActivity = (tool, detail) => F.addDoc(dcol('activity'), { at: Date.now(), who: me(), kind: 'person', tool, detail: String(detail).slice(0, 500) }).catch(() => {});

// ---------- sign in ----------
F.onAuthStateChanged(auth, async user => {
  S.unsub.forEach(u => u()); S.unsub = [];
  S.user = user;
  if (!user) return signInView();
  await loadMemberships();
  if (!S.memberships.length) return startView();
  const saved = localStorage.getItem('dd.dealer');
  const pick = S.memberships.find(m => m.dealerId === saved) || S.memberships[0];
  await openDealer(pick.dealerId);
});

function signInView(mode = 'in') {
  root.innerHTML = `<div class="center"><div class="auth">
    <h1>Dealer Desk</h1><p>${mode === 'in' ? 'Sign in to your dealership.' : 'Make your login. You can start a dealership or join one you were invited to.'}</p>
    <div class="stack">
      <button class="btn primary" id="google">Continue with Google</button>
      <div class="or">or with email</div>
      ${mode === 'up' ? '<input id="name" placeholder="Your name" class="btn" style="font-weight:400">' : ''}
      <input id="email" type="email" placeholder="Email" class="btn" style="font-weight:400">
      <input id="pw" type="password" placeholder="Password" class="btn" style="font-weight:400">
      <button class="btn" id="go">${mode === 'in' ? 'Sign in' : 'Create login'}</button>
      <div class="err" id="err"></div>
      <div class="muted" style="font-size:13px">${mode === 'in'
        ? 'New here? <a href="#" id="swap">Create a login</a> · <a href="#" id="reset">Forgot password</a>'
        : 'Have a login? <a href="#" id="swap">Sign in</a>'}</div>
    </div></div></div>`;
  const err = m => $('#err').textContent = m;
  $('#google').onclick = () => F.signInWithPopup(auth, new F.GoogleAuthProvider()).catch(e => err(e.message));
  $('#swap').onclick = e => { e.preventDefault(); signInView(mode === 'in' ? 'up' : 'in'); };
  $('#reset')?.addEventListener('click', e => {
    e.preventDefault();
    F.sendPasswordResetEmail(auth, $('#email').value).then(() => err('Reset email sent.')).catch(x => err(x.message));
  });
  $('#go').onclick = async () => {
    try {
      if (mode === 'in') await F.signInWithEmailAndPassword(auth, $('#email').value, $('#pw').value);
      else {
        const c = await F.createUserWithEmailAndPassword(auth, $('#email').value, $('#pw').value);
        if ($('#name').value) await F.updateProfile(c.user, { displayName: $('#name').value });
      }
    } catch (e) { err(e.message.replace('Firebase: ', '')); }
  };
}

async function loadMemberships() {
  const s = await F.getDocs(F.query(F.collectionGroup(db, 'members'), F.where('uid', '==', S.user.uid)));
  S.memberships = s.docs.map(d => d.data());
}

async function myInvite() {
  if (!S.user.email) return null;
  const s = await F.getDoc(F.doc(db, 'invites', S.user.email.toLowerCase())).catch(() => null);
  return s?.exists() ? s.data() : null;
}

async function startView() {
  const inv = await myInvite();
  root.innerHTML = `<div class="center"><div class="auth" style="width:min(520px,100%)">
    <h1>Welcome${S.user.displayName ? ', ' + esc(S.user.displayName.split(' ')[0]) : ''}</h1>
    ${inv ? `<div class="card" style="margin:10px 0"><b>${esc(inv.dealerName)}</b> invited you as ${esc(inv.role)}.
      <div class="actions"><button class="btn primary" id="join">Join ${esc(inv.dealerName)}</button></div></div>
      <p>Or start your own dealership:</p>` : '<p>Set up your dealership. You become its owner and can invite your team after.</p>'}
    <form class="form" id="f" style="grid-template-columns:1fr 1fr">
      ${field('name', 'Dealership name', '', { wide: true, attrs: 'required' })}
      ${field('phone', 'Phone')}${field('city', 'City')}${field('state', 'State', 'TX')}${field('zip', 'ZIP')}
      ${field('street', 'Street address', '', { wide: true })}
    </form>
    <div class="err" id="err"></div>
    <div class="actions"><button class="btn" id="out">Sign out</button><button class="btn primary" id="make">Create dealership</button></div>
  </div></div>`;
  $('#out').onclick = () => F.signOut(auth);
  $('#join')?.addEventListener('click', async () => {
    try {
      await F.setDoc(F.doc(db, 'dealers', inv.dealerId, 'members', S.user.uid), {
        uid: S.user.uid, email: S.user.email.toLowerCase(), name: S.user.displayName || '', role: inv.role,
        dealerId: inv.dealerId, dealerName: inv.dealerName, joined: Date.now() });
      await F.deleteDoc(F.doc(db, 'invites', S.user.email.toLowerCase()));
      await loadMemberships(); await openDealer(inv.dealerId);
    } catch (e) { $('#err').textContent = e.message; }
  });
  $('#make').onclick = async () => {
    const v = readForm($('#f'));
    if (!v.name.trim()) return $('#err').textContent = 'Give the dealership a name.';
    try {
      const id = await createDealer(v);
      await loadMemberships(); await openDealer(id);
    } catch (e) { $('#err').textContent = e.message; }
  };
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
  S.unsub.forEach(u => u()); S.unsub = [];
  localStorage.setItem('dd.dealer', id);
  const m = S.memberships.find(x => x.dealerId === id);
  S.role = m?.role || 'sales';
  const first = new Promise(res => {
    S.unsub.push(F.onSnapshot(F.doc(db, 'dealers', id), s => { S.dealer = { id: s.id, ...s.data() }; res(); render(); }));
  });
  await first;
  for (const name of ['vehicles', 'customers', 'deals']) {
    S.unsub.push(F.onSnapshot(dcol(name), s => { S.data[name] = s.docs.map(d => ({ id: d.id, ...d.data() })); render(); }));
  }
  S.unsub.push(F.onSnapshot(F.query(dcol('approvals'), F.orderBy('created', 'desc'), F.limit(100)), s => {
    S.data.approvals = s.docs.map(d => ({ id: d.id, ...d.data() })); render(); }));
  watchLeads();
  if (!location.hash) location.hash = '#/dashboard';
  render();
}
let leadsUnsub = null;
function watchLeads() {
  leadsUnsub?.(); leadsUnsub = null; S.data.leads = [];
  if (!S.dealer.slug) return;
  leadsUnsub = F.onSnapshot(F.query(F.collection(db, 'sites', S.dealer.slug, 'leads'), F.orderBy('at', 'desc'), F.limit(100)),
    s => { S.data.leads = s.docs.map(d => ({ id: d.id, ...d.data() })); render(); }, () => {});
  S.unsub.push(() => leadsUnsub?.());
}

window.addEventListener('hashchange', () => render(true));

// ---------- page frame ----------
const PAGES = [
  ['dashboard', 'Dashboard'], ['inventory', 'Inventory'], ['customers', 'Customers', 'crm'], ['deals', 'Deals'],
  ['forms', 'Forms'], ['approvals', 'Approvals'], ['website', 'Website', 'website'], ['lenders', 'Lenders', 'lenders'], ['credit', 'Credit', 'credit'],
  ['assistants', 'AI assistants', 'assistants'], ['team', 'Team'], ['settings', 'Settings & add-ons'],
];
let lastRoute = '';
let renderQueued = false;
function render(force) {
  if (!S.dealer) return;
  if (document.querySelector('.modal-back') && !force) { renderQueued = true; return; }
  const route = (location.hash.slice(2) || 'dashboard').split('/');
  const page = route[0];
  const scroll = page === lastRoute ? window.scrollY : 0;
  lastRoute = page;
  const pending = S.data.approvals.filter(a => a.status === 'pending').length;
  const newLeads = S.data.leads.filter(l => !l.handled).length;
  const filterState = keepFilters();
  root.innerHTML = `<div class="shell">
    <aside class="side" id="side">
      <div class="brand">Dealer Desk</div>
      ${S.memberships.length > 1 ? `<select class="dealer-pick" id="pick">${S.memberships.map(m => `<option value="${m.dealerId}" ${m.dealerId === S.dealer.id ? 'selected' : ''}>${esc(m.dealerName)}</option>`).join('')}</select>`
        : `<div class="dealer-name">${esc(S.dealer.name)}</div>`}
      <nav class="nav">${PAGES.filter(p => !p[2] || addon(p[2])).map(([k, t]) => `<a href="#/${k}" class="${k === page ? 'on' : ''}">${t}
        ${k === 'approvals' && pending ? `<span class="badge">${pending}</span>` : ''}${k === 'customers' && newLeads ? `<span class="badge">${newLeads}</span>` : ''}</a>`).join('')}</nav>
      <div class="foot">${esc(me())} · ${esc(S.role)}<br><button id="signout">Sign out</button> · <button id="newdealer">New dealership</button></div>
    </aside>
    <main class="main" id="main"></main></div>`;
  $('#signout').onclick = () => F.signOut(auth);
  $('#newdealer').onclick = () => startView();
  $('#pick')?.addEventListener('change', e => openDealer(e.target.value));
  const main = $('#main');
  (VIEWS[page] || VIEWS.dashboard)(main, route.slice(1));
  restoreFilters(filterState);
  window.scrollTo(0, scroll);
}
function head(title, buttons = '') {
  return `<div class="head"><button class="btn menu-btn" onclick="document.getElementById('side').classList.toggle('open')">☰</button><h1>${esc(title)}</h1>${buttons}</div>`;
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
  const k = L.summary(S.data, S.dealer.attentionDays || 60);
  const tile = (n, l, href, cls = '') => `<div class="tile ${cls}" onclick="location.hash='${href}'"><div class="n">${n}</div><div class="l">${l}</div></div>`;
  const recent = [...S.data.deals].sort((a, b) => (b.date || '').localeCompare(a.date || '')).slice(0, 6);
  const due = S.data.customers.filter(c => c.follow_up && c.follow_up <= L.today() && !['sold', 'lost'].includes(c.status)).slice(0, 8);
  main.innerHTML = head(S.dealer.name, `<button class="btn primary" id="nd">New deal</button><button class="btn" id="nv">Add car</button>`) + `
    <div class="tiles">
      ${tile(k.pendingDeals, 'Pending deals', '#/deals/pending', k.pendingDeals ? 'warn' : '')}
      ${tile(k.contractsInTransit, 'Contracts in transit', '#/deals/in_transit')}
      ${tile(k.soldThisMonth, 'Sold this month', '#/deals/sold', 'good')}
      ${tile(money0(k.grossThisMonth), 'Front gross this month', '#/deals/sold', 'good')}
      ${tile(k.activeInventory, 'Cars in stock', '#/inventory')}
      ${tile(k.needsAttention, 'Cars needing attention', '#/inventory/attention', k.needsAttention ? 'warn' : '')}
      ${tile(k.missingTitles, 'Missing titles', '#/inventory/missing', k.missingTitles ? 'bad' : '')}
      ${addon('crm') ? tile(k.openLeads, 'Open leads', '#/customers/lead') + tile(k.followUpsDue, 'Follow-ups due', '#/customers/due', k.followUpsDue ? 'warn' : '') : ''}
      ${tile(S.data.approvals.filter(a => a.status === 'pending').length, 'Waiting for approval', '#/approvals')}
    </div>
    <div class="grid2">
      <div class="card"><h2>Latest deals</h2>${recent.length ? `<table><tbody>${recent.map(d => dealRow(d, true)).join('')}</tbody></table>` : '<div class="empty">No deals yet.</div>'}</div>
      <div class="card"><h2>${addon('crm') ? 'Follow-ups due' : 'Getting started'}</h2>${addon('crm')
        ? (due.length ? `<table><tbody>${due.map(c => `<tr class="click" data-c="${c.id}"><td>${esc(L.customerName(c))}</td><td>${esc(c.follow_up_note || '')}</td><td class="num">${esc(c.follow_up)}</td></tr>`).join('')}</tbody></table>` : '<div class="empty">Nothing due.</div>')
        : '<p class="muted">Add your cars, then work deals. Turn on add-ons like the CRM, your website and AI assistants in Settings & add-ons.</p>'}</div>
    </div>`;
  $('#nd').onclick = () => dealForm();
  $('#nv').onclick = () => vehicleForm();
  $$('[data-d]', main).forEach(r => r.onclick = () => dealForm(S.data.deals.find(d => d.id === r.dataset.d)));
  $$('[data-c]', main).forEach(r => r.onclick = () => customerForm(S.data.customers.find(c => c.id === r.dataset.c)));
};

// ----- inventory -----
VIEWS.inventory = (main, [preset]) => {
  if (preset && UI.invPreset !== preset) { UI.invPreset = preset; UI.invStatus = preset === 'sold' ? 'sold' : 'open'; UI.invFlag = preset; }
  const status = ui('invStatus', 'open'), flag = ui('invFlag', ''), q = (ui('invQ', '')).toLowerCase();
  const days = S.dealer.attentionDays || 60;
  const rows = S.data.vehicles.filter(v => (status === 'all' || (status === 'open' ? v.status !== 'sold' : v.status === status))
    && (flag !== 'attention' || L.attentionReason(v, days)) && (flag !== 'missing' || v.title === 'missing')
    && (!q || [v.stock, v.vin, v.year, v.make, v.model, v.trim, v.color].join(' ').toLowerCase().includes(q)))
    .sort((a, b) => (a.acquired || '').localeCompare(b.acquired || ''));
  main.innerHTML = head('Inventory', `<button class="btn primary" id="add">Add car</button>`) + `
    <div class="filters">
      <input data-keep="invQ" id="q" placeholder="Search stock, VIN, make, model, color" value="${esc(ui('invQ', ''))}">
      <div class="seg">${[['open', 'In stock'], ['pending', 'Pending'], ['sold', 'Sold'], ['all', 'All']].map(([k, t]) => `<button data-s="${k}" class="${status === k ? 'on' : ''}">${t}</button>`).join('')}</div>
      <select id="flag"><option value="">Every car</option><option value="attention" ${flag === 'attention' ? 'selected' : ''}>Needs attention</option><option value="missing" ${flag === 'missing' ? 'selected' : ''}>Missing title</option></select>
    </div>
    <div class="table-wrap"><table><thead><tr><th>Stock</th><th>Vehicle</th><th>VIN</th><th class="num">Miles</th><th class="num">Price</th><th class="num">Cost + recon</th><th class="num">Days</th><th>Status</th><th>Title</th></tr></thead>
    <tbody>${rows.map(v => {
      const why = L.attentionReason(v, days);
      return `<tr class="click" data-v="${v.id}"><td>${esc(v.stock)}</td><td>${v.photos?.length ? `<img class="thumb" src="${esc(photoSrc(v.photos[0]))}" alt="">` : ''}<b>${esc(L.vehicleName(v))}</b> <span class="muted">${esc(v.color || '')}</span>${why ? `<div class="warn-text">${esc(why)}</div>` : ''}</td>
        <td class="muted">${esc(v.vin)}</td><td class="num">${(v.miles || 0).toLocaleString()}</td><td class="num">${money0(v.price)}</td>
        <td class="num">${money0((v.cost || 0) + (v.recon || 0))}</td><td class="num">${L.daysInStock(v)}</td><td>${pill(L.VEHICLE_STATUS, v.status)}</td><td>${pill(L.TITLE, v.title)}</td></tr>`;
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
  let photos = [...(x.photos || [])];
  const removed = [];
  const deals = v ? S.data.deals.filter(d => d.vehicle_id === v.id) : [];
  modal(`<h2>${v ? esc(L.vehicleName(v)) : 'Add a car'}</h2>
    <form class="form" id="vf">
      ${field('vin', 'VIN', x.vin, { attrs: 'maxlength="17" style="text-transform:uppercase"' })}
      <div style="display:flex;align-items:flex-end"><button type="button" class="btn" id="decode">Decode VIN</button></div>
      ${field('stock', 'Stock #', x.stock)}${field('year', 'Year', x.year, { type: 'number' })}${field('make', 'Make', x.make)}${field('model', 'Model', x.model)}
      ${field('trim', 'Trim', x.trim)}${field('body', 'Body', x.body)}${field('engine', 'Engine', x.engine)}${field('color', 'Color', x.color)}
      ${field('miles', 'Miles', x.miles, { type: 'number' })}${field('acquired', 'Date acquired', x.acquired, { type: 'date' })}
      ${field('cost', 'Cost', x.cost, { type: 'number' })}${field('recon', 'Recon', x.recon, { type: 'number' })}${field('price', 'Asking price', x.price, { type: 'number' })}
      ${field('status', 'Status', x.status, { options: L.VEHICLE_STATUS })}${field('title', 'Title', x.title, { options: L.TITLE })}
      ${field('sold_date', 'Sold date', x.sold_date, { type: 'date' })}${field('warranty', 'Warranty', x.warranty, { options: L.WARRANTY })}
      ${field('brand', 'Title brand', x.brand || '', { options: L.BRAND })}
      ${field('notes', 'Notes', x.notes, { type: 'textarea', wide: true })}
      <div class="f wide" style="margin-top:4px"><b>Bought from</b> <span class="muted" style="font-size:12px">Who sold the car to you. It goes on the dealer purchase order and your records.</span></div>
      ${field('seller_name', 'Seller name', x.seller_name)}${field('seller_phone', 'Seller phone', x.seller_phone, { type: 'tel' })}
      ${field('seller_address', 'Seller address', x.seller_address, { wide: true })}
    </form>
    <div class="warn-text" id="vinmsg"></div>
    <h3>Photos</h3><div class="photos" id="ph"></div>
    <div class="actions" style="justify-content:flex-start;margin-top:8px">
      <label class="btn">Upload photos<input type="file" id="pf" accept="image/*" multiple hidden></label>
      <button type="button" class="btn" id="dbx">From Dropbox</button><button type="button" class="btn" id="gdrive">From Google Drive</button>
      <span class="muted" id="phmsg" style="align-self:center;font-size:12px">On a phone, Upload photos also opens Google Drive, Dropbox, OneDrive and iCloud.</span></div>
    ${deals.length ? `<h3>Deals</h3><table><tbody>${deals.map(d => dealRow(d, true)).join('')}</tbody></table>` : ''}
    ${v?.updated_by ? `<p class="muted" style="font-size:12px">Last changed by ${esc(v.updated_by)}</p>` : ''}
    <div class="actions">${v && isManager() ? '<button class="btn danger left" id="del">Delete</button>' : ''}<button class="btn" id="carforms">Print forms</button>${v ? '<button class="btn" id="deal">Start a deal</button>' : ''}
      <button class="btn" data-close>Cancel</button><button class="btn primary" id="save">Save</button></div>`, (el, close) => {
    const f = $('#vf', el);
    const drawPhotos = () => {
      $('#ph', el).innerHTML = photos.map((p, i) => `<div class="ph"><img src="${esc(photoSrc(p))}" alt=""><button type="button" data-rmph="${i}" title="Remove">×</button>${i === 0 ? '<span>Main</span>' : `<button type="button" class="main" data-main="${i}">Make main</button>`}</div>`).join('') || '<p class="muted">No photos yet.</p>';
      $$('[data-rmph]', el).forEach(b => b.onclick = () => { removed.push(...photos.splice(+b.dataset.rmph, 1)); drawPhotos(); });
      $$('[data-main]', el).forEach(b => b.onclick = () => { const [p] = photos.splice(+b.dataset.main, 1); photos.unshift(p); drawPhotos(); });
    };
    drawPhotos();
    const addFiles = async files => {
      const msg = $('#phmsg', el);
      let i = 0;
      for (const file of files) {
        if (photos.length >= MAX_PHOTOS) { msg.textContent = `A car can have up to ${MAX_PHOTOS} photos.`; return; }
        msg.textContent = `Uploading ${++i} of ${files.length}…`;
        try { photos.push(await uploadPhoto(carId, file)); drawPhotos(); }
        catch (e) { msg.textContent = 'Couldn\'t upload a photo: ' + e.message; return; }
      }
      msg.textContent = files.length + (files.length === 1 ? ' photo added. ' : ' photos added. ') + 'Save the car to keep them.';
    };
    $('#pf', el).onchange = e => addFiles([...e.target.files]);
    $('#dbx', el).onclick = () => pickDropbox(addFiles);
    $('#gdrive', el).onclick = () => pickGoogleDrive(addFiles);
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
    $('#save', el).onclick = async () => {
      const data = L.clean(L.VEHICLE_FIELDS, readForm(f));
      if (data.status === 'sold' && !data.sold_date) data.sold_date = L.today();
      data.photos = photos;
      await saveDoc('vehicles', carId, data, !v);
      removed.forEach(dropPhoto);
      close(); toast('Car saved');
    };
    $('#del', el)?.addEventListener('click', async () => {
      if (!confirm('Delete this car for good?')) return;
      (v.photos || []).forEach(dropPhoto);
      await F.deleteDoc(dref('vehicles', v.id)); await unpublish(v.id); logActivity('delete car', L.vehicleName(v)); close();
    });
    $('#deal', el)?.addEventListener('click', () => { close(); dealForm(null, { vehicle_id: v.id, price: v.price }); });
    $('#carforms', el).onclick = () => carForms({ ...(v || {}), ...L.clean(L.VEHICLE_FIELDS, readForm(f)) });
  });
}
const formButton = k => `<button class="btn" data-form="${k}"><b>${esc(FM.formName(k))}</b><span>${esc(FM.FORMS[k]?.[1] || '')}</span></button>`;
// Forms made from a car alone: the window Buyers Guide, the purchase order, the title brand notice.
function carForms(car) {
  const keys = ['buyers_guide', 'purchase_order', ...(car.brand ? ['brand_sign'] : [])];
  modal(`<h2>Print forms for ${esc(L.vehicleName(car))}</h2>
    <div class="formlist">${keys.map(formButton).join('')}</div>
    ${car.brand ? '' : '<p class="muted">Set a title brand on the car to print the rebuilt or branded title window notice.</p>'}
    <div class="actions"><button class="btn" data-close>Close</button></div>`, (el, close) => {
    $$('[data-form]', el).forEach(b => b.onclick = () => {
      const x = FM.context({ vehicle: car, dealer: S.dealer });
      close();
      FM.show(FM.formName(b.dataset.form) + ' · ' + L.vehicleName(car), FM.build(b.dataset.form, x));
    });
  });
}
// Every form for a deal, filled from the deal, the car, the buyer and the dealership.
function dealForms(deal) {
  const car = S.data.vehicles.find(v => v.id === deal.vehicle_id) || {};
  const cust = S.data.customers.find(c => c.id === deal.customer_id) || {};
  const x = FM.context({ deal, vehicle: car, customer: cust, dealer: S.dealer });
  const pack = FM.packFor(deal.type);
  const open = key => FM.show(FM.formName(key) + (deal.deal_no ? ' · Deal #' + deal.deal_no : ''), FM.build(key, x));
  const items = FM.packItems(pack, x);
  modal(`<h2>Forms for deal ${esc(deal.deal_no || '')}</h2>
    <p class="muted">Filled from the deal, the car and the buyer. Signature lines stay blank. Have your attorney or lender check the wording of the dealer forms before customers sign.</p>
    <div class="card" style="margin:0 0 12px"><h3 style="margin-top:0">${esc(FM.PACK_NAMES[pack])}</h3><p class="muted" style="margin:4px 0 10px">${esc(FM.PACK_NOTES[pack])} ${items.length} forms, with a checklist on top.</p>
      <button class="btn primary" data-form="${pack}">Print ${esc(FM.PACK_NAMES[pack].toLowerCase())}</button>
      <div style="margin-top:8px">Other packs: ${FM.PACKS.filter(k => k !== pack).map(k => `<button class="btn small" data-form="${k}">${esc(FM.PACK_NAMES[k])}</button>`).join(' ')}</div></div>
    <h3>One form at a time</h3>
    <div class="formlist">${FM.dealForms(deal, car).map(formButton).join('')}</div>
    <h3>Official state forms</h3>
    <p class="muted">These open on txdmv.gov so you always print the current version. In webDEALER the title application fills in for you; the title worksheet above has every detail for it.</p>
    <div class="formlist">${['tx_130u', 'tx_poa'].map(k => `<a class="btn" href="${FM.OFFICIAL[k][1]}" target="_blank" rel="noopener"><b>${esc(FM.OFFICIAL[k][0])}</b><span>Opens on txdmv.gov</span></a>`).join('')}</div>
    <div class="actions"><button class="btn" data-close>Close</button></div>`, (el, close) => {
    $$('[data-form]', el).forEach(b => b.onclick = () => { close(); open(b.dataset.form); });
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
async function uploadPhoto(carId, file) {
  let data, thumb;
  try { data = await fitJpeg(file); thumb = await toJpeg(file, 280, 0.7); }
  catch (e) { throw new Error(`${file.name || 'this file'} couldn't be read as a picture (JPG or PNG work best)`); }
  const ref = F.doc(dcol('photos'));
  await F.setDoc(ref, { carId, data, at: Date.now(), by: me() });
  return { id: ref.id, thumb };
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

async function saveDoc(name, id, data, isNew = !id) {
  const body = { ...data, updated: Date.now(), updated_by: me() };
  let ref;
  if (id) { ref = dref(name, id); await F.setDoc(ref, body, { merge: true }); }
  else ref = await F.addDoc(dcol(name), body);
  logActivity((isNew ? 'added ' : 'changed ') + name.replace(/s$/, ''), JSON.stringify(data).slice(0, 300));
  if (name === 'vehicles') await publishCar(ref.id, { ...(S.data.vehicles.find(v => v.id === ref.id) || {}), ...body });
  return ref.id;
}

// ----- website publishing -----
const PUBLIC_CAR = ['stock', 'vin', 'year', 'make', 'model', 'trim', 'body', 'engine', 'color', 'miles', 'price', 'status', 'warranty'];
async function publishCar(id, v) {
  if (!addon('website') || !S.dealer.slug) return;
  const ref = F.doc(db, 'sites', S.dealer.slug, 'cars', id);
  if (v.status === 'sold' || !(v.price > 0)) return unpublish(id);
  const photos = (v.photos || []).slice(0, MAX_PHOTOS);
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
    && (!q || [c.first, c.last, c.phone, c.email].join(' ').toLowerCase().includes(q)))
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
  $$('[data-lead]', main).forEach(b => b.onclick = async () => {
    const l = S.data.leads.find(x => x.id === b.dataset.lead);
    const [first, ...rest] = (l.name || '').split(' ');
    const id = await saveDoc('customers', null, { first, last: rest.join(' '), phone: l.phone || '', email: l.email || '', status: 'lead', source: 'Website',
      follow_up: L.today(), follow_up_note: l.car ? 'Asked about ' + l.car : 'Website lead', notes: l.message || '' });
    await F.updateDoc(F.doc(db, 'sites', S.dealer.slug, 'leads', l.id), { handled: true, customerId: id });
    toast('Added to customers');
  });
  $$('[data-done]', main).forEach(b => b.onclick = () => F.updateDoc(F.doc(db, 'sites', S.dealer.slug, 'leads', b.dataset.done), { handled: true }));
};
function webLeads() {
  const rows = S.data.leads;
  if (!rows.length) return '<div class="card empty">No leads from your website yet.</div>';
  return `<div class="table-wrap"><table><thead><tr><th>When</th><th>Name</th><th>Phone</th><th>Email</th><th>Car</th><th>Message</th><th></th></tr></thead><tbody>
    ${rows.map(l => `<tr><td>${new Date(l.at).toLocaleString()}</td><td><b>${esc(l.name)}</b></td><td>${esc(l.phone)}</td><td>${esc(l.email)}</td><td>${esc(l.car || '')}</td>
      <td style="white-space:normal;max-width:280px">${esc(l.message || '')}</td><td>${l.handled ? '<span class="pill active">Handled</span>'
      : `<button class="btn small primary" data-lead="${l.id}">Add to customers</button> <button class="btn small" data-done="${l.id}">Dismiss</button>`}</td></tr>`).join('')}
    </tbody></table></div>`;
}

function customerForm(c = null, after) {
  const x = c || { status: 'lead', state: S.dealer.state || 'TX', source: 'Walk-in' };
  modal(`<h2>${c ? esc(L.customerName(c)) : 'Add a customer'}</h2>
    <form class="form" id="cf">
      ${field('first', 'First name', x.first)}${field('middle', 'Middle', x.middle)}${field('last', 'Last name', x.last)}
      ${field('phone', 'Phone', x.phone, { type: 'tel' })}${field('email', 'Email', x.email, { type: 'email' })}${field('dob', 'Date of birth', x.dob, { type: 'date' })}
      ${field('street', 'Street', x.street, { wide: true })}${field('city', 'City', x.city)}${field('state', 'State', x.state)}${field('zip', 'ZIP', x.zip)}
      ${field('dl_number', 'Driver license #', x.dl_number)}${field('dl_state', 'DL state', x.dl_state)}${field('dl_expiry', 'DL expires', x.dl_expiry, { type: 'date' })}
      ${field('status', 'Status', x.status, { options: L.CUST_STATUS })}${field('source', 'Source', x.source)}
      ${addon('crm') ? field('follow_up', 'Follow up on', x.follow_up, { type: 'date' }) + field('follow_up_note', 'Follow-up note', x.follow_up_note) : ''}
      ${field('notes', 'Notes', x.notes, { type: 'textarea', wide: true })}
    </form>
    ${c && addon('crm') ? `<h3>Activity</h3><div style="display:flex;gap:8px"><input id="nt" class="btn" style="flex:1;font-weight:400" placeholder="Add a note: call, visit, what they want…"><button class="btn" id="addnote">Add note</button></div><ul class="notes" id="notes"><li class="muted">Loading…</li></ul>` : ''}
    ${c ? `<h3>Deals</h3>${S.data.deals.filter(d => d.customer_id === c.id).map(d => `<table><tbody>${dealRow(d, true)}</tbody></table>`).join('') || '<p class="muted">None yet.</p>'}` : ''}
    <div class="actions">${c && isManager() ? '<button class="btn danger left" id="del">Delete</button>' : ''}${c && addon('credit') && S.dealer.credit?.prequalUrl ? '<button class="btn" id="prequal">Send credit pre-qual link</button>' : ''}${c ? '<button class="btn" id="deal">Start a deal</button>' : ''}
      <button class="btn" data-close>Cancel</button><button class="btn primary" id="save">Save</button></div>`, async (el, close) => {
    $('#prequal', el)?.addEventListener('click', () => sendPrequal(c));
    const f = $('#cf', el);
    $('#save', el).onclick = async () => {
      const data = L.clean(L.CUSTOMER_FIELDS, readForm(f));
      if (!data.first && !data.last) return toast('Add a name first');
      const id = await saveDoc('customers', c?.id, data);
      close(); toast('Customer saved'); after?.(id);
    };
    $('#del', el)?.addEventListener('click', async () => {
      if (!confirm('Delete this customer for good?')) return;
      await F.deleteDoc(dref('customers', c.id)); logActivity('delete customer', L.customerName(c)); close();
    });
    $('#deal', el)?.addEventListener('click', () => { close(); dealForm(null, { customer_id: c.id }); });
    if (c && addon('crm')) {
      const load = async () => {
        const s = await F.getDocs(F.query(dcol('notes'), F.where('customer_id', '==', c.id)));
        const ns = s.docs.map(d => d.data()).sort((a, b) => (b.at || 0) - (a.at || 0) || (b.date || '').localeCompare(a.date || ''));
        $('#notes', el).innerHTML = ns.map(n => `<li>${esc(n.text)}<br><small>${esc(n.date)}${n.by ? ' · ' + esc(n.by) : ''}</small></li>`).join('') || '<li class="muted">No notes yet.</li>';
      };
      load();
      $('#addnote', el).onclick = async () => {
        const t = $('#nt', el).value.trim(); if (!t) return;
        await F.addDoc(dcol('notes'), { customer_id: c.id, date: L.today(), text: t, by: me(), at: Date.now() });
        $('#nt', el).value = ''; load();
      };
    }
  });
}

// ----- deals -----
function dealRow(d, compact) {
  const c = S.data.customers.find(x => x.id === d.customer_id), v = S.data.vehicles.find(x => x.id === d.vehicle_id);
  return `<tr class="click" data-d="${d.id}"><td>${esc(d.deal_no || '')}</td><td>${esc(d.date || '')}</td><td><b>${esc(c ? L.customerName(c) : '—')}</b></td>
    <td>${esc(v ? L.vehicleName(v) : '—')}</td>${compact ? '' : `<td>${esc(L.DEAL_TYPE[d.type] || '')}</td>`}<td class="num">${money0(d.price)}</td>
    ${compact ? '' : `<td class="num">${d.payment ? money(d.payment) + ' ' + esc((L.FREQ[d.frequency] || '').toLowerCase()) : ''}</td>`}<td>${pill(L.STAGE, d.stage)}</td></tr>`;
}
VIEWS.deals = (main, [preset]) => {
  if (preset && UI.dPreset !== preset) { UI.dPreset = preset; UI.dStage = preset; }
  const stage = ui('dStage', '');
  const rows = S.data.deals.filter(d => !stage || d.stage === stage).sort((a, b) => (b.date || '').localeCompare(a.date || ''));
  main.innerHTML = head('Deals', `<button class="btn primary" id="add">New deal</button>`) + `
    <div class="filters"><div class="seg">${[['', 'All'], ...Object.entries(L.STAGE)].map(([k, t]) => `<button data-s="${k}" class="${stage === k ? 'on' : ''}">${t}</button>`).join('')}</div></div>
    <div class="table-wrap"><table><thead><tr><th>Deal #</th><th>Date</th><th>Customer</th><th>Vehicle</th><th>Type</th><th class="num">Price</th><th class="num">Payment</th><th>Stage</th></tr></thead>
    <tbody>${rows.map(d => dealRow(d)).join('')}</tbody></table>${rows.length ? '' : '<div class="empty">No deals here.</div>'}</div>`;
  $('#add').onclick = () => dealForm();
  $$('[data-s]', main).forEach(b => b.onclick = () => { UI.dStage = b.dataset.s; render(true); });
  $$('[data-d]', main).forEach(r => r.onclick = () => dealForm(S.data.deals.find(d => d.id === r.dataset.d)));
};

function dealForm(d = null, preset = {}) {
  const x = d || { type: 'bhph', stage: 'pending', date: L.today(), frequency: 'monthly', term: 24, apr: 18,
    doc_fee: S.dealer.docFee ?? 150, tax_rate: S.dealer.taxRate ?? 6.25, deal_no: nextDealNo(), ...preset };
  const vehicles = S.data.vehicles.filter(v => v.status !== 'sold' || v.id === x.vehicle_id);
  const custOpts = `<option value="">Pick a customer…</option>` + S.data.customers.map(c => `<option value="${c.id}" ${c.id === x.customer_id ? 'selected' : ''}>${esc(L.customerName(c))}${c.phone ? ' · ' + esc(c.phone) : ''}</option>`).join('');
  const carOpts = `<option value="">Pick a car…</option>` + vehicles.map(v => `<option value="${v.id}" ${v.id === x.vehicle_id ? 'selected' : ''}>#${esc(v.stock)} ${esc(L.vehicleName(v))} · ${money0(v.price)}</option>`).join('');
  modal(`<h2>${d ? 'Deal ' + esc(d.deal_no || '') : 'New deal'}</h2>
    <div class="desk"><form class="form" id="df">
      <label class="f wide">Customer <div style="display:flex;gap:6px"><select name="customer_id" style="flex:1">${custOpts}</select><button type="button" class="btn small" id="newc">New</button></div></label>
      <label class="f wide">Vehicle <select name="vehicle_id">${carOpts}</select></label>
      ${field('deal_no', 'Deal #', x.deal_no)}${field('date', 'Date', x.date, { type: 'date' })}${field('type', 'Type', x.type, { options: L.DEAL_TYPE })}
      ${field('stage', 'Stage', x.stage, { options: L.STAGE })}${field('lender', 'Lender', x.lender)}
      ${field('price', 'Cash price', x.price, { type: 'number' })}${field('doc_fee', 'Doc fee', x.doc_fee, { type: 'number' })}${field('tax_rate', 'Sales tax %', x.tax_rate, { type: 'number' })}
      ${field('title_fees', 'Title & license', x.title_fees, { type: 'number' })}${field('service_contract', 'Service contract', x.service_contract, { type: 'number' })}
      ${field('gap', 'GAP', x.gap, { type: 'number' })}${field('other_fees', 'Other fees', x.other_fees, { type: 'number' })}
      ${field('trade_allowance', 'Trade allowance', x.trade_allowance, { type: 'number' })}${field('trade_payoff', 'Trade payoff', x.trade_payoff, { type: 'number' })}
      ${field('trade_desc', 'Trade vehicle', x.trade_desc)}${field('cash_down', 'Cash down', x.cash_down, { type: 'number' })}
      ${field('apr', 'APR %', x.apr, { type: 'number' })}${field('term', 'Payments', x.term, { type: 'number' })}
      ${field('frequency', 'Pay schedule', x.frequency, { options: L.FREQ })}${field('target_payment', 'Or pick a payment', x.target_payment, { type: 'number' })}
      ${field('first_due', 'First payment due', x.first_due, { type: 'date' })}
      ${field('notes', 'Notes', x.notes, { type: 'textarea', wide: true })}
    </form><div class="sum" id="sum"></div></div>
    <div class="actions">${d && isManager() ? '<button class="btn danger left" id="del">Delete</button>' : ''}
      ${d && addon('lenders') && x.type !== 'cash' ? '<button class="btn" id="credit">Credit application</button>' : ''}
      <button class="btn" id="forms">Forms</button>
      <button class="btn" data-close>Cancel</button><button class="btn primary" id="save">Save deal</button></div>`, (el, close) => {
    const f = $('#df', el);
    const calc = () => {
      const v = readForm(f);
      const r = L.desk(v);
      const fin = v.type !== 'cash';
      $('#sum', el).innerHTML = `
        <div class="row"><span>Cash price</span><b>${money(v.price)}</b></div>
        <div class="row"><span>Sales tax</span><span>${money(r.salesTax)}</span></div>
        <div class="row"><span>Total cash price</span><b>${money(r.totalCashPrice)}</b></div>
        <div class="row"><span>Total down</span><span>${money(r.totalDown)}</span></div>
        ${r.negativeEquity ? `<div class="row"><span>Negative equity</span><span>${money(r.negativeEquity)}</span></div>` : ''}<hr>
        ${fin ? `<div class="row"><span>Amount financed</span><b>${money(r.amountFinanced)}</b></div>
        <div class="big">${money(r.payment)}<span class="muted" style="font-size:13px;font-weight:600"> ${esc((L.FREQ[v.frequency] || '').toLowerCase())}</span></div>
        <div class="row"><span>Payments</span><span>${r.term}${r.lastPayment && r.lastPayment !== r.payment ? ` (last ${money(r.lastPayment)})` : ''}</span></div>
        <div class="row"><span>Finance charge</span><span>${money(r.financeCharge)}</span></div>
        <div class="row"><span>Total of payments</span><span>${money(r.totalOfPayments)}</span></div>
        ${r.paymentTooLow ? '<p class="warn-text">That payment doesn\'t cover the interest.</p>' : ''}` : ''}
        <div class="row"><span>Total sale price</span><b>${money(r.totalSalePrice)}</b></div>
        ${(() => { const car = S.data.vehicles.find(c => c.id === v.vehicle_id); return car ? `<hr><div class="row"><span>Front gross</span><b>${money((+v.price || 0) - (car.cost || 0) - (car.recon || 0))}</b></div>` : ''; })()}`;
      return r;
    };
    f.oninput = calc; f.onchange = e => {
      if (e.target.name === 'vehicle_id') { const car = S.data.vehicles.find(c => c.id === e.target.value); if (car?.price) f.price.value = car.price; }
      calc();
    };
    calc();
    $('#newc', el).onclick = () => customerForm(null, id => {
      setTimeout(() => {
        const c = S.data.customers.find(z => z.id === id);
        if (c) f.customer_id.insertAdjacentHTML('beforeend', `<option value="${id}" selected>${esc(L.customerName(c))}</option>`);
        f.customer_id.value = id;
      }, 300);
    });
    $('#save', el).onclick = async () => {
      const v = readForm(f);
      if (!v.customer_id || !v.vehicle_id) return toast('Pick a customer and a car');
      const r = calc();
      const data = L.clean(L.DEAL_FIELDS, { ...v, amount_financed: r.amountFinanced, payment: r.payment, term: v.type === 'cash' ? 0 : r.term, total_sale_price: r.totalSalePrice });
      const id = await saveDoc('deals', d?.id, data);
      await dealSideEffects({ ...data, id });
      close(); toast('Deal saved');
    };
    $('#del', el)?.addEventListener('click', async () => {
      if (!confirm('Delete this deal?')) return;
      await F.deleteDoc(dref('deals', d.id)); logActivity('delete deal', d.deal_no); close();
    });
    $('#credit', el)?.addEventListener('click', () => creditApp({ ...d, ...readForm(f) }));
    $('#forms', el).onclick = () => {
      const v = readForm(f);
      if (!v.customer_id || !v.vehicle_id) return toast('Pick a customer and a car first');
      dealForms({ ...(d || {}), ...L.clean(L.DEAL_FIELDS, v) });
    };
  });
}
function nextDealNo() {
  const n = S.data.deals.map(d => parseInt(String(d.deal_no).replace(/\D/g, ''), 10)).filter(Number.isFinite);
  return String((n.length ? Math.max(...n) : 100) + 1);
}
// A sold deal marks the car and customer sold; a pending deal holds the car.
async function dealSideEffects(d) {
  const car = S.data.vehicles.find(v => v.id === d.vehicle_id);
  const cust = S.data.customers.find(c => c.id === d.customer_id);
  if (car) {
    if (d.stage === 'sold' && car.status !== 'sold') await saveDoc('vehicles', car.id, { status: 'sold', sold_date: d.date || L.today() });
    else if ((d.stage === 'pending' || d.stage === 'in_transit') && car.status === 'available') await saveDoc('vehicles', car.id, { status: 'pending' });
    else if (d.stage === 'cancelled' && car.status === 'pending') await saveDoc('vehicles', car.id, { status: 'available' });
  }
  if (cust && d.stage === 'sold' && cust.status !== 'sold') await saveDoc('customers', cust.id, { status: 'sold' });
  else if (cust && cust.status === 'lead' && d.stage !== 'cancelled') await saveDoc('customers', cust.id, { status: 'active' });
}

// ----- approvals -----
VIEWS.approvals = main => {
  const tab = ui('aTab', 'pending');
  const rows = S.data.approvals.filter(a => tab === 'pending' ? a.status === 'pending' : a.status !== 'pending');
  const label = a => {
    const rec = a.docId ? S.data[a.collection]?.find(r => r.id === a.docId) : null;
    const what = a.collection === 'vehicles' ? 'car' : a.collection === 'deals' ? 'deal' : 'customer';
    const name = rec ? (a.collection === 'vehicles' ? L.vehicleName(rec) : a.collection === 'deals' ? 'deal ' + (rec.deal_no || '') : L.customerName(rec))
      : a.collection === 'vehicles' ? L.vehicleName(a.changes) : '';
    return (a.docId ? 'Change ' : 'New ') + what + (name ? ': ' + name : '');
  };
  main.innerHTML = head('Approvals') + `
    <p class="muted">Assistants can read everything and update customers and car details. Money, titles, marking cars sold and deals wait here for ${isManager() ? 'your' : 'a manager\'s'} OK.</p>
    <div class="seg" style="margin-bottom:12px"><button data-t="pending" class="${tab === 'pending' ? 'on' : ''}">Waiting</button><button data-t="done" class="${tab === 'done' ? 'on' : ''}">Answered</button></div>
    ${rows.map(a => `<div class="card"><div style="display:flex;justify-content:space-between;gap:10px;flex-wrap:wrap"><h2 style="margin:0">${esc(label(a))}</h2>
      <span class="muted">${esc(a.assistant)} · ${new Date(a.created).toLocaleString()}</span></div>
      ${a.reason ? `<p>“${esc(a.reason)}”</p>` : ''}
      <table class="diff"><thead><tr><th>Field</th>${a.before ? '<th>Now</th>' : ''}<th>${a.before ? 'Change to' : 'Value'}</th></tr></thead><tbody>
      ${Object.entries(a.changes).map(([k, v]) => `<tr><td>${esc(k.replace(/_/g, ' '))}</td>${a.before ? `<td class="muted">${esc(fmtVal(k, a.before[k]))}</td>` : ''}<td><b>${esc(fmtVal(k, v))}</b></td></tr>`).join('')}
      </tbody></table>
      ${a.status === 'pending' ? (isManager() ? `<div class="actions"><button class="btn" data-deny="${a.id}">Deny</button><button class="btn good" data-ok="${a.id}">Approve</button></div>` : '')
        : `<p>${pill({ approved: 'Approved', denied: 'Denied' }, a.status)} <span class="muted">by ${esc(a.decidedBy || '')}</span></p>`}
    </div>`).join('') || '<div class="card empty">Nothing waiting.</div>'}`;
  $$('[data-t]', main).forEach(b => b.onclick = () => { UI.aTab = b.dataset.t; render(true); });
  $$('[data-ok]', main).forEach(b => b.onclick = () => decide(S.data.approvals.find(a => a.id === b.dataset.ok), true));
  $$('[data-deny]', main).forEach(b => b.onclick = () => decide(S.data.approvals.find(a => a.id === b.dataset.deny), false));
};
function fmtVal(k, v) {
  if (v === undefined || v === null || v === '') return '—';
  if (k === 'status') return L.VEHICLE_STATUS[v] || L.STAGE[v] || L.CUST_STATUS[v] || v;
  if (k === 'stage') return L.STAGE[v] || v;
  if (k === 'title') return L.TITLE[v] || v;
  if (k === 'customer_id') { const c = S.data.customers.find(x => x.id === v); return c ? L.customerName(c) : v; }
  if (k === 'vehicle_id') { const c = S.data.vehicles.find(x => x.id === v); return c ? L.vehicleName(c) : v; }
  if (['price', 'cost', 'recon', 'doc_fee', 'cash_down', 'payment', 'amount_financed', 'trade_allowance', 'trade_payoff', 'gap', 'service_contract', 'title_fees', 'other_fees', 'target_payment', 'total_sale_price'].includes(k)) return money(v);
  return String(v);
}
async function decide(a, ok) {
  if (!a) return;
  try {
    if (ok) {
      let data = { ...a.changes };
      if (a.collection === 'deals') {
        const base = a.docId ? S.data.deals.find(x => x.id === a.docId) || {} : { type: 'bhph', stage: 'pending', date: L.today(), frequency: 'monthly', deal_no: nextDealNo(),
          doc_fee: S.dealer.docFee ?? 150, tax_rate: S.dealer.taxRate ?? 6.25 };
        const full = { ...base, ...data };
        const r = L.desk(full);
        data = { ...(a.docId ? {} : base), ...data, amount_financed: r.amountFinanced, payment: r.payment, term: full.type === 'cash' ? 0 : r.term, total_sale_price: r.totalSalePrice };
      }
      if (a.collection === 'vehicles' && !a.docId) data = { status: 'available', title: 'in_hand', acquired: L.today(), ...data };
      if (a.collection === 'vehicles' && data.status === 'sold' && !data.sold_date) data.sold_date = L.today();
      const id = await saveDoc(a.collection, a.docId, { ...data });
      if (a.collection === 'deals') await dealSideEffects({ ...(S.data.deals.find(x => x.id === id) || {}), ...data, id });
    }
    await F.updateDoc(dref('approvals', a.id), { status: ok ? 'approved' : 'denied', decidedBy: me(), decided: Date.now() });
    logActivity(ok ? 'approved' : 'denied', a.assistant + ': ' + a.collection);
    toast(ok ? 'Approved and saved' : 'Denied');
  } catch (e) { toast('Couldn\'t save: ' + e.message); }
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
      S.dealer.slug = s; watchLeads();
      if (enabled) await syncSite();
      toast(enabled ? 'Website published' : 'Website offline');
    } catch (e) { toast('Couldn\'t publish: ' + e.message); }
  };
  $('#pub').onclick = () => publish(true);
  $('#off')?.addEventListener('click', () => publish(false));
  $('#sync').onclick = async () => { await syncSite(); toast('Cars republished'); };
};
async function syncSite() {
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
  $('#save').onclick = async () => { await F.updateDoc(dref(), { lenders: readForm($('#lf')) }); toast('Saved'); };
  $$('[data-d]', main).forEach(r => r.onclick = () => creditApp(S.data.deals.find(d => d.id === r.dataset.d)));
};
function creditApp(d) {
  const c = S.data.customers.find(x => x.id === d.customer_id) || {}, v = S.data.vehicles.find(x => x.id === d.vehicle_id) || {};
  const r = L.desk(d);
  const app = {
    dealer: { name: S.dealer.name, phone: S.dealer.phone, address: [S.dealer.street, S.dealer.city, S.dealer.state, S.dealer.zip].filter(Boolean).join(', '),
      routeone_id: S.dealer.lenders?.routeone_id || '', dealertrack_id: S.dealer.lenders?.dealertrack_id || '' },
    applicant: { first: c.first, middle: c.middle, last: c.last, dob: c.dob, phone: c.phone, email: c.email, street: c.street, city: c.city, state: c.state, zip: c.zip,
      dl_number: c.dl_number, dl_state: c.dl_state, dl_expiry: c.dl_expiry },
    vehicle: { vin: v.vin, year: v.year, make: v.make, model: v.model, trim: v.trim, miles: v.miles, stock: v.stock, condition: 'Used' },
    structure: { cash_price: +d.price || 0, doc_fee: +d.doc_fee || 0, sales_tax: r.salesTax, title_fees: +d.title_fees || 0, service_contract: +d.service_contract || 0,
      gap: +d.gap || 0, trade_allowance: +d.trade_allowance || 0, trade_payoff: +d.trade_payoff || 0, cash_down: +d.cash_down || 0,
      amount_financed: r.amountFinanced, apr: +d.apr || 0, term: r.term, payment: r.payment, frequency: d.frequency, lender: d.lender || '' },
  };
  const rows = (t, o) => `<h3>${t}</h3><table>${Object.entries(o).map(([k, val]) => `<tr><td class="muted">${esc(k.replace(/_/g, ' '))}</td><td><b>${esc(typeof val === 'number' && !['term', 'apr', 'year', 'miles'].includes(k) ? money(val) : val ?? '')}</b></td></tr>`).join('')}</table>`;
  const missing = ['first', 'last', 'dob', 'phone', 'street', 'city', 'state', 'zip'].filter(k => !c[k]);
  modal(`<h2>Credit application · deal ${esc(d.deal_no || '')}</h2>
    ${missing.length ? `<p class="warn-text">Missing for the lender: ${missing.join(', ')}. Add them on the customer. Income, employment and SSN are entered in your lender portal, not stored here.</p>` : '<p class="muted">Income, employment and SSN are entered in your lender portal; Dealer Desk doesn\'t store them.</p>'}
    <div class="grid2"><div>${rows('Applicant', app.applicant)}</div><div>${rows('Vehicle', app.vehicle)}${rows('Deal structure', app.structure)}</div></div>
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
      F.addDoc(dcol('notes'), { customer_id: c.id, date: L.today(), text: 'Sent credit pre-qualification link', by: me(), at: Date.now() });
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
    <form class="form" id="if">${field('email', 'Their email (the one they sign in with)', '', { type: 'email' })}${field('role', 'Role', 'sales', { options: { sales: 'Sales', manager: 'Manager (can approve)', owner: 'Owner' } })}</form>
    <p class="muted">They sign in to Dealer Desk with that email and tap Join.</p>
    <div class="actions"><button class="btn" data-close>Cancel</button><button class="btn primary" id="send">Invite</button></div>`, (el, close) => {
    $('#send', el).onclick = async () => {
      const v = readForm($('#if', el));
      if (!v.email.includes('@')) return toast('Enter an email');
      if (v.role === 'owner' && S.role !== 'owner') return toast('Only an owner can add owners');
      await F.setDoc(F.doc(db, 'invites', v.email.trim().toLowerCase()), { dealerId: S.dealer.id, dealerName: S.dealer.name, role: v.role, invitedBy: me(), at: Date.now() });
      close(); toast('Invite saved'); render(true);
    };
  }));
  const [m, inv] = await Promise.all([F.getDocs(dcol('members')), F.getDocs(F.query(F.collection(db, 'invites'), F.where('dealerId', '==', S.dealer.id))).catch(() => ({ docs: [] }))]);
  if (!$('#mem')) return;
  $('#mem').innerHTML = `<h2>People</h2><table><tbody>${m.docs.map(d => { const x = d.data(); return `<tr><td><b>${esc(x.name || x.email)}</b></td><td>${esc(x.email)}</td><td>${esc(x.role)}</td>
    <td>${S.role === 'owner' && x.uid !== S.user.uid ? `<button class="btn small danger" data-rm="${x.uid}">Remove</button>` : ''}</td></tr>`; }).join('')}</tbody></table>`;
  $('#pend').innerHTML = `<h2>Invites waiting</h2>${inv.docs.length ? `<table><tbody>${inv.docs.map(d => `<tr><td>${esc(d.id)}</td><td>${esc(d.data().role)}</td><td>${isManager() ? `<button class="btn small" data-ci="${esc(d.id)}">Cancel</button>` : ''}</td></tr>`).join('')}</tbody></table>` : '<p class="muted">None.</p>'}`;
  $$('[data-rm]').forEach(b => b.onclick = async () => { if (confirm('Remove this person?')) { await F.deleteDoc(dref('members', b.dataset.rm)); render(true); } });
  $$('[data-ci]').forEach(b => b.onclick = async () => { await F.deleteDoc(F.doc(db, 'invites', b.dataset.ci)); render(true); });
};

// ----- settings, add-ons and phone import -----
// ----- forms -----
const hostOf = u => new URL(u).hostname.split('.').slice(-2).join('.');
VIEWS.forms = main => {
  const blankShow = key => FM.show(FM.formName(key) + ' (blank)', FM.build(key, FM.blankContext(key, S.dealer)));
  const missing = ['license', 'phone', 'street'].filter(k => !S.dealer[k]);
  main.innerHTML = head('Forms') + `
    <p class="muted">To fill forms from a deal, open the deal and press Forms. Here you can print blank packs and forms to fill by hand. Signature lines are always blank. Have your attorney or lender check the wording of the dealer forms before customers sign.</p>
    ${missing.length ? `<div class="card warn-text">Your dealer license (GDN), phone and address print on every form. Add them in <a href="#/settings">Settings & add-ons</a>.</div>` : ''}
    <div class="card"><h2>Deal packs</h2><div class="formlist">${FM.PACKS.map(k => `<button class="btn" data-blank="${k}"><b>${esc(FM.PACK_NAMES[k])}</b><span>${esc(FM.PACK_NOTES[k])}</span></button>`).join('')}</div></div>
    <div class="card"><h2>Blank forms</h2><div class="formlist">${FM.BLANK_FORMS.map(k => `<button class="btn" data-blank="${k}"><b>${esc(FM.formName(k))}</b><span>${esc(FM.FORMS[k][1])}</span></button>`).join('')}</div></div>
    <div class="card"><h2>Official state and IRS forms</h2><p class="muted">These open on the state or IRS website so you always print the current version. In webDEALER the title application fills in for you.</p>
      <div class="formlist">${Object.values(FM.OFFICIAL).map(([n, u]) => `<a class="btn" href="${esc(u)}" target="_blank" rel="noopener"><b>${esc(n)}</b><span>${esc(hostOf(u))}</span></a>`).join('')}</div></div>`;
  $$('[data-blank]', main).forEach(b => b.onclick = () => blankShow(b.dataset.blank));
};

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
      ${field('attentionDays', 'Flag cars after this many days', d.attentionDays, { type: 'number' })}
      <div class="f wide" style="margin-top:6px"><b>On your forms</b> <span class="muted" style="font-size:12px">These print on the bill of sale, Buyers Guide, contract and other forms.</span></div>
      ${field('license', 'Dealer license (GDN)', d.license)}${field('email', 'Email', d.email, { type: 'email' })}
      ${field('complaints', 'Complaints after sale go to (Buyers Guide)', d.complaints, { wide: true })}
      ${field('lateFee', 'BHPH late charge ($)', d.lateFee, { type: 'number' })}${field('lateDays', 'Late after this many days', d.lateDays, { type: 'number' })}
      ${field('serviceContracts', 'You sell service contracts', d.serviceContracts ? 'yes' : 'no', { options: { no: 'No', yes: 'Yes (ticks the box on the Buyers Guide)' } })}
    </form><div class="actions"><button class="btn primary" id="save" ${own ? '' : 'disabled'}>Save</button></div></div>
    <div class="card"><h2>Bring in data from the Dealer Desk phone app</h2>
      <p class="muted">On the phone: Settings → Back up. Then pick that file here (.zip or .json). Cars, customers, deals and notes come in; running it again updates them instead of doubling them.</p>
      <input type="file" id="imp" accept=".zip,.json"> <span id="impmsg" class="muted"></span></div>
    <div class="card"><h2>Download your data</h2><div class="actions" style="justify-content:flex-start">
      ${['vehicles', 'customers', 'deals'].map(k => `<button class="btn" data-csv="${k}">${k[0].toUpperCase() + k.slice(1)} (CSV)</button>`).join('')}</div></div>`;
  $('#ao').onchange = async e => {
    await F.updateDoc(dref(), { ['addons.' + e.target.name]: e.target.checked });
    toast(e.target.checked ? 'Add-on turned on' : 'Add-on turned off');
  };
  $('#save').onclick = async () => {
    const v = readForm($('#df'));
    await F.updateDoc(dref(), { name: v.name, phone: v.phone, street: v.street, city: v.city, state: v.state, zip: v.zip,
      docFee: +v.docFee || 0, taxRate: +v.taxRate || 0, attentionDays: +v.attentionDays || 60,
      license: v.license.trim(), email: v.email.trim(), complaints: v.complaints.trim(), lateFee: +v.lateFee || 0, lateDays: +v.lateDays || 0,
      serviceContracts: v.serviceContracts === 'yes' });
    toast('Saved');
  };
  $('#imp').onchange = e => importBackup(e.target.files[0]);
  $$('[data-csv]').forEach(b => b.onclick = () => downloadCsv(b.dataset.csv));
};

async function importBackup(file) {
  const msg = t => $('#impmsg') && ($('#impmsg').textContent = t);
  if (!file) return;
  msg('Reading…');
  try {
    let json;
    if (file.name.toLowerCase().endsWith('.zip')) {
      if (!window.JSZip) await new Promise((res, rej) => { const s = document.createElement('script'); s.src = 'vendor/jszip.min.js'; s.onload = res; s.onerror = rej; document.head.append(s); });
      const zip = await window.JSZip.loadAsync(file);
      json = JSON.parse(await zip.file('backup.json').async('string'));
    } else json = JSON.parse(await file.text());
    if (json.app !== 'Dealer Desk') throw new Error('This isn\'t a Dealer Desk backup.');
    const id = (p, n) => n ? 'phone-' + p + '-' + n : '';
    const write = [];
    for (const v of json.vehicles || []) write.push(['vehicles', id('v', v.id), L.clean(L.VEHICLE_FIELDS, v)]);
    for (const c of json.customers || []) write.push(['customers', id('c', c.id), L.clean(L.CUSTOMER_FIELDS, c)]);
    for (const d of json.deals || []) write.push(['deals', id('d', d.id), { ...L.clean(L.DEAL_FIELDS, d), customer_id: id('c', d.customer_id), vehicle_id: id('v', d.vehicle_id) }]);
    for (const n of json.notes || []) write.push(['notes', id('n', n.id), { customer_id: id('c', n.customer_id), date: n.date || '', text: n.text || '', by: 'Phone app' }]);
    for (let i = 0; i < write.length; i += 400) {
      const b = F.writeBatch(db);
      for (const [col, docId, data] of write.slice(i, i + 400)) b.set(dref(col, docId), { ...data, updated: Date.now(), updated_by: 'Phone import' }, { merge: true });
      await b.commit();
      msg(`Saving… ${Math.min(i + 400, write.length)} of ${write.length}`);
    }
    logActivity('imported phone backup', `${json.vehicles?.length || 0} cars, ${json.customers?.length || 0} customers, ${json.deals?.length || 0} deals`);
    msg(`Done: ${json.vehicles?.length || 0} cars, ${json.customers?.length || 0} customers, ${json.deals?.length || 0} deals, ${json.notes?.length || 0} notes.`);
    if (addon('website')) setTimeout(syncSite, 1500);
  } catch (e) { msg('Couldn\'t import: ' + e.message); }
}

function downloadCsv(name) {
  const fields = { vehicles: L.VEHICLE_FIELDS, customers: L.CUSTOMER_FIELDS, deals: L.DEAL_FIELDS }[name];
  const q = v => /[",\n]/.test(String(v ?? '')) ? '"' + String(v).replace(/"/g, '""') + '"' : String(v ?? '');
  const csv = [fields.join(','), ...S.data[name].map(r => fields.map(f => q(r[f])).join(','))].join('\n');
  const a = document.createElement('a');
  a.href = URL.createObjectURL(new Blob([csv], { type: 'text/csv' }));
  a.download = `${slugify(S.dealer.name)}-${name}-${L.today()}.csv`; a.click();
}

// redraw after a modal closes if live data changed meanwhile
new MutationObserver(() => { if (renderQueued && !document.querySelector('.modal-back')) { renderQueued = false; render(true); } })
  .observe(document.body, { childList: true });
