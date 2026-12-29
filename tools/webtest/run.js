// Click-through test of the Dealer Desk website with an in-memory Firebase stand-in.
// Run: node tools/webtest/run.js  (screenshots go to tools/webtest/shots)
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
const WEB = path.join(__dirname, '../../web');
const SHOTS = path.join(__dirname, 'shots');
fs.mkdirSync(SHOTS, { recursive: true });
const TYPES = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json', '.svg': 'image/svg+xml', '.png': 'image/png', '.woff2': 'font/woff2', '.ttf': 'font/ttf' };
const fails = [];
const check = (ok, msg) => { console.log((ok ? 'PASS ' : 'FAIL ') + msg); if (!ok) fails.push(msg); };

(async () => {
  const browser = await chromium.launch();
  const ctx = await browser.newContext({ ignoreHTTPSErrors: true, viewport: { width: 1360, height: 900 } });
  await ctx.route('**/*', route => {
    const u = new URL(route.request().url());
    if (u.hostname === 'vpic.nhtsa.dot.gov') return route.fulfill({ contentType: 'application/json',
      body: JSON.stringify({ Results: [{ ModelYear: '2019', Make: 'MINI', Model: 'Cooper S', Trim: 'Hardtop', BodyClass: 'Hatchback', DisplacementL: '2.0', EngineCylinders: '4', FuelTypePrimary: 'Gasoline', ErrorCode: '0' }] }) });
    if (u.hostname !== 'dealer.test') return route.abort();
    let p = u.pathname;
    if (p === '/__/firebase/init.json') return route.fulfill({ contentType: 'application/json', body: '{"projectId":"test"}' });
    if (p === '/js/firebase-config.js') return route.fulfill({ contentType: 'text/javascript', body: 'export const FIREBASE_CONFIG = null;' }); // never the live project
    if (p === '/vendor/firebase.js') return route.fulfill({ contentType: 'text/javascript', body: fs.readFileSync(path.join(__dirname, 'mockfirebase.js')) });
    if (p.startsWith('/s/')) p = '/site.html';
    let file = path.join(WEB, p);
    if (!fs.existsSync(file) || fs.statSync(file).isDirectory()) file = path.join(WEB, 'index.html');
    route.fulfill({ contentType: TYPES[path.extname(file)] || 'application/octet-stream', body: fs.readFileSync(file) });
  });
  const page = await ctx.newPage();
  const errors = [];
  page.on('pageerror', e => errors.push(e.message));
  const dialogs = [];
  page.on('dialog', d => { dialogs.push(d.message()); return d.accept(); });
  const shot = n => page.screenshot({ path: path.join(SHOTS, n + '.png') });
  const wait = (ms = 250) => page.waitForTimeout(ms);

  await page.goto('https://dealer.test/');
  await page.evaluate(() => localStorage.clear());
  await page.reload(); await wait();
  check(await page.isVisible('text=Continue with Google'), 'sign-in page shows');
  await shot('01-signin');
  await page.click('text=Continue with Google'); await wait();
  check(await page.isVisible('text=Create dealership'), 'new user is asked to set up a dealership');
  await page.fill('[name=name]', 'Rush Motors'); await page.fill('[name=phone]', '210-555-0100'); await page.fill('[name=city]', 'San Antonio');
  await page.click('#make'); await wait(500);
  check(await page.isVisible('h1:has-text("Rush Motors")'), 'dashboard opens for the new dealership');
  await shot('02-dashboard-empty');

  // add a car with VIN decode
  await page.click('#nv'); await wait();
  await page.fill('[name=vin]', 'WMWXP7C55K2A12345');
  await page.click('#decode'); await wait(400);
  check(await page.inputValue('[name=make]') === 'Mini' && await page.inputValue('[name=model]') === 'Cooper S', 'VIN decode fills year/make/model');
  await page.fill('[name=miles]', '41000'); await page.fill('[name=cost]', '11000'); await page.fill('[name=recon]', '600'); await page.fill('[name=price]', '15900');
  await page.fill('[name=color]', 'British Racing Green');
  await page.setInputFiles('#pf', { name: 'mini.png', mimeType: 'image/png', buffer: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAACgAAAAeCAIAAADRv8uKAAAAK0lEQVR4nO3NMQ0AAAgDsAlDCUqQjww4mvRvavpExGKxWCwWi8VisVj8N16kwPHdvCng0wAAAABJRU5ErkJggg==', 'base64') });
  await wait(700);
  check(await page.locator('.ph img').count() === 1, 'car photo uploads');
  check(await page.evaluate(() => Object.keys(JSON.parse(localStorage.getItem('mockfs'))).some(k => /\/photos\//.test(k))), 'car photo is saved in the database');
  await page.click('#dbx'); await wait(200);
  check(await page.isVisible('text=Dropbox isn\'t set up yet'), 'Dropbox button explains setup until its key is added');
  await shot('03-car-form');
  await page.click('#save'); await wait(500);
  // a second car with a missing title
  await page.click('a[href="#/inventory"]'); await wait();
  await page.click('#add'); await wait();
  await page.fill('[name=year]', '2016'); await page.fill('[name=make]', 'Honda'); await page.fill('[name=model]', 'Civic'); await page.fill('[name=price]', '8900');
  await page.selectOption('[name=title]', 'missing');
  await page.click('#save'); await wait(500);
  check(await page.locator('tbody tr').count() === 2, 'inventory lists both cars');
  check(await page.isVisible('text=title missing'), 'missing title is flagged');
  await shot('04-inventory');

  // customer
  await page.click('a[href="#/customers"]'); await wait();
  await page.click('#add'); await wait();
  await page.fill('[name=first]', 'Ana'); await page.fill('[name=last]', 'Lopez'); await page.fill('[name=phone]', '210-555-0101');
  await page.fill('[name=follow_up]', '2026-01-01'); await page.fill('[name=follow_up_note]', 'Call about the Mini');
  await page.click('#save'); await wait(500);
  check(await page.isVisible('td:has-text("Ana Lopez")'), 'customer saved');
  await page.click('td:has-text("Ana Lopez")'); await wait(300);
  await page.fill('#nt', 'Wants payments under $450'); await page.click('#addnote'); await wait(400);
  check(await page.isVisible('li:has-text("Wants payments under $450")'), 'CRM note saved');
  await page.click('[data-close]'); await wait();

  // deal
  await page.click('a[href="#/deals"]'); await wait();
  await page.click('#add'); await wait();
  const ana = await page.$eval('[name=customer_id] option:nth-child(2)', o => o.value);
  await page.selectOption('[name=customer_id]', ana);
  const mini = await page.$$eval('[name=vehicle_id] option', os => os.find(o => o.textContent.includes('Mini')).value);
  await page.selectOption('[name=vehicle_id]', mini); await wait();
  check(await page.inputValue('[name=price]') === '15900', 'picking the car fills the price');
  check((await page.textContent('#feesum')).trim() === '$128.50', 'new deal starts with the Texas title and registration fees');
  await page.selectOption('[name=type]', 'bhph'); await wait();
  await page.fill('[name=cash_down]', '3000'); await page.fill('[name=apr]', '18'); await page.fill('[name=term]', '30'); await wait();
  const pay = await page.textContent('#sum .big');
  check(/\$\d{3}\.\d\d/.test(pay), 'deal desk shows a payment: ' + pay.trim());
  await shot('05-deal-desk');
  await page.click('#save'); await wait(600);
  check(await page.isVisible('text=Pending'), 'deal saved as pending');
  await page.click('a[href="#/inventory"]'); await wait();
  check(await page.isVisible('.pill.pending'), 'car is held as pending by the deal');

  // the saved deal keeps its details, and unsaved typing asks before closing
  await page.click('a[href="#/deals"]'); await wait();
  await page.click('tr[data-d]'); await wait();
  check(await page.inputValue('[name=title_fee]') === '33' && await page.inputValue('[name=salesperson]') !== '', 'reopened deal still has its fee lines and salesperson');
  await page.fill('#df [name=notes]', 'not saved yet'); await page.keyboard.press('Escape'); await wait();
  check(dialogs.some(m => m.includes('aren\'t saved')), 'Escape asks before losing typing');

  // print screen: packs and the forms library, with the official forms filled in
  await page.click('a[href="#/deals"]'); await wait();
  await page.click('tr[data-d]'); await wait();
  await page.click('#forms'); await wait(400);
  check(await page.isVisible('.prow:has-text("BHPH deal pack") >> text=Fits this deal'), 'print screen picks the pack that fits the deal');
  await shot('05b-print-packs');
  await page.click('#go'); await wait(900);
  check(await page.locator('.pf-off img').count() >= 3, 'pack prints the official forms (130-U, POA, Buyers Guide)');
  check(await page.locator('.pf-ov:has-text("WMWXP7C55K2A12345")').count() >= 3, 'official forms are filled in with the VIN');
  check(await page.evaluate(() => [...document.querySelectorAll('.pf-off img')].every(i => i.complete && i.naturalWidth > 1000)), 'form page pictures load');
  await page.locator('.pf-off').first().scrollIntoViewIfNeeded(); await wait(300);
  await shot('05c-filled-130u');
  await page.click('#pf-close'); await wait();
  await page.click('#forms'); await wait(300);
  await page.click('#ptabs [data-t="lib"]'); await wait();
  await page.check('[data-lk="tx_130u"]'); await wait(150); await page.check('[data-lk="bill_of_sale"]'); await wait(150);
  check(await page.locator('.lrow em').count() === 2, 'picked forms are numbered in print order');
  check(await page.isDisabled('[data-lk="tx_poa_co"]'), 'co-buyer power of attorney waits for a co-buyer');
  await shot('05d-library');
  await page.click('#go'); await wait(700);
  check(await page.locator('.pf-form').count() === 3, 'library prints a checklist and the two picked forms');
  await page.click('#pf-close'); await wait();
  await page.locator('.modal [data-close]').last().click(); await wait();

  // an assistant's request waiting for approval
  await page.evaluate(() => {
    const m = JSON.parse(localStorage.getItem('mockfs'));
    const dealer = Object.keys(m).find(k => /^dealers\/[^/]+$/.test(k));
    const car = Object.keys(m).find(k => k.startsWith(dealer + '/vehicles/') && m[k].make === 'Honda');
    m[dealer + '/approvals/a1'] = { collection: 'vehicles', docId: car.split('/').pop(), changes: { price: 8400 }, before: { price: 8900 }, reason: 'Been on the lot a while', status: 'pending', created: Date.now(), assistant: 'Claude' };
    localStorage.setItem('mockfs', JSON.stringify(m));
  });
  await page.click('a[href="#/dashboard"]'); await page.reload(); await wait(600);
  check(await page.isVisible('.nav .badge'), 'approvals badge shows in the menu');
  await shot('06-dashboard');
  await page.click('a[href="#/approvals"]'); await wait();
  check(await page.isVisible('text=Been on the lot a while'), 'approval request is shown with its reason');
  await shot('07-approvals');
  await page.click('[data-ok]'); await wait(600);
  await page.click('a[href="#/inventory"]'); await wait();
  check(await page.isVisible('td:has-text("$8,400")'), 'approved price change applied');

  // add-ons
  await page.click('a[href="#/settings"]'); await wait();
  await page.check('[name=website]'); await wait(300);
  await page.check('[name=lenders]'); await wait(400);
  check(await page.isVisible('a[href="#/website"]') && await page.isVisible('a[href="#/lenders"]'), 'turning on add-ons adds them to the menu');
  await shot('08-settings');
  check(await page.isVisible('#packs .prow:has-text("Cash deal, clean title")'), 'starting print packs listed in Settings');
  await page.click('#newpack'); await wait();
  await page.fill('#pkf [name=name]', 'Quick pack'); await page.fill('#pkq', '130-U'); await page.check('[data-pf="tx_130u"]'); await page.fill('#pkq', 'bill of sale'); await page.check('[data-pf="bill_of_sale"]'); await shot('08b-make-pack');
  await page.click('#pksave'); await wait(500);
  check(await page.isVisible('#packs .prow:has-text("Quick pack")'), 'a new print pack saves');
  await page.click('a[href="#/forms"]'); await wait();
  await page.click('[data-bp]'); await wait(700);
  check(await page.locator('.pf-off').count() >= 1, 'blank pack prints from the Forms page');
  await page.click('#pf-close'); await wait();
  await page.click('a[href="#/website"]'); await wait();
  await page.click('#pub'); await wait(800);
  check(await page.isVisible('text=Live'), 'website published');
  await shot('09-website-settings');

  // lenders
  await page.click('a[href="#/lenders"]'); await wait();
  await page.fill('[name=routeone_id]', 'R1-55555'); await page.click('#save'); await wait(300);
  await page.click('tr[data-d]'); await wait();
  check(await page.isVisible('text=Credit application'), 'credit application builds from the deal');
  await shot('10-credit-app');
  await page.click('[data-close]'); await wait();

  // credit add-on
  await page.click('a[href="#/settings"]'); await wait();
  await page.check('[name=credit]'); await wait(400);
  await page.click('a[href="#/credit"]'); await wait();
  await page.fill('[name=prequalUrl]', 'https://quickqualify.example/rush'); await page.check('[name=onSite]');
  await page.click('#save'); await wait(400);
  await page.click('[data-pq]'); await wait();
  check(await page.isVisible('text=quickqualify.example/rush') && await page.isVisible('#sms'), 'pre-qual link ready to text to a customer');
  await shot('10b-credit');
  await page.click('[data-close]'); await wait();

  // assistants
  await page.click('a[href="#/assistants"]'); await wait();
  await page.click('#add'); await wait();
  await page.click('#make'); await wait(500);
  const url = await page.textContent('#u');
  check(/\/mcp\/dd_[0-9a-f]{48}$/.test(url.trim()), 'assistant connector address made');
  await shot('11-assistant');
  await page.click('[data-close]'); await wait(400);
  check(await page.isVisible('td:has-text("Claude")'), 'assistant listed');

  // public site and a lead
  const site = await ctx.newPage();
  site.on('pageerror', e => errors.push('site: ' + e.message));
  await site.goto('https://dealer.test/site.html?s=rush-motors'); await site.waitForTimeout(600);
  check(await site.isVisible('h1:has-text("Rush Motors")'), 'public site loads');
  check(await site.locator('.car').count() === 2, 'public site lists the 2 priced cars');
  check(!(await site.content()).includes('11000'), 'cost is not on the public site');
  check(await site.locator('.car:has-text("Mini") .pics img[src^="data:image/jpeg"]').count() === 1, 'car photo shows on the public site');
  check(await site.isVisible('a.prequal'), 'Get pre-qualified button on the site');
  await site.screenshot({ path: path.join(SHOTS, '12-public-site.png') });
  await site.click('.car:has-text("Mini") button'); await site.waitForTimeout(200);
  await site.fill('#n', 'Jose Garcia'); await site.fill('#p', '210-555-0177'); await site.fill('#m', 'Is it still available?');
  await site.click('#send'); await site.waitForTimeout(400);
  check(await site.isVisible('text=We\'ll be in touch'), 'lead form sends');
  await page.click('a[href="#/customers"]'); await page.reload(); await wait(800);
  await page.click('[data-t="web"]'); await wait();
  check(await page.isVisible('td:has-text("Jose Garcia")'), 'website lead shows in the CRM');
  await page.click('[data-lead]'); await wait(600);
  await page.click('[data-t="list"]'); await wait();
  check(await page.isVisible('td:has-text("Jose Garcia")'), 'lead turned into a customer');
  await shot('13-crm');

  // team invite
  await page.click('a[href="#/team"]'); await wait();
  await page.click('#inv'); await wait();
  await page.fill('[name=email]', 'sales@rush.test'); await page.click('#send'); await wait(500);
  check(await page.isVisible('td:has-text("sales@rush.test")'), 'invite listed');

  // backup, delete and bring back
  await page.click('a[href="#/settings"]'); await wait();
  const [dl] = await Promise.all([page.waitForEvent('download'), page.click('#bk')]);
  check(/backup-\d{4}-\d\d-\d\d\.zip$/.test(dl.suggestedFilename()), 'backup file downloads'); await wait(400);
  await page.locator('#backupcard').scrollIntoViewIfNeeded(); await shot('15-settings-data');
  await page.click('a[href="#/inventory"]'); await wait();
  await page.click('tr:has-text("Honda")'); await wait(); await page.click('#del'); await wait(500);
  check(!(await page.isVisible('td:has-text("Honda")')), 'deleted car leaves the inventory');
  await page.click('a[href="#/settings"]'); await wait();
  check(await page.isVisible('#deletedcard:has-text("Honda")'), 'and shows in Recently deleted'); await page.locator('#deletedcard').scrollIntoViewIfNeeded(); await shot('16-recently-deleted');
  await page.click('[data-back]'); await wait(500);
  await page.click('a[href="#/inventory"]'); await wait();
  check(await page.isVisible('td:has-text("Honda")'), 'bringing it back works');

  // phone mobile layout
  await page.setViewportSize({ width: 390, height: 844 });
  await page.click('a[href="#/dashboard"]', { force: true }).catch(() => {});
  await page.evaluate(() => location.hash = '#/dashboard'); await wait(400);
  await shot('14-phone');

  check(errors.length === 0, 'no page errors' + (errors.length ? ': ' + errors.join(' | ') : ''));
  await browser.close();
  console.log(fails.length ? `\n${fails.length} FAILED` : '\nALL PASSED');
  process.exit(fails.length ? 1 : 0);
})();
