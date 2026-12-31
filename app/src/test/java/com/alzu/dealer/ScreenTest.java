package com.alzu.dealer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.io.File;
import java.util.List;

/** The real screens, tapped and typed into the way a person would. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, application = android.app.Application.class, qualifiers = "w411dp-h891dp-xhdpi")
public class ScreenTest {
    private Context c;
    private Db db;

    @Before
    public void setUp() {
        c = RuntimeEnvironment.getApplication();
        db = Db.get(c);
        Cloud nowhere = new Cloud();
        nowhere.authBase = nowhere.tokenBase = nowhere.dataBase = "http://127.0.0.1:9"; // nothing listens there
        Sync.start(c, new SyncTest.TestSecret(), nowhere);
        Sync.acc.forget();
        db.wipe();
    }

    @After
    public void tearDown() throws Exception {
        settle();
        Sync.acc.forget();
    }

    // ---------- Finding things on screen ----------

    static <T extends Activity> T open(Class<T> k, Intent i) {
        return Robolectric.buildActivity(k, i).setup().get();
    }

    /** A field, button or line by its label. Fields win over the words printed above them. */
    static View find(View v, String label) {
        View f = find(v, label, true);
        return f != null ? f : find(v, label, false);
    }

    private static View find(View v, String label, boolean described) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (described ? label.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())
                : v instanceof TextView && !(v instanceof EditText) && label.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = find(((ViewGroup) v).getChildAt(i), label, described);
                if (f != null) return f;
            }
        }
        return null;
    }

    static View find(Activity a, String label) {
        View v = find(a.findViewById(android.R.id.content), label);
        assertNotNull("'" + label + "' isn't on the screen:\n" + words(a), v);
        return v;
    }

    static String words(Activity a) {
        StringBuilder b = new StringBuilder();
        words(a.findViewById(android.R.id.content), b);
        return b.toString();
    }

    private static void words(View v, StringBuilder b) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView) b.append(((TextView) v).getText()).append('\n');
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) words(((ViewGroup) v).getChildAt(i), b);
    }

    static void tap(Activity a, String label) {
        View v = find(a, label);
        while (v != null && !v.hasOnClickListeners()) v = v.getParent() instanceof View ? (View) v.getParent() : null;
        assertNotNull("'" + label + "' can't be tapped", v);
        v.performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    static void type(Activity a, String label, String text) {
        View v = find(a, label);
        assertTrue(label + " can be changed", v.isEnabled());
        ((EditText) v).setText(text);
    }

    static void pick(Activity a, String label, String choice) {
        Spinner s = (Spinner) find(a, label);
        for (int i = 0; i < s.getCount(); i++) {
            if (choice.equals(s.getItemAtPosition(i))) {
                s.setSelection(i);
                s.getOnItemSelectedListener();
                if (s.getOnItemSelectedListener() != null) s.getOnItemSelectedListener().onItemSelected(s, null, i, i);
                return;
            }
        }
        throw new AssertionError(choice + " isn't a choice of " + label);
    }

    static AlertDialog dialog() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        return ShadowAlertDialog.getLatestAlertDialog();
    }

    static void answer(int button) {
        dialog().getButton(button).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** Lets the background work finish. */
    static void settle() throws Exception {
        for (int i = 0; i < 2; i++) {
            final boolean[] done = {false};
            Sync.job(new Sync.Job() {
                @Override
                public void run() {}
            }, new Sync.Done() {
                @Override
                public void done(Exception problem) {
                    done[0] = true;
                }
            });
            for (int t = 0; t < 600 && !done[0]; t++) {
                Thread.sleep(50);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
            }
            assertTrue("background work finished", done[0]);
        }
    }

    private Db.Vehicle car() {
        Db.Vehicle v = new Db.Vehicle();
        v.year = 2019;
        v.make = "Honda";
        v.model = "Accord";
        v.vin = "1HGCM82633A004352";
        v.cost = 7000;
        v.price = 10000;
        v.set("special_price", 9500);
        db.save(v);
        return v;
    }

    private Db.Customer buyer(String first, String last) {
        Db.Customer x = new Db.Customer();
        x.first = first;
        x.last = last;
        db.save(x);
        return x;
    }

    // ---------- Without an account ----------

    @Test
    public void aDealWithEverythingTheWebsiteHas() throws Exception {
        Db.Vehicle v = car();
        Db.Customer ana = buyer("Ana", "Lopez"), ben = buyer("Ben", "Lopez");
        DealActivity a = open(DealActivity.class, new Intent().putExtra("customer_id", ana.id).putExtra("vehicle_id", v.id));
        assertEquals("the special price", "9500", ((EditText) find(a, "Sale price")).getText().toString());
        pick(a, "How are they paying?", "BHPH (in-house)");
        pick(a, "Where is this deal?", "Sold, needs financing");
        type(a, "Sales tax %", "6.25");
        type(a, "Cash down", "1500");
        tap(a, "More fees and add-ons");
        tap(a, "State and lender fees, line by line");
        View box = dialog().getWindow().getDecorView();
        ((EditText) find(box, "Registration fee")).setText("78.25");
        ((EditText) find(box, "Certificate of title")).setText("33");
        ((EditText) find(box, "Lender processing fee")).setText("20");
        answer(AlertDialog.BUTTON_POSITIVE);
        assertEquals("111.25", ((EditText) find(a, "Title and license")).getText().toString());
        assertFalse("changed through the lines now", find(a, "Title and license").isEnabled());
        tap(a, "Trade-in");
        tap(a, "Deal number, salesperson and tax settings");
        type(a, "Inventory tax %", "0.2077");
        type(a, "Salesperson", "Sam");
        type(a, "Trade-in VIN", "5YJ3E1EA2KF317000");
        type(a, "Trade year", "2012");
        type(a, "Trade make", "Kia");
        type(a, "Trade model", "Rio");
        type(a, "Trade allowance", "1000");
        a.onActivityResult(Ui.REQ_PICK_COBUYER, Activity.RESULT_OK, new Intent().putExtra("id", ben.id));
        assertTrue(words(a).contains("Co-buyer: Ben Lopez"));
        assertTrue(words(a), words(a).contains("Inventory tax: $19.73"));
        tap(a, "Save deal");
        assertTrue(a.isFinishing());

        Db.Deal d = db.allDeals().get(0);
        assertEquals("bhph", d.type);
        assertEquals("needs_financing", d.stage);
        assertEquals(ben.id, d.cobuyerId);
        assertEquals(78.25, d.num("reg_fee"), 0);
        assertEquals(20, d.num("lender_fee"), 0);
        assertEquals(111.25, d.titleFees, 0);
        assertEquals("2012 Kia Rio", d.tradeDesc);
        assertEquals("5YJ3E1EA2KF317000", d.get("trade_vin"));
        assertEquals("Sam", d.get("salesperson"));
        assertEquals("45 days for in-house", Fmt.addDays(d.date, 45), d.get("title_due"));
        assertEquals(Compliance.firstDue(d.date, "monthly"), d.firstDue);
        Finance.Result r = Finance.desk(Finance.input(d));
        assertEquals(r.payment, d.payment, 0);
        assertEquals(r.amountFinanced, d.amountFinanced, 0);
        assertEquals("pending", db.vehicle(v.id).status);
        assertEquals("active", db.customer(ana.id).status);

        // Opening and saving without a change alters nothing.
        long before = d.updated;
        String all = Backup.toJson(db);
        Thread.sleep(5);
        a = open(DealActivity.class, new Intent().putExtra("id", d.id));
        tap(a, "Save deal");
        assertEquals(before, db.deal(d.id).updated);
        assertEquals(all, Backup.toJson(db));
    }

    /** Reads what a field shows. */
    private static String shows(Activity a, String label) {
        View v = find(a, label);
        return v instanceof Spinner ? String.valueOf(((Spinner) v).getSelectedItem()) : ((EditText) v).getText().toString();
    }

    @Test
    public void aCarLeavingTexas() {
        Db.Vehicle v = car();
        Db.Customer ana = buyer("Ana", "Lopez");
        DealActivity a = open(DealActivity.class, new Intent().putExtra("customer_id", ana.id).putExtra("vehicle_id", v.id));
        assertTrue(words(a).contains("Application for Texas Title (Form 130-U)"));
        type(a, "Title and license", "118.50");
        type(a, "Sales tax %", "6.25");
        assertTrue(words(a).contains("Sales tax: $593.75"));
        tap(a, "Deal number, salesperson and tax settings");
        pick(a, "Sales tax is", "Exempt: leaving Texas (Form 14-312)");
        assertTrue(words(a), words(a).contains("Sales tax: $0.00"));
        assertEquals("not titled or registered here", "", shows(a, "Title and license"));
        assertFalse(words(a).contains("Application for Texas Title (Form 130-U)"));
        pick(a, "Where is this deal?", "Sold / funded");
        tap(a, "Save deal");
        Db.Deal d = db.allDeals().get(0);
        assertEquals("out_of_state", d.get("tax_status"));
        assertEquals("", d.get("title_due"));
        assertEquals(9500 + d.docFee, d.totalSalePrice, 0);

        // Back to an ordinary sale: tax again, and a day to file the title by.
        a = open(DealActivity.class, new Intent().putExtra("id", d.id));
        assertEquals("Exempt: leaving Texas (Form 14-312)", shows(a, "Sales tax is"));
        pick(a, "Sales tax is", "Paid to the county with the title");
        tap(a, "Save deal");
        d = db.deal(d.id);
        assertEquals("", d.get("tax_status"));
        assertEquals(Fmt.addDays(d.date, 30), d.get("title_due"));
        a = open(DealActivity.class, new Intent().putExtra("id", d.id));
        pick(a, "How are they paying?", "BHPH (in-house)");
        tap(a, "Save deal");
        assertEquals("follows the deal", Fmt.addDays(d.date, 45), db.deal(d.id).get("title_due"));
        db.deal(d.id);
        d = db.deal(d.id);
        d.set("title_due", "2030-01-01");
        db.save(d);
        a = open(DealActivity.class, new Intent().putExtra("id", d.id));
        pick(a, "How are they paying?", "Cash");
        tap(a, "Save deal");
        assertEquals("a day someone picked stays", "2030-01-01", db.deal(d.id).get("title_due"));
    }

    private static String papers(Activity a) {
        String w = words(a);
        return w.substring(w.indexOf("Paperwork"), w.indexOf("Print the paperwork"));
    }

    @Test
    public void aPackOfTheirOwn() throws Exception {
        OfficialForms.app = c;
        OfficialForms.folder = new java.io.File(System.getProperty("repo", ".."), "app/src/main/assets");
        new Prefs(c).savePacks(null, 0);
        Db.Vehicle v = car();
        Db.Customer ana = buyer("Ana", "Lopez");
        DealActivity a = open(DealActivity.class, new Intent().putExtra("customer_id", ana.id).putExtra("vehicle_id", v.id));
        assertTrue(papers(a), papers(a).contains("Cash deal, clean title") && papers(a).contains("3 papers still to add") && papers(a).contains("4.  Purchase agreement\n"));
        assertFalse("none of our own three", papers(a).contains("(cash deal)"));
        assertFalse("no old bill of sale on a cash deal", words(a).contains("Buyer's order and bill of sale"));
        assertFalse(words(a).toLowerCase().contains("attorney or"));

        PackActivity p = open(PackActivity.class, new Intent());
        type(p, "Pack name", "My cash deal");
        pick(p, "Pick it for me on", "Cash deals");
        type(p, "Search forms, like title or odometer", "we owe");
        assertFalse(words(p).contains("Trade-in odometer disclosure"));
        ((android.widget.CheckBox) find(p, "We Owe")).performClick();
        type(p, "Search forms, like title or odometer", "vtr 271");
        assertTrue(words(p), words(p).contains("Limited power of attorney (Form VTR-271)"));
        type(p, "Search forms, like title or odometer", "guide");
        ((android.widget.CheckBox) find(p, "Buyers Guide")).performClick();
        type(p, "Search forms, like title or odometer", "receipt");
        ((android.widget.CheckBox) find(p, "Payment receipt")).performClick();
        tap(p, "Move up: Buyers Guide");
        tap(p, "Take out: Payment receipt");
        tap(p, "Save pack");
        assertTrue(p.isFinishing());
        List<Packs.Pack> l = Packs.all(new Prefs(c));
        Packs.Pack mine = l.get(l.size() - 1);
        assertEquals("My cash deal", mine.name());
        assertEquals("[buyers_guide, we_owe]", mine.items().toString());
        assertEquals("the starting packs are still there", Packs.starting().size() + 1, l.size());

        // The deal picks it by itself, and prints those forms only.
        a.onActivityResult(Ui.REQ_PACK, Activity.RESULT_OK, null);
        assertTrue(papers(a), papers(a).contains("My cash deal\n1.  Buyers Guide\n2.  We Owe\n"));
        pick(a, "How are they paying?", "BHPH (in-house)");
        assertTrue(papers(a), papers(a).contains("BHPH deal pack"));

        // Changed and deleted again.
        p = open(PackActivity.class, new Intent().putExtra("pack", mine.key()));
        type(p, "Pack name", "Cash deal, clean title");
        tap(p, "Save pack");
        assertFalse("that name is taken", p.isFinishing());
        type(p, "Pack name", "Quick cash");
        tap(p, "Save pack");
        assertEquals("Quick cash", Packs.find(Packs.all(new Prefs(c)), mine.key()).name());
        p = open(PackActivity.class, new Intent().putExtra("pack", mine.key()));
        tap(p, "Delete this pack");
        answer(AlertDialog.BUTTON_POSITIVE);
        assertEquals(Packs.starting().size(), Packs.all(new Prefs(c)).size());
        OfficialForms.app = null;
        OfficialForms.folder = null;
    }

    static byte[] pdf(String name) throws Exception {
        return Papers.read(new java.io.FileInputStream(new File(System.getProperty("repo", ".."), "tools/webtest/pdf/" + name)), Papers.MAX_BYTES);
    }

    @Test
    public void theirOwnPdfsOnADeal() throws Exception {
        OfficialForms.app = c;
        OfficialForms.folder = new java.io.File(System.getProperty("repo", ".."), "app/src/main/assets");
        new Prefs(c).savePacks(null, 0);
        Db.Vehicle v = car();
        Db.Customer ana = buyer("Ana", "Lopez");
        DealActivity a = open(DealActivity.class, new Intent().putExtra("customer_id", ana.id).putExtra("vehicle_id", v.id));
        // A new deal is saved first, then the phone's file picker opens.
        android.view.View add = described(a.getWindow().getDecorView(), "Add PDF: bill of sale");
        android.view.ViewGroup spot = (android.view.ViewGroup) add.getParent();
        float dp = a.getResources().getDisplayMetrics().density;
        spot.measure(android.view.View.MeasureSpec.makeMeasureSpec((int) (340 * dp), android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED));
        assertTrue("the paper's name has room beside its button: " + spot.getChildAt(0).getMeasuredWidth() / dp, spot.getChildAt(0).getMeasuredWidth() > 150 * dp);
        assertTrue("a paper's row is a row, not a tall blank strip", spot.getMeasuredHeight() < 140 * dp);
        tap(a, "Add PDF: bill of sale");
        Db.Deal d = db.allDeals().get(0);
        Intent asked = Shadows.shadowOf(a).getNextStartedActivityForResult().intent;
        assertEquals("application/pdf", asked.getType());
        android.net.Uri uri = android.net.Uri.parse("content://files/my-bill.pdf");
        Shadows.shadowOf(c.getContentResolver()).registerInputStream(uri, new java.io.ByteArrayInputStream(pdf("example-bill.pdf")));
        a.onActivityResult(Ui.REQ_PAPER, Activity.RESULT_OK, new Intent().setData(uri));
        assertTrue(papers(a), papers(a).contains("my-bill.pdf  \u00B7  1 page") && papers(a).contains("2 papers still to add"));
        JSONObject p = Papers.of(db.deal(d.id), Docs.OWN_BOS);
        org.junit.Assert.assertArrayEquals("kept exactly as it was", pdf("example-bill.pdf"), Papers.read(new java.io.FileInputStream(Papers.file(c, p.getString("id"))), Papers.MAX_BYTES));

        // One file for the two others.
        tap(a, "One PDF has both");
        uri = android.net.Uri.parse("content://files/rest.pdf");
        Shadows.shadowOf(c.getContentResolver()).registerInputStream(uri, new java.io.ByteArrayInputStream(pdf("example-all-three.pdf")));
        a.onActivityResult(Ui.REQ_PAPER, Activity.RESULT_OK, new Intent().setData(uri));
        assertTrue(papers(a), papers(a).contains("rest.pdf  \u00B7  5 pages") && papers(a).contains("In the same PDF as the odometer disclosure") && !papers(a).contains("still to add"));

        // An older car needs no odometer disclosure: its spot stays, optional, and nothing asks for it.
        Db.Vehicle old = car();
        old.year = 2003;
        db.save(old);
        DealActivity o = open(DealActivity.class, new Intent().putExtra("customer_id", ana.id).putExtra("vehicle_id", old.id));
        assertTrue(papers(o), papers(o).contains("2 papers still to add") && papers(o).contains("DC-Multi-ODS. Optional: a car this old doesn't need one"));
        assertTrue(described(o.getWindow().getDecorView(), "Add PDF: odometer disclosure") != null);

        // Something that isn't a PDF, or has too many problems, is refused and changes nothing.
        d = db.deal(d.id);
        for (String bad : new String[]{"hello", "%PDF-1.4 broken"}) {
            try {
                Papers.add(c, db, d, java.util.Collections.singletonList(Docs.OWN_BOS), bad.getBytes("UTF-8"), "bad.pdf");
                org.junit.Assert.fail(bad);
            } catch (Exception e) {
                assertTrue(e.getMessage(), e.getMessage().contains("PDF"));
            }
        }
        assertEquals("my-bill.pdf", Papers.of(db.deal(d.id), Docs.OWN_BOS).getString("name"));

        // The jacket's copy outlives the deal's, and the file goes when nothing uses it.
        Packs.Pack pack = Docs.pack(Docs.PACKET, d, v, new Prefs(c));
        List<String> items = Docs.packItems(pack.items(), pack.mine(), new Docs.Data(d, v, ana, new Prefs(c)));
        assertEquals("[tx_130u, own_bos, own_odo, own_mvpa, buyers_guide, tx_poa]", items.toString());
        assertEquals("Saved in the deal jacket", Jacket.add(db, d, new Prefs(c), pack.name(), items));
        String id = Papers.of(d, Docs.OWN_BOS).getString("id"), rest = Papers.of(d, Docs.OWN_ODO).getString("id");
        Papers.remove(c, db, d, java.util.Collections.singletonList(Docs.OWN_BOS));
        assertTrue(Papers.of(db.deal(d.id), Docs.OWN_BOS) == null && Papers.file(c, id).exists());
        assertEquals("the jacket still knows it", "my-bill.pdf", Papers.of(Jacket.data(c, Jacket.of(d).get(0)).d, Docs.OWN_BOS).getString("name"));

        // A backup carries them.
        java.io.ByteArrayOutputStream zip = new java.io.ByteArrayOutputStream();
        Backup.writeZip(c, db, zip);
        Papers.wipe(c);
        Backup.restoreAny(c, db, zip.toByteArray());
        assertTrue(Papers.file(c, id).exists() && Papers.file(c, rest).exists());
        d = db.allDeals().get(0);
        Jacket.remove(c, db, d, Jacket.of(d).get(0).id);
        assertTrue(!Papers.file(c, id).exists() && Papers.file(c, rest).exists());
        OfficialForms.app = null;
        OfficialForms.folder = null;
    }

    @Test
    public void firstPaymentFollowsTheScheduleUntilSomeonePicksADay() {
        Db.Vehicle v = car();
        Db.Customer ana = buyer("Ana", "Lopez");
        DealActivity a = open(DealActivity.class, new Intent().putExtra("customer_id", ana.id).putExtra("vehicle_id", v.id));
        pick(a, "How are they paying?", "BHPH (in-house)");
        String t = Fmt.today();
        assertEquals(Compliance.firstDue(t, "monthly"), shows(a, "First payment due"));
        pick(a, "Paid", "Bi-weekly");
        assertEquals(Fmt.addDays(t, 14), shows(a, "First payment due"));
        type(a, "Sale date", Fmt.addDays(t, 3));
        assertEquals(Fmt.addDays(t, 17), shows(a, "First payment due"));
        type(a, "First payment due", Fmt.addDays(t, 60));
        pick(a, "Paid", "Weekly");
        assertEquals(Fmt.addDays(t, 60), shows(a, "First payment due"));
    }

    @Test
    public void likelyMistakesAreAskedAboutOnce() {
        Db.Vehicle v = car();
        Db.Customer ana = buyer("Ana", "Lopez");
        DealActivity a = open(DealActivity.class, new Intent().putExtra("customer_id", ana.id).putExtra("vehicle_id", v.id));
        pick(a, "How are they paying?", "BHPH (in-house)");
        type(a, "First payment due", Fmt.addDays(Fmt.today(), 90));
        tap(a, "Trade-in");
        type(a, "Trade-in VIN", "5YJ3E1EA7KF317000");
        tap(a, "Save deal");
        String ask = String.valueOf(Shadows.shadowOf(dialog()).getMessage());
        assertTrue(ask, ask.contains("Trade-in: The check digit doesn't match; one character may be mistyped."));
        assertTrue(ask, ask.contains("The first payment is 90 days after the sale."));
        answer(AlertDialog.BUTTON_NEGATIVE);
        assertFalse(a.isFinishing());
        assertEquals("nothing saved", 0, db.allDeals().size());
        tap(a, "Save deal");
        answer(AlertDialog.BUTTON_POSITIVE);
        assertTrue(a.isFinishing());
        assertEquals("5YJ3E1EA7KF317000", db.allDeals().get(0).get("trade_vin"));

        CustomerActivity cu = open(CustomerActivity.class, new Intent());
        type(cu, "First name", "Ben");
        type(cu, "Phone", "555-0142");
        tap(cu, "Save");
        assertTrue(String.valueOf(Shadows.shadowOf(dialog()).getMessage()).contains("The cell phone has 7 digits."));
        answer(AlertDialog.BUTTON_POSITIVE);
        assertTrue(cu.isFinishing());
        assertEquals(2, db.allCustomers().size());
    }

    @Test
    public void companiesHaveTheirOwnNumbers() {
        CustomerActivity a = open(CustomerActivity.class, new Intent());
        tap(a, "More customer details");
        assertFalse(words(a).contains("Company EIN"));
        pick(a, "Customer type", "Business");
        type(a, "Business name", "Example Autos Inc");
        type(a, "Company EIN", "00-0000000");
        type(a, "Dealer license, if a dealer", "P000000");
        tap(a, "Save");
        Db.Customer x = db.allCustomers().get(0);
        assertEquals("00-0000000", x.get("ein"));
        assertEquals("P000000", x.get("gdn"));
        assertEquals("Example Autos Inc", x.name());
    }

    @Test
    public void dealFieldsTheWebsiteAdded() throws Exception {
        Db.Vehicle v = car();
        Db.Customer ana = buyer("Ana", "Lopez");
        Db.Deal d = new Db.Deal();
        d.vehicleId = v.id;
        d.customerId = ana.id;
        d.type = "finance";
        d.date = Fmt.today();
        d.price = 9500;
        d.tradeDesc = "0";
        d.set("tax_status", "brand_new_status");
        d.set("vit_type", "FL");
        d.set("trade_year", 0);
        db.save(d);
        db.afterDeal(null, d);
        DealActivity a = open(DealActivity.class, new Intent().putExtra("id", d.id));
        tap(a, "Trade-in");
        assertEquals("", shows(a, "Trade-in (year make model)"));
        assertFalse(words(a).contains("Trade-in odometer disclosure"));
        tap(a, "Save deal");
        String all = Backup.toJson(db);
        assertEquals("0", db.deal(d.id).tradeDesc);
        a = open(DealActivity.class, new Intent().putExtra("id", d.id));
        tap(a, "Save deal");
        assertEquals("nothing changed by opening and saving", all, Backup.toJson(db));

        a = open(DealActivity.class, new Intent().putExtra("id", d.id));
        type(a, "Lender's address (for the title)", "1 Bank St, Austin, TX 78799");
        assertEquals("Fleet (5 or more to one buyer in the year)", shows(a, "Inventory tax type"));
        pick(a, "Inventory tax type", "Motor vehicle inventory");
        tap(a, "After the sale: title");
        type(a, "County it is filed in", "Bexar");
        type(a, "Filed with the county on", Fmt.today());
        type(a, "In-house contract sold on", Fmt.today());
        tap(a, "Save deal");
        d = db.deal(d.id);
        assertEquals("1 Bank St, Austin, TX 78799", d.get("lender_address"));
        assertEquals("MV", d.get("vit_type"));
        assertEquals("Bexar", d.get("title_county"));
        assertEquals(Fmt.today(), d.get("title_filed"));
        assertEquals(Fmt.today(), d.get("note_sold"));
        assertEquals("a choice this app doesn't know stays", "brand_new_status", d.get("tax_status"));
    }

    @Test
    public void aNewInstallAsksForTheDealership() {
        MainActivity m = open(MainActivity.class, new Intent());
        assertTrue(words(m), words(m).contains("What's your dealership called?"));
        assertFalse(words(m).contains("Adam"));
        tap(m, "Add your dealership");
        assertEquals(SettingsActivity.class.getName(), Shadows.shadowOf(m).getNextStartedActivity().getComponent().getClassName());
        SettingsActivity s = open(SettingsActivity.class, new Intent());
        assertTrue(words(s).contains("Add your dealership's name."));
        type(s, "Dealership name", "Test Motors");
        tap(s, "Save settings");
        m = open(MainActivity.class, new Intent());
        assertTrue(words(m).contains("Test Motors"));
        assertFalse(words(m).contains("What's your dealership called?"));
        c.getSharedPreferences("dealer_settings", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test
    public void wholesaleHasNoSalesTaxOrFees() {
        Db.Vehicle v = car();
        Db.Customer ana = buyer("Ana", "Lopez");
        DealActivity a = open(DealActivity.class, new Intent().putExtra("customer_id", ana.id).putExtra("vehicle_id", v.id));
        type(a, "Title and license", "50");
        pick(a, "How are they paying?", "Wholesale");
        tap(a, "Save deal");
        Db.Deal d = db.allDeals().get(0);
        assertEquals("wholesale", d.type);
        assertEquals("resale", d.get("tax_status"));
        assertEquals(9500, d.totalSalePrice, 0);
        assertEquals(0, d.payment, 0);
    }

    @Test
    public void leavingAFormAsksOnlyWhenSomethingWasTyped() {
        Db.Vehicle v = car();
        VehicleActivity a = open(VehicleActivity.class, new Intent().putExtra("id", v.id));
        a.onBackPressed();
        assertTrue("nothing typed, no question", a.isFinishing());

        a = open(VehicleActivity.class, new Intent().putExtra("id", v.id));
        type(a, "Notes", "needs tires");
        a.onBackPressed();
        assertFalse(a.isFinishing());
        assertEquals("Leave without saving?", Shadows.shadowOf(dialog()).getTitle());
        answer(AlertDialog.BUTTON_POSITIVE);
        assertFalse("kept editing", a.isFinishing());
        a.onBackPressed();
        answer(AlertDialog.BUTTON_NEGATIVE);
        assertTrue(a.isFinishing());
        assertEquals("", db.vehicle(v.id).notes);

        CustomerActivity cu = open(CustomerActivity.class, new Intent());
        type(cu, "First name", "Ana");
        cu.onBackPressed();
        assertFalse(cu.isFinishing());
        DealActivity de = open(DealActivity.class, new Intent());
        type(de, "Cash down", "5");
        de.onBackPressed();
        assertFalse(de.isFinishing());
        type(de, "Cash down", "");
        de.onBackPressed();
        assertTrue("typed and taken back", de.isFinishing());
    }

    @Test
    public void formsKeepValuesThisAppDoesNotKnow() {
        Db.Vehicle v = car();
        v.status = "at_auction";
        v.set("condition", "like_new");
        v.set("odd", "x");
        db.save(v);
        VehicleActivity a = open(VehicleActivity.class, new Intent().putExtra("id", v.id));
        type(a, "Notes", "n");
        tap(a, "Save");
        v = db.vehicle(v.id);
        assertEquals("n", v.notes);
        assertEquals("at_auction", v.status);
        assertEquals("like_new", v.get("condition"));
        assertEquals("x", v.get("odd"));
    }

    @Test
    public void accountScreenExplainsWhatIsMissing() throws Exception {
        AccountActivity a = open(AccountActivity.class, new Intent());
        tap(a, "Sign in");
        assertTrue(words(a).contains("Type your email first."));
        type(a, "Email", "nope");
        tap(a, "Sign in");
        assertTrue(words(a).contains("That doesn't look like an email address."));
        type(a, "Email", "sam@test.example");
        tap(a, "Sign in");
        assertTrue(words(a).contains("Type your password."));
        type(a, "Password", "secret1");
        tap(a, "Sign in");
        settle();
        assertTrue(words(a), words(a).contains("No internet right now."));
        SettingsActivity s = open(SettingsActivity.class, new Intent());
        assertTrue(words(s).contains("Not connected. Everything stays on this phone."));
        assertTrue(words(s).contains("live only on this phone"));
        MainActivity m = open(MainActivity.class, new Intent());
        assertFalse(words(m).contains("Up to date"));
    }

    @Test
    public void quotesNeverShowTheDealersProfit() {
        Db.Vehicle v = car();
        DealActivity a = open(DealActivity.class, new Intent().putExtra("vehicle_id", v.id));
        assertTrue(words(a).contains("Front gross on the car"));
        a.onOptionsItemSelected(new org.robolectric.fakes.RoboMenuItem(1));
        Intent sent = Shadows.shadowOf(a).getNextStartedActivity();
        String text = ((Intent) sent.getParcelableExtra(Intent.EXTRA_INTENT)).getStringExtra(Intent.EXTRA_TEXT);
        assertTrue(text, text.contains("Total cash price"));
        assertFalse(text, text.contains("gross"));
    }

    // ---------- With an account ----------

    private Cloud admin;

    private FakeCloud dealership() throws Exception {
        FakeCloud fake = FakeCloud.get();
        Assume.assumeTrue("The Firestore emulator isn't on this machine", fake != null);
        fake.clear();
        fake.person("owner@test.example", "secret1", "u-owner", "Olive Owner");
        fake.person("sales@test.example", "secret1", "u-sales", "Sam Sales");
        admin = fake.admin();
        set("dealers/d1", new JSONObject().put("name", "Test Motors").put("ownerUid", "u-owner").put("docFee", 175).put("taxRate", 6.25).put("invTaxRate", 0.2077).put("city", "Austin"), false);
        set("dealers/d1/members/u-owner", new JSONObject().put("uid", "u-owner").put("dealerId", "d1").put("role", "owner").put("name", "Olive Owner"), false);
        set("dealers/d1/members/u-sales", new JSONObject().put("uid", "u-sales").put("dealerId", "d1").put("role", "sales").put("name", "Sam Sales"), false);
        Sync.start(c, new SyncTest.TestSecret(), fake.connection());
        return fake;
    }

    private void set(String path, JSONObject o, boolean record) throws Exception {
        if (record) o.put("updated", System.currentTimeMillis()).put("updated_by", "Wendy Web");
        admin.commit(Cloud.Write.change(path, o, null, record));
    }

    private AccountActivity signIn(String email) throws Exception {
        AccountActivity a = open(AccountActivity.class, new Intent());
        type(a, "Email", email);
        type(a, "Password", "secret1");
        tap(a, "Sign in");
        settle();
        settle();
        return a;
    }

    @Test
    public void connectingAsksFirstThenShares() throws Exception {
        dealership();
        set("dealers/d1/vehicles/v1", new JSONObject().put("vin", "1HGCM82633A004352").put("make", "Honda").put("key_code", "K7"), true);
        car();
        buyer("Ana", "Lopez");
        AccountActivity a = signIn("owner@test.example");
        String ask = String.valueOf(Shadows.shadowOf(dialog()).getMessage());
        assertTrue(ask, ask.contains("Cars: 1 on both, combined into one each."));
        assertTrue(ask, ask.contains("Customers: 1 only on this phone, added to the website."));
        assertTrue(ask, ask.contains("Nothing has been sent yet."));
        assertEquals(0, admin.page("dealers/d1/customers", 9, new String[]{""}).size());

        // Cancel leaves everything as it was.
        answer(AlertDialog.BUTTON_NEGATIVE);
        assertFalse(Sync.linked());
        assertEquals(0, admin.page("dealers/d1/customers", 9, new String[]{""}).size());

        a = signIn("owner@test.example");
        answer(AlertDialog.BUTTON_POSITIVE);
        settle();
        assertTrue(words(a), Sync.linked());
        assertTrue(words(a), words(a).contains("Test Motors") && words(a).contains("Up to date") && words(a).contains("Owner"));
        assertEquals(1, admin.page("dealers/d1/customers", 9, new String[]{""}).size());
        assertEquals("K7", db.allVehicles().get(0).get("key_code"));
        assertEquals("a backup was made first", 1, Sync.saved(c).length);

        SettingsActivity s = open(SettingsActivity.class, new Intent());
        String w = words(s);
        assertTrue(w, w.contains("Shared with Test Motors as Olive Owner."));
        assertFalse("no longer claims nothing leaves the phone", w.contains("live only on this phone") || w.contains("Everything stays on this phone"));
        assertEquals("175", ((EditText) find(s, "Doc fee")).getText().toString());
        assertFalse(find(s, "Doc fee").isEnabled());
        assertTrue(find(s, "Usual APR %").isEnabled());
        MainActivity m = open(MainActivity.class, new Intent());
        assertTrue(words(m), words(m).contains("Up to date"));

        // Erase everything here: the website keeps it all.
        tap(s, "Erase everything on this phone");
        ask = String.valueOf(Shadows.shadowOf(dialog()).getMessage());
        assertTrue(ask, ask.contains("The website keeps everything."));
        answer(AlertDialog.BUTTON_POSITIVE);
        settle();
        assertFalse(Sync.linked());
        assertEquals(0, db.allVehicles().size());
        Cloud.Doc v = admin.get("dealers/d1/vehicles/v1");
        assertEquals(0, v.data.optLong("deleted"));
        assertEquals(1, admin.page("dealers/d1/customers", 9, new String[]{""}).size());

        // Signing in again on the now empty phone needs no questions and brings everything back.
        ShadowAlertDialog.reset();
        a = signIn("owner@test.example");
        settle();
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
        assertEquals(words(a), 1, db.allVehicles().size());
        assertEquals("Ana", db.allCustomers().get(0).first);
    }

    @Test
    public void restoringWhileConnectedLeavesTheWebsiteAlone() throws Exception {
        dealership();
        set("dealers/d1/vehicles/v1", new JSONObject().put("vin", "5YJ3E1EA7KF317000").put("make", "Tesla"), true);
        Db.Vehicle old = car();
        byte[] backup = Backup.toJson(db).getBytes("UTF-8");
        db.deleteVehicle(old.id);
        signIn("owner@test.example");
        settle();
        assertEquals("Tesla", db.allVehicles().get(0).make);
        File f = File.createTempFile("backup", ".json");
        java.nio.file.Files.write(f.toPath(), backup);
        SettingsActivity s = open(SettingsActivity.class, new Intent());
        Shadows.shadowOf(c.getContentResolver()).registerInputStream(android.net.Uri.parse("content://t/b"), new java.io.ByteArrayInputStream(backup));
        s.onActivityResult(Ui.REQ_RESTORE, Activity.RESULT_OK, new Intent().setData(android.net.Uri.parse("content://t/b")));
        settle();
        assertFalse(Sync.linked());
        assertEquals(1, db.allVehicles().size());
        assertEquals("Honda", db.allVehicles().get(0).make);
        assertEquals("Tesla", admin.get("dealers/d1/vehicles/v1").data.getString("make"));
        assertEquals(0, admin.get("dealers/d1/vehicles/v1").data.optLong("deleted"));
        assertTrue("what was here is in a backup", Sync.saved(c).length >= 1);
    }

    /** A connected phone shares its packs with the website, and only the owner can change them. */
    @Test
    public void packsAreSharedWithTheWebsite() throws Exception {
        dealership();
        JSONObject theirs = new JSONObject().put("id", "w1").put("name", "Made on the website").put("mine", true).put("for", "").put("items", new org.json.JSONArray().put("we_owe").put("window_sticker"));
        org.json.JSONArray list = Packs.json(Packs.starting()).put(theirs);
        String at = admin.get("dealers/d1").updateTime;
        admin.commit(Cloud.Write.change("dealers/d1", new JSONObject().put("packs", list).put("packsV", Packs.V), at, false));
        signIn("owner@test.example");
        settle();
        assertEquals("Made on the website", Packs.find(Packs.all(new Prefs(c)), "pack_w1").name());

        // Another one is added at the website while the phone is making its own: both stay.
        admin.commit(Cloud.Write.change("dealers/d1", new JSONObject().put("packs", new org.json.JSONArray(list.toString()).put(new JSONObject().put("id", "w2").put("name", "Later").put("mine", true).put("items", new org.json.JSONArray().put("we_owe")))), null, false));
        PackActivity p = open(PackActivity.class, new Intent());
        type(p, "Pack name", "From the phone");
        type(p, "Search forms, like title or odometer", "guide");
        ((android.widget.CheckBox) find(p, "Buyers Guide")).performClick();
        tap(p, "Save pack");
        settle();
        String all = admin.get("dealers/d1").data.getJSONArray("packs").toString();
        for (String n : new String[]{"From the phone", "Later", "Made on the website", "window_sticker", "cash_rebuilt"}) assertTrue(n + all, all.contains(n));
        assertEquals("the rest of the dealership is untouched", "175", String.valueOf(admin.get("dealers/d1").data.opt("docFee")));
        assertEquals(Packs.starting().size() + 3, Packs.all(new Prefs(c)).size());

        Sync.acc.member("sales", "Sam");
        ShadowAlertDialog.reset();
        PackActivity.open(open(DocsActivity.class, new Intent()), null);
        assertTrue(String.valueOf(Shadows.shadowOf(dialog()).getMessage()).contains("only the owner"));
    }

    @Test
    public void salesStaffSeeWhatOnlyManagersCanDo() throws Exception {
        dealership();
        set("dealers/d1/vehicles/v1", new JSONObject().put("vin", "5YJ3E1EA7KF317000").put("make", "Tesla").put("cost", 100), true);
        set("dealers/d1/customers/c1", new JSONObject().put("first", "Ana"), true);
        set("dealers/d1/deals/x1", new JSONObject().put("deal_no", "101").put("customer_id", "c1").put("vehicle_id", "v1").put("stage", "sold").put("type", "cash").put("price", 500), true);
        signIn("sales@test.example");
        settle();
        long car = db.allVehicles().get(0).id;
        VehicleActivity v = open(VehicleActivity.class, new Intent().putExtra("id", car));
        assertFalse(find(v, "Cost").isEnabled());
        assertTrue(find(v, "Asking price").isEnabled());
        v.onOptionsItemSelected(new org.robolectric.fakes.RoboMenuItem(2));
        assertTrue(String.valueOf(Shadows.shadowOf(dialog()).getMessage()).startsWith("Only a manager can delete a car."));
        DealActivity d = open(DealActivity.class, new Intent().putExtra("id", db.allDeals().get(0).id));
        type(d, "Sale price", "1");
        type(d, "Deal notes", "title mailed");
        tap(d, "Save deal");
        assertEquals(500, db.allDeals().get(0).price, 0);
        Sync.now();
        settle();
        assertEquals("title mailed", admin.get("dealers/d1/deals/x1").data.getString("notes"));
        assertEquals("Up to date", Sync.status());

        // A new deal starts with the dealership's own numbers.
        d = open(DealActivity.class, new Intent());
        assertEquals("175", ((EditText) find(d, "Doc fee")).getText().toString());
        assertEquals("128.50", ((EditText) find(d, "Title and license")).getText().toString());
        tap(d, "Deal number, salesperson and tax settings");
        assertEquals("102", ((EditText) find(d, "Deal #")).getText().toString());
    }

    @Test
    public void signingOutCanRemoveTheDealershipsRecords() throws Exception {
        dealership();
        set("dealers/d1/customers/c1", new JSONObject().put("first", "Ana"), true);
        AccountActivity a = signIn("sales@test.example");
        settle();
        assertEquals(1, db.allCustomers().size());
        tap(a, "Sign out");
        answer(AlertDialog.BUTTON_NEUTRAL);
        settle();
        assertFalse(Sync.linked());
        assertEquals(0, db.allCustomers().size());
        assertEquals(0, admin.get("dealers/d1/customers/c1").data.optLong("deleted"));
    }

    @Test
    public void savesGoOutAndChangesComeInByThemselves() throws Exception {
        dealership();
        signIn("owner@test.example");
        settle();
        Sync.visible(true);
        car();
        assertTrue(Sync.status(), Sync.status().contains("1 change"));
        List<Cloud.Doc> there = null;
        for (int i = 0; i < 100; i++) {
            Thread.sleep(100);
            there = admin.page("dealers/d1/vehicles", 9, new String[]{""});
            if (!there.isEmpty()) break;
        }
        assertEquals("sent within a few seconds of saving", 1, there.size());
        settle();
        assertEquals("Up to date", Sync.status());
        final boolean[] told = {false};
        Sync.Listener l = new Sync.Listener() {
            @Override
            public void synced(boolean records) {
                told[0] |= records;
            }
        };
        Sync.listen(l);
        set(there.get(0).path, new JSONObject().put("price", 8888), true);
        Sync.visible(false);
        Sync.visible(true); // coming back to the app looks for news at once
        settle();
        assertEquals(8888, db.allVehicles().get(0).price, 0);
        assertTrue("open screens are told to draw again", told[0]);
        Sync.unlisten(l);
        Sync.visible(false);
    }

    /** The app's own start, the way Android does it, on a phone without an account. */
    @Test
    @Config(application = App.class)
    public void theAppStartsByItself() {
        MainActivity m = open(MainActivity.class, new Intent());
        assertTrue(words(m).contains("Start by adding a car"));
        assertFalse(Sync.linked());
    }

    private static android.view.View described(android.view.View v, String words) {
        if (words.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) return v;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) {
            android.view.View f = described(((android.view.ViewGroup) v).getChildAt(i), words);
            if (f != null) return f;
        }
        return null;
    }
}
