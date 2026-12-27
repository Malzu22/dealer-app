package com.alzu.dealer;

import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Keeps the dealership's public website in step with a car changed on the phone, the way publishCar() does on the website. */
final class SiteCar {
    private static final String[] PUBLIC = {"stock", "vin", "year", "make", "model", "trim", "body", "engine", "color", "miles", "price", "status", "warranty"};

    private final Cloud cloud;
    private final Account acc;
    private final SyncEngine.PhotoFiles files;
    private final SQLiteDatabase db;

    SiteCar(Cloud cloud, Account acc, SyncEngine.PhotoFiles files, SQLiteDatabase db) {
        this.cloud = cloud;
        this.acc = acc;
        this.files = files;
        this.db = db;
    }

    void update(long rowId) throws Cloud.Err, JSONException {
        String slug = acc.slug();
        if (slug.isEmpty()) return;
        SyncStore.Row r = SyncStore.row(db, "vehicles", "id=?", String.valueOf(rowId));
        if (r == null || r.cloudId.isEmpty()) return;
        String path = "sites/" + slug + "/cars/" + r.cloudId;
        Cloud.Doc old = cloud.get(path);
        JSONArray had = old == null ? new JSONArray() : old.data.optJSONArray("photos") == null ? new JSONArray() : old.data.optJSONArray("photos");
        if (r.deleted > 0 || "sold".equals(r.now.optString("status")) || SyncStore.number(r.now.opt("price")) <= 0) {
            if (old == null) return;
            cloud.commit(Cloud.Write.delete(path));
            for (int i = 0; i < had.length(); i++) drop(slug, had.optString(i));
            return;
        }
        JSONArray names = r.now.optJSONArray("photos"), ids = new JSONArray();
        JSONObject pub = new JSONObject();
        for (String k : PUBLIC) pub.put(k, SyncStore.blank(r.now.opt(k)) ? (k.equals("year") || k.equals("miles") || k.equals("price") ? (Object) 0 : "") : r.now.get(k));
        pub.put("description", r.now.optString("public_description"));
        String had1 = had.toString(), cover = "", coverOf = "";
        for (int i = 0; names != null && i < names.length() && i < 20; i++) {
            String name = names.optString(i), id = Db.text(db, "SELECT cloud_id FROM photo_map WHERE name=?", name);
            if (id.isEmpty()) continue; // sent with the next save
            boolean link = !id.matches("[A-Za-z0-9_-]+");
            if (!link && !had1.contains("\"" + id + "\"")) {
                String full = files.has(name) ? files.full(name) : null;
                if (full == null) {
                    Cloud.Doc d = cloud.get("dealers/" + acc.dealer() + "/photos/" + id);
                    full = d == null ? null : d.data.optString("data");
                }
                if (Fmt.empty(full)) continue;
                try {
                    cloud.commit(Cloud.Write.create("sites/" + slug + "/photos/" + id, new JSONObject().put("carId", r.cloudId).put("data", full), false));
                } catch (Cloud.Err e) {
                    if (e.kind != Cloud.Err.EXISTS) throw e;
                }
            }
            if (ids.length() == 0) {
                coverOf = id;
                JSONObject line = Db.json(Db.text(db, "SELECT entry FROM photo_map WHERE name=?", name));
                cover = link ? id : old != null && id.equals(old.data.optString("coverOf")) && !old.data.optString("cover").isEmpty() ? old.data.optString("cover") : files.cover(name, line.optString("thumb"));
            }
            ids.put(id);
        }
        pub.put("photos", ids).put("cover", cover).put("coverOf", coverOf).put("updated", System.currentTimeMillis());
        cloud.commit(old == null ? Cloud.Write.create(path, pub, false) : Cloud.Write.change(path, pub, null, false));
        String now = ids.toString();
        for (int i = 0; i < had.length(); i++) if (!now.contains("\"" + had.optString(i) + "\"")) drop(slug, had.optString(i));
    }

    private void drop(String slug, String id) throws Cloud.Err {
        if (id.matches("[A-Za-z0-9_-]+")) cloud.commit(Cloud.Write.delete("sites/" + slug + "/photos/" + id));
    }
}
