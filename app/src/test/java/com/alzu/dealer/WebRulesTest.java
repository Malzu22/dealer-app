package com.alzu.dealer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowCanvas;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** The phone's rules, pack contents and printed words against the website's own files. Needs node. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, application = android.app.Application.class)
public class WebRulesTest {
    private final Context c = RuntimeEnvironment.getApplication();
    private Prefs prefs;
    private JSONObject dealer;

    @Before
    public void setUp() throws Exception {
        dealer = lot();
        OfficialForms.app = c;
        OfficialForms.folder = new File(System.getProperty("repo", ".."), "app/src/main/assets");
        prefs = new Prefs(c);
        prefs.fromDealer(dealer);
    }

    static JSONObject lot() throws Exception {
        return new JSONObject().put("name", "Example Test Motors LLC").put("street", "100 Sample Lot Rd").put("city", "Austin").put("county", "Travis").put("state", "TX").put("zip", "78799")
                .put("phone", "(512) 555-0100").put("email", "office@example.test").put("license", "P000000").put("complaints", "Sales manager").put("lateFee", 15).put("lateDays", 10);
    }

    /** Runs a script beside a copy of the website's scripts. It gets the input as IN and prints its answer. */
    static String node(String script, Object in) throws Exception {
        File js = new File(System.getProperty("logic", System.getProperty("repo", "..") + "/web/js/logic.js")).getParentFile(), web = js.getParentFile();
        Assume.assumeTrue("no " + js, new File(js, "compliance.js").exists());
        File dir = Files.createTempDirectory("webrules").toFile();
        new File(dir, "js").mkdir();
        new File(dir, "forms").mkdir();
        for (File f : js.listFiles()) if (f.getName().endsWith(".js")) Files.copy(f.toPath(), new File(dir, "js/" + f.getName()).toPath());
        Files.copy(new File(web, "forms/agreement.json").toPath(), new File(dir, "forms/agreement.json").toPath());
        Files.copy(new File(web, "forms/official.json").toPath(), new File(dir, "forms/official.json").toPath());
        write(new File(dir, "package.json"), "{\"type\":\"module\"}");
        write(new File(dir, "in.json"), in.toString());
        write(new File(dir, "run.js"), "import {readFileSync} from 'fs';\n"
                + "globalThis.fetch=async u=>({ok:true,json:async()=>JSON.parse(readFileSync(u))});\n" // forms.js reads its box list this way
                + "const L=await import('./js/logic.js'),CP=await import('./js/compliance.js'),R=await import('./js/records.js'),T=await import('./js/tax.js'),FM=await import('./js/forms.js');\n"
                + "const IN=JSON.parse(readFileSync(new URL('./in.json',import.meta.url)));\n" + script);
        Process p;
        try {
            p = new ProcessBuilder("node", new File(dir, "run.js").getPath()).redirectErrorStream(true).start();
        } catch (java.io.IOException e) {
            Assume.assumeNoException("node isn't installed", e);
            return "";
        }
        String out = FakeCloud.read(p.getInputStream());
        assertEquals(out, 0, p.waitFor());
        return out;
    }

    private static void write(File f, String s) throws Exception {
        Files.write(f.toPath(), s.getBytes("UTF-8"));
    }

    private static <T> T any(Random r, T... of) {
        return of[r.nextInt(of.length)];
    }

    @org.junit.After
    public void tearDown() {
        OfficialForms.folder = null;
    }

    @Test
    public void sameDatesAndWarnings() throws Exception {
        Random r = new Random(27);
        JSONArray in = new JSONArray();
        String today = "2026-12-27";
        for (int i = 0; i < 4000; i++) {
            String date = Fmt.addDays(today, r.nextInt(12) == 0 ? r.nextInt(2000) - 1500 : r.nextInt(400) - 350);
            in.put(new JSONObject().put("date", date).put("type", any(r, "cash", "finance", "bhph", "bhph", "wholesale")).put("stage", any(r, "pending", "sold", "in_transit"))
                    .put("tax_status", any(r, "", "deferred", "out_of_state", "resale")).put("frequency", any(r, Finance.FREQ_KEYS)).put("term", 1 + r.nextInt(80))
                    .put("first_due", r.nextInt(9) == 0 ? "" : Fmt.addDays(date, r.nextInt(70) - 5)).put("price", r.nextInt(5) == 0 ? 0 : 9000).put("cash_down", any(r, 0, 500, 12000)).put("lender", any(r, "", "Bank"))
                    .put("trade_vin", any(r, "", "", "1HGCM82633A004352", "1HGCM82634A004352", "1HGCM8263OA004352", "1HGCM82633A00435", "1HGCM82633A0043-2"))
                    .put("year", any(r, 0, 1998, 2006, 2010, 2011, 2012, 2020, 2027)).put("phone", any(r, "", "(210) 555-0142", "1 210 555 0142", "555-0142", "210555014277"))
                    .put("dob", any(r, "", "1990-07-04", "2008-12-27", "2008-12-28", "2015-01-01", "1900-01-01", "1916-12-01")));
        }
        JSONArray web = new JSONArray(node("const t='" + today + "';console.log(JSON.stringify(IN.map(d=>({first:CP.firstDueDate(d.date,d.frequency),"
                + "title:d.type==='wholesale'||d.tax_status==='out_of_state'?'':CP.titleDue(d),odo:CP.odometerNeeded(d.year,+d.date.slice(0,4)),off:CP.firstPaymentOff(d),"
                + "deal:R.dealSanity(d,CP.firstPaymentOff(d),t),person:R.customerWarnings(d,t)}))))", in));
        int asked = 0;
        for (int i = 0; i < in.length(); i++) {
            JSONObject o = in.getJSONObject(i), w = web.getJSONObject(i);
            Db.Deal d = new Db.Deal();
            d.date = o.getString("date");
            d.type = o.getString("type");
            d.stage = o.getString("stage");
            d.frequency = o.getString("frequency");
            d.term = o.getInt("term");
            d.firstDue = o.getString("first_due");
            d.price = o.getDouble("price");
            d.cashDown = o.getDouble("cash_down");
            d.lender = o.getString("lender");
            d.set("trade_vin", o.getString("trade_vin"));
            String m = o + " website " + w;
            assertEquals(m, w.getString("first"), Compliance.firstDue(d.date, d.frequency));
            assertEquals(m, w.getString("title"), Compliance.titleDue(d.date, d.type, o.getString("tax_status")));
            assertEquals(m, w.getBoolean("odo"), Compliance.odometerNeeded(o.getInt("year"), Docs.year(d.date)));
            assertEquals(m, w.getString("off"), Compliance.firstPaymentOff(d.date, d.firstDue, d.frequency, d.term));
            assertEquals(m, w.getJSONArray("deal").toString(), new JSONArray(Compliance.dealWarnings(d, today)).toString());
            assertEquals(m, w.getJSONArray("person").toString(), new JSONArray(Compliance.customerWarnings(o.getString("phone"), o.getString("dob"), today)).toString());
            if (w.getJSONArray("deal").length() > 0) asked++;
        }
        assertTrue("enough warnings: " + asked, asked > 500);
    }

    static Db.Deal deal(JSONObject o) {
        Db.Deal d = new Db.Deal();
        d.dealNo = o.optString("deal_no");
        d.type = o.optString("type");
        d.date = o.optString("date");
        d.lender = o.optString("lender");
        d.price = o.optDouble("price", 0);
        d.docFee = o.optDouble("doc_fee", 0);
        d.taxRate = o.optDouble("tax_rate", 0);
        d.titleFees = o.optDouble("title_fees", 0);
        d.gap = o.optDouble("gap", 0);
        d.serviceContract = o.optDouble("service_contract", 0);
        d.otherFees = o.optDouble("other_fees", 0);
        d.tradeDesc = o.optString("trade_desc");
        d.tradeAllowance = o.optDouble("trade_allowance", 0);
        d.tradePayoff = o.optDouble("trade_payoff", 0);
        d.cashDown = o.optDouble("cash_down", 0);
        d.apr = o.optDouble("apr", 0);
        d.term = o.optInt("term");
        d.frequency = o.optString("frequency", "monthly");
        d.firstDue = o.optString("first_due");
        for (String k : new String[]{"trade_vin", "trade_year", "trade_make", "trade_model", "trade_miles", "trade_plate", "tax_status", "vit_type", "inv_tax_rate", "lender_address", "papers"}) if (o.has(k)) d.set(k, o.opt(k));
        for (String[] f : Finance.FEE_LINES) if (o.has(f[0])) d.set(f[0], o.opt(f[0]));
        return d;
    }

    private static List<String> list(JSONArray a) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) l.add(a.optString(i));
        return l;
    }

    /** A starting pack, or a handful of forms the way someone would pick them. */
    private static List<String> somePack(Random r) {
        List<Packs.Pack> l = Packs.starting();
        if (r.nextInt(3) > 0) return l.get(r.nextInt(l.size())).all();
        String[] any = {Docs.BILL_OF_SALE, Docs.OWN_BOS, Docs.OWN_ODO, Docs.OWN_MVPA, Docs.CASH_BOS, Docs.PURCHASE_AGREEMENT, Docs.ODOMETER, Docs.TX_130U, Docs.TX_POA, Docs.TX_POA_CO, Docs.WE_OWE, Docs.BUYERS_GUIDE, Docs.RECEIPT, Docs.CONTRACT, Docs.BRAND_ACK, Docs.PAYOFF, Docs.AS_IS};
        java.util.LinkedHashSet<String> s = new java.util.LinkedHashSet<>();
        for (int i = 0; i < 1 + r.nextInt(7); i++) s.add(any[r.nextInt(any.length)]);
        return new ArrayList<>(s);
    }

    /** The cash packs as version 3 saved them, and one of their own with our bill of sale in it. */
    private static JSONArray v3() throws Exception {
        return new JSONArray().put(new JSONObject().put("id", "cash_clean").put("name", "Cash deal, clean title").put("for", "cash").put("items", new JSONArray(Arrays.asList("tx_130u", "cash_bos", "odometer", "purchase_agreement", "buyers_guide", "tx_poa", "tx_poa_co"))))
                .put(new JSONObject().put("id", "m3").put("name", "Ours").put("for", "cash").put("mine", true).put("items", new JSONArray(Arrays.asList("cash_bos", "odometer"))));
    }

    /** The dealership's packs mean the same on the phone and the website: starting, old and their own. */
    @Test
    public void samePacks() throws Exception {
        JSONArray old = new JSONArray().put(new JSONObject().put("id", "cash").put("name", "Cash deal pack").put("for", "cash").put("items", new JSONArray(Arrays.asList("bill_of_sale receipt tx_poa_co tx_poa tx_130u insurance odometer airbag optional_products contact_consent buyers_guide we_owe".split(" ")))))
                .put(new JSONObject().put("id", "basic").put("name", "Basic").put("for", "cash").put("items", new JSONArray(Arrays.asList("bill_of_sale", "buyers_guide_dd"))));
        JSONArray own = new JSONArray(Packs.json(Packs.starting()).toString()).put(new JSONObject().put("id", "m1").put("name", "Mine").put("for", "cash").put("mine", true).put("items", new JSONArray(Arrays.asList("we_owe", "buyers_guide"))))
                .put(new JSONObject().put("id", "m2").put("name", "Newer").put("for", "finance").put("mine", true).put("items", new JSONArray(Arrays.asList("we_owe", "window_sticker"))));
        JSONArray in = new JSONArray().put(new JSONObject()).put(new JSONObject().put("packs", old)).put(new JSONObject().put("packs", old).put("packsV", 3)).put(new JSONObject().put("packs", own).put("packsV", 3)).put(new JSONObject().put("packs", v3()).put("packsV", 3)).put(new JSONObject().put("packs", v3()).put("packsV", 4)).put(new JSONObject().put("packs", v3()));
        JSONArray web = new JSONArray(node("console.log(JSON.stringify(IN.map(d=>({packs:FM.packsOf(d).map(p=>[p.id,p.name,p.for,!!p.brand,!!p.mine,p.items.join()].join('|')),fits:['cash','finance','bhph','wholesale'].flatMap(t=>['','rebuilt'].map(brand=>FM.packFor(d,{type:t},{brand}).id))}))))", in));
        for (int i = 0; i < in.length(); i++) {
            List<Packs.Pack> l = Packs.of(in.getJSONObject(i).optJSONArray("packs"), in.getJSONObject(i).optInt("packsV"));
            JSONArray mine = new JSONArray(), fits = new JSONArray();
            for (Packs.Pack p : l) {
                StringBuilder s = new StringBuilder();
                for (String k : p.all()) s.append(s.length() > 0 ? "," : "").append(k);
                mine.put(p.id() + "|" + p.name() + "|" + p.type() + "|" + p.brand() + "|" + p.mine() + "|" + s);
            }
            for (String t : new String[]{"cash", "finance", "bhph", "wholesale"}) for (String brand : new String[]{"", "rebuilt"}) {
                Db.Vehicle v = new Db.Vehicle();
                v.brand = brand;
                fits.put(Packs.fits(l, t, v).id());
            }
            assertEquals(web.getJSONObject(i).getJSONArray("packs").toString(), mine.toString());
            assertEquals(web.getJSONObject(i).getJSONArray("fits").toString(), fits.toString());
        }
        assertEquals("saved cash packs trade our own papers for the PDF spots", "[tx_130u, own_bos, own_odo, own_mvpa, buyers_guide, tx_poa, tx_poa_co]", Packs.of(v3(), 3).get(0).all().toString());
        // What the phone can't print is left out there but kept when the pack is saved.
        Packs.Pack newer = Packs.find(Packs.of(own, 3), "pack_m2");
        assertEquals("[we_owe]", newer.items().toString());
        assertTrue(Packs.json(Packs.with(Packs.of(own, 3), newer, false)).toString().contains("window_sticker"));
        assertEquals(own.length() - 1, Packs.with(Packs.of(own, 3), newer, true).size());
        assertEquals("[]", Packs.json(new ArrayList<Packs.Pack>()).toString());
    }

    @Test
    public void samePapersInEveryPack() throws Exception {
        Random r = new Random(99);
        JSONArray in = new JSONArray();
        for (int i = 0; i < 3000; i++) {
            JSONObject d = new JSONObject().put("type", any(r, "cash", "finance", "bhph", "wholesale")).put("date", any(r, "2026-12-10", "2031-02-01")).put("price", 9000)
                    .put("tax_status", any(r, "", "", "out_of_state", "resale", "deferred")).put("cash_down", any(r, 0, 500)).put("term", 24).put("apr", 18).put("frequency", "monthly");
            if (r.nextInt(3) == 0) d.put("gap", 500);
            if (r.nextInt(3) == 0) d.put("papers", new JSONObject().put("own_bos", JSONObject.NULL).put("own_odo", new JSONObject().put("id", "abc").put("name", "o.pdf").put("parts", 2)));
            if (r.nextInt(2) == 0) {
                d.put("trade_year", any(r, 0, 0, 2008, 2011, 2015)).put("trade_desc", any(r, "0", "", "2008 Kia Rio")).put("trade_make", any(r, "", "", "Kia"))
                        .put("trade_vin", any(r, "", "", "1HGCM82633A004352")).put("trade_allowance", any(r, 0, 0, 1500)).put("trade_payoff", any(r, 0, 0, 2500));
            }
            in.put(new JSONObject().put("d", d).put("v", new JSONObject().put("year", any(r, 0, 2006, 2010, 2011, 2019)).put("brand", any(r, "", "", "rebuilt", "flood", "salvage")).put("source", any(r, "", "auction", "repo")))
                    .put("co", r.nextInt(3) == 0).put("mine", r.nextInt(4) == 0).put("pack", new JSONArray(somePack(r))));
        }
        String[] each = {Docs.CONTRACT, Docs.SCHEDULE, Docs.TRADE_EQUITY, Docs.ODOMETER, Docs.ODOMETER_TRADE, Docs.TX_130U, Docs.TX_POA_CO, Docs.TX_POA_TRADE, Docs.TX_REBUILT, Docs.TX_VTN_TRADE, Docs.TX_14312, Docs.TX_14313, Docs.TX_SALVAGE_ACK, Docs.BRAND_ACK, Docs.PAYOFF, Docs.CASH_BOS, Docs.PURCHASE_AGREEMENT, Docs.BILL_OF_SALE};
        JSONArray web = new JSONArray(node("console.log(JSON.stringify(IN.map(o=>{if(o.co)o.d.cobuyer_id='x';const x=FM.context({deal:o.d,vehicle:o.v,cobuyer:o.co?{}:null});"
                + "return {best:FM.packFor({},o.d,o.v).id,trade:FM.hasTrade(o.d),pack:FM.packItems(o.pack,x,o.mine),one:FM.dealForms(o.d,o.v)}})))", in));
        for (int i = 0; i < in.length(); i++) {
            JSONObject o = in.getJSONObject(i), w = web.getJSONObject(i);
            Db.Vehicle v = new Db.Vehicle();
            v.year = o.getJSONObject("v").getInt("year");
            v.brand = o.getJSONObject("v").getString("brand");
            v.set("source", o.getJSONObject("v").getString("source"));
            Docs.Data x = new Docs.Data(deal(o.getJSONObject("d")), v, null, prefs);
            if (o.getBoolean("co")) x.co = new Db.Customer();
            assertEquals(o.toString(), w.getBoolean("trade"), x.trade());
            assertEquals(o.toString(), "pack_" + w.getString("best"), Packs.fits(Packs.starting(), x.d.type, v).key());
            assertEquals(o.toString(), w.getJSONArray("pack").toString(), new JSONArray(Docs.packItems(list(o.getJSONArray("pack")), o.getBoolean("mine"), x)).toString());
            List<String> offered = new ArrayList<>();
            for (String[] f : Docs.forDeal(x)) offered.add(f[0]);
            String one = w.getJSONArray("one").toString();
            for (String k : each) assertEquals(k + " " + o, one.contains("\"" + k + "\""), offered.contains(k));
        }
    }

    @Test
    public void sameWordsForNoticesAndChoices() throws Exception {
        JSONObject w = new JSONObject(node("console.log(JSON.stringify({legal:FM.LEGAL,tax:Object.entries(T.TAX_STATUS),vit:Object.entries(T.VIT_TYPES),fees:L.FEE_LINES.map(f=>[f[0],f[1]]),source:Object.keys(L.SOURCE),"
                + "repo:L.SOURCE.repo,deal:L.DEAL_FIELDS,customer:L.CUSTOMER_FIELDS}))", "0"));
        JSONObject l = w.getJSONObject("legal");
        String[][] same = {{"docFee", Docs.Legal.DOC_FEE}, {"buyersGuide", Docs.Legal.BUYERS_GUIDE}, {"holder", Docs.Legal.HOLDER}, {"toBuyer", Docs.Legal.TO_BUYER},
                {"noLiability", Docs.Legal.NO_LIABILITY}, {"copy", Docs.Legal.COPY}, {"occc", Docs.Legal.OCCC}, {"equity", Docs.Legal.EQUITY}, {"cosigner", Docs.Legal.COSIGNER}, {"ecoa", Docs.Legal.ECOA},
                {"denialReport", Docs.Legal.DENIAL_REPORT}, {"denialScore", Docs.Legal.DENIAL_SCORE}, {"denialOutside", Docs.Legal.DENIAL_OUTSIDE}};
        assertEquals("a notice the phone doesn't know", same.length, l.length());
        for (String[] s : same) assertEquals(l.getString(s[0]), s[1]);
        assertEquals(w.getJSONArray("tax").toString(), pairs(Ui.TAX_STATUS, Ui.TAX_STATUS_L, 0));
        assertEquals(w.getJSONArray("vit").toString(), pairs(Ui.VIT_TYPE, Ui.VIT_TYPE_L, 1));
        JSONArray fees = new JSONArray();
        for (String[] f : Finance.FEE_LINES) fees.put(new JSONArray(Arrays.asList(f[0], f[1])));
        assertEquals(w.getJSONArray("fees").toString(), fees.toString());
        assertEquals(w.getJSONArray("source").toString(), new JSONArray(Arrays.asList(Ui.SOURCE)).toString());
        assertEquals(w.getString("repo"), Ui.label(Ui.SOURCE, Ui.SOURCE_L, "repo"));
        for (String k : new String[]{"tax_status", "vit_type", "title_county", "title_filed", "note_sold", "lender_address"}) assertTrue(k, w.getJSONArray("deal").toString().contains("\"" + k + "\""));
        for (String k : new String[]{"ein", "gdn"}) assertTrue(k, w.getJSONArray("customer").toString().contains("\"" + k + "\""));
    }

    private static String pairs(String[] keys, String[] labels, int from) {
        JSONArray a = new JSONArray();
        for (int i = from; i < keys.length; i++) a.put(new JSONArray(Arrays.asList(keys[i], labels[i])));
        return a.toString();
    }

    // ---------- What the papers say ----------

    /** Draws a form and gives back its words in the order they were written. */
    static String printed(Docs.Data x, String key) {
        final List<Canvas> pages = new ArrayList<>();
        Docs.P p = new Docs.P() {
            @Override
            void newPage() {
                cv = new Canvas(Bitmap.createBitmap(612, 792, Bitmap.Config.ARGB_8888));
                pages.add(cv);
                y = 42;
            }

            @Override
            boolean need(float h) {
                if (y + h <= BOTTOM) return false;
                newPage();
                return true;
            }
        };
        p.blank = x.blank;
        Docs.draw(p, x, key);
        StringBuilder b = new StringBuilder();
        for (Canvas cv : pages) {
            ShadowCanvas s = Shadows.shadowOf(cv);
            for (int i = 0; i < s.getTextHistoryCount(); i++) b.append(s.getDrawnTextEvent(i).text).append(' ');
        }
        return b.toString().replaceAll("\\s+", " ");
    }

    static JSONObject trade(JSONObject d) throws Exception {
        return d.put("trade_vin", "1HGCM82633A004352").put("trade_year", 2012).put("trade_make", "Toyota").put("trade_model", "Corolla").put("trade_miles", 132000).put("trade_desc", "2012 Toyota Corolla");
    }

    static JSONObject sale(String type) throws Exception {
        return new JSONObject().put("deal_no", "904").put("type", type).put("date", "2026-12-10").put("price", 9900).put("doc_fee", 150).put("tax_rate", 6.25).put("inv_tax_rate", 0.194164)
                .put("title_fee", 33).put("reg_fee", 78).put("plate_fee", 10).put("insp_fee", 7.5).put("emissions_fee", 18.5).put("apr", 17.9).put("term", 78).put("frequency", "biweekly").put("cash_down", 2000);
    }

    /** Every sentence, box and amount the website prints on these forms is on the phone's too, word for word. */
    @Test
    public void papersSayWhatTheWebsitesSay() throws Exception {
        JSONArray in = new JSONArray();
        in.put(new JSONObject().put("d", trade(sale("bhph")).put("trade_allowance", 1000).put("trade_payoff", 1800).put("gap", 300).put("service_contract", 900).put("first_due", "2026-12-24").put("tax_status", "deferred")));
        in.put(new JSONObject().put("d", sale("bhph").put("title_fee", 0).put("reg_fee", 0).put("plate_fee", 0).put("insp_fee", 0).put("emissions_fee", 0).put("title_fees", 140).put("frequency", "monthly").put("term", 24).put("other_fees", 45).put("lender_fee", 20)));
        in.put(new JSONObject().put("d", trade(sale("finance")).put("trade_allowance", 3000).put("trade_payoff", 1000).put("lender", "Example Credit Union").put("vit_type", "FL")));
        in.put(new JSONObject().put("d", sale("cash").put("tax_status", "out_of_state").put("title_fee", 0).put("reg_fee", 0).put("insp_fee", 0).put("emissions_fee", 0)).put("brand", "rebuilt"));
        in.put(new JSONObject().put("d", trade(sale("cash")).put("trade_allowance", 1000).put("trade_payoff", 1800).put("service_contract", 900)));
        in.put(new JSONObject().put("d", sale("wholesale").put("tax_status", "resale").put("doc_fee", 0)));
        String[] forms = {Docs.BILL_OF_SALE, Docs.CASH_BOS, Docs.PURCHASE_AGREEMENT, Docs.CONTRACT, Docs.ODOMETER, Docs.ODOMETER_TRADE, Docs.BRAND_ACK, Docs.RECEIPT, Docs.PAYOFF, Docs.CREDIT_DENIAL, Docs.COSIGNER_NOTICE};
        JSONObject ana = new JSONObject().put("first", "Casey").put("last", "Sample").put("phone", "(210) 555-0101").put("email", "casey@example.test").put("street", "200 Test St").put("city", "San Antonio").put("state", "TX").put("zip", "78298").put("dl_number", "00000000").put("dl_state", "TX");
        JSONObject ben = new JSONObject().put("first", "Riley").put("last", "Cosample").put("street", "201 Test St").put("city", "San Antonio").put("state", "TX").put("zip", "78298");
        JSONObject car = new JSONObject().put("stock", "T4").put("vin", "1FTFW1ET9DFC10312").put("year", 2016).put("make", "Honda").put("model", "Civic").put("trim", "LX").put("body", "Sedan").put("color", "Blue").put("miles", 61234);
        JSONArray web = new JSONArray(node("const text=h=>h.replace(/<[^>]*>/g,' ').replace(/&#39;/g,\"'\").replace(/&quot;/g,'\"').replace(/&lt;/g,'<').replace(/&gt;/g,'>').replace(/&amp;/g,'&').replace(/\\s+/g,' ').trim();\n"
                + "const D=" + dealer + ",A=" + ana + ",B=" + ben + ",V=" + car + ";\n"
                // One entry per paragraph, notice, tick box, amount line, labeled box and black bar.
                + "const parts=h=>[...h.matchAll(/<(p|div) class=\"(pf-p|pf-init|pf-notice|pf-check|pf-money b|pf-money |pf-cell|pf-bar)\"[^>]*>(.*?)<\\/\\1>(?=<\\/div>|\\s*<|\\s*$)/gs)].map(m=>{let s=m[0];"
                + "if(/pf-money|pf-check/.test(m[2]))s=s.replace(/✕/g,'');if(m[2]==='pf-cell'){const i=h.indexOf(m[0]);s=h.slice(i,h.indexOf('</div></div>',i)+12);}return text(s);}).filter(Boolean);\n"
                + "console.log(JSON.stringify(IN.map(o=>{const x=FM.context({deal:o.d,vehicle:{...V,brand:o.brand||''},customer:A,cobuyer:B,dealer:D});"
                + "return Object.fromEntries(" + new JSONArray(Arrays.asList(forms)) + ".filter(k=>FM.dealForms({...o.d,cobuyer_id:'b'},{...V,brand:o.brand||''}).includes(k)).map(k=>[k,parts(FM.build(k,x))]))})))", in));
        int checked = 0;
        StringBuilder missing = new StringBuilder();
        for (int i = 0; i < in.length(); i++) {
            Db.Vehicle v = new Db.Vehicle();
            v.stock = "T4";
            v.vin = car.getString("vin");
            v.year = 2016;
            v.make = "Honda";
            v.model = "Civic";
            v.trim = "LX";
            v.body = "Sedan";
            v.color = "Blue";
            v.miles = 61234;
            v.brand = in.getJSONObject(i).optString("brand");
            Docs.Data x = new Docs.Data(deal(in.getJSONObject(i).getJSONObject("d")), v, person(ana), prefs);
            x.co = person(ben);
            JSONObject w = web.getJSONObject(i);
            for (String k : forms) {
                JSONArray parts = w.optJSONArray(k);
                if (parts == null) continue;
                String phone = printed(x, k);
                for (int n = 0; n < parts.length(); n++) {
                    // The phone writes money off as ($5.00) where the website writes -$5.00.
                    String want = parts.getString(n);
                    checked++;
                    if (!phone.contains(want) && !phone.contains(want.replaceAll("-(\\$[\\d,.]+)$", "($1)"))) missing.append(i).append(' ').append(k).append(": ").append(want).append('\n');
                }
            }
        }
        assertEquals("", missing.toString());
        assertTrue("enough compared: " + checked, checked > 400);
    }

    /** The two cash deal papers stay on their sheets even with long names, a trade and a second buyer. */
    @Test
    public void cashPapersFitTheirPages() throws Exception {
        JSONObject ana = new JSONObject().put("first", "Maximiliano-Alejandro").put("middle", "Christopher").put("last", "Fernandez de la Santisima Trinidad").put("phone", "(210) 555-0101").put("email", "maximiliano.fernandezdelasantisima@example-mail.test")
                .put("street", "98765 West Loop 1604 North Access Road, Apartment 1204").put("city", "San Antonio Heights").put("state", "TX").put("zip", "78298").put("dl_number", "00000000").put("dl_state", "TX");
        Db.Vehicle v = new Db.Vehicle();
        v.vin = "1FTFW1ET9DFC10312";
        v.year = 2016;
        v.make = "Mercedes-Benz";
        v.model = "Sprinter 2500 Crew";
        v.trim = "LX";
        v.body = "Extended Cargo Van";
        v.brand = "rebuilt";
        Docs.Data x = new Docs.Data(deal(trade(sale("cash")).put("trade_allowance", 1000).put("trade_payoff", 1800).put("service_contract", 900).put("other_fees", 25)), v, person(ana), prefs);
        x.co = person(ana);
        final int[] pages = {0};
        for (String k : new String[]{Docs.CASH_BOS, Docs.PURCHASE_AGREEMENT}) {
            pages[0] = 0;
            Docs.P p = new Docs.P() {
                @Override
                void newPage() {
                    cv = new Canvas(Bitmap.createBitmap(612, 792, Bitmap.Config.ARGB_8888));
                    pages[0]++;
                    y = 42;
                }

                @Override
                boolean need(float h) {
                    if (y + h <= BOTTOM) return false;
                    newPage();
                    return true;
                }
            };
            Docs.draw(p, x, k);
            assertEquals(k + " ended at " + p.y, Docs.CASH_BOS.equals(k) ? 1 : 3, pages[0]);
        }
    }

    /** A pack printed on the phone is kept the way the website keeps one, and either side can open the other's. */
    @Test
    public void jacketWorksOnBothSides() throws Exception {
        Db db = new Db(c, null);
        Db.Vehicle v = new Db.Vehicle();
        v.stock = "J1";
        v.vin = "1FTFW1ET9DFC10312";
        v.year = 2019;
        v.make = "Honda";
        v.model = "Civic";
        v.miles = 61234;
        v.cost = 8000;
        v.brand = "rebuilt";
        v.photos = "a.jpg";
        db.save(v);
        Db.Customer cu = person(new JSONObject().put("first", "Casey").put("last", "Sample").put("street", "200 Test St").put("city", "San Antonio").put("state", "TX").put("zip", "78298"));
        cu.notes = "private";
        cu.set("employer", "Secret Inc");
        db.save(cu);
        Db.Deal d = deal(sale("cash"));
        d.customerId = cu.id;
        d.vehicleId = v.id;
        db.save(d);
        Packs.Pack fits = Docs.pack(Docs.PACKET, d, v, prefs);
        String pack = fits.name();
        assertEquals("Cash deal, rebuilt title", pack);
        List<String> items = Docs.packItems(fits.items(), fits.mine(), new Docs.Data(d, v, cu, prefs));
        assertEquals("Saved in the deal jacket", Jacket.add(db, d, prefs, pack, items));
        Jacket.add(db, d, prefs, pack, items);
        d = db.deal(d.id);
        assertEquals("the same papers are kept once", 1, Jacket.of(d).size());
        Jacket.Entry e = Jacket.of(d).get(0);
        String kept = e.all.toString();
        for (String s : new String[]{"8000", "private", "Secret Inc", "a.jpg", "\"id\""}) assertTrue(s, !kept.contains(s));
        // The website prints from the phone's entry.
        String web = node("const e=FM.jacketOf({jacket:IN})[0];console.log(FM.buildMany(e.items,FM.jacketContext(e),e.name).replace(/<[^>]*>/g,' ').replace(/\\s+/g,' '))", new JSONObject().put(e.id, e.all));
        for (String s : new String[]{"Casey Sample", "200 Test St, San Antonio, TX 78298", "Example Test Motors LLC", "9,900.00", "61,234", "Rebuilt"}) assertTrue(s, web.contains(s));
        // Changing the car and the price later doesn't change what the jacket opens.
        v.model = "Changed";
        db.save(v);
        d.price = 1;
        db.save(d);
        Docs.Data then = Jacket.data(c, Jacket.of(db.deal(d.id)).get(0));
        assertEquals("Civic", then.v.model);
        assertEquals("rebuilt", then.v.brand);
        assertEquals(9900, then.d.price, 0.001);
        assertEquals("Casey", then.c.first);
        assertEquals("Example Test Motors LLC", then.p.dealerName());
        assertEquals("Example Test Motors LLC", new Prefs(c).dealerName());
        // Papers put in on both sides all stay.
        JSONObject base = new JSONObject().put("a", new JSONObject().put("n", 1)), mine = new JSONObject(base.toString()).put("b", new JSONObject().put("n", 2)), theirs = new JSONObject(base.toString()).put("c", new JSONObject().put("n", 3));
        assertEquals(3, ((JSONObject) Jacket.join(base, mine, theirs)).length());
        Jacket.remove(c, db, d, e.id);
        assertEquals(0, Jacket.of(db.deal(d.id)).size());
        db.close();
    }

    @Test
    public void lateChargeStaysWithinTexasLimits() throws Exception {
        Docs.Data x = new Docs.Data(deal(sale("bhph")), null, null, prefs);
        // Settings here say $15 after 10 days; 5% of this payment is less than that.
        double most = Math.floor(x.r.payment * 5 + 1e-6) / 100;
        assertTrue(most < 15);
        assertEquals("If any payment is not received in full within 15 days after it is due, you will pay a late charge of " + Fmt.money(most) + ".", Docs.lateCharge(x));
        prefs.fromDealer(dealer.put("lateFee", 2).put("lateDays", 20));
        assertTrue(Docs.lateCharge(x), Docs.lateCharge(x).endsWith("within 20 days after it is due, you will pay a late charge of $2.00."));
        prefs.fromDealer(dealer.put("lateFee", 0).put("lateDays", 0));
        assertTrue(Docs.lateCharge(x), Docs.lateCharge(x).endsWith("within 15 days after it is due, you will pay a late charge of 5% of the payment."));
    }

    /** A new install has no dealership yet: every form still draws, with a line to write the name on. */
    @Test
    public void formsHaveABlankLineUntilTheDealershipHasAName() throws Exception {
        c.getSharedPreferences("dealer_settings", Context.MODE_PRIVATE).edit().clear().commit();
        for (boolean blank : new boolean[]{false, true}) {
            Docs.Data x = new Docs.Data(deal(sale("bhph")), new Db.Vehicle(), new Db.Customer(), new Prefs(c));
            x.blank = blank;
            for (String k : Docs.BLANK_FORMS) {
                if (Docs.isOfficial(k) || Docs.BUYERS_GUIDE.equals(k)) continue;
                String s = printed(x, k);
                assertFalse(k, s.contains("Adam") || s.contains("null") || s.contains("San Antonio"));
                if (!k.startsWith("odometer") && !Docs.BRAND_SIGN.equals(k) && !Docs.COSIGNER_NOTICE.equals(k)) assertTrue(k + ": " + s, s.contains("______________________________"));
            }
        }
        assertEquals("", new Docs.Data(null, null, null, new Prefs(c)).dealerAddress());
    }

    static Db.Customer person(JSONObject o) throws Exception {
        Db.Customer p = new Db.Customer();
        p.first = o.optString("first");
        p.last = o.optString("last");
        p.phone = o.optString("phone");
        p.email = o.optString("email");
        p.street = o.optString("street");
        p.city = o.optString("city");
        p.state = o.optString("state");
        p.zip = o.optString("zip");
        p.dlNumber = o.optString("dl_number");
        p.dlState = o.optString("dl_state");
        p.middle = o.optString("middle");
        p.dob = o.optString("dob");
        p.dlExpiry = o.optString("dl_expiry");
        for (String k : new String[]{"county", "ctype", "company", "ein", "gdn", "id_type"}) if (o.has(k)) p.set(k, o.get(k));
        return p;
    }
}
