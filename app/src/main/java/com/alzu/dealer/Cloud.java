package com.alzu.dealer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Talks to the Dealer Desk website's database (Firebase) over plain HTTPS: sign-in, reading records and
 * saving changes. No Firebase library. Everything here blocks, so call it off the screen thread.
 */
class Cloud {
    /** Same public settings as web/js/firebase-config.js. The database rules protect the data, not these values. */
    static final String API_KEY = "AIzaSyD-SJNpkmvMp5ZiKvqzm6fYpk0xljbfuWE";
    static final String PROJECT = "dealer-desk-8ce67";

    String apiKey = API_KEY, project = PROJECT;
    String authBase = "https://identitytoolkit.googleapis.com/v1";
    String tokenBase = "https://securetoken.googleapis.com/v1";
    String dataBase = "https://firestore.googleapis.com/v1";

    /** Something went wrong. kind says what, message is ready to show. */
    static final class Err extends Exception {
        static final int OFFLINE = 1, SIGN_IN = 2, DENIED = 3, NOT_FOUND = 4, EXISTS = 5, CHANGED = 6, BUSY = 7, BAD = 8;
        final int kind;

        Err(int kind, String message) {
            super(message);
            this.kind = kind;
        }
    }

    // ---------- Who is signed in ----------

    String refreshToken = "", uid = "", email = "", name = "";
    private String idToken = "";
    private long idTokenEnds;

    /** Called when the server hands out a new refresh token, so it can be stored. */
    interface TokenSaver {
        void save(String refreshToken);
    }

    TokenSaver saver;

    void signIn(String email, String password) throws Err {
        JSONObject b = new JSONObject();
        put(b, "email", email);
        put(b, "password", password);
        put(b, "returnSecureToken", true);
        JSONObject r;
        try {
            r = object(send("POST", authBase + "/accounts:signInWithPassword?key=" + apiKey, b.toString(), "application/json", null));
        } catch (Raw e) {
            throw authError(e);
        }
        idToken = r.optString("idToken");
        idTokenEnds = System.currentTimeMillis() + (r.optLong("expiresIn", 3600) - 120) * 1000L;
        refreshToken = r.optString("refreshToken");
        uid = r.optString("localId");
        this.email = r.optString("email", email).toLowerCase(Locale.US);
        name = r.optString("displayName");
        if (saver != null) saver.save(refreshToken);
    }

    /** Emails a link that sets a new password. Works for logins that only used Google so far. */
    void sendPasswordEmail(String email) throws Err {
        JSONObject b = new JSONObject();
        put(b, "requestType", "PASSWORD_RESET");
        put(b, "email", email);
        try {
            send("POST", authBase + "/accounts:sendOobCode?key=" + apiKey, b.toString(), "application/json", null);
        } catch (Raw e) {
            throw authError(e);
        }
    }

    private synchronized String token(boolean fresh) throws Err {
        if (!fresh && !idToken.isEmpty() && System.currentTimeMillis() < idTokenEnds) return idToken;
        if (Fmt.empty(refreshToken)) throw new Err(Err.SIGN_IN, "Sign in again to keep this phone up to date.");
        JSONObject r;
        try {
            r = object(send("POST", tokenBase + "/token?key=" + apiKey, "grant_type=refresh_token&refresh_token=" + enc(refreshToken),
                    "application/x-www-form-urlencoded", null));
        } catch (Raw e) {
            throw authError(e);
        }
        idToken = r.optString("id_token");
        idTokenEnds = System.currentTimeMillis() + (r.optLong("expires_in", 3600) - 120) * 1000L;
        String next = r.optString("refresh_token");
        if (!next.isEmpty() && !next.equals(refreshToken)) {
            refreshToken = next;
            if (saver != null) saver.save(next);
        }
        return idToken;
    }

    static Err authError(Raw e) {
        if (e.offline()) return new Err(Err.OFFLINE, "No internet right now.");
        String m = e.text;
        if (m.contains("INVALID_LOGIN_CREDENTIALS") || m.contains("INVALID_PASSWORD") || m.contains("EMAIL_NOT_FOUND"))
            return new Err(Err.SIGN_IN, "That email and password don't match. If you use Google on the website, set a password for the phone app there first.");
        if (m.contains("INVALID_EMAIL")) return new Err(Err.SIGN_IN, "That doesn't look like an email address.");
        if (m.contains("MISSING_PASSWORD")) return new Err(Err.SIGN_IN, "Type your password.");
        if (m.contains("TOO_MANY_ATTEMPTS")) return new Err(Err.BUSY, "Too many tries. Wait a few minutes and try again.");
        if (m.contains("USER_DISABLED")) return new Err(Err.SIGN_IN, "This login has been turned off. Ask the dealership's owner.");
        if (m.contains("TOKEN_EXPIRED") || m.contains("USER_NOT_FOUND") || m.contains("INVALID_REFRESH_TOKEN") || m.contains("INVALID_GRANT_TYPE") || m.contains("MISSING_REFRESH_TOKEN"))
            return new Err(Err.SIGN_IN, "Your sign-in has ended. Sign in again to keep this phone up to date.");
        if (e.code == 429 || e.code >= 500) return new Err(Err.BUSY, "The sign-in service is busy. Try again in a minute.");
        return new Err(Err.BAD, "Couldn't sign in (" + e.code + ").");
    }

    // ---------- Reading and saving records ----------

    static final class Doc {
        String path, id, updateTime;
        JSONObject data;
    }

    private String docs() {
        return dataBase + "/projects/" + project + "/databases/(default)/documents";
    }

    String docName(String path) {
        return "projects/" + project + "/databases/(default)/documents/" + path;
    }

    /** One record, or null when it doesn't exist. */
    Doc get(String path) throws Err {
        try {
            return doc(object(call("GET", docs() + "/" + path, null)));
        } catch (Err e) {
            if (e.kind == Err.NOT_FOUND) return null;
            throw e;
        }
    }

    /** One page of a collection. Fills next[0] with the token for the next page ("" at the end). */
    List<Doc> page(String collection, int size, String[] next) throws Err {
        String url = docs() + "/" + collection + "?pageSize=" + size + (Fmt.empty(next[0]) ? "" : "&pageToken=" + enc(next[0]));
        JSONObject r = object(call("GET", url, null));
        next[0] = r.optString("nextPageToken");
        List<Doc> out = new ArrayList<>();
        JSONArray a = r.optJSONArray("documents");
        if (a != null) for (int i = 0; i < a.length(); i++) out.add(doc(a.optJSONObject(i)));
        return out;
    }

    /** Records changed on the server after a moment, oldest first. after is the last one of the previous page, or null. */
    List<Doc> changedSince(String parent, String collection, String since, Doc after, int size, String[] readTime) throws Err {
        try {
            JSONObject q = new JSONObject()
                    .put("from", new JSONArray().put(new JSONObject().put("collectionId", collection)))
                    .put("where", new JSONObject().put("fieldFilter", new JSONObject()
                            .put("field", new JSONObject().put("fieldPath", "rev")).put("op", "GREATER_THAN")
                            .put("value", new JSONObject().put("timestampValue", since))))
                    .put("orderBy", new JSONArray()
                            .put(new JSONObject().put("field", new JSONObject().put("fieldPath", "rev")).put("direction", "ASCENDING"))
                            .put(new JSONObject().put("field", new JSONObject().put("fieldPath", "__name__")).put("direction", "ASCENDING")))
                    .put("limit", size);
            if (after != null) {
                q.put("startAt", new JSONObject().put("before", false).put("values", new JSONArray()
                        .put(new JSONObject().put("timestampValue", rev(after)))
                        .put(new JSONObject().put("referenceValue", docName(after.path)))));
            }
            return query(parent, q, readTime);
        } catch (JSONException e) {
            throw new Err(Err.BAD, String.valueOf(e.getMessage()));
        }
    }

    static String rev(Doc d) {
        JSONObject t = d.data.optJSONObject("rev");
        return t == null ? "" : t.optString("__time");
    }

    /** The dealerships this login belongs to. */
    List<Doc> memberships() throws Err {
        try {
            JSONObject q = new JSONObject()
                    .put("from", new JSONArray().put(new JSONObject().put("collectionId", "members").put("allDescendants", true)))
                    .put("where", new JSONObject().put("fieldFilter", new JSONObject()
                            .put("field", new JSONObject().put("fieldPath", "uid")).put("op", "EQUAL")
                            .put("value", new JSONObject().put("stringValue", uid))));
            return query("", q, null);
        } catch (JSONException e) {
            throw new Err(Err.BAD, String.valueOf(e.getMessage()));
        }
    }

    /** Records of one collection, by one field and in one order. field and order may be empty. */
    List<Doc> find(String path, String field, String value, String order, boolean desc, int limit) throws Err {
        int cut = path.lastIndexOf('/');
        try {
            JSONObject q = new JSONObject().put("from", new JSONArray().put(new JSONObject().put("collectionId", path.substring(cut + 1))));
            if (!Fmt.empty(field)) q.put("where", new JSONObject().put("fieldFilter", new JSONObject().put("field", new JSONObject().put("fieldPath", field))
                    .put("op", "EQUAL").put("value", new JSONObject().put("stringValue", value))));
            if (!Fmt.empty(order)) q.put("orderBy", new JSONArray().put(new JSONObject().put("field", new JSONObject().put("fieldPath", order)).put("direction", desc ? "DESCENDING" : "ASCENDING")));
            q.put("limit", limit > 0 ? limit : 500);
            return query(cut < 0 ? "" : path.substring(0, cut), q, null);
        } catch (JSONException e) {
            throw new Err(Err.BAD, String.valueOf(e.getMessage()));
        }
    }

    private List<Doc> query(String parent, JSONObject q, String[] readTime) throws Err, JSONException {
        String r = call("POST", docs() + (parent.isEmpty() ? "" : "/" + parent) + ":runQuery", new JSONObject().put("structuredQuery", q).toString());
        List<Doc> out = new ArrayList<>();
        JSONArray a = new JSONArray(r);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            if (readTime != null && o.has("readTime")) readTime[0] = o.getString("readTime");
            if (o.has("document")) out.add(doc(o.getJSONObject("document")));
        }
        return out;
    }

    /** One change to send. */
    static final class Write {
        String path;
        JSONObject set;           // fields to write; null for a delete
        boolean merge;            // only touch the fields in set
        boolean stamp;            // also set rev to the server's time
        Boolean mustExist;        // true: only if it's there, false: only if it isn't
        String mustBeAt;          // only if it hasn't changed since this update time

        static Write create(String path, JSONObject set, boolean stamp) {
            Write w = new Write();
            w.path = path;
            w.set = set;
            w.stamp = stamp;
            w.mustExist = false;
            return w;
        }

        static Write change(String path, JSONObject set, String at, boolean stamp) {
            Write w = new Write();
            w.path = path;
            w.set = set;
            w.merge = true;
            w.mustBeAt = at;
            w.stamp = stamp;
            return w;
        }

        /** mode: set (all of it), merge (only these fields) or update (only these fields, and only if it's there). */
        static Write put(String path, JSONObject set, String mode) {
            Write w = new Write();
            w.path = path;
            w.set = set;
            w.merge = !"set".equals(mode);
            if ("update".equals(mode)) w.mustExist = true;
            return w;
        }

        static Write delete(String path) {
            Write w = new Write();
            w.path = path;
            return w;
        }
    }

    /** Sends changes together (all or none). Returns the server's update time for the first one. */
    String commit(Write... writes) throws Err {
        try {
            JSONArray a = new JSONArray();
            for (Write w : writes) {
                JSONObject o = new JSONObject();
                if (w.set == null) {
                    o.put("delete", docName(w.path));
                } else {
                    JSONObject fields = new JSONObject();
                    JSONArray mask = new JSONArray();
                    Iterator<String> it = w.set.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        fields.put(k, value(w.set.get(k)));
                        mask.put(fieldPath(k));
                    }
                    o.put("update", new JSONObject().put("name", docName(w.path)).put("fields", fields));
                    if (w.merge) o.put("updateMask", new JSONObject().put("fieldPaths", mask));
                    if (w.stamp) o.put("updateTransforms", new JSONArray().put(new JSONObject().put("fieldPath", "rev").put("setToServerValue", "REQUEST_TIME")));
                }
                if (w.mustBeAt != null) o.put("currentDocument", new JSONObject().put("updateTime", w.mustBeAt));
                else if (w.mustExist != null) o.put("currentDocument", new JSONObject().put("exists", w.mustExist.booleanValue()));
                a.put(o);
            }
            JSONObject r = object(call("POST", docs() + ":commit", new JSONObject().put("writes", a).toString()));
            JSONArray res = r.optJSONArray("writeResults");
            JSONObject first = res == null ? null : res.optJSONObject(0);
            String t = first == null ? "" : first.optString("updateTime");
            return t.isEmpty() ? r.optString("commitTime") : t;
        } catch (JSONException e) {
            throw new Err(Err.BAD, String.valueOf(e.getMessage()));
        }
    }

    static String newId() {
        String abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        java.security.SecureRandom r = new java.security.SecureRandom();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 20; i++) b.append(abc.charAt(r.nextInt(abc.length())));
        return b.toString();
    }

    // ---------- Firestore's way of writing values ----------

    private static String fieldPath(String k) {
        return k.matches("[A-Za-z_][A-Za-z0-9_]*") ? k : "`" + k.replace("\\", "\\\\").replace("`", "\\`") + "`";
    }

    static JSONObject value(Object v) throws JSONException {
        JSONObject o = new JSONObject();
        if (v == null || v == JSONObject.NULL) return o.put("nullValue", JSONObject.NULL);
        if (v instanceof Boolean) return o.put("booleanValue", v);
        if (v instanceof Integer || v instanceof Long) return o.put("integerValue", String.valueOf(v));
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            // The website saves whole numbers as integers; do the same.
            if (d == Math.rint(d) && Math.abs(d) < 9e15) return o.put("integerValue", String.valueOf((long) d));
            return o.put("doubleValue", d);
        }
        if (v instanceof JSONArray) {
            JSONArray in = (JSONArray) v, out = new JSONArray();
            for (int i = 0; i < in.length(); i++) out.put(value(in.get(i)));
            return o.put("arrayValue", new JSONObject().put("values", out));
        }
        if (v instanceof JSONObject) {
            JSONObject in = (JSONObject) v;
            if (in.has("__time")) return o.put("timestampValue", in.getString("__time"));
            JSONObject f = new JSONObject();
            Iterator<String> it = in.keys();
            while (it.hasNext()) {
                String k = it.next();
                f.put(k, value(in.get(k)));
            }
            return o.put("mapValue", new JSONObject().put("fields", f));
        }
        return o.put("stringValue", String.valueOf(v));
    }

    static Object plain(JSONObject v) throws JSONException {
        if (v.has("stringValue")) return v.getString("stringValue");
        if (v.has("integerValue")) return Long.parseLong(v.get("integerValue").toString());
        if (v.has("doubleValue")) {
            Object d = v.get("doubleValue");
            return d instanceof Number ? (Object) ((Number) d).doubleValue() : (Object) 0.0; // "NaN" and friends
        }
        if (v.has("booleanValue")) return v.getBoolean("booleanValue");
        if (v.has("timestampValue")) return new JSONObject().put("__time", v.getString("timestampValue"));
        if (v.has("arrayValue")) {
            JSONArray out = new JSONArray(), in = v.getJSONObject("arrayValue").optJSONArray("values");
            if (in != null) for (int i = 0; i < in.length(); i++) out.put(plain(in.getJSONObject(i)));
            return out;
        }
        if (v.has("mapValue")) return plainFields(v.getJSONObject("mapValue").optJSONObject("fields"));
        return JSONObject.NULL;
    }

    static JSONObject plainFields(JSONObject fields) throws JSONException {
        JSONObject out = new JSONObject();
        if (fields == null) return out;
        Iterator<String> it = fields.keys();
        while (it.hasNext()) {
            String k = it.next();
            out.put(k, plain(fields.getJSONObject(k)));
        }
        return out;
    }

    private Doc doc(JSONObject o) throws Err {
        try {
            Doc d = new Doc();
            String n = o.getString("name");
            d.path = n.substring(n.indexOf("/documents/") + 11);
            d.id = d.path.substring(d.path.lastIndexOf('/') + 1);
            d.updateTime = o.optString("updateTime");
            d.data = plainFields(o.optJSONObject("fields"));
            return d;
        } catch (JSONException e) {
            throw new Err(Err.BAD, "The website sent something this app can't read.");
        }
    }

    // ---------- HTTP ----------

    /** Offline or an answer that isn't 2xx. */
    static final class Raw extends Exception {
        final int code;
        final String text;

        Raw(int code, String text) {
            super(code + " " + text);
            this.code = code;
            this.text = text == null ? "" : text;
        }

        boolean offline() {
            return code == 0;
        }
    }

    private String call(String method, String url, String body) throws Err {
        for (int attempt = 0; ; attempt++) {
            try {
                return send(method, url, body, "application/json", token(attempt > 0));
            } catch (Raw e) {
                if (e.code == 401 && attempt == 0) continue; // the short-lived pass ran out: get a new one
                throw dataError(e);
            }
        }
    }

    static Err dataError(Raw e) {
        if (e.offline()) return new Err(Err.OFFLINE, "No internet right now.");
        String m = e.text;
        if (e.code == 401) return new Err(Err.SIGN_IN, "Your sign-in has ended. Sign in again to keep this phone up to date.");
        if (m.contains("RESOURCE_EXHAUSTED") || e.code == 429)
            return new Err(Err.BUSY, "The website's free daily limit is used up. Your changes stay on the phone and go out after it resets overnight.");
        if (m.contains("PERMISSION_DENIED") || e.code == 403) return new Err(Err.DENIED, "The website didn't allow that.");
        if (m.contains("ALREADY_EXISTS")) return new Err(Err.EXISTS, "Already there.");
        if (m.contains("FAILED_PRECONDITION") || m.contains("ABORTED") || e.code == 409) return new Err(Err.CHANGED, "It changed on the website at the same moment.");
        if (m.contains("NOT_FOUND") || e.code == 404) return new Err(Err.NOT_FOUND, "It's no longer on the website.");
        if (e.code >= 500) return new Err(Err.BUSY, "The website is busy. Trying again shortly.");
        return new Err(Err.BAD, "The website couldn't take that (" + e.code + ").");
    }

    /** The one place that touches the network. */
    String send(String method, String url, String body, String type, String bearer) throws Raw {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setUseCaches(false);
            if (bearer != null) c.setRequestProperty("Authorization", "Bearer " + bearer);
            if (body != null) {
                byte[] b = body.getBytes("UTF-8");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", type);
                c.setFixedLengthStreamingMode(b.length);
                c.getOutputStream().write(b);
            }
            int code = c.getResponseCode();
            String t = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            if (code >= 300) throw new Raw(code, t);
            return t;
        } catch (IOException e) {
            throw new Raw(0, String.valueOf(e.getMessage()));
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) return "";
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return o.toString("UTF-8");
        } finally {
            in.close();
        }
    }

    private static JSONObject object(String s) throws Err {
        try {
            return new JSONObject(s.isEmpty() ? "{}" : s);
        } catch (JSONException e) {
            // A Wi-Fi sign-in page answers with a web page instead of data.
            throw new Err(Err.OFFLINE, "No internet right now. The Wi-Fi may need you to sign in.");
        }
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    private static void put(JSONObject o, String k, Object v) {
        try {
            o.put(k, v);
        } catch (JSONException ignored) {
        }
    }

    // ---------- Server times ----------

    /** A server time moved by some seconds, for "changed since" questions. */
    static String shift(String serverTime, int seconds) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = f.parse(serverTime.substring(0, 19));
            return f.format(new Date(d.getTime() + seconds * 1000L)) + "Z";
        } catch (Exception e) {
            return "1970-01-01T00:00:00Z";
        }
    }
}
