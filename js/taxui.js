// The Taxes page (managers): what's due, month, quarter and year reports with print and CSV, expenses and setup.
// Also the money received on a deal, which the in-house and cash reports are built from. The math is in tax.js.
import { isNarrow } from './narrow.js';
import { F } from './fb.js';
import * as L from './logic.js';
import * as T from './tax.js';
import { settle, explain } from './store.js';
import { show, build, context, taxForm } from './forms.js';

const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const $m = n => (Number(n) || 0).toLocaleString('en-US', { style: 'currency', currency: 'USD' });
const day = iso => iso ? new Date(iso + 'T12:00:00').toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' }) : '';
const plural = (n, a, b) => `${n} ${n === 1 ? a : b}`;

// ---------- data ----------
/** Payments, expenses and closed periods load the first time the Taxes page opens, then stay up to date. */
export function load(ctx) {
  const { S, dcol, redraw } = ctx;
  if (S.money?.dealer === S.dealer.id) return S.money;
  const m = S.money = { dealer: S.dealer.id, payments: [], expenses: [], periods: {}, ready: 0, trouble: '' };
  const sub = (name, put) => S.unsub.push(F.onSnapshot(dcol(name), s => { put(s.docs.map(d => ({ ...d.data(), id: d.id }))); m.ready |= { payments: 1, expenses: 2, taxperiods: 4 }[name]; if (S.money === m) redraw(); },
    e => { m.trouble = `Couldn't load ${name === 'taxperiods' ? 'closed periods' : name}: ${explain(e)}. These reports would be incomplete.`; redraw(); }));
  sub('payments', l => { m.payments = l; }); sub('expenses', l => { m.expenses = l; }); sub('taxperiods', l => { m.periods = Object.fromEntries(l.map(p => [p.id, p])); });
  return m;
}
/** The next filing dates for the dashboard; needs no extra reading. */
export const upcoming = (dealer, days = 14, now = L.today()) => T.calendar(dealer, now, T.addDays(now, days)).filter(x => x.kind === 'vit' || x.kind === 'vity' || dealer.tax);

// ---------- reports as tables ----------
const col = (k, label, o = {}) => ({ k, label, ...o });
const COLS = {
  vit: [col('date', 'Date of sale', { d: 1 }), col('year', 'Model year'), col('make', 'Make'), col('vin', 'VIN'), col('buyer', "Purchaser's name"), col('type', 'Type'), col('price', 'Sales price', { m: 1 }), col('tax', 'Unit property tax', { m: 1 })],
  sales: [col('deal_no', 'Deal'), col('date', 'Date', { d: 1 }), col('car', 'Car'), col('buyer', 'Buyer'), col('price', 'Price', { m: 1 }), col('doc', 'Doc fee', { m: 1 }), col('cost', 'Cost', { m: 1 })],
  tax: [col('deal_no', 'Deal'), col('date', 'Date', { d: 1 }), col('buyer', 'Buyer'), col('price', 'Price', { m: 1 }), col('trade', 'Trade-in', { m: 1 }), col('taxable', 'Taxable', { m: 1 }), col('tax', '6.25% tax', { m: 1 }), col('how', 'How it is paid')],
  sf: [col('date', 'Date', { d: 1 }), col('deal_no', 'Deal'), col('buyer', 'Buyer'), col('county', 'Title county'), col('why', 'What'), col('received', 'Received', { m: 1 }), col('taxable', 'Subject to tax', { m: 1 })],
  interest: [col('date', 'Date', { d: 1 }), col('deal_no', 'Deal'), col('buyer', 'Buyer'), col('amount', 'Paid', { m: 1 }), col('principal', 'Principal', { m: 1 }), col('interest', 'Interest', { m: 1 }), col('late', 'Late fee', { m: 1 })],
  stock: [col('stock', 'Stock'), col('car', 'Car'), col('vin', 'VIN'), col('acquired', 'Bought', { d: 1 }), col('cost', 'Cost', { m: 1 }), col('recon', 'Recon', { m: 1 }), col('total', 'Total', { m: 1 })],
  expenses: [col('date', 'Date', { d: 1 }), col('cat', 'Category'), col('vendor', 'Paid to'), col('note', 'Note'), col('amount', 'Amount', { m: 1 })],
};
const cell = (c, r) => c.m ? $m(r[c.k]) : c.d ? (r[c.k] ? r[c.k].slice(5).replace('-', '/') + '/' + r[c.k].slice(2, 4) : '') : esc(r[c.k]);
/** A table whose last line is the sum of its money columns, so every total traces to its lines. sum: 'field' list or all. */
function table(cols, rows, { cls = '', click = false, empty = 'Nothing in this period.' } = {}) {
  if (!rows.length) return `<p class="muted">${esc(empty)}</p>`;
  const tot = c => c.m ? $m(rows.reduce((s, r) => s + Math.round((+r[c.k] || 0) * 100), 0) / 100) : '';
  return `<div class="tw"><table class="${cls}"><thead><tr>${cols.map(c => `<th class="${c.m ? 'num' : ''}">${esc(c.label)}</th>`).join('')}</tr></thead><tbody>${rows.map(r => `<tr ${click && r.deal ? `class="click" data-deal="${esc(r.deal)}"` : ''}>${cols.map(c => `<td class="${c.m ? 'num' : ''}">${cell(c, r)}</td>`).join('')}</tr>`).join('')}
    <tr class="total">${cols.map((c, i) => `<td class="${c.m ? 'num' : ''}"><b>${i ? tot(c) : 'Total'}</b></td>`).join('')}</tr></tbody></table></div>`;
}
const lines = l => `<table class="tlines"><tbody>${l.filter(Boolean).map(([a, b, bold, note]) => `<tr class="${bold ? 'total' : ''}"><td>${bold ? `<b>${esc(a)}</b>` : esc(a)}${note ? `<div class="muted">${esc(note)}</div>` : ''}</td><td class="num">${bold ? `<b>${esc(b)}</b>` : esc(b)}</td></tr>`).join('')}</tbody></table>`;
const boxes = by => `<div class="tw"><table class="tboxes"><thead><tr><th></th>${Object.entries(T.VIT_TYPES).map(([k, t]) => `<th class="num">${k}<div class="muted">${esc(t.split(' (')[0])}</div></th>`).join('')}</tr></thead><tbody>
  <tr><td>Units sold</td>${Object.keys(T.VIT_TYPES).map(k => `<td class="num">${by[k].units}</td>`).join('')}</tr><tr><td>Sales amounts</td>${Object.keys(T.VIT_TYPES).map(k => `<td class="num">${$m(by[k].amount)}</td>`).join('')}</tr></tbody></table></div>`;
const HOW = { '': 'County, with title', deferred: 'Comptroller, as paid', out_of_state: 'Exempt, left Texas', resale: 'Exempt, resale' };

/** Every report the page shows: { title, due, form, total, body(sections), problems, rep, csv }. */
export function report(ctx, kind, period) {
  const { S } = ctx, all = S.all, d = S.dealer, m = S.money || { payments: [], expenses: [] }, pays = m.payments, exps = m.expenses;
  if (kind === 'vit') {
    const r = T.vitMonth(all, d, period), reasons = [...new Set(r.rows.filter(x => x.reason).map(x => `${x.type}: ${x.reason}`))];
    return { id: 'vit-' + period, title: `Inventory tax, ${r.label}`, form: 'Form 50-246', due: r.due, rep: r, problems: r.problems, headline: r.firstYear ? 'File the statement with no payment' : `${$m(r.payable)} due to the county`,
      sections: [['Sales this month', table(COLS.vit, r.rows, { click: true, empty: 'No sales this month. The statement still has to be filed, saying no sales were made.' }) + (reasons.length ? `<p class="muted">No unit property tax because: ${esc(reasons.join('; '))}.</p>` : '')],
        ['Unit property tax factor', lines([['Factor for ' + r.label.split(' ')[1], r.factor ? r.factor.toFixed(8).replace(/0+$/, '') : 'Not set'], ['Total unit property tax', $m(r.total), true, 'The sum of the column above'], r.charged ? ['Collected from buyers on these deals', $m(r.charged)] : null, r.firstYear ? ['Amount to send', '$0.00', true, 'A dealer that was not in business on January 1 files each month but sends no money that year (Tax Code 23.122(g)).'] : null])],
        ['Units and sales by type', boxes(r.byType)]],
      send: 'Original and payment to the county tax office. Copy to the appraisal district.', csv: ['vit', r.rows] };
  }
  if (kind === 'vity') {
    const r = T.vitYear(all, d, +period);
    return { id: 'vity-' + period, title: `Inventory declaration for ${period}`, form: 'Form 50-244', due: r.due, rep: r, problems: r.problems, headline: `${$m(r.value)} inventory value for ${period}`,
      sections: [[`Units and sales in ${period - 1}`, boxes(r.byType)], ['Market value', lines([[`Motor vehicle inventory sales in ${period - 1}`, $m(r.byType.MV.amount)], ['Divided by 12', $m(r.value), true]])], [`Every sale in ${period - 1}`, table(COLS.vit.filter(c => c.k !== 'tax'), r.rows, { click: true })]],
      send: 'Original to the appraisal district. Copy to the county tax office. Attach a list of all your locations and dealer licenses.', csv: ['vit', r.rows] };
  }
  if (kind === 'sf') {
    const r = T.sf117(all, pays, d, period);
    return { id: 'sf-' + period, title: `Seller-financed sales tax, ${r.label}`, form: 'Form 14-117', due: r.due, rep: r, problems: r.problems, headline: `${$m(r.total)} due to the Comptroller`,
      sections: [['By county where the title was filed', table([col('county', 'County'), col('receipts', 'Gross receipts collected (A)', { m: 1 }), col('taxable', 'Receipts subject to tax (B)', { m: 1 })], r.counties, { empty: 'No taxable receipts. The report still has to be filed.' })],
        ['Tax', lines([['Line 2a. Total receipts subject to tax', $m(r.taxable)], ['Line 4a. Tax at 6.25%', $m(r.line4)], ['Line 8a. Discount for filing on time (0.5%)', '-' + $m(r.discount)], ['Line 9a. Total due', $m(r.total), true]])],
        ['Every receipt', table(COLS.sf, r.rows, { click: true }) + '<p class="muted">Interest is not taxed. It is spread evenly over each contract to find the taxable part of a payment. Have your accountant check the method before the first filing. Column A also counts this period\'s sales whose tax went to the county, without that tax; it doesn\'t change what you owe.</p>' + (r.others.length ? table([col('date', 'Date', { d: 1 }), col('deal_no', 'Deal'), col('buyer', 'Buyer'), col('county', 'Title county'), col('amount', 'In column A only', { m: 1 })], r.others, { click: true }) : '')]],
      send: 'File with the Comptroller. Webfile works too.', csv: ['sf', r.rows] };
  }
  const r = T.results(all, pays, exps, d, period), g = T.range(period), tax = T.salesTaxRows(all, g).map(x => ({ ...x, how: HOW[x.status] || '' })), year = g.kind === 'year';
  const v99 = year ? T.vendors1099(exps, g.year) : [], occ = year && d.tax?.bhph ? T.occcYear(all, pays, g.year) : null;
  return { id: 'results-' + period, title: `${g.label} figures`, form: year ? 'For the income tax return' : 'For estimated tax and your books', due: '', rep: { ...r, total: r.net }, problems: r.problems, headline: `${$m(r.net)} before income tax`,
    sections: [
      ['Profit', lines([[`Car sales (${plural(r.units, 'car', 'cars')})`, $m(r.sales)], ['Doc fees', $m(r.docFees)], r.products ? ['Service contracts and GAP charged', $m(r.products), false, 'Full amount charged. What you paid the provider goes in expenses.'] : null, r.otherFees ? ['Other fees', $m(r.otherFees)] : null, r.vitCharged ? ['Inventory tax collected from buyers', $m(r.vitCharged)] : null,
        ['Gross receipts', $m(r.gross), true, 'In-house sales count in full in the year of the sale, not as payments come in.'], ['Cost of the cars sold', '-' + $m(r.cost)], ['Gross profit', $m(r.grossProfit), true], r.interest ? ['Interest earned on in-house contracts', $m(r.interest)] : null, r.late ? ['Late fees', $m(r.late)] : null,
        r.repoLoss ? [r.repoLoss > 0 ? 'Loss on repossessed cars' : 'Gain on repossessed cars', (r.repoLoss > 0 ? '-' : '') + $m(Math.abs(r.repoLoss)), false, 'What was still owed, less sales tax that never came due, less what the car was worth.'] : null, ['Expenses', '-' + $m(r.spent)], ['Before income tax', $m(r.net), true]])],
      ['Cost of goods sold', lines([['Inventory at the start', $m(r.beginCost), false, `${plural(r.begin.length, 'car', 'cars')} on ${day(T.addDays(g.from, -1))}`], ['Purchases and reconditioning', $m(r.purchases)], ['Inventory at the end', '-' + $m(r.endCost), false, `${plural(r.end.length, 'car', 'cars')} on ${day(g.to)}`], ['Cost of the cars sold', $m(r.cost), true]])],
      ['Expenses by category', r.byCat.length ? lines([...r.byCat.map(x => [x.label, $m(x.amount), false, `Schedule C line ${x.line}`]), ['Total expenses', $m(r.spent), true]]) : '<p class="muted">None entered.</p>'],
      ['Taxes on these sales', lines([['6.25% motor vehicle sales tax', $m(tax.reduce((s, x) => s + Math.round(x.tax * 100), 0) / 100), false, 'Paid to the county or the Comptroller. It is not your income.'], ...r.vitMonths.map(x => ['Inventory tax, ' + x.label, $m(x.total), false, 'Due ' + day(x.due)]), ['Inventory tax in this period', $m(r.vitOwed), true]])],
      ...(year ? [['Payments that may need a 1099', v99.length ? table([col('vendor', 'Paid to'), col('amount', 'Paid', { m: 1 })], v99) + `<p class="muted">Contract labor, commissions, rent and legal of ${$m(T.threshold1099(g.year))} or more, not paid by card. Companies taxed as corporations usually do not need one.</p>` : `<p class="muted">Nobody was paid ${$m(T.threshold1099(g.year))} or more.</p>`]] : []),
      ...(occ ? [['OCCC yearly report', lines([['Contracts made in ' + g.year, String(occ.made)], ['Amount financed on them', $m(occ.madeAmount)], ['Contracts serviced', String(occ.serviced)], ['Cars repossessed', String(occ.repossessed)], ['Balance on December 31', $m(occ.servicedBalance)]]) + `<p class="muted">Due ${day(occ.due)} on the OCCC portal.</p>`]] : []),
      ...(r.repos.length ? [['Cars repossessed', table([col('deal_no', 'Deal'), col('date', 'Date', { d: 1 }), col('buyer', 'Buyer'), col('owed', 'Still owed', { m: 1 }), col('tax', 'Tax not due', { m: 1 }), col('value', 'Car worth', { m: 1 }), col('loss', 'Loss', { m: 1 })], r.repos, { click: true })]] : []),
      ['Every sale', table(COLS.sales, r.rows, { click: true })], ['Sales tax on every deal', table(COLS.tax, tax, { click: true })],
      ...(r.interestRows.length ? [['In-house payments received', table(COLS.interest, r.interestRows, { click: true })]] : []),
      ...(r.expenses.length ? [['Every expense', table(COLS.expenses, r.expenses.map(e => ({ ...e, cat: (T.EXPENSES[e.category] || T.EXPENSES.other)[0] })))]] : []),
      [`Cars in stock on ${day(g.to)}`, table(COLS.stock, r.end) + '<p class="muted">At what the car cost plus reconditioning, as recorded today.</p>']],
    csv: ['sales', r.rows] };
}

// ---------- printing ----------
const PRINT_CSS = `.tx-p{height:auto!important;font-size:9pt}.tx-p h3{font-size:10.5pt;margin:12pt 0 4pt;border-bottom:1.5px solid #000}.tx-p table{width:100%;border-collapse:collapse;font-size:8pt}.tx-p th{text-align:left;font-size:7.5pt;vertical-align:bottom}.tx-p th,.tx-p td{padding:2pt 3pt;border-bottom:1px solid #ccc}
.tx-p thead{display:table-header-group}.tx-p tr{break-inside:avoid}.tx-p .num{text-align:right;white-space:nowrap}.tx-p .muted{color:#444;font-size:7.5pt}.tx-p h3{break-after:avoid}.tx-p .warnbox{border:1px solid #000;padding:4pt 6pt;margin:6pt 0}`;
export function printReport(ctx, r) {
  const d = ctx.S.dealer, t = d.tax || {};
  if (!document.getElementById('tx-css')) { const s = document.createElement('style'); s.id = 'tx-css'; s.textContent = PRINT_CSS; document.head.append(s); }
  const who = [d.name, [d.street, d.city, d.state, d.zip].filter(Boolean).join(', '), d.phone && 'Phone ' + d.phone, d.license && 'Dealer license (GDN) ' + d.license, /^vit/.test(r.id) && t.account && 'Appraisal district account ' + t.account, /^sf/.test(r.id) && d.sfPermit && 'Permit ' + d.sfPermit].filter(Boolean);
  const factorLine = /^vit-/.test(r.id) ? ' It can be attached to the form in place of its sales table.' : '';
  show(r.title, `<section class="pf-form tx-p"><div class="pf-head"><div><div class="pf-dealer">${esc(who[0] || '')}</div>${who.slice(1).map(x => `<div>${esc(x)}</div>`).join('')}</div>
    <div class="pf-title"><div>${esc(r.title)}</div><span>${esc(r.form)}</span>${r.due ? `<span>Due ${esc(day(r.due))}</span>` : ''}<span>Prepared ${esc(day(L.today()))}</span></div></div>
    <p class="muted">Figures prepared by Dealer Desk from your own records. This is a worksheet, not a filed return.${factorLine}</p>
    ${r.problems.length ? `<div class="warnbox"><b>Check before filing:</b> ${r.problems.map(esc).join(' ')}</div>` : ''}${r.sections.map(([h, b]) => `<h3>${esc(h)}</h3>${b}`).join('')}</section>`);
}
function saveCsv(ctx, r) {
  const [k, rows] = r.csv, a = document.createElement('a'), q = v => T.csv([['v', '']], [{ v }]).split('\r\n').slice(1, -1).join('\r\n');
  const extra = k === 'vit' ? [['deal_no', 'Deal'], ['model', 'Model'], ['reason', 'Reason for no tax']] : k === 'sales' ? [['type', 'Type'], ['vin', 'VIN'], ['products', 'Products'], ['other', 'Other fees'], ['vitCharged', 'Inventory tax charged'], ['salesTax', 'Sales tax'], ['financed', 'Financed in-house']] : [];
  a.href = URL.createObjectURL(new Blob(['\ufeff' + T.csv([...COLS[k].map(c => [c.k, c.label]), ...extra], rows)
    + '\r\n' + r.sections.map(([h, b]) => { const t = document.createElement('div'); t.innerHTML = b; const trs = [...t.querySelectorAll('tr')]; return trs.length ? q(h) + '\r\n' + trs.map(tr => [...tr.children].map(td => { td.querySelectorAll('.muted').forEach(n => n.replaceWith(' ' + n.textContent)); const s = td.textContent.replace(/\s+/g, ' ').trim(); return q(/^-?\$[\d,]+\.\d\d$/.test(s) ? s.replace(/[$,]/g, '') : s); }).join(',')).join('\r\n') + '\r\n' : ''; }).filter(Boolean).join('\r\n')], { type: 'text/csv' }));
  a.download = r.id + '.csv'; a.click();
}

// ---------- page ----------
/** True when the dealership has sold a car on its own contract. */
export const hasAccounts = S => S.data.deals.some(d => d.type === 'bhph' && ['sold', 'in_transit'].includes(d.stage));
function accountRows(ctx) {
  const { S } = ctx, m = load(ctx), C = new Map(S.all.customers.map(c => [c.id, c])), V = new Map(S.all.vehicles.map(v => [v.id, v]));
  return S.data.deals.filter(d => d.type === 'bhph' && ['sold', 'in_transit'].includes(d.stage) && !d.note_sold && d.date?.length === 10).map(d => {
    const r = L.desk(d), l = T.ledger({ ...d, amount_financed: r.amountFinanced, payment: r.payment, term: r.term }, m.payments), c = C.get(d.customer_id) || {};
    return { d, l, name: L.customerName(c), phone: c.phone || '', car: L.vehicleName(V.get(d.vehicle_id) || {}), payment: r.payment, freq: d.frequency, last: l.rows.at(-1)?.date || '' };
  }).sort((a, b) => a.l.repossessed - b.l.repossessed || b.l.daysLate - a.l.daysLate || a.name.localeCompare(b.name));
}
export const pastDue = ctx => { const m = load(ctx); return m.ready & 1 ? accountRows(ctx).filter(a => a.l.daysLate > 0) : []; };
/** In-house accounts: balance, next steps on who is behind, and a place to take a payment. */
export function accounts(ctx, main) {
  const { S, head } = ctx, m = load(ctx), rows = accountRows(ctx), open = rows.filter(a => a.l.balance > 0 && !a.l.repossessed), late = open.filter(a => a.l.daysLate > 0);
  const sum = f => $m(open.reduce((s, a) => s + Math.round(f(a) * 100), 0) / 100);
  main.innerHTML = head('In-house accounts') + (m.trouble ? `<div class="card warn-text" role="alert">${esc(m.trouble)}</div>` : '') + (m.ready & 1 ? '' : '<p class="muted">Loading payments…</p>') + `
    <div class="mstat"><div><span>Open accounts</span><b>${open.length}</b></div><div><span>Owed to you</span><b>${sum(a => a.l.balance)}</b></div><div class="${late.length ? 'bad' : ''}"><span>Behind</span><b>${late.length} · ${sum(a => a.l.pastDue)}</b></div></div>
    <div class="table-wrap tw"><table><thead><tr><th>Customer</th><th>Car</th><th class="num">Payment</th><th class="num">Balance</th><th class="num">Payoff today</th><th class="num">Past due</th><th>Last paid</th></tr></thead><tbody>${rows.map(a => `<tr class="click" data-acc="${esc(a.d.id)}"><td><b>${esc(a.name)}</b><div class="muted">${esc(a.phone)}</div></td><td>${esc(a.car)}<div class="muted">Deal ${esc(a.d.deal_no)}</div></td><td class="num">${$m(a.payment)}<div class="muted">${esc((L.FREQ[a.freq] || '').toLowerCase())}</div></td><td class="num">${$m(a.l.balance)}</td><td class="num">${$m(a.l.payoff)}</td><td class="num">${a.l.repossessed ? '<span class="pill">Repossessed</span>' : a.l.balance <= 0 ? '<span class="pill sold">Paid off</span>' : a.l.daysLate ? `<b>${$m(a.l.pastDue)}</b><div><span class="pill missing">${plural(a.l.daysLate, 'day', 'days')}</span></div>` : '<span class="pill available">Current</span>'}</td><td>${esc(day(a.last))}</td></tr>`).join('')}</tbody></table>${rows.length ? '' : '<div class="empty">No cars sold on your own contracts yet.</div>'}</div>
    <p class="muted">Open an account to take a payment and print its receipt. Balances use daily simple interest on a 365-day year.</p>`;
  main.querySelectorAll('[data-acc]').forEach(r => r.onclick = () => moneyDialog(ctx, S.data.deals.find(d => d.id === r.dataset.acc)));
}
const FILES = { vit: 'taxes/vit/', vity: 'taxes/vity/', sf: 'taxes/sf/' };
export function view(ctx, main, route) {
  const { S, head, field, toast, ask, readForm, busy, dref, logActivity, saveSettings, openDeal } = ctx, $ = s => main.querySelector(s), $$ = s => [...main.querySelectorAll(s)];
  if (!['owner', 'manager'].includes(S.role)) { main.innerHTML = head('Taxes') + '<div class="card"><p>Taxes are for owners and managers.</p></div>'; return; }
  const m = load(ctx), now = L.today(), d = S.dealer;
  let [tab = 'due', period = ''] = route;
  const lastM = T.prevMonth(T.monthOf(now)), lastQ = T.quarterOf(T.addDays(T.range(T.quarterOf(now)).from, -1)), lastY = String(+now.slice(0, 4) - 1);
  const NAV = [['due', "What's due", 'taxes'], ['vit', 'Month', 'taxes/vit/' + lastM], ['quarter', 'Quarter', 'taxes/quarter/' + lastQ], ['year', 'Year', 'taxes/year/' + (now.slice(5, 7) >= '11' ? now.slice(0, 4) : lastY)], ['expenses', 'Expenses', 'taxes/expenses'], ['setup', 'Setup', 'taxes/setup']];
  const on = tab === 'sf' ? (/-Q/.test(period) ? 'quarter' : 'vit') : tab === 'vity' ? 'year' : tab;
  const frame = html => { main.innerHTML = head('Taxes') + `<div class="filters"><div class="seg">${NAV.map(([k, t, h]) => `<button data-h="${h}" class="${on === k ? 'on' : ''}">${t}</button>`).join('')}</div></div>` + (m.trouble ? `<div class="card warn-text" role="alert">${esc(m.trouble)}</div>` : '') + html;
    $$('[data-h]').forEach(b => b.onclick = () => { location.hash = '#/' + b.dataset.h; }); $$('[data-deal]').forEach(r => r.onclick = () => openDeal(r.dataset.deal)); };

  if (tab === 'due') {
    const firstDeal = L.live(S.all.deals).map(q => String(q.date || '')).filter(q => q.length === 10).sort()[0];
    const cal = T.calendar(d, T.addDays(now, -400), T.addDays(now, 100)), done = x => m.periods[x.kind + '-' + x.period]?.closed;
    const row = x => { const late = x.due < now && !done(x), rep = FILES[x.kind]; return `<tr class="${rep ? 'click' : ''}" ${rep ? `data-h="${rep}${x.period}"` : ''}><td class="dt"><b>${esc(day(x.due))}</b></td><td>${esc(x.title)}<div class="muted">${esc([/^\d/.test(x.form) ? 'Form ' + x.form : x.form, x.note].filter(Boolean).join('. '))}</div></td><td>${done(x) ? '<span class="pill sold">Closed</span>' : late ? '<span class="pill missing">Date passed</span>' : ''}</td></tr>`; };
    // Dates that already went by only show for the reports this page tracks, because it can't know about the others.
    const past = cal.filter(x => x.due < now && FILES[x.kind] && !done(x) && firstDeal && T.range(x.kind === 'vity' ? String(+x.period - 1) : x.period).to >= firstDeal), next = cal.filter(x => x.due >= now);
    const titles = T.titleDeadlines(S.all, now), cash = T.cashWatch(S.all, m.payments).filter(x => T.addDays(x.due, 60) >= now);
    frame(`${d.tax ? '' : `<div class="card warn-text">Some dates depend on your business. Answer the questions in <a href="#/taxes/setup">Setup</a> to see all of yours.</div>`}
      <div class="card"><h2>Coming up</h2><table><tbody>${next.slice(0, 14).map(row).join('')}</tbody></table></div>
      ${past.length ? `<div class="card"><h2>Dates that passed and aren't closed here</h2><table><tbody>${past.map(row).join('')}</tbody></table><p class="muted">If you already filed one, open it and choose Close period.</p></div>` : ''}
      <div class="card"><h2>Titles and sales tax to file for buyers</h2>${titles.length ? `<div class="tw"><table><thead><tr><th>Deal</th><th>Buyer</th><th>Car</th><th class="num">Tax</th><th>File by</th></tr></thead><tbody>${titles.map(x => `<tr class="click" data-deal="${esc(x.deal)}"><td>${esc(x.deal_no)}</td><td>${esc(x.buyer)}</td><td>${esc(x.car)}</td><td class="num">${$m(x.tax)}</td><td>${esc(day(x.due))} ${x.late ? '<span class="pill missing">Late</span>' : ''}</td></tr>`).join('')}</tbody></table></div>` : '<p class="muted">Every sold deal has its title filed.</p>'}</div>
      ${cash.length ? `<div class="card"><h2>Cash over $10,000</h2><table><tbody>${cash.map(x => `<tr><td><b>${esc(x.buyer)}</b><div class="muted">Deal ${esc(x.deals)}: ${$m(x.total)} in cash by ${esc(day(x.date))}</div></td><td>File Form 8300 by ${esc(day(x.due))}</td></tr>`).join('')}</tbody></table></div>` : ''}
      <p class="muted">Dealer Desk prepares the figures. You or your accountant file them. Tax dates come from the rules as read on December 27, 2026, moved off weekends and holidays. Title dates are the plain count of days, so file before a weekend.</p>`);
    $$('tr[data-h]').forEach(b => b.onclick = () => { location.hash = '#/' + b.dataset.h; });
    return;
  }
  if (tab === 'setup') {
    const t = d.tax || {}, y = +now.slice(0, 4), own = S.role === 'owner', vit = d.vit || {};
    frame(`<div class="card"><h2>Inventory tax (VIT)</h2><p class="muted">Your county tax office or appraisal district gives you a new unit property tax factor each January. It's last year's combined property tax rate for your lot, divided by 100 and by 12.</p>
      <form class="form" id="tf">${[y - 1, y, y + 1].map(k => field('factor_' + k, `Factor for ${k}`, vit[k]?.factor || '', { type: 'number', attrs: 'placeholder="0.00194164"' })).join('')}
      ${field('account', 'Appraisal district account #', t.account)}${field('businessStart', 'First day in business', d.businessStart, { type: 'date' })}
      <div class="f wide sec">Your business</div>
      ${field('entity', 'Business type for taxes', t.entity || '', { options: { '': 'Pick one', sole: 'Sole owner', smllc: 'LLC with one owner', partnership: 'LLC or partnership with several owners', scorp: 'S corporation', ccorp: 'C corporation' } })}
      ${field('payroll', 'You have employees on payroll', t.payroll ? 'yes' : 'no', { options: { no: 'No', yes: 'Yes' } })}
      ${field('bhph', 'You finance cars in-house (BHPH)', t.bhph ? 'yes' : 'no', { options: { no: 'No', yes: 'Yes' } })}
      ${field('sfPeriod', 'You file seller-financed sales tax', t.sfPeriod || 'quarterly', { options: { quarterly: 'Every quarter', monthly: 'Every month (over $500 a month)' } })}${field('sfPermit', 'Seller-financed permit #', d.sfPermit)}
      ${field('salesPermit', 'Sales tax on parts and repairs', t.salesPermit || '', { options: { '': "I don't have this permit", quarterly: 'Filed every quarter', monthly: 'Filed every month' } })}</form>
      <div class="actions">${own ? '<button class="btn primary" id="ts">Save</button>' : '<span class="muted">Only the owner can change these.</span>'}</div></div>`);
    if (own) busy($('#ts'), async () => {
      const v = readForm($('#tf')), out = { ...vit };
      for (const k of [y - 1, y, y + 1]) { const f = +v['factor_' + k] || 0; if (f < 0 || f > 0.01) return toast(`The ${k} factor should look like 0.0019. If you have the combined rate per $100, divide it by 1200.`, 8000); if (f) out[k] = { factor: f }; else delete out[k]; }
      // The deals charge the same rate the report uses.
      await saveSettings({ ...(out[y] ? { invTaxRate: Math.round(out[y].factor * 1e8) / 1e6 } : {}), vit: out, businessStart: v.businessStart, sfPermit: v.sfPermit.trim(), tax: { entity: v.entity, payroll: v.payroll === 'yes', bhph: v.bhph === 'yes', sfPeriod: v.sfPeriod, salesPermit: v.salesPermit, account: v.account.trim() } });
    });
    return;
  }
  if (tab === 'expenses') {
    const y = period || now.slice(0, 4), list = L.live(m.expenses).filter(e => (e.date || '').startsWith(y)).sort((a, b) => b.date.localeCompare(a.date));
    frame(`<div class="card"><h2>Expenses in ${esc(y)}<span class="more"><a href="#/taxes/expenses/${+y - 1}">${+y - 1}</a> · <a href="#/taxes/expenses/${+y + 1}">${+y + 1}</a></span></h2><p class="muted">Rent, wages, ads, insurance and the like. Don't enter what a car cost or its repairs here; those go on the car.</p>
      <form class="form" id="ef" data-skipdirty>${field('date', 'Date', now, { type: 'date' })}${field('category', 'Category', 'rent', { options: Object.fromEntries(Object.entries(T.EXPENSES).map(([k, v]) => [k, v[0]])) })}${field('amount', 'Amount', '', { type: 'number' })}${field('vendor', 'Paid to')}${field('method', 'Paid by', 'check', { options: T.METHODS })}${field('note', 'Note')}</form>
      <div class="actions"><button class="btn primary" id="ea">Add expense</button></div></div>
      <div class="card"><h2>${plural(list.length, 'expense', 'expenses')}</h2>${list.length ? `<div class="tw"><table><thead><tr><th>Date</th><th>Category</th><th>Paid to</th><th>Note</th><th class="num">Amount</th><th></th></tr></thead><tbody>${list.map(e => `<tr><td>${esc(day(e.date))}</td><td>${esc((T.EXPENSES[e.category] || T.EXPENSES.other)[0])}</td><td>${esc(e.vendor)}</td><td>${esc(e.note)}</td><td class="num">${$m(e.amount)}</td><td><button class="btn small" data-xe="${esc(e.id)}">Remove</button></td></tr>`).join('')}<tr class="total"><td><b>Total</b></td><td></td><td></td><td></td><td class="num"><b>${$m(list.reduce((s, e) => s + e.amount * 100, 0) / 100)}</b></td><td></td></tr></tbody></table></div>` : '<p class="muted">None yet.</p>'}</div>`);
    busy($('#ea'), async () => {
      const v = readForm($('#ef')), amount = L.r2(+v.amount || 0);
      if (!(amount > 0) || !v.date) return toast('Enter the date and the amount');
      if (v.date > T.addDays(now, 31)) return toast('That date is far ahead. Check the year.');
      await add(ctx, 'expenses', { date: v.date, category: v.category, amount, vendor: v.vendor.trim(), method: v.method, note: v.note.trim() }, 'Expense added');
    });
    $$('[data-xe]').forEach(b => busy(b, async () => { if (!ask('Remove this expense?')) return; await ctx.store.remove('expenses', b.dataset.xe); toast('Expense removed'); }));
    return;
  }

  // One report: month (VIT or seller-financed), quarter or year.
  const kind = { vit: 'vit', vity: 'vity', sf: 'sf', quarter: 'results', year: 'results' }[tab] || 'vit';
  const good = kind === 'vit' ? /^\d{4}-\d{2}$/ : kind === 'vity' || tab === 'year' ? /^\d{4}$/ : kind === 'sf' ? /^\d{4}-(\d{2}|Q[1-4])$/ : /^\d{4}-Q[1-4]$/;
  if (!good.test(period)) period = kind === 'vit' ? lastM : tab === 'quarter' ? lastQ : lastY;
  const r = report(ctx, kind, period), g = T.range(period), sib = p => `#/taxes/${tab}/${p}`;
  const before = g.kind === 'month' ? T.prevMonth(period) : g.kind === 'quarter' ? T.quarterOf(T.addDays(g.from, -1)) : String(+period - 1), after = g.kind === 'month' ? T.nextMonth(period) : g.kind === 'quarter' ? T.quarterOf(T.addDays(g.to, 1)) : String(+period + 1);
  const snap = m.periods[r.id], changed = snap?.closed ? T.changesSince(snap, r.rep) : [], ended = kind === 'vity' ? +period <= +now.slice(0, 4) : g.to < now;
  const t = d.tax || {}, sfP = t.bhph && (g.kind === 'month') === (t.sfPeriod === 'monthly');
  const also = [tab === 'year' && [`Inventory declaration ${+period + 1}`, 'taxes/vity/' + (+period + 1)], ['vit', 'quarter'].includes(tab) && sfP && ['Seller-financed sales tax', 'taxes/sf/' + period]].filter(Boolean);
  const loading = (m.ready & 7) !== 7 && !m.trouble;
  frame(`<div class="card"><div class="txhead"><a class="btn small" href="${sib(before)}" aria-label="Earlier">‹</a><h2 style="margin:0">${esc(r.title)}</h2><a class="btn small" href="${sib(after)}" aria-label="Later">›</a><span style="flex:1"></span>
      <button class="btn" id="tcsv">Spreadsheet</button><button class="btn" id="tpr">Print</button>${/^vity?$/.test(kind) ? `<button class="btn" id="tform">Print ${esc(r.form)}</button>` : ''}</div>
      <p><b style="font-size:20px">${esc(r.headline)}</b><br><span class="muted">${esc(r.form)}${r.due ? '. Due ' + esc(day(r.due)) : ''}${ended ? '' : '. This period isn\'t over yet'}</span></p>
      ${also.map(([a, h]) => `<a class="btn small" href="#/${h}">${esc(a)}</a>`).join(' ')}
      ${loading ? '<p class="warn-text">Still loading payments and expenses.</p>' : ''}
      ${changed.length ? `<div class="warn-text" role="alert"><b>Changed since you closed it:</b><ul>${changed.slice(0, 20).map(x => `<li>${esc(x)}</li>`).join('')}</ul></div>` : ''}
      ${r.problems.length ? `<div class="warn-text"><b>Check before filing:</b><ul>${r.problems.map(x => `<li>${esc(x)}</li>`).join('')}</ul></div>` : ''}
      ${r.send ? `<p class="muted">${esc(r.send)}</p>` : ''}
      <div class="actions">${snap?.closed ? `<span class="muted">Closed ${esc(day(new Date(snap.at).toISOString().slice(0, 10)))} by ${esc(snap.by)} at ${$m(snap.total)}</span><button class="btn" id="topen">Reopen</button>` : `<button class="btn primary" id="tclose" ${ended && !loading && !m.trouble ? '' : 'disabled'}>Close period</button>`}</div></div>
    ${r.sections.map(([h, b]) => `<div class="card"><h2>${esc(h)}</h2>${b}</div>`).join('')}`);
  if ($('#tform')) $('#tform').onclick = () => { show(`${r.form}, ${r.title}`, taxForm(S.dealer, kind, r.rep)); logActivity('print tax form', r.title); };
  $('#tpr').onclick = () => { printReport(ctx, r); logActivity('print tax report', r.title); };
  $('#tcsv').onclick = () => saveCsv(ctx, r);
  busy($('#tclose'), async () => {
    if (r.problems.length && !ask(`There are ${plural(r.problems.length, 'thing', 'things')} to check first:\n\n${r.problems.slice(0, 6).join('\n')}\n\nClose it anyway?`)) return;
    const p = { ...T.snapshot(r.rep), closed: true, at: Date.now(), by: ctx.me(), title: r.title, updated: Date.now(), updated_by: ctx.me(), rev: F.serverTimestamp() };
    await settle(F.setDoc(dref('taxperiods', r.id), p), e => toast('The period couldn\'t be closed: ' + explain(e), 8000));
    logActivity('closed tax period', `${r.title}: ${p.total}`); toast('Closed. Later changes to these deals will show here.');
  }, 'close it');
  busy($('#topen'), async () => { await settle(F.setDoc(dref('taxperiods', r.id), { closed: false, updated: Date.now(), updated_by: ctx.me(), rev: F.serverTimestamp() }, { merge: true })); logActivity('reopened tax period', r.title); toast('Reopened'); }, 'reopen it');
}
async function add(ctx, col, data, msg) {
  const { state } = await ctx.store.save(col, null, { ...data, at: Date.now(), by: ctx.me() }, { isNew: true, quiet: true });
  ctx.toast(state === 'queued' ? 'Saved on this device; it will sync when you\'re back online.' : msg);
}

// ---------- money received on a deal ----------
export function moneyDialog(ctx, deal) {
  const { S, modal, field, readForm, toast, ask, busy, dcol, store } = ctx, mgr = ['owner', 'manager'].includes(S.role), own = deal.type === 'bhph', r = L.desk(deal);
  let list = [], stop = () => {};
  // What a cash or wholesale buyer still has to pay; a lender's deal and an in-house contract have their own balance.
  const owes = l => own || deal.type === 'finance' ? 0 : Math.max(0, L.r2((+deal.cash_down || 0) + Math.max(0, r.amountFinanced) - T.received(l)));
  const c = store.byId('customers', deal.customer_id) || {};
  modal(`<h2>Money received · Deal ${esc(deal.deal_no || '')}</h2><p class="muted">${esc(L.customerName(c))}. These feed the receipts, the in-house balance, the $10,000 cash check and the tax reports.</p><div id="mlist"><p class="muted">Loading…</p></div>
    <form class="form" id="mf">${field('date', 'Date', L.today(), { type: 'date' })}${field('kind', 'What it is for', own ? 'payment' : deal.type === 'finance' ? 'down' : 'full', { options: own ? { payment: 'Contract payment', down: 'Down payment', payoff: 'Contract payoff', other: 'Other', refund: 'Refund to the buyer' } : { part: 'Part payment', full: 'Payment in full', down: 'Down payment', other: 'Other', refund: 'Refund to the buyer' } })}
    ${field('amount', 'Amount', '', { type: 'number' })}${field('method', 'How they paid', 'cash', { options: T.METHODS })}${own ? field('late_fee', 'Late fee included', '', { type: 'number' }) : ''}${field('note', 'Note')}</form>
    <div class="actions">${mgr && own && deal.id && ['sold', 'in_transit'].includes(deal.stage) && !deal.note_sold ? `<button class="btn left" id="repo">${deal.repo_date ? 'Undo repossession' : 'Car repossessed'}</button>` : ''}<button class="btn" data-close>Close</button><button class="btn primary" id="madd">Add</button></div>`, (el, close) => {
    const $ = s => el.querySelector(s);
    const draw = () => {
      const live = L.live(list).filter(p => !p.void).sort((a, b) => (a.date || '').localeCompare(b.date || '') || (a.at || 0) - (b.at || 0)), led = own && T.ledger({ ...deal, amount_financed: r.amountFinanced, payment: r.payment, term: r.term }, list);
      const by = Object.fromEntries((led ? led.rows : []).map(x => [x.id, x])), voided = list.filter(p => p.void).length;
      $('#mlist').innerHTML = `${led?.repossessed ? `<p class="warn-text">The car was repossessed on ${esc(day(deal.repo_date))}. Interest stopped that day.</p>` : ''}${led?.over ? `<p class="warn-text">${$m(led.over)} was paid over the payoff. It belongs to the customer.</p>` : ''}${!own && deal.type !== 'finance' && r.amountFinanced + (+deal.cash_down || 0) > 0 ? `<div class="mstat"><div><span>Received</span><b>${$m(T.received(live))}</b></div><div class="${owes(live) > 0.004 ? 'bad' : ''}"><span>Still owed</span><b>${$m(owes(live))}</b></div></div>` : ''}${led ? `<div class="mstat"><div><span>Balance</span><b>${$m(led.balance)}</b></div><div><span>Payoff today</span><b>${$m(led.payoff)}</b></div><div class="${led.pastDue ? 'bad' : ''}"><span>Past due</span><b>${$m(led.pastDue)}${led.daysLate ? ` · ${plural(led.daysLate, 'day', 'days')}` : ''}</b></div></div>` : ''}
        ${live.length ? `<div class="tw"><table><thead><tr><th>Date</th><th>For</th><th>How</th>${own ? '<th class="num">Interest</th><th class="num">Principal</th>' : ''}<th class="num">Amount</th><th></th></tr></thead><tbody>${live.map(p => `<tr><td>${esc(day(p.date))}</td><td>${esc(T.PAY_KINDS[p.kind] || '')}${p.late_fee ? ` <span class="muted">(late fee ${$m(p.late_fee)})</span>` : ''}</td><td>${esc(T.METHODS[p.method] || '')}</td>${own ? `<td class="num">${by[p.id] ? $m(by[p.id].interest) : ''}</td><td class="num">${by[p.id] ? $m(by[p.id].principal) : ''}</td>` : ''}<td class="num"><b>${$m(T.signed(p))}</b></td><td style="white-space:nowrap"><button class="btn small" data-r="${esc(p.id)}">Receipt</button>${mgr ? ` <button class="btn small" data-v="${esc(p.id)}">Void</button>` : ''}</td></tr>`).join('')}
        <tr class="total"><td><b>Total</b></td><td></td><td></td>${own ? '<td></td><td></td>' : ''}<td class="num"><b>${$m(T.received(live))}</b></td><td></td></tr></tbody></table></div>` : '<p class="muted">Nothing received yet.</p>'}${voided ? `<p class="muted">${plural(voided, 'payment was', 'payments were')} voided. They stay on record.</p>` : ''}`;
      el.querySelectorAll('[data-r]').forEach(b => { b.onclick = () => {
        const p = live.find(q => q.id === b.dataset.r), x = context({ deal, vehicle: store.byId('vehicles', deal.vehicle_id) || {}, customer: c, cobuyer: store.byId('customers', deal.cobuyer_id), dealer: S.dealer });
        const left = owes(live.slice(0, live.indexOf(p) + 1)); show('Receipt', build('receipt', { ...x, pay: p, owes: left, balance: own ? by[p.id]?.balance : left }));
      }; });
      el.querySelectorAll('[data-v]').forEach(b => busy(b, async () => { const why = prompt('Why is this payment being voided?', ''); if (!why?.trim()) return toast('A reason is needed to void a payment'); await store.save('payments', b.dataset.v, { void: true, void_reason: why.trim(), void_by: ctx.me(), void_at: Date.now() }, { quiet: true }); toast('Payment voided'); }, 'void it'));
    };
    stop = F.onSnapshot(F.query(dcol('payments'), F.where('deal_id', '==', deal.id)), s => { if (!el.isConnected) return stop(); list = s.docs.map(x => ({ ...x.data(), id: x.id })); draw(); }, e => { $('#mlist').innerHTML = `<p class="warn-text">Couldn't load payments: ${esc(explain(e))}.</p>`; });
    S.unsub.push(() => stop());
    $('#repo')?.addEventListener('click', () => { close(); deal.repo_date ? undoRepo(ctx, deal) : repoDialog(ctx, deal, list); });
    busy($('#madd'), async () => {
      const v = readForm($('#mf')), amount = L.r2(+v.amount || 0), late = L.r2(+v.late_fee || 0);
      if (!(amount > 0) || !v.date) return toast('Enter the date and the amount');
      if (v.date > L.today()) return toast("The date can't be in the future");
      if (late < 0 || late > amount) return toast("The late fee can't be more than the amount");
      const led = own && T.ledger({ ...deal, amount_financed: r.amountFinanced, payment: r.payment, term: r.term }, list, v.date), warn = [];
      if (deal.date && v.date < deal.date && v.kind !== 'down') warn.push(`That date is before the sale (${day(deal.date)}).`);
      if (led && ['payment', 'payoff'].includes(v.kind) && amount - late > led.payoff + 0.01) warn.push(`That's ${$m(amount - late - led.payoff)} more than the payoff of ${$m(led.payoff)}. The extra belongs to the customer.`);
      if (led && late > 0 && led.daysLate <= 15) warn.push('Texas allows a late fee only when a payment is more than 15 days late.');
      if (led && late > L.r2(r.payment * 0.05) + 0.004) warn.push(`Texas limits a late fee to 5% of the payment, ${$m(Math.floor(r.payment * 5) / 100)} here.`);
      if (v.kind === 'payoff' && amount - late < led.payoff - 0.01) return toast(`The payoff that day is ${$m(led.payoff)}. For a smaller amount, choose Contract payment.`, 8000);
      if (v.kind === 'refund' && amount > T.received(list) + 0.005) return toast(`Only ${$m(T.received(list))} has been received on this deal.`);
      if (!own && v.kind !== 'refund' && amount + T.received(list) > r.totalCashPrice + 0.01) warn.push(`That brings the money received above the total price of ${$m(r.totalCashPrice)}.`);
      if (warn.length && !ask(warn.join('\n') + '\n\nAdd it anyway?')) return;
      if (list.some(p => !p.void && p.date === v.date && p.amount === amount) && !ask('The same amount is already recorded for that day. Add it again?')) return;
      // "Payment in full" is only written when it is.
      const left = owes(list), kind = v.kind === 'full' && amount < left - 0.004 ? 'part' : v.kind === 'part' && left > 0 && amount >= left - 0.004 && !T.received(list) ? 'full' : v.kind;
      await add(ctx, 'payments', { deal_id: deal.id, customer_id: deal.customer_id || '', date: v.date, amount, late_fee: late, method: v.method, kind, note: v.note.trim() }, 'Payment added');
      $('#mf').amount.value = ''; if ($('#mf').late_fee) $('#mf').late_fee.value = '';
      if (isNarrow()) { document.activeElement?.blur?.(); $('#mlist').scrollIntoView?.({ block: 'start' }); } // the new line is above the form
      const big = T.cashWatch(S.all, [...(S.money?.payments || []).filter(p => p.deal_id !== deal.id), ...list, { deal_id: deal.id, date: v.date, amount, method: v.method }]);
      if (big.some(x => x.date === v.date)) toast(`That's over $10,000 in cash from this buyer. IRS Form 8300 is due by ${day(big[0].due)}.`, 9000);
    });
  });
}

// ---------- repossession ----------
/** Closes the contract on the day the car came back and puts the car in stock as a new unit, so the first sale keeps its own cost and dates. */
function repoDialog(ctx, deal, payments) {
  const { S, modal, field, readForm, toast, ask, busy, store, nextStock, redraw } = ctx, car = store.byId('vehicles', deal.vehicle_id) || {}, r = L.desk(deal);
  modal(`<h2>Car repossessed · Deal ${esc(deal.deal_no || '')}</h2><p class="muted">${esc(L.vehicleName(car))}. The account closes on that day, no more sales tax comes due on it, and the car goes back into inventory.</p>
    <form class="form" id="rf">${field('date', 'Day you got the car back', L.today(), { type: 'date' })}${field('value', 'What the car is worth now (wholesale)', '', { type: 'number' })}${field('miles', 'Miles now', '', { type: 'number' })}${field('stock', 'New stock #', nextStock())}</form>
    <p class="muted">Before you sell it, Texas law has you mail the buyer and any co-buyer a notice of the sale, and return their belongings.</p>
    <div class="actions"><button class="btn" data-close>Cancel</button><button class="btn primary" id="rs">Record it</button></div>`, (el, close) => {
    busy(el.querySelector('#rs'), async () => {
      const v = readForm(el.querySelector('#rf')), value = L.r2(+v.value || 0), miles = +v.miles || 0;
      if (!v.date || v.date > L.today()) return toast("Enter the day the car came back. It can't be in the future.");
      if (deal.date && v.date < deal.date) return toast(`That's before the sale (${day(deal.date)}).`);
      if (value < 0 || miles < 0) return toast("Those numbers can't be negative");
      const led = T.ledger({ ...deal, amount_financed: r.amountFinanced, payment: r.payment, term: r.term }, payments, v.date), warn = [];
      const later = L.live(payments).filter(p => !p.void && p.date > v.date).map(p => p.date).sort().at(-1);
      if (later) return toast(`A payment is recorded on ${day(later)}, after that day. Check the date, or void that payment first.`, 8000);
      if (led.balance <= 0) return toast('This contract is already paid off.');
      if (!value) warn.push("There's no value for the car, so it goes into stock at $0 and the loss isn't counted.");
      if (miles && miles < (+car.miles || 0)) warn.push(`The miles are lower than when it was sold (${car.miles}).`);
      if (v.stock.trim() && S.data.vehicles.some(q => q.status !== 'sold' && String(q.stock).toLowerCase() === v.stock.trim().toLowerCase())) return toast(`Stock number ${v.stock.trim()} is already used.`);
      if (warn.length && !ask(warn.join('\n') + '\n\nRecord it anyway?')) return;
      const keep = Object.fromEntries(['vin', 'year', 'make', 'model', 'trim', 'body', 'engine', 'color', 'int_color', 'brand', 'warranty', 'key_code'].map(k => [k, car[k] ?? '']));
      await store.save('vehicles', null, { ...L.clean(L.VEHICLE_FIELDS, { ...keep, stock: v.stock.trim(), miles: miles || car.miles, cost: value, status: 'available', title: 'missing', source: 'repo', acquired: v.date, seller_name: L.customerName(store.byId('customers', deal.customer_id) || {}), notes: `Repossessed from deal ${deal.deal_no || ''}.` }), repo_deal: deal.id }, { isNew: true, quiet: true });
      await store.save('deals', deal.id, { repo_date: v.date, repo_value: value }, { quiet: true });
      ctx.logActivity('repossession', `deal ${deal.deal_no || ''}: ${L.vehicleName(car)}`);
      close(); toast('Recorded. The car is back in inventory.'); redraw();
    }, 'record it');
  });
}
async function undoRepo(ctx, deal) {
  const { S, store, toast, ask, redraw } = ctx, unit = S.data.vehicles.find(v => v.repo_deal === deal.id);
  if (unit && L.live(S.data.deals).some(d => d.vehicle_id === unit.id && d.stage !== 'cancelled')) return toast('The car that came back is already on another deal. Remove it from that deal first.', 8000);
  if (!ask('Undo the repossession? The account opens again and the car that came back leaves inventory.')) return;
  if (unit) await store.remove('vehicles', unit.id);
  await store.save('deals', deal.id, { repo_date: '', repo_value: 0 }, { quiet: true });
  toast('Undone. The account is open again.'); redraw();
}
