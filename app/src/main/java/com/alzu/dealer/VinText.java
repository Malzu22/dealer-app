package com.alzu.dealer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Finds a VIN in text the camera read (the printed VIN on a door sticker, the dash plate,
 * a title or a screen). Only accepts a VIN whose check digit is right, so random text
 * on the sticker can't be mistaken for one.
 */
final class VinText {
    private VinText() {}

    /** The VIN in these lines of text, or null if none passes the check digit. */
    static String find(List<String> lines) {
        if (lines == null) return null;
        // 1. One token that is the whole VIN, e.g. "1HGCM82633A004352" or "VIN:1HGCM82633A004352".
        for (String line : lines) {
            for (String token : tokens(line)) {
                String v = fromToken(token);
                if (v != null) return v;
            }
        }
        // 2. A VIN printed in groups, e.g. "1HGCM8 2633A 004352".
        for (String line : lines) {
            List<String> t = tokens(line);
            for (int i = 0; i < t.size(); i++) {
                StringBuilder sb = new StringBuilder();
                for (int j = i; j < t.size() && sb.length() < 17; j++) {
                    sb.append(t.get(j));
                    if (sb.length() == 17 && j > i) {
                        String v = fix(sb.toString());
                        if (ok(v)) return v;
                    }
                }
            }
        }
        // 3. A VIN split over two lines.
        for (int i = 0; i + 1 < lines.size(); i++) {
            List<String> a = tokens(lines.get(i));
            List<String> b = tokens(lines.get(i + 1));
            if (a.isEmpty() || b.isEmpty()) continue;
            String joined = a.get(a.size() - 1) + b.get(0);
            if (joined.length() == 17) {
                String v = fix(joined);
                if (ok(v)) return v;
            }
        }
        return null;
    }

    /** Letters and digits only, split where the printed text had spaces or punctuation. */
    static List<String> tokens(String line) {
        List<String> out = new ArrayList<>();
        if (line == null) return out;
        for (String p : line.toUpperCase(Locale.US).split("[^A-Z0-9]+")) {
            if (!p.isEmpty()) out.add(p);
        }
        return out;
    }

    private static String fromToken(String token) {
        if (token.length() == 17) {
            String v = fix(token);
            return ok(v) ? v : null;
        }
        if (token.length() > 17 && token.length() <= 22) {
            // "VIN1HGC..." or a stray mark glued to either end: try the first and last 17.
            String end = fix(token.substring(token.length() - 17));
            if (ok(end)) return end;
            String start = fix(token.substring(0, 17));
            if (ok(start)) return start;
        }
        return null;
    }

    /**
     * Undo the usual camera misreads. A VIN never has I, O or Q, so those are 1 and 0.
     * The last four characters are always numbers on cars and light trucks.
     */
    static String fix(String s) {
        char[] c = s.toUpperCase(Locale.US).toCharArray();
        for (int i = 0; i < c.length; i++) {
            if (c[i] == 'O' || c[i] == 'Q') c[i] = '0';
            else if (c[i] == 'I') c[i] = '1';
        }
        for (int i = Math.max(0, c.length - 4); i < c.length; i++) {
            switch (c[i]) {
                case 'S': c[i] = '5'; break;
                case 'B': c[i] = '8'; break;
                case 'Z': c[i] = '2'; break;
                case 'G': c[i] = '6'; break;
                case 'D': c[i] = '0'; break;
                case 'L': case 'T': c[i] = c[i] == 'L' ? '1' : '7'; break;
                default: break;
            }
        }
        return new String(c);
    }

    /** Check digit right, year character possible, serial ends in numbers. */
    static boolean ok(String v) {
        if (v == null || v.length() != 17 || !Vin.checkDigitOk(v)) return false;
        char year = v.charAt(9);
        if (year == 'U' || year == 'Z' || year == '0') return false;
        for (int i = 13; i < 17; i++) {
            if (!Character.isDigit(v.charAt(i))) return false;
        }
        return true;
    }
}
