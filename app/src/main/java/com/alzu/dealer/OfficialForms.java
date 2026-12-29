package com.alzu.dealer;

import android.content.Context;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.font.PDFont;
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font;
import com.tom_roush.pdfbox.util.Matrix;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The real state, federal and county forms, bundled in assets/forms and filled in from the deal.
 * tools/forms/build.py makes assets/forms/official.json, the same list the website uses: which pages print and which
 * detail goes where. Everything filled in is one font and one size, never bold, like on the website (forms.js).
 */
final class OfficialForms {
    private OfficialForms() {}

    /** Set when the app starts, so a form's name can be shown before one is made. */
    static Context app;
    /** Unit tests read the forms straight from the project's assets folder. */
    static java.io.File folder;
    private static JSONObject all;
    static final float SIZE = 10;
    private static final float TIGHT = 0.62f;

    private static byte[] read(Context c, String name) throws Exception {
        InputStream in = folder != null ? new java.io.FileInputStream(new java.io.File(folder, name)) : c.getAssets().open(name);
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toByteArray();
        } finally {
            in.close();
        }
    }

    private static synchronized JSONObject all(Context c) throws Exception {
        if (all == null) all = new JSONObject(new String(read(c, "forms/official.json"), "UTF-8"));
        return all;
    }

    private static JSONObject agreement;

    /** The words of the purchase agreement, the same file the website prints from. */
    static synchronized JSONObject agreement() {
        try {
            if (agreement == null) agreement = new JSONObject(new String(read(app, "forms/agreement.json"), "UTF-8"));
            return agreement;
        } catch (Exception e) {
            throw new IllegalStateException("The purchase agreement's wording is missing from the app", e);
        }
    }

    private static JSONObject form(String key) {
        try {
            return app == null ? null : all(app).optJSONObject(key);
        } catch (Exception e) {
            return null;
        }
    }

    /** True when this form key is one of the bundled official forms. */
    static boolean has(Context c, String key) {
        try {
            return all(c).has(key);
        } catch (Exception e) {
            return false;
        }
    }

    /** The form's own title with its number, or "" when there's no such form. */
    static String title(String key) {
        JSONObject o = form(key);
        return o == null ? "" : o.optString("title");
    }

    /** The section it's listed under. */
    static String category(String key) {
        JSONObject o = form(key);
        return o == null ? "" : o.optString("cat");
    }

    /** Every official form that prints from a deal, a car or blank, in the list's order. The county tax reports are made on the website. */
    static List<String> keys() {
        List<String> l = new ArrayList<>();
        try {
            Iterator<String> it = all(app).keys();
            while (it.hasNext()) {
                String k = it.next();
                if (!all(app).getJSONObject(k).has("report")) l.add(k);
            }
        } catch (Exception ignored) {
        }
        return l;
    }

    /** Opens the official form and writes the deal's details on it. Blank leaves every box empty. */
    static PDDocument fill(Context c, String key, Docs.Data x, boolean blank) throws Exception {
        if (folder == null) PDFBoxResourceLoader.init(c.getApplicationContext());
        JSONObject spec = all(c).getJSONObject(key), sheet = spec.getJSONObject("sheet");
        Map<String, String> v = blank ? new HashMap<String, String>() : values(x);
        Map<String, Boolean> when = conditions(x, blank);
        // The Buyers Guide has an as-is and an implied-warranty front.
        JSONArray pages = when.get("implied") && spec.has("pages_implied") ? spec.getJSONArray("pages_implied") : spec.getJSONArray("pages");
        PDDocument doc = PDDocument.load(read(c, "forms/" + spec.getString("pdf")));
        try {
            List<Integer> keep = new ArrayList<>();
            PDFont font = null;
            for (int i = 0; i < pages.length(); i++) {
                int pg = pages.getInt(i), at = sheet.getInt(String.valueOf(pg));
                keep.add(at);
                if (blank) continue;
                if (font == null) font = PDType0Font.load(doc, new java.io.ByteArrayInputStream(read(c, "fonts/LiberationSans-Regular.ttf")), true);
                write(doc, doc.getPage(at), font, spec, pg, v, when);
            }
            for (int i = doc.getNumberOfPages() - 1; i >= 0; i--) if (!keep.contains(i)) doc.removePage(i);
            if (font == null) return doc;
            // Saving puts the letters used into the file; only then can it be joined with the rest of a pack.
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            doc.save(b);
            PDDocument done = PDDocument.load(b.toByteArray());
            doc.close();
            return done;
        } catch (Exception e) {
            doc.close();
            throw e;
        }
    }

    private static void write(PDDocument doc, PDPage page, PDFont font, JSONObject spec, int pg, Map<String, String> v, Map<String, Boolean> when) throws Exception {
        PDRectangle m = page.getMediaBox();
        float left = m.getLowerLeftX(), top = m.getUpperRightY();
        PDPageContentStream out = new PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true);
        try {
            out.setNonStrokingColor(0, 0, 0);
            JSONArray fields = spec.getJSONArray("fields");
            for (int i = 0; i < fields.length(); i++) {
                JSONObject f = fields.getJSONObject(i);
                if (f.getInt("p") != pg) continue;
                String s = known(font, expand(f.getString("t"), v));
                if (s.isEmpty()) continue;
                JSONArray r = f.getJSONArray("r");
                float x = (float) r.getDouble(0), y = (float) r.getDouble(1), w = (float) (f.has("ws") && when.get("buyer_copy") ? f.getDouble("ws") : r.getDouble(2)), h = (float) r.getDouble(3);
                float base = top - (y + h - (h < 14 ? 0.8f : Math.min(4, h * 0.14f)) - 1.5f);
                int comb = f.optInt("c");
                if (comb > 0) { // one letter to a box
                    String t = s.replaceAll("\\s", "");
                    float cell = w / comb;
                    for (int k = 0; k < Math.min(comb, t.length()); k++) {
                        String ch = t.substring(k, k + 1);
                        text(out, font, ch, SIZE, 1, left + x + cell * k + (cell - width(font, ch)) / 2, base);
                    }
                    continue;
                }
                // The same height as the rest, with the letters set closer when it's long. Only what still can't fit gets smaller.
                float room = w - 3, full = width(font, s), k = full <= room ? 1 : room / full, size = SIZE;
                if (k < TIGHT) {
                    size = Math.max(4, SIZE * k / TIGHT);
                    k = TIGHT;
                }
                text(out, font, s, size, k, left + x + 2, base);
            }
            // Small print the form's rules allow on the buyer's own copy.
            JSONArray notes = when.get("buyer_copy") ? spec.optJSONArray("notes") : null;
            for (int i = 0; notes != null && i < notes.length(); i++) {
                JSONObject n = notes.getJSONObject(i);
                if (n.getInt("p") == pg) text(out, font, n.getString("t"), (float) n.getDouble("s"), 1, left + (float) n.getDouble("x"), top - (float) n.getDouble("y"));
            }
            out.setStrokingColor(0, 0, 0);
            JSONArray checks = spec.getJSONArray("checks");
            for (int i = 0; i < checks.length(); i++) {
                JSONObject f = checks.getJSONObject(i);
                Boolean on = when.get(f.getString("c"));
                if (f.getInt("p") != pg || on == null || !on) continue;
                JSONArray r = f.getJSONArray("r");
                float w = (float) r.getDouble(2), h = (float) r.getDouble(3), a = Math.min(w, h) * 0.32f;
                float cx = left + (float) r.getDouble(0) + w / 2, cy = top - (float) r.getDouble(1) - h / 2;
                out.setLineWidth(Math.max(1, a * 0.3f));
                out.moveTo(cx - a, cy - a);
                out.lineTo(cx + a, cy + a);
                out.moveTo(cx - a, cy + a);
                out.lineTo(cx + a, cy - a);
                out.stroke();
            }
        } finally {
            out.close();
        }
    }

    /** How many details (letters, on a form with a box for each) and marks this deal puts on the form, for comparing with the website. */
    static int[] count(Context c, String key, Docs.Data x) throws Exception {
        JSONObject spec = all(c).getJSONObject(key);
        Map<String, String> v = values(x);
        Map<String, Boolean> when = conditions(x, false);
        String pages = (when.get("implied") && spec.has("pages_implied") ? spec.getJSONArray("pages_implied") : spec.getJSONArray("pages")).toString();
        int[] n = {0, 0};
        JSONArray f = spec.getJSONArray("fields"), k = spec.getJSONArray("checks");
        for (int i = 0; i < f.length(); i++) {
            String s = expand(f.getJSONObject(i).getString("t"), v);
            int comb = f.getJSONObject(i).optInt("c");
            if (!s.isEmpty() && pages.matches(".*\\b" + f.getJSONObject(i).getInt("p") + "\\b.*")) n[0] += comb > 0 ? Math.min(comb, s.replaceAll("\\s", "").length()) : 1;
        }
        for (int i = 0; i < k.length(); i++) if (when.get(k.getJSONObject(i).getString("c")) && pages.matches(".*\\b" + k.getJSONObject(i).getInt("p") + "\\b.*")) n[1]++;
        return n;
    }

    private static float width(PDFont font, String s) throws Exception {
        return font.getStringWidth(s) * SIZE / 1000;
    }

    private static void text(PDPageContentStream out, PDFont font, String s, float size, float squeeze, float x, float y) throws Exception {
        out.beginText();
        out.setFont(font, size);
        out.setTextMatrix(new Matrix(squeeze, 0, 0, 1, x, y));
        out.showText(s);
        out.endText();
    }

    /** A letter the font doesn't have prints as ?, so a missing one is seen and not lost. */
    private static String known(PDFont font, String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            String ch = Character.isWhitespace(cp) || cp == 0xA0 ? " " : new String(Character.toChars(cp));
            try {
                font.encode(ch);
                b.append(ch);
            } catch (Exception e) {
                b.append('?');
            }
        }
        return b.toString();
    }

    private static final Pattern VAR = Pattern.compile("\\{(\\w+)\\}");

    static String expand(String tpl, Map<String, String> v) {
        Matcher m = VAR.matcher(tpl);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String r = v.get(m.group(1));
            m.appendReplacement(b, Matcher.quoteReplacement(r == null ? "" : r));
        }
        m.appendTail(b);
        // Drop separators left over from empty parts, like ", " with no city.
        return b.toString().replaceAll("^[\\s,]+|[\\s,]+$", "").replaceAll("\\s*,\\s*,", ",").trim();
    }

    private static String amount(double d) {
        return String.format(Locale.US, "%,.2f", d);
    }

    private static String some(double d) {
        return d == 0 ? "" : amount(d);
    }

    static String join(String between, String... parts) {
        StringBuilder b = new StringBuilder();
        for (String s : parts) if (!Fmt.empty(s)) b.append(b.length() > 0 ? between : "").append(s);
        return b.toString();
    }

    /** 2026-12-19 → 12/19/2026, the way the state forms want dates. */
    static String usDate(String iso) {
        if (iso == null || iso.length() < 10) return "";
        return iso.substring(5, 7) + "/" + iso.substring(8, 10) + "/" + iso.substring(0, 4);
    }

    static Map<String, String> values(Docs.Data x) {
        Map<String, String> m = new HashMap<>();
        Db.Vehicle v = x.v;
        Db.Customer c = x.c;
        Prefs p = x.p;
        m.put("vin", Fmt.nz(v.vin));
        m.put("year", x.yearStr());
        m.put("make", Fmt.nz(v.make));
        m.put("model", Fmt.nz(v.model));
        m.put("body", Fmt.nz(v.body));
        m.put("color", Fmt.nz(v.color));
        m.put("miles_plain", v.miles > 0 ? String.valueOf(v.miles) : "");
        m.put("buyer_name", x.buyerName());
        m.put("buyer_street", Fmt.nz(c.street));
        m.put("buyer_city_line", cityCounty(c.city, c.get("county"), c.state, c.zip));
        m.put("buyer_address", x.buyerAddress());
        m.put("buyer_phone", Fmt.nz(c.phone));
        m.put("buyer_email", Fmt.nz(c.email));
        m.put("buyer_county", c.get("county"));
        m.put("cobuyer_name", x.cobuyerName());
        m.put("cobuyer_date", x.co != null && x.d != null ? usDate(x.d.date) : "");
        m.put("cobuyer_street", x.co == null ? "" : Fmt.nz(x.co.street));
        m.put("cobuyer_city_line", x.co == null ? "" : cityCounty(x.co.city, x.co.get("county"), x.co.state, x.co.zip));
        // A company goes by its EIN, never by the ID of the person who signs for it.
        String id = c.get("id_type");
        m.put("id_number", c.business() ? c.get("ein") : Fmt.nz(c.dlNumber));
        m.put("dl_state", !c.business() && (id.isEmpty() || "dl".equals(id)) ? Fmt.nz(c.dlState) : "");
        m.put("passport_from", !c.business() && "passport".equals(id) ? Fmt.nz(c.dlState) : "");
        m.put("dealer_name", p.dealerName());
        m.put("dealer_street", p.street());
        m.put("dealer_city_line", cityCounty(p.city(), p.county(), p.state(), p.zip()));
        String cs = (p.city() + (Fmt.empty(p.city()) || Fmt.empty(p.state()) ? "" : ", ") + p.state()).trim();
        m.put("dealer_city_state", cs);
        m.put("dealer_address", x.dealerAddress());
        m.put("dealer_phone", p.phone());
        m.put("dealer_email", p.email());
        m.put("dealer_license", p.license());
        m.put("complaints", p.complaints());
        // A car this dealership took back on its own contract: the dealership is the lienholder.
        boolean ours = !v.get("repo_deal").isEmpty();
        m.put("repo_name", ours ? p.dealerName() : "");
        m.put("repo_phone", ours ? p.phone() : "");
        m.put("repo_email", ours ? p.email() : "");
        m.put("repo_address", ours ? x.dealerAddress() : "");
        m.put("repo_date", ours && !Fmt.empty(v.acquired) ? usDate(v.acquired) : "");
        Db.Deal d = x.d;
        m.put("date", d != null && !Fmt.empty(d.date) ? usDate(d.date) : "");
        more(m, x);
        if (d == null) return m;
        boolean wholesale = "wholesale".equals(d.type), deferred = "deferred".equals(d.get("tax_status"));
        if (d.price > 0 && !wholesale) { // no sales tax part on a sale to another dealer
            double taxable = Math.max(0, d.price - d.tradeAllowance), tax = Math.round(taxable * 6.25) / 100.0; // the box on the form is for the state's 6.25%
            boolean exempt = Finance.exempt(d.get("tax_status"));
            m.put("price", amount(d.price));
            m.put("taxable", some(taxable));
            m.put("tax_625", exempt ? "" : some(tax));
            // Seller-financed: the dealer pays the Comptroller as payments come in, so none is due with the title.
            m.put("tax_due", exempt || deferred ? "" : some(tax));
        }
        if (deferred) m.put("tax_exempt_reason", "Seller-financed sale. Permit " + (Fmt.empty(p.sfPermit()) ? "___________" : p.sfPermit()));
        m.put("trade_allowance", some(d.tradeAllowance));
        m.put("trade_vin", d.get("trade_vin"));
        m.put("trade_year", x.tradeYear() > 0 ? String.valueOf(x.tradeYear()) : "");
        m.put("trade_make", d.get("trade_make"));
        m.put("trade_model", d.get("trade_model"));
        m.put("trade_body", d.get("trade_body"));
        String trade = join("   ", m.get("trade_year"), d.get("trade_make"), d.get("trade_vin"));
        m.put("trade_line", !x.trade() ? "" : trade.isEmpty() ? x.tradeName() : trade);
        m.put("lien_date", d.financed() ? usDate(d.date) : "");
        m.put("lienholder", !d.financed() ? "NONE" : "bhph".equals(d.type) ? join(", ", p.dealerName(), x.dealerAddress()) : join(", ", d.lender, d.get("lender_address")));
        return m;
    }

    /** City, County, State Zip in one line, the way the power of attorney asks for it. */
    private static String cityCounty(String city, String county, String state, String zip) {
        return join(", ", city, county, join(" ", state, zip));
    }

    private static String line2(String city, String state, String zip) {
        return join(", ", city, join(" ", state, zip));
    }

    /** The same details cut up the way some forms ask for them, like more() in forms.js. */
    private static void more(Map<String, String> m, Docs.Data x) {
        Db.Customer c = x.c;
        Db.Deal d = x.d;
        Prefs p = x.p;
        boolean biz = c.business(), noId = biz || Fmt.empty(c.dlNumber);
        m.put("buyer_first", biz ? x.buyerName() : Fmt.nz(c.first));
        m.put("buyer_middle", biz ? "" : Fmt.nz(c.middle));
        m.put("buyer_last", biz ? "" : Fmt.nz(c.last));
        m.put("buyer_mi", biz || Fmt.empty(c.middle) ? "" : c.middle.substring(0, 1));
        m.put("buyer_first_only", biz ? "" : Fmt.nz(c.first));
        m.put("buyer_last_or_company", biz ? x.buyerName() : Fmt.nz(c.last));
        m.put("buyer_city", Fmt.nz(c.city));
        m.put("buyer_state", Fmt.nz(c.state));
        m.put("buyer_zip", Fmt.nz(c.zip));
        m.put("buyer_city_line2", line2(c.city, c.state, c.zip));
        m.put("buyer_gdn", c.get("gdn"));
        m.put("buyer_ein", biz ? c.get("ein") : "");
        String ph = Fmt.nz(c.phone).replaceAll("\\D", "");
        if (ph.length() == 11 && ph.startsWith("1")) ph = ph.substring(1);
        m.put("buyer_area", ph.length() == 10 ? ph.substring(0, 3) : "");
        m.put("buyer_phone7", ph.length() == 10 ? ph.substring(3, 6) + "-" + ph.substring(6) : Fmt.nz(c.phone));
        m.put("buyer_dob_us", biz ? "" : usDate(c.dob));
        m.put("buyer_dob", m.get("buyer_dob_us").replaceAll("\\D", ""));
        m.put("buyer_name_address", join(", ", x.buyerName(), x.buyerAddress()));
        m.put("out_state", "TX".equalsIgnoreCase(Fmt.nz(c.state)) ? "" : Fmt.nz(c.state));
        String id = c.get("id_type");
        m.put("id_type_name", noId ? "" : "passport".equals(id) ? "Passport" : "military".equals(id) ? "US Military ID" : "Driver license");
        m.put("id_state", biz ? "" : Fmt.nz(c.dlState));
        m.put("id_expiry", biz ? "" : usDate(c.dlExpiry));
        m.put("buyer_dl_only", biz ? "" : Fmt.nz(c.dlNumber));
        m.put("dealer_city", p.city());
        m.put("dealer_state", p.state());
        m.put("dealer_zip", p.zip());
        m.put("dealer_city_line2", line2(p.city(), p.state(), p.zip()));
        m.put("seller_name", Fmt.nz(x.v.sellerName));
        m.put("acquired_date", usDate(x.v.acquired));
        m.put("cost_plain", some(x.v.cost));
        m.put("car", join(" ", x.yearStr(), x.v.make, x.v.model));
        if (d == null) return;
        m.put("sale_price", some(d.price));
        m.put("price_whole", d.price > 0 ? String.format(Locale.US, "%,d", Math.round(d.price)) : "");
        // Who holds the lien: the dealership on its own contract, else the lender.
        boolean own = "bhph".equals(d.type), lender = "finance".equals(d.type), trade = x.trade();
        m.put("lh_name", own ? p.dealerName() : lender ? Fmt.nz(d.lender) : "");
        m.put("lh_address", own ? x.dealerAddress() : lender ? d.get("lender_address") : "");
        m.put("lh_phone", own ? p.phone() : "");
        m.put("lh_email", own ? p.email() : "");
        m.put("trade_plate", d.get("trade_plate"));
        String mmy = join(" / ", d.get("trade_make"), d.get("trade_model"), x.tradeYear() > 0 ? String.valueOf(x.tradeYear()) : "");
        m.put("trade_mmy", !trade ? "" : mmy.isEmpty() ? x.tradeName() : mmy);
        m.put("equity_allow", trade ? amount(d.tradeAllowance) : "");
        m.put("equity_owed", trade ? amount(d.tradePayoff) : "");
        m.put("equity_amount", trade ? amount(d.tradeAllowance - d.tradePayoff) : "");
        m.put("amount_financed", d.financed() && x.r != null ? some(x.r.amountFinanced) : "");
        String us = usDate(d.date);
        m.put("date_day", us.isEmpty() ? "" : String.valueOf(Integer.parseInt(us.substring(3, 5))));
        m.put("date_month", us.isEmpty() ? "" : new java.text.DateFormatSymbols(Locale.US).getMonths()[Integer.parseInt(us.substring(0, 2)) - 1]);
        m.put("date_yy", us.isEmpty() ? "" : us.substring(8));
    }

    static Map<String, Boolean> conditions(Docs.Data x, boolean blank) {
        Map<String, Boolean> w = new HashMap<>();
        boolean implied = "implied".equals(x.v.warranty);
        w.put("implied", implied);
        w.put("as_is", !blank && !implied);
        w.put("always", !blank);
        String id = x.c.get("id_type");
        w.put("individual", !blank && !x.c.business());
        w.put("business", !blank && x.c.business());
        w.put("dl", !blank && !x.c.business() && (id.isEmpty() || "dl".equals(id)) && !Fmt.empty(x.c.dlNumber));
        w.put("passport", !blank && !x.c.business() && "passport".equals(id));
        w.put("military", !blank && !x.c.business() && "military".equals(id));
        w.put("sale", !blank && x.d != null && x.d.price > 0 && !"wholesale".equals(x.d.type));
        w.put("buyer_copy", !blank && Docs.buyerCopy(x));
        w.put("trade", !blank && x.trade());
        w.put("financed", !blank && x.d != null && x.d.financed());
        w.put("equity_pos", !blank && x.trade() && x.d.tradeAllowance >= x.d.tradePayoff);
        w.put("equity_neg", !blank && x.trade() && x.d.tradeAllowance < x.d.tradePayoff);
        w.put("odo_exempt", !blank && x.v.year > 0 && !Compliance.odometerNeeded(x.v.year, Docs.year(x.d == null || Fmt.empty(x.d.date) ? Fmt.today() : x.d.date)));
        w.put("service_contracts", !blank && (x.p.serviceContracts() || (x.d != null && x.d.serviceContract > 0)));
        w.put("tax_exempt", !blank && x.d != null && "deferred".equals(x.d.get("tax_status")));
        return w;
    }
}
