package com.alzu.dealer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Checks the parts that run without a phone: deal math, VIN checks and license reading. */
public class LogicTest {

    @Test
    public void paymentMatchesInHouseFinance() {
        // Same numbers as the In-House Finance web app's finance.js.
        assertEquals(332.15, Finance.paymentAmount(10000, 12, 36, "monthly"), 0.001);
        assertEquals(277.78, Finance.paymentAmount(10000, 0, 36, "monthly"), 0.001);
        assertEquals(36, Finance.termForPayment(10000, 12, 332.15, "monthly"));
        assertEquals(-1, Finance.termForPayment(10000, 24, 150, "monthly"));
    }

    @Test
    public void deskTexasDeal() {
        Finance.Input in = new Finance.Input();
        in.cashPrice = 10000;
        in.docFee = 150;
        in.taxRate = 6.25;
        in.tradeAllowance = 2000;
        in.tradePayoff = 500;
        in.cashDown = 1000;
        in.apr = 18;
        in.term = 24;
        in.frequency = "monthly";
        Finance.Result r = Finance.desk(in);
        assertEquals(500.0, r.salesTax, 0.001);            // 6.25% of (10000 - 2000)
        assertEquals(10650.0, r.totalCashPrice, 0.001);
        assertEquals(2500.0, r.totalDown, 0.001);          // 1000 cash + 1500 net trade
        assertEquals(8150.0, r.amountFinanced, 0.001);
        assertEquals(24, r.term);
        assertEquals(r.totalOfPayments + r.totalDown, r.totalSalePrice, 0.01);
        // Matches the In-House Finance web app exactly.
        assertEquals(406.89, r.payment, 0.001);
        assertEquals(406.64, r.lastPayment, 0.001);
        assertEquals(12265.11, r.totalSalePrice, 0.001);
    }

    @Test
    public void negativeEquityRollsIn() {
        Finance.Input in = new Finance.Input();
        in.cashPrice = 8000;
        in.tradeAllowance = 1000;
        in.tradePayoff = 3000;
        in.apr = 0;
        in.term = 10;
        Finance.Result r = Finance.desk(in);
        assertEquals(2000.0, r.negativeEquity, 0.001);
        assertEquals(10000.0, r.amountFinanced, 0.001); // 8000 price + 2000 still owed on the trade
    }

    @Test
    public void fixedPaymentWorksOutTerm() {
        Finance.Input in = new Finance.Input();
        in.cashPrice = 6000;
        in.apr = 20;
        in.term = 12;
        in.frequency = "biweekly";
        in.targetPayment = 150;
        Finance.Result r = Finance.desk(in);
        assertFalse(r.paymentTooLow);
        assertEquals(150.0, r.payment, 0.001);
        assertTrue(r.term > 40 && r.term < 60);
        assertTrue(r.lastPayment <= 150.0);
    }

    @Test
    public void cashDeal() {
        Finance.Input in = new Finance.Input();
        in.cashPrice = 5000;
        in.docFee = 150;
        in.taxRate = 6.25;
        in.cashDown = 5462.5;
        in.financed = false;
        Finance.Result r = Finance.desk(in);
        assertEquals(0.0, r.amountFinanced, 0.001);
        assertEquals(0.0, r.payment, 0.001);
    }

    @Test
    public void vinChecks() {
        assertTrue(Vin.checkDigitOk("1HGCM82633A004352"));
        assertTrue(Vin.checkDigitOk("1M8GDM9AXKP042788"));  // X check digit
        assertFalse(Vin.checkDigitOk("1HGCM82634A004352"));
        assertEquals(null, Vin.problem("1HGCM82633A004352"));
        assertTrue(Vin.problem("1HGCM82633A00435").contains("17"));
        assertTrue(Vin.problem("1HGCM8263OA004352").contains("I, O or Q"));
        assertEquals("1HGCM82633A004352", Vin.clean("i1hgcm82633a004352"));
        assertEquals("1HGCM82633A004352", Vin.clean("1HG CM826-33A004352"));
        assertEquals(2003, Vin.modelYear("1HGCM82633A004352"));
        assertEquals("Honda", Vin.makeFromWmi("1HGCM82633A004352"));
    }

    @Test
    public void modelYearAfter2010() {
        // Letter in position 7 means the 2010+ cycle: "D" in position 10 is 2013.
        assertEquals(2013, Vin.modelYear("1FTFW1ET5DFC10312"));
        assertEquals(2019, Vin.modelYear("5YJ3E1EA7KF317000"));
    }

    @Test
    public void readsNhtsaAnswer() throws Exception {
        String json = "{\"Count\":1,\"Results\":[{\"ModelYear\":\"2003\",\"Make\":\"HONDA\",\"Model\":\"Accord\",\"Trim\":\"EX-V6\",\"Series\":\"\","
                + "\"BodyClass\":\"Coupe\",\"DisplacementL\":\"3.0\",\"EngineCylinders\":\"6\",\"DriveType\":\"\",\"FuelTypePrimary\":\"Gasoline\",\"ErrorCode\":\"0\"}]}";
        Vin.Decoded d = Vin.parseVpic(json);
        assertEquals(2003, d.year);
        assertEquals("Honda", d.make);
        assertEquals("Accord", d.model);
        assertEquals("EX-V6", d.trim);
        assertEquals("3.0L 6 cyl", d.engine);
    }

    @Test
    public void readsTexasStyleLicense() {
        String raw = "@\n\u001e\rANSI 636015090002DL00410266ZT03070008DLDAQ12345678\n"
                + "DCSGARCIA\nDDEN\nDACMARIA\nDDFN\nDADELENA\nDDGN\nDCAC\nDCBNONE\nDCDNONE\n"
                + "DBD01152022\nDBB07041990\nDBA07042028\nDBC2\nDAYBRO\nDAU064 IN\n"
                + "DAG1234 MAIN ST\nDAIS SAN ANTONIO\nDAJTX\nDAK782510000  \nDCF12345678901234567890\nDCGUSA\n"
                + "DAW140\nDCK12345678TX\nDDB07162021\r\nZTZTAN\nZTB\n";
        License.Data d = License.parse(raw);
        assertTrue(d.ok);
        assertEquals("Maria", d.first);
        assertEquals("Elena", d.middle);
        assertEquals("Garcia", d.last);
        assertEquals("1234 Main St", d.street);
        assertEquals("S San Antonio", d.city);
        assertEquals("TX", d.state);
        assertEquals("78251", d.zip);
        assertEquals("1990-07-04", d.dob);
        assertEquals("2028-07-04", d.expiry);
        assertEquals("12345678", d.number);
    }

    @Test
    public void readsOldFormatLicenseAndZipPlus4() {
        String raw = "@\n\u001e\rANSI 6360100102DL00390187ZF02260063DLDAA SMITH,JOHN,PAUL\nDAG10 OAK AVE\nDAIMIAMI\nDAJFL\n"
                + "DAK331310123\nDAQS530123456789\nDBA20300101\nDBB19800215\nDCGUSA\n";
        License.Data d = License.parse(raw);
        assertEquals("John", d.first);
        assertEquals("Paul", d.middle);
        assertEquals("Smith", d.last);
        assertEquals("33131-0123", d.zip);
        assertEquals("1980-02-15", d.dob);
        assertEquals("2030-01-01", d.expiry);
        assertEquals("S530123456789", d.number);
    }

    @Test
    public void notALicense() {
        assertFalse(License.parse("https://example.com").ok);
        assertFalse(License.parse(null).ok);
    }

    @Test
    public void dueDates() {
        assertEquals("2027-01-31", DealActivity.dueDate("2027-01-31", "monthly", 0));
        assertEquals("2027-02-28", DealActivity.dueDate("2027-01-31", "monthly", 1));
        assertEquals("2027-01-15", DealActivity.dueDate("2027-01-01", "biweekly", 1));
        assertEquals("2027-01-16", DealActivity.dueDate("2027-01-01", "semimonthly", 1));
        assertEquals("2027-02-01", DealActivity.dueDate("2027-01-01", "semimonthly", 2));
    }

    @Test
    public void dates() {
        assertEquals(30, Fmt.daysBetween("2027-03-01", "2027-03-31"));
        assertEquals("2027-03-02", Fmt.addDays("2027-02-28", 2));
        assertEquals(1234.5, Fmt.parse("$1,234.50"), 0.001);
    }

    @Test
    public void findsPrintedVin() {
        java.util.List<String> l = java.util.Arrays.asList("MFD BY HONDA 05/03", "VIN: 1HGCM82633A004352", "GVWR 4200 LB");
        assertEquals("1HGCM82633A004352", VinText.find(l));
        // Camera read O for 0 and I for 1, and printed in groups
        assertEquals("1HGCM82633A004352", VinText.find(java.util.Arrays.asList("1HGCM8 2633A OO4352")));
        assertEquals("2T3ZFREV1JW475930", VinText.find(java.util.Arrays.asList("VIN2T3ZFREV1JW475930")));
        // Split over two lines
        assertEquals("5YJ3E1EA2KF317000", VinText.find(java.util.Arrays.asList("5YJ3E1EA2", "KF317000")));
        assertEquals("1FTFW1ET9DFC10312", VinText.find(java.util.Arrays.asList("1FTFW1ET9DFC1O3I2")));
        // S read for 5 in the serial number
        assertEquals("1HGCM82633A004352", VinText.find(java.util.Arrays.asList("1HGCM82633A0043S2")));
    }

    @Test
    public void ignoresTextThatIsNotAVin() {
        assertEquals(null, VinText.find(java.util.Arrays.asList("VEHICLE IDENTIFICATION NUMBER", "TIRE PRESSURE 35 PSI COLD")));
        // One wrong character fails the check digit
        assertEquals(null, VinText.find(java.util.Arrays.asList("1HGCM82633A004353")));
        assertEquals(null, VinText.find(null));
    }
}
