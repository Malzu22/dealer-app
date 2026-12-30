package com.alzu.dealer;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The first time a phone with records on it joins a dealership: works out which cars, customers and deals are the
 * same on both sides, so they can be shown and agreed to before anything is sent.
 */
final class Connect {
    private Connect() {}

    static final class Plan {
        String dealer = "", dealerName = "";
        final Map<String, Integer> phone = new HashMap<>(), website = new HashMap<>();
        /** Rows that are already on the website: {table, phone row, website id, name}. */
        final List<String[]> same = new ArrayList<>();
        /** Deal numbers used for different deals on the two sides. */
        final List<String> numbers = new ArrayList<>();

        int phone(String t) {
            return phone.containsKey(t) ? phone.get(t) : 0;
        }

        int website(String t) {
            return website.containsKey(t) ? website.get(t) : 0;
        }

        int same(String t) {
            int n = 0;
            for (String[] s : same) if (s[0].equals(t)) n++;
            return n;
        }

        boolean phoneEmpty() {
            int n = 0;
            for (String t : Db.TABLES) n += phone(t);
            return n == 0;
        }

        /** What will happen, in plain words. */
        String text() {
            StringBuilder b = new StringBuilder();
            String[][] words = {{"vehicles", "car", "cars"}, {"customers", "customer", "customers"}, {"deals", "deal", "deals"}};
            for (String[] w : words) {
                String t = w[0];
                int fresh = phone(t) - same(t), down = website(t) - same(t);
                b.append(w[2].substring(0, 1).toUpperCase(java.util.Locale.US)).append(w[2].substring(1)).append(": ");
                List<String> parts = new ArrayList<>();
                if (same(t) > 0) parts.add(same(t) + " on both, combined into one each");
                if (fresh > 0) parts.add(fresh + " only on this phone, added to the website");
                if (down > 0) parts.add(down + " only on the website, added to this phone");
                b.append(parts.isEmpty() ? "none yet" : android.text.TextUtils.join("; ", parts)).append(".\n");
            }
            if (!same.isEmpty()) {
                b.append("\nCombined:\n");
                int shown = 0;
                for (String[] s : same) {
                    if (s[3].isEmpty()) continue;
                    if (shown++ == 12) {
                        b.append("and ").append(same("vehicles") + same("customers") + same("deals") - 12).append(" more\n");
                        break;
                    }
                    b.append("• ").append(s[3]).append('\n');
                }
                b.append("When both have a different value, the one changed last is kept. An empty value never replaces a filled one.\n");
            }
            if (!numbers.isEmpty()) {
                b.append("\nDeal numbers used for different deals on the phone and the website: ").append(android.text.TextUtils.join(", ", numbers))
                        .append(". Both deals are kept, so you may want to renumber one.\n");
            }
            return b.toString().trim();
        }
    }

    // ---------- Working out what matches ----------

    static Plan plan(SQLiteDatabase db, Cloud cloud, String dealer, String dealerName) throws Cloud.Err {
        Plan p = new Plan();
        p.dealer = dealer;
        p.dealerName = dealerName;
        for (String t : Db.TABLES) p.phone.put(t, SyncStore.number(db, "SELECT COUNT(*) FROM " + t + " WHERE IFNULL(deleted,0)=0"));
        Map<String, List<Cloud.Doc>> there = new HashMap<>();
        for (String t : Db.TABLES) {
            List<Cloud.Doc> live = new ArrayList<>();
            // Nothing on the phone: only the counts matter, and those come with the first full read anyway.
            if (!p.phoneEmpty()) {
                String[] next = {""};
                try {
                    do {
                        for (Cloud.Doc d : cloud.page("dealers/" + dealer + "/" + t, "vehicles".equals(t) ? 20 : 300, next)) {
                            d.data.remove("photos"); // small pictures add up
                            if (d.data.optLong("deleted") == 0) live.add(d);
                        }
                    } while (!next[0].isEmpty());
                } catch (Cloud.Err e) {
                    // Sales staff can't read expenses and tax periods, so theirs stay on the phone.
                    if (e.kind != Cloud.Err.DENIED || !Db.managersOnly(t)) throw e;
                }
            }
            p.website.put(t, live.size());
            there.put(t, live);
        }
        if (p.phoneEmpty()) return p;

        Map<Long, String> cars = new HashMap<>(), people = new HashMap<>(), sales = new HashMap<>();
        Set<String> used = new HashSet<>();
        for (SyncStore.Row r : rows(db, "vehicles")) {
            Cloud.Doc best = null;
            for (Cloud.Doc d : there.get("vehicles")) {
                if (used.contains(d.id) || !sameCar(r, d)) continue;
                if (best == null || !same(best, r, "stock") && same(d, r, "stock")) best = d;
            }
            if (best == null) continue;
            used.add(best.id);
            cars.put(r.id, best.id);
            String vin = r.now.optString("vin");
            p.same.add(new String[]{"vehicles", String.valueOf(r.id), best.id, words(r.now.optLong("year") > 0 ? r.now.optString("year") : "", r.now.optString("make"),
                    r.now.optString("model"), "(VIN ending " + vin.substring(Math.max(0, vin.length() - 6)) + ")")});
        }
        for (SyncStore.Row r : rows(db, "customers")) {
            Cloud.Doc best = null;
            for (Cloud.Doc d : there.get("customers")) {
                if (used.contains(d.id)) continue;
                int how = samePerson(r, d);
                if (how == 2 || (how == 1 && best == null)) best = d;
                if (how == 2) break;
            }
            if (best == null) continue;
            used.add(best.id);
            people.put(r.id, best.id);
            p.same.add(new String[]{"customers", String.valueOf(r.id), best.id, words(r.now.optString("first"), r.now.optString("last"), r.now.optString("company"))});
        }
        for (SyncStore.Row r : rows(db, "deals")) {
            String no = digits(r.now.optString("deal_no"));
            String car = value(cars, local(db, "deals", r.id, "vehicle_id")), buyer = value(people, local(db, "deals", r.id, "customer_id"));
            Cloud.Doc hit = null;
            boolean clash = false;
            for (Cloud.Doc d : there.get("deals")) {
                if (used.contains(d.id) || no.isEmpty() || !no.equals(digits(d.data.optString("deal_no")))) continue;
                String dc = d.data.optString("vehicle_id"), db2 = d.data.optString("customer_id");
                if (!car.isEmpty() ? car.equals(dc) : !buyer.isEmpty() && buyer.equals(db2) && dc.isEmpty()) hit = d;
                else clash = true;
            }
            if (hit != null) {
                used.add(hit.id);
                sales.put(r.id, hit.id);
                p.same.add(new String[]{"deals", String.valueOf(r.id), hit.id, "Deal #" + r.now.optString("deal_no")});
            } else if (clash) {
                p.numbers.add("#" + r.now.optString("deal_no"));
            }
        }
        for (SyncStore.Row r : rows(db, "notes")) {
            String person = value(people, local(db, "notes", r.id, "customer_id"));
            if (person.isEmpty()) continue;
            for (Cloud.Doc d : there.get("notes")) {
                if (used.contains(d.id) || !person.equals(d.data.optString("customer_id")) || !same(d, r, "date") || !same(d, r, "text")) continue;
                used.add(d.id);
                p.same.add(new String[]{"notes", String.valueOf(r.id), d.id, ""});
                break;
            }
        }
        // Money already on both sides (an imported backup, say) is not counted twice.
        for (SyncStore.Row r : rows(db, "payments")) {
            String deal = value(sales, local(db, "payments", r.id, "deal_id"));
            if (!deal.isEmpty()) match(p, used, there, r, deal, "date", "amount", "kind");
        }
        for (SyncStore.Row r : rows(db, "expenses")) match(p, used, there, r, null, "date", "amount", "category");
        for (SyncStore.Row r : rows(db, "taxperiods")) {
            String id = Db.text(db, "SELECT period FROM taxperiods WHERE id=?", String.valueOf(r.id));
            for (Cloud.Doc d : there.get("taxperiods")) if (d.id.equals(id)) p.same.add(new String[]{"taxperiods", String.valueOf(r.id), id, ""});
        }
        return p;
    }

    private static void match(Plan p, Set<String> used, Map<String, List<Cloud.Doc>> there, SyncStore.Row r, String deal, String... keys) {
        for (Cloud.Doc d : there.get(r.table)) {
            boolean same = !used.contains(d.id) && (deal == null || deal.equals(d.data.optString("deal_id")))
                    && SyncStore.same(d.data.opt("vendor"), r.now.opt("vendor")) && SyncStore.same(d.data.opt("void"), r.now.opt("void"));
            for (String k : keys) same = same && same(d, r, k);
            if (!same) continue;
            used.add(d.id);
            p.same.add(new String[]{r.table, String.valueOf(r.id), d.id, ""});
            return;
        }
    }

    /** Same VIN, unless one side sold it before the other bought it (a car that came back). */
    private static boolean sameCar(SyncStore.Row r, Cloud.Doc d) {
        String a = vin(r.now.optString("vin")), b = vin(d.data.optString("vin"));
        if (a.length() < 11 || !a.equals(b)) return false;
        return !cameBack(r.now.optString("status"), r.now.optString("sold_date"), d.data.optString("acquired"))
                && !cameBack(d.data.optString("status"), d.data.optString("sold_date"), r.now.optString("acquired"));
    }

    private static boolean cameBack(String status, String sold, String bought) {
        return "sold".equals(status) && Fmt.isIso(sold) && Fmt.isIso(bought) && bought.compareTo(sold) > 0;
    }

    /** 2 = same license number, 1 = same name and phone, 0 = not the same. */
    private static int samePerson(SyncStore.Row r, Cloud.Doc d) {
        String la = vin(r.now.optString("dl_number")), lb = vin(d.data.optString("dl_number"));
        String sa = vin(r.now.optString("dl_state")), sb = vin(d.data.optString("dl_state"));
        boolean both = la.length() >= 4 && lb.length() >= 4;
        if (both) return la.equals(lb) && (sa.isEmpty() || sb.isEmpty() || sa.equals(sb)) ? 2 : 0;
        String na = name(r.now.optString("first"), r.now.optString("last"), r.now.optString("company"));
        String nb = name(d.data.optString("first"), d.data.optString("last"), d.data.optString("company"));
        String pa = phone(r.now.optString("phone")), pb = phone(d.data.optString("phone"));
        return !na.isEmpty() && na.equals(nb) && pa.length() == 10 && pa.equals(pb) ? 1 : 0;
    }

    // ---------- Going ahead ----------

    /** Notes the agreed matches. The first full sync then combines them and sends the rest. */
    static void combine(SQLiteDatabase db, Plan p) {
        db.beginTransaction();
        try {
            for (String t : Db.TABLES) db.execSQL("UPDATE " + t + " SET cloud_id=NULL, base=NULL, cloud_time=NULL, problem=NULL, dirty=1");
            for (String t : Db.TABLES) db.execSQL("DELETE FROM " + t + " WHERE IFNULL(deleted,0)>0");
            db.execSQL("UPDATE taxperiods SET cloud_id=period"); // a period keeps its name everywhere
            db.delete("photo_map", null, null);
            for (String[] s : p.same) db.execSQL("UPDATE " + s[0] + " SET cloud_id=? WHERE id=?", new Object[]{s[2], s[1]});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    // ---------- Small helpers ----------

    private static List<SyncStore.Row> rows(SQLiteDatabase db, String t) {
        List<String> ids = new ArrayList<>();
        Cursor c = db.rawQuery("SELECT id FROM " + t + " WHERE IFNULL(deleted,0)=0 ORDER BY id", null);
        try {
            while (c.moveToNext()) ids.add(c.getString(0));
        } finally {
            c.close();
        }
        List<SyncStore.Row> out = new ArrayList<>();
        for (String id : ids) out.add(SyncStore.row(db, t, "id=?", id));
        return out;
    }

    private static long local(SQLiteDatabase db, String t, long id, String col) {
        String s = Db.text(db, "SELECT " + col + " FROM " + t + " WHERE id=?", String.valueOf(id));
        return s.isEmpty() ? 0 : Long.parseLong(s);
    }

    private static String value(Map<Long, String> m, long id) {
        return m.containsKey(id) ? m.get(id) : "";
    }

    private static boolean same(Cloud.Doc d, SyncStore.Row r, String k) {
        return !SyncStore.blank(d.data.opt(k)) && SyncStore.same(d.data.opt(k), r.now.opt(k));
    }

    private static String vin(String s) {
        return Fmt.nz(s).toUpperCase(java.util.Locale.US).replaceAll("[^A-Z0-9]", "");
    }

    private static String digits(String s) {
        return Fmt.nz(s).replaceAll("\\D", "");
    }

    static String phone(String s) {
        String d = digits(s);
        return d.length() == 11 && d.startsWith("1") ? d.substring(1) : d;
    }

    private static String name(String first, String last, String company) {
        String n = (Fmt.nz(first) + " " + Fmt.nz(last)).trim();
        return (n.isEmpty() ? Fmt.nz(company) : n).toLowerCase(java.util.Locale.US).replaceAll("\\s+", " ");
    }

    private static String words(String... w) {
        StringBuilder b = new StringBuilder();
        for (String s : w) if (!Fmt.empty(s)) b.append(b.length() > 0 ? " " : "").append(s);
        return b.toString();
    }
}
