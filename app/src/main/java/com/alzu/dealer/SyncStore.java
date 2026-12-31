package com.alzu.dealer;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Turns the phone's rows into the website's records and back, and works out what changed. Field names are the
 * same on both sides; a website field without a column is kept in "more".
 */
final class SyncStore {
    private SyncStore() {}

    /** Bookkeeping that is never compared or kept as a normal field. */
    private static final Set<String> SYSTEM = new HashSet<>(Arrays.asList("updated", "updated_by", "rev", "deleted_by"));

    private static final String[] VEHICLE = {"stock", "vin", "make", "model", "trim", "body", "engine", "color", "acquired", "status", "title",
            "sold_date", "notes", "warranty", "brand", "seller_name", "seller_address", "seller_phone"};
    private static final String[] CUSTOMER = {"first", "middle", "last", "phone", "email", "street", "city", "state", "zip", "dob", "dl_number",
            "dl_state", "dl_expiry", "source", "status", "follow_up", "follow_up_note", "notes"};
    private static final String[] DEAL = {"deal_no", "type", "stage", "date", "lender", "trade_desc", "frequency", "first_due", "notes"};
    private static final String[] NOTE = {"date", "text"}, PAYMENT = {"date", "kind", "method", "note"}, EXPENSE = {"date", "category", "vendor", "method", "note"}, AMOUNT = {"amount"};
    private static final String[] VEHICLE_WHOLE = {"year", "miles"}, VEHICLE_MONEY = {"cost", "recon", "price"};
    private static final String[] DEAL_WHOLE = {"term"};
    private static final String[] DEAL_MONEY = {"price", "doc_fee", "tax_rate", "title_fees", "service_contract", "gap", "other_fees", "trade_allowance",
            "trade_payoff", "cash_down", "apr", "target_payment", "amount_financed", "payment", "total_sale_price"};
    private static final String[] NONE = {};

    static String[] texts(String t) {
        return "vehicles".equals(t) ? VEHICLE : "customers".equals(t) ? CUSTOMER : "deals".equals(t) ? DEAL
                : "payments".equals(t) ? PAYMENT : "expenses".equals(t) ? EXPENSE : "taxperiods".equals(t) ? NONE : NOTE;
    }

    static String[] wholes(String t) {
        return "vehicles".equals(t) ? VEHICLE_WHOLE : "deals".equals(t) ? DEAL_WHOLE : NONE;
    }

    static String[] monies(String t) {
        return "vehicles".equals(t) ? VEHICLE_MONEY : "deals".equals(t) ? DEAL_MONEY : "payments".equals(t) || "expenses".equals(t) ? AMOUNT : NONE;
    }

    /** Fields that point at another record, with the table they point into. */
    static String[][] refs(String t) {
        if ("deals".equals(t)) return new String[][]{{"customer_id", "customers"}, {"vehicle_id", "vehicles"}, {"cobuyer_id", "customers"}};
        if ("notes".equals(t)) return new String[][]{{"customer_id", "customers"}};
        if ("payments".equals(t)) return new String[][]{{"deal_id", "deals"}, {"customer_id", "customers"}};
        return new String[0][];
    }

    static final class Row {
        String table, cloudId, cloudTime;
        long id, updated, deleted;
        boolean dirty;
        /** The website's copy as last seen; null when the website doesn't have this record yet. */
        JSONObject base;
        /** This phone's values, in the website's terms. photos is a list of file names here. */
        JSONObject now;
    }

    static Row row(SQLiteDatabase db, String table, String where, String... args) {
        Cursor c = db.rawQuery("SELECT * FROM " + table + " WHERE " + where, args);
        try {
            return c.moveToFirst() ? read(db, table, c) : null;
        } catch (JSONException e) {
            throw new RuntimeException(e);
        } finally {
            c.close();
        }
    }

    private static Row read(SQLiteDatabase db, String table, Cursor c) throws JSONException {
        Row r = new Row();
        r.table = table;
        r.id = c.getLong(c.getColumnIndexOrThrow("id"));
        r.updated = c.getLong(c.getColumnIndexOrThrow("updated"));
        r.deleted = c.getLong(c.getColumnIndexOrThrow("deleted"));
        r.dirty = c.getInt(c.getColumnIndexOrThrow("dirty")) != 0;
        r.cloudId = str(c, "cloud_id");
        r.cloudTime = str(c, "cloud_time");
        String base = str(c, "base");
        r.base = base.isEmpty() ? null : new JSONObject(base);
        JSONObject o = Db.json(str(c, "more"));
        for (String k : texts(table)) o.put(k, str(c, k));
        for (String k : wholes(table)) o.put(k, c.getLong(c.getColumnIndexOrThrow(k)));
        for (String k : monies(table)) o.put(k, c.getDouble(c.getColumnIndexOrThrow(k)));
        for (String[] ref : refs(table)) {
            long local = c.getLong(c.getColumnIndexOrThrow(ref[0]));
            String known = r.base == null ? "" : r.base.optString(ref[0]);
            if (local > 0) {
                String cloud = Db.text(db, "SELECT cloud_id FROM " + ref[1] + " WHERE id=?", String.valueOf(local));
                o.put(ref[0], cloud);
                // Points at something the website doesn't have yet: give it its website id now.
                if (cloud.isEmpty() && !Db.text(db, "SELECT id FROM " + ref[1] + " WHERE id=?", String.valueOf(local)).isEmpty()) {
                    o.put(ref[0], giveId(db, ref[1], local));
                }
            } else {
                // Nothing here, but the website points at a record this phone doesn't have: leave the website's value.
                boolean here = !known.isEmpty() && !Db.text(db, "SELECT id FROM " + ref[1] + " WHERE cloud_id=?", known).isEmpty();
                o.put(ref[0], here ? "" : known);
            }
        }
        if ("vehicles".equals(table)) {
            JSONArray names = new JSONArray();
            for (String n : Photos.list(str(c, "photos"))) names.put(n);
            o.put("photos", names);
        }
        o.put("deleted", r.deleted);
        r.now = o;
        return r;
    }

    /** Only called while connected; before that the ids stay empty. */
    static String giveId(SQLiteDatabase db, String table, long id) {
        String have = Db.text(db, "SELECT cloud_id FROM " + table + " WHERE id=?", String.valueOf(id));
        if (!have.isEmpty()) return have;
        if (!Sync.linked()) return "";
        String fresh = Cloud.newId();
        db.execSQL("UPDATE " + table + " SET cloud_id=? WHERE id=?", new Object[]{fresh, id});
        return fresh;
    }

    /** Notes on the row whether it has something to send. */
    static void mark(SQLiteDatabase db, String table, long id) {
        String[] a = {String.valueOf(id)};
        if (Db.text(db, "SELECT base FROM " + table + " WHERE id=?", a).isEmpty()) {
            db.execSQL("UPDATE " + table + " SET dirty=1 WHERE id=?", a);
            return;
        }
        Row r = row(db, table, "id=?", a);
        if (r != null) db.execSQL("UPDATE " + table + " SET dirty=? WHERE id=?", new Object[]{changes(db, r).length() > 0 ? 1 : 0, id});
    }

    /** How many records wait to be sent. */
    static int waiting(SQLiteDatabase db) {
        int n = 0;
        for (String t : Db.TABLES) if (Sync.manager() || !Db.managersOnly(t)) n += number(db, "SELECT COUNT(*) FROM " + t + " WHERE " + TO_SEND);
        return n;
    }

    static int stuck(SQLiteDatabase db) {
        int n = 0;
        for (String t : Db.TABLES) n += number(db, "SELECT COUNT(*) FROM " + t + " WHERE problem IS NOT NULL AND problem<>''");
        return n;
    }

    /** Changed, not refused, and not something that was made and deleted before the website ever saw it. */
    static final String TO_SEND = "dirty=1 AND IFNULL(problem,'')='' AND NOT (base IS NULL AND IFNULL(deleted,0)>0 AND IFNULL(cloud_time,'')='')";

    static int number(SQLiteDatabase db, String sql, String... args) {
        String s = Db.text(db, sql, args);
        return s.isEmpty() ? 0 : Integer.parseInt(s);
    }

    /** What this phone changed: field → new value, photos as file names. */
    static JSONObject changes(SQLiteDatabase db, Row r) {
        JSONObject out = new JSONObject();
        try {
            for (String k : keys(r.now)) {
                Object b = r.base == null ? null : r.base.opt(k);
                if ("photos".equals(k)) {
                    if (!photoIds(db, r.now.optJSONArray(k)).equals(ids((JSONArray) b))) out.put(k, r.now.get(k));
                } else if (!same(r.now.opt(k), b)) {
                    out.put(k, r.now.get(k));
                }
            }
        } catch (JSONException e) {
            throw new RuntimeException(e);
        }
        return out;
    }

    static List<String> keys(JSONObject o) {
        List<String> l = new ArrayList<>();
        Iterator<String> it = o.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (!SYSTEM.contains(k)) l.add(k);
        }
        return l;
    }

    // ---------- Comparing ----------

    /** Empty, missing, zero and "no" all mean "nothing here". */
    static boolean blank(Object v) {
        if (v == null || v == JSONObject.NULL || Boolean.FALSE.equals(v)) return true;
        if (v instanceof Number) return ((Number) v).doubleValue() == 0;
        if (v instanceof JSONArray) return ((JSONArray) v).length() == 0;
        if (v instanceof JSONObject) return ((JSONObject) v).length() == 0;
        return String.valueOf(v).isEmpty();
    }

    static boolean same(Object a, Object b) {
        if (blank(a) || blank(b)) return blank(a) && blank(b);
        if (a instanceof Number && b instanceof Number) return Math.abs(((Number) a).doubleValue() - ((Number) b).doubleValue()) < 1e-9;
        if (a instanceof Number || b instanceof Number) {
            try {
                return Math.abs(Double.parseDouble(String.valueOf(a)) - Double.parseDouble(String.valueOf(b))) < 1e-9;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        if (a instanceof JSONArray && b instanceof JSONArray) {
            JSONArray x = (JSONArray) a, y = (JSONArray) b;
            if (x.length() != y.length()) return false;
            for (int i = 0; i < x.length(); i++) if (!same(x.opt(i), y.opt(i))) return false;
            return true;
        }
        if (a instanceof JSONObject && b instanceof JSONObject) {
            JSONObject x = (JSONObject) a, y = (JSONObject) b;
            Set<String> all = new HashSet<>();
            for (Iterator<String> i = x.keys(); i.hasNext(); ) all.add(i.next());
            for (Iterator<String> i = y.keys(); i.hasNext(); ) all.add(i.next());
            for (String k : all) if (!same(x.opt(k), y.opt(k))) return false;
            return true;
        }
        return String.valueOf(a).equals(String.valueOf(b));
    }

    // ---------- Photos ----------

    /** The website's lines for a car's photos, without the small pictures: just what identifies each one. */
    static JSONArray slim(JSONArray entries) throws JSONException {
        JSONArray out = new JSONArray();
        if (entries != null) for (int i = 0; i < entries.length(); i++) out.put(new JSONObject().put("id", idOf(entries.opt(i))));
        return out;
    }

    /** A photo's id, or for an old link-only photo its address. */
    static String idOf(Object entry) {
        if (entry instanceof JSONObject) {
            JSONObject o = (JSONObject) entry;
            return !o.optString("id").isEmpty() ? o.optString("id") : o.optString("url");
        }
        return entry == null ? "" : String.valueOf(entry);
    }

    static List<String> ids(JSONArray entries) {
        List<String> out = new ArrayList<>();
        if (entries != null) for (int i = 0; i < entries.length(); i++) out.add(idOf(entries.opt(i)));
        return out;
    }

    /** Website ids for the phone's photo files. One the website doesn't have yet counts as "new:<file>". */
    static List<String> photoIds(SQLiteDatabase db, JSONArray names) {
        List<String> out = new ArrayList<>();
        if (names == null) return out;
        for (int i = 0; i < names.length(); i++) {
            String n = names.optString(i);
            String id = Db.text(db, "SELECT cloud_id FROM photo_map WHERE name=?", n);
            out.add(id.isEmpty() ? "new:" + n : id);
        }
        return out;
    }

    /** The file name for a website photo, remembering its small picture. */
    static String nameFor(SQLiteDatabase db, Object entry) {
        String id = idOf(entry);
        if (id.isEmpty()) return "";
        String name = Db.text(db, "SELECT name FROM photo_map WHERE cloud_id=?", id);
        String line = entry instanceof JSONObject ? entry.toString() : "";
        if (name.isEmpty()) {
            name = id.matches("[A-Za-z0-9_-]{1,60}") ? "c_" + id + ".jpg" : "u_" + Integer.toHexString(id.hashCode()) + "_" + id.length() + ".jpg";
            db.execSQL("INSERT OR REPLACE INTO photo_map (name, cloud_id, entry, sent) VALUES (?,?,?,1)", new Object[]{name, id, line});
        } else if (!line.isEmpty()) {
            db.execSQL("UPDATE photo_map SET entry=? WHERE name=?", new Object[]{line, name});
        }
        return name;
    }

    // ---------- Taking in the website's copy ----------

    /** Which fields both sides changed, for the log. */
    static final class Merged {
        final List<String> clashes = new ArrayList<>();
        boolean tookAny, keptAny;
    }

    /**
     * Combines the website's record with the phone's, field by field: a field only one side changed keeps that
     * change; one that both changed keeps the newer edit. Returns null when this phone has never had the record.
     */
    static Merged take(SQLiteDatabase db, String table, Cloud.Doc doc) throws JSONException {
        Row r = row(db, table, "cloud_id=?", doc.id);
        JSONObject remote = doc.data;
        JSONObject base = new JSONObject();
        for (String k : keys(remote)) base.put(k, "photos".equals(k) ? slim(remote.optJSONArray(k)) : remote.get(k));
        long remoteUpdated = Math.min(remote.optLong("updated"), System.currentTimeMillis());
        if (r == null) {
            if (remote.optLong("deleted") > 0) return null;
            ContentValues c = columns(db, table, remote, remote.optJSONArray("photos") == null ? null : names(db, remote.optJSONArray("photos")));
            stamp(c, base, doc, remoteUpdated);
            c.put("cloud_id", doc.id);
            if ("taxperiods".equals(table)) c.put("period", doc.id);
            c.put("dirty", 0);
            db.insertOrThrow(table, null, c);
            return null;
        }
        Merged m = new Merged();
        JSONObject out = new JSONObject();
        JSONArray photos = null;
        Set<String> all = new LinkedHashSet<>(keys(r.now));
        all.addAll(keys(remote));
        for (String k : all) {
            if ("photos".equals(k)) {
                photos = mergePhotos(db, r, remote.optJSONArray(k), remoteUpdated);
                continue;
            }
            Object l = r.now.opt(k), w = remote.opt(k), b = r.base == null ? null : r.base.opt(k);
            if (same(l, w)) out.put(k, w == null ? l : w);
            else if (same(w, b)) {
                out.put(k, l);
                m.keptAny = true;
            } else if (same(l, b)) {
                out.put(k, w == null ? "" : w);
                m.tookAny = true;
            } else if ("jacket".equals(k) || "papers".equals(k)) {
                // Papers put in the deal jacket, or PDFs in its spots, on both sides all stay.
                Object both = Jacket.join(b, l, w);
                out.put(k, both);
                if (!same(both, w)) m.keptAny = true;
                m.tookAny = true;
            } else {
                boolean theirs = remoteUpdated > r.updated;
                out.put(k, theirs ? (w == null ? "" : w) : l);
                if (theirs) m.tookAny = true;
                else m.keptAny = true;
                m.clashes.add(k);
            }
        }
        if ("deals".equals(table) && m.tookAny && m.keptAny && out.optLong("deleted") == 0) recount(out);
        ContentValues c = columns(db, table, out, photos);
        stamp(c, base, doc, m.keptAny ? Math.max(r.updated, remoteUpdated) : remoteUpdated);
        c.put("dirty", 1);
        db.update(table, c, "id=?", new String[]{String.valueOf(r.id)});
        mark(db, table, r.id);
        return m;
    }

    /** Throws away this phone's unsent change and takes the website's record as it is. */
    static void replace(SQLiteDatabase db, String table, long id, Cloud.Doc doc) throws JSONException {
        JSONObject remote = doc.data, base = new JSONObject();
        for (String k : keys(remote)) base.put(k, "photos".equals(k) ? slim(remote.optJSONArray(k)) : remote.get(k));
        ContentValues c = columns(db, table, remote, "vehicles".equals(table) ? names(db, remote.optJSONArray("photos") == null ? new JSONArray() : remote.optJSONArray("photos")) : null);
        stamp(c, base, doc, remote.optLong("updated"));
        c.put("dirty", 0);
        c.putNull("problem");
        db.update(table, c, "id=?", new String[]{String.valueOf(id)});
    }

    private static void stamp(ContentValues c, JSONObject base, Cloud.Doc doc, long updated) {
        c.put("base", base.toString());
        c.put("cloud_time", doc.updateTime);
        c.put("updated", updated);
    }

    /** Website values → columns, the rest → more. */
    static ContentValues columns(SQLiteDatabase db, String table, JSONObject o, JSONArray photos) throws JSONException {
        ContentValues c = new ContentValues();
        JSONObject more = new JSONObject();
        Set<String> done = new HashSet<>(Arrays.asList("photos", "deleted"));
        for (String k : texts(table)) {
            c.put(k, text(o.opt(k)));
            done.add(k);
        }
        for (String k : wholes(table)) {
            c.put(k, Math.round(number(o.opt(k))));
            done.add(k);
        }
        for (String k : monies(table)) {
            c.put(k, number(o.opt(k)));
            done.add(k);
        }
        for (String[] ref : refs(table)) {
            String cloud = text(o.opt(ref[0]));
            String local = cloud.isEmpty() ? "" : Db.text(db, "SELECT id FROM " + ref[1] + " WHERE cloud_id=?", cloud);
            c.put(ref[0], local.isEmpty() ? 0L : Long.parseLong(local));
            done.add(ref[0]);
        }
        for (String k : keys(o)) if (!done.contains(k)) more.put(k, o.get(k));
        c.put("more", more.toString());
        c.put("deleted", o.optLong("deleted"));
        if (photos != null) {
            List<String> l = new ArrayList<>();
            for (int i = 0; i < photos.length(); i++) if (!photos.optString(i).isEmpty()) l.add(photos.optString(i));
            c.put("photos", Photos.join(l));
        }
        return c;
    }

    private static JSONArray names(SQLiteDatabase db, JSONArray entries) {
        JSONArray out = new JSONArray();
        for (int i = 0; i < entries.length(); i++) {
            String n = nameFor(db, entries.opt(i));
            if (!n.isEmpty()) out.put(n);
        }
        return out;
    }

    /** Photos added on either side stay, photos removed on either side go. */
    private static JSONArray mergePhotos(SQLiteDatabase db, Row r, JSONArray remote, long remoteUpdated) {
        JSONArray mine = r.now.optJSONArray("photos");
        List<String> was = r.base == null ? new ArrayList<String>() : ids(r.base.optJSONArray("photos"));
        List<String> theirs = ids(remote), ours = photoIds(db, mine);
        JSONArray theirNames = remote == null ? new JSONArray() : names(db, remote);
        if (ours.equals(theirs) || theirs.equals(was)) return mine;
        if (ours.equals(was)) return theirNames;
        LinkedHashSet<String> out = new LinkedHashSet<>();
        boolean theirOrder = remoteUpdated > r.updated;
        for (int pass = 0; pass < 2; pass++) {
            if (theirOrder == (pass == 0)) {
                for (int i = 0; i < theirNames.length(); i++) if (!was.contains(theirs.get(i)) || ours.contains(theirs.get(i))) out.add(theirNames.optString(i));
            } else if (mine != null) {
                for (int i = 0; i < mine.length(); i++) if (!was.contains(ours.get(i)) || theirs.contains(ours.get(i))) out.add(mine.optString(i));
            }
        }
        return new JSONArray(out);
    }

    static double number(Object v) {
        return v instanceof Number ? ((Number) v).doubleValue() : Fmt.parse(v == null || v == JSONObject.NULL ? "" : String.valueOf(v));
    }

    static String text(Object v) {
        if (v == null || v == JSONObject.NULL) return "";
        return v instanceof Number ? Fmt.rate(((Number) v).doubleValue()) : String.valueOf(v);
    }

    /** Works the payment out again after two people changed different numbers on the same deal. */
    static void recount(JSONObject d) throws JSONException {
        Finance.Input in = Finance.input(d);
        Finance.Result r = Finance.desk(in);
        d.put("amount_financed", r.amountFinanced);
        d.put("payment", in.financed ? r.payment : 0);
        d.put("term", in.financed ? r.term : 0);
        d.put("total_sale_price", r.totalSalePrice);
    }

    /** Deals and notes that came in before the customer or car they belong to. */
    static void joinUp(SQLiteDatabase db) {
        for (String t : new String[]{"deals", "notes", "payments"}) {
            for (String[] ref : refs(t)) {
                List<String[]> found = new ArrayList<>();
                Cursor c = db.rawQuery("SELECT id, base FROM " + t + " WHERE IFNULL(" + ref[0] + ",0)=0 AND base IS NOT NULL", null);
                try {
                    while (c.moveToNext()) {
                        String want = Db.json(c.getString(1)).optString(ref[0]);
                        if (want.isEmpty()) continue;
                        String local = Db.text(db, "SELECT id FROM " + ref[1] + " WHERE cloud_id=?", want);
                        if (!local.isEmpty()) found.add(new String[]{local, c.getString(0)});
                    }
                } finally {
                    c.close();
                }
                // A co-buyer the person took off the deal is a change to send, not a gap to fill.
                for (String[] f : found) db.execSQL("UPDATE " + t + " SET " + ref[0] + "=? WHERE id=? AND dirty=0", f);
            }
        }
    }

    static void log(SQLiteDatabase db, String text) {
        db.execSQL("INSERT INTO sync_log (at, text) VALUES (?,?)", new Object[]{System.currentTimeMillis(), text});
        db.execSQL("DELETE FROM sync_log WHERE id NOT IN (SELECT id FROM sync_log ORDER BY id DESC LIMIT 60)");
    }

    private static String str(Cursor c, String col) {
        String v = c.getString(c.getColumnIndexOrThrow(col));
        return v == null ? "" : v;
    }
}
