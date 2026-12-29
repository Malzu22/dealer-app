// The whole job as a person does it: type the dealership, the people, the cars and the deals on the app's own screens,
// save, load the page again, open each deal again, print each form, and compare what printed with what was typed.
// Nothing is put into the database by the test. typed.mjs runs it without a browser, typed-browser.js in a real one.
// Made-up people, cars and dealership.
import { readFileSync } from 'node:fs';

const money = n => '$' + Number(n).toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const plain = n => money(n).slice(1);
const nice = iso => new Date(iso + 'T12:00:00Z').toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric', timeZone: 'UTC' });
const us = iso => `${iso.slice(5, 7)}/${iso.slice(8)}/${iso.slice(0, 4)}`;
const num = n => Number(n).toLocaleString('en-US');

export const DEALER = { name: 'Typed Test Motors LLC', phone: '(210) 555-0100', street: '100 Sample Lot Rd', city: 'San Antonio', county: 'Bexar', state: 'TX', zip: '78299', email: 'office@example.test', license: 'P000000', complaints: 'Pat Manager, (210) 555-0109' };
const person = (i, first, middle, last, o = {}) => ({ ctype: 'individual', first, middle, last, phone: `(210) 555-01${i}1`, home_phone: `(210) 555-01${i}2`, work_phone: `(210) 555-01${i}3`, email: `${first.toLowerCase()}@example.test`, dob: `198${i}-03-1${i}`,
  street: `${i}00 Typed St`, city: 'San Antonio', county: 'Bexar', state: 'TX', zip: `7829${i}`, id_type: 'dl', dl_number: `0000000${i}`, dl_state: 'TX', dl_issued: '2024-02-03', dl_expiry: '2032-02-03',
  res_type: i % 2 ? 'rent' : 'own', res_time: `${i} years 2 months`, res_payment: String(1100 + i), landlord: `Landlord ${i}, (210) 555-02${i}1`, prev_address: `${i} Old Rd, Austin, TX 7870${i}`, prev_res_time: `${i} years before`,
  employer: `Employer ${i} Inc`, job_title: `Position ${i}`, job_time: `${i} years at work`, employer_address: `${i} Work Way, San Antonio, TX`, employer_phone: `(210) 555-03${i}1`, income: String(4200 + i), pay_period: i % 2 ? 'biweekly' : 'monthly', next_payday: `2027-01-0${i}`,
  prev_employer: `Old Employer ${i}`, prev_job_time: `${i} years there`, other_income: `Side work ${i}`, other_income_amount: String(300 + i),
  ...Object.fromEntries([1, 2, 3, 4].flatMap(r => [[`ref${r}_name`, `Ref ${i}${r} Person`], [`ref${r}_phone`, `(210) 555-04${i}${r}`], [`ref${r}_rel`, `Friend ${i}${r}, Waco`]])), notes: `Typed note ${i}`, ...o });
export const PEOPLE = {
  buyer: person(1, 'Casey', 'Lee', 'Sample'), cobuyer: person(2, 'Riley', 'Ann', 'Cosample'), cash: person(3, 'Jordan', 'Ray', 'Example', { id_type: 'passport', dl_number: 'X0000003', dl_state: 'Mexico' }),
  business: { ctype: 'business', company: 'Sample Fleet LLC', first: 'Drew', last: 'Owner', phone: '(210) 555-0141', email: 'fleet@example.test', street: '400 Fleet St', city: 'Waco', county: 'McLennan', state: 'TX', zip: '76701', ein: '00-0000004' },
};
const car = (i, o) => ({ vin: `19XFC2F59KE00000${i}`, stock: `T${i}00`, year: '2019', make: `Make${i}`, model: `Model${i}`, trim: `Trim${i}`, body: `Sedan${i}`, engine: '2.0L', color: `Blue${i}`, int_color: `Black${i}`, miles: String(61230 + i), price: String(12500 + i), cost: '8000', recon: '500', acquired: '2026-11-01', seller_name: `Seller ${i}`, seller_phone: `(210) 555-05${i}1`, seller_address: `${i} Seller Ln, Waco, TX`, pay_method: `Check 10${i}`, warranty: 'as_is', ...o });
export const CARS = { a: car(1), b: car(2, { brand: 'rebuilt', warranty: 'implied' }), c: car(3) };
const fees = { title_fee: '33', reg_fee: '78', plate_fee: '10', insp_fee: '7.5', emissions_fee: '18.5' };
const trade = (i, year, o) => ({ trade_vin: `1HGCM82633A00435${i}`, trade_year: year, trade_make: `TMake${i}`, trade_model: `TModel${i}`, trade_miles: String(132000 + i), trade_body: `Coupe${i}`, trade_color: `Red${i}`, trade_title: `TITLE${i}`, trade_plate: `PLT00${i}`, trade_allowance: String(3000 + i), ...o });
const ins = i => ({ ins_company: `Insurer ${i}`, ins_policy: `POL-${i}`, ins_date: `2026-12-1${i}`, ins_agent: `Agent ${i}`, ins_phone: `(210) 555-06${i}1`, ins_deductible: String(500 * i), we_owe: `Second key ${i}\nDetail ${i}` });
export const DEALS = [
  { name: 'in-house', buyer: 'buyer', cobuyer: 'cobuyer', car: 'a', typed: { deal_no: '5101', date: '2026-12-10', type: 'bhph', price: '12501', doc_fee: '150', tax_rate: '6.25', inv_tax_rate: '0.2', ...fees, cash_down: '2000', apr: '17.9', term: '78', frequency: 'biweekly', first_due: '2026-12-24', gap: '595', service_contract: '1200',
    ...trade(2, '2012', { trade_payoff: '1500', payoff_lender: 'Old Lender 2', payoff_phone: '(210) 555-0721', payoff_address: '2 Bank St, Dallas, TX', payoff_good: '2026-12-22' }), ...ins(1), salesperson: 'Sam Typed' } },
  { name: 'outside finance', buyer: 'business', car: 'b', typed: { deal_no: '5102', date: '2026-12-11', type: 'finance', lender: 'Example Credit Union', lender_address: '9 Lender Rd, Austin, TX 78701', price: '12502', doc_fee: '150', tax_rate: '6.25', inv_tax_rate: '0.2', ...fees, cash_down: '1500', apr: '9.9', term: '60', frequency: 'monthly', first_due: '2027-01-11', ...trade(4, '2008'), ...ins(2), salesperson: 'Sam Typed' } },
  { name: 'cash', buyer: 'cash', car: 'c', typed: { deal_no: '5103', date: '2026-12-12', type: 'cash', price: '12503', doc_fee: '150', tax_rate: '6.25', inv_tax_rate: '0.2', ...fees, cash_down: '500', ...ins(3), salesperson: 'Sam Typed' } },
];

const who = c => c.ctype === 'business' ? c.company : [c.first, c.middle, c.last].filter(Boolean).join(' ');
const listed = c => c.ctype === 'business' ? c.company : `${c.first} ${c.last}`; // how lists show a person
const addr = c => `${c.street}, ${c.city}, ${c.state} ${c.zip}`;
const cityLine = c => `${c.city}, ${c.county}, ${c.state} ${c.zip}`;

/** What each form must show for a deal: { form: { boxes: [[label, value]], says: [text anywhere on the form] } }. */
function expected(deal) {
  const d = deal.typed, b = PEOPLE[deal.buyer], c = deal.cobuyer && PEOPLE[deal.cobuyer], v = CARS[deal.car], fin = d.type !== 'cash', biz = b.ctype === 'business', dealer = addr(DEALER), per = { biweekly: 'Bi-weekly', monthly: 'Monthly' };
  const vehicle = [['YEAR', v.year], ['MAKE', v.make], ['MODEL', `${v.model} ${v.trim}`], ['BODY', v.body], ['COLOR', v.color], ['VEHICLE IDENTIFICATION NUMBER (VIN)', v.vin], ['STOCK #', v.stock], ['ODOMETER (MILES)', num(v.miles)]];
  const head = [DEALER.name, dealer, DEALER.phone, DEALER.license, 'Deal #' + d.deal_no, nice(d.date)];
  const tr = d.trade_vin && `${d.trade_year} ${d.trade_make} ${d.trade_model}`, tax = Math.round((d.price - (d.trade_allowance || 0)) * 6.25) / 100;
  const lien = !fin ? 'NONE' : d.type === 'bhph' ? `${DEALER.name}, ${dealer}` : `${d.lender}, ${d.lender_address}`;
  const E = {
    tx_130u: { says: [v.vin, v.year, v.make, v.model, v.body, v.color, v.miles, who(b), addr(b), b.county, b.email, b.phone, biz ? b.ein : b.dl_number, ...(b.id_type === 'passport' ? ['Mexico'] : biz ? [] : [b.dl_state]), ...(c ? [who(c)] : []), DEALER.name, DEALER.license, plain(d.price), plain(tax), plain(d.price - (d.trade_allowance || 0)), lien, ...(fin ? [us(d.date)] : []), ...(tr ? [plain(d.trade_allowance), `${d.trade_year}   ${d.trade_make}   ${d.trade_vin}`] : [])] },
    tx_poa: { says: [v.vin, v.year, v.make, v.model, v.body, who(b), b.street, cityLine(b), DEALER.name, DEALER.street, cityLine(DEALER), us(d.date)] },
    tx_vtn: { says: [v.vin, v.year, v.make, v.model, v.body, who(b), addr(b), b.phone, b.email, DEALER.name, dealer, DEALER.phone, DEALER.email, us(d.date)] },
    buyers_guide: { says: [v.vin, v.year, v.make, v.model, DEALER.name, dealer, DEALER.phone, DEALER.email, DEALER.complaints] },
    bill_of_sale: { boxes: [['BUYER NAME', who(b)], ['PHONE', b.phone], ['EMAIL', b.email], ['ADDRESS', addr(b)], ...(biz ? [] : [['DRIVER LICENSE # / STATE', `${b.dl_number} / ${b.dl_state}`]]), ...(c ? [['CO-BUYER NAME', who(c)], ['CO-BUYER ADDRESS', addr(c)]] : []), ...vehicle,
      ...(tr ? [['TRADE-IN (YEAR, MAKE, MODEL)', tr], ['ALLOWANCE', money(d.trade_allowance)], ['PAYOFF', money(d.trade_payoff || 0)], ['TRADE-IN VIN', d.trade_vin], ['TRADE-IN MILES', num(d.trade_miles)]] : [])], says: [...head, money(d.price), money(d.doc_fee), money(tax), ...Object.values(fees).map(money), ...(d.gap ? [money(d.gap), money(d.service_contract)] : [])] },
    odometer: { boxes: [...vehicle, ['DATE OF TRANSFER', nice(d.date)]], says: [who(b), addr(b), DEALER.name, dealer, num(v.miles)] },
    we_owe: { boxes: [['BUYER NAME', who(b)], ['PHONE', b.phone], ['WHAT IS OWED', d.we_owe.split('\n')[0]], ...vehicle], says: [...head, d.we_owe.split('\n')[1]] },
    insurance: { boxes: [['BUYER NAME', who(b)], ['ADDRESS', addr(b)], ...vehicle, ['LIENHOLDER / LOSS PAYEE', !fin ? 'None (cash deal)' : d.type === 'bhph' ? DEALER.name : d.lender], ['MAXIMUM DEDUCTIBLE', money(d.ins_deductible)], ['INSURANCE COMPANY', d.ins_company], ['POLICY #', d.ins_policy], ['EFFECTIVE DATE', nice(d.ins_date)], ['AGENT', d.ins_agent], ['AGENT PHONE', d.ins_phone]], says: head },
    airbag: { boxes: [['BUYER NAME', who(b)], ...vehicle], says: head }, as_is: { boxes: [['BUYER NAME', who(b)], ...vehicle], says: head },
    contact_consent: { boxes: [['NAME', who(b)], ['MOBILE PHONE', b.phone], ['EMAIL', b.email]], says: head },
    optional_products: { boxes: [['BUYER NAME', who(b)], ...vehicle], says: [...head, ...(d.gap ? [money(d.gap), money(d.service_contract)] : [])] },
    title_worksheet: { says: [...head, v.vin, who(b), b.county] }, recap: { says: [...head, money(d.price), d.salesperson] },
    window_sticker: { says: [v.vin, v.engine, `${v.color} / ${v.int_color}`, DEALER.name] }, hang_tag: { says: [v.stock, num(v.miles)] },
    purchase_order: { boxes: [...vehicle], says: [v.seller_name, v.seller_phone, v.seller_address, money(v.cost), nice(v.acquired), v.pay_method] },
    receipt: { boxes: [['RECEIVED FROM', who(b)], ['PHONE', b.phone], ['AMOUNT RECEIVED', money(d.cash_down)], ...vehicle], says: head },
  };
  if (!fin) {
    const id = [['DRIVER LICENSE # / STATE', `${b.dl_number} / ${b.dl_state}`]], buyer = [['BUYER NAME', who(b)], ['PHONE', b.phone], ['EMAIL', b.email], ['ADDRESS', addr(b)], ...id], paid = [money(d.price), money(d.doc_fee), money(tax), plain(d.cash_down), ...Object.values(fees).map(money)];
    E.cash_bos = { boxes: [['SELLER NAME', DEALER.name], ['SELLER ADDRESS', dealer], ['DEALER LICENSE (GDN)', DEALER.license], ...buyer, ...vehicle], says: [...head, ...paid] };
    E.purchase_agreement = { boxes: [...buyer, ...vehicle], says: [...head, ...paid, 'Page 1 of 3', 'Page 2 of 3', 'Page 3 of 3'] };
  }
  E.buyers_guide_dd = { boxes: [['VEHICLE MAKE', v.make], ['MODEL', `${v.model} ${v.trim}`], ['YEAR', v.year], ['VEHICLE IDENTIFICATION NUMBER (VIN)', v.vin], ['TELEPHONE', DEALER.phone], ['EMAIL', DEALER.email], ['FOR COMPLAINTS AFTER SALE, CONTACT:', DEALER.complaints]], says: [DEALER.name, dealer] };
  if (c) E.tx_poa_co = { says: [v.vin, who(c), c.street, cityLine(c), DEALER.name, us(d.date)] };
  if (v.brand) { E.brand_ack = { boxes: vehicle, says: [who(b)] }; E.tx_rebuilt = { says: [v.vin, v.year, v.make, v.model, v.body, DEALER.name] }; E.brand_sign = { says: [v.vin, v.make] }; }
  if (tr && +d.trade_year > 2010) E.odometer_trade = { boxes: [['YEAR, MAKE, MODEL', tr], ['BODY', d.trade_body], ['COLOR', d.trade_color], ['VEHICLE IDENTIFICATION NUMBER (VIN)', d.trade_vin], ['TITLE #', d.trade_title], ['PLATE', d.trade_plate]], says: [num(d.trade_miles), who(b), addr(b), DEALER.name] };
  if (tr && +d.trade_year <= 2010) E.tx_poa_trade = { says: [d.trade_vin, d.trade_year, d.trade_make, d.trade_model, d.trade_body, who(b), b.street, DEALER.name] };
  if (tr) E.tx_vtn_trade = { says: [d.trade_vin, d.trade_year, d.trade_make, d.trade_model, d.trade_body, who(b), DEALER.name, us(d.date)] };
  if (d.trade_payoff) E.trade_payoff = { boxes: [['OWNER OF THE TRADE-IN', who(b)], ['PHONE', b.phone], ['YEAR, MAKE, MODEL', tr], ['VIN', d.trade_vin], ['LIENHOLDER', d.payoff_lender], ['PHONE', d.payoff_phone], ['LIENHOLDER ADDRESS', d.payoff_address], ['ESTIMATED PAYOFF', money(d.trade_payoff)], ['GOOD THROUGH', nice(d.payoff_good)]], says: head };
  if (fin) E.privacy = { says: [DEALER.name, DEALER.phone] };
  if (fin) E.credit_app = { boxes: [['FULL NAME', who(b)], ['PHONE', b.phone], ['EMAIL', b.email], ['HOME ADDRESS', addr(b)], ...(biz ? [] : [['DATE OF BIRTH', nice(b.dob)], ['DRIVER LICENSE # / STATE', `${b.dl_number} / ${b.dl_state}`], ['TIME THERE', b.res_time], ['OWN / RENT / OTHER', b.res_type === 'rent' ? 'Rents' : 'Owns'], ['MONTHLY RENT OR MORTGAGE', money(b.res_payment)], ['LANDLORD OR MORTGAGE CO. / PHONE', b.landlord],
    ['PREVIOUS ADDRESS (IF LESS THAN 2 YEARS)', b.prev_address], ['TIME THERE', b.prev_res_time], ['EMPLOYER', b.employer], ['POSITION', b.job_title], ['TIME THERE', b.job_time], ['EMPLOYER ADDRESS', b.employer_address], ['EMPLOYER PHONE', b.employer_phone], ['GROSS INCOME', money(b.income)], ['PAID (WEEKLY / BI-WEEKLY / MONTHLY)', per[b.pay_period]], ['NEXT PAYDAY', nice(b.next_payday)],
    ['PREVIOUS EMPLOYER (IF LESS THAN 2 YEARS)', b.prev_employer], ['TIME THERE', b.prev_job_time], ['OTHER INCOME AND SOURCE (optional)', b.other_income], ['AMOUNT', money(b.other_income_amount)], ['NAME', '1. ' + b.ref1_name], ['RELATIONSHIP / CITY', b.ref1_rel]]),
    ...(c ? [['FULL NAME', who(c)], ['DATE OF BIRTH', nice(c.dob)], ['PHONE', c.phone], ['EMPLOYER', `${c.employer}, ${c.job_title}`], ['GROSS INCOME', `${money(c.income)} ${per[c.pay_period].toLowerCase()}`]] : [])], says: [...head, ...(biz ? [] : [1, 2, 3, 4].flatMap(i => [b[`ref${i}_name`], b[`ref${i}_phone`], b[`ref${i}_rel`]]))] };
  if (d.type === 'bhph') { E.contract = { boxes: [['BUYER', who(b)], ['ADDRESS', addr(b)], ['CO-BUYER', who(c)], ['SELLER-CREDITOR', `${DEALER.name}, ${dealer}`], ...vehicle], says: [...head, '17.90 %', money(d.price), money(d.trade_allowance), money(d.trade_payoff), money(d.cash_down), money(d.gap), money(d.service_contract), money(tax), 'Bi-weekly, beginning ' + nice(d.first_due), DEALER.phone] }; E.schedule = { says: [who(b), v.vin, nice(d.first_due)] }; }
  E.credit_denial = { boxes: [["APPLICANT'S NAME", who(b)], ["APPLICANT'S ADDRESS", addr(b)], ['DESCRIPTION OF ACCOUNT, TRANSACTION, OR REQUESTED CREDIT', `Financing to buy a ${v.year} ${v.make} ${v.model}`], ['TELEPHONE NUMBER', DEALER.phone]], says: head };
  if (c) E.cosigner_notice = { says: ['You are being asked to guarantee this debt.', 'This notice is not the contract that makes you liable for the debt.'] };
  // The other official forms: what was typed, for each detail the form's list asks for.
  const phone = b.phone.replace(/\D/g, ''), id = !biz && b.dl_number, own = d.type === 'bhph', T = {
    vin: v.vin, year: v.year, make: v.make, model: v.model, body: v.body, color: v.color, miles_plain: v.miles, car: `${v.year} ${v.make} ${v.model}`, seller_name: v.seller_name, acquired_date: us(v.acquired), cost_plain: plain(v.cost),
    buyer_name: who(b), buyer_street: b.street, buyer_address: addr(b), buyer_name_address: `${who(b)}, ${addr(b)}`, buyer_county: b.county, buyer_phone: b.phone, buyer_email: b.email, buyer_city: b.city, buyer_state: b.state, buyer_zip: b.zip, buyer_city_line2: `${b.city}, ${b.state} ${b.zip}`, buyer_area: phone.slice(0, 3), buyer_phone7: `${phone.slice(3, 6)}-${phone.slice(6)}`,
    buyer_first: biz ? b.company : b.first, buyer_first_only: biz ? '' : b.first, buyer_middle: b.middle, buyer_last: biz ? '' : b.last, buyer_last_or_company: biz ? b.company : b.last, buyer_mi: b.middle?.[0], buyer_dob: b.dob && us(b.dob).replaceAll('/', ''), buyer_dob_us: b.dob && us(b.dob), buyer_ein: b.ein, buyer_gdn: b.gdn, out_state: '',
    id_number: biz ? b.ein : b.dl_number, buyer_dl_only: b.dl_number, id_type_name: id && (b.id_type === 'passport' ? 'Passport' : 'Driver license'), id_state: b.dl_state, dl_state: !biz && b.id_type === 'dl' && b.dl_state, passport_from: b.id_type === 'passport' && b.dl_state, id_expiry: b.dl_expiry && us(b.dl_expiry), cobuyer_name: c && who(c), cobuyer_date: c && us(d.date),
    dealer_name: DEALER.name, dealer_street: DEALER.street, dealer_address: dealer, dealer_city: DEALER.city, dealer_state: DEALER.state, dealer_zip: DEALER.zip, dealer_city_line2: `${DEALER.city}, ${DEALER.state} ${DEALER.zip}`, dealer_phone: DEALER.phone, dealer_email: DEALER.email, dealer_license: DEALER.license, complaints: DEALER.complaints,
    date: us(d.date), date_day: String(+d.date.slice(8)), date_month: 'December', date_yy: '26', price: plain(d.price), sale_price: plain(d.price), price_whole: num(d.price), trade_plate: d.trade_plate, trade_vin: d.trade_vin, trade_mmy: tr && `${d.trade_make} / ${d.trade_model} / ${d.trade_year}`,
    equity_allow: tr && plain(d.trade_allowance), equity_owed: tr && plain(d.trade_payoff || 0), equity_amount: tr && plain(d.trade_allowance - (d.trade_payoff || 0)), lh_name: own ? DEALER.name : d.lender, lh_address: own ? dealer : d.lender_address, lh_phone: own ? DEALER.phone : '', lh_email: own ? DEALER.email : '' };
  const by_hand_checked = ['amount_financed']; // worked out by the desk; logic.test.mjs and the contract check cover it
  for (const [k, f] of Object.entries(OFFICIAL)) {
    if (E[k] || f.report || (k === 'trade_equity' && !(tr && fin)) || (k === 'tx_survivor' && !c) || ['tx_poa_co', 'tx_poa_trade', 'tx_vtn_trade', 'tx_repo', 'tx_rebuilt', 'tx_salvage_ack', 'tx_14312', 'tx_14313'].includes(k)) continue;
    const pages = v.warranty === 'implied' && f.pages_implied || f.pages, says = [];
    for (const x of f.fields) for (const [, t] of pages.includes(x.p) ? x.t.matchAll(/\{(\w+)\}/g) : []) {
      if (!(t in T) && !by_hand_checked.includes(t)) throw new Error(`${k} asks for ${t}, which this test doesn't know`);
      if (T[t]) says.push(x.c ? [...T[t]].join(' | ') : T[t]);
    }
    E[k] = { says };
  }
  return E;
}
const OFFICIAL = JSON.parse(readFileSync(new URL('../../web/forms/official.json', import.meta.url)));

// Left for a pen on purpose, or for the person at the desk to decide.
const BY_HAND = { credit_app: ['SOCIAL SECURITY #'], insurance: ['VERIFIED BY (DEALER)'], we_owe: ['COST PAID BY', 'PROMISED BY (DATE)'], trade_payoff: ['LOAN / ACCOUNT #', 'VERIFIED WITH (NAME, DATE)'], optional_products: ['ACCEPT (INITIALS)', 'DECLINE (INITIALS)'], credit_denial: ['DATE OF THIS NOTICE', 'DESCRIPTION OF ACTION TAKEN', 'REPORTING AGENCY NAME', 'ADDRESS', 'TOLL-FREE TELEPHONE NUMBER', 'YOUR CREDIT SCORE', 'DATE', 'SCORES RANGE FROM A LOW OF / TO A HIGH OF', 'KEY FACTORS THAT ADVERSELY AFFECTED YOUR SCORE'] };

const NOT_FOR = { cash: ['credit_app', 'privacy'] }; // can be printed, but a cash buyer has no use for them

/** ui: go, click, fill, choose, save, reload, openDeal, value, printed. See typed.mjs. Returns the boxes that printed empty. */
export async function run(ui, check) {
  await ui.start({ name: DEALER.name, phone: DEALER.phone, city: DEALER.city });
  await ui.go('settings'); await ui.fill(DEALER); await ui.save();
  for (const v of Object.values(CARS)) { await ui.go('inventory'); await ui.click('#add'); await ui.fill(v); await ui.save(); }
  for (const c of Object.values(PEOPLE)) { await ui.go('customers'); await ui.click('#add'); await ui.fill(c); await ui.save(); }
  for (const d of DEALS) {
    await ui.go('deals'); await ui.click('#add');
    await ui.choose('customer_id', listed(PEOPLE[d.buyer])); if (d.cobuyer) await ui.choose('cobuyer_id', listed(PEOPLE[d.cobuyer])); await ui.choose('vehicle_id', CARS[d.car].stock);
    const { type, ...rest } = d.typed; await ui.fill({ type }); await ui.fill(rest); await ui.save();
  }
  await ui.reload();
  const blanks = {}; let compared = 0;
  for (const d of DEALS) {
    await ui.openDeal('#' + d.typed.deal_no);
    const lost = []; for (const [k, v] of Object.entries(d.typed)) { const got = await ui.value(k); if (String(got) !== v) lost.push(`${k}: typed ${v}, shows ${got}`); }
    check(!lost.length, `${d.name} deal: opened again, all ${Object.keys(d.typed).length} typed fields are there ${lost.join('; ')}`);
    await ui.pay(d.typed.cash_down);
    const want = expected(d), have = await ui.offered();
    check(Object.keys(want).every(k => have.includes(k)), `${d.name} deal: every expected form can be printed ${Object.keys(want).filter(k => !have.includes(k))}`);
    check(have.every(k => want[k] || NOT_FOR[d.typed.type]?.includes(k)), `${d.name} deal: every form that can be printed is checked ${have.filter(k => !want[k] && !NOT_FOR[d.typed.type]?.includes(k))}`);
    for (const k of Object.keys(want).filter(x => have.includes(x))) {
      const { cells, text, small } = await ui.printed(k), bad = [];
      if (small.length) bad.push('not in the one size: ' + small.join(' / '));
      for (const [label, value] of want[k].boxes || []) { compared++; if (!cells.some(([l, v]) => l === label && v === String(value))) bad.push(`${label}: typed ${value}, printed ${cells.filter(([l]) => l === label).map(([, v]) => v || '(empty)').join(' / ') || '(no box)'}`); }
      for (const s of want[k].says || []) { compared++; if (!text.includes(String(s).replace(/\s+/g, ' '))) bad.push(`missing "${s}"`); }
      check(!bad.length, `${d.name} deal, ${k}: ${(want[k].boxes || []).length + (want[k].says || []).length} typed details printed ${bad.join('; ')}`);
      const empty = cells.filter(([l, v]) => l && !v && !(BY_HAND[k] || []).includes(l)).map(([l]) => l); if (empty.length) blanks[`${d.name}: ${k}`] = [...new Set(empty)];
    }
  }
  // The customer's own screen, after the page loaded again.
  for (const c of Object.values(PEOPLE)) { await ui.openCustomer(listed(c)); const lost = []; for (const [k, v] of Object.entries(c)) { const got = await ui.value(k); if (String(got) !== v) lost.push(`${k}: typed ${v}, shows ${got}`); } check(!lost.length, `customer ${who(c)}: opened again, all ${Object.keys(c).length} typed fields are there ${lost.join('; ')}`); }
  console.log(`\nCompared ${compared} typed details with the printed forms.\nBoxes that printed empty (beyond the ones meant for a pen):`);
  for (const [k, l] of Object.entries(blanks)) console.log(`  ${k}: ${l.join(', ')}`);
  return blanks;
}

/** Runs in the page: the boxes and words on the printed forms. */
export function readPrinted(doc) {
  const flat = s => s.replace(/\s+/g, ' ').trim(), cells = []; let labels = [];
  for (const row of doc.querySelectorAll('.pf-view .pf-row')) { const c = [...row.children].map(x => [flat(x.querySelector('.pf-l')?.textContent || ''), flat(x.querySelector('.pf-v')?.textContent || '')]); if (c.some(([l]) => l)) labels = c.map(([l]) => l); cells.push(...c.map(([l, v], i) => [l || labels[i] || '', v])); }
  // Long details keep the size and sit closer together; none of these should need smaller letters.
  const small = [...doc.querySelectorAll('.pf-view .pf-ov:not(.pf-x)')].filter(o => o.style.fontSize).map(o => `${flat(o.textContent)} ${o.style.fontSize}`);
  return { cells, small, text: flat([...doc.querySelectorAll('.pf-view .pf-form')].map(f => [...f.querySelectorAll('.pf-ov')].map(o => o.textContent).join(' | ') + ' ' + f.textContent).join(' ')) };
}
