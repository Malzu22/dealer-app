package com.alzu.dealer;

import android.content.ContentValues;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import android.content.Context;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import java.util.List;

/** Full backup to one file the user saves where they choose, plus CSV spreadsheets. */
final class Backup {
    private Backup() {}

    static String toJson(Db db) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("app", "Dealer Desk");
        root.put("version", 1);
        root.put("saved", Fmt.today());
        if (!Fmt.empty(device)) root.put("device", device);
        root.put("vehicles", rows(db.allVehicles().size(), new Rows() {
            public void fill(JSONArray a) throws JSONException {
                for (Db.Vehicle v : db.allVehicles()) a.put(obj(v, Db.values(v)));
            }
        }));
        root.put("customers", rows(0, new Rows() {
            public void fill(JSONArray a) throws JSONException {
                for (Db.Customer c : db.allCustomers()) a.put(obj(c, Db.values(c)));
            }
        }));
        root.put("deals", rows(0, new Rows() {
            public void fill(JSONArray a) throws JSONException {
                for (Db.Deal d : db.allDeals()) a.put(obj(d, Db.values(d)));
            }
        }));
        JSONArray notes = new JSONArray();
        for (Db.Note n : db.notes(0)) {
            ContentValues cv = new ContentValues();
            cv.put("customer_id", n.customerId);
            cv.put("date", n.date);
            cv.put("text", n.text);
            notes.put(obj(n, cv));
        }
        root.put("notes", notes);
        for (String t : new String[]{"payments", "expenses", "taxperiods"}) {
            JSONArray a = new JSONArray();
            for (ContentValues v : db.moneyRows(t)) {
                JSONObject o = Db.json(v.getAsString("more"));
                for (String k : v.keySet()) if (!"more".equals(k)) o.put(k, v.get(k));
                a.put(o);
            }
            root.put(t, a);
        }
        return root.toString(1);
    }

    /** Tells the website's import which phone a backup came from. Set by the app when it starts. */
    static String device = "";

    private interface Rows {
        void fill(JSONArray a) throws JSONException;
    }

    private static JSONArray rows(int unused, Rows r) throws JSONException {
        JSONArray a = new JSONArray();
        r.fill(a);
        return a;
    }

    /** Website fields the phone has no column for go in next to the others. Sharing details stay out. */
    private static JSONObject obj(Db.Rec r, ContentValues cv) throws JSONException {
        JSONObject o = new JSONObject();
        for (String k : SyncStore.keys(r.more)) o.put(k, r.more.get(k));
        o.put("id", r.id);
        o.put("updated", r.updated);
        for (String k : cv.keySet()) {
            Object v = cv.get(k);
            o.put(k, v == null ? JSONObject.NULL : v);
        }
        return o;
    }

    /** Writes a .zip backup: backup.json plus the car photos and the deals' own PDFs. */
    static void writeZip(Context c, Db db, OutputStream out) throws Exception {
        ZipOutputStream z = new ZipOutputStream(out);
        z.putNextEntry(new ZipEntry("backup.json"));
        z.write(toJson(db).getBytes("UTF-8"));
        z.closeEntry();
        byte[] buf = new byte[16384];
        java.util.Set<String> papers = new java.util.HashSet<>();
        for (Db.Vehicle v : db.allVehicles()) {
            for (String name : Photos.list(v.photos)) {
                if (!Photos.safeName(name)) continue;
                File f = Photos.file(c, name);
                if (!f.exists()) continue;
                z.putNextEntry(new ZipEntry("photos/" + name));
                InputStream in = new FileInputStream(f);
                try {
                    int n;
                    while ((n = in.read(buf)) > 0) z.write(buf, 0, n);
                } finally {
                    in.close();
                }
                z.closeEntry();
            }
        }
        for (Db.Deal d : db.allDeals()) {
            for (String id : Papers.used(d.more).keySet()) {
                File f = Papers.file(c, id);
                if (!f.exists() || !papers.add(id)) continue;
                z.putNextEntry(new ZipEntry("papers/" + id + ".pdf"));
                z.write(Papers.read(new FileInputStream(f), Papers.MAX_BYTES));
                z.closeEntry();
            }
        }
        z.finish();
        z.flush();
    }

    /** Restores a .zip backup (with photos) or an older .json backup. */
    static String restoreAny(Context c, Db db, byte[] data) throws Exception {
        if (data.length > 1 && data[0] == 'P' && data[1] == 'K') {
            String json = null;
            Map<String, byte[]> photos = new HashMap<>(), papers = new HashMap<>();
            long total = 0;
            ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(data));
            try {
                ZipEntry e;
                byte[] buf = new byte[16384];
                while ((e = z.getNextEntry()) != null) {
                    String n = e.getName();
                    if (e.isDirectory()) continue;
                    boolean isJson = "backup.json".equals(n);
                    String photo = n.startsWith("photos/") ? n.substring(7) : null;
                    String paper = n.startsWith("papers/") && n.endsWith(".pdf") ? n.substring(7, n.length() - 4) : null;
                    if (!isJson && (photo == null || !Photos.safeName(photo)) && !Papers.safeId(paper)) continue;
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    int r;
                    while ((r = z.read(buf)) > 0) {
                        bo.write(buf, 0, r);
                        total += r;
                        if (bo.size() > 40L * 1024 * 1024 || total > 1024L * 1024 * 1024) throw new Exception("The backup file is too large.");
                    }
                    if (isJson) json = bo.toString("UTF-8");
                    else if (paper != null) papers.put(paper, bo.toByteArray());
                    else photos.put(photo, bo.toByteArray());
                }
            } finally {
                z.close();
            }
            if (json == null) throw new Exception("This file isn't a Dealer Desk backup.");
            new JSONObject(json); // check it parses before touching anything
            String msg = restore(db, json);
            File dir = Photos.dir(c);
            File[] old = dir.listFiles();
            if (old != null) for (File f : old) f.delete();
            for (Map.Entry<String, byte[]> en : photos.entrySet()) {
                OutputStream o = new FileOutputStream(Photos.file(c, en.getKey()));
                try {
                    o.write(en.getValue());
                } finally {
                    o.close();
                }
            }
            Photos.clearCache();
            Papers.wipe(c);
            for (Map.Entry<String, byte[]> en : papers.entrySet()) Papers.write(Papers.file(c, en.getKey()), en.getValue());
            return msg + (photos.isEmpty() ? "" : " with " + photos.size() + " photos");
        }
        return restore(db, new String(data, "UTF-8"));
    }

    /** Throws, with the reason, when a file isn't a backup that can be read. Changes nothing. */
    static void check(byte[] data) throws Exception {
        String json = null;
        if (data.length > 1 && data[0] == 'P' && data[1] == 'K') {
            ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(data));
            try {
                ZipEntry e;
                byte[] buf = new byte[16384];
                while ((e = z.getNextEntry()) != null) {
                    if (!"backup.json".equals(e.getName())) continue;
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    int r;
                    while ((r = z.read(buf)) > 0) {
                        bo.write(buf, 0, r);
                        if (bo.size() > 40 * 1024 * 1024) throw new Exception("The backup file is too large.");
                    }
                    json = bo.toString("UTF-8");
                }
            } finally {
                z.close();
            }
        } else {
            json = new String(data, "UTF-8");
        }
        JSONObject root;
        try {
            root = new JSONObject(json == null ? "" : json);
        } catch (JSONException e) {
            throw new Exception("This file isn't a Dealer Desk backup.");
        }
        if (!root.has("vehicles") || !root.has("customers") || !root.has("deals")) throw new Exception("This file isn't a Dealer Desk backup.");
    }

    /** Replaces everything on the phone with the backup. Returns a short summary. */
    static String restore(Db db, String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        if (!root.has("vehicles") || !root.has("customers") || !root.has("deals")) {
            throw new JSONException("This file isn't a Dealer Desk backup.");
        }
        SQLiteDatabase w = db.getWritableDatabase();
        w.beginTransaction();
        try {
            db.wipe();
            int v = load(db, "vehicles", root.getJSONArray("vehicles"));
            int c = load(db, "customers", root.getJSONArray("customers"));
            int d = load(db, "deals", root.getJSONArray("deals"));
            for (String t : new String[]{"notes", "payments", "expenses", "taxperiods"}) if (root.has(t)) load(db, t, root.getJSONArray(t));
            w.execSQL("UPDATE taxperiods SET cloud_id=period");
            w.setTransactionSuccessful();
            return v + " cars, " + c + " customers and " + d + " deals restored";
        } finally {
            w.endTransaction();
        }
    }

    private static int load(Db db, String table, JSONArray a) throws JSONException {
        java.util.Set<String> cols = db.backupCols(table);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            ContentValues cv = new ContentValues();
            JSONObject more = new JSONObject();
            if ("vehicles".equals(table) && !(o.opt("photos") instanceof String)) o.remove("photos");
            Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                if ("id".equals(k)) continue;
                Object val = o.get(k);
                if (!cols.contains(k)) {
                    // A backup from a newer app or another phone: keep what this version has no place for.
                    if (!Db.syncCol(k)) more.put(k, val);
                    continue;
                }
                if (val == JSONObject.NULL) cv.putNull(k);
                else if (val instanceof Integer) cv.put(k, (Integer) val);
                else if (val instanceof Long) cv.put(k, (Long) val);
                else if (val instanceof Double) cv.put(k, (Double) val);
                else if (val instanceof Boolean) cv.put(k, (Boolean) val);
                else cv.put(k, String.valueOf(val));
            }
            cv.put("more", more.toString());
            db.insertWithId(table, o.getLong("id"), cv);
        }
        return a.length();
    }

    // ---------- CSV ----------

    static String csvVehicles(Db db, int attentionDays) {
        StringBuilder b = new StringBuilder();
        line(b, "Stock", "VIN", "Year", "Make", "Model", "Trim", "Body", "Engine", "Color", "Miles", "Cost", "Recon", "Price",
                "Date in stock", "Days in stock", "Status", "Title", "Needs attention", "Sold date", "Notes");
        for (Db.Vehicle v : db.allVehicles()) {
            line(b, v.stock, v.vin, v.year > 0 ? String.valueOf(v.year) : "", v.make, v.model, v.trim, v.body, v.engine, v.color,
                    String.valueOf(v.miles), Fmt.num(v.cost), Fmt.num(v.recon), Fmt.num(v.price), v.acquired,
                    String.valueOf(v.daysInStock()), Ui.label(Ui.VEHICLE_STATUS, Ui.VEHICLE_STATUS_L, v.status),
                    Ui.label(Ui.TITLE, Ui.TITLE_L, v.title), Db.attentionReason(v, attentionDays), v.soldDate, v.notes);
        }
        return b.toString();
    }

    static String csvCustomers(Db db) {
        StringBuilder b = new StringBuilder();
        line(b, "First", "Middle", "Last", "Phone", "Email", "Street", "City", "State", "ZIP", "Date of birth",
                "License #", "License state", "License expires", "Lead source", "Status", "Follow up on", "Follow-up note", "Notes");
        for (Db.Customer c : db.allCustomers()) {
            line(b, c.first, c.middle, c.last, c.phone, c.email, c.street, c.city, c.state, c.zip, c.dob, c.dlNumber, c.dlState,
                    c.dlExpiry, c.source, Ui.label(Ui.CUST_STATUS, Ui.CUST_STATUS_L, c.status), c.followUp, c.followUpNote, c.notes);
        }
        return b.toString();
    }

    static String csvDeals(Db db) {
        StringBuilder b = new StringBuilder();
        line(b, "Deal #", "Date", "Stage", "Type", "Lender", "Salesperson", "Customer", "Co-buyer", "Phone", "Stock", "Car", "VIN", "Sale price", "Doc fee",
                "Tax %", "Title and license", "Service contract", "GAP", "Other fees", "Inventory tax %", "Lender fee", "Trade", "Trade VIN", "Trade allowance", "Trade payoff",
                "Cash down", "Amount financed", "APR", "Payments", "Frequency", "Payment", "First due", "Total sale price", "Front gross", "Notes");
        List<Db.Deal> deals = db.allDeals();
        for (Db.Deal d : deals) {
            Db.Customer c = db.customer(d.customerId);
            Db.Vehicle v = db.vehicle(d.vehicleId);
            Db.Customer co = d.cobuyerId > 0 ? db.customer(d.cobuyerId) : null;
            double gross = v == null ? 0 : Finance.front(d.price, d.docFee, v);
            line(b, d.dealNo, d.date, Ui.label(Ui.STAGE, Ui.STAGE_L, d.stage), Ui.label(Ui.DEAL_TYPE, Ui.DEAL_TYPE_L, d.type), d.lender, d.get("salesperson"),
                    c == null ? "" : c.name(), co == null ? "" : co.name(), c == null ? "" : c.phone, v == null ? "" : v.stock, v == null ? "" : v.name(),
                    v == null ? "" : v.vin, Fmt.num(d.price), Fmt.num(d.docFee), Fmt.rate(d.taxRate), Fmt.num(Finance.govFees(d)),
                    Fmt.num(d.serviceContract), Fmt.num(d.gap), Fmt.num(d.otherFees), Fmt.rate(d.num("inv_tax_rate")), Fmt.num(d.num("lender_fee")), d.tradeDesc, d.get("trade_vin"), Fmt.num(d.tradeAllowance),
                    Fmt.num(d.tradePayoff), Fmt.num(d.cashDown), Fmt.num(d.amountFinanced), Fmt.rate(d.apr),
                    d.term > 0 ? String.valueOf(d.term) : "", d.financed() ? Finance.freqLabel(d.frequency) : "",
                    Fmt.num(d.payment), d.firstDue, Fmt.num(d.totalSalePrice), Fmt.num(gross), d.notes);
        }
        return b.toString();
    }

    private static void line(StringBuilder b, String... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) b.append(',');
            String s = cells[i] == null ? "" : cells[i];
            // Keep spreadsheet apps from treating a cell as a formula.
            if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 && !s.matches("-?\\d+(\\.\\d+)?")) s = "'" + s;
            if (s.contains(",") || s.contains("\"") || s.contains("\n")) s = "\"" + s.replace("\"", "\"\"") + "\"";
            b.append(s);
        }
        b.append("\r\n");
    }
}
