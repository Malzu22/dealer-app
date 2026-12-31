// Prints the whole pack of each kind of deal, and the tax reports, to PDF in a real browser. Made-up people, cars and dealership.
// Run: node tools/webtest/papers.js  (PDFs and a few pictures go to tools/webtest/shots)
const { chromium } = require('playwright');
const fs = require('fs'), path = require('path');
const WEB = path.join(__dirname, '../../web'), SHOTS = path.join(__dirname, 'shots'), D = 'dealers/TEST';
fs.mkdirSync(SHOTS, { recursive: true });
const TYPES = { '.html': 'text/html', '.js': 'text/javascript', '.mjs': 'text/javascript', '.wasm': 'application/wasm', '.css': 'text/css', '.json': 'application/json', '.svg': 'image/svg+xml', '.png': 'image/png', '.woff2': 'font/woff2', '.ttf': 'font/ttf' };
const m = {}, now = Date.now(), put = (c, id, d) => { m[`${D}/${c}/${id}`] = { updated: now, ...d }; };
m[D] = { name: 'Example Test Motors LLC', street: '100 Sample Lot Rd', city: 'San Antonio', county: 'Bexar', state: 'TX', zip: '78299', phone: '(210) 555-0100', email: 'office@example.test', license: 'P000000', ownerUid: 'u-google', created: now,
  docFee: 150, taxRate: 6.25, invTaxRate: 0.194164, lateFee: 15, lateDays: 15, complaints: 'Sales manager, (210) 555-0100', addons: {}, vit: { 2026: { factor: 0.00194164 } }, tax: { bhph: true, sfPeriod: 'monthly', entity: 'smllc' }, sfPermit: '00000000000' };
m[`${D}/members/u-google`] = { uid: 'u-google', email: 'owner@rush.test', name: 'Test Owner', role: 'owner', dealerId: 'TEST', dealerName: 'Example Test Motors LLC' };
const car = (id, o) => put('vehicles', id, { stock: id.toUpperCase(), year: 2019, make: 'Honda', model: 'Civic', trim: 'LX', body: 'Sedan', engine: '2.0L 4-cyl Gasoline', color: 'Blue', miles: 61234, cost: 8000, recon: 500, price: 12500, title: 'in_hand', brand: '', warranty: 'as_is', status: 'sold', sold_date: '2026-12-10', acquired: '2026-10-01', ...o });
const who = (id, o) => put('customers', id, { ctype: 'individual', first: 'Casey', last: 'Sample', phone: '(210) 555-0101', email: 'casey@example.test', street: '200 Test St', city: 'San Antonio', county: 'Bexar', state: 'TX', zip: '78298', dob: '1990-01-01', id_type: 'dl', dl_number: '00000000', dl_state: 'TX', dl_expiry: '2029-01-01', status: 'sold', ...o });
const fees = { title_fee: 33, reg_fee: 78, plate_fee: 10, insp_fee: 7.5, emissions_fee: 18.5 }, deal = (id, no, o) => put('deals', id, { deal_no: no, date: '2026-12-10', stage: 'sold', salesperson: 'Sam Test', price: 12500, doc_fee: 150, tax_rate: 6.25, inv_tax_rate: 0.194164, ...fees, ...o });
car('t1', { vin: '19XFC2F59KE000001' }); car('t2', { vin: '19XFC2F59KE000002' }); car('t3', { vin: '19XFC2F59KE000003', year: 2021, price: 18900 }); car('t4', { vin: '19XFC2F59KE000004', year: 2016, price: 9900 }); car('t5', { vin: '19XFC2F59KE000005', price: 7000 }); car('t6', { vin: '19XFC2F59KE000006', brand: 'rebuilt', price: 9000 });
who('c1'); who('c2', { first: 'Jordan', last: 'Example' }); who('c3', { first: 'Riley', last: 'Cosample' }); who('c4', { ctype: 'business', company: 'Example Wholesale Autos Inc', first: 'Pat', last: 'Buyer' }); who('c5', { first: 'Alex', last: 'Oklatest', city: 'Tulsa', state: 'OK', county: 'Tulsa', zip: '74101', dl_state: 'OK' });
const trade = { trade_vin: '1HGCM82633A004352', trade_year: 2012, trade_make: 'Toyota', trade_model: 'Corolla', trade_miles: 132000, trade_desc: '2012 Toyota Corolla' };
deal('d1', '901', { type: 'cash', customer_id: 'c1', vehicle_id: 't1', cash_down: 13614.27 });
deal('d2', '902', { type: 'cash', customer_id: 'c2', vehicle_id: 't2', ...trade, trade_allowance: 3000 });
deal('d3', '903', { type: 'finance', lender: 'Example Credit Union', customer_id: 'c2', cobuyer_id: 'c3', vehicle_id: 't3', ...trade, trade_allowance: 3000, trade_payoff: 5200, cash_down: 1500, apr: 11.9, term: 60, frequency: 'monthly', gap: 595, service_contract: 1800, first_due: '2027-01-24' });
deal('d4', '904', { type: 'bhph', customer_id: 'c1', cobuyer_id: 'c3', vehicle_id: 't4', cash_down: 2000, apr: 17.9, term: 78, frequency: 'biweekly', first_due: '2026-12-24', ...trade, trade_allowance: 1000, tax_status: 'deferred', title_county: 'Bexar' });
deal('d5', '905', { type: 'wholesale', customer_id: 'c4', vehicle_id: 't5', price: 7000, doc_fee: 0, inv_tax_rate: 0, title_fee: 0, reg_fee: 0, plate_fee: 0, insp_fee: 0, emissions_fee: 0 });
deal('d6', '906', { type: 'cash', customer_id: 'c5', vehicle_id: 't6', price: 9000, tax_rate: 0, tax_status: 'out_of_state', reg_fee: 0, title_fee: 0, insp_fee: 0, emissions_fee: 0 });
put('payments', 'p1', { deal_id: 'd4', date: '2026-12-10', amount: 2000, kind: 'down', method: 'cash', at: 1, by: 'Test Owner' }); put('payments', 'p2', { deal_id: 'd4', date: '2026-12-24', amount: 200, kind: 'payment', method: 'card', at: 2, by: 'Test Owner' });
car('t7', { vin: '19XFC2F59KE000007', year: 2015, source: 'repo', repo_deal: 'd9', acquired: '2026-12-01', cost: 4000, price: 7900 });
deal('d7', '907', { type: 'cash', customer_id: 'c2', vehicle_id: 't7', price: 7900 }); put('payments', 'p3', { deal_id: 'd7', date: '2026-12-10', amount: 5000, kind: 'down', method: 'cash', at: 3, by: 'Test Owner' });
// Long names and addresses, to see that everything still fits in the one size.
car('t8', { vin: '19XFC2F59KE000008', year: 2020, make: 'Mercedes-Benz', model: 'Sprinter 2500 Crew', body: 'Extended Cargo Van', color: 'Blue', price: 21500, brand: 'salvage', seller_name: 'Taylor Seller' });
who('c8', { first: 'Maximiliano-Alejandro', middle: 'Christopher', last: 'Fernandez de la Santisima Trinidad', street: '98765 West Loop 1604 North Access Road, Apartment 1204', city: 'San Antonio Heights', email: 'maximiliano.fernandezdelasantisima@example-mail.test' });
deal('d8', '908', { type: 'bhph', customer_id: 'c8', cobuyer_id: 'c3', vehicle_id: 't8', price: 21500, cash_down: 2500, apr: 17.9, term: 78, frequency: 'biweekly', first_due: '2026-12-24', ...trade, trade_allowance: 1000, trade_payoff: 2500, trade_plate: 'TST0001', tax_status: 'deferred' });
// The two cash packs: a clean title, and a rebuilt one with everything that makes the papers longer.
car('t9', { vin: '19XFC2F59KE000009', brand: 'rebuilt' }); deal('d9', '909', { type: 'cash', customer_id: 'c1', vehicle_id: 't9', cash_down: 1000 });
car('t11', { vin: '19XFC2F59KE000011' }); deal('d11', '911', { type: 'cash', customer_id: 'c1', vehicle_id: 't11', cash_down: 1000 });
car('t10', { vin: '19XFC2F59KE000010', make: 'Mercedes-Benz', model: 'Sprinter 2500 Crew', body: 'Extended Cargo Van', brand: 'rebuilt' }); deal('d10', '910', { type: 'cash', customer_id: 'c8', cobuyer_id: 'c3', vehicle_id: 't10', price: 21500, cash_down: 2500, ...trade, trade_allowance: 1000, trade_payoff: 2500, service_contract: 900, other_fees: 25 });
put('expenses', 'e1', { date: '2026-12-01', category: 'rent', amount: 2500, vendor: 'Sample Landlord', method: 'check' }); put('expenses', 'e2', { date: '2026-12-05', category: 'advertising', amount: 320.55, vendor: 'Sample Ads', method: 'card' });

(async () => {
  const browser = await chromium.launch(), ctx = await browser.newContext({ viewport: { width: 1360, height: 950 } }), errors = [];
  await ctx.route('**/*', route => {
    const u = new URL(route.request().url()); if (u.hostname !== 'dealer.test') return route.abort();
    if (u.pathname === '/js/firebase-config.js') return route.fulfill({ contentType: 'text/javascript', body: 'export const FIREBASE_CONFIG = null;' });
    if (u.pathname === '/__/firebase/init.json') return route.fulfill({ contentType: 'application/json', body: '{"projectId":"test"}' });
    if (u.pathname === '/vendor/firebase.js') return route.fulfill({ contentType: 'text/javascript', body: fs.readFileSync(path.join(__dirname, 'mockfirebase.js')) });
    let f = path.join(WEB, u.pathname); if (!fs.existsSync(f) || fs.statSync(f).isDirectory()) f = path.join(WEB, 'index.html');
    route.fulfill({ contentType: TYPES[path.extname(f)] || 'application/octet-stream', body: fs.readFileSync(f) });
  });
  const page = await ctx.newPage(); page.on('pageerror', e => errors.push(e.message)); page.on('dialog', d => d.accept());
  await page.goto('https://dealer.test/'); await page.evaluate(s => { localStorage.clear(); localStorage.setItem('mockfs', s); }, JSON.stringify(m)); await page.reload();
  await page.click('text=Continue with Google'); await page.waitForSelector('.shell');
  const go = async h => { await page.evaluate(x => { location.hash = '#/' + x; }, h); await page.waitForTimeout(350); };
  const sizes = {}, count = {};
  // Every filled-in detail, on every form: one font, one size, not bold. Signs read from outside the car are the exception.
  const pdf = async n => { await page.waitForTimeout(400); await page.evaluate(() => document.fonts.ready);
    for (const [k, c] of await page.evaluate(() => { const o = {}; for (const e of document.querySelectorAll('.pf-view :is(.pf-v,.pf-tv,.pf-ov:not(.pf-x),.pf-title span,.pf-kv span:last-child,.pf-money span:last-child,.pf-table td)')) { if (!e.textContent.trim()) continue; const s = getComputedStyle(e), k = [s.fontFamily.split(',')[0], (parseFloat(s.fontSize) * 0.75).toFixed(1) + 'pt', s.fontWeight].join(' '); o[k] = (o[k] || 0) + 1; } return Object.entries(o); })) { sizes[k] = (sizes[k] || 0) + c; if (!/^"?Dealer Form"? 10\.0pt 400$/.test(k)) (count[n] ||= []).push(c + ' x ' + k); }
 // Pages made to be one sheet each: nothing past the bottom, and nothing under the footer or the initials.
 for (const t of await page.evaluate(() => [...document.querySelectorAll('.pf-snug,.pf-terms')].flatMap((f, i) => { const r = f.getBoundingClientRect(), end = f.querySelector('.pf-inits') || f.querySelector('.pf-foot'), last = [...f.children].filter(c => !c.matches('.pf-inits,.pf-foot')).at(-1), over = Math.round(last.getBoundingClientRect().bottom - end.getBoundingClientRect().top); return r.height > 1057 || over > 0 ? [`sheet ${i + 1} is ${Math.round(r.height)} high, ${over} over`] : [`ok ${-over} left`]; }))) { if (t.startsWith('ok')) console.log(n + ': ' + t); else errors.push(n + ' ' + t); }
 await page.evaluate(() => Promise.all([...document.querySelectorAll('.pf-view img')].map(i => i.decode().catch(() => {})))); await page.pdf({ path: path.join(SHOTS, n + '.pdf'), preferCSSPageSize: true, printBackground: true }); await page.click('#pf-close'); };
  for (const [no, name] of [['901', 'cash'], ['902', 'cash-trade'], ['903', 'finance-trade-cobuyer'], ['904', 'inhouse-trade'], ['905', 'wholesale'], ['906', 'rebuilt-out-of-state'], ['907', 'cash-repossessed-car'], ['909', 'cash-rebuilt'], ['911', 'cash-clean'], ['910', 'cash-rebuilt-long-names']]) {
    await go('deals'); await page.click(`tr:has(td.dno:text-is("#${no}"))`); await page.waitForTimeout(250);
    if (no === '904') { await page.screenshot({ path: path.join(SHOTS, '20-deal.png') }); await page.click('#money'); await page.waitForTimeout(300); await page.screenshot({ path: path.join(SHOTS, '21-money.png') }); await page.locator('.modal-back').last().locator('[data-close]').click(); }
    if (no === '911') {
      const shot = async n => { await page.locator('#papers').scrollIntoViewIfNeeded(); await page.waitForTimeout(200); await page.screenshot({ path: path.join(SHOTS, n + '.png') }); };
      await shot('23-cash-deal');
      // The dealership's own PDFs (made-up example pages), read and drawn by PDF.js for real.
      const add = async (spot, f) => { await page.click(`[data-oa="${spot}"]`); await page.setInputFiles('#ownpdf', path.join(__dirname, 'pdf', f)); await page.waitForSelector(`#papers [data-oo="${spot.split(' ')[0]}"]`); };
      await add('own_bos', 'example-bill.pdf'); await shot('23b-cash-deal-one-added'); await add('own_odo', 'example-odometer.pdf'); await add('own_mvpa', 'example-purchase.pdf'); await shot('23c-cash-deal-all-added');
    }
    await page.click('#forms'); await page.waitForTimeout(250);
    if (no === '911') {
      await page.screenshot({ path: path.join(SHOTS, '24-cash-print.png') }); await page.click('#mkpack'); await page.fill('#pkf [name=name]', 'My cash deal');
      for (const [q, k] of [['130-U', 'tx_130u'], ['cash deal', 'cash_bos'], ['cash deal', 'purchase_agreement'], ['we owe', 'we_owe']]) { await page.fill('#pkq', q); await page.check(`[data-pf="${k}"]`); }
      await page.fill('#pkq', 'title'); await page.waitForTimeout(150); await page.screenshot({ path: path.join(SHOTS, '25-make-pack.png') });
      await page.click('#pksave'); await page.waitForTimeout(400); await page.screenshot({ path: path.join(SHOTS, '26-my-pack.png') }); await page.check('[data-pk="cash_clean"]');
    }
    if (no === '904') { await page.click('[data-t=check]'); await page.waitForTimeout(200); await page.screenshot({ path: path.join(SHOTS, '22-check.png') }); await page.click('[data-t=packs]'); }
    await page.click('#go'); await page.waitForSelector('.pf-view');
    if (no === '911') { const got = await page.evaluate(async () => { const l = [...document.querySelectorAll('.pf-own img')]; await Promise.all(l.map(i => i.decode())); return l.map(i => { const c = document.createElement('canvas'); c.width = c.height = 60; const g = c.getContext('2d'); g.drawImage(i, 0, 0, 60, 60); return i.naturalWidth > 1600 && g.getImageData(0, 0, 60, 60).data.some((v, n) => n % 4 !== 3 && v < 160); }); }); if (got.length !== 5 || got.includes(false)) errors.push('the added PDFs did not draw: ' + got); }
    await pdf('papers-' + name); await page.locator('.modal-back [data-close]').last().click().catch(() => {}); await page.waitForTimeout(150);
  }
  // Every official form, one after the other, from the deal with the long names.
  await go('deals'); await page.click('tr:has(td.dno:text-is("#908"))'); await page.waitForTimeout(250); await page.click('#forms'); await page.click('[data-t=lib]');
  const all = await page.evaluate(() => { const top = () => [...document.querySelectorAll('.modal-back')].at(-1), keys = [...top().querySelectorAll('[data-lk]:not([disabled])')].map(i => i.dataset.lk).filter(k => !['window_sticker', 'hang_tag', 'brand_sign'].includes(k)); for (const k of keys) { const i = top().querySelector(`[data-lk="${k}"]`); if (!i.checked) i.click(); } return keys; });
  console.log(all.length + ' forms from deal 908'); await page.click('#go'); await pdf('papers-every-form-long-names'); await page.locator('.modal-back [data-close]').last().click().catch(() => {});
  for (const [h, n] of [['taxes/vit/2026-12', 'tax-month-50-246'], ['taxes/sf/2026-12', 'tax-month-14-117'], ['taxes/quarter/2026-Q4', 'tax-quarter'], ['taxes/year/2026', 'tax-year'], ['taxes/vity/2027', 'tax-declaration-50-244']]) {
    await go(h); await page.screenshot({ path: path.join(SHOTS, '3-' + n + '.png') }); await page.click('#tpr'); await pdf(n);
    if (await page.locator('#tform').count()) { await page.click('#tform'); await pdf(n + '-official'); }
  }
  await go('taxes'); await page.screenshot({ path: path.join(SHOTS, '30-taxes.png') }); await go('dashboard'); await page.screenshot({ path: path.join(SHOTS, '31-dashboard.png') });
  await page.setViewportSize({ width: 390, height: 844 }); await go('taxes/vit/2026-12'); await page.screenshot({ path: path.join(SHOTS, '32-taxes-phone.png') });
  // The deal, its packs and the pack maker on a phone.
  await page.setViewportSize({ width: 390, height: 1500 }); await go('deals'); await page.click('text="#911"'); await page.waitForTimeout(300); await page.screenshot({ path: path.join(SHOTS, '33-deal-phone.png') });
  await page.click('#forms'); await page.waitForTimeout(250); await page.screenshot({ path: path.join(SHOTS, '34-packs-phone.png') }); await page.click('#mkpack'); await page.fill('#pkq', 'odometer'); await page.check('[data-pf="odometer"]'); await page.screenshot({ path: path.join(SHOTS, '35-make-pack-phone.png') });
  await browser.close(); console.log('Filled-in details: ' + JSON.stringify(sizes)); if (Object.keys(count).length) console.log('Not the one size: ' + JSON.stringify(count));
  if (Object.keys(sizes).some(k => !/Dealer Form/.test(k) || !/ 400$/.test(k))) errors.push('a detail printed in another font or in bold');
  console.log(errors.length ? 'PAGE ERRORS: ' + errors.join(' | ') : 'Papers printed with no page errors'); process.exit(errors.length ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
