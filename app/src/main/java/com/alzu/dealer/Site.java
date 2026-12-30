package com.alzu.dealer;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the website's pages ask for when they run inside the app (assets/phone/fb.js): the phone's own records in the
 * website's terms, and saving back into them. Sharing then sends them like any other change. Only remote() goes online.
 * A record the website doesn't know yet is called p and its number here.
 */
final class Site {
    /** The parts of the website's database these pages may reach. The database's own rules still decide who may do what. */
    private static final String REACH = "(dealers/[^/]+/(members|approvals|activity)|invites|sites)(/.*)?";
    private static final Set<String> OURS = new HashSet<>(Arrays.asList("rev", "updated", "updated_by", "deleted_by", "photos"));

    private final Context c;
    private final Db helper;

    Site(Context c) {
        this(c, Db.get(c));
    }

    /** Tests bring their own phone. */
    Site(Context c, Db db) {
        this.c = c.getApplicationContext();
        helper = db;
    }

    // ---------- Who and where ----------

    String session() {
        JSONObject o = new JSONObject();
        try {
            boolean on = Sync.linked();
            o.put("linked", on).put("uid", on ? Sync.acc.uid() : "phone").put("email", on ? Sync.acc.email() : "").put("name", on ? Sync.acc.who() : "Phone app")
                    .put("dealer", on ? Sync.acc.dealer() : "phone").put("dealerName", on ? Sync.acc.dealerName() : new Prefs(c).dealerName()).put("role", on ? Sync.acc.role() : "owner");
        } catch (JSONException ignored) {
        }
        return o.toString();
    }

    String dealer() {
        Prefs p = new Prefs(c);
        JSONObject d = Sync.linked() ? p.websiteDoc() : null;
        return (d == null ? p.dealerDoc() : d).toString();
    }

    /** Settings on a phone that isn't connected. A connected one changes them at the website (remote). */
    String saveDealer(String changes) {
        try {
            if (Sync.linked()) return problem("failed", "Settings are shared, so they are saved online.");
            Prefs p = new Prefs(c);
            JSONObject d = p.dealerDoc(), in = new JSONObject(changes);
            for (String k : SyncStore.keys(in)) put(d, k, in.get(k));
            p.saveDealerDoc(d);
            return "{}";
        } catch (JSONException e) {
            return problem("invalid-argument", e.getMessage());
        }
    }

    /** Sets a value; a name with dots reaches into groups. */
    static void put(JSONObject o, String name, Object value) throws JSONException {
        String[] parts = name.split("\\.");
        for (int i = 0; i < parts.length - 1; i++) {
            JSONObject next = o.optJSONObject(parts[i]);
            if (next == null) o.put(parts[i], next = new JSONObject());
            o = next;
        }
        o.put(parts[parts.length - 1], value);
    }

    // ---------- Reading ----------

    private static boolean known(String table) {
        return Arrays.asList(Db.TABLES).contains(table);
    }

    /** All records of one kind, deleted ones too, as [[id, record], ...]. */
    String rows(String table) {
        if (!known(table) || (Db.managersOnly(table) && !Sync.manager())) return "[]";
        SQLiteDatabase db = helper.getWritableDatabase();
        Map<String, Map<Long, String>> names = new HashMap<>();
        for (String[] ref : SyncStore.refs(table)) if (!names.containsKey(ref[1])) names.put(ref[1], names(db, ref[1]));
        Map<Long, String> mine = names(db, table);
        JSONArray out = new JSONArray();
        Cursor q = db.rawQuery("SELECT " + android.text.TextUtils.join(",", helper.plainCols(table)) + " FROM " + table + " ORDER BY id", null);
        try {
            while (q.moveToNext()) {
                JSONObject o = Db.json(str(q, "more"));
                for (String k : SyncStore.texts(table)) o.put(k, str(q, k));
                for (String k : SyncStore.wholes(table)) o.put(k, q.getLong(q.getColumnIndexOrThrow(k)));
                for (String k : SyncStore.monies(table)) o.put(k, q.getDouble(q.getColumnIndexOrThrow(k)));
                for (String[] ref : SyncStore.refs(table)) {
                    String to = names.get(ref[1]).get(q.getLong(q.getColumnIndexOrThrow(ref[0])));
                    o.put(ref[0], to == null ? "" : to);
                }
                if ("vehicles".equals(table)) {
                    JSONArray photos = new JSONArray();
                    for (String n : Photos.list(str(q, "photos"))) photos.put(new JSONObject().put("id", n).put("thumb", "/photo/" + n));
                    o.put("photos", photos);
                }
                o.put("deleted", q.getLong(q.getColumnIndexOrThrow("deleted"))).put("updated", q.getLong(q.getColumnIndexOrThrow("updated")));
                out.put(new JSONArray().put(mine.get(q.getLong(q.getColumnIndexOrThrow("id")))).put(o));
            }
        } catch (JSONException e) {
            throw new RuntimeException(e);
        } finally {
            q.close();
        }
        return out.toString();
    }

    /** This phone's number → the name pages use. Connected phones give a new record its website id right away, so it never changes. */
    private static Map<Long, String> names(SQLiteDatabase db, String table) {
        Map<Long, String> out = new HashMap<>();
        Cursor q = db.rawQuery("SELECT id, IFNULL(cloud_id,'') FROM " + table, null);
        try {
            while (q.moveToNext()) out.put(q.getLong(0), q.getString(1));
        } finally {
            q.close();
        }
        for (Map.Entry<Long, String> e : out.entrySet()) if (e.getValue().isEmpty()) {
            String given = SyncStore.giveId(db, table, e.getKey());
            e.setValue(given.isEmpty() ? "p" + e.getKey() : given);
        }
        return out;
    }

    /** The name a page uses for one of this phone's records. */
    String name(String table, long id) {
        SQLiteDatabase db = helper.getWritableDatabase();
        String s = SyncStore.giveId(db, table, id);
        if (s.isEmpty()) s = Db.text(db, "SELECT cloud_id FROM " + table + " WHERE id=?", String.valueOf(id));
        return s.isEmpty() ? "p" + id : s;
    }

    /** This phone's number for a page's name, or 0. */
    long find(String table, String name) {
        SQLiteDatabase db = helper.getReadableDatabase();
        String s = Fmt.empty(name) ? "" : name.matches("p\\d{1,12}") ? Db.text(db, "SELECT id FROM " + table + " WHERE id=?", name.substring(1))
                : Db.text(db, "SELECT id FROM " + table + " WHERE cloud_id=?", name);
        return s.isEmpty() ? 0 : Long.parseLong(s);
    }

    // ---------- Saving ----------

    /** mode: set (a whole record), merge, update (also reaches into groups) or delete. Answers {id} or {code, message}. */
    String save(String table, String name, String mode, String json) {
        if (!known(table)) return problem("invalid-argument", "unknown record");
        if (Db.managersOnly(table) && !Sync.manager()) return problem("permission-denied", "managers only");
        SQLiteDatabase db = helper.getWritableDatabase();
        long id = find(table, name);
        db.beginTransaction();
        try {
            JSONObject in = new JSONObject(json), now = new JSONObject();
            if (id > 0 && !"set".equals(mode)) now = record(table, id);
            else if (id == 0 && ("update".equals(mode) || "delete".equals(mode))) return problem("not-found", "that record is gone");
            for (String k : SyncStore.keys(in)) if (!OURS.contains(k)) put(now, k, in.get(k));
            if ("delete".equals(mode)) now.put("deleted", System.currentTimeMillis());
            ContentValues v = SyncStore.columns(db, table, now, null);
            for (String[] ref : SyncStore.refs(table)) v.put(ref[0], find(ref[1], SyncStore.text(now.opt(ref[0]))));
            v.put("updated", System.currentTimeMillis());
            v.putNull("problem");
            if (id > 0) {
                db.update(table, v, "id=?", new String[]{String.valueOf(id)});
            } else {
                if ("taxperiods".equals(table)) {
                    v.put("period", name);
                    v.put("cloud_id", name);
                }
                id = db.insertOrThrow(table, null, v);
            }
            SyncStore.mark(db, table, id);
            db.setTransactionSuccessful();
        } catch (JSONException e) {
            return problem("invalid-argument", e.getMessage());
        } finally {
            db.endTransaction();
        }
        Sync.kick();
        try {
            return new JSONObject().put("id", name(table, id)).toString();
        } catch (JSONException e) {
            return "{}";
        }
    }

    private JSONObject record(String table, long id) throws JSONException {
        String name = name(table, id);
        JSONArray all = new JSONArray(rows(table));
        for (int i = 0; i < all.length(); i++) if (name.equals(all.getJSONArray(i).getString(0))) return all.getJSONArray(i).getJSONObject(1);
        throw new JSONException("that record is gone");
    }

    // ---------- Online ----------

    /** Runs one online step and answers {data} or {code, message}. Never on the screen's thread. */
    String remote(String json) {
        try {
            JSONObject a = new JSONObject(json), out = new JSONObject();
            if (!Sync.linked()) return problem("failed", "this part needs your Dealer Desk website. Connect it in Settings");
            String op = a.getString("op"), path = a.optString("path");
            if ("dealer".equals(op)) {
                Sync.saveDealer(c, a.getJSONObject("data"));
                return out.toString();
            }
            if ("publish".equals(op)) {
                publish();
                return out.toString();
            }
            if (!path.matches(REACH) || path.contains("..")) return problem("permission-denied", "not allowed");
            if ("get".equals(op)) {
                Cloud.Doc d = Sync.cloud.get(path);
                return out.put("data", d == null ? JSONObject.NULL : d.data).toString();
            }
            if ("list".equals(op)) {
                List<Cloud.Doc> l = Sync.cloud.find(path, a.optString("field"), a.optString("value"), a.optString("order"), a.optBoolean("desc"), a.optInt("limit"));
                JSONArray rows = new JSONArray();
                for (Cloud.Doc d : l) rows.put(new JSONArray().put(d.id).put(d.data));
                return out.put("data", rows).toString();
            }
            if ("write".equals(op)) {
                String mode = a.getString("mode");
                Sync.cloud.commit("delete".equals(mode) ? Cloud.Write.delete(path) : "create".equals(mode) ? Cloud.Write.create(path, a.getJSONObject("data"), false)
                        : Cloud.Write.put(path, a.getJSONObject("data"), mode));
                return out.toString();
            }
            return problem("invalid-argument", "unknown step");
        } catch (Cloud.Err e) {
            String[] codes = {"", "unavailable", "unauthenticated", "permission-denied", "not-found", "already-exists", "aborted", "resource-exhausted", "invalid-argument"};
            return problem(e.kind > 0 && e.kind < codes.length ? codes[e.kind] : "failed", e.getMessage());
        } catch (Exception e) {
            return problem("failed", String.valueOf(e.getMessage()));
        }
    }

    /** Puts every car on the dealership's public site as it is now, and takes off the ones that shouldn't be there. */
    private void publish() throws Exception {
        String slug = Sync.acc.slug();
        if (slug.isEmpty()) return;
        SQLiteDatabase db = helper.getWritableDatabase();
        SiteCar cars = new SiteCar(Sync.cloud, Sync.acc, new Photos.Files(c), db);
        Set<String> here = new HashSet<>();
        for (Map.Entry<Long, String> e : names(db, "vehicles").entrySet()) {
            here.add(e.getValue());
            cars.update(e.getKey());
        }
        for (Cloud.Doc d : Sync.cloud.find("sites/" + slug + "/cars", "", "", "", false, 0)) if (!here.contains(d.id)) Sync.cloud.commit(Cloud.Write.delete(d.path));
    }

    static String problem(String code, String message) {
        try {
            return new JSONObject().put("code", code).put("message", Fmt.nz(message)).toString();
        } catch (JSONException e) {
            return "{\"code\":\"failed\"}";
        }
    }

    private static String str(Cursor c, String col) {
        String v = c.getString(c.getColumnIndexOrThrow(col));
        return v == null ? "" : v;
    }
}
