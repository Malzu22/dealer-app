package com.alzu.dealer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Calendar;
import java.util.Locale;

/** VIN checks on the phone, plus a free online decode from NHTSA vPIC (no key, no cost). */
final class Vin {
    private Vin() {}

    private static final String MAP = "0123456789.ABCDEFGH..JKLMN.P.R..STUVWXYZ";
    private static final int[] WEIGHTS = {8, 7, 6, 5, 4, 3, 2, 10, 0, 9, 8, 7, 6, 5, 4, 3, 2};

    /** Upper-case, drop spaces and dashes, drop the "I" some barcodes put in front. */
    static String clean(String raw) {
        if (raw == null) return "";
        String s = raw.toUpperCase(Locale.US).replaceAll("[^A-Z0-9]", "");
        if (s.length() == 18 && (s.startsWith("I") || s.startsWith("A"))) s = s.substring(1);
        if (s.length() > 17) {
            // Windshield barcodes sometimes add extra data; keep the first 17 that pass the check.
            for (int i = 0; i + 17 <= s.length(); i++) {
                String part = s.substring(i, i + 17);
                if (checkDigitOk(part)) return part;
            }
        }
        return s;
    }

    static int value(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        int i = MAP.indexOf(c);
        if (i < 0 || MAP.charAt(i) == '.') return -1;
        return i % 10;
    }

    static boolean checkDigitOk(String vin) {
        if (vin == null || vin.length() != 17) return false;
        if (vin.matches(".*[IOQ].*")) return false;
        int sum = 0;
        for (int i = 0; i < 17; i++) {
            int v = value(vin.charAt(i));
            if (v < 0) return false;
            sum += v * WEIGHTS[i];
        }
        int rem = sum % 11;
        char want = rem == 10 ? 'X' : (char) ('0' + rem);
        return vin.charAt(8) == want;
    }

    /** Plain-words problem with a VIN, or null when it looks right. */
    static String problem(String vin) {
        if (vin == null || vin.isEmpty()) return "Enter the VIN.";
        if (vin.length() != 17) return "A VIN has 17 characters. This one has " + vin.length() + ".";
        if (vin.matches(".*[IOQ].*")) return "A VIN never has the letters I, O or Q.";
        if (!checkDigitOk(vin)) return "The VIN's check digit doesn't match. One character may be off.";
        return null;
    }

    /** Model year from the 10th character. */
    static int modelYear(String vin) {
        if (vin == null || vin.length() != 17) return 0;
        String codes = "ABCDEFGHJKLMNPRSTVWXY123456789";
        int idx = codes.indexOf(vin.charAt(9));
        if (idx < 0) return 0;
        int year = 1980 + idx;
        // A letter in position 7 means 2010 or later for cars and light trucks.
        char p7 = vin.charAt(6);
        int thisYear = Calendar.getInstance().get(Calendar.YEAR);
        if (p7 >= 'A' && p7 <= 'Z') year += 30;
        if (year > thisYear + 1) year -= 30;
        return year;
    }

    /** Make from the first three characters, for when there's no signal. Common brands only. */
    static String makeFromWmi(String vin) {
        if (vin == null || vin.length() < 3) return "";
        String w = vin.substring(0, 3);
        String[][] t = {
                {"1FA", "Ford"}, {"1FT", "Ford"}, {"1FM", "Ford"}, {"1FD", "Ford"}, {"3FA", "Ford"}, {"2FM", "Ford"},
                {"1G1", "Chevrolet"}, {"1GC", "Chevrolet"}, {"1GN", "Chevrolet"}, {"2G1", "Chevrolet"}, {"3GN", "Chevrolet"}, {"3GC", "Chevrolet"}, {"KL7", "Chevrolet"},
                {"1GT", "GMC"}, {"1GK", "GMC"}, {"3GT", "GMC"}, {"1G6", "Cadillac"}, {"1GY", "Cadillac"}, {"2G4", "Buick"}, {"KL4", "Buick"},
                {"1C4", "Jeep/Chrysler"}, {"1C6", "Ram"}, {"3C6", "Ram"}, {"1C3", "Chrysler"}, {"2C3", "Chrysler/Dodge"}, {"2C4", "Chrysler"}, {"1B3", "Dodge"}, {"1J4", "Jeep"}, {"1J8", "Jeep"}, {"3C4", "Jeep/Dodge"},
                {"1HG", "Honda"}, {"2HG", "Honda"}, {"5FN", "Honda"}, {"5J6", "Honda"}, {"19X", "Honda"}, {"JHM", "Honda"}, {"19U", "Acura"}, {"JH4", "Acura"},
                {"4T1", "Toyota"}, {"4T3", "Toyota"}, {"5TD", "Toyota"}, {"5TF", "Toyota"}, {"JTD", "Toyota"}, {"JTE", "Toyota"}, {"JTM", "Toyota"}, {"2T3", "Toyota"}, {"JTH", "Lexus"}, {"2T2", "Lexus"},
                {"1N4", "Nissan"}, {"1N6", "Nissan"}, {"3N1", "Nissan"}, {"5N1", "Nissan"}, {"JN1", "Nissan"}, {"JN8", "Nissan"},
                {"KMH", "Hyundai"}, {"5NP", "Hyundai"}, {"5NM", "Hyundai"}, {"KNA", "Kia"}, {"KND", "Kia"}, {"5XY", "Kia"}, {"5XX", "Kia"},
                {"WBA", "BMW"}, {"5UX", "BMW"}, {"WDD", "Mercedes-Benz"}, {"4JG", "Mercedes-Benz"}, {"W1K", "Mercedes-Benz"}, {"WAU", "Audi"}, {"WA1", "Audi"},
                {"WVW", "Volkswagen"}, {"3VW", "Volkswagen"}, {"1VW", "Volkswagen"}, {"JM1", "Mazda"}, {"JM3", "Mazda"}, {"4S3", "Subaru"}, {"4S4", "Subaru"}, {"JF1", "Subaru"}, {"JF2", "Subaru"},
                {"5YJ", "Tesla"}, {"7SA", "Tesla"}, {"SAL", "Land Rover"}, {"SAJ", "Jaguar"}, {"YV1", "Volvo"}, {"YV4", "Volvo"}, {"JA4", "Mitsubishi"}, {"ML3", "Mitsubishi"},
                {"1LN", "Lincoln"}, {"5LM", "Lincoln"}, {"WP0", "Porsche"}, {"WP1", "Porsche"}, {"ZFF", "Ferrari"}, {"ZHW", "Lamborghini"}, {"SCF", "Aston Martin"}, {"SCB", "Bentley"}};
        for (String[] r : t) if (r[0].equals(w)) return r[1];
        return "";
    }

    static final class Decoded {
        int year;
        String make = "", model = "", trim = "", body = "", engine = "", drive = "", fuel = "";
        String note = "";
        boolean online;
    }

    /** Offline guess: year from the VIN, make from the maker code. */
    static Decoded offline(String vin) {
        Decoded d = new Decoded();
        d.year = modelYear(vin);
        d.make = makeFromWmi(vin);
        return d;
    }

    /** Calls NHTSA vPIC. Run off the main thread. Throws on network trouble. */
    static Decoded decodeOnline(String vin) throws Exception {
        URL url = new URL("https://vpic.nhtsa.dot.gov/api/vehicles/DecodeVinValues/" + vin + "?format=json");
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("Accept", "application/json");
        StringBuilder sb = new StringBuilder();
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new Exception("VIN service answered " + code);
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            r.close();
        } finally {
            c.disconnect();
        }
        return parseVpic(sb.toString());
    }

    static Decoded parseVpic(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        JSONArray results = root.getJSONArray("Results");
        JSONObject o = results.getJSONObject(0);
        Decoded d = new Decoded();
        d.online = true;
        d.year = (int) Fmt.parse(o.optString("ModelYear", ""));
        d.make = title(o.optString("Make", ""));
        d.model = o.optString("Model", "").trim();
        d.trim = join(o.optString("Trim", ""), o.optString("Series", ""));
        d.body = o.optString("BodyClass", "").trim();
        String disp = o.optString("DisplacementL", "").trim();
        String cyl = o.optString("EngineCylinders", "").trim();
        StringBuilder eng = new StringBuilder();
        if (!disp.isEmpty()) {
            double l = Fmt.parse(disp);
            eng.append(String.format(Locale.US, "%.1fL", l));
        }
        if (!cyl.isEmpty()) {
            if (eng.length() > 0) eng.append(' ');
            eng.append(cyl).append(" cyl");
        }
        d.engine = eng.toString();
        d.drive = o.optString("DriveType", "").trim();
        d.fuel = o.optString("FuelTypePrimary", "").trim();
        String err = o.optString("ErrorCode", "0");
        if (!err.startsWith("0")) d.note = o.optString("ErrorText", "").trim();
        return d;
    }

    private static String join(String a, String b) {
        a = a == null ? "" : a.trim();
        b = b == null ? "" : b.trim();
        if (a.isEmpty()) return b;
        if (b.isEmpty() || a.equalsIgnoreCase(b)) return a;
        return a + " " + b;
    }

    static String title(String s) {
        if (s == null) return "";
        s = s.trim();
        if (s.length() <= 3) return s.toUpperCase(Locale.US);
        StringBuilder b = new StringBuilder();
        boolean up = true;
        for (char ch : s.toLowerCase(Locale.US).toCharArray()) {
            b.append(up ? Character.toUpperCase(ch) : ch);
            up = ch == ' ' || ch == '-';
        }
        return b.toString();
    }
}
