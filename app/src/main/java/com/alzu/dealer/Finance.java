package com.alzu.dealer;

import java.util.ArrayList;
import java.util.List;

/**
 * Deal math. Same formulas as the In-House Finance web app (js/finance.js), so both give
 * the same payment.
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

    static double r2(double n) {
        return Math.round(n * 100.0) / 100.0;
    }

    static double paymentAmount(double principal, double apr, int n, String freq) {
        if (n <= 0 || principal <= 0) return 0;
        double i = apr / 100.0 / perYear(freq);
        if (i == 0) return Math.ceil(principal / n * 100) / 100;
        double pmt = principal * i / (1 - Math.pow(1 + i, -n));
        return Math.ceil(pmt * 100 - 1e-9) / 100;
    }

    /** Number of payments for a target payment. Returns -1 when the payment can't cover the interest. */
    static int termForPayment(double principal, double apr, double payment, String freq) {
        if (payment <= 0 || principal <= 0) return 0;
        double i = apr / 100.0 / perYear(freq);
        if (i == 0) return (int) Math.ceil(principal / payment);
        if (payment <= principal * i) return -1;
        return (int) Math.ceil(-Math.log(1 - principal * i / payment) / Math.log(1 + i) - 1e-9);
    }

    static final class Row {
        int n;
        double payment, interest, principal, balance;
    }

    static List<Row> amortize(double principal, double apr, int n, String freq, double payment) {
        double i = apr / 100.0 / perYear(freq);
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

    static final class Input {
        double cashPrice, docFee, taxRate, titleFees, serviceContract, gap, otherFees;
        double tradeAllowance, tradePayoff, cashDown, apr;
        int term;
        String frequency = "monthly";
        /** If above zero, the term is worked out from this payment. */
        double targetPayment;
        boolean financed = true;
    }

    static final class Result {
        double salesTax, totalCashPrice, totalDown, negativeEquity, amountFinanced;
        double payment, lastPayment, totalOfPayments, financeCharge, totalSalePrice;
        int term;
        boolean paymentTooLow;
    }

    static Result desk(Input d) {
        Result r = new Result();
        double price = d.cashPrice;
        double trade = d.tradeAllowance;
        double taxable = Math.max(0, price - trade);
        r.salesTax = r2(taxable * d.taxRate / 100.0);
        r.totalCashPrice = r2(price + d.docFee + r.salesTax + d.titleFees + d.serviceContract + d.gap + d.otherFees);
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
