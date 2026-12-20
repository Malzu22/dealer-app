// Screenshots of Dealer Desk with a demo lot, for design review.
// Run: node tools/webtest/showcase.js <output folder>
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
const WEB = path.join(__dirname, '../../web');
const OUT = process.argv[2] || path.join(__dirname, 'showcase');
fs.mkdirSync(OUT, { recursive: true });
const TYPES = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json', '.svg': 'image/svg+xml', '.png': 'image/png', '.woff2': 'font/woff2' };

// A simple studio-style picture of a car in the given paint color (demo photos only).
function carPic(paint, bg1, bg2) {
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 400 300"><defs><linearGradient id="b" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="${bg1}"/><stop offset="1" stop-color="${bg2}"/></linearGradient><linearGradient id="p" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff" stop-opacity=".35"/><stop offset=".45" stop-color="#fff" stop-opacity="0"/></linearGradient></defs>
  <rect width="400" height="300" fill="url(#b)"/><rect y="205" width="400" height="95" fill="#000" opacity=".08"/>
  <ellipse cx="200" cy="222" rx="160" ry="14" fill="#000" opacity=".25"/>
  <path d="M48 200c0-22 8-34 30-40l42-10 38-34c10-8 22-12 36-12h70c16 0 28 6 38 16l30 30 30 6c22 4 32 16 32 34v10H48z" fill="${paint}"/>
  <path d="M48 200c0-22 8-34 30-40l42-10 38-34c10-8 22-12 36-12h70c16 0 28 6 38 16l30 30 30 6c22 4 32 16 32 34v10H48z" fill="url(#p)"/>
  <path d="M166 120c8-7 17-10 28-10h28v40h-86zM230 110h32c12 0 21 4 29 12l26 28h-87z" fill="#1d2630" opacity=".85"/>
  <circle cx="118" cy="208" r="27" fill="#16191d"/><circle cx="118" cy="208" r="14" fill="#9aa3ad"/>
  <circle cx="292" cy="208" r="27" fill="#16191d"/><circle cx="292" cy="208" r="14" fill="#9aa3ad"/>
  <rect x="330" y="168" width="20" height="7" rx="3" fill="#ffd877"/><rect x="52" y="170" width="14" height="6" rx="3" fill="#d9483b"/></svg>`;
  return 'data:image/svg+xml;base64,' + Buffer.from(svg).toString('base64');
}

function iso(daysAgo) { const d = new Date(Date.now() - daysAgo * 864e5); return d.toISOString().slice(0, 10); }
const month = iso(0).slice(0, 8);

function seed() {
  const m = {};
  const D = 'dealers/RUSH';
  m[D] = { name: 'Rush Motors', phone: '(210) 555-0144', street: '5515 San Pedro Ave', city: 'San Antonio', state: 'TX', zip: '78212', ownerUid: 'u-google', created: Date.now(),
    attentionDays: 60, docFee: 150, taxRate: 6.25, addons: { crm: true, website: true, assistants: true, lenders: true, credit: true }, slug: 'rush-motors', siteEnabled: true,
    tagline: 'Hand-picked Minis and everyday cars, priced to drive home today.', hours: 'Mon–Sat 10am–7pm', about: '' };
  m[D + '/members/u-google'] = { uid: 'u-google', email: 'owner@rush.test', name: 'Mohammed Al-Zubaidi', role: 'owner', dealerId: 'RUSH', dealerName: 'Rush Motors' };
  const cars = [
    ['v1', '1001', 2019, 'Mini', 'Cooper S', 'Hardtop', 'British Racing Green', 41210, 11000, 650, 15900, 12, 'available', 'in_hand', '#1f4d35', '#dfe6ec', '#b9c4ce'],
    ['v2', '1002', 2018, 'Mini', 'Countryman', 'ALL4', 'Island Blue', 58400, 12400, 900, 17450, 25, 'available', 'in_hand', '#2f5f8f', '#e5e2dc', '#c4beb4'],
    ['v3', '1003', 2017, 'Honda', 'Accord', 'EX-L', 'Lunar Silver', 86120, 9800, 400, 13995, 71, 'available', 'in_hand', '#9aa3ab', '#d8e3ea', '#aebfcc'],
    ['v4', '1004', 2016, 'Toyota', 'Camry', 'SE', 'Super White', 102300, 7600, 1200, 11450, 44, 'available', 'missing', '#e9ecef', '#c9d3db', '#97a6b4'],
    ['v5', '1005', 2015, 'Ford', 'F-150', 'XLT', 'Race Red', 128700, 14200, 1500, 19900, 8, 'pending', 'in_hand', '#a8262a', '#e2e6e9', '#bcc4cb'],
    ['v6', '1006', 2018, 'Nissan', 'Altima', '2.5 SV', 'Super Black', 74350, 8200, 300, 12495, 33, 'available', 'in_hand', '#23262b', '#e9e4dc', '#c6bcae'],
    ['v7', '1007', 2020, 'Mini', 'Cooper', 'Clubman', 'Chili Red', 36900, 16800, 500, 21900, 3, 'available', 'at_dmv', '#b3242c', '#dde7ee', '#b3c4d1'],
    ['v8', '0998', 2014, 'Chevrolet', 'Tahoe', 'LT', 'Black', 141000, 13900, 800, 18995, 40, 'sold', 'in_hand', '#16181b', '#e0e4e8', '#b7c0c8'],
    ['v9', '0997', 2017, 'Mini', 'Cooper', 'Hardtop', 'Melting Silver', 62000, 9400, 600, 13900, 52, 'sold', 'in_hand', '#b9bec4', '#e3e0db', '#c1bab0'],
    ['v10', '0996', 2016, 'Jeep', 'Wrangler', 'Sport', 'Firecracker Red', 97000, 17200, 1100, 22900, 30, 'sold', 'in_hand', '#b8282a', '#dfe5ea', '#b4c0ca'],
  ];
  for (const [id, stock, year, make, model, trim, color, miles, cost, recon, price, age, status, title, paint, b1, b2] of cars) {
    const pic = carPic(paint, b1, b2);
    m[`${D}/vehicles/${id}`] = { stock, year, make, model, trim, color, miles, cost, recon, price, acquired: iso(age), status, title, warranty: 'as_is',
      vin: '', photos: [{ id: id + 'p', thumb: pic }], sold_date: status === 'sold' ? iso(Math.min(age - 1, 9)) : '' };
    if (status !== 'sold') m[`sites/rush-motors/cars/${id}`] = { stock, year, make, model, trim, color, miles, price, status, warranty: 'as_is', photos: [pic], cover: pic, updated: Date.now() - age * 1000, body: '', engine: '' };
  }
  m['dealers/RUSH/vehicles/v1'].vin = 'WMWXP7C55K2A12345';
  m['sites/rush-motors'] = { dealerId: 'RUSH', enabled: true, name: 'Rush Motors', phone: '(210) 555-0144', street: '5515 San Pedro Ave', city: 'San Antonio', state: 'TX', zip: '78212',
    tagline: 'Hand-picked Minis and everyday cars, priced to drive home today.', hours: 'Mon–Sat 10am–7pm', about: '', prequalUrl: 'https://example.com/prequal' };
  const people = [['c1', 'Ana', 'Lopez', 'sold'], ['c2', 'Marcus', 'Reed', 'sold'], ['c3', 'Layla', 'Haddad', 'sold'], ['c4', 'Jorge', 'Salinas', 'active'], ['c5', 'Brittany', 'Cole', 'active'],
    ['c6', 'Omar', 'Khalil', 'lead'], ['c7', 'Sofia', 'Garza', 'lead'], ['c8', 'Derek', 'Nguyen', 'lead']];
  people.forEach(([id, first, last, status], i) => {
    m[`${D}/customers/${id}`] = { first, last, status, phone: `(210) 555-01${20 + i}`, source: i % 2 ? 'Website' : 'Walk-in', updated: Date.now() - i * 1e6,
      follow_up: ['c4', 'c6', 'c7'].includes(id) ? iso(['c4', 'c6', 'c7'].indexOf(id)) : '', follow_up_note: { c4: 'Bring proof of income for the F-150', c6: 'Asked about the Countryman', c7: 'Wants a red Mini under $20k' }[id] || '' };
  });
  const deals = [
    ['d1', '104', 'c1', 'v8', 'bhph', 'sold', iso(9), 18995, 2500, 24],
    ['d2', '105', 'c2', 'v9', 'cash', 'sold', iso(5), 13900, 0, 0],
    ['d3', '106', 'c3', 'v10', 'finance', 'sold', iso(2), 22900, 4000, 60],
    ['d4', '107', 'c4', 'v5', 'bhph', 'pending', iso(1), 19900, 3000, 30],
    ['d5', '103', 'c5', 'v6', 'finance', 'in_transit', iso(14), 12495, 1500, 48],
  ];
  for (const [id, deal_no, customer_id, vehicle_id, type, stage, date, price, cash_down, term] of deals) {
    m[`${D}/deals/${id}`] = { deal_no, customer_id, vehicle_id, type, stage, date: stage === 'sold' && date.slice(0, 8) !== month ? month + '02' : date, price, cash_down, term, apr: type === 'cash' ? 0 : 18.9,
      frequency: 'monthly', doc_fee: 150, tax_rate: 6.25, payment: type === 'cash' ? 0 : Math.round((price * 1.08 - cash_down) / term * 1.12 * 100) / 100 };
  }
  m[`${D}/approvals/a1`] = { collection: 'vehicles', docId: 'v3', changes: { price: 12995 }, before: { price: 13995 }, reason: '71 days on the lot', status: 'pending', created: Date.now() - 3600e3, assistant: 'Claude' };
  return m;
}

(async () => {
  const browser = await chromium.launch();
  const route = async ctx => ctx.route('**/*', r => {
    const u = new URL(r.request().url());
    if (u.hostname !== 'dealer.test') return r.abort();
    let p = u.pathname;
    if (p === '/__/firebase/init.json') return r.fulfill({ contentType: 'application/json', body: '{"projectId":"test"}' });
    if (p === '/vendor/firebase.js') return r.fulfill({ contentType: 'text/javascript', body: fs.readFileSync(path.join(__dirname, 'mockfirebase.js')) });
    let file = path.join(WEB, p);
    if (!fs.existsSync(file) || fs.statSync(file).isDirectory()) file = path.join(WEB, 'index.html');
    r.fulfill({ contentType: TYPES[path.extname(file)] || 'application/octet-stream', body: fs.readFileSync(file) });
  });
  const shoot = async (name, { width, height, url, setup, signedIn = true, full = false, mobile = false }) => {
    const ctx = await browser.newContext({ ignoreHTTPSErrors: true, viewport: { width, height }, deviceScaleFactor: 2, isMobile: mobile, hasTouch: mobile });
    await route(ctx);
    const page = await ctx.newPage();
    const errs = [];
    page.on('pageerror', e => errs.push(e.message));
    await page.goto('https://dealer.test/');
    await page.evaluate(([data, user]) => {
      localStorage.clear();
      localStorage.setItem('mockfs', JSON.stringify(data));
      if (user) localStorage.setItem('mockuser', JSON.stringify(user));
      localStorage.setItem('dd.dealer', 'RUSH');
    }, [seed(), signedIn ? { uid: 'u-google', email: 'owner@rush.test', displayName: 'Mohammed Al-Zubaidi' } : null]);
    await page.goto('https://dealer.test/' + (url || ''));
    await page.reload();
    await page.waitForTimeout(1000);
    if (setup) { await setup(page); await page.waitForTimeout(500); }
    await page.screenshot({ path: path.join(OUT, name + '.png'), fullPage: full });
    if (errs.length) console.log(name, 'ERRORS', errs);
    await ctx.close();
  };
  await shoot('1-sign-in', { width: 1440, height: 900, signedIn: false });
  await shoot('2-dashboard', { width: 1440, height: 900, url: '#/dashboard' });
  await shoot('3-inventory', { width: 1440, height: 900, url: '#/inventory' });
  await shoot('4-deal-desk', { width: 1440, height: 900, url: '#/deals', setup: async p => { await p.click('tr[data-d]', { timeout: 5000 }); } });
  await shoot('5-dealer-website', { width: 1440, height: 1000, url: 'site.html?s=rush-motors' });
  await shoot('6-phone-dashboard', { width: 390, height: 844, url: '#/dashboard', mobile: true, full: true });
  await shoot('7-phone-website', { width: 390, height: 844, url: 'site.html?s=rush-motors', mobile: true });
  await shoot('8-approvals', { width: 1440, height: 900, url: '#/approvals' });
  await browser.close();
  console.log('saved to', OUT);
})();
