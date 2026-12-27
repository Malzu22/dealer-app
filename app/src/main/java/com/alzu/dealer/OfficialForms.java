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
        m.put("model", (Fmt.nz(v.model) + " " + Fmt.nz(v.trim)).trim());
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
        m.put("dl_number", Fmt.nz(c.dlNumber));
        m.put("dl_state", Fmt.nz(c.dlState));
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
        Db.Deal d = x.d;
        if (d != null && !Fmt.empty(d.date)) m.put("date", usDate(d.date));
        else m.put("date", "");
        if (d != null && d.price > 0) {
            double taxable = Math.max(0, d.price - d.tradeAllowance);
            boolean resale = "wholesale".equals(d.type); // no sales tax on a sale to another dealer
            m.put("price", resale ? "" : amount(d.price));
            m.put("trade_allowance", d.tradeAllowance > 0 ? amount(d.tradeAllowance) : "");
            m.put("taxable", resale ? "" : amount(taxable));
            // The box on the form is for the state's 6.25%.
            m.put("sales_tax", resale ? "" : amount(Math.round(taxable * 6.25) / 100.0));
            String trade = (d.num("trade_year") > 0 ? d.get("trade_year") : "") + "   " + d.get("trade_make") + "   " + d.get("trade_vin");
            m.put("trade_desc", trade.trim().isEmpty() ? Fmt.nz(d.tradeDesc) : trade.trim());
            if (d.financed()) {
                m.put("lien_date", usDate(d.date));
                m.put("lienholder", "bhph".equals(d.type) ? p.dealerName() + ", " + x.dealerAddress() : Fmt.nz(d.lender));
            }
        }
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
        w.put("dl", !blank && (id.isEmpty() || "dl".equals(id)) && !Fmt.empty(x.c.dlNumber));
        w.put("passport", !blank && "passport".equals(id) && !Fmt.empty(x.c.dlNumber));
        w.put("military", !blank && "military".equals(id) && !Fmt.empty(x.c.dlNumber));
        w.put("sale", !blank && x.d != null && x.d.price > 0 && !"wholesale".equals(x.d.type));
        w.put("trade", !blank && x.trade());
        w.put("lien", !blank && x.d != null && x.d.financed());
        return w;
    }
}
