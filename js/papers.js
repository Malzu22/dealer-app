// The dealership's own PDFs on a deal: papers printed somewhere else (another dealer system, a lender) that belong in this
// deal's pack. The file is kept exactly as it was added, only inside the dealership's private records, never on its public website.
import { F } from './fb.js';
import * as FM from './forms.js';
import { settle } from './store.js';
import { dealPapers } from './records.js';

export const MAX_BYTES = 5 * 1024 * 1024, MAX_PAGES = 20;
/** Bytes in one database record: as base64 text it stays under the 1 MB limit. */
export const PART = 690000;

const toText = bytes => { let s = ''; for (let i = 0; i < bytes.length; i += 32768) s += String.fromCharCode.apply(null, bytes.subarray(i, i + 32768)); return btoa(s); };
const toBytes = text => Uint8Array.from(atob(text), c => c.charCodeAt(0));
const HEAD = 'data:application/pdf;base64,';
export const partId = (id, i) => `${id}_${i}`;
/** What a deal's PDF records carry in place of a car. */
export const owner = dealId => 'deal:' + dealId;

// ---------- PDF.js, loaded the first time a PDF is used ----------
let lib = null;
async function pdfjs() {
  if (globalThis.__pdfTest) return globalThis.__pdfTest;
  if (!lib) lib = import('../vendor/pdfjs/pdf.min.mjs').then(m => { m.GlobalWorkerOptions.workerSrc = new URL('../vendor/pdfjs/pdf.worker.min.mjs', import.meta.url).href; return m; }).catch(e => { lib = null; throw new Error("the PDF reader didn't load. Check the connection and try again"); });
  return lib;
}
async function openPdf(bytes) {
  const m = await pdfjs(), at = d => new URL(`../vendor/pdfjs/${d}/`, import.meta.url).href;
  try {
    // A copy, because the reader takes the bytes it is given.
    return await m.getDocument({ data: bytes.slice(), standardFontDataUrl: at('standard_fonts'), wasmUrl: at('wasm'), isEvalSupported: false }).promise;
  } catch (e) {
    throw new Error(e?.name === 'PasswordException' ? 'it has a password. Save it again without one' : "it couldn't be opened as a PDF");
  }
}
const done = doc => { try { (doc.loadingTask || doc).destroy(); } catch { /* already closed */ } };

/** Checks a file someone picked. Returns { bytes, pages, name, size }. */
export async function readPdf(file) {
  if (file.size > MAX_BYTES) throw new Error('it is over 5 MB. Save it as a smaller PDF');
  const bytes = new Uint8Array(await file.arrayBuffer());
  if (!String.fromCharCode(...bytes.subarray(0, 1024)).includes('%PDF-')) throw new Error("it isn't a PDF");
  const doc = await openPdf(bytes), pages = doc.numPages;
  done(doc);
  if (pages > MAX_PAGES) throw new Error(`it has ${pages} pages. The most is ${MAX_PAGES}`);
  return { bytes, pages, name: String(file.name || 'paper.pdf').slice(0, 120), size: bytes.length };
}

/** A sharp picture of every page, for the print view. */
async function pictures(bytes) {
  const doc = await openPdf(bytes), out = [];
  try {
    for (let i = 1; i <= doc.numPages; i++) {
      const page = await doc.getPage(i), one = page.getViewport({ scale: 1 }), view = page.getViewport({ scale: Math.min(200 / 72, 3400 / Math.max(one.width, one.height)) });
      const c = document.createElement('canvas');
      c.width = Math.round(view.width); c.height = Math.round(view.height);
      await page.render({ canvas: c, viewport: view, intent: 'print' }).promise;
      out.push(URL.createObjectURL(await new Promise((ok, no) => c.toBlob(b => b ? ok(b) : no(new Error("a page couldn't be drawn")), 'image/png'))));
      c.width = c.height = 0;
    }
  } finally { done(doc); }
  return out;
}

// ---------- Saving and loading ----------
const kept = new Map(); // file id → its bytes, for this visit

/** Saves the file and puts it in the spots given ('own_bos', …). */
export async function add(ctx, dealId, spots, pdf) {
  if (navigator.onLine === false) throw new Error('connect to the internet first');
  const id = F.doc(ctx.dcol('photos')).id, parts = Math.ceil(pdf.bytes.length / PART);
  for (let i = 0; i < parts; i++) await settle(F.setDoc(ctx.dref('photos', partId(id, i)), { carId: owner(dealId), paper: id, part: i, data: HEAD + toText(pdf.bytes.subarray(i * PART, (i + 1) * PART)), at: Date.now(), by: ctx.me() }), e => ctx.toast(`${pdf.name} couldn't be saved: ${e.message}`, 9000), 30000);
  kept.set(id, pdf.bytes);
  const line = { id, name: pdf.name, pages: pdf.pages, size: pdf.size, parts, at: Date.now(), by: ctx.me() };
  const deal = ctx.store.byId('deals', dealId), old = spots.map(k => FM.ownPaper(deal, k)).filter(Boolean), change = Object.fromEntries(spots.map(k => [k, line]));
  await ctx.store.papers(dealId, change, `added ${pdf.name}`);
  await tidy(ctx, { ...deal, papers: { ...deal?.papers, ...change } }, old);
  return line;
}
export async function remove(ctx, dealId, spots) {
  const deal = ctx.store.byId('deals', dealId), old = spots.map(k => FM.ownPaper(deal, k)).filter(Boolean), change = Object.fromEntries(spots.map(k => [k, null]));
  await ctx.store.papers(dealId, change, `took out ${[...new Set(old.map(o => o.name))].join(', ')}`);
  await tidy(ctx, { ...deal, papers: { ...deal?.papers, ...change } }, old);
}
/** Deletes files the deal, as it is after the change, no longer points to. One that a printed pack in the jacket used stays. */
export async function tidy(ctx, deal, old) {
  const used = dealPapers(deal);
  for (const o of new Map(old.map(p => [p.id, p])).values()) if (!used.has(o.id)) for (let i = 0; i < o.parts; i++) await F.deleteDoc(ctx.dref('photos', partId(o.id, i))).catch(() => {});
}
export async function bytesOf(ctx, line) {
  if (kept.has(line.id)) return kept.get(line.id);
  const parts = await Promise.all(Array.from({ length: line.parts || 1 }, (_, i) => F.getDoc(ctx.dref('photos', partId(line.id, i))).catch(() => null)));
  if (parts.some(p => !p?.exists?.())) throw new Error(`"${line.name}" couldn't be loaded. If it was added on a phone, open the app there so it can send it`);
  const all = parts.map(p => toBytes(p.data().data.slice(HEAD.length))), out = new Uint8Array(all.reduce((n, b) => n + b.length, 0));
  let at = 0; for (const b of all) { out.set(b, at); at += b.length; }
  kept.set(line.id, out);
  return out;
}
/** Gets the pages of every PDF these forms need, so they can be built in order. Call before FM.buildMany. */
export async function ready(ctx, keys, x) {
  const need = new Map(keys.map(k => FM.ownPaper(x.d, k)).filter(Boolean).map(p => [p.id, p]));
  if (!need.size) return x;
  const own = {};
  for (const p of need.values()) own[p.id] = await pictures(await bytesOf(ctx, p));
  return { ...x, own };
}
/** Opens the file itself, untouched, in a new tab. */
export async function open(ctx, line) {
  const tab = window.open('', '_blank'), bytes = await bytesOf(ctx, line).catch(e => { tab?.close(); throw e; });
  const url = URL.createObjectURL(new Blob([bytes], { type: 'application/pdf' }));
  if (tab) tab.location.href = url; else location.href = url;
  setTimeout(() => URL.revokeObjectURL(url), 600000);
}
