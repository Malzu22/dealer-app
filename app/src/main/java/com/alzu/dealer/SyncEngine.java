package com.alzu.dealer;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keeps the phone and the dealership's website in step: sends what changed here, brings in what changed there.
 * Blocks, so it runs on the sync thread. Safe to stop at any point; the next run carries on.
 */
final class SyncEngine {
    /** The phone's photo files, separate so tests don't need real pictures. */
    interface PhotoFiles {
        boolean has(String name);

        /** The picture shrunk to fit one website record, as a data URL. Null when the file can't be read. */
        String full(String name);

        String thumb(String name);

        /** A middle-size copy for the public website's list, or the small one given when the file isn't here. */
        String cover(String name, String small);

        void store(String name, String dataUrl) throws Exception;

        /** A deal's own PDF, or null when it isn't on this phone. */
        default byte[] paper(String id) {
            return null;
        }

        default void storePaper(String id, byte[] pdf) throws Exception {
        }
    }

    private static final long WEEK = 7 * 86400000L, SETTINGS_EVERY = 10 * 60000L;

    private final SQLiteDatabase db;
    private final Cloud cloud;
    private final Account acc;
    private final PhotoFiles files;
    /** Told about dealership settings that came down. */
    interface SettingsSaver {
        void save(JSONObject dealer);
    }

    private final SettingsSaver settings;
    int page = 300, carPage = 20;
    /** The next run also looks for payments, expenses and tax periods. */
    volatile boolean money;

    SyncEngine(SQLiteDatabase db, Cloud cloud, Account acc, PhotoFiles files, SettingsSaver settings) {
        this.db = db;
        this.cloud = cloud;
        this.acc = acc;
        this.files = files;
        this.settings = settings;
    }

    private String root() {
        return "dealers/" + acc.dealer();
    }

    /** Brings everything in and sends everything out. all reads the whole dealership again. */
    void run(boolean all) throws Cloud.Err {
        try {
            boolean due = all || System.currentTimeMillis() - acc.checked() > SETTINGS_EVERY;
            if (due) settings();
            // Money is looked at when its pages are open and every ten minutes, to go easy on the free daily limit.
            boolean cash = due || money;
            money = false;
            for (String t : Db.TABLES) if (mine(t) && (cash || !Db.money(t))) pull(t, all);
            SyncStore.joinUp(db);
        } catch (Cloud.Err e) {
            throw explained(e);
        }
        push();
        acc.setLastOk();
    }

    /** Only sends. Used right after a save, so saving doesn't cost the website a full look around. */
    void push() throws Cloud.Err {
        for (String t : Db.TABLES) {
            if (mine(t)) for (long id : ids("SELECT id FROM " + t + " WHERE " + SyncStore.TO_SEND + " ORDER BY id")) push(t, id);
        }
    }

    private boolean mine(String table) {
        return acc.manager() || !Db.managersOnly(table);
    }

    // ---------- The dealership itself ----------

    void settings() throws Cloud.Err {
        Cloud.Doc d = cloud.get(root());
        Cloud.Doc m = cloud.get(root() + "/members/" + cloud.uid);
        if (d == null || m == null) throw new Cloud.Err(Cloud.Err.DENIED, "gone");
        acc.setRemoved(false);
        acc.member(m.data.optString("role"), !m.data.optString("name").isEmpty() ? m.data.optString("name") : cloud.name);
        acc.dealerDoc(d.data);
        settings.save(d.data);
        // Someone who is no longer a manager doesn't keep the expenses on their phone. Ones never sent stay until they can be.
        if (!acc.manager()) for (String t : Db.TABLES) if (Db.managersOnly(t)) {
            db.execSQL("DELETE FROM " + t + " WHERE base IS NOT NULL");
            acc.caughtUp(t, "", false);
        }
    }

    /** Was this person taken off the dealership, or was it only this one step that isn't allowed? */
    private boolean stillMember() throws Cloud.Err {
        for (Cloud.Doc m : cloud.memberships()) if (m.path.startsWith(root() + "/")) return true;
        return false;
    }

    private Cloud.Err explained(Cloud.Err e) throws Cloud.Err {
        if (e.kind != Cloud.Err.DENIED || stillMember()) return e;
        acc.setRemoved(true);
        return new Cloud.Err(Cloud.Err.DENIED, "You no longer have access to " + (acc.dealerName().isEmpty() ? "this dealership" : acc.dealerName())
                + ". Ask the owner to add you again. Nothing on this phone was erased.");
    }

    // ---------- Bringing in ----------

    private void pull(String table, boolean all) throws Cloud.Err {
        String col = root() + "/" + table;
        String since = acc.cursor(table);
        int size = "vehicles".equals(table) ? carPage : page;
        String[] at = {""};
        if (all || since.isEmpty() || System.currentTimeMillis() - acc.full(table) > WEEK) {
            // Asks for nothing, only to learn the server's time before reading.
            cloud.changedSince(root(), table, "2100-01-01T00:00:00Z", null, 1, at);
            Set<String> seen = new HashSet<>();
            String[] next = {""};
            do {
                List<Cloud.Doc> docs = cloud.page(col, size, next);
                for (Cloud.Doc d : docs) seen.add(d.id);
                take(table, docs);
            } while (!next[0].isEmpty());
            hideMissing(table, seen);
            acc.caughtUp(table, Cloud.shift(at[0], -120), true);
            return;
        }
        Cloud.Doc last = null;
        while (true) {
            String[] now = {""};
            List<Cloud.Doc> docs = cloud.changedSince(root(), table, since, last, size, now);
            if (at[0].isEmpty()) at[0] = now[0];
            take(table, docs);
            if (docs.size() < size) break;
            last = docs.get(docs.size() - 1);
        }
        if (!at[0].isEmpty()) acc.caughtUp(table, Cloud.shift(at[0], -120), false);
    }

    private void take(String table, List<Cloud.Doc> docs) throws Cloud.Err {
        if (docs.isEmpty()) return;
        db.beginTransaction();
        try {
            for (Cloud.Doc d : docs) take(table, d);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** One record in. Skips one this phone already has in exactly this version. */
    private void take(String table, Cloud.Doc d) throws Cloud.Err {
        if (d.updateTime.equals(Db.text(db, "SELECT cloud_time FROM " + table + " WHERE cloud_id=?", d.id))) return;
        try {
            SyncStore.Merged m = SyncStore.take(db, table, d);
            changed = true;
            if (m != null && !m.clashes.isEmpty()) {
                String by = d.data.optString("updated_by");
                SyncStore.log(db, "You and " + (by.isEmpty() ? "someone else" : by) + " both changed " + title(table, d.id) + " ("
                        + android.text.TextUtils.join(", ", plainWords(m.clashes)) + "). The newer change was kept.");
            }
        } catch (JSONException e) {
            throw new Cloud.Err(Cloud.Err.BAD, "The website sent something this app can't read.");
        }
    }

    /** True once something came in, so open screens can refresh. */
    boolean changed;

    /** Records a manager erased for good on the website disappear here too. */
    private void hideMissing(String table, Set<String> seen) {
        List<String[]> gone = new ArrayList<>();
        Cursor c = db.rawQuery("SELECT id, cloud_id, dirty FROM " + table + " WHERE base IS NOT NULL AND IFNULL(deleted,0)=0", null);
        try {
            while (c.moveToNext()) if (!seen.contains(c.getString(1))) gone.add(new String[]{c.getString(0), c.getString(1), c.getString(2)});
        } finally {
            c.close();
        }
        for (String[] g : gone) hide(table, Long.parseLong(g[0]), g[1], "1".equals(g[2]));
    }

    private void hide(String table, long id, String cloudId, boolean unsent) {
        if (unsent) SyncStore.log(db, "The website deleted " + title(table, cloudId) + " for good, so your last change to it wasn't sent.");
        db.execSQL("UPDATE " + table + " SET deleted=?, dirty=0, problem=NULL WHERE id=?", new Object[]{System.currentTimeMillis(), id});
        changed = true;
    }

    private String title(String table, String cloudId) {
        if ("deals".equals(table)) return "deal #" + Db.text(db, "SELECT deal_no FROM deals WHERE cloud_id=?", cloudId);
        if ("customers".equals(table)) return Db.text(db, "SELECT TRIM(IFNULL(first,'')||' '||IFNULL(last,'')) FROM customers WHERE cloud_id=?", cloudId);
        if ("vehicles".equals(table)) return Db.text(db, "SELECT TRIM(IFNULL(year,'')||' '||IFNULL(make,'')||' '||IFNULL(model,'')) FROM vehicles WHERE cloud_id=?", cloudId);
        return "payments".equals(table) ? "a payment" : "expenses".equals(table) ? "an expense" : "taxperiods".equals(table) ? "tax period " + cloudId : "a note";
    }

    static List<String> plainWords(List<String> fields) {
        List<String> out = new ArrayList<>();
        for (String f : fields) out.add(f.replace('_', ' '));
        return out;
    }

    // ---------- Sending ----------

    private void push(String table, long id) throws Cloud.Err {
        String[] a = {String.valueOf(id)};
        for (int attempt = 0; attempt < 5; attempt++) {
            SyncStore.Row r = SyncStore.row(db, table, "id=?", a);
            if (r == null || !r.dirty) return;
            JSONObject changes = SyncStore.changes(db, r);
            boolean isNew = r.base == null;
            if (!isNew && changes.length() == 0) {
                SyncStore.mark(db, table, id);
                return;
            }
            r.cloudId = SyncStore.giveId(db, table, id);
            String path = root() + "/" + table + "/" + r.cloudId;
            try {
                JSONObject send = new JSONObject();
                JSONArray entries = null;
                for (String k : SyncStore.keys(changes)) if (!"photos".equals(k)) send.put(k, changes.get(k));
                if (isNew) send.remove("deleted");
                if (changes.has("photos")) {
                    entries = upload(id, r, changes.getJSONArray("photos"));
                    send.put("photos", entries);
                }
                Map<String, Integer> had = "deals".equals(table) && r.base != null ? Papers.used(r.base) : new java.util.HashMap<String, Integer>();
                if ("deals".equals(table)) sendPapers(r);
                JSONObject sent = new JSONObject(send.toString());
                send.put("updated", r.updated > 0 ? r.updated : System.currentTimeMillis());
                send.put("updated_by", acc.who());
                if (send.has("deleted")) send.put("deleted_by", send.optLong("deleted") > 0 ? acc.who() : "");
                String time = cloud.commit(isNew ? Cloud.Write.create(path, send, true) : Cloud.Write.change(path, send, r.cloudTime, true));
                List<String> dropped = accepted(table, id, r, sent, entries, time);
                Map<String, Integer> has = Papers.used(r.now);
                for (String p : had.keySet()) if (!has.containsKey(p)) for (int i = 0; i < had.get(p); i++) dropped.add(p + "_" + i);
                afterwards(table, id, r, isNew, sent, dropped);
                return;
            } catch (JSONException e) {
                throw new Cloud.Err(Cloud.Err.BAD, String.valueOf(e.getMessage()));
            } catch (Cloud.Err e) {
                if (e.kind == Cloud.Err.CHANGED || e.kind == Cloud.Err.EXISTS || e.kind == Cloud.Err.NOT_FOUND) {
                    // Someone else got there first: combine with theirs and try again.
                    Cloud.Doc d = cloud.get(path);
                    if (d == null) {
                        if (!isNew) {
                            hide(table, id, r.cloudId, true);
                            return;
                        }
                        continue;
                    }
                    db.beginTransaction();
                    try {
                        take(table, d);
                        db.setTransactionSuccessful();
                    } finally {
                        db.endTransaction();
                    }
                    continue;
                }
                if (e.kind == Cloud.Err.DENIED || e.kind == Cloud.Err.BAD) {
                    Cloud.Err why = explained(e);
                    if (acc.removed()) throw why;
                    // One record that can't go shouldn't hold up the rest.
                    String text = e.kind == Cloud.Err.DENIED ? denied(table, r, changes) : e.getMessage();
                    db.execSQL("UPDATE " + table + " SET problem=? WHERE id=?", new Object[]{text, id});
                    return;
                }
                throw e;
            }
        }
        // Busy record: the next run tries again.
    }

    private String denied(String table, SyncStore.Row r, JSONObject changes) {
        if (!acc.manager()) {
            if (changes.has("deleted")) return "Only a manager can delete this.";
            if ("deals".equals(table) && r.base != null && "sold".equals(r.base.optString("stage"))) return "Only a manager can change a sold deal.";
            if ("vehicles".equals(table) && (changes.has("cost") || changes.has("recon") || changes.has("pack") || changes.has("write_down"))) return "Only a manager can change what a car cost.";
        }
        return "The website didn't allow this change. Ask the owner or a manager.";
    }

    /** Writes down what the website now has. Anything typed meanwhile stays marked as still to send. */
    private List<String> accepted(String table, long id, SyncStore.Row r, JSONObject sent, JSONArray entries, String time) throws JSONException {
        List<String> dropped = new ArrayList<>();
        JSONObject base = r.base == null ? new JSONObject() : r.base;
        if (entries != null) {
            dropped.addAll(SyncStore.ids(base.optJSONArray("photos")));
            dropped.removeAll(SyncStore.ids(entries));
        }
        for (String k : SyncStore.keys(sent)) base.put(k, "photos".equals(k) ? SyncStore.slim(entries) : sent.get(k));
        db.beginTransaction();
        try {
            db.execSQL("UPDATE " + table + " SET base=?, cloud_time=?, problem=NULL WHERE id=?", new Object[]{base.toString(), time, id});
            SyncStore.mark(db, table, id);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return dropped;
    }

    /** Sends photos the website doesn't have yet. Returns the car's photo lines (id and small picture). */
    private JSONArray upload(long carRow, SyncStore.Row r, JSONArray names) throws Cloud.Err, JSONException {
        JSONArray out = new JSONArray();
        List<String> lost = new ArrayList<>();
        for (int i = 0; i < names.length(); i++) {
            String name = names.optString(i);
            String id = Db.text(db, "SELECT cloud_id FROM photo_map WHERE name=?", name);
            boolean sent = "1".equals(Db.text(db, "SELECT sent FROM photo_map WHERE name=?", name));
            if (!sent) {
                String full = files.has(name) ? files.full(name) : null;
                if (full == null) {
                    lost.add(name);
                    continue;
                }
                if (id.isEmpty()) id = Cloud.newId();
                JSONObject line = new JSONObject().put("id", id).put("thumb", Fmt.nz(files.thumb(name)));
                // Noted before sending: if the answer gets lost, the same id is used again instead of a second copy.
                db.execSQL("INSERT OR REPLACE INTO photo_map (name, cloud_id, entry, sent) VALUES (?,?,?,0)", new Object[]{name, id, line.toString()});
                JSONObject doc = new JSONObject().put("carId", r.cloudId).put("data", full).put("at", System.currentTimeMillis()).put("by", acc.who());
                try {
                    cloud.commit(Cloud.Write.create(root() + "/photos/" + id, doc, false));
                } catch (Cloud.Err e) {
                    if (e.kind != Cloud.Err.EXISTS) throw e;
                }
                db.execSQL("UPDATE photo_map SET sent=1 WHERE name=?", new Object[]{name});
            }
            String line = Db.text(db, "SELECT entry FROM photo_map WHERE name=?", name);
            out.put(line.isEmpty() ? new JSONObject().put("url", id) : new JSONObject(line));
        }
        if (!lost.isEmpty()) {
            // The picture file is gone from the phone, so there's nothing to send.
            List<String> keep = Photos.list(Db.text(db, "SELECT photos FROM vehicles WHERE id=?", String.valueOf(carRow)));
            keep.removeAll(lost);
            db.execSQL("UPDATE vehicles SET photos=? WHERE id=?", new Object[]{Photos.join(keep), carRow});
        }
        return out;
    }

    /** Things that follow a save. If one fails the save still stands. */
    private void afterwards(String table, long id, SyncStore.Row r, boolean isNew, JSONObject sent, List<String> dropped) throws Cloud.Err {
        try {
            for (String p : dropped) if (p.matches("[A-Za-z0-9_-]+")) cloud.commit(Cloud.Write.delete(root() + "/photos/" + p));
            if (!"notes".equals(table) && !"taxperiods".equals(table)) {
                String thing = table.substring(0, table.length() - 1);
                sent.remove("photos");
                for (String k : SyncStore.keys(sent)) if (SyncStore.blank(sent.opt(k)) && isNew) sent.remove(k);
                String did = sent.has("deleted") ? (sent.optLong("deleted") > 0 ? "deleted " : "restored ") : isNew ? "added " : "changed ";
                String detail = sent.toString();
                cloud.commit(Cloud.Write.create(root() + "/activity/" + Cloud.newId(), new JSONObject().put("at", System.currentTimeMillis())
                        .put("who", acc.who()).put("uid", cloud.uid).put("kind", "person").put("tool", did + thing + " (phone app)")
                        .put("detail", detail.length() > 300 ? detail.substring(0, 300) : detail), false));
            }
            if ("vehicles".equals(table)) new SiteCar(cloud, acc, files, db).update(id);
        } catch (JSONException ignored) {
        } catch (Cloud.Err e) {
            if (e.kind == Cloud.Err.OFFLINE || e.kind == Cloud.Err.BUSY) throw e;
        }
    }

    // ---------- A deal's own PDFs ----------

    private static final String PDF = "data:application/pdf;base64,";

    /** Sends the PDFs this deal points to that the website doesn't have yet, before the deal itself. */
    private void sendPapers(SyncStore.Row r) throws Cloud.Err, JSONException {
        for (Map.Entry<String, Integer> p : Papers.used(r.now).entrySet()) {
            String id = p.getKey();
            if (Papers.sent(db, id)) continue;
            byte[] b = files.paper(id);
            if (b == null) continue; // it came from the website, or its file is gone
            for (int i = 0; i * Papers.PART < b.length; i++) {
                int at = i * Papers.PART;
                JSONObject doc = new JSONObject().put("carId", "deal:" + r.cloudId).put("paper", id).put("part", i)
                        .put("data", PDF + android.util.Base64.encodeToString(b, at, Math.min(Papers.PART, b.length - at), android.util.Base64.NO_WRAP)).put("at", System.currentTimeMillis()).put("by", acc.who());
                try {
                    cloud.commit(Cloud.Write.create(root() + "/photos/" + id + "_" + i, doc, false));
                } catch (Cloud.Err e) {
                    if (e.kind != Cloud.Err.EXISTS) throw e;
                }
            }
            Papers.sent(db, id, true);
        }
    }

    /** Downloads a PDF that was added on the website or another phone. */
    boolean fetchPaper(String id, int parts) throws Cloud.Err {
        if (!Papers.safeId(id)) return false;
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        try {
            for (int i = 0; i < parts; i++) {
                Cloud.Doc d = cloud.get(root() + "/photos/" + id + "_" + i);
                String s = d == null ? "" : d.data.optString("data");
                if (!s.startsWith(PDF)) return false;
                all.write(android.util.Base64.decode(s.substring(PDF.length()), android.util.Base64.DEFAULT));
                if (all.size() > Papers.MAX_BYTES) return false;
            }
            files.storePaper(id, all.toByteArray());
            Papers.sent(db, id, true);
            return true;
        } catch (Cloud.Err e) {
            throw e;
        } catch (Exception e) {
            return false;
        }
    }

    // ---------- Photos on demand ----------

    /** Downloads one full photo the phone only has a small copy of. */
    boolean fetchPhoto(String name) throws Cloud.Err {
        if (files.has(name)) return true;
        String id = Db.text(db, "SELECT cloud_id FROM photo_map WHERE name=?", name);
        if (!id.matches("[A-Za-z0-9_-]+")) return false;
        Cloud.Doc d = cloud.get(root() + "/photos/" + id);
        if (d == null) return false;
        try {
            files.store(name, d.data.optString("data"));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ---------- Changes the website refused ----------

    /** Takes the website's version of a record whose change can't be sent. */
    void useWebsite(String table, long id) throws Cloud.Err {
        String cid = Db.text(db, "SELECT cloud_id FROM " + table + " WHERE id=?", String.valueOf(id));
        Cloud.Doc d = cid.isEmpty() ? null : cloud.get(root() + "/" + table + "/" + cid);
        if (d == null) return;
        db.beginTransaction();
        try {
            SyncStore.replace(db, table, id, d);
            db.setTransactionSuccessful();
            changed = true;
        } catch (JSONException e) {
            throw new Cloud.Err(Cloud.Err.BAD, "The website sent something this app can't read.");
        } finally {
            db.endTransaction();
        }
    }

    private long[] ids(String sql) {
        Cursor c = db.rawQuery(sql, null);
        try {
            long[] out = new long[c.getCount()];
            for (int i = 0; c.moveToNext(); i++) out[i] = c.getLong(0);
            return out;
        } finally {
            c.close();
        }
    }
}
