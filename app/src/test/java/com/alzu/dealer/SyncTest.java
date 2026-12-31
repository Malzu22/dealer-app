package com.alzu.dealer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/** Phones and the website sharing one dealership, against the Firestore emulator and the published rules. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, application = android.app.Application.class)
public class SyncTest {
    private FakeCloud fake;
    private Cloud admin;
    private int phones;
    private final List<Db> opened = new java.util.ArrayList<>();

    /** Android Keystore isn't there on a computer, so tests lock the sign-in with a fixed key. */
    static final class TestSecret extends Secret {
        @Override
        SecretKey key() {
            return new SecretKeySpec(new byte[16], "AES");
        }
    }

    static final class TestPhotos implements SyncEngine.PhotoFiles {
        final Map<String, String> files = new HashMap<>();

        public boolean has(String n) { return files.containsKey(n); }
        public String full(String n) { return files.get(n); }
        public String thumb(String n) { return "thumb-" + files.get(n); }
        public String cover(String n, String small) { return has(n) ? "cover-" + files.get(n) : small; }
        public void store(String n, String d) { files.put(n, d); }
        final Map<String, byte[]> papers = new HashMap<>();
        public byte[] paper(String id) { return papers.get(id); }
        public void storePaper(String id, byte[] b) { papers.put(id, b); }
    }

    /** One phone: its own database, sign-in and photos. */
    final class Phone {
        final Context c = RuntimeEnvironment.getApplication();
        final Db db;
        final Account acc;
        final Cloud cloud;
        final TestPhotos photos = new TestPhotos();
        SyncEngine engine;
        boolean offline, loseAnswer, full;
        /** Runs once in the middle of the next send. */
        Runnable during;
        int calls;

        Phone(String email) throws Exception {
            String n = "phone" + (++phones);
            c.deleteDatabase(n + ".db");
            db = new Db(c, n + ".db");
            opened.add(db);
            acc = new Account(c, n, new TestSecret());
            acc.forget();
            Cloud base = fake.connection();
            cloud = new Cloud() {
                @Override
                String send(String method, String url, String body, String type, String bearer) throws Raw {
                    calls++;
                    if (offline) throw new Raw(0, "no internet");
                    if (full && url.endsWith(":commit")) throw new Raw(429, "{\"error\":{\"status\":\"RESOURCE_EXHAUSTED\"}}");
                    if (during != null && url.endsWith(":commit")) {
                        Runnable r = during;
                        during = null;
                        r.run();
                    }
                    String r = super.send(method, url, body, type, bearer);
                    if (loseAnswer && url.endsWith(":commit")) {
                        loseAnswer = false;
                        throw new Raw(0, "answer lost");
                    }
                    return r;
                }
            };
            cloud.project = base.project;
            cloud.dataBase = base.dataBase;
            cloud.authBase = base.authBase;
            cloud.tokenBase = base.tokenBase;
            cloud.signIn(email, "secret1");
            acc.signedIn(cloud);
            here();
        }

        /** Everything typed from now on happens on this phone. */
        Phone here() {
            Sync.acc = acc;
            return this;
        }

        SQLiteDatabase sql() {
            return db.getWritableDatabase();
        }

        Connect.Plan plan() throws Exception {
            here();
            return Connect.plan(sql(), cloud, "d1", "Test Motors");
        }

        Phone join() throws Exception {
            Connect.combine(sql(), plan());
            return linked();
        }

        Phone linked() throws Exception {
            here();
            acc.link("d1", "Test Motors");
            engine = new SyncEngine(sql(), cloud, acc, photos, new SyncEngine.SettingsSaver() {
                @Override
                public void save(JSONObject dealer) {
                    new Prefs(c).fromDealer(dealer);
                }
            });
            engine.page = 3; // small pages, so paging is tested too
            engine.carPage = 2;
            engine.run(true);
            return this;
        }

        Phone sync() throws Exception {
            here();
            engine.run(false);
            return this;
        }

        int waiting() {
            return SyncStore.waiting(sql());
        }

        Db.Vehicle car(String vin) {
            List<Db.Vehicle> l = db.vehicles("vin=?", new String[]{vin}, null);
            return l.isEmpty() ? null : l.get(0);
        }

        String problem(String table) {
            return Db.text(sql(), "SELECT problem FROM " + table + " WHERE problem IS NOT NULL");
        }
    }

    @Before
    public void setUp() throws Exception {
        fake = FakeCloud.get();
        Assume.assumeTrue("The Firestore emulator isn't on this machine", fake != null);
        fake.clear();
        fake.person("owner@test.example", "secret1", "u-owner", "Olive Owner");
        fake.person("sales@test.example", "secret1", "u-sales", "Sam Sales");
        fake.person("other@test.example", "secret1", "u-other", "Otto Other");
        admin = fake.admin();
        web("dealers/d1", new JSONObject().put("name", "Test Motors").put("ownerUid", "u-owner").put("docFee", 175).put("taxRate", 6.25).put("invTaxRate", 0.2077)
                .put("license", "P999999").put("fees", new JSONObject().put("title_fee", 28).put("reg_fee", 60.5)));
        web("dealers/d1/members/u-owner", new JSONObject().put("uid", "u-owner").put("dealerId", "d1").put("role", "owner").put("name", "Olive Owner"));
        web("dealers/d1/members/u-sales", new JSONObject().put("uid", "u-sales").put("dealerId", "d1").put("role", "sales").put("name", "Sam Sales"));
        web("dealers/d2", new JSONObject().put("name", "Other Cars").put("ownerUid", "u-other"));
        web("dealers/d2/members/u-other", new JSONObject().put("uid", "u-other").put("dealerId", "d2").put("role", "owner").put("name", "Otto Other"));
        web("dealers/d2/vehicles/secret", new JSONObject().put("vin", "OTHERDEALERSCAR01").put("price", 1));
    }

    @After
    public void tearDown() {
        Sync.acc = null;
        for (Db d : opened) d.close();
    }

    /** What the website does when someone saves there: only the changed fields, with the server's time. */
    private void web(String path, JSONObject fields) throws Exception {
        boolean record = path.matches("dealers/[^/]+/(vehicles|customers|deals|notes)/.*");
        if (record && !fields.has("updated")) fields.put("updated", System.currentTimeMillis());
        if (record) fields.put("updated_by", "Wendy Web");
        admin.commit(Cloud.Write.change(path, fields, null, record));
    }

    private JSONObject onWeb(String path) throws Exception {
        Cloud.Doc d = admin.get("dealers/d1/" + path);
        return d == null ? null : d.data;
    }

    private JSONObject onlyOne(String collection) throws Exception {
        List<Cloud.Doc> l = admin.page("dealers/d1/" + collection, 50, new String[]{""});
        assertEquals(collection, 1, l.size());
        return l.get(0).data.put("_id", l.get(0).id);
    }

    private static Db.Vehicle car(String vin, String make, double price) {
        Db.Vehicle v = new Db.Vehicle();
        v.vin = vin;
        v.make = make;
        v.price = price;
        v.year = 2019;
        v.acquired = "2026-12-01";
        return v;
    }

    private static Db.Customer person(String first, String last, String phone) {
        Db.Customer c = new Db.Customer();
        c.first = first;
        c.last = last;
        c.phone = phone;
        return c;
    }

    // ---------- Everyday sharing ----------

    @Test
    public void phoneRecordsReachTheWebsiteAndAnotherPhone() throws Exception {
        Phone a = new Phone("owner@test.example").join();
        Db.Vehicle v = car("1HGCM82633A004352", "Honda", 9950.5);
        a.db.save(v);
        Db.Customer c = person("Ana", "Lopez", "210-555-0101");
        a.db.save(c);
        Db.Deal d = new Db.Deal();
        d.customerId = c.id;
        d.vehicleId = v.id;
        d.type = "bhph";
        d.price = 9950.5;
        d.set("reg_fee", 78.25);
        d.set("salesperson", "Sam");
        a.db.save(d);
        a.db.addNote(c.id, "Called about the Honda");
        assertEquals(4, a.waiting());
        a.sync();
        assertEquals(0, a.waiting());

        JSONObject wv = onlyOne("vehicles"), wd = onlyOne("deals"), wc = onlyOne("customers"), wn = onlyOne("notes");
        assertEquals("Honda", wv.getString("make"));
        assertEquals(9950.5, wv.getDouble("price"), 0);
        assertNotNull(wv.optJSONObject("rev"));
        assertEquals("Olive Owner", wv.getString("updated_by"));
        assertEquals(wv.getString("_id"), wd.getString("vehicle_id"));
        assertEquals(wc.getString("_id"), wd.getString("customer_id"));
        assertEquals(78.25, wd.getDouble("reg_fee"), 0);
        assertEquals(wc.getString("_id"), wn.getString("customer_id"));
        assertEquals("Olive Owner", wn.getString("by"));

        Phone b = new Phone("sales@test.example").join();
        assertEquals(1, b.db.allVehicles().size());
        Db.Deal bd = b.db.allDeals().get(0);
        assertEquals("Honda", b.db.vehicle(bd.vehicleId).make);
        assertEquals("Ana", b.db.customer(bd.customerId).first);
        assertEquals(78.25, bd.num("reg_fee"), 0);
        assertEquals("Sam", bd.get("salesperson"));
        assertEquals("Called about the Honda", b.db.notes(bd.customerId).get(0).text);
        assertEquals(0, b.waiting());
        // The website's activity list shows who did what.
        assertTrue(admin.page("dealers/d1/activity", 50, new String[]{""}).size() >= 3);
    }

    @Test
    public void websiteFieldsThePhoneDoesNotKnowAreNeverTouched() throws Exception {
        web("dealers/d1/vehicles/v1", new JSONObject().put("vin", "5YJ3E1EA7KF317000").put("make", "Tesla").put("price", 20000).put("cost", 15000)
                .put("special_price", 19500).put("future_field", new JSONObject().put("a", new JSONArray().put(1).put("two"))).put("created", new JSONObject().put("__time", "2026-12-01T10:00:00Z")));
        Phone a = new Phone("owner@test.example").join();
        Db.Vehicle v = a.car("5YJ3E1EA7KF317000");
        assertEquals("19500", v.get("special_price"));
        v.price = 21000;
        a.db.save(v);
        a.sync();
        JSONObject w = onWeb("vehicles/v1");
        assertEquals(21000, w.getInt("price"));
        assertEquals(19500, w.getInt("special_price"));
        assertEquals("two", w.getJSONObject("future_field").getJSONArray("a").getString(1));
        assertEquals("2026-12-01T10:00:00Z", w.getJSONObject("created").getString("__time"));
        assertFalse("fields nobody filled in aren't added", w.has("trim"));
    }

    @Test
    public void taxTitleAndCompanyDetailsGoBothWays() throws Exception {
        web("dealers/d1/customers/c1", new JSONObject().put("ctype", "business").put("company", "Example Autos Inc").put("ein", "00-0000000").put("gdn", "P000000"));
        web("dealers/d1/vehicles/v1", new JSONObject().put("make", "Tesla").put("source", "repo").put("price", 10000));
        web("dealers/d1/deals/x1", new JSONObject().put("deal_no", "7").put("customer_id", "c1").put("vehicle_id", "v1").put("type", "finance").put("stage", "sold").put("price", 10000)
                .put("tax_rate", 6.25).put("inv_tax_rate", 0.2).put("tax_status", "out_of_state").put("vit_type", "FL").put("title_county", "Bexar").put("title_filed", "2026-12-20")
                .put("note_sold", "2026-12-21").put("lender_address", "1 Bank St").put("trade_desc", "0").put("trade_year", 0));
        Phone a = new Phone("owner@test.example").join();
        Db.Deal d = a.db.allDeals().get(0);
        String[][] same = {{"tax_status", "out_of_state"}, {"vit_type", "FL"}, {"title_county", "Bexar"}, {"title_filed", "2026-12-20"}, {"note_sold", "2026-12-21"}, {"lender_address", "1 Bank St"}};
        for (String[] f : same) assertEquals(f[0], f[1], d.get(f[0]));
        assertEquals("00-0000000", a.db.customer(d.customerId).get("ein"));
        assertEquals("P000000", a.db.customer(d.customerId).get("gdn"));
        assertEquals("repo", a.db.vehicle(d.vehicleId).get("source"));
        assertEquals("no Texas tax on a car leaving Texas", 10000, Finance.desk(Finance.input(d)).totalSalePrice, 0);
        d.set("tax_status", "");
        d.set("title_filed", "2026-12-22");
        a.db.save(d);
        // Someone changes the price on the website meanwhile: the totals are worked out again with both changes.
        web("dealers/d1/deals/x1", new JSONObject().put("price", 11000));
        a.sync();
        JSONObject w = onWeb("deals/x1");
        assertEquals("", w.getString("tax_status"));
        assertEquals("2026-12-22", w.getString("title_filed"));
        for (String[] f : same) if (!f[0].equals("tax_status") && !f[0].equals("title_filed")) assertEquals(f[0], f[1], w.getString(f[0]));
        assertEquals("tax is back, fleet still has no inventory tax", 11687.5, w.getDouble("amount_financed"), 0);
        assertEquals(0, a.waiting());
    }

    @Test
    public void bothSidesChangeTheSameCarAtOnce() throws Exception {
        web("dealers/d1/vehicles/v1", new JSONObject().put("vin", "5YJ3E1EA7KF317000").put("make", "Tesla").put("price", 20000).put("miles", 10).put("notes", "old").put("updated", 1000));
        Phone a = new Phone("owner@test.example").join(), b = new Phone("sales@test.example").join();

        a.here();
        Db.Vehicle va = a.car("5YJ3E1EA7KF317000");
        va.price = 18000;
        a.db.save(va);
        b.here();
        Db.Vehicle vb = b.car("5YJ3E1EA7KF317000");
        vb.miles = 45000;
        b.db.save(vb);
        web("dealers/d1/vehicles/v1", new JSONObject().put("notes", "from the website"));

        a.sync();
        b.sync();
        a.sync();
        JSONObject w = onWeb("vehicles/v1");
        assertEquals(18000, w.getInt("price"));
        assertEquals(45000, w.getInt("miles"));
        assertEquals("from the website", w.getString("notes"));
        for (Phone p : new Phone[]{a, b}) {
            Db.Vehicle v = p.car("5YJ3E1EA7KF317000");
            assertEquals(18000, v.price, 0);
            assertEquals(45000, v.miles);
            assertEquals("from the website", v.notes);
            assertEquals(0, p.waiting());
        }
    }

    @Test
    public void sameFieldKeepsTheNewerChangeAndSaysSo() throws Exception {
        web("dealers/d1/vehicles/v1", new JSONObject().put("vin", "5YJ3E1EA7KF317000").put("price", 20000).put("updated", 1000));
        Phone a = new Phone("owner@test.example").join();
        Db.Vehicle v = a.car("5YJ3E1EA7KF317000");
        v.price = 18000;
        a.db.save(v);
        Thread.sleep(5);
        web("dealers/d1/vehicles/v1", new JSONObject().put("price", 17500));
        a.sync();
        assertEquals(17500, a.car("5YJ3E1EA7KF317000").price, 0);
        assertEquals(17500, onWeb("vehicles/v1").getInt("price"));
        String log = Db.text(a.sql(), "SELECT text FROM sync_log ORDER BY id DESC LIMIT 1");
        assertTrue(log, log.contains("Wendy Web") && log.contains("price"));

        // The other way round: the phone's change is newer.
        web("dealers/d1/vehicles/v1", new JSONObject().put("price", 16000));
        Thread.sleep(5);
        v = a.car("5YJ3E1EA7KF317000");
        v.price = 16500;
        a.db.save(v);
        a.sync();
        assertEquals(16500, onWeb("vehicles/v1").getInt("price"));
    }

    @Test
    public void aFormLeftOpenDoesNotUndoWhatCameIn() throws Exception {
        web("dealers/d1/vehicles/v1", new JSONObject().put("vin", "5YJ3E1EA7KF317000").put("price", 20000).put("notes", "a").put("key_code", "K1"));
        Phone a = new Phone("owner@test.example").join();
        Db.Vehicle open = a.car("5YJ3E1EA7KF317000");
        web("dealers/d1/vehicles/v1", new JSONObject().put("price", 19000).put("key_code", "K2"));
        a.sync();
        open.notes = "typed here";
        a.db.save(open);
        a.sync();
        JSONObject w = onWeb("vehicles/v1");
        assertEquals(19000, w.getInt("price"));
        assertEquals("K2", w.getString("key_code"));
        assertEquals("typed here", w.getString("notes"));
    }

    @Test
    public void twoPeopleChangeDifferentNumbersOnADeal() throws Exception {
        web("dealers/d1/customers/c1", new JSONObject().put("first", "Ana"));
        web("dealers/d1/vehicles/v1", new JSONObject().put("vin", "5YJ3E1EA7KF317000"));
        web("dealers/d1/deals/x1", new JSONObject().put("deal_no", "101").put("customer_id", "c1").put("vehicle_id", "v1").put("type", "bhph").put("price", 10000)
                .put("tax_rate", 6.25).put("apr", 18).put("term", 24).put("frequency", "monthly").put("payment", 1).put("amount_financed", 1).put("total_sale_price", 1).put("updated", 1000));
        Phone a = new Phone("owner@test.example").join();
        Db.Deal d = a.db.allDeals().get(0);
        d.cashDown = 1500;
        a.db.save(d);
        web("dealers/d1/deals/x1", new JSONObject().put("price", 11000));
        a.sync();
        JSONObject w = onWeb("deals/x1");
        Finance.Result r = Finance.desk(Finance.input(w));
        assertEquals(1500, w.getInt("cash_down"));
        assertEquals(11000, w.getInt("price"));
        assertEquals(r.payment, w.getDouble("payment"), 0);
        assertEquals(r.amountFinanced, w.getDouble("amount_financed"), 0);
        assertEquals(10187.5, r.amountFinanced, 0);
    }

    // ---------- No internet ----------

    @Test
    public void worksOfflineAndCatchesUp() throws Exception {
        Phone a = new Phone("owner@test.example").join();
        a.offline = true;
        a.db.save(car("1HGCM82633A004352", "Honda", 9000));
        a.db.save(person("Ana", "Lopez", "2105550101"));
        try {
            a.sync();
            fail("should have been offline");
        } catch (Cloud.Err e) {
            assertEquals(Cloud.Err.OFFLINE, e.kind);
            assertEquals("Waiting for internet · 2 changes to send", Sync.line(false, e, false, a.waiting(), 0));
        }
        a.offline = false;
        a.sync();
        assertEquals("Up to date", Sync.line(false, null, false, a.waiting(), 0));
        assertEquals("Honda", onlyOne("vehicles").getString("make"));
        assertEquals("Ana", onlyOne("customers").getString("first"));
    }

    @Test
    public void aLostAnswerDoesNotMakeASecondCopy() throws Exception {
        Phone a = new Phone("owner@test.example").join();
        a.db.save(car("1HGCM82633A004352", "Honda", 9000));
        a.loseAnswer = true;
        try {
            a.sync();
            fail("the answer was lost");
        } catch (Cloud.Err e) {
            assertEquals(Cloud.Err.OFFLINE, e.kind);
        }
        assertEquals(1, a.waiting());
        a.sync();
        assertEquals(0, a.waiting());
        onlyOne("vehicles");
        assertEquals("", Db.text(a.sql(), "SELECT text FROM sync_log"));

        Db.Vehicle v = a.car("1HGCM82633A004352");
        v.price = 8000;
        a.db.save(v);
        a.loseAnswer = true;
        try {
            a.sync();
            fail("the answer was lost");
        } catch (Cloud.Err ignored) {
        }
        a.sync();
        assertEquals(8000, onlyOne("vehicles").getInt("price"));
        assertEquals(0, a.waiting());
    }

    @Test
    public void quietRunsAskTheWebsiteForAlmostNothing() throws Exception {
        for (int i = 0; i < 7; i++) web("dealers/d1/customers/c" + i, new JSONObject().put("first", "P" + i));
        Phone a = new Phone("owner@test.example").join();
        assertEquals(7, a.db.allCustomers().size());
        a.sync();
        a.calls = 0;
        a.sync();
        // Pages of 3 in this test, so the seven just-written customers take a few calls. Real pages hold 300.
        assertTrue("calls: " + a.calls, a.calls <= 7);
        assertFalse(a.engine.changed && a.waiting() > 0);
    }

    @Test
    public void typingWhileItSendsIsNotLost() throws Exception {
        web("dealers/d1/vehicles/v1", new JSONObject().put("vin", "5YJ3E1EA7KF317000").put("price", 20000).put("notes", "old"));
        final Phone a = new Phone("owner@test.example").join();
        Db.Vehicle v = a.car("5YJ3E1EA7KF317000");
        v.price = 19000;
        a.db.save(v);
        a.during = new Runnable() {
            @Override
            public void run() {
                Db.Vehicle w = a.car("5YJ3E1EA7KF317000");
                w.notes = "typed meanwhile";
                a.db.save(w);
            }
        };
        a.sync();
        assertEquals("the second change still waits", 1, a.waiting());
        assertEquals("typed meanwhile", a.car("5YJ3E1EA7KF317000").notes);
        a.sync();
        assertEquals(0, a.waiting());
        JSONObject w = onWeb("vehicles/v1");
        assertEquals(19000, w.getInt("price"));
        assertEquals("typed meanwhile", w.getString("notes"));
    }

    @Test
    public void theFreeDailyLimitKeepsChangesOnThePhone() throws Exception {
        Phone a = new Phone("owner@test.example").join();
        a.db.save(car("1HGCM82633A004352", "Honda", 9000));
        a.full = true;
        try {
            a.sync();
            fail("the limit was reached");
        } catch (Cloud.Err e) {
            assertEquals(Cloud.Err.BUSY, e.kind);
            assertTrue(e.getMessage(), e.getMessage().contains("daily limit"));
        }
        assertEquals(1, a.waiting());
        a.full = false;
        a.sync();
        onlyOne("vehicles");
    }

    // ---------- Deleting ----------

    @Test
    public void deletesTravelBothWaysAndCanBeUndone() throws Exception {
        web("dealers/d1/vehicles/v1", new JSONObject().put("vin", "5YJ3E1EA7KF317000").put("price", 1));
        web("dealers/d1/vehicles/v2", new JSONObject().put("vin", "1HGCM82633A004352").put("price", 1));
        Phone a = new Phone("owner@test.example").join();
        a.db.deleteVehicle(a.car("5YJ3E1EA7KF317000").id);
        assertEquals(1, a.db.allVehicles().size());
        a.sync();
        JSONObject w = onWeb("vehicles/v1");
        assertTrue(w.getLong("deleted") > 0);
        assertEquals("Olive Owner", w.getString("deleted_by"));
        assertEquals("the rest of the record is still there", 1, w.getInt("price"));

        web("dealers/d1/vehicles/v2", new JSONObject().put("deleted", System.currentTimeMillis()).put("deleted_by", "Wendy Web"));
        a.sync();
        assertEquals(0, a.db.allVehicles().size());
        web("dealers/d1/vehicles/v1", new JSONObject().put("deleted", 0).put("deleted_by", ""));
        a.sync();
        assertNotNull(a.car("5YJ3E1EA7KF317000"));
    }

    @Test
    public void recordsErasedForGoodOnTheWebsiteDisappear() throws Exception {
        web("dealers/d1/vehicles/v1", new JSONObject().put("vin", "5YJ3E1EA7KF317000").put("price", 1));
        Phone a = new Phone("owner@test.example").join();
        admin.commit(Cloud.Write.delete("dealers/d1/vehicles/v1"));
        a.here();
        a.engine.run(true);
        assertEquals(0, a.db.allVehicles().size());
        assertEquals("nothing is sent back", null, onWeb("vehicles/v1"));
    }

    @Test
    public void savingACarErasedOnTheWebsiteDoesNotBringItBack() throws Exception {
        web("dealers/d1/vehicles/v1", new JSONObject().put("vin", "5YJ3E1EA7KF317000").put("price", 1));
        Phone a = new Phone("owner@test.example").join();
        Db.Vehicle v = a.car("5YJ3E1EA7KF317000");
        admin.commit(Cloud.Write.delete("dealers/d1/vehicles/v1"));
        v.price = 5;
        a.db.save(v);
        a.sync();
        assertEquals(0, a.waiting());
        assertEquals(null, onWeb("vehicles/v1"));
        assertTrue(Db.text(a.sql(), "SELECT text FROM sync_log").contains("for good"));
    }

    // ---------- Staff rights ----------

    @Test
    public void aRefusedChangeIsExplainedAndDoesNotBlockTheRest() throws Exception {
        web("dealers/d1/vehicles/v1", new JSONObject().put("vin", "5YJ3E1EA7KF317000").put("price", 1));
        Phone b = new Phone("sales@test.example").join();
        b.db.deleteVehicle(b.car("5YJ3E1EA7KF317000").id);
        b.db.save(person("Ana", "Lopez", "2105550101"));
        b.sync();
        assertEquals("Ana", onlyOne("customers").getString("first"));
        String rules = new String(java.nio.file.Files.readAllBytes(new java.io.File(System.getProperty("rules", "/none")).exists()
                ? new java.io.File(System.getProperty("rules")).toPath() : java.nio.file.Paths.get(System.getProperty("repo", ".."), "firestore.rules")), "UTF-8");
        Assume.assumeTrue("These rules let sales staff delete", rules.contains("deleteOk"));
        assertEquals("Only a manager can delete this.", b.problem("vehicles"));
        assertEquals("1 change needs your attention", Sync.line(false, null, false, b.waiting(), SyncStore.stuck(b.sql())));
        b.engine.useWebsite("vehicles", Long.parseLong(Db.text(b.sql(), "SELECT id FROM vehicles")));
        assertEquals(0, SyncStore.stuck(b.sql()));
        assertNotNull(b.car("5YJ3E1EA7KF317000"));
    }

    @Test
    public void someoneTakenOffTheDealershipIsTold() throws Exception {
        web("dealers/d1/vehicles/v1", new JSONObject().put("vin", "5YJ3E1EA7KF317000").put("price", 1));
        Phone b = new Phone("sales@test.example").join();
        admin.commit(Cloud.Write.delete("dealers/d1/members/u-sales"));
        try {
            b.sync();
            fail("no longer a member");
        } catch (Cloud.Err e) {
            assertTrue(e.getMessage(), e.getMessage().startsWith("You no longer have access to Test Motors."));
        }
        assertTrue(b.acc.removed());
        assertEquals("nothing was erased", 1, b.db.allVehicles().size());
    }

    @Test
    public void anotherDealershipStaysPrivate() throws Exception {
        Phone o = new Phone("other@test.example");
        try {
            o.plan();
            Connect.Plan p = Connect.plan(o.sql(), o.cloud, "d1", "x");
            o.linked();
            fail("saw another dealership: " + p.text());
        } catch (Cloud.Err e) {
            assertEquals(Cloud.Err.DENIED, e.kind);
        }
        assertEquals(1, o.cloud.memberships().size());
        assertEquals("dealers/d2/members/u-other", o.cloud.memberships().get(0).path);
    }

    @Test
    public void signInMessagesArePlain() throws Exception {
        Cloud c = fake.connection();
        try {
            c.signIn("owner@test.example", "wrong");
            fail();
        } catch (Cloud.Err e) {
            assertEquals(Cloud.Err.SIGN_IN, e.kind);
            assertTrue(e.getMessage().startsWith("That email and password don't match."));
        }
        Phone a = new Phone("owner@test.example").join();
        // A new start of the app reads the locked sign-in back.
        Cloud again = fake.connection();
        a.acc.into(again);
        assertNotNull(again.get("dealers/d1"));
        String raw = a.c.getSharedPreferences("phone1", Context.MODE_PRIVATE).getAll().toString();
        assertFalse(raw, raw.contains("r:owner@"));
        fake.ended.add("owner@test.example");
        Cloud over = fake.connection();
        a.acc.into(over);
        try {
            over.get("dealers/d1");
            fail();
        } catch (Cloud.Err e) {
            assertEquals("Your sign-in has ended. Sign in again to keep this phone up to date.", e.getMessage());
        }
    }

    @Test
    public void dealershipSettingsComeDown() throws Exception {
        Phone a = new Phone("owner@test.example").join();
        Prefs p = new Prefs(a.c);
        assertEquals("Test Motors", p.dealerName());
        assertEquals(175, p.docFee(), 0);
        assertEquals(0.2077, p.invTaxRate(), 1e-9);
        assertEquals("P999999", p.license());
        assertEquals(60.5, p.fees().getDouble("reg_fee"), 0);
        assertEquals("owner", a.acc.role());
        assertEquals("Olive Owner", a.acc.who());
    }

    // ---------- First connect ----------

    @Test
    public void firstConnectCombinesWhatIsTheSameAndLosesNothing() throws Exception {
        web("dealers/d1/vehicles/v1", new JSONObject().put("vin", "1HGCM82633A004352").put("make", "Honda").put("price", 9500).put("special_price", 9000).put("cost", 0).put("updated", 5000));
        web("dealers/d1/vehicles/v2", new JSONObject().put("vin", "WEBONLYCAR0000001").put("make", "Ford"));
        web("dealers/d1/customers/c1", new JSONObject().put("first", "Ana").put("last", "Lopez").put("dl_number", "12345678").put("dl_state", "TX").put("county", "Bexar"));
        web("dealers/d1/customers/c2", new JSONObject().put("first", "Ben").put("last", "King").put("phone", "(210) 555-0102"));
        web("dealers/d1/customers/c3", new JSONObject().put("first", "Ben").put("last", "King").put("phone", "210-555-0999"));
        web("dealers/d1/deals/x1", new JSONObject().put("deal_no", "1001").put("customer_id", "c1").put("vehicle_id", "v1").put("salesperson", "Wendy"));
        web("dealers/d1/deals/x2", new JSONObject().put("deal_no", "1002").put("customer_id", "c3").put("vehicle_id", "v2"));

        Phone a = new Phone("owner@test.example");
        Db.Vehicle v = car("1HGCM82633A004352", "Honda", 9950);
        v.cost = 7000;
        a.db.save(v);
        a.db.save(car("PHONEONLYCAR00001", "Kia", 5000));
        Db.Customer ana = person("Ana", "Lopez-Garcia", "2105550101");
        ana.dlNumber = "1234-5678";
        ana.dlState = "TX";
        a.db.save(ana);
        a.db.save(person("ben", "king", "1 210 555 0102"));
        a.db.save(person("Ben", "King", ""));
        Db.Deal d = new Db.Deal();
        d.dealNo = "1001";
        d.customerId = ana.id;
        d.vehicleId = v.id;
        d.notes = "phone note";
        a.db.save(d);
        Db.Deal d2 = new Db.Deal();
        d2.dealNo = "1002";
        d2.customerId = ana.id;
        d2.vehicleId = a.car("PHONEONLYCAR00001").id;
        a.db.save(d2);
        a.db.addNote(ana.id, "Wants a Honda");

        Connect.Plan p = a.plan();
        String t = p.text();
        assertEquals(t, 1, p.same("vehicles"));
        assertEquals(t, 2, p.same("customers"));
        assertEquals(t, 1, p.same("deals"));
        assertTrue(t, t.contains("Cars: 1 on both, combined into one each; 1 only on this phone, added to the website; 1 only on the website, added to this phone."));
        assertTrue(t, t.contains("2019 Honda (VIN ending 004352)"));
        assertTrue(t, t.contains("Deal #1001"));
        assertTrue(t, t.contains("Deal numbers used for different deals on the phone and the website: #1002"));
        // Planning alone sends nothing.
        assertEquals(2, admin.page("dealers/d1/vehicles", 50, new String[]{""}).size());

        Connect.combine(a.sql(), p);
        a.linked();
        assertEquals(0, a.waiting());
        assertEquals(3, a.db.allVehicles().size());
        assertEquals(4, a.db.allCustomers().size());
        assertEquals(3, a.db.allDeals().size());
        JSONObject w = onWeb("vehicles/v1");
        assertEquals("the phone's newer price", 9950, w.getInt("price"));
        assertEquals("the phone's cost fills the empty one", 7000, w.getInt("cost"));
        assertEquals("website-only field stays", 9000, w.getInt("special_price"));
        assertEquals("9000", a.car("1HGCM82633A004352").get("special_price"));
        assertEquals("Bexar", onWeb("customers/c1").getString("county"));
        assertEquals("2105550101", onWeb("customers/c1").getString("phone"));
        assertEquals("Wendy", onWeb("deals/x1").getString("salesperson"));
        assertEquals("phone note", onWeb("deals/x1").getString("notes"));
        assertEquals(3, admin.page("dealers/d1/vehicles", 50, new String[]{""}).size());
        assertEquals("c1", onlyOne("notes").getString("customer_id"));

        // Signing out and in again changes nothing.
        a.acc.signOut();
        Db.Vehicle off = a.car("1HGCM82633A004352");
        off.price = 9900;
        a.db.save(off);
        a.linked();
        assertEquals(9900, onWeb("vehicles/v1").getInt("price"));
        assertEquals(3, admin.page("dealers/d1/vehicles", 50, new String[]{""}).size());
    }

    @Test
    public void aCarThatCameBackIsNotTheSameCar() throws Exception {
        web("dealers/d1/vehicles/v1", new JSONObject().put("vin", "1HGCM82633A004352").put("status", "sold").put("sold_date", "2026-05-01").put("acquired", "2026-01-01"));
        Phone a = new Phone("owner@test.example");
        a.db.save(car("1HGCM82633A004352", "Honda", 9950));
        assertEquals(0, a.plan().same("vehicles"));
        a.join();
        assertEquals(2, a.db.allVehicles().size());
    }

    // ---------- Photos ----------

    @Test
    public void photosGoUpAndComeDownOnDemand() throws Exception {
        web("dealers/d1/vehicles/v1", new JSONObject().put("vin", "5YJ3E1EA7KF317000").put("price", 1).put("photos", new JSONArray().put(new JSONObject().put("id", "webphoto1").put("thumb", "small-1"))));
        web("dealers/d1/photos/webphoto1", new JSONObject().put("carId", "v1").put("data", "data:full-1"));
        Phone a = new Phone("owner@test.example").join();
        Db.Vehicle v = a.car("5YJ3E1EA7KF317000");
        assertEquals("c_webphoto1.jpg", v.photos);
        assertFalse("only the small copy so far", a.photos.has("c_webphoto1.jpg"));
        assertTrue(a.engine.fetchPhoto("c_webphoto1.jpg"));
        assertEquals("data:full-1", a.photos.files.get("c_webphoto1.jpg"));

        a.photos.files.put("p_1.jpg", "data:phone-1");
        a.db.setPhotos(v.id, "c_webphoto1.jpg,p_1.jpg");
        a.sync();
        JSONArray list = onWeb("vehicles/v1").getJSONArray("photos");
        assertEquals(2, list.length());
        assertEquals("small-1", list.getJSONObject(0).getString("thumb"));
        String id = list.getJSONObject(1).getString("id");
        assertEquals("data:phone-1", onWeb("photos/" + id).getString("data"));
        assertEquals("v1", onWeb("photos/" + id).getString("carId"));

        // Another phone adds one while this one removes one: both happen.
        Phone b = new Phone("sales@test.example").join();
        Db.Vehicle bv = b.car("5YJ3E1EA7KF317000");
        b.photos.files.put("p_9.jpg", "data:phone-9");
        b.db.setPhotos(bv.id, bv.photos + ",p_9.jpg");
        b.sync();
        a.here();
        a.db.setPhotos(v.id, "p_1.jpg");
        a.sync();
        list = onWeb("vehicles/v1").getJSONArray("photos");
        assertEquals(list.toString(), 2, list.length());
        assertEquals(id, list.getJSONObject(0).getString("id"));
        assertEquals("the removed photo's file is gone too", null, onWeb("photos/webphoto1"));
        b.sync();
        assertEquals(2, Photos.list(b.car("5YJ3E1EA7KF317000").photos).size());
        assertEquals(0, b.waiting());
    }

    /** A deal's own PDFs go to the website's private records in parts, come down on another phone, and go when nothing uses them. */
    @Test
    public void aDealsPdfsGoUpAndComeDown() throws Exception {
        Phone a = new Phone("owner@test.example").join(), b = new Phone("sales@test.example").join();
        a.here();
        Db.Deal d = new Db.Deal();
        d.dealNo = "77";
        byte[] pdf = new byte[Papers.PART + 1000];
        new java.util.Random(5).nextBytes(pdf);
        a.photos.papers.put("fileA", pdf);
        JSONObject line = new JSONObject().put("id", "fileA").put("name", "bill.pdf").put("pages", 1).put("parts", 2);
        d.set("papers", new JSONObject().put("own_bos", line));
        a.db.save(d);
        a.loseAnswer = true; // the first part arrives, its answer doesn't
        try {
            a.sync();
        } catch (Cloud.Err ignored) {
        }
        a.sync();
        assertEquals(0, a.waiting());
        JSONObject deal = onlyOne("deals"), part = onWeb("photos/fileA_1");
        assertEquals("bill.pdf", deal.getJSONObject("papers").getJSONObject("own_bos").getString("name"));
        assertTrue(part.getString("carId").startsWith("deal:") && part.getInt("part") == 1);

        b.sync();
        b.here();
        Db.Deal there = b.db.allDeals().get(0);
        assertEquals("bill.pdf", Papers.of(there, Docs.OWN_BOS).getString("name"));
        assertTrue(b.engine.fetchPaper("fileA", 2));
        org.junit.Assert.assertArrayEquals(pdf, b.photos.papers.get("fileA"));
        assertTrue("one that isn't there says so", !b.engine.fetchPaper("nothing", 1));

        // Each side fills another spot at the same time: both stay.
        b.photos.papers.put("fileB", new byte[]{1, 2, 3});
        there.set("papers", new JSONObject(there.more.getJSONObject("papers").toString()).put("own_odo", new JSONObject().put("id", "fileB").put("name", "odo.pdf").put("parts", 1)));
        b.db.save(there);
        a.here();
        d = a.db.allDeals().get(0);
        a.photos.papers.put("fileC", new byte[]{4});
        d.set("papers", new JSONObject(d.more.getJSONObject("papers").toString()).put("own_mvpa", new JSONObject().put("id", "fileC").put("name", "buy.pdf").put("parts", 1)));
        a.db.save(d);
        b.sync();
        a.sync();
        JSONObject all = onlyOne("deals").getJSONObject("papers");
        assertTrue(all.toString(), all.has("own_bos") && all.has("own_odo") && all.has("own_mvpa"));

        // Taken out again: the file leaves the website too.
        a.here();
        d = a.db.allDeals().get(0);
        d.set("papers", new JSONObject(d.more.getJSONObject("papers").toString()).put("own_bos", JSONObject.NULL));
        a.db.save(d);
        a.sync();
        assertTrue(onWeb("photos/fileA_0") == null && onWeb("photos/fileA_1") == null && onWeb("photos/fileB_0") != null);
    }

    @Test
    public void thePublicWebsiteFollowsThePhone() throws Exception {
        web("dealers/d1", new JSONObject().put("slug", "test-motors").put("addons", new JSONObject().put("website", true)));
        web("sites/test-motors", new JSONObject().put("dealerId", "d1").put("enabled", true));
        Phone a = new Phone("owner@test.example").join();
        Db.Vehicle v = car("1HGCM82633A004352", "Honda", 9000);
        v.cost = 4321;
        v.photos = "p_1.jpg";
        a.photos.files.put("p_1.jpg", "data:phone-1");
        a.db.save(v);
        a.sync();
        List<Cloud.Doc> cars = admin.page("sites/test-motors/cars", 10, new String[]{""});
        assertEquals(1, cars.size());
        JSONObject pub = cars.get(0).data;
        assertEquals(9000, pub.getInt("price"));
        assertEquals("cover-data:phone-1", pub.getString("cover"));
        assertFalse("what the car cost stays private", pub.toString().contains("4321"));
        assertEquals(1, admin.page("sites/test-motors/photos", 10, new String[]{""}).size());
        v = a.car("1HGCM82633A004352");
        v.status = "sold";
        a.db.save(v);
        a.sync();
        assertEquals(0, admin.page("sites/test-motors/cars", 10, new String[]{""}).size());
        assertEquals(0, admin.page("sites/test-motors/photos", 10, new String[]{""}).size());
    }
}
