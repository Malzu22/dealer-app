package com.alzu.dealer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Deal documents drawn on the phone as PDFs, filled from the deal, car, customer and dealership settings.
 * Signature lines and the odometer boxes are left blank for the people signing.
 */
final class Docs {
    private Docs() {}

    static final String BUYERS_GUIDE = "buyers_guide";
    static final String BILL_OF_SALE = "bill_of_sale";
    static final String ODOMETER = "odometer";
    static final String CONTRACT = "contract";
    static final String SCHEDULE = "schedule";
    static final String TITLE_WORKSHEET = "title_worksheet";
    static final String RECAP = "recap";
    static final String PACKET = "packet";
    static final String WE_OWE = "we_owe";
    static final String INSURANCE = "insurance";
    static final String AIRBAG = "airbag";
    static final String CONTACT = "contact_consent";
    static final String PRODUCTS = "optional_products";
    static final String AS_IS = "as_is";
    static final String ODOMETER_TRADE = "odometer_trade";
    static final String BRAND_ACK = "brand_ack";
    static final String BRAND_SIGN = "brand_sign";
    static final String PURCHASE_ORDER = "purchase_order";
    static final String RECEIPT = "receipt";
    static final String PAYOFF = "trade_payoff";
    static final String PRIVACY = "privacy";
    static final String CREDIT_APP = "credit_app";
    static final String TRADE_EQUITY = "trade_equity";
    static final String CREDIT_DENIAL = "credit_denial";
    static final String COSIGNER_NOTICE = "cosigner_notice";
    static final String CASH_BOS = "cash_bos";
    static final String PURCHASE_AGREEMENT = "purchase_agreement";
    // Spots for a PDF the dealership printed somewhere else for this deal, see Papers.
    static final String OWN_BOS = "own_bos";
    static final String OWN_ODO = "own_odo";
    static final String OWN_MVPA = "own_mvpa";

    // Official forms the app treats by name. The rest of them, with their titles, come from assets/forms/official.json.
    static final String TX_130U = "tx_130u";
    static final String TX_POA = "tx_poa";
    static final String TX_POA_CO = "tx_poa_co";
    static final String TX_POA_TRADE = "tx_poa_trade";
    static final String TX_REPO = "tx_repo";
    static final String TX_REBUILT = "tx_rebuilt";
    static final String TX_VTN = "tx_vtn";
    static final String TX_VTN_TRADE = "tx_vtn_trade";
    static final String TX_14312 = "tx_14312";
    static final String TX_14313 = "tx_14313";
    static final String TX_SALVAGE_ACK = "tx_salvage_ack";
    static final String BUYERS_GUIDE_ES = "buyers_guide_es";
    static final String URL_FORMS = "https://www.txdmv.gov/forms";
    static final String URL_TAX_FORMS = "https://comptroller.texas.gov/taxes/property-tax/forms/";

    static boolean isPack(String key) {
        return PACKET.equals(key) || key.startsWith("pack_"); // see Packs
    }

    /** An official form this app has no drawing of its own for. */
    static boolean isOfficial(String key) {
        return key.startsWith("tx_") || key.startsWith("irs_") || key.startsWith("ssa_") || key.startsWith("hc_") || key.startsWith("hd_") || key.startsWith("occc_") || key.startsWith("pwd_") || BUYERS_GUIDE_ES.equals(key);
    }

    /** The dealership's own forms, for the blank forms list. The official ones are in OfficialForms.keys(). */
    static final String[] BLANK_FORMS = {BILL_OF_SALE, CASH_BOS, PURCHASE_AGREEMENT, ODOMETER, ODOMETER_TRADE, AS_IS, INSURANCE, AIRBAG, CONTACT, PRODUCTS, WE_OWE,
            PURCHASE_ORDER, BRAND_ACK, BRAND_SIGN, RECEIPT, PAYOFF, CREDIT_APP, CREDIT_DENIAL, COSIGNER_NOTICE, PRIVACY};

    /** The dealership's own forms by section, in the order they're listed when picking forms for a pack. */
    private static final String[][] SECTIONS = {
            {"Sale", BUYERS_GUIDE, OWN_BOS, OWN_ODO, OWN_MVPA, CASH_BOS, PURCHASE_AGREEMENT, BILL_OF_SALE, WE_OWE, RECEIPT, AS_IS, INSURANCE},
            {"Disclosures", ODOMETER, BRAND_ACK, AIRBAG, CONTACT, PRODUCTS},
            {"Trade-in", ODOMETER_TRADE, TRADE_EQUITY, PAYOFF},
            {"Financing", CREDIT_APP, CONTRACT, SCHEDULE, PRIVACY, COSIGNER_NOTICE, CREDIT_DENIAL},
            {"For the car", BRAND_SIGN, PURCHASE_ORDER},
            {"Internal", TITLE_WORKSHEET, RECAP}};

    /** Every form this app prints, for making a pack. */
    static List<String> library() {
        List<String> l = new ArrayList<>();
        for (String[] c : SECTIONS) for (int i = 1; i < c.length; i++) l.add(c[i]);
        for (String k : OfficialForms.keys()) if (!l.contains(k)) l.add(k);
        // Section by section, each one once.
        java.util.LinkedHashMap<String, List<String>> by = new java.util.LinkedHashMap<>();
        by.put(OfficialForms.category(TX_130U), new ArrayList<String>());
        for (String k : l) {
            if (!by.containsKey(section(k))) by.put(section(k), new ArrayList<String>());
            by.get(section(k)).add(k);
        }
        l.clear();
        for (List<String> c : by.values()) l.addAll(c);
        return l;
    }

    static String section(String key) {
        for (String[] c : SECTIONS) for (int i = 1; i < c.length; i++) if (c[i].equals(key)) return c[0];
        return OfficialForms.category(key);
    }

    static boolean known(String key) {
        for (String[] c : SECTIONS) for (int i = 1; i < c.length; i++) if (c[i].equals(key)) return true;
        return isOfficial(key) && (OfficialForms.app == null || OfficialForms.keys().contains(key));
    }

    static String docName(String key) {
        switch (key) {
            case BUYERS_GUIDE: return "Buyers Guide";
            case BILL_OF_SALE: return "Buyer's order and bill of sale";
            case OWN_BOS: return "Bill of sale (your PDF)";
            case OWN_ODO: return "Odometer disclosure (your PDF)";
            case OWN_MVPA: return "Purchase agreement (your PDF)";
            case CASH_BOS: return "Bill of sale (cash deal)";
            case PURCHASE_AGREEMENT: return "Purchase agreement (cash deal)";
            case ODOMETER: return "Odometer disclosure";
            case ODOMETER_TRADE: return "Trade-in odometer disclosure";
            case CONTRACT: return "Retail installment contract";
            case SCHEDULE: return "Payment schedule";
            case TITLE_WORKSHEET: return "Title worksheet";
            case RECAP: return "Deal recap";
            case WE_OWE: return "We Owe";
            case INSURANCE: return "Agreement to provide insurance";
            case AIRBAG: return "Airbag disclosure";
            case CONTACT: return "Contact consent";
            case PRODUCTS: return "Optional products disclosure";
            case AS_IS: return "As-is acknowledgement";
            case BRAND_ACK: return "Rebuilt or branded title disclosure";
            case BRAND_SIGN: return "Rebuilt vehicle window notice";
            case PURCHASE_ORDER: return "Dealer purchase order (buying a car)";
            case RECEIPT: return "Payment receipt";
            case PAYOFF: return "Trade-in payoff authorization";
            case PRIVACY: return "Privacy notice";
            case CREDIT_APP: return "Credit application";
            case CREDIT_DENIAL: return "Credit denial notice";
            case COSIGNER_NOTICE: return "Notice to cosigner";
            case TX_130U: return "Application for Texas Title (Form 130-U)";
            case TX_POA: return "Limited power of attorney (Form VTR-271)";
            case TX_POA_CO: return "Limited power of attorney, co-buyer (Form VTR-271)";
            case TX_POA_TRADE: return "Limited power of attorney, trade-in (Form VTR-271)";
            case TRADE_EQUITY: return "Trade-in equity disclosure";
            case TX_REPO: return "Repossessed vehicle affidavit (Form VTR-264)";
            case TX_REBUILT: return "Rebuilt vehicle statement (Form VTR-61)";
            case TX_VTN: return "Vehicle transfer notification, sold car (Form VTR-346)";
            case TX_VTN_TRADE: return "Vehicle transfer notification, trade-in (Form VTR-346)";
            default:
                return OfficialForms.title(key).isEmpty() ? "Document" : OfficialForms.title(key);
        }
    }

    static String docDesc(String key) {
        switch (key) {
            case OWN_BOS: return "The one you print from DealerCenter: DC-TX-CASH-BOS";
            case OWN_ODO: return "The one you print from DealerCenter: DC-Multi-ODS";
            case OWN_MVPA: return "The one you print from DealerCenter: DC-TX-MVPA, 3 pages";
            case CASH_BOS: return "One page: what was sold, for how much, and who signs";
            case PURCHASE_AGREEMENT: return "Three pages: price, terms and what the buyer initials";
            case WE_OWE: return "What the dealer still owes the buyer after the sale";
            case INSURANCE: return "Buyer agrees to keep the car insured";
            case AIRBAG: return "What the dealer knows about the airbags and recalls";
            case CONTACT: return "How the buyer agrees to be called, texted or emailed";
            case PRODUCTS: return "Service contract and GAP are optional";
            case AS_IS: return "Buyer's signed as-is or warranty statement";
            case ODOMETER_TRADE: return "Mileage statement for the car traded in";
            case BRAND_ACK: return "Buyer signs that the car has a rebuilt, salvage or flood title";
            case BRAND_SIGN: return "Notice for the car window that it was rebuilt from salvage";
            case PURCHASE_ORDER: return "When you buy a car from a person or a trade";
            case RECEIPT: return "Down payment or payment in full";
            case PAYOFF: return "Buyer lets you pay off the loan on the trade";
            case PRIVACY: return "How you use the buyer's information (in-house financing)";
            case CREDIT_APP: return "Buyer's job, income and references for in-house financing";
            case CREDIT_DENIAL: return "Tells an applicant why in-house credit was turned down";
            case COSIGNER_NOTICE: return "What a cosigner takes on; give it before they sign";
            case TRADE_EQUITY: return "What the trade is worth against what is owed on it, before a financed contract";
            default: return isOfficial(key) ? "Official form, filled in from the deal" : "";
        }
    }

    /** {key, title, short description} for the deal's Documents card: the forms this deal can use. */
    static List<String[]> forDeal(Data x) {
        List<String[]> out = new ArrayList<>();
        for (String[] f : forDeal(x.d)) if (applies(f[0], x)) out.add(f);
        return out;
    }

    private static List<String[]> forDeal(Db.Deal d) {
        List<String[]> l = new ArrayList<>();
        l.add(new String[]{BUYERS_GUIDE, "Buyers Guide", "Official FTC form, as-is or implied warranty"});
        l.add(new String[]{TX_130U, docName(TX_130U), "Official TxDMV form, filled in from the deal"});
        l.add(new String[]{TX_POA, docName(TX_POA), "Official TxDMV form, buyer to dealer"});
        l.add(new String[]{TX_POA_CO, docName(TX_POA_CO), docDesc(TX_POA_CO)});
        l.add(new String[]{TX_POA_TRADE, docName(TX_POA_TRADE), "Official TxDMV form, for a trade-in from 2010 or older"});
        l.add(new String[]{TX_VTN, docName(TX_VTN), "Tells TxDMV the car was sold, so its record shows a transfer"});
        l.add(new String[]{TX_VTN_TRADE, docName(TX_VTN_TRADE), "Tells TxDMV the buyer traded their car in"});
        l.add(new String[]{TX_14312, docName(TX_14312), "Buyer is taking the car out of Texas"});
        l.add(new String[]{TX_14313, docName(TX_14313), "Buyer is another dealer"});
        l.add(new String[]{TX_SALVAGE_ACK, docName(TX_SALVAGE_ACK), "Buyer signs that the car has a salvage title"});
        l.add(new String[]{BUYERS_GUIDE_ES, docName(BUYERS_GUIDE_ES), "For a sale made in Spanish"});
        if (!"cash".equals(d.type)) l.add(new String[]{BILL_OF_SALE, "Buyer's order and bill of sale", "Price, fees, tax, trade and what's due"});
        l.add(new String[]{CASH_BOS, docName(CASH_BOS), docDesc(CASH_BOS)});
        l.add(new String[]{PURCHASE_AGREEMENT, docName(PURCHASE_AGREEMENT), docDesc(PURCHASE_AGREEMENT)});
        l.add(new String[]{ODOMETER, "Odometer disclosure", "Federal mileage statement, boxes left for the seller"});
        l.add(new String[]{TRADE_EQUITY, docName(TRADE_EQUITY), docDesc(TRADE_EQUITY)});
        if ("bhph".equals(d.type)) {
            l.add(new String[]{CONTRACT, "Retail installment contract", "In-house financing with Truth in Lending box"});
            l.add(new String[]{SCHEDULE, "Payment schedule", "Every payment with its due date"});
        }
        if ("bhph".equals(d.type)) {
            l.add(new String[]{CREDIT_APP, docName(CREDIT_APP), docDesc(CREDIT_APP)});
            l.add(new String[]{CREDIT_DENIAL, docName(CREDIT_DENIAL), docDesc(CREDIT_DENIAL)});
            l.add(new String[]{PRIVACY, docName(PRIVACY), docDesc(PRIVACY)});
        }
        if (d.financed()) l.add(new String[]{COSIGNER_NOTICE, docName(COSIGNER_NOTICE), docDesc(COSIGNER_NOTICE)});
        l.add(new String[]{BRAND_ACK, docName(BRAND_ACK), "Required for a rebuilt salvage car (43 TAC 215.160)"});
        l.add(new String[]{TX_REBUILT, docName(TX_REBUILT), "Official TxDMV form for titling a rebuilt car"});
        l.add(new String[]{RECEIPT, docName(RECEIPT), docDesc(RECEIPT)});
        l.add(new String[]{PAYOFF, docName(PAYOFF), docDesc(PAYOFF)});
        l.add(new String[]{INSURANCE, docName(INSURANCE), docDesc(INSURANCE)});
        l.add(new String[]{AIRBAG, docName(AIRBAG), docDesc(AIRBAG)});
        l.add(new String[]{CONTACT, docName(CONTACT), docDesc(CONTACT)});
        l.add(new String[]{PRODUCTS, docName(PRODUCTS), docDesc(PRODUCTS)});
        l.add(new String[]{AS_IS, docName(AS_IS), docDesc(AS_IS)});
        l.add(new String[]{ODOMETER_TRADE, docName(ODOMETER_TRADE), docDesc(ODOMETER_TRADE)});
        l.add(new String[]{WE_OWE, docName(WE_OWE), docDesc(WE_OWE)});
        l.add(new String[]{TITLE_WORKSHEET, "Title worksheet", "Details to enter in webDEALER or on Form 130-U"});
        l.add(new String[]{RECAP, "Deal recap", "Internal: cost, gross and numbers (not for the buyer)"});
        return l;
    }

    static String fileTitle(String key) {
        switch (key) {
            case BUYERS_GUIDE: return "Buyers Guide";
            case BILL_OF_SALE: return "Bill of sale";
            case ODOMETER: return "Odometer disclosure";
            case CONTRACT: return "Installment contract";
            case SCHEDULE: return "Payment schedule";
            case TITLE_WORKSHEET: return "Title worksheet";
            case RECAP: return "Deal recap";
            default: return docName(key);
        }
    }

    static File dir(Context c) {
        File d = new File(c.getCacheDir(), "docs");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** Makes one document, or a whole deal pack, and returns the PDF file. */
    static File make(Context c, String key, Db.Deal d, Db.Vehicle v, Db.Customer cu, Prefs prefs) throws Exception {
        return make(c, key, d, v, cu, prefs, false);
    }

    private static boolean madeFromDeal(String k) {
        return CONTRACT.equals(k) || SCHEDULE.equals(k);
    }

    private static File make(Context c, String key, Db.Deal d, Db.Vehicle v, Db.Customer cu, Prefs prefs, boolean blank) throws Exception {
        Data x = new Data(d, v, cu, prefs);
        x.blank = blank;
        if (!blank && d != null && d.cobuyerId > 0) x.co = Db.get(c).customer(d.cobuyerId);
        if (!blank && d != null) x.pays = Db.get(c).payments(d.id);
        List<String> items = new ArrayList<>();
        String pack = null;
        if (isPack(key)) {
            Packs.Pack k = pack(key, d, v, prefs);
            pack = k.name();
            items = packItems(k.items(), k.mine(), x);
            if (items.isEmpty()) throw new Exception("this deal can't use any of the forms in that pack");
            key = k.key();
        } else {
            items.add(key);
        }
        String tag = d != null && !Fmt.empty(d.dealNo) ? "deal-" + safe(d.dealNo) : d == null ? "stock-" + safe(v == null ? "" : v.stock) : "blank";
        File f = new File(dir(c), key.replace('_', '-') + "-" + tag + ".pdf");
        appContext = c.getApplicationContext();
        return write(c, f, key, pack, items, x, blank);
    }

    /** The pack behind a key. PACKET is the one that fits the deal. */
    static Packs.Pack pack(String key, Db.Deal d, Db.Vehicle v, Prefs prefs) {
        List<Packs.Pack> l = Packs.all(prefs);
        Packs.Pack p = Packs.find(l, key);
        return p != null ? p : Packs.fits(l, d == null ? "cash" : d.type, v);
    }

    /** The papers kept in a deal's jacket, made again. */
    static File jacketFile(Context c, String name, List<String> items, Data x, String tag) throws Exception {
        File f = new File(dir(c), "jacket-" + tag.replaceAll("[^A-Za-z0-9-]", "") + ".pdf");
        appContext = c.getApplicationContext();
        return write(c, f, "", name, items, x, false);
    }

    /** pack is the pack's name, printed on top, or null for a single form. */
    private static File write(Context c, File f, String key, String pack, List<String> items, Data x, boolean blank) throws Exception {
        P.fonts(appContext);
        boolean anyOfficial = false, anyOwn = false;
        for (String k : items) {
            if (official(k)) anyOfficial = true;
            JSONObject own = Papers.of(x.d, k);
            if (own == null) continue;
            anyOwn = true;
            if (!Papers.file(c, own.optString("id")).exists()) throw new Exception("\"" + own.optString("name") + "\" isn't on this phone yet. Connect to the internet and try again");
        }
        if (anyOfficial || anyOwn) {
            try {
                makeWithOfficial(c, f, pack, items, x, blank);
                return f;
            } catch (Throwable t) {
                if (anyOwn) throw new Exception("one of the PDFs in this pack couldn't be printed (" + t.getMessage() + ")");
                // If the official forms can't be opened, still print the dealer forms.
                android.util.Log.w("Docs", "official forms failed", t);
                officialBroken = true;
            }
        }
        P p = new P();
        p.blank = blank;
        if (pack != null) {
            cover(p, x, pack, items);
            for (String k : items) {
                if (isOfficial(k) || official(k) || Papers.spot(k) || (blank && madeFromDeal(k))) continue;
                draw(p, x, k);
            }
            if (officialBroken) {
                for (String k : items) if (BUYERS_GUIDE.equals(k)) draw(p, x, k);
            }
        } else {
            draw(p, x, key);
        }
        p.writeTo(f);
        return f;
    }

    private static Context appContext;
    private static boolean officialBroken;

    /** The bundled official forms, filled in from the deal. */
    static boolean official(String k) {
        return !officialBroken && appContext != null && OfficialForms.has(appContext, k);
    }

    /** Builds the PDF page by page in pack order: the app's own forms and the filled-in official ones. */
    private static void makeWithOfficial(Context c, File out, String pack, List<String> items, Data x, boolean blank) throws Exception {
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(c.getApplicationContext());
        com.tom_roush.pdfbox.pdmodel.PDDocument dest = new com.tom_roush.pdfbox.pdmodel.PDDocument();
        com.tom_roush.pdfbox.multipdf.PDFMergerUtility merger = new com.tom_roush.pdfbox.multipdf.PDFMergerUtility();
        List<com.tom_roush.pdfbox.pdmodel.PDDocument> open = new ArrayList<>();
        File tmp = new File(dir(c), "part.pdf");
        try {
            if (pack != null) {
                P cov = new P();
                cov.blank = blank;
                cover(cov, x, pack, items);
                open.add(append(merger, dest, cov, tmp));
            }
            java.util.Set<String> printed = new java.util.HashSet<>();
            for (String k : items) {
                if (blank && madeFromDeal(k)) continue;
                if (Papers.spot(k)) {
                    // Page for page as it was added. One PDF that holds several papers prints once.
                    JSONObject own = Papers.of(x.d, k);
                    if (own == null || !printed.add(own.optString("id"))) continue;
                    com.tom_roush.pdfbox.pdmodel.PDDocument o = com.tom_roush.pdfbox.pdmodel.PDDocument.load(Papers.file(c, own.optString("id")));
                    open.add(o);
                    merger.appendDocument(dest, o);
                } else if (official(k)) {
                    com.tom_roush.pdfbox.pdmodel.PDDocument o = OfficialForms.fill(c, k, x, blank);
                    open.add(o);
                    merger.appendDocument(dest, o);
                } else if (!isOfficial(k)) {
                    P p = new P();
                    p.blank = blank;
                    draw(p, x, k);
                    open.add(append(merger, dest, p, tmp));
                }
            }
            dest.save(out);
        } finally {
            dest.close();
            for (com.tom_roush.pdfbox.pdmodel.PDDocument o : open) {
                try { o.close(); } catch (Exception ignored) { }
            }
            tmp.delete();
        }
    }

    private static int part;

    private static com.tom_roush.pdfbox.pdmodel.PDDocument append(com.tom_roush.pdfbox.multipdf.PDFMergerUtility merger,
            com.tom_roush.pdfbox.pdmodel.PDDocument dest, P p, File tmp) throws Exception {
        File f = new File(tmp.getParentFile(), "part-" + (part++) + ".pdf");
        p.writeTo(f);
        com.tom_roush.pdfbox.pdmodel.PDDocument d = com.tom_roush.pdfbox.pdmodel.PDDocument.load(f);
        merger.appendDocument(dest, d);
        f.deleteOnExit();
        return d;
    }

    /** A form made from a car alone (purchase order, window notice). */
    static File forCar(Context c, String key, Db.Vehicle v, Prefs prefs) throws Exception {
        return make(c, key, null, v, null, prefs);
    }

    /** A form or pack with nothing filled in, to print and fill by hand. */
    static File blank(Context c, String key, Prefs prefs) throws Exception {
        Db.Deal d = new Db.Deal();
        d.dealNo = "";
        d.date = "";
        Packs.Pack k = isPack(key) ? pack(key, null, null, prefs) : null;
        if (CONTRACT.equals(key) || SCHEDULE.equals(key)) d.type = "bhph";
        else if (k != null && !k.type().isEmpty()) d.type = k.type();
        Db.Vehicle v = new Db.Vehicle();
        v.warranty = "as_is";
        if (BRAND_ACK.equals(key) || BRAND_SIGN.equals(key) || (k != null && k.brand())) v.brand = "rebuilt";
        return make(c, key, d, v, new Db.Customer(), prefs, true);
    }

    /** True when this deal can use the form. Same rules as applies() in web/js/forms.js; blank forms always print. */
    static boolean applies(String k, Data x) {
        // An odometer disclosure is only asked for when the car needs one, but one that was added prints. The deal screen
        // (x.spots) shows its spot for every car.
        if (Papers.spot(k)) return x.d != null && !x.blank && (!OWN_ODO.equals(k) || x.spots || Papers.of(x.d, k) != null || applies(ODOMETER, x));
        if (x.blank) return true;
        Db.Deal d = x.d;
        int sale = year(d == null || Fmt.empty(d.date) ? Fmt.today() : d.date);
        switch (k) {
            case CONTRACT: case SCHEDULE: return d != null && "bhph".equals(d.type);
            case CASH_BOS: case PURCHASE_AGREEMENT: return d != null && "cash".equals(d.type);
            case TX_REPO: return "repo".equals(x.v.get("source"));
            case BRAND_SIGN: return x.v.rebuilt();
            case BRAND_ACK: case TX_REBUILT: return x.v.branded();
            // A buyer taking the car out of Texas, or another dealer, doesn't title it here.
            case TX_130U: return d == null || (!"wholesale".equals(d.type) && !"out_of_state".equals(d.get("tax_status")));
            case TX_POA_CO: return x.co != null;
            case PAYOFF: return d != null && d.tradePayoff > 0;
            case ODOMETER: return Compliance.odometerNeeded(x.v.year, sale);
            case ODOMETER_TRADE: return x.trade() && Compliance.odometerNeeded(x.tradeYear(), sale);
            // The plain VTR-271 can't assign a title that needs an odometer statement (2011 and newer).
            case TX_POA_TRADE: return x.trade() && x.tradeYear() > 0 && !Compliance.odometerNeeded(x.tradeYear(), sale);
            case TRADE_EQUITY: return x.trade() && d.financed();
            case TX_VTN_TRADE: return x.trade();
            case TX_14312: return d != null && "out_of_state".equals(d.get("tax_status"));
            case TX_14313: return d != null && ("wholesale".equals(d.type) || "resale".equals(d.get("tax_status")));
            case TX_SALVAGE_ACK: return "salvage".equals(x.v.brand);
            case "tx_survivor": case COSIGNER_NOTICE: return x.co != null;
            default: return true;
        }
    }

    static int year(String iso) {
        return (int) Fmt.parse(iso.length() < 4 ? "" : iso.substring(0, 4));
    }

    /**
     * The pack's forms for this deal, in order: leaves out what the deal doesn't need and adds what it can't go without.
     * Same rules as packItems() in web/js/forms.js.
     */
    static List<String> packItems(List<String> items, boolean mine, Data x) {
        boolean cash = !x.blank && x.d != null && "cash".equals(x.d.type);
        java.util.LinkedHashSet<String> each = new java.util.LinkedHashSet<>();
        for (String k : items) {
            // On a cash deal those are the dealership's own PDFs, also in a pack from before there were spots for them.
            if (!mine && cash && BILL_OF_SALE.equals(k)) {
                each.add(OWN_BOS);
                each.add(OWN_MVPA);
            } else {
                each.add(k);
            }
        }
        List<String> l = new ArrayList<>(each);
        if (x.blank) {
            // The co-buyer's and the trade's power of attorney are the same empty page as the buyer's.
            if (l.contains(TX_POA)) {
                l.remove(TX_POA_CO);
                l.remove(TX_POA_TRADE);
            }
            return usable(l, x);
        }
        // A pack someone made prints what they picked, nothing added.
        if (mine) return usable(l, x);
        Db.Deal d = x.d;
        boolean trade = x.trade();
        if (trade && (l.contains(ODOMETER) || l.contains(OWN_ODO)) && !l.contains(ODOMETER_TRADE)) l.add(Math.max(l.indexOf(ODOMETER), l.indexOf(OWN_ODO)) + 1, ODOMETER_TRADE);
        // A rebuilt, salvage or flood title needs the buyer's signed disclosure (43 TAC 215.160).
        if (x.v.branded() && !l.contains(BRAND_ACK)) {
            int at = Math.max(Math.max(l.indexOf(BILL_OF_SALE), l.indexOf(PURCHASE_AGREEMENT)), l.indexOf(OWN_MVPA));
            l.add(at < 0 ? Math.min(1, l.size()) : at + 1, BRAND_ACK);
        }
        if (d != null) {
            // Papers this deal can't go without, added at the end when the pack doesn't have them.
            boolean fin = d.financed(), ws = "wholesale".equals(d.type);
            must(l, !ws, BUYERS_GUIDE);
            if (cash ? !l.contains(CASH_BOS) && !l.contains(OWN_BOS) : !l.contains(BILL_OF_SALE)) l.add(0, cash ? OWN_BOS : BILL_OF_SALE);
            must(l, cash && !l.contains(PURCHASE_AGREEMENT), OWN_MVPA);
            must(l, !ws && !l.contains(ODOMETER), cash ? OWN_ODO : ODOMETER);
            must(l, !ws, TX_130U);
            must(l, fin, CREDIT_APP);
            must(l, "bhph".equals(d.type), CONTRACT);
            must(l, fin, PRIVACY);
            must(l, d.gap > 0 || d.serviceContract > 0, PRODUCTS);
            must(l, trade, ODOMETER_TRADE);
            must(l, d.tradePayoff > 0, PAYOFF);
            must(l, "repo".equals(x.v.get("source")), TX_REPO);
            must(l, ws, TX_14313);
            must(l, !ws && "out_of_state".equals(d.get("tax_status")), TX_14312);
            must(l, "salvage".equals(x.v.brand), TX_SALVAGE_ACK);
            if (trade && fin && !l.contains(TRADE_EQUITY)) {
                int at = l.indexOf(CONTRACT);
                l.add(at < 0 ? l.size() : at, TRADE_EQUITY);
            }
            // Money was recorded at the sale, so the buyer gets a receipt for it.
            if (!l.contains(RECEIPT) && !l.contains(CASH_BOS) && !l.contains(OWN_BOS) && receivedAtSale(x) > 0) l.add(RECEIPT);
            // A deal with nothing paid at signing needs no receipt.
            if (receiptAmount(x) <= 0) l.remove(RECEIPT);
        }
        return usable(l, x);
    }

    private static List<String> usable(List<String> l, Data x) {
        List<String> out = new ArrayList<>();
        for (String k : l) if (applies(k, x)) out.add(k);
        return out;
    }

    private static void must(List<String> l, boolean needed, String k) {
        if (needed && !l.contains(k)) l.add(k);
    }

    static void draw(P p, Data x, String key) {
        switch (key) {
            case BUYERS_GUIDE: buyersGuide(p, x); break;
            case BILL_OF_SALE: billOfSale(p, x); break;
            case CASH_BOS: cashBillOfSale(p, x); break;
            case PURCHASE_AGREEMENT: purchaseAgreement(p, x); break;
            case ODOMETER: odometer(p, x, false); break;
            case ODOMETER_TRADE: odometer(p, x, true); break;
            case CONTRACT: contract(p, x); break;
            case SCHEDULE: schedule(p, x); break;
            case TITLE_WORKSHEET: titleWorksheet(p, x); break;
            case RECAP: recap(p, x); break;
            case WE_OWE: weOwe(p, x); break;
            case INSURANCE: insurance(p, x); break;
            case AIRBAG: airbag(p, x); break;
            case CONTACT: contact(p, x); break;
            case PRODUCTS: products(p, x); break;
            case AS_IS: asIs(p, x); break;
            case BRAND_ACK: brandAck(p, x); break;
            case BRAND_SIGN: brandSign(p, x); break;
            case PURCHASE_ORDER: purchaseOrder(p, x); break;
            case RECEIPT: receipt(p, x); break;
            case PAYOFF: payoff(p, x); break;
            case PRIVACY: privacy(p, x); break;
            case CREDIT_APP: creditApp(p, x); break;
            case CREDIT_DENIAL: creditDenial(p, x); break;
            case COSIGNER_NOTICE: cosignerNotice(p); break;
            case TRADE_EQUITY: tradeEquity(p, x); break;
            default: break;
        }
    }

    /** Buyers Guide for a car on the lot, before there's a deal. */
    static File buyersGuide(Context c, Db.Vehicle v, Prefs prefs) throws Exception {
        return make(c, BUYERS_GUIDE, null, v, null, prefs);
    }

    private static String safe(String s) {
        String t = Fmt.nz(s).replaceAll("[^A-Za-z0-9-]", "");
        return t.isEmpty() ? "new" : t;
    }

    // ---------- What the documents are filled from ----------

    static final class Data {
        final Db.Deal d;
        final Db.Vehicle v;
        final Db.Customer c;
        final Prefs p;
        final Finance.Input in;
        final Finance.Result r;
        /** The second buyer on the deal, or null. */
        Db.Customer co;
        /** Printed with nothing filled in, to complete by hand. */
        boolean blank;
        /** For showing a pack on the deal screen: every spot for the dealership's own PDFs, needed or not. */
        boolean spots;
        /** Money recorded on the deal, in the website's terms. */
        List<org.json.JSONObject> pays = new ArrayList<>();

        Data(Db.Deal d, Db.Vehicle v, Db.Customer c, Prefs p) {
            this.d = d;
            this.v = v == null ? new Db.Vehicle() : v;
            this.c = c == null ? new Db.Customer() : c;
            this.p = p;
            if (d != null) {
                in = Finance.input(d);
                in.term = Math.max(1, d.term);
                r = Finance.desk(in);
            } else {
                in = null;
                r = null;
            }
        }

        /** The dealership's name in a heading or a sentence: a line to write on until it's in Settings. */
        String dealer() { return Fmt.empty(p.dealerName()) ? "______________________________" : p.dealerName(); }

        String footer(String what) {
            return (Fmt.empty(p.dealerName()) ? "" : p.dealerName() + "  ·  ") + (Fmt.empty(dealNo()) ? "" : "Deal #" + dealNo() + "  ·  ") + what;
        }

        String dealNo() { return d == null ? "" : d.dealNo; }
        String date() { return d == null ? Fmt.nice(Fmt.today()) : Fmt.nice(d.date); }

        private static String fullName(Db.Customer c) {
            if (c.business() && !Fmt.empty(c.get("company"))) return c.get("company");
            return (Fmt.nz(c.first) + " " + Fmt.nz(c.middle) + " " + Fmt.nz(c.last)).trim().replaceAll("\\s+", " ");
        }

        String buyerName() {
            return fullName(c);
        }

        String cobuyerName() {
            return co == null ? "" : fullName(co);
        }

        String cobuyerAddress() {
            return co == null ? "" : address(co);
        }

        /** What goes to the state and county. */
        double govFees() {
            return d == null ? 0 : Finance.govFees(d);
        }

        /** Same as hasTrade() on the website: a year of 0 or a description of "0" is not a trade-in. */
        boolean trade() {
            return d != null && (!tradeWords(d).isEmpty() || !Fmt.empty(d.get("trade_vin")) || d.tradeAllowance > 0 || tradeYear() > 0 || !Fmt.empty(d.get("trade_make")));
        }

        int tradeYear() {
            return d == null ? 0 : (int) d.num("trade_year");
        }

        private static String tradeWords(Db.Deal d) {
            return "0".equals(Fmt.nz(d.tradeDesc).trim()) ? "" : Fmt.nz(d.tradeDesc).trim();
        }

        /** A deal detail the phone has no column for; empty on a blank form. */
        String deal(String key) {
            return d == null ? "" : d.get(key);
        }

        /** An amount as money, or nothing when there's none. */
        String cash(Db.Rec r, String key) {
            double n = r == null ? 0 : r.num(key);
            return n > 0 ? Fmt.money(n) : "";
        }

        String tradeName() {
            return d == null ? "" : tradeName(d);
        }

        static String tradeName(Db.Deal d) {
            String n = (d.get("trade_year").equals("0") ? "" : d.get("trade_year")) + " " + d.get("trade_make") + " " + d.get("trade_model");
            n = n.trim().replaceAll("\\s+", " ");
            return n.isEmpty() ? tradeWords(d) : n;
        }

        String buyerCity() {
            return city(c);
        }

        private static String city(Db.Customer c) {
            StringBuilder b = new StringBuilder();
            if (!Fmt.empty(c.city)) b.append(c.city);
            if (!Fmt.empty(c.state)) b.append(b.length() > 0 ? ", " : "").append(c.state);
            if (!Fmt.empty(c.zip)) b.append(' ').append(c.zip);
            return b.toString().trim();
        }

        String cobuyerCity() {
            return co == null ? "" : city(co);
        }

        String buyerAddress() {
            return address(c);
        }

        private static String address(Db.Customer c) {
            String a = Fmt.nz(c.street);
            String city = city(c);
            return (a + (a.isEmpty() || city.isEmpty() ? "" : ", ") + city).trim();
        }

        String dealerAddress() {
            String a = p.street();
            // Only the state is set on a new install, and that's no address.
            String city = Fmt.empty(a) && Fmt.empty(p.city()) && Fmt.empty(p.zip()) ? "" : p.cityLine();
            return (a + (a.isEmpty() || city.isEmpty() ? "" : ", ") + city).trim();
        }

        /** Both buyers when there are two. */
        String buyers() {
            return buyerName() + (buyerName().isEmpty() || cobuyerName().isEmpty() ? "" : " and ") + cobuyerName();
        }

        String tradeMiles() {
            return d != null && d.num("trade_miles") > 0 ? String.format(Locale.US, "%,d", (long) d.num("trade_miles")) : "";
        }

        String miles() {
            return v.miles > 0 ? String.format(Locale.US, "%,d", v.miles) : "";
        }

        String yearStr() {
            return v.year > 0 ? String.valueOf(v.year) : "";
        }

        String freq() {
            return d == null ? "" : Finance.freqLabel(d.frequency).toLowerCase(Locale.US);
        }

        String firstDue() {
            return d == null || Fmt.empty(d.firstDue) ? Compliance.firstDue(d == null || Fmt.empty(d.date) ? Fmt.today() : d.date, d == null ? "" : d.frequency) : d.firstDue;
        }
    }

    /**
     * Notices whose words are set by law. Don't reword them. The same texts as LEGAL in web/js/forms.js, which names the
     * sources; WebRulesTest compares the two.
     */
    static final class Legal {
        static final String DOC_FEE = "A DOCUMENTARY FEE IS NOT AN OFFICIAL FEE. A DOCUMENTARY FEE IS NOT REQUIRED BY LAW, BUT MAY BE CHARGED TO BUYERS FOR HANDLING DOCUMENTS RELATING TO THE SALE. A DOCUMENTARY FEE MAY NOT EXCEED A REASONABLE AMOUNT AGREED TO BY THE PARTIES. THIS NOTICE IS REQUIRED BY LAW.";
        static final String BUYERS_GUIDE = "The information you see on the window form for this vehicle is part of this contract. Information on the window form overrides any contrary provisions in the contract of sale.";
        static final String HOLDER = "ANY HOLDER OF THIS CONSUMER CREDIT CONTRACT IS SUBJECT TO ALL CLAIMS AND DEFENSES WHICH THE DEBTOR COULD ASSERT AGAINST THE SELLER OF GOODS OR SERVICES OBTAINED PURSUANT HERETO OR WITH THE PROCEEDS HEREOF. RECOVERY HEREUNDER BY THE DEBTOR SHALL NOT EXCEED AMOUNTS PAID BY THE DEBTOR HEREUNDER.";
        static final String TO_BUYER = "NOTICE TO THE BUYER--DO NOT SIGN THIS CONTRACT BEFORE YOU READ IT OR IF IT CONTAINS ANY BLANK SPACES. YOU ARE ENTITLED TO A COPY OF THE CONTRACT YOU SIGN. UNDER THE LAW YOU HAVE THE RIGHT TO PAY OFF IN ADVANCE THE FULL AMOUNT DUE AND UNDER CERTAIN CONDITIONS MAY OBTAIN A PARTIAL REFUND OF THE FINANCE CHARGE. KEEP THIS CONTRACT TO PROTECT YOUR LEGAL RIGHTS.";
        static final String NO_LIABILITY = "THIS CONTRACT DOES NOT INCLUDE INSURANCE COVERAGE FOR PERSONAL LIABILITY AND PROPERTY DAMAGE CAUSED TO OTHERS.";
        static final String COPY = "I AGREE TO THE TERMS OF THIS CONTRACT. WHEN I SIGN THE CONTRACT, I WILL RECEIVE THE COMPLETED CONTRACT. IF NOT, I UNDERSTAND THAT A COPY WILL BE MAILED TO ME WITHIN A REASONABLE TIME.";
        static final String OCCC = "The Office of Consumer Credit Commissioner (OCCC) is a state agency, and it enforces certain laws that apply to this contract. If a complaint or question cannot be resolved by contacting the creditor, consumers can contact the OCCC to file a complaint or ask a general credit-related question. OCCC address: 2601 N. Lamar Blvd., Austin, Texas 78705. Phone: (800) 538-1579. Fax: (512) 936-7610. Website: occc.texas.gov. E-mail: consumer.complaints@occc.texas.gov.";
        static final String COSIGNER = "You are being asked to guarantee this debt. Think carefully before you do. If the borrower doesn't pay the debt, you will have to. Be sure you can afford to pay if you have to, and that you want to accept this responsibility.\n\nYou may have to pay up to the full amount of the debt if the borrower does not pay. You may also have to pay late fees or collection costs, which increase this amount.\n\nThe creditor can collect this debt from you without first trying to collect from the borrower. The creditor can use the same collection methods against you that can be used against the borrower, such as suing you, garnishing your wages, etc. If this debt is ever in default, that fact may become a part of your credit record.\n\nThis notice is not the contract that makes you liable for the debt.";
        static final String ECOA = "The federal Equal Credit Opportunity Act prohibits creditors from discriminating against credit applicants on the basis of race, color, religion, national origin, sex, marital status, age (provided the applicant has the capacity to enter into a binding contract); because all or part of the applicant's income derives from any public assistance program; or because the applicant has in good faith exercised any right under the Consumer Credit Protection Act. The federal agency that administers compliance with this law concerning this creditor is the Federal Trade Commission, Consumer Response Center, 600 Pennsylvania Avenue NW, Washington, DC 20580.";
        static final String DENIAL_REPORT = "Our credit decision was based in whole or in part on information obtained in a report from the consumer reporting agency listed below. You have a right under the Fair Credit Reporting Act to know the information contained in your credit file at the consumer reporting agency. The reporting agency played no part in our decision and is unable to supply specific reasons why we have denied credit to you. You also have a right to a free copy of your report from the reporting agency, if you request it no later than 60 days after you receive this notice. In addition, if you find that any information contained in the report you receive is inaccurate or incomplete, you have the right to dispute the matter with the reporting agency.";
        static final String DENIAL_SCORE = "We also obtained your credit score from the consumer reporting agency and used it in making our credit decision. Your credit score is a number that reflects the information in your consumer report. Your credit score can change, depending on how the information in your consumer report changes.";
        static final String DENIAL_OUTSIDE = "Our credit decision was based in whole or in part on information obtained from an affiliate or from an outside source other than a consumer reporting agency. Under the Fair Credit Reporting Act, you have the right to make a written request, no later than 60 days after you receive this notice, for disclosure of the nature of this information.";
        static final String EQUITY = "If the EQUITY amount is NEGATIVE, the value the retail seller is offering you for your trade-in motor vehicle is less than what you currently owe on your trade-in. The amount of negative equity may be further reduced by the amount of any cash down payment and manufacturer's rebate and may be included in the amount financed under your retail installment contract as an itemized charge.";
    }

    // ---------- Buyers Guide (16 CFR Part 455) ----------

    static void buyersGuide(P p, Data x) {
        p.footer = null;
        p.newPage();
        p.text("BUYERS GUIDE", 32, true);
        p.gap(4);
        p.flow(P.L, P.CW, 9.5f, "**IMPORTANT:** Spoken promises are difficult to enforce. Ask the dealer to put all promises in writing. Keep this form.");
        p.gap(6);
        p.boxes(new String[]{"VEHICLE MAKE", "MODEL", "YEAR", "VEHICLE IDENTIFICATION NUMBER (VIN)"},
                new String[]{x.v.make, x.v.model + (Fmt.empty(x.v.trim) ? "" : " " + x.v.trim), x.yearStr(), x.v.vin},
                new float[]{0.2f, 0.27f, 0.11f, 0.42f});
        p.boxes(new String[]{"DEALER STOCK NUMBER (Optional)"}, new String[]{x.v.stock}, new float[]{0.4f});
        p.gap(8);
        p.bar("WARRANTIES FOR THIS VEHICLE:");
        boolean implied = "implied".equals(x.v.warranty);
        if (implied) {
            p.check(true, 12, "**IMPLIED WARRANTIES ONLY**");
            p.indentFlow(10, "This means that the dealer does not make any specific promises to fix things that need repair when you buy the vehicle or after the time of sale. But, state law “implied warranties” may give you some rights to have the dealer take care of serious problems that were not apparent when you bought the vehicle.");
        } else {
            p.check(true, 13, "**AS IS – NO DEALER WARRANTY**");
            p.indentFlow(10.5f, "**THE DEALER DOES NOT PROVIDE A WARRANTY FOR ANY REPAIRS AFTER SALE.**");
        }
        p.gap(6);
        p.check(false, 13, "**DEALER WARRANTY**");
        p.indentCheck(false, 9.5f, "**FULL WARRANTY.**");
        p.indentCheck(false, 9.5f, "**LIMITED WARRANTY.** The dealer will pay ____% of the labor and ____% of the parts for the covered systems that fail during the warranty period. Ask the dealer for a copy of the warranty, and for any documents that explain warranty coverage, exclusions, and the dealer’s repair obligations. Implied warranties under your state’s laws may give you additional rights.");
        p.boxes(new String[]{"SYSTEMS COVERED:", "DURATION:"}, new String[]{"", ""}, new float[]{0.6f, 0.4f});
        p.gap(8);
        p.bar("NON-DEALER WARRANTIES FOR THIS VEHICLE:");
        p.check(false, 9.5f, "**MANUFACTURER’S WARRANTY STILL APPLIES.** The manufacturer’s original warranty has not expired on some components of the vehicle.");
        p.check(false, 9.5f, "**MANUFACTURER’S USED VEHICLE WARRANTY APPLIES.**");
        p.check(false, 9.5f, "**OTHER USED VEHICLE WARRANTY APPLIES.**");
        p.indentFlow(9, "Ask the dealer for a copy of the warranty document and an explanation of warranty coverage, exclusions, and repair obligations.");
        p.gap(4);
        p.check(x.p.serviceContracts() || (x.d != null && x.d.serviceContract > 0), 9.5f, "**SERVICE CONTRACT.** A service contract on this vehicle is available for an extra charge. Ask for details about coverage, deductible, price, and exclusions. If you buy a service contract within 90 days of your purchase of this vehicle, implied warranties under your state’s laws may give you additional rights.");
        p.gap(8);
        p.flow(P.L, P.CW, 10, "**ASK THE DEALER IF YOUR MECHANIC CAN INSPECT THE VEHICLE ON OR OFF THE LOT.**");
        p.gap(5);
        p.flow(P.L, P.CW, 9.5f, "**OBTAIN A VEHICLE HISTORY REPORT AND CHECK FOR OPEN SAFETY RECALLS.** For information on how to obtain a vehicle history report, visit ftc.gov/usedcars. To check for open safety recalls, visit safercar.gov. You will need the vehicle identification number (VIN) shown above to make the best use of the resources on these sites.");
        p.gap(5);
        p.flow(P.L, P.CW, 9.5f, "**SEE OTHER SIDE** for important additional information, including a list of major defects that may occur in used motor vehicles.");
        p.gap(5);
        p.flow(P.L, P.CW, 9.5f, "**Si el concesionario gestiona la venta en español, pídale una copia de la Guía del Comprador en español.**");

        // Back side
        p.newPage();
        p.flow(P.L, P.CW, 11, "**Here is a list of some major defects that may occur in used vehicles.**");
        p.gap(6);
        String[][] left = {
                {"Frame & Body", "Frame-cracks, corrective welds, or rusted through", "Dog tracks—bent or twisted frame"},
                {"Engine", "Oil leakage, excluding normal seepage", "Cracked block or head", "Belts missing or inoperable",
                        "Knocks or misses related to camshaft lifters and push rods", "Abnormal exhaust discharge"},
                {"Transmission & Drive Shaft", "Improper fluid level or leakage, excluding normal seepage",
                        "Cracked or damaged case which is visible", "Abnormal noise or vibration caused by faulty transmission or drive shaft",
                        "Improper shifting or functioning in any gear", "Manual clutch slips or chatters"},
                {"Differential", "Improper fluid level or leakage, excluding normal seepage", "Cracked or damaged housing which is visible",
                        "Abnormal noise or vibration caused by faulty differential"},
                {"Cooling System", "Leakage including radiator", "Improperly functioning water pump"},
                {"Electrical System", "Battery leakage", "Improperly functioning alternator, generator, battery, or starter"},
                {"Fuel System", "Visible leakage"},
                {"Inoperable Accessories", "Gauges or warning devices", "Air conditioner", "Heater & Defroster"}};
        String[][] right = {
                {"Brake System", "Failure warning light broken", "Pedal not firm under pressure (DOT spec.)",
                        "Not enough pedal reserve (DOT spec.)", "Does not stop vehicle in straight line (DOT spec.)", "Hoses damaged",
                        "Drum or rotor too thin (Mfgr. Specs)", "Lining or pad thickness less than 1/32 inch",
                        "Power unit not operating or leaking", "Structural or mechanical parts damaged"},
                {"Air Bags"},
                {"Steering System", "Too much free play at steering wheel (DOT specs.)", "Free play in linkage more than 1/4 inch",
                        "Steering gear binds or jams", "Front wheels aligned incorrectly (DOT specs.)", "Power unit belts cracked or slipping",
                        "Power unit fluid level improper"},
                {"Suspension System", "Ball joint seals damaged", "Structural parts bent or damaged", "Stabilizer bar disconnected",
                        "Spring broken", "Shock absorber mounting loose", "Rubber bushings damaged or missing", "Radius rod damaged or missing",
                        "Shock absorber leaking or functioning improperly"},
                {"Tires", "Tread depth less than 2/32 inch", "Sizes mismatched", "Visible damage"},
                {"Wheels", "Visible cracks, damage or repairs", "Mounting bolts loose or missing"},
                {"Exhaust System", "Leakage", "Catalytic Converter"}};
        float top = p.y;
        float colW = (P.CW - 20) / 2f;
        defectColumn(p, left, P.L, colW);
        float yl = p.y;
        p.y = top;
        defectColumn(p, right, P.L + colW + 20, colW);
        p.y = Math.max(yl, p.y) + 10;
        p.boxes(new String[]{"DEALER NAME", "ADDRESS"}, new String[]{x.p.dealerName(), x.dealerAddress()}, new float[]{0.4f, 0.6f});
        p.boxes(new String[]{"TELEPHONE", "EMAIL"}, new String[]{x.p.phone(), x.p.email()}, new float[]{0.4f, 0.6f});
        String complaints = Fmt.empty(x.p.complaints()) ? "" : x.p.complaints();
        // The buyer's copy may have a signature line here, with exactly these words (16 CFR 455.2(f)).
        if (buyerCopy(x)) p.boxes(new String[]{"FOR COMPLAINTS AFTER SALE, CONTACT:", "I hereby acknowledge receipt of the Buyers Guide at the closing of this sale."}, new String[]{complaints, ""}, new float[]{0.44f, 0.56f});
        else p.boxes(new String[]{"FOR COMPLAINTS AFTER SALE, CONTACT:"}, new String[]{complaints}, new float[]{1f});
        p.gap(8);
        p.flow(P.L, P.CW, 9.5f, "**IMPORTANT:** The information on this form is part of any contract to buy this vehicle. Removal of this label before consumer purchase (except for purpose of test-driving) violates federal law (16 C.F.R. 455).");
    }

    private static void defectColumn(P p, String[][] groups, float x, float w) {
        for (String[] g : groups) {
            p.flow(x, w, 9.5f, "**" + g[0] + "**");
            for (int i = 1; i < g.length; i++) p.flow(x + 8, w - 8, 8.5f, g[i]);
            p.gap(3);
        }
    }

    // ---------- Buyer's order and bill of sale ----------

    static void billOfSale(P p, Data x) {
        p.footer = x.footer("Buyer's order and bill of sale");
        p.newPage();
        dealerHeader(p, x, "BUYER'S ORDER AND BILL OF SALE");
        p.bar("BUYER");
        buyerBoxes(p, x);
        p.gap(6);
        p.bar("VEHICLE");
        vehicleBoxes(p, x);
        if (x.v.branded()) p.boxes(new String[]{"TITLE BRAND"}, new String[]{brandName(x.v.brand)}, new float[]{1f});
        tradeBoxes(p, x);
        p.gap(6);
        p.bar("PRICE AND PAYMENT");
        priceRows(p, x);
        p.gap(8);
        if (x.d.docFee > 0) {
            p.flow(P.L, P.CW, 9, "**" + Legal.DOC_FEE + "**");
            p.gap(5);
        }
        p.flow(P.L, P.CW, 9, warrantyLine(x));
        p.gap(5);
        // A dealer buying at wholesale gets no Buyers Guide.
        if (!"wholesale".equals(x.d.type)) {
            p.flow(P.L, P.CW, 9, "**" + Legal.BUYERS_GUIDE + "**");
            p.gap(5);
            p.flow(P.L, P.CW, 9, "I hereby acknowledge receipt of the Buyers Guide at the closing of this sale.");
        }
        p.gap(4);
        p.signatures("Buyer", "Date", "Co-buyer", "Date");
        p.signatures("Dealer representative", "Date", "Printed name and title", "");
    }

    private static void buyerBoxes(P p, Data x) {
        p.boxes(new String[]{"BUYER NAME", "PHONE", "EMAIL"}, new String[]{x.buyerName(), x.c.phone, x.c.email}, new float[]{0.45f, 0.22f, 0.33f});
        p.boxes(new String[]{"ADDRESS", "DRIVER LICENSE # / STATE"},
                new String[]{x.buyerAddress(), (Fmt.nz(x.c.dlNumber) + (Fmt.empty(x.c.dlState) ? "" : " / " + x.c.dlState)).trim()},
                new float[]{0.65f, 0.35f});
        p.boxes(new String[]{"CO-BUYER NAME", "CO-BUYER ADDRESS"}, new String[]{x.cobuyerName(), x.cobuyerAddress()}, new float[]{0.45f, 0.55f});
    }

    private static void tradeBoxes(P p, Data x) {
        if (x.trade()) {
            p.gap(6);
            p.bar("TRADE-IN");
            p.boxes(new String[]{"TRADE-IN (YEAR, MAKE, MODEL)", "ALLOWANCE", "PAYOFF"},
                    new String[]{x.tradeName(), Fmt.money(x.d.tradeAllowance), Fmt.money(x.d.tradePayoff)}, new float[]{0.56f, 0.22f, 0.22f});
            if (!Fmt.empty(x.d.get("trade_vin"))) p.boxes(new String[]{"TRADE-IN VIN", "TRADE-IN MILES"}, new String[]{x.d.get("trade_vin"), x.tradeMiles()}, new float[]{0.7f, 0.3f});
        }
    }

    /** The price, line by line, down to what is due. */
    private static void priceRows(P p, Data x) {
        if (p.snug > 1) p.columns();
        Finance.Result r = x.r;
        p.money("Cash price of vehicle", x.d.price);
        if (x.d.docFee > 0) p.money("Documentary fee", x.d.docFee);
        p.money(salesTaxLine(x), r.salesTax);
        if (r.inventoryTax > 0) p.money("Dealer's inventory tax (" + Fmt.rate(Math.round(x.in.invTaxRate * 10000) / 10000.0) + "%)", r.inventoryTax);
        feeLines(p, x, "Title, license and registration fees");
        if (x.d.serviceContract > 0) p.money("Service contract", x.d.serviceContract);
        if (x.d.gap > 0) p.money("GAP", x.d.gap);
        if (x.d.otherFees > 0) p.money("Other fees", x.d.otherFees);
        p.moneyBold("Total cash price", r.totalCashPrice);
        if (r.negativeEquity > 0) p.money("Plus trade-in payoff above allowance", r.negativeEquity);
        if (x.d.tradeAllowance > 0) p.money("Less net trade-in (allowance minus payoff)", -Math.max(0, x.d.tradeAllowance - x.d.tradePayoff));
        if (x.d.cashDown > 0) p.money("Less cash down payment", -x.d.cashDown);
        double balance = Math.max(0, r.amountFinanced);
        if (x.d.financed()) {
            p.moneyBold("Unpaid balance to be financed", balance);
            String how = "bhph".equals(x.d.type) ? "Financed by the dealer under a separate retail installment contract."
                    : "Financed through " + (Fmt.empty(x.d.lender) ? "a lender" : x.d.lender) + " under a separate contract.";
            p.gap(2);
            p.flow(P.L, P.CW, 9, how);
        } else {
            if (x.r != null && x.r.amountFinanced < -0.004) p.moneyBold("Due from the dealer to the buyer", -x.r.amountFinanced);
            else p.moneyBold("Balance due at signing", balance);
        }
        p.columnsEnd();
    }

    /** The buyer's own copy of the Buyers Guide, not the one for the window. */
    static boolean buyerCopy(Data x) {
        return !x.blank && x.d != null && !"wholesale".equals(x.d.type);
    }

    // ---------- Cash deal: bill of sale and purchase agreement ----------
    // Dealer Desk's own papers. The sources are named beside F.cash_bos in web/js/forms.js, and the agreement's words are in
    // assets/forms/agreement.json, the same file the website prints from.

    /** How tight a page has to be drawn to stay one page: long names, a trade and every fee together need more room. */
    private static int snugFor(Data x, boolean billOfSale) {
        for (int snug = 0; snug < 2; snug++) {
            final int[] pages = {0};
            P m = new P() {
                @Override
                void newPage() {
                    if (cv == null) cv = new Canvas(android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ALPHA_8));
                    pages[0]++;
                    y = 42;
                }

                @Override
                boolean need(float h) {
                    if (cv != null && y + h <= BOTTOM) return false;
                    newPage();
                    return true;
                }
            };
            m.blank = x.blank;
            m.snug = snug;
            m.newPage();
            if (billOfSale) billOfSaleBody(m, x);
            else agreementFront(m, x);
            m.doc.close();
            if (pages[0] == 1) return snug;
        }
        return 2;
    }

    static void cashBillOfSale(P p, Data x) {
        p.footer = x.footer("Bill of sale");
        p.newPage();
        p.snug = snugFor(x, true);
        billOfSaleBody(p, x);
        p.snug = 0;
    }

    private static void billOfSaleBody(P p, Data x) {
        dealerHeader(p, x, "BILL OF SALE");
        p.flow(P.L, P.CW, 10, "For the price below, the seller sells the vehicle described here to the buyer and transfers its title to the buyer on the date above.");
        p.gap(4);
        p.bar("SELLER (DEALER)");
        p.boxes(new String[]{"SELLER NAME", "SELLER ADDRESS", "DEALER LICENSE (GDN)"}, new String[]{x.p.dealerName(), x.dealerAddress(), x.p.license()}, new float[]{0.34f, 0.46f, 0.2f});
        p.gap(6);
        p.bar("BUYER");
        buyerBoxes(p, x);
        p.gap(6);
        p.bar("VEHICLE SOLD");
        vehicleBoxes(p, x);
        if (x.v.branded()) p.boxes(new String[]{"TITLE BRAND"}, new String[]{brandName(x.v.brand)}, new float[]{1f});
        tradeBoxes(p, x);
        p.gap(6);
        p.bar("PRICE AND PAYMENT");
        priceRows(p, x);
        p.gap(5);
        if (x.d.docFee > 0) {
            p.flow(P.L, P.CW, 8, "**" + Legal.DOC_FEE + "**");
            p.gap(3);
        }
        p.flow(P.L, P.CW, 9, "**Title:** The seller states that it has the right to sell this vehicle and that it is free of liens.");
        p.gap(3);
        p.flow(P.L, P.CW, 9, warrantyLine(x));
        p.signatures("Buyer", "Date", "Co-buyer", "Date");
        p.signatures("For the seller", "Date", "Printed name and title", "");
    }

    /** Whether this deal needs a part of the agreement. */
    private static boolean agreeWhen(String w, Data x) {
        boolean away = "out_of_state".equals(x.d.get("tax_status"));
        switch (w) {
            case "as_is": return !"implied".equals(x.v.warranty);
            case "implied": return "implied".equals(x.v.warranty);
            case "trade": return x.trade();
            case "brand": return x.v.branded();
            case "texas": return !away;
            case "out_of_state": return away;
            default: return true;
        }
    }

    static void purchaseAgreement(P p, Data x) {
        org.json.JSONObject words = OfficialForms.agreement();
        boolean co = x.co != null || x.blank;
        p.footer = x.footer("Purchase agreement  \u00B7  Page 1 of 3");
        p.newPage();
        p.snug = snugFor(x, false);
        agreementFront(p, x);
        p.snug = 0;
        p.pageInitials(co);
        int n = 0;
        for (int page = 2; page <= 3; page++) {
            p.footer = x.footer("Purchase agreement  \u00B7  Page " + page + " of 3");
            p.newPage();
            p.text("PURCHASE AGREEMENT", 10, true);
            p.flow(P.L, P.CW, 10, OfficialForms.join("  \u00B7  ", Fmt.empty(x.dealNo()) ? "" : "Deal #" + x.dealNo(), OfficialForms.join(" ", x.yearStr(), x.v.make, x.v.model), x.v.vin));
            p.gap(4);
            p.bar(page == 2 ? "TERMS" : "TERMS, CONTINUED");
            p.gap(2);
            org.json.JSONArray terms = words.optJSONArray("page" + page);
            for (int i = 0; i < terms.length(); i++) {
                org.json.JSONObject t = terms.optJSONObject(i);
                if (!agreeWhen(t.optString("when"), x)) continue;
                String s = "**" + ++n + ". " + t.optString("h") + ".** " + t.optString("t").replace("{brand}", brandName(x.v.brand));
                if (t.optBoolean("box")) p.box(10, s);
                else p.flow(P.L, P.CW, 10, s);
                p.gap(6);
            }
            if (page == 2) p.pageInitials(co);
        }
        p.bar("THE BUYER INITIALS EACH LINE");
        org.json.JSONArray lines = words.optJSONArray("initials");
        for (int i = 0; i < lines.length(); i++) if (agreeWhen(lines.optJSONObject(i).optString("when"), x)) p.initials(lines.optJSONObject(i).optString("t"), co);
        p.gap(6);
        p.bar("SIGNATURES");
        p.flow(P.L, P.CW, 10, "**" + words.optString("sign") + "**");
        p.signatures("Buyer", "Date", "Co-buyer", "Date");
        p.signatures("For the Dealer", "Date", "Printed name and title", "");
    }

    private static void agreementFront(P p, Data x) {
        dealerHeader(p, x, "PURCHASE AGREEMENT");
        p.flow(P.L, P.CW, 9, OfficialForms.agreement().optString("intro"));
        p.gap(4);
        p.bar("BUYER");
        buyerBoxes(p, x);
        p.gap(5);
        p.bar("VEHICLE");
        vehicleBoxes(p, x);
        if (x.v.branded()) p.boxes(new String[]{"TITLE BRAND"}, new String[]{brandName(x.v.brand)}, new float[]{1f});
        tradeBoxes(p, x);
        p.gap(5);
        p.bar("PRICE AND PAYMENT");
        priceRows(p, x);
        p.gap(5);
        if (x.d.docFee > 0) {
            p.flow(P.L, P.CW, 8, "**" + Legal.DOC_FEE + "**");
            p.gap(3);
        }
        p.flow(P.L, P.CW, 8.5f, "**" + Legal.BUYERS_GUIDE + "**");
    }

    static String salesTaxLine(Data x) {
        String status = x.d.get("tax_status");
        if ("out_of_state".equals(status)) return "Sales tax (exempt: leaving Texas, Form 14-312)";
        if (x.in.taxExempt) return "Sales tax (exempt: resale, Form 14-313)";
        return "Sales tax (" + Fmt.rate(x.d.taxRate) + "% of " + Fmt.money(Math.max(0, x.d.price - x.d.tradeAllowance)) + (x.d.tradeAllowance > 0 ? ", price less trade-in" : "") + ")";
    }

    /** Each state fee by name when the deal has them, otherwise the one amount; then the lender's own fee. */
    private static void feeLines(P p, Data x, String one) {
        boolean named = false;
        for (String[] f : Finance.FEE_LINES) {
            if (f[2].isEmpty() || x.d.num(f[0]) <= 0) continue;
            p.money(f[1], x.d.num(f[0]));
            named = true;
        }
        if (!named && x.govFees() > 0) p.money(one, x.govFees());
        if (x.in.lenderFee > 0) p.money("Lender processing fee", x.in.lenderFee);
    }

    private static String warrantyLine(Data x) {
        if (x.d != null && "wholesale".equals(x.d.type)) return "**Sold as is, dealer to dealer:** The seller gives no warranty on this vehicle and the buyer will pay for any repairs after the sale.";
        if ("implied".equals(x.v.warranty)) {
            return "**Warranty:** The dealer gives no written warranty on this vehicle. Implied warranties under Texas law apply, as shown on the Buyers Guide.";
        }
        return "**Sold as is:** The dealer gives no warranty on this vehicle and the buyer will pay for any repairs after the sale, as shown on the Buyers Guide (\"As Is – No Dealer Warranty\").";
    }

    private static void dealerHeader(P p, Data x, String title) {
        p.need(70);
        float y0 = p.y;
        p.text(x.dealer(), 10, false);
        String a = x.dealerAddress();
        if (!a.isEmpty()) p.text(a, 10, false);
        String contact = (x.p.phone() + (Fmt.empty(x.p.phone()) || Fmt.empty(x.p.email()) ? "" : "  ·  ") + x.p.email()).trim();
        if (!contact.isEmpty()) p.text(contact, 10, false);
        if (!Fmt.empty(x.p.license())) p.text("Dealer license (GDN): " + x.p.license(), 10, false);
        float yl = p.y;
        p.y = y0;
        p.textRight(title, 12, true);
        if (!Fmt.empty(x.dealNo())) p.textRight("Deal #" + x.dealNo(), 10, false);
        p.textRight("Date: " + x.date(), 10, false);
        p.y = Math.max(yl, p.y) + 8;
    }

    private static void vehicleBoxes(P p, Data x) {
        p.boxes(new String[]{"YEAR", "MAKE", "MODEL", "BODY", "COLOR"},
                new String[]{x.yearStr(), x.v.make, x.v.model + (Fmt.empty(x.v.trim) ? "" : " " + x.v.trim), x.v.body, x.v.color},
                new float[]{0.1f, 0.2f, 0.3f, 0.2f, 0.2f});
        p.boxes(new String[]{"VEHICLE IDENTIFICATION NUMBER (VIN)", "STOCK #", "ODOMETER (MILES)"},
                new String[]{x.v.vin, x.v.stock, x.miles()}, new float[]{0.5f, 0.2f, 0.3f});
    }

    // ---------- Odometer disclosure (49 CFR 580) ----------

    static void odometer(P p, Data x, boolean trade) {
        String what = trade ? "Trade-in odometer disclosure" : "Odometer disclosure statement";
        p.footer = x.footer(what);
        p.newPage();
        p.text(trade ? "ODOMETER DISCLOSURE STATEMENT · TRADE-IN" : "ODOMETER DISCLOSURE STATEMENT", 18, true);
        p.gap(6);
        p.flow(P.L, P.CW, 10, "Federal law (and State law, if applicable) requires that you state the mileage upon transfer of ownership. Failure to complete or providing a false statement may result in fines and/or imprisonment.");
        p.gap(8);
        String miles = trade ? x.tradeMiles() : x.miles(), seller = trade ? x.buyerName() : x.p.dealerName();
        p.flow(P.L, P.CW, 10, "I, " + (Fmt.empty(seller) ? "______________________________" : seller) + " (transferor's name, print), state that the odometer now reads " + (miles.isEmpty() ? "________" : miles)
                + " (no tenths) miles and to the best of my knowledge that it reflects the actual mileage of the vehicle described below, unless one of the following statements is checked.");
        p.gap(6);
        p.check(false, 10, "(1) I hereby certify that to the best of my knowledge the odometer reading reflects the amount of mileage in excess of its mechanical limits.");
        p.check(false, 10, "(2) I hereby certify that the odometer reading is NOT the actual mileage and should not be relied upon. **WARNING – ODOMETER DISCREPANCY.**");
        p.gap(8);
        p.bar(trade ? "VEHICLE TRADED IN" : "VEHICLE");
        if (trade) {
            p.boxes(new String[]{"YEAR, MAKE, MODEL", "BODY", "COLOR"}, new String[]{x.tradeName(), x.deal("trade_body"), x.deal("trade_color")}, new float[]{0.6f, 0.2f, 0.2f});
            p.boxes(new String[]{"VEHICLE IDENTIFICATION NUMBER (VIN)", "TITLE #", "PLATE"}, new String[]{x.deal("trade_vin"), x.deal("trade_title"), x.deal("trade_plate")}, new float[]{0.5f, 0.25f, 0.25f});
        } else {
            vehicleBoxes(p, x);
        }
        p.gap(8);
        p.bar("TRANSFEROR (SELLER)");
        if (trade) p.boxes(new String[]{"NAME", "ADDRESS"}, new String[]{x.buyers(), x.buyerAddress()}, new float[]{0.4f, 0.6f});
        else p.boxes(new String[]{"NAME", "ADDRESS"}, new String[]{x.p.dealerName(), x.dealerAddress()}, new float[]{0.4f, 0.6f});
        p.boxes(new String[]{"DATE OF TRANSFER"}, new String[]{x.blank ? "" : x.date()}, new float[]{1f});
        p.signatures("Transferor's signature", "Date signed", "Printed name", "");
        p.gap(6);
        p.bar("TRANSFEREE (BUYER)");
        if (trade) p.boxes(new String[]{"NAME", "ADDRESS"}, new String[]{x.p.dealerName(), x.dealerAddress()}, new float[]{0.4f, 0.6f});
        else p.boxes(new String[]{"NAME", "ADDRESS"}, new String[]{x.buyers(), x.buyerAddress()}, new float[]{0.4f, 0.6f});
        p.signatures("Transferee's signature", "Date", "Printed name", "");
        p.gap(10);
        p.flow(P.L, P.CW, 8.5f, "The seller checks a box above only if it applies. Leave both boxes empty when the mileage shown is the actual mileage.");
    }

    // ---------- Pack cover: what's in the pack, in order ----------

    static void cover(P p, Data x, String pack, List<String> items) {
        p.footer = x.footer(pack + " checklist");
        p.newPage();
        dealerHeader(p, x, pack.toUpperCase(Locale.US));
        p.boxes(new String[]{"BUYER", "VEHICLE", "STOCK #"},
                new String[]{x.buyers(), (x.yearStr() + " " + Fmt.nz(x.v.make) + " " + Fmt.nz(x.v.model)).trim(), x.v.stock}, new float[]{0.4f, 0.4f, 0.2f});
        p.boxes(new String[]{"VIN", "DEAL TYPE"}, new String[]{x.v.vin, x.d == null ? "" : Ui.label(Ui.DEAL_TYPE, Ui.DEAL_TYPE_L, x.d.type)}, new float[]{0.6f, 0.4f});
        p.gap(8);
        p.bar("IN THIS PACK, IN ORDER");
        int n = 1;
        for (String k : items) {
            String line = "**" + n + ". " + docName(k) + "**";
            if (Papers.spot(k)) line += Papers.of(x.d, k) != null ? "  Your own PDF." : "  NOT ADDED YET. Print it separately.";
            else if (official(k)) line += "  Official form" + (p.blank ? "." : ", filled in from the deal.");
            else if (isOfficial(k)) line += "  Official form, not in this PDF. Print it from the agency's website.";
            else if (BRAND_ACK.equals(k)) line += "  Buyer signs it separately and gets the original.";
            else if (p.blank && madeFromDeal(k)) line += "  Made from a saved deal in the app, so it's not in the blank pack.";
            p.check(false, 10, line);
            n++;
        }
        p.gap(8);
        p.flow(P.L, P.CW, 9, "Tick each form once it's signed. Signature lines are left blank for the people signing.");
    }

    // ---------- We Owe ----------

    static void weOwe(P p, Data x) {
        p.footer = x.footer("We Owe");
        p.newPage();
        dealerHeader(p, x, "WE OWE");
        p.boxes(new String[]{"BUYER NAME", "PHONE"}, new String[]{x.buyerName(), x.c.phone}, new float[]{0.65f, 0.35f});
        vehicleBoxes(p, x);
        p.gap(6);
        p.flow(P.L, P.CW, 9.5f, "List everything the dealer agreed to do or provide after the sale, such as repairs, a second key or detailing. If nothing is owed, write NONE on the first line.");
        p.gap(4);
        p.bar("ITEMS OWED");
        List<String> owed = new ArrayList<>();
        for (String s : x.deal("we_owe").split("\n")) if (!s.trim().isEmpty()) owed.add(s.trim());
        for (int i = 1; i <= Math.max(7, owed.size()); i++) {
            p.boxes(i == 1 ? new String[]{"#", "WHAT IS OWED", "COST PAID BY", "PROMISED BY (DATE)"} : new String[]{"", "", "", ""},
                    new String[]{String.valueOf(i), i <= owed.size() ? owed.get(i - 1) : "", "", ""}, new float[]{0.06f, 0.54f, 0.2f, 0.2f});
        }
        p.gap(8);
        p.check(false, 10, "Nothing is owed on this sale.");
        p.gap(4);
        p.signatures("Buyer", "Date", "Co-buyer", "Date");
        p.signatures("Dealer representative", "Date", "Printed name and title", "");
    }

    // ---------- Agreement to provide insurance ----------

    static void insurance(P p, Data x) {
        p.footer = x.footer("Agreement to provide insurance");
        p.newPage();
        dealerHeader(p, x, "AGREEMENT TO PROVIDE INSURANCE");
        p.boxes(new String[]{"BUYER NAME", "ADDRESS"}, new String[]{x.buyerName(), x.buyerAddress()}, new float[]{0.4f, 0.6f});
        vehicleBoxes(p, x);
        p.gap(6);
        p.flow(P.L, P.CW, 9.5f, "**Liability insurance.** Texas law requires liability insurance of at least $30,000 for injury to one person, $60,000 for injury to all people in one accident and $25,000 for property damage (30/60/25). I agree to keep at least that coverage on this vehicle from the day I take it.");
        p.gap(5);
        boolean financed = x.d != null && x.d.financed();
        String lien = x.d == null ? "" : "bhph".equals(x.d.type) ? x.p.dealerName() : Fmt.nz(x.d.lender);
        p.flow(P.L, P.CW, 9.5f, "**Physical damage insurance (financed vehicles).** If this vehicle is financed, I agree to keep comprehensive and collision coverage, with the lienholder named as loss payee, for as long as I owe money on the contract, and to show proof of it when asked.");
        p.gap(5);
        p.boxes(new String[]{"LIENHOLDER / LOSS PAYEE", "MAXIMUM DEDUCTIBLE"}, new String[]{financed ? lien : (x.d == null || Fmt.empty(x.d.type) ? "" : "None (cash deal)"), x.cash(x.d, "ins_deductible")}, new float[]{0.7f, 0.3f});
        p.gap(6);
        p.bar("MY INSURANCE");
        p.boxes(new String[]{"INSURANCE COMPANY", "POLICY #", "EFFECTIVE DATE"}, new String[]{x.deal("ins_company"), x.deal("ins_policy"), Fmt.nice(x.deal("ins_date"))}, new float[]{0.45f, 0.3f, 0.25f});
        p.boxes(new String[]{"AGENT", "AGENT PHONE", "VERIFIED BY (DEALER)"}, new String[]{x.deal("ins_agent"), x.deal("ins_phone"), ""}, new float[]{0.45f, 0.25f, 0.3f});
        p.gap(8);
        p.signatures("Buyer", "Date", "Co-buyer", "Date");
    }

    // ---------- Airbag disclosure ----------

    static void airbag(P p, Data x) {
        p.footer = x.footer("Airbag disclosure");
        p.newPage();
        dealerHeader(p, x, "AIRBAG DISCLOSURE");
        p.boxes(new String[]{"BUYER NAME"}, new String[]{x.buyerName()}, new float[]{1f});
        vehicleBoxes(p, x);
        p.gap(6);
        p.flow(P.L, P.CW, 9.5f, "The dealer has not taken apart or tested the airbag (supplemental restraint) system. The boxes ticked below show what the dealer knows on the date of sale.");
        p.gap(5);
        p.check(false, 10, "The airbag warning light comes on at start-up and then goes off.");
        p.check(false, 10, "The airbag warning light stays on or flashes.");
        p.check(false, 10, "The dealer knows the airbags were deployed and have been replaced.");
        p.check(false, 10, "The dealer does not know whether the airbags have ever been deployed.");
        p.gap(6);
        p.bar("SAFETY RECALLS");
        p.flow(P.L, P.CW, 9.5f, "Open recalls checked by VIN at nhtsa.gov/recalls on ______________ (date).");
        p.check(false, 10, "No open recalls were found.");
        p.check(false, 10, "Open recalls found: ______________________________________________");
        p.gap(8);
        p.flow(P.L, P.CW, 9.5f, "I have read this disclosure and received a copy.");
        p.signatures("Buyer", "Date", "Dealer representative", "Date");
    }

    // ---------- Contact consent ----------

    static void contact(P p, Data x) {
        p.footer = x.footer("Contact consent");
        p.newPage();
        dealerHeader(p, x, "CONTACT CONSENT");
        p.boxes(new String[]{"NAME", "MOBILE PHONE", "EMAIL"}, new String[]{x.buyerName(), x.c.phone, x.c.email}, new float[]{0.4f, 0.25f, 0.35f});
        p.gap(6);
        p.flow(P.L, P.CW, 9.5f, "You choose how " + (Fmt.empty(x.p.dealerName()) ? "the dealer" : x.p.dealerName()) + " may contact you. These choices are optional. They are not a condition of buying this vehicle or getting financing, and you can change them any time by telling the dealer. Message and data rates may apply.");
        p.gap(5);
        p.check(false, 10, "Calls and text messages about my vehicle, my account and my payments, at the mobile number above.");
        p.check(false, 10, "Emails about my vehicle, my account and my payments.");
        p.check(false, 10, "Calls, texts and emails about offers and promotions, which may be sent with automated technology.");
        p.check(false, 10, "Please contact me only as needed to complete this sale.");
        p.gap(8);
        p.signatures("Buyer", "Date", "Co-buyer", "Date");
    }

    // ---------- Optional products disclosure ----------

    static void products(P p, Data x) {
        p.footer = x.footer("Optional products disclosure");
        p.newPage();
        dealerHeader(p, x, "OPTIONAL PRODUCTS DISCLOSURE");
        p.boxes(new String[]{"BUYER NAME"}, new String[]{x.buyerName()}, new float[]{1f});
        vehicleBoxes(p, x);
        p.gap(6);
        p.flow(P.L, P.CW, 9.5f, "The products below are optional. You don't have to buy any of them to buy this vehicle or to get financing, and the vehicle's price and your credit approval don't depend on them. Write your initials to accept or decline each one.");
        p.gap(4);
        p.bar("PRODUCTS");
        float[] w = {0.46f, 0.18f, 0.18f, 0.18f};
        double sc = x.d == null ? 0 : x.d.serviceContract, gp = x.d == null ? 0 : x.d.gap;
        p.boxes(new String[]{"PRODUCT", "PRICE", "ACCEPT (INITIALS)", "DECLINE (INITIALS)"}, new String[]{"Service contract", sc > 0 ? Fmt.money(sc) : "", "", ""}, w);
        p.boxes(new String[]{"", "", "", ""}, new String[]{"GAP (debt cancellation)", gp > 0 ? Fmt.money(gp) : "", "", ""}, w);
        p.boxes(new String[]{"", "", "", ""}, new String[]{"Other:", "", "", ""}, w);
        p.boxes(new String[]{"", "", "", ""}, new String[]{"Other:", "", "", ""}, w);
        p.gap(4);
        p.money("Total of optional products accepted", sc + gp);
        p.gap(8);
        p.signatures("Buyer", "Date", "Co-buyer", "Date");
        p.signatures("Dealer representative", "Date", "", "");
    }

    // ---------- As-is acknowledgement ----------

    static void asIs(P p, Data x) {
        boolean implied = "implied".equals(x.v.warranty);
        p.footer = x.footer(implied ? "Warranty acknowledgement" : "As-is acknowledgement");
        p.newPage();
        dealerHeader(p, x, implied ? "WARRANTY ACKNOWLEDGEMENT" : "AS IS · NO DEALER WARRANTY");
        p.boxes(new String[]{"BUYER NAME"}, new String[]{x.buyerName()}, new float[]{1f});
        vehicleBoxes(p, x);
        p.gap(6);
        p.flow(P.L, P.CW, 10, warrantyLine(x));
        p.gap(5);
        if (!implied) {
            p.flow(P.L, P.CW, 10, "**AS IS – NO DEALER WARRANTY.** YOU WILL PAY ALL COSTS FOR ANY REPAIRS. The dealer assumes no responsibility for any repairs regardless of any oral statements about the vehicle.");
            p.gap(5);
        }
        p.flow(P.L, P.CW, 10, "I had the chance to inspect the vehicle, or have it inspected by a mechanic of my choice, before buying it. I received the Buyers Guide for this vehicle.");
        p.gap(8);
        p.signatures("Buyer", "Date", "Co-buyer", "Date");
        p.signatures("Dealer representative", "Date", "", "");
    }

    // ---------- Rebuilt / branded title disclosure (43 TAC 215.160) ----------

    static final String REBUILT_WORDS = "This motor vehicle has been repaired, rebuilt or, reconstructed after formerly being titled as a salvage motor vehicle.";

    static String brandName(String brand) {
        if ("salvage".equals(brand)) return "Salvage";
        if ("flood".equals(brand)) return "Flood damage";
        if ("rebuilt".equals(brand)) return "Rebuilt salvage";
        return "";
    }

    static String brandAckText(String brand, String who) {
        if ("salvage".equals(brand)) {
            return "I am aware at the time of purchase that this motor vehicle has a SALVAGE title. It is a damaged vehicle. It may not be registered or driven on public roads until it is repaired, inspected and issued a rebuilt title.";
        }
        if ("flood".equals(brand)) {
            return "I am aware at the time of purchase that this motor vehicle's title is branded FLOOD DAMAGE, meaning the vehicle has been damaged by water.";
        }
        return "I, " + (Fmt.empty(who) ? "______________________________" : who) + ", acknowledge that at the time of purchase, I am aware that this vehicle has been repaired, rebuilt, or reconstructed and was formerly titled as a salvage motor vehicle.";
    }

    static void brandAck(P p, Data x) {
        String brand = Fmt.empty(x.v.brand) ? "rebuilt" : x.v.brand;
        p.footer = x.footer("Title brand disclosure");
        p.newPage();
        dealerHeader(p, x, "rebuilt".equals(brand) ? "REBUILT VEHICLE DISCLOSURE" : "TITLE BRAND DISCLOSURE");
        p.boxes(new String[]{"BUYER NAME", "ADDRESS"}, new String[]{x.buyerName(), x.buyerAddress()}, new float[]{0.4f, 0.6f});
        vehicleBoxes(p, x);
        p.boxes(new String[]{"TITLE BRAND"}, new String[]{brandName(brand)}, new float[]{1f});
        p.gap(10);
        p.flow(P.L, P.CW, 14, "**" + brandAckText(brand, x.buyerName()) + "**");
        p.gap(10);
        p.flow(P.L, P.CW, 14, "**Buyer's acknowledgement:** By signing below, I confirm I read this disclosure before I bought the vehicle.");
        p.gap(6);
        p.signatures("Buyer signs here (separate signature)", "Date", "Co-buyer signs here", "Date");
        p.gap(4);
        p.signatures("Dealer representative", "Date", "", "");
        p.gap(8);
        p.flow(P.L, P.CW, 9, "The buyer keeps the signed original. The dealer keeps a copy with the sale records. Texas rule 43 TAC 215.160 requires this signed acknowledgement, in 14-point type or larger, when a dealer sells a vehicle that was formerly titled as salvage.");
    }

    static void brandSign(P p, Data x) {
        String brand = Fmt.empty(x.v.brand) ? "rebuilt" : x.v.brand;
        p.footer = null;
        p.newPage();
        p.gap(30);
        p.text("rebuilt".equals(brand) ? "REBUILT SALVAGE VEHICLE" : "TITLE BRAND: " + brandName(brand).toUpperCase(Locale.US), 30, true);
        p.gap(24);
        String words = "rebuilt".equals(brand) ? REBUILT_WORDS
                : "salvage".equals(brand) ? "This motor vehicle has a salvage title. It may not be registered or driven on public roads until it is repaired, inspected and issued a rebuilt title."
                : "This motor vehicle has a title branded flood damage.";
        p.flow(P.L, P.CW, 30, "**" + words + "**");
        p.gap(30);
        p.flow(P.L, P.CW, 16, (x.yearStr() + " " + Fmt.nz(x.v.make) + " " + Fmt.nz(x.v.model)).trim()
                + (Fmt.empty(x.v.stock) ? "" : "   ·   Stock " + x.v.stock));
        p.flow(P.L, P.CW, 16, "VIN " + (Fmt.empty(x.v.vin) ? "_________________________" : x.v.vin));
        p.gap(20);
        p.flow(P.L, P.CW, 9, "Post where it can be read from outside the vehicle while it is offered for sale (43 TAC 215.160).");
    }

    // ---------- Dealer purchase order (the dealer buys a car) ----------

    static void purchaseOrder(P p, Data x) {
        p.footer = (Fmt.empty(x.p.dealerName()) ? "" : x.p.dealerName() + "  ·  ") + (Fmt.empty(x.v.stock) ? "" : "Stock " + x.v.stock + "  ·  ") + "Dealer purchase order";
        p.newPage();
        dealerHeader(p, x, "VEHICLE PURCHASE ORDER");
        p.flow(P.L, P.CW, 9.5f, "The dealer named above (the Buyer) agrees to buy, and the Seller agrees to sell, the vehicle below on these terms.");
        p.gap(6);
        p.bar("SELLER");
        p.boxes(new String[]{"SELLER NAME", "PHONE"}, new String[]{x.v.sellerName, x.v.sellerPhone}, new float[]{0.65f, 0.35f});
        p.boxes(new String[]{"ADDRESS", "ID / DRIVER LICENSE # AND STATE"}, new String[]{x.v.sellerAddress, ""}, new float[]{0.6f, 0.4f});
        p.gap(6);
        p.bar("VEHICLE");
        vehicleBoxes(p, x);
        p.boxes(new String[]{"TITLE # / STATE", "TITLE BRAND", "KEYS"}, new String[]{"", Fmt.empty(x.v.brand) ? "" : brandName(x.v.brand), ""}, new float[]{0.45f, 0.35f, 0.2f});
        p.gap(6);
        p.bar("PRICE AND PAYMENT");
        boolean blank = p.blank || x.v.cost <= 0;
        p.boxes(new String[]{"PURCHASE PRICE", "DATE OF PURCHASE", "PAID BY (CHECK # / CASH / OTHER)"},
                new String[]{blank ? "" : Fmt.money(x.v.cost), Fmt.empty(x.v.acquired) ? "" : Fmt.nice(x.v.acquired), x.v.get("pay_method")}, new float[]{0.3f, 0.3f, 0.4f});
        p.boxes(new String[]{"LIENHOLDER TO BE PAID OFF (IF ANY)", "PAYOFF AMOUNT", "NET PAID TO SELLER"}, new String[]{"", "", ""}, new float[]{0.5f, 0.25f, 0.25f});
        p.gap(6);
        p.flow(P.L, P.CW, 9, "**Seller's statements.** The Seller states that the Seller owns the vehicle and has the right to sell it; that the title is or will be signed over to the Buyer free of liens except any lien listed above, which will be paid from the purchase price; and that the Seller knows of no title brand (salvage, rebuilt, flood) or odometer problem except as written here: ____________________________________________.");
        p.gap(4);
        p.flow(P.L, P.CW, 9, "The Seller also signs an odometer disclosure statement. The Buyer keeps a copy of the Seller's photo ID and of the title, front and back, with this order.");
        p.gap(6);
        p.signatures("Seller", "Date", "Co-seller", "Date");
        p.signatures("For the Buyer (dealer)", "Date", "Printed name and title", "");
    }

    // ---------- Payment receipt ----------

    static double receiptAmount(Data x) {
        if (x.d == null || x.r == null) return 0;
        if (x.d.financed()) return x.d.cashDown;
        return x.d.cashDown + Math.max(0, x.r.amountFinanced);
    }

    private static boolean counts(Data x, org.json.JSONObject y) {
        return !y.optBoolean("void") && (!x.d.financed() || "down".equals(y.optString("kind")) || "refund".equals(y.optString("kind")));
    }

    /** Money recorded on the deal that was paid at the sale, not later contract payments. */
    static double receivedAtSale(Data x) {
        double sum = 0;
        if (x.d != null) for (org.json.JSONObject y : x.pays) if (counts(x, y)) sum += ("refund".equals(y.optString("kind")) ? -1 : 1) * y.optDouble("amount", 0);
        return Finance.r2(sum);
    }

    static void receipt(P p, Data x) {
        p.footer = x.footer("Payment receipt");
        p.newPage();
        dealerHeader(p, x, "PAYMENT RECEIPT");
        // Same as the website: what was recorded at the sale, or a line to write it on.
        double due = p.blank ? 0 : receiptAmount(x), got = p.blank ? 0 : receivedAtSale(x);
        java.util.Set<String> ways = new java.util.HashSet<>();
        for (org.json.JSONObject y : x.pays) if (counts(x, y) && !"refund".equals(y.optString("kind"))) ways.add(y.optString("method"));
        String how = got > 0 && ways.size() == 1 ? ways.iterator().next() : "";
        boolean financed = x.d != null && x.d.financed();
        p.boxes(new String[]{"RECEIVED FROM", "PHONE"}, new String[]{x.buyerName(), x.c.phone}, new float[]{0.65f, 0.35f});
        vehicleBoxes(p, x);
        p.gap(6);
        if (p.blank) p.boxes(new String[]{"AMOUNT RECEIVED", "FOR"}, new String[]{"", ""}, new float[]{0.35f, 0.65f});
        else p.boxes(new String[]{"DUE AT THE SALE", "AMOUNT RECEIVED", "FOR"}, new String[]{Fmt.money(due), got > 0 ? Fmt.money(got) : "", financed ? "Down payment" : got <= 0 ? "" : got >= due - 0.005 ? "Payment in full" : "Part payment. " + Fmt.money(due - got) + " still due"}, new float[]{0.25f, 0.3f, 0.45f});
        p.gap(4);
        p.check("cash".equals(how), 10, "Cash");
        p.check("cashiers".equals(how) || "money_order".equals(how), 10, "Cashier's check or money order #______________");
        p.check("check".equals(how), 10, "Personal check #______________");
        p.check("card".equals(how), 10, "Card (last 4 digits only) ________");
        p.check("ach".equals(how) || "other".equals(how), 10, "Other: ______________________________");
        p.gap(8);
        p.flow(P.L, P.CW, 9, "**Cash over $10,000.** If the dealer receives more than $10,000 in cash for one sale (or related payments), the dealer must file IRS Form 8300 within 15 days. For a car sale, cash includes currency and cashier's checks, bank drafts and money orders of $10,000 or less.");
        p.gap(8);
        p.signatures("Received by (dealer)", "Date", "Buyer", "Date");
    }

    // ---------- Trade-in equity disclosure (Finance Code 348.0091) ----------

    static void tradeEquity(P p, Data x) {
        double allow = x.d == null ? 0 : x.d.tradeAllowance, owe = x.d == null ? 0 : x.d.tradePayoff, eq = Finance.r2(allow - owe);
        String make = x.d == null ? "" : x.d.get("trade_make");
        p.footer = x.footer("Trade-in equity disclosure");
        p.newPage();
        p.text("Texas Disclosure of Equity in Trade-in Motor Vehicle", 17, true);
        p.gap(6);
        String date = x.blank ? "" : x.date();
        p.line("Valid as of (date)", date, false);
        p.line("Buyer(s)", x.buyers(), false);
        p.line("Date", date, false);
        p.gap(8);
        p.bar("TRADE-IN MOTOR VEHICLE");
        p.boxes(new String[]{"MAKE", "MODEL", "YEAR", "VIN"}, new String[]{make.isEmpty() && x.tradeYear() == 0 ? x.tradeName() : make, x.d == null ? "" : x.d.get("trade_model"),
                x.tradeYear() > 0 ? String.valueOf(x.tradeYear()) : "", x.d == null ? "" : x.d.get("trade_vin")}, new float[]{0.2f, 0.25f, 0.12f, 0.43f});
        p.gap(6);
        p.line("Dealership's trade-in allowance", x.blank ? "" : Fmt.money(allow), false);
        p.line("Amount owed on the trade-in", x.blank ? "" : Fmt.money(owe), false);
        p.line("EQUITY amount (allowance minus amount owed)", x.blank ? "" : (eq < 0 ? "-" : "") + Fmt.money(Math.abs(eq)), true);
        p.gap(4);
        p.check(!x.blank && eq >= 0, 10, "**POSITIVE**");
        p.check(!x.blank && eq < 0, 10, "**NEGATIVE**");
        p.gap(4);
        p.flow(P.L, P.CW, 10, Legal.EQUITY);
        p.gap(8);
        p.bar("VEHICLE YOU ARE BUYING");
        p.money("Cash price of vehicle", x.d == null ? 0 : x.d.price);
        p.money("Amount financed", x.r == null ? 0 : x.r.amountFinanced);
        p.gap(6);
        p.signatures("Buyer", "Date", "Co-buyer", "Date");
        p.signatures("Dealer", "Date", "Printed name", "");
        p.gap(8);
        p.boxes(new String[]{"DEALERSHIP", "ADDRESS", "PHONE"}, new String[]{x.p.dealerName(), x.dealerAddress(), x.p.phone()}, new float[]{0.34f, 0.44f, 0.22f});
    }

    // ---------- Trade-in payoff authorization ----------

    static void payoff(P p, Data x) {
        p.footer = x.footer("Trade-in payoff authorization");
        p.newPage();
        dealerHeader(p, x, "TRADE-IN PAYOFF AUTHORIZATION");
        p.boxes(new String[]{"OWNER OF THE TRADE-IN", "PHONE"}, new String[]{x.buyerName(), x.c.phone}, new float[]{0.65f, 0.35f});
        p.boxes(new String[]{"ADDRESS"}, new String[]{x.buyerAddress()}, new float[]{1f});
        p.gap(6);
        p.bar("TRADE-IN");
        p.boxes(new String[]{"YEAR, MAKE, MODEL", "VIN"}, new String[]{x.tradeName(), x.d == null ? "" : x.d.get("trade_vin")}, new float[]{0.5f, 0.5f});
        p.gap(6);
        p.bar("LOAN TO BE PAID OFF");
        p.boxes(new String[]{"LIENHOLDER", "PHONE"}, new String[]{x.deal("payoff_lender"), x.deal("payoff_phone")}, new float[]{0.65f, 0.35f});
        p.boxes(new String[]{"LIENHOLDER ADDRESS", "LOAN / ACCOUNT #"}, new String[]{x.deal("payoff_address"), ""}, new float[]{0.6f, 0.4f});
        double est = x.d == null || p.blank ? 0 : x.d.tradePayoff;
        p.boxes(new String[]{"ESTIMATED PAYOFF", "GOOD THROUGH", "VERIFIED WITH (NAME, DATE)"}, new String[]{est > 0 ? Fmt.money(est) : "", Fmt.nice(x.deal("payoff_good")), ""}, new float[]{0.3f, 0.25f, 0.45f});
        p.gap(6);
        p.flow(P.L, P.CW, 9.5f, "I authorize " + x.dealer() + " to get the payoff amount from the lienholder above and to pay off that loan as part of this sale. I authorize the lienholder to release the payoff amount and the title to the dealer.");
        p.gap(4);
        p.flow(P.L, P.CW, 9.5f, "The estimated payoff is part of this deal. If the lienholder's actual payoff is higher, I will pay the difference to the dealer within ____ days after the dealer tells me. If it is lower, the dealer will refund the difference to me, unless the lienholder refunds it to me directly.");
        p.gap(4);
        p.flow(P.L, P.CW, 9.5f, "Until the payoff is received by the lienholder, I remain responsible for my payments on that loan.");
        p.gap(8);
        p.signatures("Owner", "Date", "Co-owner", "Date");
        p.signatures("Dealer representative", "Date", "", "");
    }

    // ---------- Privacy notice (GLBA, based on the federal model form) ----------

    // ---------- Credit denial (12 CFR part 1002, appendix C, sample form C-1) ----------

    static final String[] DENIAL_REASONS = {"Credit application incomplete", "Insufficient number of credit references provided", "Unacceptable type of credit references provided", "Unable to verify credit references", "Temporary or irregular employment", "Unable to verify employment", "Length of employment", "Income insufficient for amount of credit requested", "Excessive obligations in relation to income", "Unable to verify income", "Length of residence", "Temporary residence", "Unable to verify residence", "No credit file", "Limited credit experience", "Poor credit performance with us", "Delinquent past or present credit obligations with others", "Collection action or judgment", "Garnishment or attachment", "Foreclosure or repossession", "Bankruptcy", "Number of recent inquiries on credit bureau report", "Value or type of collateral not sufficient", "Other, specify: ______________________"};

    static void creditDenial(P p, Data x) {
        p.footer = x.footer("Credit denial notice");
        p.newPage();
        dealerHeader(p, x, "NOTICE OF CREDIT DENIAL");
        p.flow(P.L, P.CW, 10, "**Statement of Credit Denial, Termination or Change**");
        p.gap(3);
        p.boxes(new String[]{"DATE OF THIS NOTICE", "APPLICANT'S NAME", "APPLICANT'S ADDRESS"}, new String[]{"", x.buyerName(), x.buyerAddress()}, new float[]{0.18f, 0.34f, 0.48f});
        String car = OfficialForms.join(" ", x.yearStr(), x.v.make, x.v.model);
        p.boxes(new String[]{"DESCRIPTION OF ACCOUNT, TRANSACTION, OR REQUESTED CREDIT", "DESCRIPTION OF ACTION TAKEN"}, new String[]{car.isEmpty() ? "" : "Financing to buy a " + car, ""}, new float[]{0.6f, 0.4f});
        p.gap(4);
        p.bar("PART I: PRINCIPAL REASON(S) FOR CREDIT DENIAL, TERMINATION, OR OTHER ACTION TAKEN CONCERNING CREDIT");
        p.flow(P.L, P.CW, 8, "This section must be completed in all instances.");
        float top = p.y, low = top, half = P.CW / 2;
        for (int i = 0; i < DENIAL_REASONS.length; i++) {
            if (i == 12) p.y = top;
            p.checkAt(i < 12 ? P.L : P.L + half, false, 8, DENIAL_REASONS[i]);
            low = Math.max(low, p.y);
        }
        p.y = low + 3;
        p.bar("PART II: DISCLOSURE OF USE OF INFORMATION OBTAINED FROM AN OUTSIDE SOURCE");
        p.flow(P.L, P.CW, 8, "This section should be completed if the credit decision was based in whole or in part on information that has been obtained from an outside source.");
        p.check(false, 8, Legal.DENIAL_REPORT);
        p.boxes(new String[]{"REPORTING AGENCY NAME", "ADDRESS", "TOLL-FREE TELEPHONE NUMBER"}, new String[]{"", "", ""}, new float[]{0.3f, 0.45f, 0.25f});
        p.check(false, 8, Legal.DENIAL_SCORE);
        p.boxes(new String[]{"YOUR CREDIT SCORE", "DATE", "SCORES RANGE FROM A LOW OF / TO A HIGH OF", "KEY FACTORS THAT ADVERSELY AFFECTED YOUR SCORE"}, new String[]{"", "", "", ""}, new float[]{0.15f, 0.13f, 0.32f, 0.4f});
        p.check(false, 8, Legal.DENIAL_OUTSIDE);
        p.boxes(new String[]{"IF YOU HAVE ANY QUESTIONS REGARDING THIS NOTICE, CONTACT", "ADDRESS", "TELEPHONE NUMBER"}, new String[]{x.p.dealerName(), x.dealerAddress(), x.p.phone()}, new float[]{0.35f, 0.43f, 0.22f});
        p.gap(4);
        p.box(8, "**Notice:** " + Legal.ECOA);
    }

    // ---------- Notice to cosigner (16 CFR 444.3) ----------

    /** Nothing else may be on this page: no dealership name, no deal number, no signature lines. */
    static void cosignerNotice(P p) {
        p.footer = null;
        p.newPage();
        p.text("NOTICE TO COSIGNER", 18, true);
        for (String s : Legal.COSIGNER.split("\n\n")) {
            p.gap(8);
            p.flow(P.L, P.CW, 12, s);
        }
    }

    static void privacy(P p, Data x) {
        String n = x.dealer();
        p.footer = Fmt.empty(x.p.dealerName()) ? "Privacy notice" : n + "  ·  Privacy notice";
        p.newPage();
        p.flow(P.L, P.CW, 8, "Rev. 12/2026");
        p.boxes(new String[]{"FACTS"}, new String[]{"WHAT DOES " + n.toUpperCase(Locale.US) + " DO WITH YOUR PERSONAL INFORMATION?"}, new float[]{1f});
        p.gap(4);
        p.flow(P.L, P.CW, 10, "**Why?**");
        p.flow(P.L, P.CW, 10, "Financial companies choose how they share your personal information. Federal law gives consumers the right to limit some but not all sharing. Federal law also requires us to tell you how we collect, share, and protect your personal information. Please read this notice carefully to understand what we do.");
        p.gap(4);
        p.flow(P.L, P.CW, 10, "**What?**");
        p.flow(P.L, P.CW, 10, "The types of personal information we collect and share depend on the product or service you have with us. This information can include: Social Security number and income; account balances and payment history; credit history and credit scores. When you are no longer our customer, we continue to share your information as described in this notice.");
        p.gap(4);
        p.flow(P.L, P.CW, 10, "**How?**");
        p.flow(P.L, P.CW, 10, "All financial companies need to share customers' personal information to run their everyday business. In the section below, we list the reasons financial companies can share their customers' personal information; the reasons " + n + " chooses to share; and whether you can limit this sharing.");
        p.gap(6);
        float[] w = {0.6f, 0.2f, 0.2f};
        p.boxes(new String[]{"REASONS WE CAN SHARE YOUR PERSONAL INFORMATION", "DO WE SHARE?", "CAN YOU LIMIT THIS SHARING?"},
                new String[]{"For our everyday business purposes (process your transactions, maintain your account, respond to court orders and legal investigations, or report to credit bureaus)", "Yes", "No"}, w);
        String[] rows = {"For our marketing purposes (to offer our products and services to you)", "For joint marketing with other financial companies",
                "For our affiliates' everyday business purposes: information about your transactions and experiences",
                "For our affiliates' everyday business purposes: information about your creditworthiness", "For our affiliates to market to you", "For nonaffiliates to market to you"};
        for (String r : rows) p.boxes(new String[]{"", "", ""}, new String[]{r, "No", "We don't share"}, w);
        p.gap(6);
        p.kv("Questions?", "Call " + (Fmt.empty(x.p.phone()) ? "_______________" : x.p.phone()) + " or visit us at " + (x.dealerAddress().isEmpty() ? "the dealership" : x.dealerAddress()) + ".");
        p.newPage();
        p.bar("WHAT WE DO");
        p.flow(P.L, P.CW, 10, "**How do we protect your personal information?** To protect your personal information from unauthorized access and use, we use security measures that comply with federal law. These measures include computer safeguards and secured files and buildings.");
        p.gap(3);
        p.flow(P.L, P.CW, 10, "**How do we collect your personal information?** We collect your personal information, for example, when you apply for financing, give us your income information, provide employment information, give us your contact information, or make a payment. We also collect your personal information from others, such as credit bureaus.");
        p.gap(3);
        p.flow(P.L, P.CW, 10, "**Why can't you limit all sharing?** Federal law gives you the right to limit only sharing for affiliates' everyday business purposes (information about your creditworthiness), affiliates from using your information to market to you, and sharing for nonaffiliates to market to you. State laws and individual companies may give you additional rights to limit sharing.");
        p.gap(6);
        p.bar("DEFINITIONS");
        p.flow(P.L, P.CW, 10, "**Affiliates:** companies related by common ownership or control. " + n + " has no affiliates that share your information.");
        p.flow(P.L, P.CW, 10, "**Nonaffiliates:** companies not related by common ownership or control. " + n + " does not share with nonaffiliates so they can market to you.");
        p.flow(P.L, P.CW, 10, "**Joint marketing:** a formal agreement between nonaffiliated financial companies that together market financial products or services to you. " + n + " doesn't jointly market.");
        p.signatures("Received by buyer", "Date", "", "");
    }

    // ---------- Credit application (in-house financing) ----------

    static void creditApp(P p, Data x) {
        p.footer = x.footer("Credit application");
        p.newPage();
        Db.Customer c = x.c.business() ? new Db.Customer() : x.c;
        dealerHeader(p, x, "CREDIT APPLICATION");
        p.bar("APPLICANT");
        p.boxes(new String[]{"FULL NAME", "DATE OF BIRTH", "SOCIAL SECURITY #"}, new String[]{x.buyerName(), Fmt.empty(x.c.dob) ? "" : Fmt.nice(x.c.dob), ""}, new float[]{0.5f, 0.2f, 0.3f});
        p.boxes(new String[]{"DRIVER LICENSE # / STATE", "PHONE", "EMAIL"},
                new String[]{(Fmt.nz(x.c.dlNumber) + (Fmt.empty(x.c.dlState) ? "" : " / " + x.c.dlState)).trim(), x.c.phone, x.c.email}, new float[]{0.35f, 0.25f, 0.4f});
        p.boxes(new String[]{"HOME ADDRESS", "TIME THERE"}, new String[]{x.buyerAddress(), c.get("res_time")}, new float[]{0.75f, 0.25f});
        p.boxes(new String[]{"OWN / RENT / OTHER", "MONTHLY RENT OR MORTGAGE", "LANDLORD OR MORTGAGE CO. / PHONE"}, new String[]{Ui.label(Ui.RES_TYPE, Ui.RES_PRINT, c.get("res_type")), x.cash(c, "res_payment"), c.get("landlord")}, new float[]{0.2f, 0.25f, 0.55f});
        p.boxes(new String[]{"PREVIOUS ADDRESS (IF LESS THAN 2 YEARS)", "TIME THERE"}, new String[]{c.get("prev_address"), c.get("prev_res_time")}, new float[]{0.75f, 0.25f});
        p.gap(2);
        p.bar("EMPLOYMENT AND INCOME");
        p.boxes(new String[]{"EMPLOYER", "POSITION", "TIME THERE"}, new String[]{c.get("employer"), c.get("job_title"), c.get("job_time")}, new float[]{0.45f, 0.3f, 0.25f});
        p.boxes(new String[]{"EMPLOYER ADDRESS", "EMPLOYER PHONE"}, new String[]{c.get("employer_address"), c.get("employer_phone")}, new float[]{0.65f, 0.35f});
        p.boxes(new String[]{"GROSS INCOME", "PAID (WEEKLY / BI-WEEKLY / MONTHLY)", "NEXT PAYDAY"}, new String[]{x.cash(c, "income"), Ui.label(Ui.PAY_PERIOD, Ui.PAY_PRINT, c.get("pay_period")), Fmt.nice(c.get("next_payday"))}, new float[]{0.3f, 0.4f, 0.3f});
        p.boxes(new String[]{"PREVIOUS EMPLOYER (IF LESS THAN 2 YEARS)", "TIME THERE"}, new String[]{c.get("prev_employer"), c.get("prev_job_time")}, new float[]{0.75f, 0.25f});
        p.boxes(new String[]{"OTHER INCOME AND SOURCE (optional)", "AMOUNT"}, new String[]{c.get("other_income"), x.cash(c, "other_income_amount")}, new float[]{0.7f, 0.3f});
        p.flow(P.L, P.CW, 8, "You don't have to list alimony, child support or separate maintenance income unless you want it counted.");
        p.gap(2);
        p.bar("REFERENCES (NOT LIVING WITH YOU)");
        float[] rw = {0.35f, 0.25f, 0.4f};
        for (int i = 1; i <= 4; i++) {
            p.boxes(i == 1 ? new String[]{"NAME", "PHONE", "RELATIONSHIP / CITY"} : new String[]{"", "", ""},
                    new String[]{(i + ". " + c.get("ref" + i + "_name")).trim(), c.get("ref" + i + "_phone"), c.get("ref" + i + "_rel")}, rw);
        }
        p.gap(2);
        p.bar("CO-APPLICANT (IF ANY)");
        p.boxes(new String[]{"FULL NAME", "DATE OF BIRTH", "PHONE"},
                new String[]{x.cobuyerName(), x.co == null ? "" : Fmt.nice(x.co.dob), x.co == null ? "" : x.co.phone}, new float[]{0.5f, 0.2f, 0.3f});
        p.boxes(new String[]{"EMPLOYER", "GROSS INCOME"}, x.co == null ? new String[]{"", ""} : new String[]{OfficialForms.join(", ", x.co.get("employer"), x.co.get("job_title")),
                        (x.cash(x.co, "income") + " " + Ui.label(Ui.PAY_PERIOD, Ui.PAY_PRINT, x.co.get("pay_period")).toLowerCase(Locale.US)).trim()}, new float[]{0.7f, 0.3f});
        p.gap(2);
        p.flow(P.L, P.CW, 8, "I certify that the information in this application is true and complete. I authorize " + x.dealer() + " to check my credit, employment and references, and to share this application with companies that may finance or buy my contract. If my application is denied, I may ask for the reasons.");
        p.gap(1);
        p.box(7.5f, "**Equal Credit Opportunity Act notice:** " + Legal.ECOA);
        p.signatures("Applicant", "Date", "Co-applicant", "Date");
    }

    // ---------- Retail installment contract (in-house / BHPH) ----------

    /** One charge on line 4 of the itemization. */
    private static final class Charge {
        final String label;
        final double amount;

        Charge(String label, double amount) {
            this.label = label;
            this.amount = Finance.r2(amount);
        }
    }

    /** Line 4: each charge on its own line, in the order Texas's model contract uses (7 TAC 84.808(8)). */
    private static List<Charge> charges(Data x) {
        boolean lined = false;
        for (String[] f : Finance.FEE_LINES) if (!f[2].isEmpty() && x.d.num(f[0]) > 0) lined = true;
        Db.Deal d = x.d;
        Charge[] all = {
                new Charge("Net trade-in payoff", x.r.negativeEquity),
                new Charge("Debt cancellation (GAP) agreement fee", d.gap),
                new Charge("Official fees paid to government agencies", lined ? d.num("mobility_fee") + d.num("rb_fee") + d.num("ev_fee") + d.num("proc_fee") + d.num("plate_fee") : 0),
                new Charge("Dealer's inventory tax", x.r.inventoryTax),
                new Charge("Sales tax", x.r.salesTax),
                new Charge(lined ? "Government license and registration fees" : "Government title, license and registration fees", lined ? d.num("license_fee") + d.num("reg_fee") : x.govFees()),
                new Charge("Certificate of title fee", lined ? d.num("title_fee") : 0),
                new Charge("Government vehicle inspection program replacement fee", lined ? d.num("insp_fee") : 0),
                new Charge("Vehicle emissions inspection fee", lined ? d.num("emissions_fee") : 0),
                new Charge("Deputy service fee", lined ? d.num("deputy_fee") : 0),
                new Charge("Documentary fee", d.docFee),
                new Charge("Service contract, paid to ______________________", d.serviceContract),
                new Charge("Lender processing fee", x.in.lenderFee),
                new Charge("Other, paid to ______________ for ______________", d.otherFees)};
        List<Charge> out = new ArrayList<>();
        for (Charge c : all) if (c.amount > 0) out.add(c);
        return out;
    }

    static double otherCharges(Data x) {
        double s = 0;
        for (Charge c : charges(x)) s += c.amount;
        return Finance.r2(s);
    }

    /** Texas allows a late charge only after the 15th day and at most 5% of the payment (Finance Code 348.107). */
    static String lateCharge(Data x) {
        double most = Math.floor(x.r.payment * 5 + 1e-6) / 100;
        return "If any payment is not received in full within " + Math.max(15, x.p.lateDays()) + " days after it is due, you will pay a late charge of "
                + (x.p.lateFee() > 0 ? Fmt.money(Math.min(x.p.lateFee(), most)) + "." : "5% of the payment.");
    }

    static void contract(P p, Data x) {
        Finance.Result r = x.r;
        p.footer = x.footer("Retail installment contract");
        p.newPage();
        p.label = 8; // Finance Code 348.101(c): nothing on the contract under 8 point
        dealerHeader(p, x, "RETAIL INSTALLMENT CONTRACT");
        p.boxes(new String[]{"BUYER", "ADDRESS"}, new String[]{x.buyerName(), x.buyerAddress()}, new float[]{0.4f, 0.6f});
        p.gap(2);
        p.check(true, 9, "Used vehicle");
        p.check(!x.c.business(), 9, "Personal, family or household use");
        p.check(x.c.business(), 9, "Business or commercial use");
        p.gap(2);
        p.boxes(new String[]{"CO-BUYER", "SELLER-CREDITOR"}, new String[]{x.cobuyerName(), x.p.dealerName() + (x.dealerAddress().isEmpty() ? "" : ", " + x.dealerAddress())},
                new float[]{0.4f, 0.6f});
        p.gap(4);
        p.flow(P.L, P.CW, 9, "You, the Buyer (and Co-Buyer, if any), may buy the vehicle below for cash or on credit. By signing this contract, you choose to buy the vehicle on credit under the agreements in this contract. You agree to pay the Seller-Creditor (called \"Seller\" in this contract) the Amount Financed and Finance Charge according to the payment schedule below.");
        p.gap(4);
        vehicleBoxes(p, x);
        p.gap(6);
        p.tila(new String[]{"ANNUAL PERCENTAGE RATE", "FINANCE CHARGE", "Amount Financed", "Total of Payments", "Total Sale Price"},
                new String[]{"The cost of your credit as a yearly rate.", "The dollar amount the credit will cost you.",
                        "The amount of credit provided to you or on your behalf.",
                        "The amount you will have paid after you have made all payments as scheduled.",
                        "The total cost of your purchase on credit, including your down payment of " + Fmt.money(r.totalDown) + "."},
                new String[]{Fmt.rate(x.d.apr) + " %", Fmt.money(r.financeCharge), Fmt.money(r.amountFinanced),
                        Fmt.money(r.totalOfPayments), Fmt.money(r.totalSalePrice)});
        p.gap(6);
        p.flow(P.L, P.CW, 9.5f, "**Your payment schedule will be:**");
        int regular = r.term;
        boolean oddLast = Math.abs(r.lastPayment - r.payment) >= 0.01 && r.term > 1;
        if (oddLast) regular = r.term - 1;
        String first = Fmt.nice(x.firstDue());
        p.boxes(new String[]{"NUMBER OF PAYMENTS", "AMOUNT OF PAYMENTS", "WHEN PAYMENTS ARE DUE"},
                new String[]{String.valueOf(regular), Fmt.money(r.payment), capital(x.freq()) + ", beginning " + first},
                new float[]{0.22f, 0.25f, 0.53f});
        if (oddLast) {
            String lastDue = Fmt.nice(DealActivity.dueDate(x.firstDue(), x.d.frequency, r.term - 1));
            p.boxes(new String[]{"NUMBER OF PAYMENTS", "AMOUNT OF PAYMENTS", "WHEN PAYMENTS ARE DUE"},
                    new String[]{"1", Fmt.money(r.lastPayment), "Final payment, " + lastDue}, new float[]{0.22f, 0.25f, 0.53f});
        }
        p.gap(4);
        p.flow(P.L, P.CW, 9, "**Late charge.** " + lateCharge(x));
        p.flow(P.L, P.CW, 9, "**Prepayment.** You may pay all or part of the unpaid balance at any time without penalty.");
        p.flow(P.L, P.CW, 9, "**Security interest.** You are giving a security interest in the vehicle being purchased.");
        p.flow(P.L, P.CW, 9, "**Additional information:** See the rest of this contract for any additional information about nonpayment, default, any required repayment in full before the scheduled date, prepayment refunds and penalties, and security interest.");
        p.gap(6);

        p.bar("ITEMIZATION OF AMOUNT FINANCED");
        p.moneyBold("1. Cash price", x.d.price);
        p.money("Gross trade-in allowance", x.d.tradeAllowance);
        p.money("Less payoff by Seller", x.d.tradePayoff);
        p.money("Net trade-in (if negative, enter 0 and see line 4A)", Math.max(0, x.d.tradeAllowance - x.d.tradePayoff));
        p.money("Cash", x.d.cashDown);
        p.moneyBold("2. Total down payment", r.totalDown);
        p.moneyBold("3. Unpaid balance of cash price (1 minus 2)", x.d.price - r.totalDown);
        p.gap(2);
        p.flow(P.L, P.CW, 9, "4. Other charges including amounts paid to others on your behalf (Seller may keep part of these amounts):");
        char letter = 'A';
        for (Charge c : charges(x)) p.money(letter++ + ". " + c.label, c.amount);
        if (x.d.docFee > 0) {
            p.gap(2);
            p.flow(P.L, P.CW, 8.5f, "**" + Legal.DOC_FEE + "**");
            p.gap(2);
        }
        p.moneyBold("Total other charges and amounts paid to others", otherCharges(x));
        p.moneyBold("5. Amount Financed (3 plus 4)", r.amountFinanced);
        p.gap(8);

        p.bar("OTHER TERMS");
        p.flow(P.L, P.CW, 8.5f, "**Finance charge.** The Seller figures the Finance Charge by the true daily earnings method: each day it earns 1/365 of the Annual Percentage Rate on the unpaid principal balance. Payments go first to finance charge earned, then to principal. The figures above assume you pay on the scheduled days. If you pay early or pay more, your Finance Charge will be less; if you pay late or miss a payment, it will be more.");
        p.flow(P.L, P.CW, 8.5f, "**Insurance.** You agree to keep the vehicle insured against loss and physical damage until this contract is paid in full, naming the Seller as loss payee. You may use a policy you already have or get one from any insurer authorized to do business in Texas.");
        p.gap(3);
        p.box(10, "**" + Legal.NO_LIABILITY + "**");
        p.gap(3);
        p.flow(P.L, P.CW, 8.5f, "**Default.** You will be in default if you do not pay any payment in full when it is due, or if you break any other promise in this contract. If you default, the Seller may use the remedies Texas law allows, including requiring you to pay the rest of what you owe at once and taking back the vehicle, after giving you any notice and chance to cure that the law requires.");
        p.flow(P.L, P.CW, 8.5f, "**Title.** The Seller will be shown as lienholder on the vehicle's title until this contract is paid in full.");
        p.flow(P.L, P.CW, 8.5f, warrantyLine(x));
        p.gap(3);
        p.box(8.5f, "In this box only, the word \"you\" refers to the Buyer. **" + Legal.BUYERS_GUIDE + "**");
        p.gap(3);
        p.flow(P.L, P.CW, 9, "**The Annual Percentage Rate may be negotiated with the Seller. The Seller may assign this contract and retain its right to receive a part of the Finance Charge.**");
        p.gap(3);
        p.box(10, "**NOTICE: " + Legal.HOLDER + "**");
        p.gap(3);
        String contact = x.dealer() + (Fmt.empty(x.p.phone()) ? "" : " at " + x.p.phone());
        p.box(8.5f, "For questions or complaints about this contract, contact " + contact + ". " + Legal.OCCC);
        p.gap(3);
        p.box(10, "**" + Legal.TO_BUYER + "**");
        p.gap(3);
        // The copy statement stays on the page with the signatures under it.
        String copy = "**" + Legal.COPY + "**";
        p.need(p.height(P.CW, 10, copy) + 82);
        p.flow(P.L, P.CW, 10, copy);
        p.signatures("Buyer signs", "Date", "Co-buyer signs", "Date");
        p.signatures("Seller: " + x.p.dealerName() + "  By", "Title", "", "");
        p.label = 6.5f;
    }

    private static String capital(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ---------- Payment schedule ----------

    static void schedule(P p, Data x) {
        Finance.Result r = x.r;
        p.footer = x.footer("Payment schedule");
        p.newPage();
        dealerHeader(p, x, "PAYMENT SCHEDULE");
        p.boxes(new String[]{"BUYER", "VEHICLE", "VIN"},
                new String[]{x.buyerName(), (x.yearStr() + " " + x.v.make + " " + x.v.model).trim(), x.v.vin}, new float[]{0.32f, 0.33f, 0.35f});
        p.boxes(new String[]{"AMOUNT FINANCED", "APR", "PAYMENT", "NUMBER OF PAYMENTS"},
                new String[]{Fmt.money(r.amountFinanced), Fmt.rate(x.d.apr) + " %", Fmt.money(r.payment) + " " + x.freq(), String.valueOf(r.term)},
                new float[]{0.25f, 0.15f, 0.35f, 0.25f});
        p.gap(8);
        List<Finance.Row> rows = Finance.amortize(r.amountFinanced, x.d.apr, r.term, x.d.frequency, r.payment);
        float[] cols = {P.L, P.L + 40, P.L + 170, P.L + 270, P.L + 370, P.L + 470};
        String[] head = {"#", "Due date", "Payment", "Interest", "Principal", "Balance"};
        p.tableHead(cols, head);
        String first = x.firstDue();
        for (Finance.Row row : rows) {
            if (p.need(13)) p.tableHead(cols, head);
            p.tableRow(cols, new String[]{String.valueOf(row.n), Fmt.nice(DealActivity.dueDate(first, x.d.frequency, row.n - 1)),
                    Fmt.money(row.payment), Fmt.money(row.interest), Fmt.money(row.principal), Fmt.money(row.balance)}, row.n % 2 == 0);
        }
        p.gap(8);
        p.flow(P.L, P.CW, 8.5f, "Dates and amounts assume each payment is made on its due date. Paying early lowers the interest; paying late raises it.");
    }

    // ---------- Title worksheet (for webDEALER / Form 130-U) ----------

    static void titleWorksheet(P p, Data x) {
        p.footer = x.footer("Title worksheet (internal)");
        p.newPage();
        dealerHeader(p, x, "TITLE APPLICATION WORKSHEET");
        p.flow(P.L, P.CW, 9, "Worksheet for entering the title application in webDEALER or on the official Form 130-U from txdmv.gov. Check each item against the title and the buyer's ID. This page is not a state form.");
        p.gap(6);
        p.bar("VEHICLE");
        p.kv("VIN", x.v.vin);
        p.kv("Year / make / model", (x.yearStr() + " " + x.v.make + " " + x.v.model + " " + Fmt.nz(x.v.trim)).trim());
        p.kv("Body style", x.v.body);
        p.kv("Major color", x.v.color);
        p.kv("Odometer reading", x.miles());
        p.kv("Stock #", x.v.stock);
        p.gap(6);
        p.bar("APPLICANT (BUYER)");
        p.kv("Name", x.buyerName());
        p.kv("ID / driver license", (Fmt.nz(x.c.dlNumber) + (Fmt.empty(x.c.dlState) ? "" : " (" + x.c.dlState + ")")).trim());
        p.kv("License expires", Fmt.nice(x.c.dlExpiry));
        if (x.co != null) p.kv("Second applicant", x.cobuyerName() + (Fmt.empty(x.co.dlNumber) ? "" : "  ·  " + x.co.dlNumber + " (" + x.co.dlState + ")"));
        if (!Fmt.empty(x.c.get("county"))) p.kv("County", x.c.get("county"));
        p.kv("Date of birth", Fmt.nice(x.c.dob));
        p.kv("Mailing address", x.buyerAddress());
        p.kv("Phone / email", (Fmt.nz(x.c.phone) + "  " + Fmt.nz(x.c.email)).trim());
        p.gap(6);
        p.bar("SALE AND TAX");
        p.kv("Date of sale", x.date());
        p.kv("Sales price", Fmt.money(x.d.price));
        p.kv("Trade-in allowance", x.d.tradeAllowance > 0 ? Fmt.money(x.d.tradeAllowance) + "  (" + (x.tradeName() + " " + x.d.get("trade_vin")).trim() + ")" : "None");
        p.kv("Taxable amount", Fmt.money(Math.max(0, x.d.price - x.d.tradeAllowance)));
        p.kv("Tax rate", "wholesale".equals(x.d.type) ? "None (wholesale)" : x.in.taxExempt ? "None (" + ("resale".equals(x.d.get("tax_status")) ? "resale" : "leaving Texas") + ")" : Fmt.rate(x.d.taxRate) + " %");
        p.kv("Motor vehicle sales tax", Fmt.money(x.r.salesTax));
        p.kv("Title and registration fees", Fmt.money(x.govFees()));
        p.gap(6);
        p.bar("LIENHOLDER");
        if ("bhph".equals(x.d.type)) {
            p.kv("First lienholder", x.p.dealerName());
            p.kv("Lienholder address", x.dealerAddress());
            p.kv("Date of lien", x.date());
        } else if ("finance".equals(x.d.type)) {
            p.kv("First lienholder", Fmt.empty(x.d.lender) ? "(lender's name and address from the contract)" : x.d.lender);
            if (!x.d.get("lender_address").isEmpty()) p.kv("Lienholder address", x.d.get("lender_address"));
            p.kv("Date of lien", x.date());
        } else {
            p.kv("First lienholder", "None (cash deal)");
        }
        p.gap(6);
        p.bar("SELLER");
        p.kv("Dealer", x.p.dealerName());
        p.kv("Dealer license (GDN)", x.p.license());
        p.kv("Address", x.dealerAddress());
    }

    // ---------- Deal recap (internal) ----------

    static void recap(P p, Data x) {
        Finance.Result r = x.r;
        p.footer = x.footer("Deal recap (internal, not for the buyer)");
        p.newPage();
        dealerHeader(p, x, "DEAL RECAP");
        p.kv("Buyer", x.buyerName() + (Fmt.empty(x.c.phone) ? "" : "  ·  " + x.c.phone));
        if (x.co != null) p.kv("Co-buyer", x.cobuyerName());
        if (!Fmt.empty(x.d.get("salesperson"))) p.kv("Salesperson", x.d.get("salesperson"));
        p.kv("Vehicle", ("#" + Fmt.nz(x.v.stock) + "  " + x.yearStr() + " " + x.v.make + " " + x.v.model).trim());
        p.kv("Deal type", Ui.label(Ui.DEAL_TYPE, Ui.DEAL_TYPE_L, x.d.type) + (Fmt.empty(x.d.lender) ? "" : " (" + x.d.lender + ")"));
        p.kv("Stage", Ui.label(Ui.STAGE, Ui.STAGE_L, x.d.stage));
        p.kv("Days in stock", String.valueOf(x.v.daysInStock()));
        p.gap(6);
        p.bar("FRONT END");
        p.money("Sale price", x.d.price);
        p.money("Vehicle cost", -x.v.cost);
        p.money("Recon / repairs", -x.v.recon);
        if (Sync.linked()) {
            // The same front gross the website shows.
            p.money("Doc fee", x.d.docFee);
            if (x.v.num("pack") > 0) p.money("Pack", -x.v.num("pack"));
        }
        p.moneyBold("Front gross", Finance.front(x.d.price, x.d.docFee, x.v));
        if (x.d.tradeAllowance > 0) p.money("Trade allowance (" + x.tradeName() + ")", x.d.tradeAllowance);
        if (!Sync.linked()) p.money("Doc fee", x.d.docFee);
        if (x.d.num("back_gross") != 0) p.money("Back-end gross", x.d.num("back_gross"));
        p.gap(6);
        p.bar("PRODUCTS AND FINANCING");
        p.money("Service contract (sale price)", x.d.serviceContract);
        p.money("GAP (sale price)", x.d.gap);
        p.money("Cash down", x.d.cashDown);
        if (x.d.financed()) {
            p.money("Amount financed", r.amountFinanced);
            p.kv("APR / term", Fmt.rate(x.d.apr) + " %  ·  " + r.term + " payments, " + x.freq());
            p.money("Payment", r.payment);
            p.money("Finance charge (interest over the term)", r.financeCharge);
            p.money("Total of payments", r.totalOfPayments);
        } else {
            p.money("Total collected", r.totalCashPrice + r.negativeEquity);
        }
        if (!Fmt.empty(x.d.notes)) {
            p.gap(6);
            p.bar("NOTES");
            p.flow(P.L, P.CW, P.VALUE, x.d.notes);
        }
    }

    // ---------- Drawing helper ----------

    static class P {
        static final float W = 612, H = 792, L = 40, R = 572, CW = R - L, BOTTOM = H - 48;
        final PdfDocument doc = new PdfDocument();
        PdfDocument.Page page;
        Canvas cv;
        float y;
        int n;
        String footer;
        /** The footer of the page being drawn, kept so the next form's footer doesn't land on it. */
        private String pageFooter;
        /** Blank forms: amounts of zero print as empty space to fill by hand. */
        boolean blank;
        /** Everything filled in is this size and never bold, in the same font as on the official forms and the website. */
        static final float VALUE = OfficialForms.SIZE;
        private static Typeface regular = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL), boldFace = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
        private static boolean ours;

        static void fonts(Context c) {
            if (ours) return;
            try {
                Typeface r = Typeface.createFromAsset(c.getAssets(), "fonts/LiberationSans-Regular.ttf"), b = Typeface.createFromAsset(c.getAssets(), "fonts/LiberationSans-Bold.ttf");
                regular = r;
                boldFace = b;
                ours = true;
            } catch (RuntimeException ignored) {
                // The phone's own font is close enough to print with.
            }
        }

        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

        P() {
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(0.8f);
            stroke.setColor(0xFF000000);
            fill.setStyle(Paint.Style.FILL);
        }

        Paint font(float size, boolean bold) {
            // Letter widths in fractions of a point, as paper has them, not rounded to the screen's.
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.LINEAR_TEXT_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
            p.setTypeface(bold ? boldFace : regular);
            p.setTextSize(size);
            p.setColor(0xFF000000);
            return p;
        }

        void newPage() {
            finishPage();
            pageFooter = footer;
            n++;
            page = doc.startPage(new PdfDocument.PageInfo.Builder((int) W, (int) H, n).create());
            cv = page.getCanvas();
            y = 42;
        }

        void finishPage() {
            if (page == null) return;
            if (pageFooter != null) {
                Paint f = font(7.5f, false);
                f.setColor(0xFF555555);
                cv.drawText(pageFooter, L, H - 24, f);
            }
            doc.finishPage(page);
            page = null;
        }

        /** Starts a new page if h points don't fit. Returns true when it did. */
        boolean need(float h) {
            if (page == null || y + h > BOTTOM) {
                newPage();
                return true;
            }
            return false;
        }

        void gap(float h) {
            y += snug > 0 ? h * 0.6f : h;
        }

        void text(String s, float size, boolean bold) {
            need(size * 1.4f);
            y += size;
            cv.drawText(s, L, y, font(size, bold));
            y += size * 0.35f;
        }

        void textRight(String s, float size, boolean bold) {
            Paint p = font(size, bold);
            p.setTextAlign(Paint.Align.RIGHT);
            y += size;
            cv.drawText(s, R, y, p);
            y += size * 0.35f;
        }

        /** Wrapped text. Parts between ** are bold. */
        void flow(float x, float w, float size, String s) {
            // A short paragraph or a notice starts on the next page before it breaks across two.
            float h = height(w, size, s);
            if (h < 100) need(h);
            wrap(x, w, size, s, true);
        }

        /** How tall the text will be, without drawing it. */
        float height(float w, float size, String s) {
            return wrap(0, w, size, s, false);
        }

        private float wrap(float x, float w, float size, String s, boolean draw) {
            Paint reg = font(size, false), bold = font(size, true);
            float lh = size * 1.32f, tall = 0;
            List<String> words = new ArrayList<>();
            List<Boolean> isBold = new ArrayList<>();
            String[] parts = s.split("\\*\\*", -1);
            for (int i = 0; i < parts.length; i++) {
                for (String wd : parts[i].split(" ")) {
                    if (wd.isEmpty()) continue;
                    words.add(wd);
                    isBold.add(i % 2 == 1);
                }
            }
            float space = reg.measureText(" ");
            int i = 0;
            while (i < words.size()) {
                float used = 0;
                int j = i;
                while (j < words.size()) {
                    float ww = (isBold.get(j) ? bold : reg).measureText(words.get(j));
                    float add = (j == i ? 0 : space) + ww;
                    if (used + add > w && j > i) break;
                    used += add;
                    j++;
                }
                tall += lh;
                if (draw) {
                    need(lh);
                    float xx = x;
                    float base = y + size;
                    for (int k = i; k < j; k++) {
                        Paint pp = isBold.get(k) ? bold : reg;
                        if (k > i) xx += space;
                        cv.drawText(words.get(k), xx, base, pp);
                        xx += pp.measureText(words.get(k));
                    }
                    y += lh;
                }
                i = j;
            }
            return tall;
        }

        void indentFlow(float size, String s) {
            flow(L + 18, CW - 18, size, s);
        }

        /** Narrows the letters when the words are wider than their place. */
        private static void squeeze(Paint t, String s, float room) {
            t.setTextScaleX(1);
            float w = t.measureText(s);
            if (w > room) t.setTextScaleX(room / w);
        }

        void bar(String s) {
            need(26);
            fill.setColor(0xFF1A1A1A);
            float h = snug > 0 ? 14 : 17;
            cv.drawRect(L, y, R, y + h, fill);
            Paint t = font(9.5f, true);
            t.setColor(0xFFFFFFFF);
            squeeze(t, s, CW - 12);
            cv.drawText(s, L + 6, y + h - 4 - (snug > 0 ? 0 : 0.5f), t);
            y += h + (snug > 0 ? 2 : 4);
        }

        private void box(float x, float top, float size) {
            cv.drawRect(x, top, x + size, top + size, stroke);
        }

        private void tick(float x, float top, float size) {
            Paint t = new Paint(stroke);
            t.setStrokeWidth(1.6f);
            cv.drawLine(x + 2, top + 2, x + size - 2, top + size - 2, t);
            cv.drawLine(x + size - 2, top + 2, x + 2, top + size - 2, t);
        }

        void check(boolean checked, float size, String s) {
            checkAt(L, checked, size, s);
        }

        void indentCheck(boolean checked, float size, String s) {
            checkAt(L + 18, checked, size, s);
        }

        void checkAt(float x, boolean checked, float size, String s) {
            need(size * 1.5f);
            float bs = Math.max(9, size * 0.95f);
            float top = y + 1;
            box(x, top, bs);
            if (checked) tick(x, top, bs);
            flow(x + bs + 6, R - x - bs - 6, size, s);
            y += 2;
        }

        /** A row of labeled boxes, like a printed form. */
        float label = 6.5f;

        void boxes(String[] labels, String[] values, float[] fractions) {
            Paint lab = font(label, false);
            Paint val = font(VALUE, false);
            // A long value wraps and the row grows: nothing on a contract or a notice may be cut off.
            List<List<String>> text = new ArrayList<>();
            int most = 1;
            for (int i = 0; i < labels.length; i++) {
                text.add(wrap(values[i] == null ? "" : values[i], val, fractions[i] * CW - 7));
                most = Math.max(most, text.get(i).size());
            }
            boolean named = false; // rows under a heading row have no labels and need no room for them
            for (String l : labels) named |= !l.isEmpty();
            float base = named ? 19.5f : 12.5f, h = base + (snug > 0 ? 3 : 5) + 11.5f * (most - 1), x = L;
            need(h + 2);
            for (int i = 0; i < labels.length; i++) {
                float w = fractions[i] * CW;
                cv.drawRect(x, y, x + w, y + h, stroke);
                squeeze(lab, labels[i], w - 5);
                cv.drawText(labels[i], x + 3, y + 8, lab);
                for (int k = 0; k < text.get(i).size(); k++) cv.drawText(text.get(i).get(k), x + 4, y + base + 11.5f * k, val);
                x += w;
            }
            y += h;
        }

        static List<String> wrap(String s, Paint p, float w) {
            List<String> out = new ArrayList<>();
            String rest = s.trim();
            while (p.measureText(rest) > w) {
                int n = Math.max(1, p.breakText(rest, true, w, null));
                if (n >= rest.length()) break;
                int space = rest.lastIndexOf(' ', n);
                if (space > 0) n = space;
                out.add(rest.substring(0, n).trim());
                rest = rest.substring(n).trim();
            }
            out.add(rest);
            return out;
        }

        /** Truth in Lending box: five cells with heading, meaning and amount. */
        void tila(String[] heads, String[] meanings, String[] values) {
            float h = 112;
            need(h + 4);
            float w = CW / heads.length;
            stroke.setStrokeWidth(1.6f);
            cv.drawRect(L, y, R, y + h, stroke);
            stroke.setStrokeWidth(0.8f);
            for (int i = 0; i < heads.length; i++) {
                float x = L + i * w;
                if (i > 0) cv.drawLine(x, y, x, y + h, stroke);
                float save = y;
                flow(x + 4, w - 8, i < 2 ? 8.5f : 8, i < 2 ? "**" + heads[i] + "**" : "**" + heads[i] + "**");
                flow(x + 4, w - 8, 8, meanings[i]);
                y = save;
                Paint v = font(VALUE, false);
                cv.drawText(values[i], x + 4, save + h - 8, v);
            }
            y += h;
        }

        void money(String label, double amount) {
            moneyLine(label, amount, false);
        }

        void moneyBold(String label, double amount) {
            moneyLine(label, amount, true);
        }

        private void moneyLine(String label, double amount, boolean bold) {
            line(label, amount == 0 ? blank ? "" : "$0.00" : amount < 0 ? "(" + Fmt.money(-amount) + ")" : Fmt.money(amount), bold);
        }

        /** 0 is the usual spacing, 1 is tighter, 2 also puts lines of money in two columns. Type sizes stay the same. */
        int snug;
        private List<Object[]> cols;

        /** Lines of money from here to columnsEnd() go in two columns, down the left and then the right. */
        void columns() {
            cols = new ArrayList<>();
        }

        void columnsEnd() {
            if (cols == null) return;
            List<Object[]> l = cols;
            cols = null;
            int left = (l.size() + 1) / 2;
            float half = (CW - 14) / 2f, start, end = 0;
            float[] tall = new float[2];
            for (int i = 0; i < l.size(); i++) tall[i < left ? 0 : 1] += lineHeight(l.get(i), half);
            need(Math.max(tall[0], tall[1]));
            start = y;
            for (int i = 0; i < l.size(); i++) {
                if (i == left) y = start;
                Object[] o = l.get(i);
                put(o, i < left ? L : L + half + 14, half);
                end = Math.max(end, y);
            }
            y = end;
        }

        private float lineHeight(Object[] o, float w) {
            return (snug > 0 ? 13 : 15) + 11.5f * (wrap((String) o[0], font(9.5f, (Boolean) o[2]), w - (w < CW ? 72 : 120)).size() - 1);
        }

        private void put(Object[] o, float left, float w) {
            Paint l = font(9.5f, (Boolean) o[2]), a = font(VALUE, false);
            List<String> lines = wrap((String) o[0], l, w - (w < CW ? 72 : 120));
            float h = lineHeight(o, w), base = snug > 0 ? 10 : 11;
            a.setTextAlign(Paint.Align.RIGHT);
            for (int k = 0; k < lines.size(); k++) cv.drawText(lines.get(k), left + 4, y + base + 11.5f * k, l);
            cv.drawText((String) o[1], left + w - 4, y + base, a);
            Paint dots = new Paint(stroke);
            dots.setColor(0xFFBBBBBB);
            cv.drawLine(left, y + h - 0.5f, left + w, y + h - 0.5f, dots);
            y += h;
        }

        /** A statement with a short line beside it for each buyer's initials. */
        void initials(String s, boolean two) {
            float each = 58, gap = 10, room = (each + gap) * (two ? 2 : 1), h = Math.max(24, height(CW - room - 6, 10, s) + 6);
            need(h);
            float top = y;
            flow(L, CW - room - 6, 10, s);
            Paint lab = font(7.5f, false);
            for (int i = 0; i < (two ? 2 : 1); i++) {
                float x = R - room + gap + i * (each + gap);
                cv.drawLine(x, top + h - 9, x + each, top + h - 9, stroke);
                cv.drawText(i == 0 ? "Buyer" : "Co-buyer", x, top + h - 1, lab);
            }
            y = top + h;
        }

        /** The initials at the foot of a page, below everything else on it. */
        void pageInitials(boolean two) {
            float each = 58, gap = 10, from = R - (each + gap) * (two ? 2 : 1) + gap;
            Paint lab = font(7.5f, false), say = font(8.5f, false);
            cv.drawText("Initials for this page", from - 8 - say.measureText("Initials for this page"), H - 40, say);
            for (int i = 0; i < (two ? 2 : 1); i++) {
                float x = from + i * (each + gap);
                cv.drawLine(x, H - 40, x + each, H - 40, stroke);
                cv.drawText(i == 0 ? "Buyer" : "Co-buyer", x, H - 32, lab);
            }
        }

        /** A label on the left and a value on the right, over a dotted line. */
        void line(String label, String value, boolean bold) {
            Object[] o = {label, value, bold};
            if (cols != null) {
                cols.add(o);
                return;
            }
            need(lineHeight(o, CW));
            put(o, L, CW);
        }

        void kv(String label, String value) {
            Paint l = font(9, false);
            l.setColor(0xFF555555);
            float save = y;
            need(14);
            if (y < save) save = y;
            cv.drawText(label, L + 4, y + 10.5f, l);
            float y0 = y;
            flow(L + 170, CW - 170, VALUE, value == null || value.isEmpty() ? "—" : value);
            if (y < y0 + 14) y = y0 + 14;
        }

        /** Text in a ruled box, for notices. */
        void box(float size, String s) {
            need(height(CW - 12, size, s) + 9); // all of it on one page, so the frame goes around it
            float start = y;
            y += 5;
            flow(L + 6, CW - 12, size, s);
            y += 4;
            cv.drawRect(L, start, R, y, stroke);
            y += 2;
        }

        /** Two blank signature lines side by side, each with a date line. Labels only, never filled in. */
        void signatures(String a, String aDate, String b, String bDate) {
            need(38);
            y += snug > 0 ? 22 : 26;
            float half = (CW - 20) / 2f;
            Paint lab = font(Math.max(7.5f, label), false);
            sig(L, half, a, aDate, lab);
            if (!b.isEmpty()) sig(L + half + 20, half, b, bDate, lab);
            y += 14;
        }

        private void sig(float x, float w, String label, String date, Paint lab) {
            float lineW = date.isEmpty() ? w : w - 70;
            cv.drawLine(x, y, x + lineW, y, stroke);
            cv.drawText(label, x, y + 9, lab);
            if (!date.isEmpty()) {
                cv.drawLine(x + lineW + 10, y, x + w, y, stroke);
                cv.drawText(date, x + lineW + 10, y + 9, lab);
            }
        }

        void tableHead(float[] cols, String[] head) {
            need(16);
            fill.setColor(0xFFE6E6E6);
            cv.drawRect(L, y, R, y + 14, fill);
            Paint b = font(8.5f, true);
            for (int i = 0; i < head.length; i++) cv.drawText(head[i], cols[i] + 3, y + 10, b);
            y += 15;
        }

        void tableRow(float[] cols, String[] cells, boolean shade) {
            if (shade) {
                fill.setColor(0xFFF4F4F4);
                cv.drawRect(L, y, R, y + 12.5f, fill);
            }
            Paint f = font(VALUE, false);
            for (int i = 0; i < cells.length; i++) cv.drawText(cells[i], cols[i] + 3, y + 10, f);
            y += 12.5f;
        }

        void writeTo(File f) throws Exception {
            finishPage();
            FileOutputStream out = new FileOutputStream(f);
            try {
                doc.writeTo(out);
            } finally {
                out.close();
                doc.close();
            }
        }
    }
}
