package com.alzu.dealer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Payments, expenses, tax periods and settings saved by the website's pages inside the app: on the phone, and shared. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, application = android.app.Application.class)
public class MoneyTest {
    private final Context c = RuntimeEnvironment.getApplication();
    private final List<Db> opened = new ArrayList<>();
    private int phones;

    @Before
    public void setUp() {
        c.getSharedPreferences("dealer_settings", 0).edit().clear().commit();
        Sync.acc = null;
    }

    @After
    public void tearDown() {
        Sync.acc = null;
        for (Db d : opened) d.close();
    }

    private Db phone() {
        String n = "money" + (++phones) + ".db";
        c.deleteDatabase(n);
        Db d = new Db(c, n);
        opened.add(d);
        return d;
    }

    private static JSONObject one(Site s, String table, String id) throws Exception {
        JSONArray a = new JSONArray(s.rows(table));
        for (int i = 0; i < a.length(); i++) if (a.getJSONArray(i).getString(0).equals(id)) return a.getJSONArray(i).getJSONObject(1);
        return null;
    }

    private static String save(Site s, String table, String id, String mode, String json) throws Exception {
        JSONObject r = new JSONObject(s.save(table, id, mode, json));
        assertFalse(r.toString(), r.has("code"));
        return r.getString("id");
    }

    private Db.Deal sale(Db db, String type) {
        Db.Customer b = new Db.Customer();
        b.first = "Ana";
        b.last = "Lopez";
        b.phone = "210-555-0111";
        db.save(b);
        Db.Vehicle v = new Db.Vehicle();
        v.make = "Mini";
        v.vin = "WMWXP7C55K2A12345";
        v.price = 9000;
        db.save(v);
        Db.Deal d = new Db.Deal();
        d.type = type;
        d.stage = "sold";
        d.date = Fmt.today();
        d.dealNo = "101";
        d.price = 9000;
        d.customerId = b.id;
        d.vehicleId = v.id;
        db.save(d);
        return d;
    }

    @Test
    public void moneyIsKeptOnAPhoneThatIsNotConnected() throws Exception {
        Db db = phone();
        Site s = new Site(c, db);
        Db.Deal d = sale(db, "cash");
        String deal = s.name("deals", d.id);
        assertEquals("p" + d.id, deal);
        String pay = save(s, "payments", "", "set", "{\"deal_id\":\"" + deal + "\",\"customer_id\":\"p" + d.customerId + "\",\"date\":\"2026-12-01\",\"amount\":9000,\"kind\":\"full\",\"method\":\"cash\",\"late_fee\":0,\"by\":\"Phone app\",\"rev\":0}");
        assertEquals(deal, one(s, "payments", pay).getString("deal_id"));
        assertEquals(9000, db.payments(d.id).get(0).getDouble("amount"), 0);
        save(s, "payments", pay, "merge", "{\"void\":true,\"void_reason\":\"Typed wrong\"}");
        assertTrue(one(s, "payments", pay).getBoolean("void"));
        assertEquals("cash", one(s, "payments", pay).getString("method"));

        // A period keeps its own name; closing it again replaces it.
        assertEquals("vit-2026-11", save(s, "taxperiods", "vit-2026-11", "set", "{\"closed\":true,\"total\":12.5,\"title\":\"Inventory tax\"}"));
        save(s, "taxperiods", "vit-2026-11", "merge", "{\"closed\":false}");
        assertEquals(12.5, one(s, "taxperiods", "vit-2026-11").getDouble("total"), 0);
        assertEquals(1, new JSONArray(s.rows("taxperiods")).length());

        // A deleted record is listed as deleted and comes back whole.
        db.deleteVehicle(d.vehicleId);
        assertEquals(0, db.allVehicles().size());
        assertTrue(one(s, "vehicles", "p" + d.vehicleId).getLong("deleted") > 0);
        save(s, "vehicles", "p" + d.vehicleId, "merge", "{\"deleted\":0,\"deleted_by\":\"\"}");
        assertEquals("Mini", db.allVehicles().get(0).make);
        assertEquals("not-found", new JSONObject(s.save("deals", "p999", "update", "{}")).getString("code"));
        assertTrue(s.remote("{\"op\":\"list\",\"path\":\"dealers/phone/members\"}").contains("Connect it in Settings"));

        // The jacket entry a page puts in is the one the deal screen shows, and the other way around.
        save(s, "deals", deal, "update", "{\"jacket.j1\":{\"name\":\"Cash\",\"at\":5,\"items\":[\"cash_bos\"],\"deal\":{\"deal_no\":\"101\"}}}");
        assertEquals("Cash", Jacket.of(db.deal(d.id)).get(0).name);
        save(s, "deals", deal, "update", "{\"jacket.j1\":null}");
        assertEquals(0, Jacket.of(db.deal(d.id)).size());
        assertEquals("nothing else on the deal changed", 9000, db.deal(d.id).price, 0);
    }

    @Test
    public void settingsFromAPageReachTheRestOfTheApp() throws Exception {
        Prefs p = new Prefs(c);
        p.save("Lone Star Motors", 6.25, 150, 33, 18, 60, true);
        Site s = new Site(c, phone());
        JSONObject d = new JSONObject(s.dealer());
        assertEquals("Lone Star Motors", d.getString("name"));
        assertEquals(6.25, d.getDouble("taxRate"), 0);
        assertEquals("{}", s.saveDealer("{\"vit\":{\"2026\":{\"factor\":0.00194164}},\"invTaxRate\":0.194164,\"tax\":{\"bhph\":true},\"addons.website\":true}"));
        d = new JSONObject(s.dealer());
        assertEquals(0.00194164, d.getJSONObject("vit").getJSONObject("2026").getDouble("factor"), 0);
        assertTrue(d.getJSONObject("addons").getBoolean("website") && d.getJSONObject("addons").getBoolean("lenders"));
        assertEquals(0.194164, new Prefs(c).invTaxRate(), 1e-9);
        assertEquals("the app's own settings stay", "Lone Star Motors", new Prefs(c).dealerName());
        assertEquals("no fee lines appear by themselves", 0, new Prefs(c).fees().length());
        assertEquals(18, new Prefs(c).defaultApr(), 0);
        // Changed in the app's Settings: the page sees it.
        p.save("Lone Star Motors", 6.25, 175, 33, 18, 60, true);
        assertEquals(175, new JSONObject(s.dealer()).getDouble("docFee"), 0);
        assertTrue(new JSONObject(s.dealer()).has("vit"));
    }

    @Test
    public void backupCarriesTheMoney() throws Exception {
        Db a = phone();
        Site s = new Site(c, a);
        Db.Deal d = sale(a, "bhph");
        save(s, "payments", "", "set", "{\"deal_id\":\"p" + d.id + "\",\"date\":\"2026-12-01\",\"amount\":300.5,\"kind\":\"down\",\"method\":\"cash\",\"late_fee\":5}");
        save(s, "expenses", "", "set", "{\"date\":\"2026-12-02\",\"amount\":1200,\"category\":\"rent\",\"vendor\":\"Landlord\"}");
        save(s, "taxperiods", "sf-2026-Q3", "set", "{\"closed\":true,\"total\":10}");
        String json = Backup.toJson(a);
        for (String k : new String[]{"cloud_id", "\"base\"", "\"dirty\"", "\"more\""}) assertFalse(k, json.contains(k));
        Db b = phone();
        Backup.restore(b, json);
        Site t = new Site(c, b);
        assertEquals(300.5, b.payments(d.id).get(0).getDouble("amount"), 0);
        assertEquals(5, b.payments(d.id).get(0).getDouble("late_fee"), 0);
        assertEquals("Landlord", new JSONArray(t.rows("expenses")).getJSONArray(0).getJSONObject(1).getString("vendor"));
        assertEquals("sf-2026-Q3", new JSONArray(t.rows("taxperiods")).getJSONArray(0).getString(0));
        assertEquals(json.replaceAll("\"saved\".*", ""), Backup.toJson(b).replaceAll("\"saved\".*", ""));
    }

    @Test
    public void receiptsShowWhatWasRecorded() throws Exception {
        Db db = phone();
        Site s = new Site(c, db);
        Db.Deal d = sale(db, "cash");
        Docs.Data x = new Docs.Data(d, db.vehicle(d.vehicleId), db.customer(d.customerId), new Prefs(c));
        assertEquals(0, Docs.receivedAtSale(x), 0);
        String pay = save(s, "payments", "", "set", "{\"deal_id\":\"p" + d.id + "\",\"date\":\"2026-12-01\",\"amount\":5000,\"kind\":\"part\",\"method\":\"check\"}");
        x.pays = db.payments(d.id);
        assertEquals(5000, Docs.receivedAtSale(x), 0);
        JSONObject e = Jacket.entry(db.getReadableDatabase(), d, new Prefs(c), "Cash", Arrays.asList("cash_bos", "receipt"));
        assertEquals(5000, e.getJSONArray("pays").getJSONObject(0).getDouble("amount"), 0);
        save(s, "payments", pay, "merge", "{\"void\":true}");
        x.pays = db.payments(d.id);
        assertEquals("a voided payment isn't counted", 0, Docs.receivedAtSale(x), 0);
        // On a financed sale only the down payment is money at the sale.
        Db.Deal f = sale(db, "bhph");
        save(s, "payments", "", "set", "{\"deal_id\":\"p" + f.id + "\",\"date\":\"2026-12-01\",\"amount\":1000,\"kind\":\"down\",\"method\":\"cash\"}");
        save(s, "payments", "", "set", "{\"deal_id\":\"p" + f.id + "\",\"date\":\"2026-12-20\",\"amount\":250,\"kind\":\"payment\",\"method\":\"cash\"}");
        x = new Docs.Data(f, null, null, new Prefs(c));
        x.pays = db.payments(f.id);
        assertEquals(1000, Docs.receivedAtSale(x), 0);
    }

    // ---------- Shared with the website ----------

    private FakeCloud fake;
    private Cloud admin;

    private final class Phone {
        final Db db = phone();
        final Account acc = new Account(c, "money-acc" + phones, new SyncTest.TestSecret());
        final Cloud cloud;
        SyncEngine engine;
        final Site site = new Site(c, db);

        Phone(String email) throws Exception {
            acc.forget();
            cloud = fake.connection();
            cloud.signIn(email, "secret1");
            acc.signedIn(cloud);
            here();
        }

        Phone here() {
            Sync.acc = acc;
            Sync.cloud = cloud;
            return this;
        }

        Phone join() throws Exception {
            here();
            Connect.combine(db.getWritableDatabase(), Connect.plan(db.getWritableDatabase(), cloud, "d1", "Test Motors"));
            acc.link("d1", "Test Motors");
            engine = new SyncEngine(db.getWritableDatabase(), cloud, acc, new SyncTest.TestPhotos(), new SyncEngine.SettingsSaver() {
                @Override
                public void save(JSONObject dealer) {
                    new Prefs(c).saveDealerDoc(dealer);
                }
            });
            engine.run(true);
            return this;
        }

        Phone sync() throws Exception {
            here();
            engine.money = true;
            engine.run(false);
            return this;
        }
    }

    private void cloud() throws Exception {
        fake = FakeCloud.get();
        Assume.assumeTrue("The Firestore emulator isn't on this machine", fake != null);
        fake.clear();
        fake.rules(null);
        fake.person("owner@test.example", "secret1", "u-owner", "Olive Owner");
        fake.person("sales@test.example", "secret1", "u-sales", "Sam Sales");
        admin = fake.admin();
        put("dealers/d1", new JSONObject().put("name", "Test Motors").put("ownerUid", "u-owner").put("docFee", 175).put("addons", new JSONObject().put("crm", true).put("website", true)));
        put("dealers/d1/members/u-owner", new JSONObject().put("uid", "u-owner").put("dealerId", "d1").put("role", "owner").put("name", "Olive Owner").put("email", "owner@test.example"));
        put("dealers/d1/members/u-sales", new JSONObject().put("uid", "u-sales").put("dealerId", "d1").put("role", "sales").put("name", "Sam Sales"));
    }

    private void put(String path, JSONObject o) throws Exception {
        admin.commit(Cloud.Write.change(path, o, null, path.matches(".*/(payments|expenses|taxperiods|deals)/.*")));
    }

    private int there(String table) throws Exception {
        return admin.page("dealers/d1/" + table, 100, new String[]{""}).size();
    }

    @Test
    public void moneyIsSharedWithTheWebsiteAndStaffSeeOnlyTheirs() throws Exception {
        cloud();
        Phone a = new Phone("owner@test.example");
        Db.Deal d = sale(a.db, "bhph");
        // Recorded before connecting.
        save(a.site, "payments", "", "set", "{\"deal_id\":\"p" + d.id + "\",\"date\":\"2026-12-01\",\"amount\":500,\"kind\":\"down\",\"method\":\"cash\"}");
        save(a.site, "taxperiods", "vit-2026-11", "set", "{\"closed\":true,\"total\":5}");
        a.join();
        assertEquals(1, there("payments"));
        assertNotNull(admin.get("dealers/d1/taxperiods/vit-2026-11"));
        String deal = a.site.name("deals", d.id);
        assertEquals(20, deal.length());
        assertEquals(deal, admin.page("dealers/d1/payments", 10, new String[]{""}).get(0).data.getString("deal_id"));
        String pay = save(a.site, "payments", "", "set", "{\"deal_id\":\"" + deal + "\",\"date\":\"2026-12-15\",\"amount\":300,\"kind\":\"payment\",\"method\":\"card\"}");
        save(a.site, "expenses", "", "set", "{\"date\":\"2026-12-02\",\"amount\":1200,\"category\":\"wages\",\"vendor\":\"Sam\"}");
        a.sync();
        assertEquals(2, there("payments"));
        assertEquals(1, there("expenses"));
        assertEquals("card", admin.get("dealers/d1/payments/" + pay).data.getString("method"));

        // Another phone: sales staff see payments, never expenses or closed periods, and can take a payment.
        Phone b = new Phone("sales@test.example").join();
        assertEquals(2, new JSONArray(b.site.rows("payments")).length());
        assertEquals("[]", b.site.rows("expenses"));
        assertEquals("0", Db.text(b.db.getReadableDatabase(), "SELECT COUNT(*) FROM expenses"));
        assertEquals("permission-denied", new JSONObject(b.site.save("expenses", "", "set", "{\"amount\":1}")).getString("code"));
        save(b.site, "payments", "", "set", "{\"deal_id\":\"" + deal + "\",\"date\":\"2026-12-20\",\"amount\":50,\"kind\":\"payment\",\"method\":\"cash\"}");
        b.sync();
        assertEquals(3, there("payments"));
        assertEquals(0, SyncStore.waiting(b.db.getWritableDatabase()));

        // The website voids one and records another; both arrive.
        put("dealers/d1/payments/" + pay, new JSONObject().put("void", true).put("updated", System.currentTimeMillis()));
        put("dealers/d1/payments/web1", new JSONObject().put("deal_id", deal).put("date", "2026-12-21").put("amount", 75).put("kind", "payment").put("updated", System.currentTimeMillis()));
        a.sync();
        assertEquals(4, a.db.payments(d.id).size());
        assertTrue(one(a.site, "payments", pay).getBoolean("void"));

        // Connecting again after signing out doesn't double anything.
        a.here();
        a.acc.signOut();
        a.join();
        assertEquals(4, there("payments"));
        assertEquals(1, there("expenses"));
        assertEquals(4, a.db.payments(d.id).size());

        // Someone who stops being a manager doesn't keep the expenses.
        put("dealers/d1/members/u-owner", new JSONObject().put("role", "sales"));
        a.engine.run(true);
        assertEquals("0", Db.text(a.db.getReadableDatabase(), "SELECT COUNT(*) FROM expenses"));
    }

    @Test
    public void officePagesGoOnlineAndTheRulesStillHold() throws Exception {
        cloud();
        Phone a = new Phone("owner@test.example").join();
        JSONObject r = new JSONObject(a.site.remote("{\"op\":\"list\",\"path\":\"dealers/d1/members\"}"));
        assertEquals(2, r.getJSONArray("data").length());
        assertEquals("{}", a.site.remote("{\"op\":\"write\",\"mode\":\"set\",\"path\":\"invites/new@test.example\",\"data\":{\"dealerId\":\"d1\",\"dealerName\":\"Test Motors\",\"role\":\"sales\",\"invitedBy\":\"Olive\",\"at\":" + System.currentTimeMillis() + "}}"));
        r = new JSONObject(a.site.remote("{\"op\":\"list\",\"path\":\"invites\",\"field\":\"dealerId\",\"value\":\"d1\"}"));
        assertEquals("new@test.example", r.getJSONArray("data").getJSONArray(0).getString(0));
        assertEquals("{}", a.site.remote("{\"op\":\"dealer\",\"data\":{\"docFee\":190,\"addons.lenders\":true}}"));
        JSONObject d = admin.get("dealers/d1").data;
        assertEquals(190, d.getInt("docFee"));
        assertTrue("the other add-ons stay", d.getJSONObject("addons").getBoolean("website") && d.getJSONObject("addons").getBoolean("lenders"));
        assertEquals(190, new Prefs(c).docFee(), 0);
        assertEquals("permission-denied", new JSONObject(a.site.remote("{\"op\":\"get\",\"path\":\"assistantKeys/x\"}")).getString("code"));
        assertEquals("null", new JSONObject(a.site.remote("{\"op\":\"get\",\"path\":\"sites/nobody\"}")).get("data").toString());

        // Turning the public site on puts the priced cars there and nothing else.
        assertEquals("{}", a.site.remote("{\"op\":\"write\",\"mode\":\"set\",\"path\":\"sites/test-motors\",\"data\":{\"dealerId\":\"d1\",\"enabled\":true,\"name\":\"Test Motors\"}}"));
        assertEquals("{}", a.site.remote("{\"op\":\"dealer\",\"data\":{\"slug\":\"test-motors\",\"siteEnabled\":true}}"));
        Db.Vehicle v = new Db.Vehicle();
        v.make = "Mini";
        v.price = 9000;
        v.cost = 5000;
        a.db.save(v);
        Db.Vehicle no = new Db.Vehicle();
        no.make = "NoPrice";
        a.db.save(no);
        a.sync();
        assertEquals("{}", a.site.remote("{\"op\":\"publish\"}"));
        List<Cloud.Doc> cars = admin.page("sites/test-motors/cars", 10, new String[]{""});
        assertEquals(1, cars.size());
        assertFalse("the cost never shows", cars.get(0).data.has("cost"));

        Phone b = new Phone("sales@test.example").join();
        assertEquals("permission-denied", new JSONObject(b.site.remote("{\"op\":\"dealer\",\"data\":{\"docFee\":1}}")).getString("code"));
        assertEquals("permission-denied", new JSONObject(b.site.remote("{\"op\":\"write\",\"mode\":\"delete\",\"path\":\"dealers/d1/members/u-owner\"}")).getString("code"));
    }
}
