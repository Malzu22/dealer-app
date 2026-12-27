package com.alzu.dealer;

import android.content.Context;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.cos.COSName;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDResources;
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDButton;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDVariableText;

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
 * The real state and federal forms (TxDMV 130-U, VTR-271, VTR-61 and the FTC Buyers Guide), bundled in
 * assets/forms and filled in from the deal. assets/forms/map.json says which deal detail goes in which box.
 */
final class OfficialForms {
    private OfficialForms() {}

    private static JSONObject map;

    private static JSONObject map(Context c) throws Exception {
        if (map == null) {
            InputStream in = c.getAssets().open("forms/map.json");
            try {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
                map = new JSONObject(b.toString("UTF-8"));
            } finally {
                in.close();
            }
        }
        return map;
    }

    /** True when this form key is one of the bundled official forms. */
    static boolean has(Context c, String key) {
        try {
            return map(c).has(key) && !key.startsWith("_");
        } catch (Exception e) {
            return false;
        }
    }

    /** Opens the official form and fills it from the deal. Blank leaves every box empty. */
    static PDDocument fill(Context c, String key, Docs.Data x, boolean blank) throws Exception {
        PDFBoxResourceLoader.init(c.getApplicationContext());
        JSONObject spec = map(c).getJSONObject(key);
        InputStream in = c.getAssets().open("forms/" + spec.getString("file"));
        PDDocument doc;
        try {
            doc = PDDocument.load(in);
        } finally {
            in.close();
        }
        PDAcroForm form = doc.getDocumentCatalog().getAcroForm();
        Map<String, String> v = blank ? new HashMap<String, String>() : values(x);
        Map<String, Boolean> when = conditions(x, blank);
        if (form != null) {
            form.setXFA(null); // use the regular form boxes, not the Adobe-only XFA layer
            ensureHelvetica(form);
            JSONObject fields = spec.optJSONObject("fields");
            if (fields != null && !blank) {
                Iterator<String> it = fields.keys();
                while (it.hasNext()) {
                    String name = it.next();
                    String val = expand(fields.getString(name), v);
                    if (!val.isEmpty()) setText(form, name, val);
                }
            }
            JSONObject checks = spec.optJSONObject("checks");
            if (checks != null) {
                Iterator<String> it = checks.keys();
                while (it.hasNext()) {
                    String name = it.next();
                    JSONArray a = checks.getJSONArray(name);
                    Boolean on = when.get(a.getString(0));
                    if (on != null && on) check(form, name, a.getString(1));
                }
            }
            try {
                form.flatten(); // printed copies show exactly what was filled in
            } catch (Exception ignored) {
                form.setNeedAppearances(true);
            }
        }
        // Keep only the pages that apply (the Buyers Guide has an as-is and an implied-warranty front).
        JSONObject pages = spec.optJSONObject("pages");
        JSONArray keep = null;
        if (pages != null) keep = pages.optJSONArray(when.get("implied") ? "implied" : "as_is");
        else if (spec.has("keep")) keep = spec.getJSONArray("keep");
        if (keep != null) {
            List<Integer> k = new ArrayList<>();
            for (int i = 0; i < keep.length(); i++) k.add(keep.getInt(i));
            for (int i = doc.getNumberOfPages() - 1; i >= 0; i--) if (!k.contains(i)) doc.removePage(i);
        }
        return doc;
    }

    private static void ensureHelvetica(PDAcroForm form) {
        try {
            PDResources dr = form.getDefaultResources();
            if (dr == null) {
                dr = new PDResources();
                form.setDefaultResources(dr);
            }
            if (dr.getFont(COSName.getPDFName("Helv")) == null) dr.put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA);
        } catch (Exception ignored) {
        }
    }

    private static void setText(PDAcroForm form, String name, String val) {
        PDField f = form.getField(name);
        if (f == null) return;
        try {
            f.setValue(val);
        } catch (Exception e) {
            // The form's own font isn't on the phone: write it in Helvetica instead.
            try {
                if (f instanceof PDVariableText) {
                    ((PDVariableText) f).setDefaultAppearance("/Helv 0 Tf 0 g");
                    f.setValue(val);
                }
            } catch (Exception ignored) {
            }
        }
    }

    private static void check(PDAcroForm form, String name, String on) {
        PDField f = form.getField(name);
        if (f == null) return;
        String state = on.startsWith("/") ? on.substring(1) : on;
        try {
            if (f instanceof PDCheckBox) ((PDCheckBox) f).check();
            else if (f instanceof PDButton) f.setValue(state);
        } catch (Exception ignored) {
        }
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
        m.put("buyer_city_line", x.buyerCity());
        m.put("buyer_address", x.buyerAddress());
        m.put("buyer_phone", Fmt.nz(c.phone));
        m.put("buyer_email", Fmt.nz(c.email));
        m.put("buyer_county", c.get("county"));
        m.put("cobuyer_name", x.cobuyerName());
        m.put("cobuyer_date", x.co != null && x.d != null ? usDate(x.d.date) : "");
        m.put("cobuyer_street", x.co == null ? "" : Fmt.nz(x.co.street));
        m.put("cobuyer_city_line", x.cobuyerCity());
        // A company goes by its EIN, never by the ID of the person who signs for it.
        String id = c.get("id_type");
        m.put("id_number", c.business() ? c.get("ein") : Fmt.nz(c.dlNumber));
        m.put("dl_state", !c.business() && (id.isEmpty() || "dl".equals(id)) ? Fmt.nz(c.dlState) : "");
        m.put("passport_from", !c.business() && "passport".equals(id) ? Fmt.nz(c.dlState) : "");
        m.put("dealer_name", p.dealerName());
        m.put("dealer_street", p.street());
        m.put("dealer_city_line", p.cityLine());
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
        m.put("trade_desc", !x.trade() ? "" : trade.isEmpty() ? x.tradeName() : trade);
        m.put("lien_date", d.financed() ? usDate(d.date) : "");
        m.put("lienholder", !d.financed() ? "NONE" : "bhph".equals(d.type) ? join(", ", p.dealerName(), x.dealerAddress()) : join(", ", d.lender, d.get("lender_address")));
        return m;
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
        w.put("trade", !blank && x.trade());
        w.put("odo_exempt", !blank && x.v.year > 0 && !Compliance.odometerNeeded(x.v.year, Docs.year(x.d == null || Fmt.empty(x.d.date) ? Fmt.today() : x.d.date)));
        w.put("service_contracts", !blank && (x.p.serviceContracts() || (x.d != null && x.d.serviceContract > 0)));
        w.put("tax_exempt", !blank && x.d != null && "deferred".equals(x.d.get("tax_status")));
        return w;
    }
}
