package com.alzu.dealer;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.file.Files;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/**
 * A stand-in for the website's servers: Google's Firestore emulator with the real database rules, and a small
 * sign-in server that knows a few made-up people. Tests only; nothing here talks to the live project.
 */
final class FakeCloud {
    static final String PROJECT = "demo-dealer-desk";
    private static FakeCloud running;

    final int port;
    final ServerSocket auth;
    /** email → {password, uid, name} */
    final Map<String, String[]> people = new HashMap<>();
    /** Accounts whose sign-in was ended. */
    final java.util.Set<String> ended = new java.util.HashSet<>();

    /** Null when the emulator isn't on this machine (-Demu=path to the jar). */
    static synchronized FakeCloud get() throws Exception {
        String jar = System.getProperty("emu", "");
        if (jar.isEmpty() || !new File(jar).exists()) return null;
        if (running == null) running = new FakeCloud(jar);
        return running;
    }

    private FakeCloud(String jar) throws Exception {
        ServerSocket s = new ServerSocket(0);
        port = s.getLocalPort();
        s.close();
        final Process p = new ProcessBuilder(new File(System.getProperty("java.home"), "bin/java").getPath(), "-jar", jar, "--host", "127.0.0.1", "--port", String.valueOf(port))
                .redirectErrorStream(true).redirectOutput(File.createTempFile("firestore", ".log")).start();
        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
            @Override
            public void run() {
                p.destroy();
            }
        }));
        for (int i = 0; ; i++) {
            try {
                http("GET", "http://127.0.0.1:" + port + "/", null, null);
                break;
            } catch (Exception e) {
                if (i > 100) throw e;
                Thread.sleep(200);
            }
        }
        auth = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                while (true) {
                    try {
                        Socket one = auth.accept();
                        try {
                            answer(one);
                        } finally {
                            one.close();
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            }
        });
        t.setDaemon(true);
        t.start();
        rules(null);
    }

    /** Loads the rules the website publishes; null for the repository's own file. */
    void rules(String text) throws Exception {
        if (text == null) {
            File f = new File(System.getProperty("rules", ""));
            for (String up : new String[]{"firestore.rules", "../firestore.rules", "../../firestore.rules"}) if (!f.exists()) f = new File(up);
            text = new String(Files.readAllBytes(f.toPath()), "UTF-8");
        }
        JSONObject body = new JSONObject().put("rules", new JSONObject().put("files", new org.json.JSONArray().put(new JSONObject().put("name", "firestore.rules").put("content", text))));
        http("PUT", "http://127.0.0.1:" + port + "/emulator/v1/projects/" + PROJECT + ":securityRules", body.toString(), null);
    }

    void clear() throws Exception {
        http("DELETE", "http://127.0.0.1:" + port + "/emulator/v1/projects/" + PROJECT + "/databases/(default)/documents", null, null);
        people.clear();
        ended.clear();
    }

    void person(String email, String password, String uid, String name) {
        people.put(email, new String[]{password, uid, name});
    }

    Cloud connection() {
        Cloud c = new Cloud();
        c.project = PROJECT;
        c.apiKey = "test";
        c.dataBase = "http://127.0.0.1:" + port + "/v1";
        c.authBase = c.tokenBase = "http://127.0.0.1:" + auth.getLocalPort() + "/v1";
        return c;
    }

    /** Writes straight into the database, past the rules, to set the scene. */
    Cloud admin() {
        Cloud c = new Cloud() {
            @Override
            String send(String method, String url, String body, String type, String bearer) throws Raw {
                return super.send(method, url, body, type, "owner");
            }
        };
        c.project = PROJECT;
        c.dataBase = "http://127.0.0.1:" + port + "/v1";
        c.tokenBase = "http://127.0.0.1:" + auth.getLocalPort() + "/v1";
        c.refreshToken = "admin";
        return c;
    }

    /** Just enough of a web server for the three sign-in calls. */
    private void answer(Socket x) throws Exception {
        InputStream in = x.getInputStream();
        StringBuilder head = new StringBuilder();
        int b0;
        while (head.indexOf("\r\n\r\n") < 0 && (b0 = in.read()) >= 0) head.append((char) b0);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)content-length: *(\\d+)").matcher(head);
        byte[] raw = new byte[m.find() ? Integer.parseInt(m.group(1)) : 0];
        for (int got = 0, n; got < raw.length && (n = in.read(raw, got, raw.length - got)) > 0; ) got += n;
        String body = new String(raw, "UTF-8"), path = head.toString().split(" ")[1].split("\\?")[0];
        if (path.endsWith(":signInWithPassword")) {
            JSONObject b = new JSONObject(body);
            String[] who = people.get(b.optString("email").toLowerCase(java.util.Locale.US));
            if (who == null || !who[0].equals(b.optString("password"))) {
                reply(x, 400, "{\"error\":{\"code\":400,\"message\":\"INVALID_LOGIN_CREDENTIALS\"}}");
                return;
            }
            reply(x, 200, new JSONObject().put("idToken", token(who[1], b.optString("email"))).put("refreshToken", "r:" + b.optString("email")).put("expiresIn", "3600")
                    .put("localId", who[1]).put("email", b.optString("email")).put("displayName", who[2]).toString());
        } else if (path.endsWith("/token")) {
            String email = java.net.URLDecoder.decode(body.replaceAll(".*refresh_token=r?%?3?A?:?", ""), "UTF-8");
            if (body.contains("refresh_token=admin")) {
                reply(x, 200, new JSONObject().put("id_token", "owner").put("expires_in", "3600").toString());
            } else if (ended.contains(email) || !people.containsKey(email)) {
                reply(x, 400, "{\"error\":{\"code\":400,\"message\":\"TOKEN_EXPIRED\"}}");
            } else {
                reply(x, 200, new JSONObject().put("id_token", token(people.get(email)[1], email)).put("refresh_token", "r:" + email).put("expires_in", "3600").toString());
            }
        } else if (path.endsWith(":sendOobCode")) {
            reply(x, 200, "{}");
        } else {
            reply(x, 404, "{}");
        }
    }

    /** The emulator takes unsigned tokens. */
    static String token(String uid, String email) throws Exception {
        long now = System.currentTimeMillis() / 1000;
        JSONObject b = new JSONObject().put("iss", "https://securetoken.google.com/" + PROJECT).put("aud", PROJECT).put("sub", uid).put("user_id", uid)
                .put("email", email).put("email_verified", true).put("iat", now).put("exp", now + 3600).put("auth_time", now)
                .put("firebase", new JSONObject().put("sign_in_provider", "password").put("identities", new JSONObject()));
        Base64.Encoder e = Base64.getUrlEncoder().withoutPadding();
        return e.encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes("UTF-8")) + "." + e.encodeToString(b.toString().getBytes("UTF-8")) + ".";
    }

    private static void reply(Socket x, int code, String s) throws Exception {
        byte[] b = s.getBytes("UTF-8");
        x.getOutputStream().write(("HTTP/1.1 " + code + " X\r\nContent-Type: application/json\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
        x.getOutputStream().write(b);
        x.getOutputStream().flush();
    }

    static String read(InputStream in) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while (in != null && (n = in.read(buf)) > 0) o.write(buf, 0, n);
        return o.toString("UTF-8");
    }

    static String http(String method, String url, String body, String bearer) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        if (bearer != null) c.setRequestProperty("Authorization", "Bearer " + bearer);
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.getOutputStream().write(body.getBytes("UTF-8"));
        }
        int code = c.getResponseCode();
        String t = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
        if (code >= 300) throw new Exception(method + " " + url + " gave " + code + ": " + t);
        return t;
    }
}
