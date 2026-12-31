package com.alzu.dealer;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The dealership's own PDFs on a deal: papers printed somewhere else (another dealer system, a lender) that belong in this
 * deal's pack. A file is kept exactly as it was added, in the app's own storage, and with the dealership's private records on
 * the website when the phone is connected. The same spots and the same shape as web/js/papers.js.
 */
final class Papers {
    private Papers() {}

    static final String[] SPOTS = {Docs.OWN_BOS, Docs.OWN_ODO, Docs.OWN_MVPA};
    static final int MAX_BYTES = 5 * 1024 * 1024, MAX_PAGES = 20;
    /** Bytes in one website record: as base64 text it stays under the 1 MB limit. */
    static final int PART = 690000;

    static boolean spot(String k) {
        for (String s : SPOTS) if (s.equals(k)) return true;
        return false;
    }

    /** What a spot is called in a sentence. */
    static String word(String k) {
        return Docs.OWN_BOS.equals(k) ? "bill of sale" : Docs.OWN_ODO.equals(k) ? "odometer disclosure" : "purchase agreement";
    }

    static String words(List<String> spots) {
        StringBuilder b = new StringBuilder();
        for (String s : spots) b.append(b.length() > 0 ? ", " : "").append(word(s));
        return b.toString();
    }

    /** The PDF in a spot (id, name, pages, size, parts), or null. */
    static JSONObject of(Db.Deal d, String k) {
        JSONObject all = d == null || !spot(k) ? null : d.more.optJSONObject("papers"), p = all == null ? null : all.optJSONObject(k);
        return p == null || !safeId(p.optString("id")) ? null : p;
    }

    /** The spots in this pack that still wait for their PDF. */
    static List<String> missing(List<String> items, Db.Deal d) {
        List<String> out = new ArrayList<>();
        for (String k : items) if (spot(k) && of(d, k) == null) out.add(k);
        return out;
    }

    /** Every PDF a deal's record points to, in its spots or in its jacket, with how many parts it has. */
    static Map<String, Integer> used(JSONObject deal) {
        Map<String, Integer> out = new LinkedHashMap<>();
        collect(deal, out);
        JSONObject j = deal == null ? null : deal.optJSONObject("jacket");
        if (j != null) for (String id : SyncStore.keys(j)) if (j.optJSONObject(id) != null) collect(j.optJSONObject(id).optJSONObject("deal"), out);
        return out;
    }

    private static void collect(JSONObject o, Map<String, Integer> out) {
        JSONObject all = o == null ? null : o.optJSONObject("papers");
        if (all == null) return;
        for (String k : SyncStore.keys(all)) {
            JSONObject p = all.optJSONObject(k);
            if (p != null && safeId(p.optString("id"))) out.put(p.optString("id"), Math.max(1, Math.min(20, p.optInt("parts", 1))));
        }
    }

    static boolean safeId(String id) {
        return id != null && id.matches("[A-Za-z0-9_-]{1,64}");
    }

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "papers");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static File file(Context c, String id) {
        return new File(dir(c), id + ".pdf");
    }

    static void wipe(Context c) {
        File[] all = dir(c).listFiles();
        if (all != null) for (File f : all) f.delete();
    }

    static byte[] read(InputStream in, int most) throws Exception {
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                o.write(buf, 0, n);
                if (o.size() > most) throw new Exception("it is over 5 MB. Save it as a smaller PDF");
            }
            return o.toByteArray();
        } finally {
            in.close();
        }
    }

    static void write(File f, byte[] b) throws Exception {
        File tmp = new File(f.getPath() + ".part");
        OutputStream out = new FileOutputStream(tmp);
        try {
            out.write(b);
        } finally {
            out.close();
        }
        if (!tmp.renameTo(f)) throw new Exception("the phone couldn't save it");
    }

    /** How many pages, or why it can't be used. */
    static int pages(Context c, byte[] b) throws Exception {
        String head = new String(b, 0, Math.min(1024, b.length), "ISO-8859-1");
        if (!head.contains("%PDF-")) throw new Exception("it isn't a PDF");
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(c.getApplicationContext());
        com.tom_roush.pdfbox.pdmodel.PDDocument doc;
        try {
            doc = com.tom_roush.pdfbox.pdmodel.PDDocument.load(b);
        } catch (com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException e) {
            throw new Exception("it has a password. Save it again without one");
        } catch (Exception e) {
            throw new Exception("it couldn't be opened as a PDF");
        }
        try {
            int n = doc.getNumberOfPages();
            if (n < 1) throw new Exception("it couldn't be opened as a PDF");
            if (n > MAX_PAGES) throw new Exception("it has " + n + " pages. The most is " + MAX_PAGES);
            return n;
        } finally {
            doc.close();
        }
    }

    static JSONObject add(Context c, Db db, Db.Deal d, List<String> spots, Uri uri, String name) throws Exception {
        InputStream in = c.getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("it couldn't be opened");
        return add(c, db, d, spots, read(in, MAX_BYTES), name);
    }

    /** Keeps the file and puts it in the spots given. */
    static JSONObject add(Context c, Db db, Db.Deal d, List<String> spots, byte[] b, String name) throws Exception {
        allowed(d);
        int pages = pages(c, b);
        String id = Cloud.newId();
        write(file(c, id), b);
        JSONObject line = new JSONObject().put("id", id).put("name", Fmt.empty(name) ? "paper.pdf" : name.length() > 120 ? name.substring(0, 120) : name).put("pages", pages).put("size", b.length)
                .put("parts", (b.length + PART - 1) / PART).put("at", System.currentTimeMillis()).put("by", Sync.who());
        put(c, db, d, spots, line);
        return line;
    }

    static void remove(Context c, Db db, Db.Deal d, List<String> spots) throws Exception {
        allowed(d);
        put(c, db, d, spots, null);
    }

    private static void allowed(Db.Deal d) throws Exception {
        if (!Sync.manager() && "sold".equals(d.stage)) throw new Exception("this deal is sold, so only a manager can change its papers");
    }

    private static void put(Context c, Db db, Db.Deal d, List<String> spots, JSONObject line) throws JSONException {
        Map<String, Integer> before = used(d.more);
        // A new object, so the save sees that it changed.
        JSONObject was = d.more.optJSONObject("papers"), now = was == null ? new JSONObject() : new JSONObject(was.toString());
        for (String k : spots) now.put(k, line == null ? JSONObject.NULL : line);
        d.set("papers", now);
        db.save(d);
        tidy(c, before, d);
    }

    /** Deletes files this deal no longer points to. One that a printed pack in the jacket used stays. */
    static void tidy(Context c, Map<String, Integer> before, Db.Deal d) {
        Map<String, Integer> now = used(d.more);
        for (String id : before.keySet()) if (!now.containsKey(id)) file(c, id).delete();
    }

    /** The PDFs these forms need that aren't on this phone yet. */
    static List<JSONObject> away(Context c, List<String> items, Db.Deal d) {
        List<JSONObject> out = new ArrayList<>();
        for (String k : items) {
            JSONObject p = of(d, k);
            if (p != null && !file(c, p.optString("id")).exists()) out.add(p);
        }
        return out;
    }

    /** A copy to look at, made fresh each time: the viewer only opens files in the app's documents folder. */
    static File copy(Context c, JSONObject p) throws Exception {
        File f = new File(Docs.dir(c), "own-" + p.optString("id") + ".pdf");
        write(f, read(new FileInputStream(file(c, p.optString("id"))), MAX_BYTES));
        return f;
    }

    // ---------- What the website has ----------

    private static String key(String id) {
        return "paper:" + id;
    }

    static boolean sent(SQLiteDatabase db, String id) {
        return "1".equals(Db.text(db, "SELECT sent FROM photo_map WHERE name=?", key(id)));
    }

    static void sent(SQLiteDatabase db, String id, boolean yes) {
        db.execSQL("INSERT OR REPLACE INTO photo_map (name, cloud_id, entry, sent) VALUES (?,?,'',?)", new Object[]{key(id), id, yes ? 1 : 0});
    }
}
