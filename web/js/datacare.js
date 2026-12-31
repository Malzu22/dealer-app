// Settings cards that look after the data: full backup and restore, phone import, recently deleted,
// plus idle sign-out, the phone app password and the email check for invites.
import { auth, db, F } from './fb.js';
import * as L from './logic.js';
import * as R from './records.js';
import { explain, signOutClean } from './store.js';

const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const when = ms => ms ? new Date(ms).toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' }) : 'never';
export async function zipLib() {
  if (!window.JSZip) await new Promise((res, rej) => { const s = document.createElement('script'); s.src = 'vendor/jszip.min.js'; s.onload = res; s.onerror = () => rej(new Error('couldn\'t load the zip tool')); document.head.append(s); });
  return window.JSZip;
}
function download(blob, name) {
  const a = document.createElement('a');
  a.href = URL.createObjectURL(blob); a.download = name; a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 60000);
}
const slug = s => String(s || 'dealer').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '') || 'dealer';

// ---------- backup ----------
/** Everything on file, read fresh from the database (deleted records too, so a restore is complete). */
async function readRecords(ctx) {
  const out = {};
  for (const col of R.BACKUP_COLS) {
    const s = await F.getDocs(ctx.dcol(col)).catch(e => { if (['payments', 'expenses', 'taxperiods'].includes(col)) return { docs: [] }; throw e; });
    out[col] = s.docs.map(d => ({ id: d.id, ...d.data() }));
  }
  return out;
}
export async function makeBackup(ctx, { photos = true, progress = () => {} } = {}) {
  const JSZip = await zipLib();
  if (navigator.onLine === false) throw new Error('connect to the internet first, so the backup has everything');
  progress('Reading your records…');
  const cols = await readRecords(ctx);
  const zip = new JSZip();
  const records = Object.fromEntries(Object.entries(cols).map(([k, rows]) => [k, Object.fromEntries(rows.map(r => [r.id, R.strip(r)]))]));
  const index = {};
  let n = 0, missing = 0;
  if (photos) {
    const cars = cols.vehicles.filter(v => (v.photos || []).some(p => p?.id));
    for (const [i, car] of cars.entries()) {
      progress(`Adding photos: car ${i + 1} of ${cars.length}…`);
      const s = await F.getDocs(F.query(ctx.dcol('photos'), F.where('carId', '==', car.id)));
      for (const d of s.docs) {
        const p = d.data();
        const m = /^data:image\/\w+;base64,(.+)$/.exec(p.data || '');
        if (!m) { missing++; continue; }
        zip.file(`photos/${d.id}.jpg`, m[1], { base64: true, compression: 'STORE' });
        index[d.id] = { carId: p.carId, at: p.at || 0, by: p.by || '' }; n++;
      }
    }
  }
  let papers = 0;
  const docs = cols.deals.filter(d => R.dealPapers(d).size);
  for (const [i, deal] of docs.entries()) {
    progress(`Adding deal PDFs: deal ${i + 1} of ${docs.length}…`);
    const s = await F.getDocs(F.query(ctx.dcol('photos'), F.where('carId', '==', 'deal:' + deal.id)));
    for (const d of s.docs) {
      const p = d.data(), m = /^data:application\/pdf;base64,(.+)$/.exec(p.data || '');
      if (!m) { missing++; continue; }
      zip.file(`papers/${d.id}`, m[1], { base64: true, compression: 'STORE' });
      index[d.id] = { carId: p.carId, paper: p.paper, part: p.part, at: p.at || 0, by: p.by || '' }; papers++;
    }
  }
  const counts = Object.fromEntries(Object.entries(cols).map(([k, v]) => [k, v.length]));
  zip.file('dealer-desk.json', JSON.stringify({ app: 'Dealer Desk', kind: 'website', version: 2, saved: new Date().toISOString(), dealerId: ctx.S.dealer.id,
    dealerName: ctx.S.dealer.name, settings: R.settingsOf(ctx.S.dealer), records, photos: index }, null, 1), { compression: 'DEFLATE' });
  progress('Making the file…');
  const blob = await zip.generateAsync({ type: 'blob' });
  return { blob, name: `${slug(ctx.S.dealer.name)}-backup-${L.today()}.zip`, counts, photos: n, missing };
}
export async function readBackup(file) {
  const JSZip = await zipLib();
  const zip = await JSZip.loadAsync(file).catch(() => { throw new Error('this file isn\'t a backup zip'); });
  const f = zip.file('dealer-desk.json');
  if (!f) throw new Error(zip.file('backup.json') ? 'this is a phone app backup. Bring it in with the phone import instead' : 'this isn\'t a Dealer Desk website backup');
  return { zip, json: JSON.parse(await f.async('string')) };
}
export async function runRestore(ctx, { zip, json }, plan, { settings = false, progress = () => {} } = {}) {
  await ctx.store.bulk(plan.writes, (a, b) => progress(`Saving records: ${a} of ${b}…`));
  const cars = new Set(plan.writes.filter(w => w[0] === 'vehicles' || w[0] === 'deals').map(w => w[0] === 'deals' ? 'deal:' + w[1] : w[1]));
  let photos = 0;
  const want = Object.entries(json.photos || {}).filter(([, p]) => cars.has(p.carId));
  for (const [id, p] of want) {
    const f = zip.file(p.paper ? `papers/${id}` : `photos/${id}.jpg`);
    if (!f) continue;
    if ((await F.getDoc(ctx.dref('photos', id))).exists()) continue;
    await F.setDoc(ctx.dref('photos', id), { carId: p.carId, ...(p.paper ? { paper: p.paper, part: p.part } : {}), data: (p.paper ? 'data:application/pdf;base64,' : 'data:image/jpeg;base64,') + await f.async('base64'), at: p.at || Date.now(), by: p.by || '' });
    progress(`Saving photos: ${++photos} of up to ${want.length}…`);
  }
  if (settings) await F.updateDoc(ctx.dref(), R.settingsOf(json.settings));
  ctx.logActivity('restored a backup', `${plan.writes.length} records from ${json.saved}`);
  return photos;
}

// ---------- Settings cards ----------
export function deletedCard(ctx) {
  if (!['owner', 'manager'].includes(ctx.S.role)) return '';
  const gone = deletedList(ctx);
  return `<div class="card" id="deletedcard"><h2>Recently deleted</h2>
      ${gone.length ? `<table><tbody>${gone.slice(0, 100).map(r => `<tr><td><b>${esc(r.name)}</b><div class="muted small">${esc(r.kind)}</div></td><td class="muted">Deleted ${esc(when(r.deleted))}${r.by ? ' by ' + esc(r.by) : ''}</td>
        <td class="num"><button class="btn small" data-back="${esc(r.col)}/${esc(r.id)}">Bring back</button></td></tr>`).join('')}</tbody></table>${gone.length > 100 ? `<p class="muted">Showing the last 100 of ${gone.length}.</p>` : ''}`
        : '<p class="muted">Nothing deleted. Cars, customers and deals you delete can be brought back from here.</p>'}</div>`;
}
export function cards(ctx) {
  const { S } = ctx, own = S.role === 'owner';
  const hasPw = (auth.currentUser?.providerData || S.user.providerData || []).some(p => p.providerId === 'password');
  return `
    ${own ? `<div class="card" id="backupcard"><h2>Backup</h2>
      <p class="muted">Saves every car, customer, deal and note, your settings and the car photos to one file. Keep it somewhere safe: it has customer and license details. Last backup: <b>${esc(when(S.dealer.lastBackup))}</b>.</p>
      <div class="actions" style="justify-content:flex-start"><button class="btn primary" id="bk">Save a backup</button>
        <label class="check" style="border:0;padding:0;align-items:center"><input type="checkbox" id="bkph" checked><div><span>Include photos</span></div></label>
        <label class="btn">Restore from a backup<input type="file" id="rs" accept=".zip" hidden></label></div>
      <p class="muted" id="bkmsg" role="status"></p></div>` : ''}
    ${deletedCard(ctx)}
    <div class="card" id="phonepwcard"><h2>Phone app sign-in</h2>
      <p class="muted">${hasPw ? 'The phone app signs in with your email and your Dealer Desk password. You can change the password here.' : `You sign in here with Google. The phone app uses an email and password, so set a password for <b>${esc(S.user.email || '')}</b>. Google sign-in keeps working.`}</p>
      <form class="form" id="ppf" data-skipdirty><label class="f">${hasPw ? 'New password' : 'Password for the phone app'}<input name="pw" type="password" autocomplete="new-password" minlength="8"></label>
        <label class="f">Type it again<input name="pw2" type="password" autocomplete="new-password"></label></form>
      <div class="actions" style="justify-content:flex-start"><button class="btn" id="setpw">${hasPw ? 'Change password' : 'Set password'}</button><span class="muted" id="pwmsg" role="status"></span></div></div>`;
}
function deletedList({ S }) {
  const out = [];
  for (const [col, kind, name] of [['vehicles', 'Car', L.vehicleName], ['customers', 'Customer', L.customerName], ['deals', 'Deal', d => 'Deal ' + (d.deal_no || '')]]) {
    for (const r of S.all[col]) if (r.deleted) out.push({ col, id: r.id, kind, name: name(r) + (col === 'vehicles' && r.stock ? ' #' + r.stock : ''), deleted: r.deleted, by: r.deleted_by });
  }
  return out.sort((a, b) => b.deleted - a.deleted);
}
export function bindCards(ctx, main) {
  const { S, toast, ask, modal, store } = ctx, $ = s => main.querySelector(s);
  const say = t => { const m = document.querySelector('#bkmsg'); if (m) m.textContent = t; };
  $('#bk')?.addEventListener('click', async e => {
    e.target.disabled = true;
    try {
      const b = await makeBackup(ctx, { photos: $('#bkph').checked, progress: say });
      download(b.blob, b.name);
      ctx.logActivity('saved a backup', JSON.stringify(b.counts));
      const msg = `Saved ${b.counts.vehicles} cars, ${b.counts.customers} customers, ${b.counts.deals} deals and ${b.photos} photos to ${b.name}.${b.missing ? ` ${b.missing} photos couldn't be read.` : ''}`;
      await F.updateDoc(ctx.dref(), { lastBackup: Date.now() });
      setTimeout(() => say(msg), 50);
    } catch (x) { say('Couldn\'t make the backup: ' + explain(x) + '.'); }
    e.target.disabled = false;
  });
  $('#rs')?.addEventListener('change', async e => {
    const file = e.target.files[0]; e.target.value = '';
    if (!file) return;
    try {
      say('Reading the file…');
      const b = await readBackup(file);
      const now = await readRecords(ctx);
      say('');
      const some = R.planRestore(b.json, now, 'missing'), all = R.planRestore(b.json, now, 'all');
      const other = b.json.dealerId !== S.dealer.id;
      modal(`<h2>Restore from ${esc(new Date(b.json.saved).toLocaleString())}</h2>
        ${other ? `<p class="warn-text">This backup is from <b>${esc(b.json.dealerName)}</b>, not ${esc(S.dealer.name)}.</p>` : ''}
        <label class="check"><input type="radio" name="rmode" value="missing" checked><div><b>Bring back what's missing</b><span>Adds ${some.count.added} and brings back ${some.count.restored} deleted.${some.count.filled ? ` Fills in missing details on ${some.count.filled}.` : ''} Keeps your current version of ${some.count.kept} that changed since.</span></div></label>
        <label class="check"><input type="radio" name="rmode" value="all"><div><b>Put everything back as it was in the backup</b><span>Adds ${all.count.added}, brings back ${all.count.restored} and replaces ${all.count.replaced} that changed since. Anything added after the backup stays.</span></div></label>
        <label class="check"><input type="checkbox" id="rset"><div><b>Dealership settings too</b><span>Name, address, fees, packs and other settings.</span></div></label>
        <p class="muted" id="rmsg" role="status"></p>
        <div class="actions"><button class="btn" data-close>Cancel</button><button class="btn primary" id="rgo">Restore</button></div>`, (el, close) => {
        el.querySelector('#rgo').onclick = async ev => {
          const mode = el.querySelector('[name=rmode]:checked').value;
          if (mode === 'all' && all.count.replaced && !ask(`Replace ${all.count.replaced} records with the older versions in this backup?`)) return;
          ev.target.disabled = true;
          const msg = t => { el.querySelector('#rmsg').textContent = t; };
          try {
            const plan = mode === 'all' ? all : some;
            const ph = await runRestore(ctx, b, plan, { settings: el.querySelector('#rset').checked, progress: msg });
            close(); toast(`Restored ${plan.writes.length} records${ph ? ` and ${ph} photos` : ''}.`, 5000);
          } catch (x) { msg('Stopped: ' + explain(x) + '. Run it again to finish; nothing is doubled.'); ev.target.disabled = false; }
        };
      });
    } catch (x) { say('Couldn\'t read that file: ' + explain(x) + '.'); }
  });
  main.querySelectorAll('[data-back]').forEach(b => b.onclick = async () => {
    const [col, id] = b.dataset.back.split('/');
    b.disabled = true;
    try {
      const rec = store.byId(col, id);
      const warn = col === 'deals' ? R.dealWarnings(rec, id, S.all.deals) : col === 'vehicles' ? R.vehicleWarnings(rec, id, S.all.vehicles) : [];
      if (warn.length && !ask(warn.join('\n') + '\n\nBring it back anyway?')) { b.disabled = false; return; }
      await store.restore(col, id);
      if (col === 'deals') await store.afterDeal(null, { ...rec, deleted: 0 });
      toast('Brought back');
    } catch (x) { toast('Couldn\'t bring it back: ' + explain(x)); b.disabled = false; }
  });
  $('#setpw')?.addEventListener('click', async () => {
    const f = $('#ppf'), msg = t => { $('#pwmsg').textContent = t; }, u = auth.currentUser || S.user;
    if (f.pw.value.length < 8) return msg('Use at least 8 characters.');
    if (f.pw.value !== f.pw2.value) return msg('The two don\'t match.');
    const has = (u.providerData || []).some(p => p.providerId === 'password');
    const go = () => has ? F.updatePassword(u, f.pw.value) : F.linkWithCredential(u, F.EmailAuthProvider.credential(u.email, f.pw.value));
    try {
      try { await go(); } catch (e) {
        if (!/requires-recent-login/.test(e.code || '')) throw e;
        if ((u.providerData || []).some(p => p.providerId === 'google.com')) await F.reauthenticateWithPopup(u, new F.GoogleAuthProvider());
        else throw e;
        await go();
      }
      f.reset(); msg(has ? 'Password changed.' : `Done. Sign in on the phone app with ${u.email} and this password.`);
    } catch (e) { msg('Couldn\'t set it: ' + explain(e) + '.'); }
  });
}

/** Brings in a phone app backup. Returns the summary line. */
export async function importPhone(ctx, file, progress) {
  let json, zip = null;
  if (/\.zip$/i.test(file.name)) {
    zip = await (await zipLib()).loadAsync(file);
    const f = zip.file('backup.json');
    if (!f) throw new Error(zip.file('dealer-desk.json') ? 'this is a website backup. Use Restore from a backup instead' : 'this isn\'t a Dealer Desk backup');
    json = JSON.parse(await f.async('string'));
  } else json = JSON.parse(await file.text());
  const plan = R.planImport(json, await readRecords(ctx));
  await ctx.store.bulk(plan.writes, (a, b) => progress(`Saving… ${a} of ${b}`), 'Phone import');
  let pics = 0;
  if (zip) for (const [carId, names] of plan.photos) {
    const photos = [];
    for (const n of names.slice(0, 20)) {
      const f = zip.file('photos/' + n);
      if (!f) continue;
      progress(`Adding photos… ${++pics}`);
      try { photos.push(await ctx.uploadPhoto(carId, new File([await f.async('blob')], n, { type: 'image/jpeg' }), photos.length > 0)); } catch { pics--; }
    }
    if (photos.length) await ctx.store.bulk([['vehicles', carId, { photos }]], () => {}, 'Phone import');
  }
  ctx.logActivity('imported phone backup', R.importSummary(plan));
  return R.importSummary(plan) + (pics ? ` ${pics} photos came in too.` : '');
}

// ---------- idle sign-out ----------
let idleTimer = null, idleMin = 0;
const touch = () => { const n = Date.now(); if (n - (Number(localStorage.getItem('dd.last')) || 0) > 5000) localStorage.setItem('dd.last', String(n)); };
/** Signs this device out after the dealership's idle time. Activity in any tab counts. 0 turns it off. */
export function watchIdle(minutes, onOut) {
  minutes = Number(minutes) || 0;
  if (minutes === idleMin && (idleTimer || !minutes)) return;
  clearInterval(idleTimer); idleTimer = null; idleMin = minutes;
  const evs = ['pointerdown', 'keydown', 'wheel', 'touchstart', 'pointermove'];
  evs.forEach(e => window.removeEventListener(e, touch));
  if (!minutes) return;
  localStorage.setItem('dd.last', String(Date.now()));
  evs.forEach(e => window.addEventListener(e, touch, { passive: true }));
  idleTimer = setInterval(() => {
    if (Date.now() - (Number(localStorage.getItem('dd.last')) || 0) < idleMin * 60000) return;
    clearInterval(idleTimer); idleTimer = null; idleMin = 0;
    sessionStorage.setItem('dd.why', `Signed out after ${minutes} minutes without use.`);
    onOut();
  }, 15000);
}

// ---------- email check ----------
/** Invites open only for a confirmed email, so nobody can join by typing someone else's address. */
export function verifyNote(user) {
  if (!user?.email || user.emailVerified) return '';
  return `<div class="card" id="verify" style="margin:14px 0 18px"><b>Joining a dealership that invited you?</b> First confirm ${esc(user.email)}: open the email we sent and tap the link, then come back here.
    <div class="actions" style="margin-top:12px;justify-content:flex-start"><button class="btn primary" id="verified">I tapped the link</button><button class="btn" id="resend">Send it again</button></div><div class="muted" id="vmsg" role="status"></div></div>`;
}
export function bindVerify(el, again) {
  const msg = t => { const m = el.querySelector('#vmsg'); if (m) m.textContent = t; };
  el.querySelector('#resend')?.addEventListener('click', () => F.sendEmailVerification(auth.currentUser).then(() => msg('Sent. Check your spam folder too.'), e => msg('Couldn\'t send it: ' + explain(e) + '.')));
  el.querySelector('#verified')?.addEventListener('click', async () => {
    try {
      const u = auth.currentUser; await u.reload(); await u.getIdToken(true);
      if (u.emailVerified) again(); else msg('It isn\'t confirmed yet. Open the link in the email, then try again.');
    } catch (e) { msg(explain(e)); }
  });
}
export { signOutClean, db };
