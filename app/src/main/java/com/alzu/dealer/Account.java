package com.alzu.dealer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

/** Who is signed in on this phone, which dealership it shares with, and how far it has caught up. */
final class Account {
    private final SharedPreferences p;
    private final Secret secret;

    Account(Context c, String file, Secret secret) {
        p = c.getSharedPreferences(file, Context.MODE_PRIVATE);
        this.secret = secret;
    }

    // ---------- Sign-in ----------

    void signedIn(Cloud c) {
        p.edit().putString("token", secret.seal(c.refreshToken)).putString("uid", c.uid).putString("email", c.email).putString("login_name", c.name).apply();
    }

    void saveToken(String t) {
        p.edit().putString("token", secret.seal(t)).apply();
    }

    /** Puts the saved sign-in into a fresh connection. */
    void into(Cloud c) {
        c.refreshToken = secret.open(p.getString("token", ""));
        c.uid = p.getString("uid", "");
        c.email = p.getString("email", "");
        c.name = p.getString("login_name", "");
        c.saver = new Cloud.TokenSaver() {
            @Override
            public void save(String t) {
                saveToken(t);
            }
        };
    }

    String email() { return p.getString("email", ""); }
    String uid() { return p.getString("uid", ""); }

    // ---------- The dealership ----------

    /** True while this phone shares its records with a dealership. */
    boolean linked() { return p.getBoolean("linked", false); }
    /** Also set after signing out, while the records on the phone still belong to that dealership. */
    String dealer() { return p.getString("dealer", ""); }
    String dealerName() { return p.getString("dealer_name", ""); }
    String role() { return p.getString("role", ""); }
    boolean manager() { return "owner".equals(role()) || "manager".equals(role()); }

    String who() {
        String n = p.getString("name", "");
        return !n.isEmpty() ? n : !p.getString("login_name", "").isEmpty() ? p.getString("login_name", "") : email();
    }

    void link(String dealer, String dealerName) {
        SharedPreferences.Editor e = p.edit().putBoolean("linked", true).putBoolean("removed", false).putString("dealer", dealer).putString("dealer_name", dealerName);
        for (String t : Db.TABLES) e.remove("full_" + t); // read everything once more
        e.apply();
    }

    void member(String role, String name) {
        p.edit().putString("role", Fmt.nz(role)).putString("name", Fmt.nz(name)).apply();
    }

    void dealerDoc(JSONObject d) {
        JSONObject add = d.optJSONObject("addons");
        p.edit().putString("dealer_name", d.optString("name")).putString("slug", d.optString("slug"))
                .putBoolean("site", add != null && add.optBoolean("website")).putLong("checked", System.currentTimeMillis()).apply();
    }

    /** The dealership's public website, or "" when it has none. */
    String slug() { return p.getBoolean("site", false) ? p.getString("slug", "") : ""; }
    long checked() { return p.getLong("checked", 0); }

    /** Stops sharing. The records stay on the phone and remember where they belong. */
    void signOut() {
        p.edit().putBoolean("linked", false).remove("token").remove("checked").apply();
    }

    /** Stops sharing and forgets the dealership, for when the records on the phone no longer belong to it. */
    void forget() {
        p.edit().clear().apply();
    }

    boolean removed() { return p.getBoolean("removed", false); }
    void setRemoved(boolean b) { p.edit().putBoolean("removed", b).apply(); }

    // ---------- How far it has caught up ----------

    String cursor(String table) { return p.getString("cursor_" + table, ""); }
    long full(String table) { return p.getLong("full_" + table, 0); }

    void caughtUp(String table, String cursor, boolean full) {
        SharedPreferences.Editor e = p.edit().putString("cursor_" + table, cursor);
        if (full) e.putLong("full_" + table, System.currentTimeMillis());
        e.apply();
    }

    long lastOk() { return p.getLong("last_ok", 0); }
    void setLastOk() { p.edit().putLong("last_ok", System.currentTimeMillis()).apply(); }
}
