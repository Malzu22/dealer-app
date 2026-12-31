package com.alzu.dealer;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A deal's jacket: every pack printed from the deal, kept as the details it was filled with, so it opens and prints the
 * same way again after the car, the buyer or the deal has changed. The same entries as on the website (jacketEntry() in
 * web/js/forms.js), so a pack printed on one shows up on the other. The signed paper is still the record.
 */
final class Jacket {
    private Jacket() {}

    static final int MAX = 20;
    /** Goes up when the wording of Dealer Desk's own forms changes. Same number as EDITION in web/js/forms.js. */
    static final int EDITION = 1;

    private static final List<String> OWN = Arrays.asList("id", "rev", "updated", "updated_by", "deleted", "deleted_by", "photos", "notes", "phone_updated", "phone_key");
    private static final List<String> COSTS = Arrays.asList("cost", "recon", "pack", "write_down");
    /** Job and income, kept only with a credit application. */
    static final List<String> CREDIT = new ArrayList<>(Arrays.asList("res_type", "res_time", "res_payment", "landlord", "prev_address", "prev_res_time", "employer", "job_title", "job_time",
            "employer_address", "employer_phone", "income", "pay_period", "next_payday", "prev_employer", "prev_job_time", "other_income", "other_income_amount"));
    static {
        for (int i = 1; i <= 4; i++) CREDIT.addAll(Arrays.asList("ref" + i + "_name", "ref" + i + "_phone", "ref" + i + "_rel"));
    }

    static final class Entry {
        String id, name, by;
        long at;
        int edition;
        final List<String> items = new ArrayList<>();
        JSONObject all;
    }

    /** The papers in a deal's jacket, newest first. */
    static List<Entry> of(Db.Deal d) {
        List<Entry> out = new ArrayList<>();
        JSONObject j = d.more.optJSONObject("jacket");
        if (j == null) return out;
        for (String id : SyncStore.keys(j)) {
            JSONObject o = j.optJSONObject(id);
            JSONArray items = o == null ? null : o.optJSONArray("items");
            if (items == null || o.optJSONObject("deal") == null) continue;
            Entry e = new Entry();
            e.id = id;
            e.name = o.optString("name");
            e.by = o.optString("by");
            e.at = o.optLong("at");
            e.edition = o.optInt("ed");
            for (int i = 0; i < items.length(); i++) e.items.add(items.optString(i));
            e.all = o;
            out.add(e);
        }
        Collections.sort(out, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                return Long.compare(b.at, a.at);
            }
        });
        return out;
    }

    /** pack is the pack's name. What the jacket keeps: never costs, notes or pictures. */
    static JSONObject entry(SQLiteDatabase db, Db.Deal d, Prefs p, String pack, List<String> items) throws JSONException {
        Set<String> deal = new HashSet<>(OWN), car = new HashSet<>(OWN), person = new HashSet<>(OWN);
        deal.addAll(Arrays.asList("jacket", "back_gross"));
        car.add("key_code");
        if (!items.contains(Docs.RECAP) && !items.contains(Docs.PURCHASE_ORDER)) car.addAll(COSTS);
        person.addAll(Arrays.asList("follow_up", "follow_up_note"));
        if (!items.contains(Docs.CREDIT_APP)) person.addAll(CREDIT);
        JSONObject e = new JSONObject().put("name", pack).put("items", new JSONArray(items)).put("at", System.currentTimeMillis()).put("by", Sync.who()).put("ed", EDITION)
                .put("deal", record(db, "deals", d.id, deal)).put("vehicle", record(db, "vehicles", d.vehicleId, car)).put("customer", record(db, "customers", d.customerId, person)).put("dealer", p.forJacket());
        if (d.cobuyerId > 0) e.put("cobuyer", record(db, "customers", d.cobuyerId, person));
        JSONArray pays = new JSONArray();
        android.database.Cursor q = db.rawQuery("SELECT id FROM payments WHERE deal_id=? AND IFNULL(deleted,0)=0 ORDER BY date, id", new String[]{String.valueOf(d.id)});
        try {
            while (q.moveToNext()) pays.put(record(db, "payments", q.getLong(0), new HashSet<>(OWN)));
        } finally {
            q.close();
        }
        if (pays.length() > 0) e.put("pays", pays);
        return e;
    }

    private static JSONObject record(SQLiteDatabase db, String table, long id, Set<String> skip) throws JSONException {
        SyncStore.Row r = SyncStore.row(db, table, "id=?", String.valueOf(id));
        JSONObject out = new JSONObject();
        if (r != null) for (String k : SyncStore.keys(r.now)) if (!skip.contains(k) && !SyncStore.blank(r.now.opt(k))) out.put(k, r.now.get(k));
        return out;
    }

    /** The same papers with the same details, whenever they were printed. */
    static boolean same(JSONObject a, JSONObject b) {
        for (String k : new String[]{"name", "items", "ed", "deal", "vehicle", "customer", "cobuyer", "dealer", "pays"}) if (!SyncStore.same(a.opt(k), b.opt(k))) return false;
        return true;
    }

    /** Puts a printed pack in the jacket. Returns what to tell the person. */
    static String add(Db db, Db.Deal d, Prefs p, String pack, List<String> items) throws JSONException {
        if (!Sync.manager() && "sold".equals(d.stage)) return "This deal is sold, so a manager has to print it to save it in the deal jacket.";
        JSONObject e = entry(db.getReadableDatabase(), d, p, pack, items);
        List<Entry> have = of(d);
        String id = "";
        for (Entry x : have) if (same(x.all, e)) id = x.id;
        if (id.isEmpty() && have.size() >= MAX) return "This deal's jacket is full (" + MAX + "). Remove an old one to save this one.";
        put(db, d, id.isEmpty() ? "j" + Long.toString(System.currentTimeMillis(), 36) + Integer.toString((int) (Math.random() * 46656), 36) : id, e);
        return "Saved in the deal jacket";
    }

    static void remove(Context c, Db db, Db.Deal d, String id) throws JSONException {
        java.util.Map<String, Integer> before = Papers.used(d.more);
        put(db, d, id, JSONObject.NULL);
        Papers.tidy(c, before, d);
    }

    private static void put(Db db, Db.Deal d, String id, Object entry) throws JSONException {
        // A new object, so the save sees that it changed.
        JSONObject was = d.more.optJSONObject("jacket"), now = was == null ? new JSONObject() : new JSONObject(was.toString());
        now.put(id, entry);
        d.set("jacket", now);
        db.save(d);
    }

    /** Both sides' papers when the phone and the website each put some in. */
    static Object join(Object base, Object mine, Object theirs) throws JSONException {
        JSONObject b = base instanceof JSONObject ? (JSONObject) base : new JSONObject(), m = mine instanceof JSONObject ? (JSONObject) mine : new JSONObject();
        JSONObject out = theirs instanceof JSONObject ? new JSONObject(theirs.toString()) : new JSONObject();
        for (String k : SyncStore.keys(m)) if (!SyncStore.same(m.opt(k), b.opt(k))) out.put(k, m.get(k));
        return out;
    }

    /** Makes the PDF again from what was kept. */
    static File open(Context c, Entry e, String dealNo) throws Exception {
        return Docs.jacketFile(c, e.name, e.items, data(c, e), "deal-" + dealNo + "-" + e.id);
    }

    /** The car, the buyer, the deal and the dealership as they were when it was printed. */
    static Docs.Data data(Context c, Entry e) throws JSONException {
        Db then = new Db(c, null); // only in memory, gone when it closes
        try {
            SQLiteDatabase db = then.getWritableDatabase();
            Db.Deal d = then.deal(put(db, "deals", e.all.optJSONObject("deal")));
            Db.Vehicle v = then.vehicle(put(db, "vehicles", e.all.optJSONObject("vehicle")));
            Db.Customer cu = then.customer(put(db, "customers", e.all.optJSONObject("customer")));
            Docs.Data x = new Docs.Data(d, v, cu, Prefs.fromJacket(c, e.all.optJSONObject("dealer")));
            JSONArray pays = e.all.optJSONArray("pays");
            for (int i = 0; pays != null && i < pays.length(); i++) if (pays.optJSONObject(i) != null) x.pays.add(pays.optJSONObject(i));
            JSONObject co = e.all.optJSONObject("cobuyer");
            if (co != null) x.co = then.customer(put(db, "customers", co));
            return x;
        } finally {
            then.close();
        }
    }

    private static long put(SQLiteDatabase db, String table, JSONObject o) throws JSONException {
        return db.insertOrThrow(table, null, SyncStore.columns(db, table, o == null ? new JSONObject() : o, null));
    }
}
