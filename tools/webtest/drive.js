// Lets a tester use the real website code by typing commands, without a browser: `node tools/webtest/drive.js 8101`
// then e.g.  curl -s localhost:8101 --data 'look'. Made-up data only, kept in this process; nothing reaches Firebase.
// Commands: look | go <page> | click <n> | fill <n> <value> | read (page text only) | answer yes|no|<text for a prompt> | save <file> | open <file>
import { JSDOM, VirtualConsole } from 'jsdom';
import fs from 'node:fs';
import http from 'node:http';
import path from 'node:path';
import { registerHooks } from 'node:module';
import { pathToFileURL } from 'node:url';
const HERE = path.dirname(new URL(import.meta.url).pathname), WEB = path.join(HERE, '../../web');
const vc = new VirtualConsole(), notes = [];
vc.on('jsdomError', e => { if (!/not implemented/i.test(e.message)) notes.push('PAGE ERROR: ' + e.message); });
const w = new JSDOM(fs.readFileSync(path.join(WEB, 'index.html'), 'utf8').replace(/<script type="module".*?<\/script>/, ''), { url: 'https://dealer.test/', pretendToBeVisual: true, virtualConsole: vc }).window;
const G = (k, v) => Object.defineProperty(globalThis, k, { value: v, configurable: true, writable: true });
for (const k of ['document', 'location', 'history', 'localStorage', 'sessionStorage', 'navigator', 'MutationObserver', 'HTMLElement', 'Event', 'KeyboardEvent']) G(k, w[k]);
G('window', w);
let answer = 'yes';
G('confirm', m => { notes.push(`The page asked: "${m}" and got ${answer === 'no' ? 'Cancel' : 'OK'}`); return answer !== 'no'; }); w.confirm = globalThis.confirm;
G('prompt', m => { notes.push(`The page asked for text: "${m}" and got "${answer}"`); return answer === 'no' ? null : answer; }); w.scrollTo = () => {}; w.print = () => notes.push('(the print window would open)');
const files = []; URL.createObjectURL = b => { files.push(b); return 'blob:x'; }; URL.revokeObjectURL = () => {};
w.HTMLAnchorElement.prototype.click = function () { if (this.download) files.at(-1)?.text().then(t => notes.push(`Downloaded ${this.download}:\n${t.slice(0, 3000)}`)); else this.dispatchEvent(new w.MouseEvent('click', { bubbles: true, cancelable: true })); };
const realFetch = globalThis.fetch;
G('fetch', async u => { u = String(u); if (u.startsWith('file:')) return new Response(fs.readFileSync(new URL(u))); if (u.startsWith('data:')) return realFetch(u); return new Response('', { status: 503 }); });
process.on('unhandledRejection', e => notes.push('PAGE ERROR: ' + (e?.message || e)));
process.on('uncaughtException', e => notes.push('PAGE ERROR: ' + (e?.message || e)));
console.error = (...a) => notes.push('CONSOLE ERROR: ' + a.map(x => x?.message || x).join(' '));
const mock = pathToFileURL(path.join(HERE, 'mockfirebase.js')).href;
registerHooks({ resolve: (s, c, next) => s.endsWith('vendor/firebase.js') ? { url: mock, shortCircuit: true } : next(s, c) });
const L = await import(pathToFileURL(path.join(WEB, 'js/logic.js')).href);
for (const k of new Set([...L.VEHICLE_FIELDS, ...L.CUSTOMER_FIELDS, ...L.DEAL_FIELDS, 'pw', 'pw2', 'slug', 'email', 'role', 'amount', 'late_fee']))
  if (!(k in w.HTMLFormElement.prototype)) Object.defineProperty(w.HTMLFormElement.prototype, k, { get() { return this.elements.namedItem(k) || undefined; } });
await import(pathToFileURL(path.join(WEB, 'js/app.js')).href);
const wait = (ms = 120) => new Promise(r => setTimeout(r, ms));
let items = [];
/** What a person sees now: the open form, dialog window or page, with a number on everything that can be used. */
function look(only) {
  const doc = w.document, view = doc.querySelector('.pf-view'), modals = doc.querySelectorAll('.modal-back'), top = view || modals[modals.length - 1] || doc.querySelector('#app') || doc.body;
  items = []; let out = '';
  const block = new Set(['DIV', 'P', 'TR', 'LI', 'H1', 'H2', 'H3', 'LABEL', 'SECTION', 'FORM', 'TABLE', 'UL', 'OL', 'DETAILS', 'SUMMARY', 'NAV', 'ASIDE', 'MAIN']);
  const walk = n => {
    if (n.nodeType === 3) { out += n.textContent.replace(/\s+/g, ' '); return; }
    if (n.nodeType !== 1 || ['SCRIPT', 'STYLE', 'svg', 'SVG'].includes(n.tagName) || n.hidden || n.style?.display === 'none') return;
    if (n.tagName === 'IMG' && n.closest('.pf-view')) { out += '\n(printed form picture)\n'; return; }
    const id = () => { items.push(n); return items.length; };
    if (['INPUT', 'TEXTAREA', 'SELECT'].includes(n.tagName)) {
      if (n.type === 'hidden') return;
      if (only) { out += ` ${n.tagName === 'SELECT' ? n.selectedOptions[0]?.textContent || '' : n.type === 'checkbox' ? (n.checked ? '[x]' : '[ ]') : n.value} `; return; }
      const v = n.tagName === 'SELECT' ? `"${n.selectedOptions[0]?.textContent || ''}" choices: ${[...n.options].slice(0, 40).map(o => o.textContent.trim()).join(' | ')}` : n.type === 'checkbox' ? (n.checked ? 'ticked' : 'not ticked') : `"${n.value}"${n.type !== 'text' ? ' ' + n.type : ''}`;
      out += ` {${id()}: ${v}${n.disabled ? ' (disabled)' : ''}} `; return;
    }
    const use = n.tagName === 'BUTTON' || (n.tagName === 'A' && n.href) || n.classList.contains('click') || n.dataset?.go || n.tagName === 'SUMMARY';
    if (block.has(n.tagName)) out += '\n'; if (n.tagName === 'TD' || n.tagName === 'TH') out += ' | ';
    if (use && !only) out += `[${id()}${n.disabled ? ' disabled' : ''}] `;
    if (n.tagName === 'DETAILS' && !n.open && !only) { walk(n.querySelector('summary')); out += ' (closed; its fields still work) '; [...n.children].slice(1).forEach(walk); return; }
    n.childNodes.forEach(walk); if (block.has(n.tagName)) out += '\n';
  };
  walk(top);
  const toast = [...doc.querySelectorAll('.toast')].map(t => t.textContent).join(' ');
  return (toast ? `MESSAGE ON SCREEN: ${toast}\n` : '') + (view ? 'PRINT PREVIEW\n' : modals.length ? 'WINDOW OPEN OVER THE PAGE\n' : '') + out.replace(/[ \t]+/g, ' ').replace(/ ?\n[ \n]*/g, '\n').trim();
}
async function run(line) {
  const [, cmd, rest = ''] = /^(\w+)\s*([\s\S]*)$/.exec(line.trim()) || [];
  if (cmd === 'look') return look(); if (cmd === 'read') return look(true);
  if (cmd === 'answer') { answer = rest; return 'ok'; }
  if (cmd === 'go') { w.location.hash = '#/' + rest; await wait(); return look(); }
  if (cmd === 'save') { fs.writeFileSync(rest, w.localStorage.getItem('mockfs') || '{}'); return 'saved'; }
  if (cmd === 'open') { w.localStorage.setItem('mockfs', fs.readFileSync(rest, 'utf8')); globalThis.__mock.notify(); await wait(); return 'opened'; }
  const [, num, value = ''] = /^(\d+)\s*([\s\S]*)$/.exec(rest) || [], el = items[num - 1];
  if (!el) return 'No item with that number. Use look first.';
  if (!el.isConnected) return 'That item is gone; the page changed. Use look again.';
  if (cmd === 'click') { if (el.disabled) return 'It is disabled.'; el.click(); await wait(200); return look(); }
  if (cmd === 'fill') {
    if (el.type === 'checkbox') el.checked = /^(yes|true|on|tick)/i.test(value);
    else if (el.tagName === 'SELECT') { const o = [...el.options].find(x => x.textContent.trim().toLowerCase() === value.trim().toLowerCase()) || [...el.options].find(x => x.textContent.toLowerCase().includes(value.trim().toLowerCase())); if (!o) return 'No such choice.'; el.value = o.value; }
    else { el.value = value; if (el.value !== value) return `The field did not accept that (${el.type}). Dates are YYYY-MM-DD.`; }
    el.dispatchEvent(new w.Event('input', { bubbles: true })); el.dispatchEvent(new w.Event('change', { bubbles: true })); await wait(30); return 'filled';
  }
  return 'Commands: look, read, go <page>, click <n>, fill <n> <value>, answer yes|no|<text>, save <file>, open <file>';
}
let chain = Promise.resolve();
http.createServer((q, s) => { let b = ''; q.on('data', c => b += c); q.on('end', () => { chain = chain.then(async () => { const out = []; for (const l of b.split('\n').filter(x => x.trim())) { try { out.push(await run(l)); } catch (e) { out.push('PAGE ERROR: ' + e.message); } } const extra = notes.splice(0).join('\n'); s.end(out.join('\n---\n') + (extra ? '\n\n' + extra : '') + '\n'); }); }); }).listen(+process.argv[2] || 8101, '127.0.0.1', () => console.log('ready'));
