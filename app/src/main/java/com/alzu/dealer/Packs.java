package com.alzu.dealer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * The deal packs: named lists of forms that print together. There are starting packs, and the dealership can make its
 * own. Kept in the website's shape and by the same rules as packsOf() and packFor() in web/js/forms.js.
 */
final class Packs {
    private Packs() {}

    /** Goes up when the starting packs change, so a dealership that saved its packs before gets the change, once. */
    static final int V = 4;

    private static final String[] CASH = {Docs.TX_130U, Docs.OWN_BOS, Docs.OWN_ODO, Docs.OWN_MVPA, Docs.BUYERS_GUIDE, Docs.TX_POA, Docs.TX_POA_CO};

    static final class Pack {
        /** As saved, with anything this app doesn't know, so saving never loses it. */
        final JSONObject o;

        Pack(JSONObject o) {
            this.o = o;
        }

        String id() { return o.optString("id"); }
        String key() { return "pack_" + id(); }
        String name() { return o.optString("name", "Pack"); }
        /** The deal type it's picked for by itself, or "". */
        String type() { return o.optString("for"); }
        boolean brand() { return o.optBoolean("brand"); }
        /** Made by the dealership: prints exactly what was picked. */
        boolean mine() { return o.optBoolean("mine"); }

        /** Before version 4 the cash packs held Dealer Desk's own bill of sale, odometer disclosure and purchase agreement. */
        private void toOwn() {
            JSONArray a = o.optJSONArray("items"), n = new JSONArray();
            for (int i = 0; a != null && i < a.length(); i++) {
                String k = a.optString(i);
                n.put(Docs.CASH_BOS.equals(k) ? Docs.OWN_BOS : Docs.ODOMETER.equals(k) ? Docs.OWN_ODO : Docs.PURCHASE_AGREEMENT.equals(k) ? Docs.OWN_MVPA : k);
            }
            try {
                o.put("items", n);
            } catch (JSONException ignored) {
            }
        }

        List<String> all() {
            LinkedHashSet<String> l = new LinkedHashSet<>();
            JSONArray a = o.optJSONArray("items");
            for (int i = 0; a != null && i < a.length(); i++) l.add("buyers_guide_dd".equals(a.optString(i)) ? Docs.BUYERS_GUIDE : a.optString(i));
            return new ArrayList<>(l);
        }

        /** The forms this app can print. The window sticker and the mirror tags are made on the website. */
        List<String> items() {
            List<String> l = all();
            for (int i = l.size() - 1; i >= 0; i--) if (!Docs.known(l.get(i))) l.remove(i);
            return l;
        }
    }

    private static Pack make(String id, String name, String type, boolean brand, String... items) {
        try {
            JSONObject o = new JSONObject().put("id", id).put("name", name).put("for", type).put("items", new JSONArray(Arrays.asList(items)));
            if (brand) o.put("brand", true);
            return new Pack(o);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static List<Pack> starting() {
        List<Pack> l = new ArrayList<>();
        l.add(make("cash_clean", "Cash deal, clean title", "cash", false, CASH));
        String[] rebuilt = Arrays.copyOf(CASH, CASH.length + 1);
        rebuilt[CASH.length] = Docs.BRAND_ACK;
        l.add(make("cash_rebuilt", "Cash deal, rebuilt title", "cash", true, rebuilt));
        l.add(make("finance", "Finance pack", "finance", false, Docs.TX_130U, Docs.BUYERS_GUIDE, Docs.TX_POA, Docs.TX_POA_CO, Docs.ODOMETER, Docs.INSURANCE, Docs.CONTACT, Docs.WE_OWE));
        l.add(make("bhph", "BHPH deal pack", "bhph", false, Docs.CREDIT_APP, Docs.BILL_OF_SALE, Docs.TRADE_EQUITY, Docs.CONTRACT, Docs.SCHEDULE, Docs.PRIVACY, Docs.RECEIPT, Docs.TX_130U, Docs.TX_POA, Docs.TX_POA_CO,
                Docs.INSURANCE, Docs.ODOMETER, Docs.AIRBAG, Docs.CONTACT, Docs.PRODUCTS, Docs.BUYERS_GUIDE, Docs.WE_OWE));
        l.add(make("wholesale", "Wholesale pack", "wholesale", false, Docs.BILL_OF_SALE, Docs.ODOMETER, Docs.TX_14313, Docs.TX_POA, Docs.TX_VTN));
        return l;
    }

    /** What a starting pack held before it was replaced. One that was never changed goes away; one that was changed stays. */
    private static String replaced(String id) {
        switch (id) {
            case "cash": return "bill_of_sale receipt tx_poa_co tx_poa tx_130u insurance odometer airbag optional_products contact_consent buyers_guide we_owe";
            case "trade": return "tx_130u bill_of_sale as_is odometer odometer_trade trade_payoff tx_poa_trade tx_vtn_trade buyers_guide tx_poa tx_repo";
            case "basic": return "tx_130u bill_of_sale odometer buyers_guide tx_poa";
            default: return "";
        }
    }

    static List<Pack> of(JSONArray saved, int version) {
        if (saved == null || saved.length() == 0) return starting();
        List<Pack> l = new ArrayList<>();
        for (int i = 0; i < saved.length(); i++) if (saved.optJSONObject(i) != null) l.add(new Pack(saved.optJSONObject(i)));
        if (version >= V) return l;
        if (version >= 3) return toOwn(l);
        List<Pack> out = new ArrayList<>();
        for (Pack p : starting()) if (p.id().startsWith("cash_") && find(l, p.key()) == null) out.add(p);
        for (Pack p : l) {
            JSONArray a = p.o.optJSONArray("items");
            StringBuilder was = new StringBuilder();
            for (int i = 0; a != null && i < a.length(); i++) was.append(i > 0 ? " " : "").append(a.optString(i));
            if (replaced(p.id()).isEmpty() || !replaced(p.id()).contentEquals(was)) out.add(p);
        }
        return toOwn(out);
    }

    private static List<Pack> toOwn(List<Pack> l) {
        for (Pack p : l) if (!p.mine() && "cash".equals(p.type())) p.toOwn();
        return l;
    }

    static List<Pack> all(Prefs prefs) {
        return of(prefs.packs(), prefs.packsV());
    }

    static Pack find(List<Pack> l, String key) {
        for (Pack p : l) if (p.key().equals(key)) return p;
        return null;
    }

    /** The pack that fits: the newest one the dealership made for this deal type, else the starting one, and on a cash deal the one for the car's title. */
    static Pack fits(List<Pack> l, String type, Db.Vehicle v) {
        boolean branded = v != null && v.branded();
        Pack mine = null, right = null, any = null;
        for (Pack p : l) {
            if (!p.type().equals(type)) continue;
            if (p.mine()) mine = p;
            if (right == null && p.brand() == branded) right = p;
            if (any == null) any = p;
        }
        return mine != null ? mine : right != null ? right : any != null ? any : l.get(0);
    }

    static JSONArray json(List<Pack> l) {
        JSONArray a = new JSONArray();
        for (Pack p : l) a.put(p.o);
        return a;
    }

    /** Puts a new or changed pack in the list, or takes it out when gone is true. */
    static List<Pack> with(List<Pack> l, Pack p, boolean gone) {
        List<Pack> out = new ArrayList<>();
        boolean there = false;
        for (Pack q : l) {
            if (!q.id().equals(p.id())) {
                out.add(q);
            } else if (!gone) {
                out.add(p);
                there = true;
            }
        }
        if (!gone && !there) out.add(p);
        return out;
    }

    /** Why this pack can't be saved, or "". */
    static String problem(List<Pack> l, String id, String name, List<String> items) {
        if (Fmt.empty(name)) return "Give the pack a name";
        if (items.isEmpty()) return "Tick at least one form";
        for (Pack p : l) if (!p.id().equals(id) && p.name().trim().equalsIgnoreCase(name.trim())) return "There is already a pack with that name";
        return "";
    }

    /** Whether a search finds a form: every word typed starts a word in its name, note or section. */
    static boolean finds(String key, String q) {
        String t = plain(Docs.docName(key) + " " + Docs.docDesc(key) + " " + Docs.section(key));
        for (String w : plain(q).trim().split(" ")) if (!w.isEmpty() && !t.contains(" " + w)) return false;
        return true;
    }

    private static String plain(String s) {
        return " " + s.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", " ").trim();
    }
}
