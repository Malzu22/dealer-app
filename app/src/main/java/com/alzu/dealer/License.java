package com.alzu.dealer;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Reads the PDF417 barcode on the back of a US or Canadian driver license (AAMVA format).
 * Runs on the phone; nothing is sent anywhere.
 */
final class License {
    private License() {}

    static final class Data {
        String first = "", middle = "", last = "", suffix = "";
        String street = "", city = "", state = "", zip = "";
        String dob = "", expiry = "", number = "", issuer = "";
        boolean ok;
    }

    static Map<String, String> fields(String raw) {
        Map<String, String> m = new HashMap<>();
        if (raw == null) return m;
        String[] lines = raw.split("[\\n\\r\\u001e]+");
        for (String line0 : lines) {
            String line = line0;
            int ansi = line.indexOf("ANSI ");
            if (ansi >= 0 || line.startsWith("AAMVA")) {
                // The header line can carry the first field after the subfile list.
                int at = lastFieldStart(line);
                if (at < 0) continue;
                line = line.substring(at);
            } else if ((line.startsWith("DL") || line.startsWith("ID")) && line.length() > 5
                    && line.charAt(2) == 'D' && Character.isUpperCase(line.charAt(3))) {
                line = line.substring(2);
            }
            line = line.trim();
            if (line.length() < 3) continue;
            String code = line.substring(0, 3);
            if (!code.matches("D[A-Z]{2}|Z[A-Z]{2}")) continue;
            String val = line.substring(3).trim();
            if (!m.containsKey(code)) m.put(code, val);
        }
        return m;
    }

    private static int lastFieldStart(String header) {
        int best = -1;
        for (String p : new String[]{"DLDAQ", "DLDCA", "DLDCS", "DLDAA", "IDDAQ", "IDDCS", "IDDAA"}) {
            int i = header.lastIndexOf(p);
            if (i > best) best = i;
        }
        return best < 0 ? -1 : best + 2;
    }

    static Data parse(String raw) {
        Map<String, String> f = fields(raw);
        Data d = new Data();
        d.last = name(f.get("DCS"));
        d.first = name(f.get("DAC"));
        d.middle = name(f.get("DAD"));
        d.suffix = name(f.get("DCU"));
        if (d.first.isEmpty() && f.containsKey("DCT")) {
            String[] p = f.get("DCT").split("[, ]+", 2);
            d.first = name(p[0]);
            if (p.length > 1) d.middle = name(p[1]);
        }
        if (d.last.isEmpty() && f.containsKey("DAB")) d.last = name(f.get("DAB"));
        if (d.first.isEmpty() && f.containsKey("DAA")) {
            String[] p = f.get("DAA").split(",");
            if (p.length > 0 && d.last.isEmpty()) d.last = name(p[0]);
            if (p.length > 1) d.first = name(p[1]);
            if (p.length > 2) d.middle = name(p[2]);
        }
        if ("NONE".equalsIgnoreCase(d.middle)) d.middle = "";
        if ("NONE".equalsIgnoreCase(d.suffix)) d.suffix = "";
        String street = nz(f.get("DAG"));
        String street2 = nz(f.get("DAH"));
        d.street = title(street2.isEmpty() ? street : street + " " + street2);
        d.city = title(nz(f.get("DAI")));
        d.state = nz(f.get("DAJ")).toUpperCase(Locale.US);
        String zip = nz(f.get("DAK")).replaceAll("[^0-9A-Z ]", "");
        if (zip.matches("\\d{9}.*")) {
            String plus = zip.substring(5, 9);
            zip = zip.substring(0, 5) + ("0000".equals(plus) ? "" : "-" + plus);
        } else if (zip.matches("\\d{5}.*")) {
            zip = zip.substring(0, 5);
        }
        d.zip = zip.trim();
        boolean canada = "CAN".equalsIgnoreCase(nz(f.get("DCG")));
        d.dob = date(f.get("DBB"), canada);
        d.expiry = date(f.get("DBA"), canada);
        d.number = nz(f.get("DAQ")).trim();
        d.issuer = d.state;
        d.ok = !d.last.isEmpty() || !d.number.isEmpty();
        return d;
    }

    /** AAMVA dates are MMDDCCYY in the US and CCYYMMDD in Canada. Returns yyyy-MM-dd. */
    static String date(String s, boolean canada) {
        if (s == null) return "";
        s = s.replaceAll("[^0-9]", "");
        if (s.length() < 8) return "";
        s = s.substring(0, 8);
        String y, m, dd;
        boolean ymd = canada || ((s.startsWith("19") || s.startsWith("20")) && Integer.parseInt(s.substring(4, 6)) <= 12
                && Integer.parseInt(s.substring(0, 2)) > 12);
        if (ymd) {
            y = s.substring(0, 4);
            m = s.substring(4, 6);
            dd = s.substring(6, 8);
        } else {
            m = s.substring(0, 2);
            dd = s.substring(2, 4);
            y = s.substring(4, 8);
        }
        String iso = y + "-" + m + "-" + dd;
        return Fmt.isIso(iso) ? iso : "";
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }

    static String name(String s) {
        return title(nz(s));
    }

    static String title(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder b = new StringBuilder();
        boolean up = true;
        for (char ch : s.toLowerCase(Locale.US).toCharArray()) {
            b.append(up ? Character.toUpperCase(ch) : ch);
            up = !Character.isLetterOrDigit(ch) && ch != '\'';
        }
        return b.toString().replaceAll("\\s+", " ").trim();
    }
}
