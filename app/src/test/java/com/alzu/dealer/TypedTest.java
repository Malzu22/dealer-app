package com.alzu.dealer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.EditText;
import android.widget.Spinner;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The whole job on the phone's own screens: type the dealership, a car, two people and an in-house deal, save, open
 * each one again, and compare what the papers say with what was typed. Nothing is put into the database by the test.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, application = android.app.Application.class, qualifiers = "w411dp-h891dp-xhdpi")
public class TypedTest {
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

    private static final String[][] DEALER = {{"Street address", "100 Sample Lot Rd"}, {"City", "San Antonio"}, {"State", "TX"}, {"ZIP", "78299"}, {"Phone", "(210) 555-0100"},
            {"Email", "office@example.test"}, {"Dealer license (GDN)", "P000000"}, {"For complaints after sale, contact (name, phone)", "Pat Manager, (210) 555-0109"}};
    private static final String[][] CAR = {{"VIN (17 characters)", "19XFC2F59KE000001"}, {"Year", "2019"}, {"Make", "Honda"}, {"Model", "Civic"}, {"Trim", "LX"}, {"Body", "Sedan"}, {"Engine", "2.0L"},
            {"Color", "Blue"}, {"Miles", "61231"}, {"Stock #", "T100"}, {"Date in stock", "2026-11-01"}, {"Cost", "8000"}, {"Recon / repairs", "500"}, {"Asking price", "12501"},
            {"Seller name", "Seller One"}, {"Seller address", "1 Seller Ln, Waco, TX"}, {"Seller phone", "(210) 555-0511"}, {"Paid by (check #, wire)", "Check 101"}, {"Interior color", "Black"}};

    private static String[][] person(int i, String first, String middle, String last) {
        return new String[][]{{"First name", first}, {"Middle", middle}, {"Last name", last}, {"Phone", "(210) 555-01" + i + "1"}, {"Email", first.toLowerCase() + "@example.test"},
                {"Street address", i + "00 Typed St"}, {"City", "San Antonio"}, {"State", "TX"}, {"ZIP", "7829" + i}, {"County", "Bexar"}, {"Date of birth", "198" + i + "-03-1" + i},
                {"License #", "0000000" + i}, {"License state", "TX"}, {"License expires", "2032-02-03"},
                {"Time at this address", i + " years 2 months"}, {"Monthly rent or mortgage", "110" + i}, {"Landlord or mortgage company, and phone", "Landlord " + i},
                {"Previous address, if here less than 2 years", i + " Old Rd, Austin, TX"}, {"Time at previous address", i + " years before"},
                {"Employer", "Employer " + i + " Inc"}, {"Position", "Position " + i}, {"Time at this job", i + " years at work"}, {"Employer address", i + " Work Way, San Antonio, TX"}, {"Employer phone", "(210) 555-03" + i + "1"},
                {"Gross income", "420" + i}, {"Next payday", "2027-01-0" + i}, {"Previous employer, if here less than 2 years", "Old Employer " + i}, {"Time at previous job", i + " years there"},
                {"Other income and its source (optional)", "Side work " + i}, {"Other income amount", "30" + i},
                {"Reference 1", "Ref One " + i}, {"Reference 1 phone", "(210) 555-04" + i + "1"}, {"Reference 2", "Ref Two " + i}, {"Reference 2 phone", "(210) 555-04" + i + "2"},
                {"Reference 3", "Ref Three " + i}, {"Reference 3 phone", "(210) 555-04" + i + "3"}, {"Reference 4", "Ref Four " + i}, {"Reference 4 phone", "(210) 555-04" + i + "4"}};
    }

    private static final String[][] DEAL = {{"Deal #", "5101"}, {"Sale date", "2026-12-10"}, {"Sale price", "12501"}, {"Doc fee", "150"}, {"Sales tax %", "6.25"}, {"Service contract", "1200"}, {"GAP", "595"},
            {"Trade allowance", "3002"}, {"Trade payoff", "1500"}, {"Cash down", "2000"}, {"APR %", "17.9"}, {"Number of payments", "78"}, {"First payment due", "2026-12-24"},
            {"Inventory tax %", "0.2"}, {"Salesperson", "Sam Typed"}, {"Trade-in VIN", "1HGCM82633A004352"}, {"Trade year", "2012"}, {"Trade make", "Toyota"}, {"Trade model", "Corolla"}, {"Trade miles", "132002"},
            {"Trade body", "Coupe"}, {"Trade color", "Red"}, {"Trade title #", "TITLE2"}, {"Trade plate", "PLT002"}, {"Payoff goes to (lienholder)", "Old Lender"}, {"Lienholder address", "2 Bank St, Dallas, TX"}, {"Lienholder phone", "(210) 555-0721"}, {"Payoff good through", "2026-12-22"},
            {"Insurance company", "Insurer One"}, {"Policy #", "POL-1"}, {"Effective date", "2026-12-11"}, {"Agent", "Agent One"}, {"Agent phone", "(210) 555-0611"}, {"Maximum deductible you allow", "500"},
            {"What you still owe the buyer, one per line", "Second key\nFull detail"}};

    /** The trade and the add-ons are already open when the deal has them. */
    private static void openAll(Activity d) {
        for (String[] f : new String[][]{{"Trade-in", "Trade allowance"}, {"More fees and add-ons", "GAP"}})
            if (ScreenTest.find(d.findViewById(android.R.id.content), f[1]) == null) ScreenTest.tap(d, f[0]);
    }

    private static void fill(Activity a, String[][] what) {
        for (String[] f : what) ScreenTest.type(a, f[0], f[1]);
    }

    private static void still(Activity a, String[][] what, List<String> bad) {
        for (String[] f : what) {
            View v = ScreenTest.find(a, f[0]);
            String now = v instanceof Spinner ? String.valueOf(((Spinner) v).getSelectedItem()) : ((EditText) v).getText().toString();
            if (!now.replace(",", "").replaceAll("\\.00$", "").equals(f[1].replace(",", ""))) bad.add(f[0] + ": typed " + f[1] + ", shows " + now);
        }
    }

    /** Saves, and says yes when the app asks about something unusual (the made-up VIN, for one). */
    private static void save(Activity a, String button) {
        ScreenTest.tap(a, button);
        android.app.AlertDialog q = ScreenTest.dialog();
        if (!a.isFinishing() && q != null && q.isShowing()) ScreenTest.answer(android.app.AlertDialog.BUTTON_POSITIVE);
        assertTrue(button + " worked: " + ScreenTest.words(a), a.isFinishing());
    }

    private long person(String[][] p, String home, String paid) {
        CustomerActivity a = ScreenTest.open(CustomerActivity.class, new Intent());
        ScreenTest.tap(a, "More customer details");
        ScreenTest.tap(a, "Credit application");
        fill(a, p);
        ScreenTest.pick(a, "Home", home);
        ScreenTest.pick(a, "Paid", paid);
        save(a, "Save");
        long id = 0;
        for (Db.Customer x : db.allCustomers()) id = Math.max(id, x.id);
        return id;
    }

    private static void says(List<String> bad, String form, String text, String... want) {
        for (String w : want) if (!text.contains(w)) bad.add(form + " doesn't say " + w);
    }

    @Test
    public void whatIsTypedIsWhatPrints() throws Exception {
        List<String> bad = new ArrayList<>();
        SettingsActivity s = ScreenTest.open(SettingsActivity.class, new Intent());
        ScreenTest.type(s, "Dealership name", "Typed Test Motors LLC");
        ScreenTest.tap(s, "Save settings");
        s = ScreenTest.open(SettingsActivity.class, new Intent());
        fill(s, DEALER);
        ScreenTest.tap(s, "Save details");

        VehicleActivity v = ScreenTest.open(VehicleActivity.class, new Intent());
        ScreenTest.tap(v, "More car details");
        fill(v, CAR);
        save(v, "Save");
        assertEquals(1, db.allVehicles().size());
        long car = db.allVehicles().get(0).id;
        String[][] casey = person(1, "Casey", "Lee", "Sample"), riley = person(2, "Riley", "Ann", "Cosample");
        long one = person(casey, "Rents", "Bi-weekly"), two = person(riley, "Owns", "Monthly");
        assertTrue(one != two);

        DealActivity d = ScreenTest.open(DealActivity.class, new Intent().putExtra("customer_id", one).putExtra("vehicle_id", car));
        ScreenTest.pick(d, "How are they paying?", "BHPH (in-house)");
        ScreenTest.pick(d, "Paid", "Bi-weekly");
        ScreenTest.tap(d, "Deal number, salesperson and tax settings");
        openAll(d);
        ScreenTest.tap(d, "Buyer's insurance and We Owe");
        fill(d, DEAL);
        d.onActivityResult(Ui.REQ_PICK_COBUYER, Activity.RESULT_OK, new Intent().putExtra("id", two));
        save(d, "Save deal");
        assertEquals(1, db.allDeals().size());

        // Everything typed is still there when each screen is opened again.
        v = ScreenTest.open(VehicleActivity.class, new Intent().putExtra("id", car));
        ScreenTest.tap(v, "More car details");
        still(v, CAR, bad);
        CustomerActivity cu = ScreenTest.open(CustomerActivity.class, new Intent().putExtra("id", one));
        ScreenTest.tap(cu, "More customer details");
        ScreenTest.tap(cu, "Credit application");
        still(cu, casey, bad);
        long id = db.allDeals().get(0).id;
        d = ScreenTest.open(DealActivity.class, new Intent().putExtra("id", id));
        ScreenTest.tap(d, "Deal number, salesperson and tax settings");
        openAll(d);
        ScreenTest.tap(d, "Buyer's insurance and We Owe");
        still(d, DEAL, bad);

        // And it's what the papers say.
        Docs.Data x = new Docs.Data(db.deal(id), db.vehicle(car), db.customer(one), new Prefs(c));
        x.co = db.customer(db.deal(id).cobuyerId);
        String addr = "100 Typed St, San Antonio, TX 78291", lot = "100 Sample Lot Rd, San Antonio, TX 78299", buyer = "Casey Lee Sample", vin = "19XFC2F59KE000001";
        says(bad, "credit application", WebRulesTest.printed(x, Docs.CREDIT_APP), buyer, "Mar 11, 1981", "00000001 / TX", "(210) 555-0111", "casey@example.test", addr, "1 years 2 months", "Rents", "$1,101.00", "Landlord 1", "1 Old Rd, Austin, TX", "1 years before",
                "Employer 1 Inc", "Position 1", "1 years at work", "1 Work Way, San Antonio, TX", "(210) 555-0311", "$4,201.00", "Bi-weekly", "Jan 1, 2027", "Old Employer 1", "1 years there", "Side work 1", "$301.00",
                "1. Ref One 1", "(210) 555-0411", "2. Ref Two 1", "3. Ref Three 1", "4. Ref Four 1", "(210) 555-0414", "Riley Ann Cosample", "Mar 12, 1982", "Employer 2 Inc, Position 2", "$4,202.00 monthly", "Typed Test Motors LLC", "Deal #5101");
        for (String k : new String[]{Docs.BILL_OF_SALE, Docs.CONTRACT, Docs.ODOMETER, Docs.WE_OWE, Docs.INSURANCE, Docs.AIRBAG, Docs.PRODUCTS})
            says(bad, k, WebRulesTest.printed(x, k), buyer, vin, "2019", "Honda", "Civic LX", "Sedan", "Blue", "T100", "61,231", "Typed Test Motors LLC");
        says(bad, "bill of sale", WebRulesTest.printed(x, Docs.BILL_OF_SALE), addr, "00000001 / TX", "Riley Ann Cosample", "$12,501.00", "$150.00", "2012 Toyota Corolla", "1HGCM82633A004352", "132,002", "$3,002.00", "$1,500.00", "$1,200.00", "$595.00", lot, "P000000");
        says(bad, "contract", WebRulesTest.printed(x, Docs.CONTRACT), addr, "Riley Ann Cosample", "17.9", "$12,501.00", "$3,002.00", "$1,500.00", "$2,000.00", "Dec 24, 2026");
        says(bad, "We Owe", WebRulesTest.printed(x, Docs.WE_OWE), "Second key", "Full detail", "(210) 555-0111");
        says(bad, "insurance", WebRulesTest.printed(x, Docs.INSURANCE), addr, "Insurer One", "POL-1", "Dec 11, 2026", "Agent One", "(210) 555-0611", "$500.00");
        says(bad, "trade-in odometer", WebRulesTest.printed(x, Docs.ODOMETER_TRADE), "2012 Toyota Corolla", "Coupe", "Red", "TITLE2", "PLT002", "1HGCM82633A004352", "132,002", buyer);
        says(bad, "trade payoff", WebRulesTest.printed(x, Docs.PAYOFF), "Old Lender", "(210) 555-0721", "2 Bank St, Dallas, TX", "$1,500.00", "Dec 22, 2026", buyer);
        says(bad, "purchase order", WebRulesTest.printed(x, Docs.PURCHASE_ORDER), "Seller One", "1 Seller Ln, Waco, TX", "(210) 555-0511", "Check 101", "$8,000.00", "Nov 1, 2026", vin);
        says(bad, "recap", WebRulesTest.printed(x, Docs.RECAP), "Sam Typed", buyer);

        // The official title form takes its boxes from these.
        Map<String, String> m = OfficialForms.values(x);
        String[][] boxes = {{"vin", vin}, {"year", "2019"}, {"make", "Honda"}, {"model", "Civic"}, {"body", "Sedan"}, {"color", "Blue"}, {"buyer_name", buyer}, {"buyer_address", addr}, {"buyer_county", "Bexar"}, {"buyer_phone", "(210) 555-0111"}, {"buyer_email", "casey@example.test"},
                {"id_number", "00000001"}, {"cobuyer_name", "Riley Ann Cosample"}, {"dealer_name", "Typed Test Motors LLC"}, {"dealer_license", "P000000"}, {"complaints", "Pat Manager, (210) 555-0109"}, {"price", "12,501.00"}, {"trade_allowance", "3,002.00"}, {"trade_body", "Coupe"}, {"lienholder", "Typed Test Motors LLC, " + lot}};
        for (String[] b : boxes) if (!b[1].equals(m.get(b[0]))) bad.add("official form " + b[0] + ": typed " + b[1] + ", prints " + m.get(b[0]));
        assertTrue(bad.size() + " don't match:\n" + String.join("\n", bad), bad.isEmpty());
        c.getSharedPreferences("dealer_settings", Context.MODE_PRIVATE).edit().clear().commit();
    }
}
