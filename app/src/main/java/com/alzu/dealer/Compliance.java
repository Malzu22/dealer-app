package com.alzu.dealer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Texas and federal rules a deal is checked against, and the questions asked before a save. Same rules and words as
 * web/js/compliance.js and web/js/records.js; WebRulesTest runs both. Checklists, not legal advice.
 */
final class Compliance {
    private Compliance() {}

    /** Model year 2010 and older needs no odometer statement; 2011 and newer does, for 20 years (49 CFR 580.17). */
    static boolean odometerNeeded(int modelYear, int saleYear) {
        return modelYear <= 0 || (modelYear >= 2011 && saleYear - modelYear < 20);
    }

    /** First payment one regular period after the sale. */
    static String firstDue(String date, String freq) {
        if ("weekly".equals(freq)) return Fmt.addDays(date, 7);
        if ("biweekly".equals(freq)) return Fmt.addDays(date, 14);
        if ("semimonthly".equals(freq)) return Fmt.addDays(date, 15);
        java.util.Date d = Fmt.parseIso(date);
        java.util.Calendar c = java.util.Calendar.getInstance();
        if (d != null) c.setTime(d);
        c.add(java.util.Calendar.MONTH, 1); // the 31st becomes the last day of a shorter month
        return Fmt.iso(c.getTime());
    }

    /** Titles: 30 days from the sale, 45 when the dealer finances it (43 TAC 215.144(f)). None for a sale to a dealer or out of Texas. */
    static String titleDue(String date, String type, String taxStatus) {
        if (Fmt.empty(date) || "wholesale".equals(type) || "out_of_state".equals(taxStatus)) return "";
        return Fmt.addDays(date, "bhph".equals(type) ? 45 : 30);
    }

    /**
     * Truth in Lending lets the disclosed numbers ignore an odd first period only when it's no more than 11 days shorter
     * or 21 days longer than a regular one, on contracts of 1 to 10 years (12 CFR 1026.17(c)(4)); 6 and 13 days under a year.
     */
    static String firstPaymentOff(String date, String firstDue, String freq, int term) {
        if (!Fmt.isIso(date) || !Fmt.isIso(firstDue)) return "";
        int gap = Fmt.daysBetween(date, firstDue);
        int per = "weekly".equals(freq) ? 7 : "biweekly".equals(freq) ? 14 : "semimonthly".equals(freq) ? 15 : 30;
        boolean year = term * 12.0 / Finance.perYear(freq) >= 12;
        if (gap <= 0) return "The first payment is due on or before the sale date.";
        if (gap - per > (year ? 21 : 13) || per - gap > (year ? 11 : 6)) {
            return "The first payment is " + gap + " days after the sale. The contract's finance charge assumes one regular period, so pick a date near "
                    + Fmt.nice(firstDue(date, freq)) + ".";
        }
        return "";
    }

    /** "" when the VIN looks right, otherwise what's wrong with it. */
    static String vinProblem(String vin) {
        vin = Fmt.nz(vin).toUpperCase(Locale.US);
        if (vin.length() != 17) return "A VIN has 17 characters; this one has " + vin.length() + ".";
        if (vin.matches(".*[IOQ].*")) return "VINs never use the letters I, O or Q.";
        if (!vin.matches("[A-Z0-9]{17}")) return "The VIN has characters that aren't letters or numbers.";
        return Vin.checkDigitOk(vin) ? "" : "The check digit doesn't match; one character may be mistyped.";
    }

    /** Things on a deal that are probably typing mistakes. d has the values on screen. */
    static List<String> dealWarnings(Db.Deal d, String today) {
        List<String> out = new ArrayList<>();
        int days = Fmt.daysBetween(today, d.date);
        if (Fmt.empty(d.date)) out.add("The deal has no date.");
        else if (days < -730) out.add("The deal date is " + d.date + ", more than two years ago.");
        else if (days > 31) out.add("The deal date is " + d.date + ", more than a month ahead.");
        if (!"pending".equals(d.stage) && d.price <= 0) out.add("The selling price is blank.");
        if (!d.get("trade_vin").isEmpty() && !vinProblem(d.get("trade_vin")).isEmpty()) out.add("Trade-in: " + vinProblem(d.get("trade_vin")));
        String first = "bhph".equals(d.type) ? firstPaymentOff(d.date, d.firstDue, d.frequency, d.term) : "";
        if (!first.isEmpty()) out.add(first);
        if ("finance".equals(d.type) && !"pending".equals(d.stage) && !"needs_financing".equals(d.stage) && !"cancelled".equals(d.stage) && Fmt.empty(d.lender))
            out.add("No lender is entered. The title and the buyer's papers need its name.");
        double financed = Finance.desk(Finance.input(d)).amountFinanced;
        if (financed < -0.004) out.add("The down payment and trade-in are " + Fmt.money(-financed) + " more than the total price, so you'd owe the buyer that money.");
        if (d.financed() && !(financed > 0)) out.add("Nothing is left to finance. Change the type to Cash.");
        return out;
    }

    static List<String> customerWarnings(String phone, String dob, String today) {
        List<String> out = new ArrayList<>();
        int digits = Fmt.nz(phone).replaceAll("\\D", "").length();
        if (digits > 0 && digits != 10 && digits != 11) out.add("The cell phone has " + digits + " digits.");
        double age = Fmt.isIso(dob) ? Fmt.daysBetween(dob, today) / 365.25 : 40;
        if (age < 18 || age > 110) out.add("The date of birth makes this customer " + (int) Math.floor(age) + " years old.");
        return out;
    }
}
