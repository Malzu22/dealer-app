package com.alzu.dealer;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Deal math. Same formulas, in the same order, as desk() in web/js/logic.js, so the phone and the website
 * give the same totals. ParityTest checks that with random deals.
 */
final class Finance {
    private Finance() {}

    static final String[] FREQ_KEYS = {"monthly", "semimonthly", "biweekly", "weekly"};
    static final String[] FREQ_LABELS = {"Monthly", "Semi-monthly", "Bi-weekly", "Weekly"};

    static int perYear(String freq) {
        if ("weekly".equals(freq)) return 52;
        if ("biweekly".equals(freq)) return 26;
        if ("semimonthly".equals(freq)) return 24;
        return 12;
    }

    static String freqLabel(String freq) {
        for (int i = 0; i < FREQ_KEYS.length; i++) if (FREQ_KEYS[i].equals(freq)) return FREQ_LABELS[i];
        return "Monthly";
    }

    /** Periods in a 365-day year for figuring interest: the contract earns 1/365 a day, so 7 or 14 days exactly. */
    static double rateYear(String freq) {
        return "weekly".equals(freq) ? 365.0 / 7 : "biweekly".equals(freq) ? 365.0 / 14 : perYear(freq);
    }

    static double r2(double n) {
        return Math.round(n * 100.0) / 100.0;
    }

    static double paymentAmount(double principal, double apr, int n, String freq) {
        if (n <= 0 || principal <= 0) return 0;
        double i = apr / 100.0 / rateYear(freq);
        if (i == 0) return Math.ceil(principal / n * 100) / 100;
        double pmt = principal * i / (1 - Math.pow(1 + i, -n));
        return Math.ceil(pmt * 100 - 1e-9) / 100;
    }

    /** Number of payments for a target payment. Returns -1 when the payment can't cover the interest. */
    static int termForPayment(double principal, double apr, double payment, String freq) {
        if (payment <= 0 || principal <= 0) return 0;
        double i = apr / 100.0 / rateYear(freq);
        if (i == 0) return (int) Math.ceil(principal / payment);
        if (payment <= principal * i) return -1;
        return (int) Math.ceil(-Math.log(1 - principal * i / payment) / Math.log(1 + i) - 1e-9);
    }

    static final class Row {
        int n;
        double payment, interest, principal, balance;
    }

    static List<Row> amortize(double principal, double apr, int n, String freq, double payment) {
        double i = apr / 100.0 / rateYear(freq);
        double bal = principal;
        List<Row> rows = new ArrayList<>();
        for (int p = 0; p < n; p++) {
            double interest = r2(bal * i);
            double pmt = payment;
            double princ = r2(pmt - interest);
            if (p == n - 1 || princ > bal) {
                princ = r2(bal);
                pmt = r2(princ + interest);
            }
            bal = r2(bal - princ);
            Row r = new Row();
            r.n = p + 1;
            r.payment = pmt;
            r.interest = interest;
            r.principal = princ;
            r.balance = bal;
            rows.add(r);
            if (bal <= 0) break;
        }
        return rows;
    }

    /** Texas title and registration lines on a deal: field, label, and "gov" when it goes to the state or county. */
    static final String[][] FEE_LINES = {{"license_fee", "License fee", "gov"}, {"reg_fee", "Registration fee", "gov"}, {"title_fee", "Certificate of title", "gov"},
            {"deputy_fee", "Deputy service fee", "gov"}, {"plate_fee", "License plate fee", "gov"}, {"proc_fee", "Processing and handling", "gov"},
            {"mobility_fee", "Mobility fund", "gov"}, {"insp_fee", "Inspection program replacement fee", "gov"}, {"emissions_fee", "Emissions inspection fee", "gov"},
            {"rb_fee", "Road and bridge fee", "gov"}, {"ev_fee", "EV fee", "gov"}, {"lender_fee", "Lender processing fee", ""}};

    /** What goes to the state and county: the sum of the fee lines, or the one title and license amount when no line is filled. */
    static double govFees(JSONObject d) {
        double s = 0;
        for (String[] f : FEE_LINES) if (!f[2].isEmpty()) s += SyncStore.number(d.opt(f[0]));
        return r2(s > 0 ? s : SyncStore.number(d.opt("title_fees")));
    }

    static double govFees(Db.Deal d) {
        double s = 0;
        for (String[] f : FEE_LINES) if (!f[2].isEmpty()) s += d.num(f[0]);
        return r2(s > 0 ? s : d.titleFees);
    }

    static boolean financed(String type) {
        return "finance".equals(type) || "bhph".equals(type);
    }

    static Input input(Db.Deal d) {
        Input in = new Input();
        in.cashPrice = d.price;
        in.docFee = d.docFee;
        in.taxRate = d.taxRate;
        in.invTaxRate = d.num("inv_tax_rate");
        in.titleFees = govFees(d);
        in.lenderFee = d.num("lender_fee");
        in.serviceContract = d.serviceContract;
        in.gap = d.gap;
        in.otherFees = d.otherFees;
        in.tradeAllowance = d.tradeAllowance;
        in.tradePayoff = d.tradePayoff;
        in.cashDown = d.cashDown;
        in.apr = d.apr;
        in.term = d.term;
        in.frequency = Fmt.empty(d.frequency) ? "monthly" : d.frequency;
        in.targetPayment = d.targetPayment;
        in.financed = financed(d.type);
        in.taxed(d.type, d.get("tax_status"), d.get("vit_type"));
        return in;
    }

    /** The same from a website record. */
    static Input input(JSONObject d) {
        Input in = new Input();
        in.cashPrice = n(d, "price");
        in.docFee = n(d, "doc_fee");
        in.taxRate = n(d, "tax_rate");
        in.invTaxRate = n(d, "inv_tax_rate");
        in.titleFees = govFees(d);
        in.lenderFee = n(d, "lender_fee");
        in.serviceContract = n(d, "service_contract");
        in.gap = n(d, "gap");
        in.otherFees = n(d, "other_fees");
        in.tradeAllowance = n(d, "trade_allowance");
        in.tradePayoff = n(d, "trade_payoff");
        in.cashDown = n(d, "cash_down");
        in.apr = n(d, "apr");
        in.term = (int) n(d, "term");
        String f = d.optString("frequency");
        in.frequency = f.isEmpty() ? "monthly" : f;
        in.targetPayment = n(d, "target_payment");
        String t = d.optString("type");
        in.financed = t.isEmpty() || financed(t);
        in.taxed(t, d.optString("tax_status"), d.optString("vit_type"));
        return in;
    }

    private static double n(JSONObject d, String k) {
        return SyncStore.number(d.opt(k));
    }

    /** Front gross. Connected phones count the doc fee and pack like the website does. */
    static double front(double price, double docFee, Db.Vehicle v) {
        if (v == null) return Sync.linked() ? r2(price + docFee) : price;
        return Sync.linked() ? r2(price + docFee - v.cost - v.recon - v.num("pack")) : price - v.cost - v.recon;
    }

    static final class Input {
        double cashPrice, docFee, taxRate, titleFees, serviceContract, gap, otherFees;
        /** Dealer inventory tax passed on to the buyer, and a lender's own fee. */
        double invTaxRate, lenderFee;
        /** Sold to another dealer or leaving Texas: no sales tax. */
        boolean taxExempt;
        /** Dealer, fleet and repeat in-house sales carry no unit property tax (Tax Code 23.122(b)), so buyers aren't charged for it. */
        boolean noInvTax;
        double tradeAllowance, tradePayoff, cashDown, apr;
        int term;
        String frequency = "monthly";
        /** If above zero, the term is worked out from this payment. */
        double targetPayment;
        boolean financed = true;

        void taxed(String type, String taxStatus, String vitType) {
            boolean wholesale = "wholesale".equals(type);
            taxExempt = wholesale || exempt(taxStatus);
            noInvTax = wholesale || "FL".equals(vitType) || "DL".equals(vitType) || "SS".equals(vitType);
        }
    }

    static boolean exempt(String taxStatus) {
        return "out_of_state".equals(taxStatus) || "resale".equals(taxStatus);
    }

    static final class Result {
        double salesTax, inventoryTax, totalCashPrice, totalDown, negativeEquity, amountFinanced;
        double payment, lastPayment, totalOfPayments, financeCharge, totalSalePrice;
        int term;
        boolean paymentTooLow;
    }

    static Result desk(Input d) {
        Result r = new Result();
        double price = d.cashPrice;
        double trade = d.tradeAllowance;
        double taxable = Math.max(0, price - trade);
        r.salesTax = d.taxExempt ? 0 : r2(taxable * d.taxRate / 100.0);
        r.inventoryTax = d.noInvTax ? 0 : r2(price * d.invTaxRate / 100.0);
        r.totalCashPrice = r2(price + d.docFee + r.salesTax + r.inventoryTax + d.titleFees + d.lenderFee + d.serviceContract + d.gap + d.otherFees);
        double netTrade = trade - d.tradePayoff;
        r.negativeEquity = Math.max(0, -netTrade);
        r.totalDown = r2(d.cashDown + Math.max(0, netTrade));
        r.amountFinanced = r2(r.totalCashPrice + r.negativeEquity - d.cashDown - Math.max(0, netTrade));
        if (!d.financed || r.amountFinanced <= 0) {
            r.term = 0;
            r.totalSalePrice = r2(r.totalCashPrice + r.negativeEquity);
            return r;
        }
        int n = d.term;
        if (d.targetPayment > 0) {
            n = termForPayment(r.amountFinanced, d.apr, d.targetPayment, d.frequency);
            if (n < 0 || n > 600) {
                r.paymentTooLow = true;
                n = Math.max(1, d.term);
            }
        }
        n = Math.max(1, n);
        r.term = n;
        r.payment = (d.targetPayment > 0 && !r.paymentTooLow) ? r2(d.targetPayment)
                : paymentAmount(r.amountFinanced, d.apr, n, d.frequency);
        List<Row> sched = amortize(r.amountFinanced, d.apr, n, d.frequency, r.payment);
        double tot = 0;
        for (Row x : sched) tot += x.payment;
        r.term = sched.size();
        r.lastPayment = sched.isEmpty() ? 0 : sched.get(sched.size() - 1).payment;
        r.totalOfPayments = r2(tot);
        r.financeCharge = r2(r.totalOfPayments - r.amountFinanced);
        r.totalSalePrice = r2(r.totalOfPayments + r.totalDown);
        return r;
    }
}
