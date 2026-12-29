package com.alzu.dealer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Updating the app over an older one, and backups, keep everything. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, application = android.app.Application.class)
public class UpgradeTest {
    private final Context c = RuntimeEnvironment.getApplication();

    /** The tables exactly as versions 1 to 3 of the app made them. */
    private SQLiteDatabase old(String name, int version) {
        c.deleteDatabase(name);
        SQLiteDatabase db = c.openOrCreateDatabase(name, Context.MODE_PRIVATE, null);
        String v = "id INTEGER PRIMARY KEY AUTOINCREMENT, stock TEXT, vin TEXT, year INTEGER, make TEXT, model TEXT, trim TEXT, body TEXT, engine TEXT, color TEXT, miles INTEGER, cost REAL, recon REAL, price REAL, acquired TEXT, status TEXT, title TEXT, sold_date TEXT, notes TEXT, updated INTEGER";
        if (version >= 2) v += ", photos TEXT, warranty TEXT";
        if (version >= 3) v += ", brand TEXT, seller_name TEXT, seller_address TEXT, seller_phone TEXT";
        db.execSQL("CREATE TABLE vehicles (" + v + ")");
        db.execSQL("CREATE TABLE customers (id INTEGER PRIMARY KEY AUTOINCREMENT, first TEXT, middle TEXT, last TEXT, phone TEXT, email TEXT, street TEXT, city TEXT, state TEXT, zip TEXT, dob TEXT, dl_number TEXT, dl_state TEXT, dl_expiry TEXT, source TEXT, status TEXT, follow_up TEXT, follow_up_note TEXT, notes TEXT, updated INTEGER)");
        db.execSQL("CREATE TABLE deals (id INTEGER PRIMARY KEY AUTOINCREMENT, deal_no TEXT, customer_id INTEGER, vehicle_id INTEGER, type TEXT, stage TEXT, date TEXT, lender TEXT, price REAL, doc_fee REAL, tax_rate REAL, title_fees REAL, service_contract REAL, gap REAL, other_fees REAL, trade_allowance REAL, trade_payoff REAL, trade_desc TEXT, cash_down REAL, apr REAL, target_payment REAL, term INTEGER, frequency TEXT, first_due TEXT, amount_financed REAL, payment REAL, total_sale_price REAL, notes TEXT, updated INTEGER)");
        db.execSQL("CREATE TABLE notes (id INTEGER PRIMARY KEY AUTOINCREMENT, customer_id INTEGER, date TEXT, text TEXT)");
        db.execSQL("CREATE INDEX deals_customer ON deals(customer_id)");
        db.execSQL("CREATE INDEX deals_vehicle ON deals(vehicle_id)");
        db.execSQL("CREATE INDEX notes_customer ON notes(customer_id)");
        for (int i = 1; i <= 30; i++) {
            db.execSQL("INSERT INTO vehicles (stock, vin, year, make, miles, cost, price, status, title, updated) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    new Object[]{"A" + (1000 + i), "VIN" + i, 2010 + i % 10, "Make" + i, i * 1000, 5000.25 + i, 9000.75 + i, "available", "in_hand", 1700000000000L + i});
            db.execSQL("INSERT INTO customers (first, last, phone, status, updated) VALUES (?,?,?,?,?)", new Object[]{"First" + i, "O'Last" + i, "210555" + i, "lead", 1700000000000L});
            db.execSQL("INSERT INTO deals (deal_no, customer_id, vehicle_id, type, stage, date, price, doc_fee, tax_rate, payment, term, updated) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                    new Object[]{String.valueOf(1000 + i), i, i, "bhph", "pending", "2026-12-01", 9000.5, 150, 6.25, 301.17, 36, 1700000000000L});
            db.execSQL("INSERT INTO notes (customer_id, date, text) VALUES (?,?,?)", new Object[]{i, "2026-12-02", "Called " + i});
        }
        if (version >= 2) db.execSQL("UPDATE vehicles SET photos='p_1.jpg,p_2.jpg', warranty='implied' WHERE id=7");
        if (version >= 3) db.execSQL("UPDATE vehicles SET brand='rebuilt', seller_name='Sal' WHERE id=8");
        db.setVersion(version);
        return db;
    }

    @Test
    public void everyOldVersionOpensWithEverythingStillThere() {
        for (int version = 1; version <= 3; version++) {
            old("up" + version + ".db", version).close();
            Db db = new Db(c, "up" + version + ".db");
            assertEquals(30, db.allVehicles().size());
            assertEquals(30, db.allCustomers().size());
            assertEquals(30, db.allDeals().size());
            assertEquals(30, db.notes(0).size());
            Db.Vehicle v = db.vehicle(7);
            assertEquals("Make7", v.make);
            assertEquals(9007.75, v.price, 0);
            assertEquals(version >= 2 ? "p_1.jpg,p_2.jpg" : "", v.photos);
            assertEquals(version >= 3 ? "rebuilt" : "", db.vehicle(8).brand);
            Db.Deal d = db.deal(5);
            assertEquals(301.17, d.payment, 0);
            assertEquals(0, d.cobuyerId);
            assertEquals("O'Last5", db.customer(d.customerId).last);
            assertEquals("Called 5", db.notes(5).get(0).text);
            // And it goes on working: edit, new fields, delete, numbering.
            d.set("salesperson", "Sam");
            d.cobuyerId = 6;
            db.save(d);
            assertEquals("Sam", db.deal(5).get("salesperson"));
            assertEquals(6, db.deal(5).cobuyerId);
            db.deleteVehicle(9);
            assertEquals(29, db.allVehicles().size());
            assertEquals("A1031", db.nextStock());
            assertEquals("1031", db.nextDealNo());
            db.close();
            // Closing and opening again doesn't upgrade twice.
            db = new Db(c, "up" + version + ".db");
            assertEquals("Sam", db.deal(5).get("salesperson"));
            db.close();
        }
    }

    @Test
    public void backupKeepsNewFieldsAndLeavesSharingOut() throws Exception {
        c.deleteDatabase("b1.db");
        c.deleteDatabase("b2.db");
        Db a = new Db(c, "b1.db");
        Db.Vehicle v = new Db.Vehicle();
        v.make = "Kia";
        v.set("special_price", 5000.5);
        a.save(v);
        Db.Vehicle gone = new Db.Vehicle();
        gone.make = "Gone";
        a.save(gone);
        a.getWritableDatabase().execSQL("UPDATE vehicles SET cloud_id='x1', base='{}', cloud_time='t' WHERE id=?", new Object[]{gone.id});
        a.deleteVehicle(gone.id);
        Db.Customer p = new Db.Customer();
        p.first = "Ana";
        p.set("county", "Bexar");
        a.save(p);
        a.addNote(p.id, "Hello");
        Db.Deal d = new Db.Deal();
        d.vehicleId = v.id;
        d.customerId = p.id;
        d.set("reg_fee", 78);
        a.save(d);
        String json = Backup.toJson(a);
        for (String k : new String[]{"cloud_id", "base", "cloud_time", "dirty", "\"more\"", "Gone"}) assertFalse(k, json.contains(k));
        Db b = new Db(c, "b2.db");
        assertEquals("1 cars, 1 customers and 1 deals restored", Backup.restore(b, json));
        assertEquals(5000.5, b.allVehicles().get(0).num("special_price"), 0);
        assertEquals("Bexar", b.allCustomers().get(0).get("county"));
        assertEquals(78, b.allDeals().get(0).num("reg_fee"), 0);
        assertEquals("Hello", b.notes(0).get(0).text);
        assertEquals(json.replaceAll("\"saved\".*", ""), Backup.toJson(b).replaceAll("\"saved\".*", ""));

        // A backup made by version 3.5 still restores, and one from a newer app keeps what this one doesn't know.
        JSONObject oldOne = new JSONObject("{\"app\":\"Dealer Desk\",\"version\":1,\"vehicles\":[{\"id\":3,\"stock\":\"A1001\",\"make\":\"Ford\",\"price\":100.5,\"updated\":5,\"photos\":\"\",\"from_the_future\":\"kept\"}],"
                + "\"customers\":[],\"deals\":[{\"id\":2,\"deal_no\":\"1001\",\"vehicle_id\":3,\"customer_id\":0,\"price\":100}],\"notes\":[]}");
        Backup.restore(b, oldOne.toString());
        assertEquals("Ford", b.vehicle(3).make);
        assertEquals("kept", b.vehicle(3).get("from_the_future"));
        assertEquals(3, b.deal(2).vehicleId);
        try {
            Backup.check("{\"hello\":1}".getBytes("UTF-8"));
            assertTrue("should refuse", false);
        } catch (Exception e) {
            assertEquals("This file isn't a Dealer Desk backup.", e.getMessage());
        }
        a.close();
        b.close();
    }

    @Test
    public void dealsKeepTheirCarAndBuyerInStep() {
        c.deleteDatabase("s.db");
        Db db = new Db(c, "s.db");
        Db.Vehicle v = new Db.Vehicle(), v2 = new Db.Vehicle();
        db.save(v);
        db.save(v2);
        Db.Customer p = new Db.Customer(), q = new Db.Customer();
        p.first = "P";
        q.first = "Q";
        db.save(p);
        db.save(q);
        Db.Deal d = new Db.Deal();
        d.vehicleId = v.id;
        d.customerId = p.id;
        d.stage = "needs_financing";
        d.date = "2026-12-05";
        db.save(d);
        db.afterDeal(null, d);
        assertEquals("pending", db.vehicle(v.id).status);
        assertEquals("active", db.customer(p.id).status);

        // Another buyer's deal on the same car is sold; saving the first one again must not unsell the car.
        Db.Deal s = new Db.Deal();
        s.vehicleId = v.id;
        s.customerId = q.id;
        s.stage = "sold";
        s.date = "2026-12-06";
        db.save(s);
        db.afterDeal(null, s);
        Db.Deal before = db.deal(d.id);
        d.notes = "x";
        db.save(d);
        db.afterDeal(before, d);
        assertEquals("sold", db.vehicle(v.id).status);
        assertEquals("2026-12-06", db.vehicle(v.id).soldDate);
        assertEquals("sold", db.customer(q.id).status);

        // The sale falls through and the first deal moves to another car.
        before = db.deal(s.id);
        s.stage = "cancelled";
        db.save(s);
        db.afterDeal(before, s);
        assertEquals("pending", db.vehicle(v.id).status);
        before = db.deal(d.id);
        d.vehicleId = v2.id;
        db.save(d);
        db.afterDeal(before, d);
        assertEquals("available", db.vehicle(v.id).status);
        assertEquals("", db.vehicle(v.id).soldDate);
        assertEquals("pending", db.vehicle(v2.id).status);
        before = db.deal(d.id);
        db.deleteDeal(d.id);
        db.afterDeal(before, null);
        assertEquals("available", db.vehicle(v2.id).status);
        db.close();
    }

    @Test
    public void contractItemizationAddsUpToTheAmountFinanced() {
        java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < 3000; i++) {
            Db.Deal d = new Db.Deal();
            d.type = "bhph";
            d.price = r.nextInt(3000000) / 100.0;
            d.docFee = r.nextInt(20000) / 100.0;
            d.taxRate = 6.25;
            d.titleFees = r.nextInt(20000) / 100.0;
            for (String[] f : Finance.FEE_LINES) if (r.nextInt(3) == 0) d.set(f[0], r.nextInt(9000) / 100.0);
            d.set("inv_tax_rate", 0.2077);
            d.gap = r.nextInt(50000) / 100.0;
            d.serviceContract = r.nextInt(90000) / 100.0;
            d.otherFees = r.nextInt(9000) / 100.0;
            d.tradeAllowance = r.nextInt(500000) / 100.0;
            d.tradePayoff = r.nextInt(500000) / 100.0;
            d.cashDown = r.nextInt(200000) / 100.0;
            d.apr = 18;
            d.term = 24;
            Docs.Data x = new Docs.Data(d, null, null, new Prefs(c));
            double line3 = d.price - x.r.totalDown;
            assertEquals(x.r.amountFinanced, line3 + Docs.otherCharges(x), 0.006);
        }
    }

    @Test
    public void officialTitleApplicationFollowsTheKindOfSale() throws Exception {
        android.content.SharedPreferences p = c.getSharedPreferences("dealer_settings", Context.MODE_PRIVATE);
        p.edit().clear().putString("dealer_name", "Test Motors").putString("sf_permit", "00000000000").commit();
        Db.Customer b = new Db.Customer();
        b.set("ctype", "business");
        b.set("company", "Example Autos Inc");
        b.set("ein", "00-0000000");
        b.dlNumber = "P1234567";
        b.dlState = "TX";
        Db.Vehicle car = new Db.Vehicle();
        car.year = 2008;
        Db.Deal d = new Db.Deal();
        d.type = "finance";
        d.date = "2026-12-20";
        d.price = 10000;
        d.lender = "Example Credit Union";
        d.set("lender_address", "1 Bank St, Austin, TX 78799");
        d.tradeDesc = "0"; // the website's way of saying there's no trade-in
        Docs.Data x = new Docs.Data(d, car, b, new Prefs(c));
        java.util.Map<String, String> v = OfficialForms.values(x);
        java.util.Map<String, Boolean> w = OfficialForms.conditions(x, false);
        assertEquals("Example Autos Inc", v.get("buyer_name"));
        assertEquals("the company's number, not the person's", "00-0000000", v.get("id_number"));
        assertEquals("", v.get("dl_state"));
        assertEquals("Example Credit Union, 1 Bank St, Austin, TX 78799", v.get("lienholder"));
        assertEquals("12/20/2026", v.get("lien_date"));
        assertEquals("", v.get("trade_line"));
        assertTrue("2008 is exempt from the odometer statement", w.get("odo_exempt"));
        assertTrue(w.get("business") && w.get("sale"));
        assertFalse(w.get("dl") || w.get("individual") || w.get("trade") || w.get("tax_exempt"));
        car.year = 2016;
        assertFalse(OfficialForms.conditions(x, false).get("odo_exempt"));

        // In-house with the tax paid to the Comptroller as payments come in: the tax is worked out but none is due now.
        d.type = "bhph";
        d.set("tax_status", "deferred");
        v = OfficialForms.values(x);
        assertEquals("625.00", v.get("tax_625"));
        assertEquals("", v.get("tax_due"));
        assertEquals("Seller-financed sale. Permit 00000000000", v.get("tax_exempt_reason"));
        assertEquals("Test Motors", v.get("lienholder"));
        assertTrue(OfficialForms.conditions(x, false).get("tax_exempt"));
        // The ID boxes follow the kind of ID.
        b.set("ctype", "individual");
        b.set("id_type", "military");
        assertTrue(OfficialForms.conditions(x, false).get("military"));
        b.set("id_type", "passport");
        b.dlState = "Example Land";
        assertEquals("Example Land", OfficialForms.values(x).get("passport_from"));
        p.edit().clear().commit();
    }

    /** Versions up to 4.0 showed the first dealership's name until someone typed their own. */
    @Test
    public void onlyPhonesThatAlreadyHadTheAppKeepTheOldName() {
        android.content.SharedPreferences p = c.getSharedPreferences("dealer_settings", Context.MODE_PRIVATE);
        // A new install: nothing here yet.
        p.edit().clear().commit();
        c.deleteDatabase("dealer.db");
        Prefs.start(c);
        assertEquals("", new Prefs(c).dealerName());
        assertEquals("", new Prefs(c).city());
        assertEquals("TX", new Prefs(c).state());
        // Later starts, with a database and other settings by then, don't mistake it for an old one.
        c.openOrCreateDatabase("dealer.db", Context.MODE_PRIVATE, null).close();
        p.edit().putString("device", "abc").commit();
        Prefs.start(c);
        assertEquals("", new Prefs(c).dealerName());

        // An old one whose settings were never opened: only its database is there.
        p.edit().clear().commit();
        Prefs.start(c);
        assertEquals("Adam Sports Car", new Prefs(c).dealerName());
        assertEquals("San Antonio", new Prefs(c).city());
        // 4.0 wrote a name for the phone at its first start, before the database.
        c.deleteDatabase("dealer.db");
        p.edit().clear().putString("device", "abc").commit();
        Prefs.start(c);
        assertEquals("Adam Sports Car", new Prefs(c).dealerName());
        // Whatever was typed stays, also a city that was cleared.
        p.edit().clear().putString("dealer_name", "Test Motors").putString("city", "").commit();
        Prefs.start(c);
        assertEquals("Test Motors", new Prefs(c).dealerName());
        assertEquals("", new Prefs(c).city());
        p.edit().clear().putString("dealer_name", "Test Motors").commit();
        Prefs.start(c);
        assertEquals("San Antonio", new Prefs(c).city());
        p.edit().clear().commit();
    }

    @Test
    public void officialTitleApplicationShowsTheCoBuyer() throws Exception {
        Db.Customer a = new Db.Customer(), b = new Db.Customer();
        a.first = "Ana";
        a.last = "Lopez";
        a.dlNumber = "P1234567";
        a.set("county", "Bexar");
        a.set("id_type", "passport");
        b.first = "Ben";
        b.last = "King";
        Db.Deal d = new Db.Deal();
        d.date = "2026-12-20";
        d.price = 10000;
        d.taxRate = 6.25;
        d.tradeAllowance = 2000;
        d.set("trade_year", 2012);
        d.set("trade_make", "Kia");
        d.set("trade_vin", "5YJ3E1EA7KF317000");
        Docs.Data x = new Docs.Data(d, new Db.Vehicle(), a, new Prefs(c));
        x.co = b;
        java.util.Map<String, String> v = OfficialForms.values(x);
        assertEquals("Ben King", v.get("cobuyer_name"));
        assertEquals("12/20/2026", v.get("cobuyer_date"));
        assertEquals("Bexar", v.get("buyer_county"));
        assertEquals("2012   Kia   5YJ3E1EA7KF317000", v.get("trade_line"));
        assertEquals("500.00", v.get("tax_625"));
        assertEquals("500.00", v.get("tax_due"));
        assertEquals("P1234567", v.get("id_number"));
        assertEquals("NONE", v.get("lienholder"));
        java.util.Map<String, Boolean> w = OfficialForms.conditions(x, false);
        assertTrue(w.get("passport") && w.get("individual") && w.get("trade"));
        assertFalse(w.get("dl") || w.get("business"));
        d.type = "wholesale";
        assertFalse(OfficialForms.values(x).containsKey("tax_625"));
        assertFalse(OfficialForms.conditions(x, false).get("sale"));
        // Every official form opens and every detail named in the list is one the phone fills in.
        java.io.File dir = new java.io.File(System.getProperty("repo", ".."), "app/src/main/assets/forms");
        JSONObject forms = new JSONObject(new String(java.nio.file.Files.readAllBytes(new java.io.File(dir, "official.json").toPath()), "UTF-8"));
        d.type = "cash";
        v = OfficialForms.values(x);
        w = OfficialForms.conditions(x, false);
        java.util.Iterator<String> keys = forms.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            JSONObject f = forms.getJSONObject(key);
            com.tom_roush.pdfbox.pdmodel.PDDocument pdf = com.tom_roush.pdfbox.pdmodel.PDDocument.load(new java.io.File(dir, f.getString("pdf")));
            java.util.Iterator<String> pages = f.getJSONObject("sheet").keys();
            while (pages.hasNext()) assertTrue(key, f.getJSONObject("sheet").getInt(pages.next()) < pdf.getNumberOfPages());
            pdf.close();
            if (f.has("report")) continue; // the county tax reports are made on the website
            for (int i = 0; i < f.getJSONArray("fields").length(); i++) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\{(\\w+)\\}").matcher(f.getJSONArray("fields").getJSONObject(i).getString("t"));
                while (m.find()) assertTrue(key + " asks for " + m.group(1), v.containsKey(m.group(1)) || m.group(1).startsWith("tax_"));
            }
            for (int i = 0; i < f.getJSONArray("checks").length(); i++) assertTrue(key, w.containsKey(f.getJSONArray("checks").getJSONObject(i).getString("c")));
        }
    }
}
