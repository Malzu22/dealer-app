package com.alzu.dealer;

import java.text.NumberFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Money and date helpers. Dates are stored as yyyy-MM-dd text. */
final class Fmt {
    private Fmt() {}

    static String money(double v) {
        NumberFormat f = NumberFormat.getCurrencyInstance(Locale.US);
        return f.format(v);
    }

    static String money0(double v) {
        NumberFormat f = NumberFormat.getCurrencyInstance(Locale.US);
        f.setMaximumFractionDigits(0);
        f.setMinimumFractionDigits(0);
        return f.format(v);
    }

    static String num(double v) {
        if (v == Math.rint(v)) return String.valueOf((long) v);
        return String.format(Locale.US, "%.2f", v);
    }

    /** For rates like 6.25 or 0.2077, which two decimals would change. */
    static String rate(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return String.valueOf((long) v);
        String s = String.format(Locale.US, "%.6f", v).replaceAll("0+$", "");
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }

    static double parse(String s) {
        if (s == null) return 0;
        String t = s.replace("$", "").replace(",", "").replace("%", "").trim();
        if (t.isEmpty()) return 0;
        try {
            return Double.parseDouble(t);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static String today() {
        return iso(new Date());
    }

    static String iso(Date d) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(d);
    }

    static Date parseIso(String s) {
        if (s == null || s.length() < 10) return null;
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            f.setLenient(false);
            return f.parse(s.substring(0, 10));
        } catch (ParseException e) {
            return null;
        }
    }

    static boolean isIso(String s) {
        return s != null && s.matches("\\d{4}-\\d{2}-\\d{2}") && parseIso(s) != null;
    }

    static String addDays(String iso, int days) {
        Date d = parseIso(iso);
        if (d == null) d = new Date();
        Calendar c = Calendar.getInstance();
        c.setTime(d);
        c.add(Calendar.DAY_OF_MONTH, days);
        return iso(c.getTime());
    }

    /** "1 day", "3 days". */
    static String days(int n) {
        return n + (n == 1 ? " day" : " days");
    }

    /** Whole days from a to b (b - a). */
    static int daysBetween(String a, String b) {
        Date da = parseIso(a), db = parseIso(b);
        if (da == null || db == null) return 0;
        Calendar ca = Calendar.getInstance();
        ca.setTime(da);
        Calendar cb = Calendar.getInstance();
        cb.setTime(db);
        long ms = utcDay(cb) - utcDay(ca);
        return (int) Math.round(ms / 86400000.0);
    }

    private static long utcDay(Calendar c) {
        Calendar u = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        u.clear();
        u.set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
        return u.getTimeInMillis();
    }

    /** "Dec 10, 2026" for display. */
    static String nice(String iso) {
        Date d = parseIso(iso);
        if (d == null) return iso == null ? "" : iso;
        return new SimpleDateFormat("MMM d, yyyy", Locale.US).format(d);
    }

    static String monthStart() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.DAY_OF_MONTH, 1);
        return iso(c.getTime());
    }

    static String nz(String s) {
        return s == null ? "" : s;
    }

    static boolean empty(String s) {
        return s == null || s.trim().isEmpty();
    }
}
