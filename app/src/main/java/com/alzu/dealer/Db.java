package com.alzu.dealer;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The phone's own database. Works by itself; when the phone is connected to a dealership on the Dealer Desk
 * website, SyncEngine keeps it in step. Each record then also has:
 *  cloud_id    the record's id on the website
 *  base        the website's copy as this phone last saw it, to tell what changed on which side
 *  cloud_time  the server's time stamp of that copy
 *  dirty       1 when this phone has changes to send
 *  deleted     when it was deleted (0 = not deleted); deleted records stay hidden so the delete can be sent
 *  more        website fields this app has no column for, kept as they are
 */
final class Db extends SQLiteOpenHelper {
    private static Db instance;

    static synchronized Db get(Context c) {
        if (instance == null) instance = new Db(c.getApplicationContext());
        return instance;
    }

    private Db(Context c) {
        this(c, "dealer.db");
    }

    /** Tests open a second phone's database under another name. */
    Db(Context c, String file) {
        super(c, file, null, 5);
    }

    // ---------- Records ----------

    /** What every record has in common. */
    static class Rec {
        long id, updated;
        /** Website fields without a column here (special_price, county, fee lines and so on). */
        JSONObject more = new JSONObject();
        /** The values as they were read, so saving a form only writes what was changed in it. */
        private ContentValues loaded;
        private String moreLoaded = "{}";

        String get(String key) {
            Object v = more.opt(key);
            return v == null || v == JSONObject.NULL ? "" : v instanceof Double ? Fmt.rate((Double) v) : String.valueOf(v);
        }

        double num(String key) {
            Object v = more.opt(key);
            return v instanceof Number ? ((Number) v).doubleValue() : Fmt.parse(v == null ? "" : String.valueOf(v));
        }

        void set(String key, Object value) {
            try {
                if (!more.has(key) && (value == null || "".equals(value) || (value instanceof Number && ((Number) value).doubleValue() == 0))) return;
                more.put(key, value == null ? "" : value);
            } catch (JSONException ignored) {
            }
        }
    }

    static final class Vehicle extends Rec {
        String stock = "", vin = "", make = "", model = "", trim = "", body = "", engine = "", color = "";
        int year, miles;
        double cost, recon, price;
        String acquired = "", status = "available", title = "in_hand", soldDate = "", notes = "";
        /** Photo file names, comma separated; the first is the main photo. */
        String photos = "";
        /** What the Buyers Guide says: as_is or implied. */
        String warranty = "as_is";
        /** Title brand: "" (clean), rebuilt, salvage or flood. */
        String brand = "";
        /** Who the dealer bought the car from, for the dealer purchase order and 43 TAC 215.144 records. */
        String sellerName = "", sellerAddress = "", sellerPhone = "";

        boolean rebuilt() {
            return "rebuilt".equals(brand);
        }

        boolean branded() {
            return !Fmt.empty(brand);
        }

        String mainPhoto() {
            return Photos.main(photos);
        }

        String name() {
            StringBuilder b = new StringBuilder();
            if (year > 0) b.append(year).append(' ');
            b.append(Fmt.nz(make)).append(' ').append(Fmt.nz(model));
            if (!Fmt.empty(trim)) b.append(' ').append(trim);
            String s = b.toString().trim().replaceAll("\\s+", " ");
            return s.isEmpty() ? (Fmt.empty(vin) ? "Car" : vin) : s;
        }

        int daysInStock() {
            String end = "sold".equals(status) && !Fmt.empty(soldDate) ? soldDate : Fmt.today();
            return Fmt.empty(acquired) ? 0 : Math.max(0, Fmt.daysBetween(acquired, end));
        }

        double totalCost() {
            return cost + recon;
        }
    }

    static final class Customer extends Rec {
        String first = "", middle = "", last = "", phone = "", email = "";
        String street = "", city = "", state = "", zip = "";
        String dob = "", dlNumber = "", dlState = "", dlExpiry = "";
        String source = "", status = "lead", followUp = "", followUpNote = "", notes = "";

        String name() {
            if (business() && !Fmt.empty(get("company"))) return get("company");
            String s = (Fmt.nz(first) + " " + Fmt.nz(last)).trim();
            return s.isEmpty() ? (Fmt.empty(get("company")) ? "(no name)" : get("company")) : s;
        }

        boolean business() {
            return "business".equals(get("ctype"));
        }
    }

    static final class Deal extends Rec {
        String dealNo = "";
        long customerId, vehicleId, cobuyerId;
        String type = "cash", stage = "pending", date = "", lender = "";
        double price, docFee, taxRate, titleFees, serviceContract, gap, otherFees;
        double tradeAllowance, tradePayoff, cashDown, apr, targetPayment;
        String tradeDesc = "";
        int term;
        String frequency = "monthly", firstDue = "";
        double amountFinanced, payment, totalSalePrice;
        String notes = "";

        boolean financed() {
            return "finance".equals(type) || "bhph".equals(type);
        }
    }

    static final class Note extends Rec {
        long customerId;
        String date = "", text = "";
    }

    // ---------- Schema ----------

    private static final String SYNC_COLS = ", more TEXT, cloud_id TEXT, base TEXT, cloud_time TEXT, dirty INTEGER DEFAULT 0, deleted INTEGER DEFAULT 0, problem TEXT";
    /** In the order they are sent: a record after the ones it points at. */
    static final String[] TABLES = {"customers", "vehicles", "deals", "notes", "payments", "expenses", "taxperiods"};
    private static final String[] FIRST = {"customers", "vehicles", "deals", "notes"}, MONEY = {"payments", "expenses", "taxperiods"};

    static boolean money(String table) {
        return java.util.Arrays.asList(MONEY).contains(table);
    }

    /** Wages, rent and closed tax periods: owners and managers only, here and on the website. */
    static boolean managersOnly(String table) {
        return "expenses".equals(table) || "taxperiods".equals(table);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE vehicles (id INTEGER PRIMARY KEY AUTOINCREMENT, stock TEXT, vin TEXT, year INTEGER, make TEXT, model TEXT, trim TEXT, body TEXT, engine TEXT, color TEXT, miles INTEGER, cost REAL, recon REAL, price REAL, acquired TEXT, status TEXT, title TEXT, sold_date TEXT, notes TEXT, updated INTEGER, photos TEXT, warranty TEXT, brand TEXT, seller_name TEXT, seller_address TEXT, seller_phone TEXT" + SYNC_COLS + ")");
        db.execSQL("CREATE TABLE customers (id INTEGER PRIMARY KEY AUTOINCREMENT, first TEXT, middle TEXT, last TEXT, phone TEXT, email TEXT, street TEXT, city TEXT, state TEXT, zip TEXT, dob TEXT, dl_number TEXT, dl_state TEXT, dl_expiry TEXT, source TEXT, status TEXT, follow_up TEXT, follow_up_note TEXT, notes TEXT, updated INTEGER" + SYNC_COLS + ")");
        db.execSQL("CREATE TABLE deals (id INTEGER PRIMARY KEY AUTOINCREMENT, deal_no TEXT, customer_id INTEGER, vehicle_id INTEGER, type TEXT, stage TEXT, date TEXT, lender TEXT, price REAL, doc_fee REAL, tax_rate REAL, title_fees REAL, service_contract REAL, gap REAL, other_fees REAL, trade_allowance REAL, trade_payoff REAL, trade_desc TEXT, cash_down REAL, apr REAL, target_payment REAL, term INTEGER, frequency TEXT, first_due TEXT, amount_financed REAL, payment REAL, total_sale_price REAL, notes TEXT, updated INTEGER, cobuyer_id INTEGER DEFAULT 0" + SYNC_COLS + ")");
        db.execSQL("CREATE TABLE notes (id INTEGER PRIMARY KEY AUTOINCREMENT, customer_id INTEGER, date TEXT, text TEXT, updated INTEGER" + SYNC_COLS + ")");
        db.execSQL("CREATE INDEX deals_customer ON deals(customer_id)");
        db.execSQL("CREATE INDEX deals_vehicle ON deals(vehicle_id)");
        db.execSQL("CREATE INDEX notes_customer ON notes(customer_id)");
        syncTables(db);
        moneyTables(db);
    }

    /** Money received, expenses and closed tax periods. A period's name (vit-2026-11) is also its id on the website. */
    private static void moneyTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE payments (id INTEGER PRIMARY KEY AUTOINCREMENT, deal_id INTEGER, customer_id INTEGER, date TEXT, kind TEXT, method TEXT, note TEXT, amount REAL, updated INTEGER" + SYNC_COLS + ")");
        db.execSQL("CREATE TABLE expenses (id INTEGER PRIMARY KEY AUTOINCREMENT, date TEXT, category TEXT, vendor TEXT, method TEXT, note TEXT, amount REAL, updated INTEGER" + SYNC_COLS + ")");
        db.execSQL("CREATE TABLE taxperiods (id INTEGER PRIMARY KEY AUTOINCREMENT, period TEXT, updated INTEGER" + SYNC_COLS + ")");
        db.execSQL("CREATE INDEX payments_deal ON payments(deal_id)");
        for (String t : MONEY) db.execSQL("CREATE UNIQUE INDEX " + t + "_cloud ON " + t + "(cloud_id)");
    }

    private static void syncTables(SQLiteDatabase db) {
        for (String t : FIRST) db.execSQL("CREATE UNIQUE INDEX " + t + "_cloud ON " + t + "(cloud_id)");
        // Which photo file is which photo on the website. entry is the website's own line for it (id and small picture).
        db.execSQL("CREATE TABLE photo_map (name TEXT PRIMARY KEY, cloud_id TEXT, entry TEXT, sent INTEGER DEFAULT 0)");
        // Plain-words log: what was combined, what couldn't be sent.
        db.execSQL("CREATE TABLE sync_log (id INTEGER PRIMARY KEY AUTOINCREMENT, at INTEGER, text TEXT)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        // Add new columns without losing anything already on the phone.
        if (oldV < 2) {
            db.execSQL("ALTER TABLE vehicles ADD COLUMN photos TEXT");
            db.execSQL("ALTER TABLE vehicles ADD COLUMN warranty TEXT");
        }
        if (oldV < 3) {
            db.execSQL("ALTER TABLE vehicles ADD COLUMN brand TEXT");
            db.execSQL("ALTER TABLE vehicles ADD COLUMN seller_name TEXT");
            db.execSQL("ALTER TABLE vehicles ADD COLUMN seller_address TEXT");
            db.execSQL("ALTER TABLE vehicles ADD COLUMN seller_phone TEXT");
        }
        if (oldV < 4) {
            db.execSQL("ALTER TABLE deals ADD COLUMN cobuyer_id INTEGER DEFAULT 0");
            db.execSQL("ALTER TABLE notes ADD COLUMN updated INTEGER");
            for (String t : FIRST) for (String col : SYNC_COLS.substring(2).split(", ")) db.execSQL("ALTER TABLE " + t + " ADD COLUMN " + col);
            syncTables(db);
        }
        if (oldV < 5) moneyTables(db);
    }

    /** Never throw away data if someone installs an older app over a newer one. */
    @Override
    public void onDowngrade(SQLiteDatabase db, int oldV, int newV) {
    }

    // ---------- Reading and saving any record ----------

    /** Not deleted. */
    private static final String LIVE = "IFNULL(deleted,0)=0";

    private static String live(String where) {
        return where == null ? LIVE : LIVE + " AND (" + where + ")";
    }

    /** Everything but the sync bookkeeping, which can be large. */
    private static String[] cols(Cursor info) {
        List<String> out = new ArrayList<>();
        while (info.moveToNext()) {
            String n = info.getString(1);
            if (!"base".equals(n)) out.add(n);
        }
        info.close();
        return out.toArray(new String[0]);
    }

    private final java.util.Map<String, String[]> colCache = new java.util.concurrent.ConcurrentHashMap<>();

    private String[] cols(String table) {
        String[] c = colCache.get(table);
        if (c == null) {
            c = cols(getReadableDatabase().rawQuery("PRAGMA table_info(" + table + ")", null));
            colCache.put(table, c);
        }
        return c;
    }

    private static void opened(Rec r, Cursor c, ContentValues values) {
        r.moreLoaded = s(c, "more");
        r.more = json(r.moreLoaded);
        r.updated = c.getLong(c.getColumnIndexOrThrow("updated"));
        r.loaded = values;
    }

    static JSONObject json(String s) {
        try {
            return Fmt.empty(s) ? new JSONObject() : new JSONObject(s);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    /**
     * Saves a record. For one that was already here, only the values changed since it was read are written, so a
     * form left open doesn't undo something that came in from the website meanwhile.
     */
    private long write(String table, Rec r, ContentValues now) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            String id = String.valueOf(r.id);
            if (r.id > 0) {
                ContentValues c = new ContentValues();
                for (String k : now.keySet()) if (r.loaded == null || !Objects.equals(now.get(k), r.loaded.get(k))) copy(now, c, k);
                JSONObject before = json(r.moreLoaded), current = null;
                Iterator<String> it = r.more.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    if (r.loaded != null && String.valueOf(r.more.opt(k)).equals(String.valueOf(before.opt(k)))) continue;
                    if (current == null) current = json(text(db, "SELECT more FROM " + table + " WHERE id=?", id));
                    current.put(k, r.more.opt(k));
                }
                if (current != null) c.put("more", current.toString());
                if (c.size() > 0) {
                    c.put("updated", System.currentTimeMillis());
                    c.put("deleted", 0);
                    c.putNull("problem");
                    db.update(table, c, "id=?", new String[]{id});
                }
            } else {
                ContentValues c = new ContentValues(now);
                c.put("more", r.more.toString());
                c.put("updated", System.currentTimeMillis());
                r.id = db.insertOrThrow(table, null, c);
            }
            SyncStore.mark(db, table, r.id);
            db.setTransactionSuccessful();
        } catch (JSONException e) {
            throw new RuntimeException(e);
        } finally {
            db.endTransaction();
        }
        r.loaded = now;
        r.moreLoaded = r.more.toString();
        Sync.kick();
        return r.id;
    }

    static void copy(ContentValues from, ContentValues to, String k) {
        Object v = from.get(k);
        if (v == null) to.putNull(k);
        else if (v instanceof Integer) to.put(k, (Integer) v);
        else if (v instanceof Long) to.put(k, (Long) v);
        else if (v instanceof Double) to.put(k, (Double) v);
        else to.put(k, String.valueOf(v));
    }

    static String text(SQLiteDatabase db, String sql, String... args) {
        Cursor c = db.rawQuery(sql, args);
        try {
            return c.moveToFirst() && !c.isNull(0) ? c.getString(0) : "";
        } finally {
            c.close();
        }
    }

    /** Deletes a record. It is only marked, so Recently deleted can bring it back, here and on the website. */
    private void remove(String table, long id) {
        SQLiteDatabase db = getWritableDatabase();
        String[] a = {String.valueOf(id)};
        db.beginTransaction();
        try {
            long now = System.currentTimeMillis();
            db.execSQL("UPDATE " + table + " SET deleted=?, updated=?, problem=NULL WHERE id=?", new Object[]{now, now, id});
            SyncStore.mark(db, table, id);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        Sync.kick();
    }

    // ---------- Vehicles ----------

    private static ContentValues cv(Vehicle v) {
        ContentValues c = new ContentValues();
        c.put("stock", v.stock);
        c.put("vin", v.vin);
        c.put("year", v.year);
        c.put("make", v.make);
        c.put("model", v.model);
        c.put("trim", v.trim);
        c.put("body", v.body);
        c.put("engine", v.engine);
        c.put("color", v.color);
        c.put("miles", v.miles);
        c.put("cost", v.cost);
        c.put("recon", v.recon);
        c.put("price", v.price);
        c.put("acquired", v.acquired);
        c.put("status", v.status);
        c.put("title", v.title);
        c.put("sold_date", v.soldDate);
        c.put("notes", v.notes);
        c.put("photos", v.photos);
        c.put("warranty", v.warranty);
        c.put("brand", v.brand);
        c.put("seller_name", v.sellerName);
        c.put("seller_address", v.sellerAddress);
        c.put("seller_phone", v.sellerPhone);
        return c;
    }

    private static Vehicle vehicle(Cursor c) {
        Vehicle v = new Vehicle();
        v.id = c.getLong(c.getColumnIndexOrThrow("id"));
        v.stock = s(c, "stock");
        v.vin = s(c, "vin");
        v.year = c.getInt(c.getColumnIndexOrThrow("year"));
        v.make = s(c, "make");
        v.model = s(c, "model");
        v.trim = s(c, "trim");
        v.body = s(c, "body");
        v.engine = s(c, "engine");
        v.color = s(c, "color");
        v.miles = c.getInt(c.getColumnIndexOrThrow("miles"));
        v.cost = c.getDouble(c.getColumnIndexOrThrow("cost"));
        v.recon = c.getDouble(c.getColumnIndexOrThrow("recon"));
        v.price = c.getDouble(c.getColumnIndexOrThrow("price"));
        v.acquired = s(c, "acquired");
        v.status = s(c, "status");
        v.title = s(c, "title");
        v.soldDate = s(c, "sold_date");
        v.notes = s(c, "notes");
        v.photos = s(c, "photos");
        v.warranty = Fmt.empty(s(c, "warranty")) ? "as_is" : s(c, "warranty");
        v.brand = s(c, "brand");
        v.sellerName = s(c, "seller_name");
        v.sellerAddress = s(c, "seller_address");
        v.sellerPhone = s(c, "seller_phone");
        opened(v, c, cv(v));
        return v;
    }

    long save(Vehicle v) {
        if (Fmt.empty(v.stock)) v.stock = nextStock();
        return write("vehicles", v, cv(v));
    }

    Vehicle vehicle(long id) {
        List<Vehicle> l = vehicles("id=?", new String[]{String.valueOf(id)}, null);
        return l.isEmpty() ? null : l.get(0);
    }

    List<Vehicle> vehicles(String where, String[] args, String order) {
        List<Vehicle> out = new ArrayList<>();
        Cursor c = getReadableDatabase().query("vehicles", cols("vehicles"), live(where), args, null, null,
                order == null ? "CASE status WHEN 'sold' THEN 1 ELSE 0 END, acquired, id" : order);
        try {
            while (c.moveToNext()) out.add(vehicle(c));
        } finally {
            c.close();
        }
        return out;
    }

    List<Vehicle> allVehicles() {
        return vehicles(null, null, "id");
    }

    void deleteVehicle(long id) {
        remove("vehicles", id);
    }

    Vehicle vehicleByVin(String vin, long notId) {
        List<Vehicle> l = vehicles("vin=? AND id<>?", new String[]{vin, String.valueOf(notId)}, null);
        return l.isEmpty() ? null : l.get(0);
    }

    String nextStock() {
        if (Sync.linked()) return String.valueOf(highest("SELECT stock FROM vehicles", 1000) + 1);
        long max = 1000;
        Cursor c = getReadableDatabase().rawQuery("SELECT stock FROM vehicles", null);
        try {
            while (c.moveToNext()) {
                String s = c.getString(0);
                if (s != null && s.matches("A\\d+")) max = Math.max(max, Long.parseLong(s.substring(1)));
            }
        } finally {
            c.close();
        }
        return "A" + (max + 1);
    }

    // ---------- Customers ----------

    private static ContentValues cv(Customer x) {
        ContentValues c = new ContentValues();
        c.put("first", x.first);
        c.put("middle", x.middle);
        c.put("last", x.last);
        c.put("phone", x.phone);
        c.put("email", x.email);
        c.put("street", x.street);
        c.put("city", x.city);
        c.put("state", x.state);
        c.put("zip", x.zip);
        c.put("dob", x.dob);
        c.put("dl_number", x.dlNumber);
        c.put("dl_state", x.dlState);
        c.put("dl_expiry", x.dlExpiry);
        c.put("source", x.source);
        c.put("status", x.status);
        c.put("follow_up", x.followUp);
        c.put("follow_up_note", x.followUpNote);
        c.put("notes", x.notes);
        return c;
    }

    private static Customer customer(Cursor c) {
        Customer x = new Customer();
        x.id = c.getLong(c.getColumnIndexOrThrow("id"));
        x.first = s(c, "first");
        x.middle = s(c, "middle");
        x.last = s(c, "last");
        x.phone = s(c, "phone");
        x.email = s(c, "email");
        x.street = s(c, "street");
        x.city = s(c, "city");
        x.state = s(c, "state");
        x.zip = s(c, "zip");
        x.dob = s(c, "dob");
        x.dlNumber = s(c, "dl_number");
        x.dlState = s(c, "dl_state");
        x.dlExpiry = s(c, "dl_expiry");
        x.source = s(c, "source");
        x.status = s(c, "status");
        x.followUp = s(c, "follow_up");
        x.followUpNote = s(c, "follow_up_note");
        x.notes = s(c, "notes");
        opened(x, c, cv(x));
        return x;
    }

    long save(Customer x) {
        return write("customers", x, cv(x));
    }

    Customer customer(long id) {
        List<Customer> l = customers("id=?", new String[]{String.valueOf(id)}, null);
        return l.isEmpty() ? null : l.get(0);
    }

    List<Customer> customers(String where, String[] args, String order) {
        List<Customer> out = new ArrayList<>();
        Cursor c = getReadableDatabase().query("customers", cols("customers"), live(where), args, null, null,
                order == null ? "last COLLATE NOCASE, first COLLATE NOCASE" : order);
        try {
            while (c.moveToNext()) out.add(customer(c));
        } finally {
            c.close();
        }
        return out;
    }

    List<Customer> allCustomers() {
        return customers(null, null, "id");
    }

    void deleteCustomer(long id) {
        remove("customers", id); // can be brought back, so the contact log stays with it
    }

    // ---------- Notes (contact log) ----------

    void addNote(long customerId, String text) {
        Note n = new Note();
        n.set("at", System.currentTimeMillis());
        n.set("by", Sync.who());
        ContentValues c = new ContentValues();
        c.put("customer_id", customerId);
        c.put("date", Fmt.today());
        c.put("text", text);
        write("notes", n, c);
    }

    List<Note> notes(long customerId) {
        List<Note> out = new ArrayList<>();
        Cursor c = getReadableDatabase().query("notes", cols("notes"), live(customerId > 0 ? "customer_id=?" : null),
                customerId > 0 ? new String[]{String.valueOf(customerId)} : null, null, null, "date DESC, id DESC");
        try {
            while (c.moveToNext()) {
                Note n = new Note();
                n.id = c.getLong(c.getColumnIndexOrThrow("id"));
                n.customerId = c.getLong(c.getColumnIndexOrThrow("customer_id"));
                n.date = s(c, "date");
                n.text = s(c, "text");
                n.more = json(s(c, "more"));
                n.updated = c.getLong(c.getColumnIndexOrThrow("updated"));
                out.add(n);
            }
        } finally {
            c.close();
        }
        return out;
    }

    // ---------- Deals ----------

    private static ContentValues cv(Deal d) {
        ContentValues c = new ContentValues();
        c.put("deal_no", d.dealNo);
        c.put("customer_id", d.customerId);
        c.put("vehicle_id", d.vehicleId);
        c.put("type", d.type);
        c.put("stage", d.stage);
        c.put("date", d.date);
        c.put("lender", d.lender);
        c.put("price", d.price);
        c.put("doc_fee", d.docFee);
        c.put("tax_rate", d.taxRate);
        c.put("title_fees", d.titleFees);
        c.put("service_contract", d.serviceContract);
        c.put("gap", d.gap);
        c.put("other_fees", d.otherFees);
        c.put("trade_allowance", d.tradeAllowance);
        c.put("trade_payoff", d.tradePayoff);
        c.put("trade_desc", d.tradeDesc);
        c.put("cash_down", d.cashDown);
        c.put("apr", d.apr);
        c.put("target_payment", d.targetPayment);
        c.put("term", d.term);
        c.put("frequency", d.frequency);
        c.put("first_due", d.firstDue);
        c.put("amount_financed", d.amountFinanced);
        c.put("payment", d.payment);
        c.put("total_sale_price", d.totalSalePrice);
        c.put("notes", d.notes);
        c.put("cobuyer_id", d.cobuyerId);
        return c;
    }

    private static Deal deal(Cursor c) {
        Deal d = new Deal();
        d.id = c.getLong(c.getColumnIndexOrThrow("id"));
        d.dealNo = s(c, "deal_no");
        d.customerId = c.getLong(c.getColumnIndexOrThrow("customer_id"));
        d.vehicleId = c.getLong(c.getColumnIndexOrThrow("vehicle_id"));
        d.type = s(c, "type");
        d.stage = s(c, "stage");
        d.date = s(c, "date");
        d.lender = s(c, "lender");
        d.price = dbl(c, "price");
        d.docFee = dbl(c, "doc_fee");
        d.taxRate = dbl(c, "tax_rate");
        d.titleFees = dbl(c, "title_fees");
        d.serviceContract = dbl(c, "service_contract");
        d.gap = dbl(c, "gap");
        d.otherFees = dbl(c, "other_fees");
        d.tradeAllowance = dbl(c, "trade_allowance");
        d.tradePayoff = dbl(c, "trade_payoff");
        d.tradeDesc = s(c, "trade_desc");
        d.cashDown = dbl(c, "cash_down");
        d.apr = dbl(c, "apr");
        d.targetPayment = dbl(c, "target_payment");
        d.term = c.getInt(c.getColumnIndexOrThrow("term"));
        d.frequency = s(c, "frequency");
        d.firstDue = s(c, "first_due");
        d.amountFinanced = dbl(c, "amount_financed");
        d.payment = dbl(c, "payment");
        d.totalSalePrice = dbl(c, "total_sale_price");
        d.notes = s(c, "notes");
        d.cobuyerId = c.getLong(c.getColumnIndexOrThrow("cobuyer_id"));
        opened(d, c, cv(d));
        return d;
    }

    long save(Deal d) {
        if (Fmt.empty(d.dealNo)) d.dealNo = nextDealNo();
        return write("deals", d, cv(d));
    }

    Deal deal(long id) {
        List<Deal> l = deals("id=?", new String[]{String.valueOf(id)});
        return l.isEmpty() ? null : l.get(0);
    }

    List<Deal> deals(String where, String[] args) {
        List<Deal> out = new ArrayList<>();
        Cursor c = getReadableDatabase().query("deals", cols("deals"), live(where), args, null, null, "date DESC, id DESC");
        try {
            while (c.moveToNext()) out.add(deal(c));
        } finally {
            c.close();
        }
        return out;
    }

    List<Deal> allDeals() {
        return deals(null, null);
    }

    private static boolean counts(Deal d) {
        return d != null && !"cancelled".equals(d.stage);
    }

    /**
     * Keeps the car and the buyer in step with a deal that was saved or deleted (after is null). Same rules as
     * dealEffects() in web/js/records.js, so the phone and the website never argue about a car's status.
     */
    void afterDeal(Deal before, Deal after) {
        Deal b = counts(before) ? before : null, a = counts(after) ? after : null;
        long self = after != null ? after.id : before != null ? before.id : 0;
        java.util.Set<Long> cars = new java.util.LinkedHashSet<>(), people = new java.util.LinkedHashSet<>();
        for (Deal d : new Deal[]{b, a}) {
            if (d == null) continue;
            if (d.vehicleId > 0) cars.add(d.vehicleId);
            if (d.customerId > 0) people.add(d.customerId);
        }
        for (long id : cars) {
            Vehicle v = vehicle(id);
            if (v == null) continue;
            List<Deal> on = deals("vehicle_id=? AND id<>? AND stage<>'cancelled'", new String[]{String.valueOf(id), String.valueOf(self)});
            boolean mine = a != null && a.vehicleId == id, held = b != null && b.vehicleId == id;
            if (mine) on.add(a);
            Deal sold = null;
            for (Deal d : on) if (sold == null && "sold".equals(d.stage)) sold = d;
            if (sold != null) {
                if (!"sold".equals(v.status)) {
                    v.status = "sold";
                    v.soldDate = Fmt.empty(sold.date) ? Fmt.today() : sold.date;
                } else if (sold == a && b != null && "sold".equals(b.stage) && !b.date.equals(a.date) && v.soldDate.equals(b.date)) {
                    v.soldDate = Fmt.empty(a.date) ? Fmt.today() : a.date;
                }
            } else if (!on.isEmpty()) {
                if ("available".equals(v.status)) {
                    v.status = "pending";
                } else if ("sold".equals(v.status) && held && "sold".equals(b.stage)) {
                    v.status = "pending";
                    v.soldDate = "";
                }
            } else if (held && ("pending".equals(v.status) || ("sold".equals(v.status) && "sold".equals(b.stage)))) {
                v.status = "available";
                v.soldDate = "";
            }
            save(v);
        }
        for (long id : people) {
            Customer c = customer(id);
            if (c == null) continue;
            List<Deal> on = deals("customer_id=? AND id<>? AND stage<>'cancelled'", new String[]{String.valueOf(id), String.valueOf(self)});
            if (a != null && a.customerId == id) on.add(a);
            boolean sold = false;
            for (Deal d : on) sold |= "sold".equals(d.stage);
            if (sold) c.status = "sold";
            else if ("sold".equals(c.status) && b != null && b.customerId == id && "sold".equals(b.stage)) c.status = on.isEmpty() ? "lead" : "active";
            else if ("lead".equals(c.status) && !on.isEmpty()) c.status = "active";
            save(c);
        }
    }

    void deleteDeal(long id) {
        remove("deals", id);
    }

    String nextDealNo() {
        if (Sync.linked()) return String.valueOf(highest("SELECT deal_no FROM deals", 100) + 1);
        long max = 0;
        Cursor c = getReadableDatabase().rawQuery("SELECT deal_no FROM deals", null);
        try {
            while (c.moveToNext()) {
                String s = c.getString(0);
                if (s != null && s.matches("\\d+")) max = Math.max(max, Long.parseLong(s));
            }
        } finally {
            c.close();
        }
        return String.valueOf(max == 0 ? 1001 : max + 1);
    }

    /** Highest number in use, counted the way the website does (A1005 counts as 1005). */
    private long highest(String sql, long none) {
        long max = 0;
        Cursor c = getReadableDatabase().rawQuery(sql, null);
        try {
            while (c.moveToNext()) {
                String s = Fmt.nz(c.getString(0)).replaceAll("\\D", "");
                if (!s.isEmpty() && s.length() < 15) max = Math.max(max, Long.parseLong(s));
            }
        } finally {
            c.close();
        }
        return max == 0 ? none : max;
    }

    // ---------- Dashboard ----------

    static final class Counts {
        int pendingDeals, needsFinancing, inTransit, soldThisMonth;
        int active, attention, missingTitles;
        int followUpsDue, overdue, leads;
    }

    Counts counts(int attentionDays) {
        Counts k = new Counts();
        String today = Fmt.today();
        k.pendingDeals = count("SELECT COUNT(*) FROM deals WHERE " + LIVE + " AND stage='pending'", null);
        k.needsFinancing = count("SELECT COUNT(*) FROM deals WHERE " + LIVE + " AND stage='needs_financing'", null);
        k.inTransit = count("SELECT COUNT(*) FROM deals WHERE " + LIVE + " AND stage='in_transit'", null);
        k.soldThisMonth = count("SELECT COUNT(*) FROM deals WHERE " + LIVE + " AND stage IN ('sold','in_transit') AND substr(date,1,7)=?", new String[]{Fmt.monthStart().substring(0, 7)});
        k.missingTitles = count("SELECT COUNT(*) FROM vehicles WHERE " + LIVE + " AND title='missing'", null);
        int active = 0, attention = 0;
        for (Vehicle v : vehicles("status<>'sold'", null, null)) {
            active++;
            if (needsAttention(v, attentionDays)) attention++;
        }
        k.active = active;
        k.attention = attention;
        k.followUpsDue = count("SELECT COUNT(*) FROM customers WHERE " + LIVE + " AND follow_up<>'' AND follow_up IS NOT NULL AND follow_up<=?", new String[]{today});
        k.overdue = count("SELECT COUNT(*) FROM customers WHERE " + LIVE + " AND follow_up<>'' AND follow_up IS NOT NULL AND follow_up<?", new String[]{today});
        k.leads = count("SELECT COUNT(*) FROM customers WHERE " + LIVE + " AND status='lead'", null);
        return k;
    }

    /** Sale price minus cost and recon, for deals sold on or after the date. */
    double frontGrossSince(String date) {
        double sum = 0; // the same front gross each deal shows
        for (Deal d : deals("IFNULL(deleted,0)=0 AND stage IN ('sold','in_transit') AND date>=?", new String[]{date})) sum += Finance.front(d.price, d.docFee, vehicle(d.vehicleId));
        return sum;
    }

    /** Saves just the photo list, so photos stick even before the rest of the form is saved. */
    void setPhotos(long vehicleId, String photos) {
        ContentValues c = new ContentValues();
        c.put("photos", photos);
        c.put("updated", System.currentTimeMillis());
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.update("vehicles", c, "id=?", new String[]{String.valueOf(vehicleId)});
            SyncStore.mark(db, "vehicles", vehicleId);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        Sync.kick();
    }

    /** Why a car needs attention, or "" when it doesn't. */
    static String attentionReason(Vehicle v, int days) {
        if ("sold".equals(v.status)) return "";
        List<String> r = new ArrayList<>();
        if ("missing".equals(v.title)) r.add("title missing");
        if (v.price <= 0) r.add("no price");
        if (v.daysInStock() >= days) r.add(Fmt.days(v.daysInStock()) + " in stock");
        if (Fmt.empty(v.vin)) r.add("no VIN");
        StringBuilder b = new StringBuilder();
        for (String s : r) {
            if (b.length() > 0) b.append(", ");
            b.append(s);
        }
        return b.toString();
    }

    static boolean needsAttention(Vehicle v, int days) {
        return !attentionReason(v, days).isEmpty();
    }

    private int count(String sql, String[] args) {
        Cursor c = getReadableDatabase().rawQuery(sql, args);
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
    }

    void wipe() {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (String t : TABLES) db.delete(t, null, null);
            db.delete("photo_map", null, null);
            db.delete("sync_log", null, null);
            db.delete("sqlite_sequence", null, null);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** A table's columns without the website's copy, which can be large. */
    String[] plainCols(String table) {
        return cols(table);
    }

    /** What was received on a deal, in the website's terms, oldest first. Voided ones are in it, marked void. */
    List<JSONObject> payments(long dealId) {
        List<JSONObject> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery("SELECT id FROM payments WHERE deal_id=? AND " + LIVE + " ORDER BY date, id", new String[]{String.valueOf(dealId)});
        try {
            while (dealId > 0 && c.moveToNext()) out.add(SyncStore.row(db, "payments", "id=?", c.getString(0)).now);
        } finally {
            c.close();
        }
        return out;
    }

    /** Has this dealership sold a car on its own contract? */
    boolean hasAccounts() {
        return count("SELECT COUNT(*) FROM deals WHERE " + LIVE + " AND type='bhph' AND stage IN ('sold','in_transit')", null) > 0;
    }

    /** Every live row of a money table, for the backup: its columns, with "more" and without the sharing details. */
    List<ContentValues> moneyRows(String table) {
        List<ContentValues> out = new ArrayList<>();
        java.util.Set<String> numbers = new java.util.HashSet<>(java.util.Arrays.asList("id", "deal_id", "customer_id", "updated"));
        Cursor c = getReadableDatabase().query(table, cols(table), LIVE, null, null, null, "id");
        try {
            while (c.moveToNext()) {
                ContentValues v = new ContentValues();
                for (int i = 0; i < c.getColumnCount(); i++) {
                    String k = c.getColumnName(i);
                    if (syncCol(k) && !"more".equals(k)) continue;
                    if (numbers.contains(k)) v.put(k, c.getLong(i));
                    else if ("amount".equals(k)) v.put(k, c.getDouble(i));
                    else v.put(k, c.isNull(i) ? "" : c.getString(i));
                }
                out.add(v);
            }
        } finally {
            c.close();
        }
        return out;
    }

    /** Insert with a fixed id (used by restore). */
    void insertWithId(String table, long id, ContentValues c) {
        c.put("id", id);
        getWritableDatabase().insertOrThrow(table, null, c);
    }

    static boolean syncCol(String k) {
        return ("," + SYNC_COLS.replaceAll("(TEXT|INTEGER DEFAULT 0| )", "") + ",").contains("," + k + ",");
    }

    /** The columns a backup may fill. */
    java.util.Set<String> backupCols(String table) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (String c : cols(table)) if (!"id".equals(c) && !syncCol(c)) out.add(c);
        return out;
    }

    static ContentValues values(Vehicle v) { return cv(v); }
    static ContentValues values(Customer x) { return cv(x); }
    static ContentValues values(Deal d) { return cv(d); }

    static boolean matches(String query, String... fields) {
        if (Fmt.empty(query)) return true;
        String q = query.toLowerCase(Locale.US).trim();
        StringBuilder all = new StringBuilder();
        for (String f : fields) all.append(Fmt.nz(f).toLowerCase(Locale.US)).append(' ');
        for (String part : q.split("\\s+")) if (all.indexOf(part) < 0) return false;
        return true;
    }

    private static String s(Cursor c, String col) {
        String v = c.getString(c.getColumnIndexOrThrow(col));
        return v == null ? "" : v;
    }

    private static double dbl(Cursor c, String col) {
        return c.getDouble(c.getColumnIndexOrThrow(col));
    }
}
