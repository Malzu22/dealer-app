package com.alzu.dealer;

import android.content.Context;
import android.content.SharedPreferences;

/** Dealer settings kept on the phone. */
final class Prefs {
    private final SharedPreferences p;

    Prefs(Context c) {
        p = c.getSharedPreferences("dealer_settings", Context.MODE_PRIVATE);
    }

    /**
     * Called once at every start, before anything else opens the settings or the database. Versions up to 4.0 showed the
     * first dealership's name and city until someone typed their own. A phone that already ran one of those keeps showing
     * them; a new install starts empty and asks. Written at once: a phone that lost this after making its database would
     * look like an old one.
     */
    static void start(Context c) {
        SharedPreferences p = c.getSharedPreferences("dealer_settings", Context.MODE_PRIVATE);
        if (p.contains("started")) return;
        SharedPreferences.Editor e = p.edit().putBoolean("started", true);
        if (!p.getAll().isEmpty() || c.getDatabasePath("dealer.db").exists()) {
            if (!p.contains("dealer_name")) e.putString("dealer_name", "Adam Sports Car");
            if (!p.contains("city")) e.putString("city", "San Antonio");
        }
        e.commit();
    }

    private Prefs(SharedPreferences p) {
        this.p = p;
    }

    /** What the papers in a deal's jacket keep of the dealership, by the website's names. */
    org.json.JSONObject forJacket() throws org.json.JSONException {
        org.json.JSONObject o = new org.json.JSONObject();
        Object[][] all = {{"name", dealerName()}, {"street", street()}, {"city", city()}, {"county", county()}, {"state", state()}, {"zip", zip()}, {"phone", phone()}, {"email", email()}, {"license", license()},
                {"complaints", complaints()}, {"serviceContracts", serviceContracts()}, {"docFee", docFee()}, {"lateFee", lateFee()}, {"lateDays", lateDays()}, {"sfPermit", sfPermit()}};
        for (Object[] a : all) if (!SyncStore.blank(a[1])) o.put((String) a[0], a[1]);
        return o;
    }

    /** The dealership as it was when a jacket's papers were printed. Kept apart from the real settings. */
    static Prefs fromJacket(Context c, org.json.JSONObject dealer) {
        SharedPreferences s = c.getSharedPreferences("jacket_dealer", Context.MODE_PRIVATE);
        s.edit().clear().commit();
        Prefs p = new Prefs(s);
        if (dealer != null) p.fromDealer(dealer);
        return p;
    }

    /** "" until someone types it in Settings or the phone connects to a dealership. */
    String dealerName() { return p.getString("dealer_name", ""); }
    double taxRate() { return p.getFloat("tax_rate", 6.25f); }
    double docFee() { return p.getFloat("doc_fee", 150f); }
    double titleFees() { return p.getFloat("title_fees", 0f); }
    double defaultApr() { return p.getFloat("default_apr", 18f); }
    int attentionDays() { return p.getInt("attention_days", 60); }
    boolean vinOnline() { return p.getBoolean("vin_online", true); }
    String lastBackup() { return p.getString("last_backup", ""); }

    // Dealership details printed on deal documents.
    String street() { return p.getString("street", ""); }
    String city() { return p.getString("city", ""); }
    String state() { return p.getString("state", "TX"); }
    String zip() { return p.getString("zip", ""); }
    /** From the website's settings; the power of attorney asks for it. */
    String county() { return p.getString("county", ""); }
    String phone() { return p.getString("phone", ""); }
    String email() { return p.getString("email", ""); }
    /** Texas GDN (dealer license) number. */
    String license() { return p.getString("license", ""); }
    /** Who buyers contact with complaints after the sale (Buyers Guide back page). */
    String complaints() { return p.getString("complaints", ""); }
    double lateFee() { return p.getFloat("late_fee", 0f); }
    /** Texas seller-financed sales tax permit, from the website's settings. */
    String sfPermit() { return p.getString("sf_permit", ""); }
    int lateDays() { return p.getInt("late_days", 0); }
    String warranty() { return p.getString("warranty", "as_is"); }
    boolean serviceContracts() { return p.getBoolean("service_contracts", false); }

    String cityLine() {
        StringBuilder b = new StringBuilder();
        if (!Fmt.empty(city())) b.append(city());
        if (!Fmt.empty(state())) b.append(b.length() > 0 ? ", " : "").append(state());
        if (!Fmt.empty(zip())) b.append(' ').append(zip());
        return b.toString().trim();
    }

    void saveDealer(String street, String city, String state, String zip, String phone, String email, String license,
                    String complaints, double lateFee, int lateDays, String warranty, boolean serviceContracts) {
        p.edit()
                .putString("street", street)
                .putString("city", city)
                .putString("state", state)
                .putString("zip", zip)
                .putString("phone", phone)
                .putString("email", email)
                .putString("license", license)
                .putString("complaints", complaints)
                .putFloat("late_fee", (float) lateFee)
                .putInt("late_days", lateDays)
                .putString("warranty", warranty)
                .putBoolean("service_contracts", serviceContracts)
                .apply();
    }

    void save(String dealerName, double tax, double doc, double title, double apr, int days, boolean vinOnline) {
        p.edit()
                .putString("dealer_name", dealerName)
                .putFloat("tax_rate", (float) tax)
                .putFloat("doc_fee", (float) doc)
                .putFloat("title_fees", (float) title)
                .putFloat("default_apr", (float) apr)
                .putInt("attention_days", days)
                .putBoolean("vin_online", vinOnline)
                .apply();
    }

    /** Inventory tax % and Texas fee lines new deals start with. Only connected dealerships have them. */
    double invTaxRate() { return parse(p.getString("inv_tax_rate", "0")); }

    org.json.JSONObject fees() { return Db.json(p.getString("fees", "{}")); }

    /** The dealership's packs as saved, or null when it still has the starting ones. */
    org.json.JSONArray packs() {
        try {
            return new org.json.JSONArray(p.getString("packs", ""));
        } catch (org.json.JSONException e) {
            return null;
        }
    }

    int packsV() { return p.getInt("packs_v", 0); }

    void savePacks(org.json.JSONArray packs, int v) {
        p.edit().putString("packs", packs == null ? "" : packs.toString()).putInt("packs_v", v).apply();
    }

    private static double parse(String s) {
        return Fmt.parse(s);
    }

    /** Copies the dealership's settings from the website. Things the website doesn't have (usual APR, VIN lookup) stay. */
    void fromDealer(org.json.JSONObject d) {
        SharedPreferences.Editor e = p.edit();
        String[][] texts = {{"name", "dealer_name"}, {"street", "street"}, {"city", "city"}, {"state", "state"}, {"zip", "zip"}, {"phone", "phone"},
                {"email", "email"}, {"license", "license"}, {"complaints", "complaints"}, {"sfPermit", "sf_permit"}, {"county", "county"}};
        for (String[] t : texts) if (d.has(t[0]) && !(t[0].equals("name") && d.optString("name").isEmpty())) e.putString(t[1], SyncStore.text(d.opt(t[0])));
        e.putFloat("doc_fee", (float) (d.has("docFee") ? SyncStore.number(d.opt("docFee")) : 150));
        e.putFloat("tax_rate", (float) (d.has("taxRate") ? SyncStore.number(d.opt("taxRate")) : 6.25));
        e.putString("inv_tax_rate", Fmt.rate(SyncStore.number(d.opt("invTaxRate"))));
        e.putFloat("late_fee", (float) SyncStore.number(d.opt("lateFee")));
        e.putInt("late_days", (int) SyncStore.number(d.opt("lateDays")));
        e.putInt("attention_days", Math.max(1, (int) (d.has("attentionDays") ? SyncStore.number(d.opt("attentionDays")) : 60)));
        e.putBoolean("service_contracts", d.optBoolean("serviceContracts"));
        // Same starting lines as the website when the dealership hasn't set its own.
        org.json.JSONObject f = d.optJSONObject("fees");
        e.putString("fees", f != null ? f.toString() : "{\"title_fee\":33,\"reg_fee\":78,\"plate_fee\":10,\"insp_fee\":7.5}");
        org.json.JSONArray packs = d.optJSONArray("packs");
        e.putString("packs", packs == null ? "" : packs.toString());
        e.putInt("packs_v", (int) SyncStore.number(d.opt("packsV")));
        e.apply();
    }

    // ---------- The whole dealership record, for the pages the app shares with the website ----------

    /** Every setting by the website's names: tax setup, lenders and the rest as last seen, with this phone's own settings on top. */
    org.json.JSONObject dealerDoc() {
        org.json.JSONObject d = Db.json(p.getString("dealer_doc", "{}"));
        Object[][] own = {{"name", dealerName()}, {"street", street()}, {"city", city()}, {"county", county()}, {"state", state()}, {"zip", zip()}, {"phone", phone()}, {"email", email()},
                {"license", license()}, {"complaints", complaints()}, {"sfPermit", sfPermit()}, {"serviceContracts", serviceContracts()}, {"docFee", round(docFee())}, {"taxRate", round(taxRate())},
                {"invTaxRate", invTaxRate()}, {"lateFee", round(lateFee())}, {"lateDays", lateDays()}, {"attentionDays", attentionDays()}, {"fees", fees()}, {"packsV", packsV()}};
        try {
            for (Object[] o : own) d.put((String) o[0], o[1]);
            if (packs() != null) d.put("packs", packs());
            else d.remove("packs");
            if (!d.has("addons")) d.put("addons", new org.json.JSONObject().put("crm", true).put("lenders", true).put("credit", true));
        } catch (org.json.JSONException ignored) {
        }
        return d;
    }

    /** Keeps the whole record and takes the settings this app uses out of it. */
    void saveDealerDoc(org.json.JSONObject d) {
        p.edit().putString("dealer_doc", d.toString()).apply();
        fromDealer(d);
    }

    /** The website's record exactly as last read, or null before the first time. */
    org.json.JSONObject websiteDoc() {
        org.json.JSONObject d = Db.json(p.getString("dealer_doc", "{}"));
        return d.length() == 0 ? null : d;
    }

    private static double round(double v) {
        return Math.round(v * 10000) / 10000.0;
    }

    void setLastBackup(String when) {
        p.edit().putString("last_backup", when).apply();
    }
}
