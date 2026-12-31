// Paperwork check for a deal: what a Texas dealer needs on file for this kind of sale, what Dealer Desk prints,
// and what is done somewhere else (webDEALER, ePLATE, your lender).
// Read at the sources on Dec 27, 2026; each item names its rule. This is a checklist, not legal advice.
import * as L from './logic.js';

const n = v => Number(v) || 0;
export const EMISSIONS = ['bexar', 'brazoria', 'collin', 'dallas', 'denton', 'ellis', 'el paso', 'fort bend', 'galveston', 'harris', 'johnson', 'kaufman', 'montgomery', 'parker', 'rockwall', 'tarrant', 'travis', 'williamson'];
const county = s => String(s || '').toLowerCase().replace(/\s*county$/, '').trim();
export const DOC_FEE_LIMIT = 225;
/** Model year 2010 and older is exempt from the odometer statement; 2011 becomes exempt in 2031 (49 CFR 580.17). */
export const odometerNeeded = (modelYear, saleYear) => !(n(modelYear) > 0) || (n(modelYear) >= 2011 && saleYear - n(modelYear) < 20);

export function termMonths(deal) { return n(deal.term) * 12 / L.perYear(deal.frequency); }
/**
 * Highest rate Texas allows on a used car contract, by model year and length (Finance Code 348.104, 348.105): the
 * add-on rate for the car's class turned into an APR, or 18% if that's higher. Matches OCCC's 2026 chart.
 */
export function maxApr(modelYear, saleYear, months) {
  const age = saleYear - n(modelYear);
  const addOn = age <= 2 ? 10 : age <= 4 ? 12.5 : 15;
  if (!(months > 0) || !(n(modelYear) > 0)) return 0;
  const pay = (100 + addOn * months / 12) / months;
  let lo = 0, hi = 1;
  for (let i = 0; i < 60; i++) { const r = (lo + hi) / 2 / 12, p = r ? 100 * r / (1 - Math.pow(1 + r, -months)) : 100 / months; if (p > pay) hi = (lo + hi) / 2; else lo = (lo + hi) / 2; }
  return Math.max(18, Math.floor(lo * 1e4 + 1e-6) / 100);
}
/** First payment one regular period after the sale. */
export function firstDueDate(date, freq) {
  if (freq === 'weekly') return addDays(date, 7);
  if (freq === 'biweekly') return addDays(date, 14);
  if (freq === 'semimonthly') return addDays(date, 15);
  const [y, m, d] = date.split('-').map(Number), end = new Date(Date.UTC(y, m + 1, 0, 12)).getUTCDate();
  return new Date(Date.UTC(y, m, Math.min(d, end), 12)).toISOString().slice(0, 10);
}
/** Titles: 30 days from the sale, 45 when the dealer finances it (43 TAC 215.144(f)). */
export const titleDue = d => d?.date ? addDays(d.date, d.type === 'bhph' ? 45 : 30) : '';
/**
 * Truth in Lending lets the disclosed numbers ignore an odd first period only when it's no more than 11 days shorter or
 * 21 days longer than a regular one, on contracts of 1 to 10 years (12 CFR 1026.17(c)(4)); 6 and 13 days under a year.
 */
export function firstPaymentOff(d) {
  if (!d?.first_due || !d.date) return '';
  const gap = Math.round((Date.parse(d.first_due) - Date.parse(d.date)) / 864e5), per = { weekly: 7, biweekly: 14, semimonthly: 15 }[d.frequency] || 30, long = termMonths(d) >= 12;
  if (gap <= 0) return 'The first payment is due on or before the sale date.';
  if (gap - per > (long ? 21 : 13) || per - gap > (long ? 11 : 6)) return `The first payment is ${gap} days after the sale. The contract's finance charge assumes one regular period, so pick a date near ${nice(firstDueDate(d.date, d.frequency))}.`;
  return '';
}
const addDays = (iso, k) => { const d = new Date(iso + 'T12:00:00Z'); d.setUTCDate(d.getUTCDate() + k); return d.toISOString().slice(0, 10); };
const nice = iso => iso ? new Date(iso + 'T12:00:00Z').toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric', timeZone: 'UTC' }) : '';

/** x: { deal, vehicle, customer, cobuyer, dealer, cash }. Returns [{ id, group, state, title, note, rule }]; state: print, todo, fix, ok. */
export function check({ deal: d, vehicle: v = {}, customer: c = {}, cobuyer: co = null, dealer: p = {}, cash = 0 }) {
  const out = [], add = (group, state, id, title, note, rule = '') => out.push({ group, state, id, title, note, rule });
  const sale = d.date || L.today(), year = +sale.slice(0, 4), type = d.type, ws = type === 'wholesale', fin = L.isFinanced(type), bhph = type === 'bhph';
  const trade = !!(d.trade_vin || n(d.trade_allowance) > 0 || n(d.trade_year) > 0 || (d.trade_desc && String(d.trade_desc) !== '0')), biz = c.ctype === 'business', oos = d.tax_status === 'out_of_state';
  const F = 'Fix first', P = 'Prints from Dealer Desk', E = 'Done outside Dealer Desk';

  // --- things on the deal that are wrong or missing ---
  const need = (o, list) => list.filter(([k]) => !String(o[k] ?? '').trim()).map(x => x[1]);
  const miss = [...need(v, [['vin', 'VIN'], ['year', 'model year'], ['make', 'make'], ['model', 'model'], ['miles', 'miles']]), ...need(c, [['street', 'street'], ['city', 'city'], ['zip', 'ZIP'], ['county', 'county'], ...(ws || biz ? [] : [['dl_number', 'ID number']])]).map(t => 'buyer ' + t), ...need(p, [['license', 'dealer license (GDN)'], ['street', 'dealership address'], ['phone', 'dealership phone']])];
  if (miss.length) add(F, 'fix', 'blanks', 'Details still blank', 'These print blank on the forms: ' + miss.join(', ') + '.');
  if (n(d.price) <= 0) add(F, 'fix', 'price', 'No selling price', 'The forms print a zero price.');
  if (d.trade_vin && L.vinProblem(d.trade_vin)) add(F, 'fix', 'tradevin', "Trade-in's VIN looks wrong", L.vinProblem(d.trade_vin));
  if (sale > addDays(L.today(), 31) || year < 2000) add(F, 'fix', 'date', 'Check the deal date', `It says ${nice(sale)}.`);
  if (v.acquired && v.acquired > sale) add(F, 'fix', 'acquired', 'The car was bought after it was sold', `Bought ${nice(v.acquired)}, sold ${nice(sale)}. Fix one of the dates.`);
  if (!ws && !biz && c.dob && +sale.slice(0, 4) - +c.dob.slice(0, 4) - (sale.slice(5) < c.dob.slice(5) ? 1 : 0) < 18) add(F, 'fix', 'minor', 'Buyer is under 18', 'Check the date of birth. A contract with a minor may not hold.');
  if (!ws && !oos && c.state && String(c.state).toUpperCase() !== 'TX' && !d.tax_status) add(F, 'fix', 'oosask', `Buyer lives in ${c.state}`, 'If the car is leaving Texas right away, change "Sales tax is" on the deal to the out-of-state exemption and get Form 14-312 signed.', '34 TAC 3.90');
  if (n(d.service_contract) > 0 && v.warranty !== 'implied') add(F, 'fix', 'asissc', 'Sold as is with a service contract', "If the dealership itself is a party to the service contract, federal law doesn't let it disclaim implied warranties. Change the warranty on the car to implied warranties only.", '15 USC 2308');
  if (L.desk(d).owedToBuyer > 0) add(F, 'fix', 'owed', 'The buyer paid more than the price', `Down payment and trade-in are ${L.desk(d).owedToBuyer.toFixed(2)} over the total. You would owe that back.`);
  if (type === 'finance' && d.lender && !d.lender_address) add(F, 'fix', 'lenderaddr', "Lender's address is blank", 'Form 130-U asks for the first lienholder\'s mailing address.', 'Form 130-U');
  if (type === 'finance' && !d.lender) add(F, 'fix', 'lender', 'No lender entered', 'The title application prints the lender as lienholder.');
  if (bhph && firstPaymentOff(d)) add(F, 'fix', 'firstdue', 'First payment date', firstPaymentOff(d), '12 CFR 1026.17(c)(4)');
  if (v.vin && L.vinProblem(v.vin)) add(F, 'fix', 'vin', 'VIN looks wrong', L.vinProblem(v.vin));
  if (n(d.doc_fee) > DOC_FEE_LIMIT) add(F, 'fix', 'docfee', `Doc fee is over $${DOC_FEE_LIMIT}`, 'Above this you must file a notice and a cost analysis with OCCC before you charge it.', '7 TAC 84.205');
  if (!ws && c.dl_expiry && c.dl_expiry < sale) add(F, 'fix', 'id', "Buyer's ID was expired on the sale date", 'Ordinary registration needs an ID that is still valid.', '43 TAC 217.26');
  if (!ws && c.id_type === 'passport') add(F, 'fix', 'passport', 'Check the passport', 'A U.S. passport is enough. A foreign passport also needs an I-94, green card or immigrant visa.', '43 TAC 217.26');
  if (bhph) {
    const top = maxApr(v.year, year, termMonths(d));
    if (top && n(d.apr) > top) add(F, 'fix', 'apr', `${n(d.apr)}% may be over the Texas limit`, `For a ${v.year} model and this length, the most is about ${top}%. Check OCCC's current rate chart.`, 'Finance Code 348.104');
    if (n(p.lateFee) > 0 && n(d.payment) > 0 && n(p.lateFee) > n(d.payment) * 0.05 + 0.004) add(F, 'fix', 'latefee', 'Late charge is too high for this payment', `The most is 5% of the payment, which is ${(n(d.payment) * 0.05).toFixed(2)} here.`, 'Finance Code 348.107');
    if (n(p.lateFee) > 0 && n(p.lateDays) < 15) add(F, 'fix', 'latedays', 'Late charge starts too soon', 'It can only be charged after the 15th day. Change it in Settings.', 'Finance Code 348.107');
    if (!p.contractOk) add(F, 'fix', 'contract', 'Contract wording is not on file with OCCC', "Dealer Desk's in-house contract is its own wording, and Texas asks for OCCC's model contract or wording that was sent to OCCC. Turn this off in Settings once that's done.", 'Finance Code 341.502');
  }
  if (type === 'cash' && d.stage !== 'pending' && /payment plan|owes|balance later|promissory/i.test(d.notes || '')) add(F, 'fix', 'split', 'Paying in parts?', 'More than one payment, even with no interest, needs an installment contract and an OCCC license.', 'TxDMV Dealer Manual 5.2');
  if (oos && EMISSIONS.includes(county(c.county)) && String(c.state || '').toUpperCase() === 'TX') add(F, 'fix', 'oos', 'Buyer has a Texas address', 'The out-of-state exemption is only for a car leaving Texas right away.', '34 TAC 3.90');

  // --- printed here ---
  if (!ws) {
    add(P, 'print', 'buyers_guide', 'Buyers Guide', 'On the car before it is shown, and a copy to the buyer. Companies get one too. If you sold in Spanish, give the Spanish guide.', '16 CFR 455');
    add(P, 'print', 'bill_of_sale', "Buyer's order and bill of sale", 'Buyer and dealer sign. Has the doc fee notice.', 'Finance Code 348.006');
    if (!oos) add(P, 'print', 'tx_130u', 'Form 130-U title application', "Needs the buyer's original signature.", '43 TAC 217.4');
  } else add(P, 'print', 'bill_of_sale', 'Bill of sale', 'Date, VIN, names, addresses and miles.', '43 TAC 215.144');
  if (odometerNeeded(v.year, year)) add(P, 'print', 'odometer', 'Odometer statement', 'Required for 2011 and newer. When the title has the space, it is signed on the title itself; keep this copy 5 years.', '49 CFR 580');
  else add(P, 'ok', 'odometer', 'Odometer statement not required', `Model year ${v.year} is exempt.`, '49 CFR 580.17');
  if (v.source === 'repo' && !oos) add(P, 'print', 'tx_repo', 'Repossession affidavit, Form VTR-264', 'Tick how the car was repossessed and print the name of the person signing. They sign it before a notary, and it goes to the county with this title.', 'Form VTR-264');
  if (v.brand === 'rebuilt') add(P, 'print', 'brand_ack', 'Rebuilt salvage disclosure', 'Its own signature. The window notice must be on the car while it is for sale.', '43 TAC 215.160');
  if (v.brand === 'rebuilt') add(P, 'print', 'brand_sign', 'Rebuilt notice for the window', 'On the car the whole time it is for sale. Print it from the Forms library.', '43 TAC 215.160');
  if (v.brand === 'salvage') add(P, 'print', 'tx_salvage_ack', 'Salvage disclosure, Form ENF-SAL-221', 'The buyer signs it. Do not assign a plate to a salvage car.', 'TxDMV Dealer Manual');
  if (bhph) { add(P, 'print', 'contract', 'Retail installment contract', 'Complete before signing, no blanks, copy to the buyer.', 'Finance Code 348.101'); add(P, 'print', 'privacy', 'Privacy notice', 'By the time the contract starts.', '16 CFR 313'); add(P, 'print', 'credit_app', 'Credit application', 'Keep it with anything you used to decide.', '7 TAC 84.708'); }
  if (type === 'finance') { add(P, 'print', 'privacy', 'Privacy notice', 'By the time the contract starts.', '16 CFR 313'); add(P, 'print', 'credit_app', 'Credit application', "Dealer Desk's or the lender's. Keep it in the file.", '7 TAC 84.708'); }
  if (n(d.gap) > 0 || n(d.service_contract) > 0) add(P, 'print', 'optional_products', 'Optional products disclosure', 'Shows the buyer was told these are optional.', 'Finance Code 348.124');
  if (trade && fin) add(P, 'print', 'trade_equity', 'Trade-in equity disclosure', 'One page, signed before the contract.', 'Finance Code 348.0091');
  if (n(d.trade_payoff) > 0) add(P, 'print', 'trade_payoff', 'Trade payoff authorization', 'Then pay it off by the 25th day.', 'Finance Code 348.408(c)');

  // --- done elsewhere ---
  if (ws) {
    add(E, 'todo', 'gdn', "Copy of the buying dealer's license", 'Check it is current.', 'TxDMV Dealer Manual 4.2');
    add(P, 'print', 'tx_14313', 'Resale certificate, Form 14-313', 'The buying dealer signs it. Keep it; do not send it in.', '34 TAC 3.285');
  } else {
    add(E, 'todo', 'plate', 'Assign the plate in ePLATE', `${oos ? 'A green 60-day plate for a buyer leaving Texas' : 'Metal plate on the sale date'}, $10 fee. Keep your copy of the plate receipt in the deal file.`, '43 TAC 215.144, 215.155');
    const days = bhph ? 45 : 30, due = titleDue({ ...d, date: sale });
    if (!oos) add(E, d.title_filed || d.title_done ? 'ok' : 'todo', 'title', d.title_filed || d.title_done ? `Title application filed ${nice(d.title_filed || d.title_done)}` : `File title and tax in webDEALER by ${nice(due)}`, `${days} days from the sale${bhph ? ' for in-house financing' : ''}, 60 if the buyer is on active military duty. Stamp the title SURRENDERED and keep it 4 years.`, '43 TAC 215.144, 217.74');
    add(E, 'todo', 'idcopy', "Copy of the buyer's photo ID", biz ? "The agent's ID, their authority to sign and proof of the company's EIN." : 'Keep it in the deal file; it does not go to the county.', '43 TAC 217.26');
    add(E, 'todo', 'insurance', "Proof of the buyer's insurance", 'Needed to register.', '43 TAC 217.4');
    const age = year - n(v.year), gas = !/diesel|electric|\bev\b/i.test(v.engine || '');
    if (n(v.year) && age >= 2 && age <= 24 && gas && !oos) {
      if (EMISSIONS.includes(county(c.county)) && EMISSIONS.includes(county(p.county))) add(E, 'todo', 'emissions', 'Passing emissions test before the plate', `Both you and the buyer (${c.county}) are in emissions counties, and the car is a ${v.year}.`, 'TxDMV RTB 003-26');
      else if (!c.county || !p.county) add(E, 'todo', 'emissions', 'Check if an emissions test is needed', `Add the ${[!p.county && "dealership's county in Settings", !c.county && "buyer's county"].filter(Boolean).join(' and the ')}. Bexar County started on November 1, 2026.`, 'TxDMV RTB 003-26');
    }
    add(E, 'todo', 'ofac', 'Check the buyer against the OFAC list', 'Free search on the Treasury site. Keep the result.', 'OFAC FAQ 11');
  }
  if (oos) add(P, 'print', 'tx_14312', 'Out-of-state exemption, Form 14-312', 'The buyer signs it at the sale. Keep it 4 years.', '34 TAC 3.90');
  if (trade) {
    const newer = odometerNeeded(d.trade_year, year);
    add(E, 'todo', 'tradetitle', 'Title for the trade-in', n(d.trade_payoff) > 0 ? 'Comes from the lienholder. If you need a power of attorney, use the secure VTR-271-A form from TxDMV; it cannot be printed here.' : newer ? 'The owners sign the title over to you. A VTR-271 cannot be used to assign a 2011 or newer title.' : 'The owners sign the title over to you.', '49 CFR 580.13');
    add(E, 'todo', 'vtn', 'Report the trade-in to TxDMV', 'File the vehicle transfer notification in ePLATE and take the plates off.', 'TxDMV Dealer Manual 4.31');
  }
  if (type === 'finance') { add(E, 'todo', 'ric', "Lender's contract", 'The lender supplies the contract your buyer signs.', 'Finance Code 348'); add(E, 'todo', 'score', 'Credit score notice', 'You owe it when a credit report is used, even if the lender buys the contract.', '12 CFR 1022.75'); }
  if (bhph) { add(E, p.occc ? 'ok' : 'todo', 'occc', p.occc ? `OCCC license ${p.occc}` : 'OCCC motor vehicle sales finance license', p.occc ? '' : 'Needed before you finance anyone in-house. Add the number in Settings.', 'Finance Code 348.501'); add(E, 'todo', 'score', 'If you pull credit', 'Give the credit score notice. If you turn someone down, send the reasons within 30 days.', '12 CFR 1002.9'); }
  if (co && fin) add(E, 'todo', 'cosign', 'Is the second person a co-owner?', 'If they only guarantee the debt and do not own the car, give the Notice to Cosigner first.', '16 CFR 444.3');
  if (d.stage === 'needs_financing') add(E, 'todo', 'spot', `Car is out without financing: 15 days, to ${nice(addDays(sale, 15))}`, 'Needs a conditional delivery agreement. If no contract follows, everything goes back.', 'Finance Code 348.013');
  if (n(d.gap) > 0) add(E, 'todo', 'gap', 'GAP agreement', 'An OCCC-approved form, a separate notice that it is optional, and at most 5% of the amount financed when it needs insurance.', 'Finance Code 354');
  if (cash > 10000) add(E, 'todo', 'f8300', 'Form 8300 for cash over $10,000', 'File within 15 days of the cash that passed $10,000.', 'IRS Form 8300');
  return out;
}
