package com.alzu.dealer;

import android.content.Context;
import android.content.SharedPreferences;

/** Dealer settings kept on the phone. */
final class Prefs {
    private final SharedPreferences p;

    Prefs(Context c) {
        p = c.getSharedPreferences("dealer_settings", Context.MODE_PRIVATE);
    }

    String dealerName() { return p.getString("dealer_name", "Adam Sports Car"); }
    double taxRate() { return p.getFloat("tax_rate", 6.25f); }
    double docFee() { return p.getFloat("doc_fee", 150f); }
    double titleFees() { return p.getFloat("title_fees", 0f); }
    double defaultApr() { return p.getFloat("default_apr", 18f); }
    int attentionDays() { return p.getInt("attention_days", 60); }
    boolean vinOnline() { return p.getBoolean("vin_online", true); }
    String lastBackup() { return p.getString("last_backup", ""); }

    void save(String dealerName, double tax, double doc, double title, double apr, int days, boolean vinOnline) {
        p.edit()
                .putString("dealer_name", dealerName)
                .putFloat("tax_rate", (float) tax)
                .putFloat("doc_fee", (float) doc)
                .putFloat("title_fees", (float) title)
                .putFloat("default_apr", (float) apr)
                .putInt("attention_days", days)
                .putBoolean("vin_online", vinOnline)
                .apply();
    }

    void setLastBackup(String when) {
        p.edit().putString("last_backup", when).apply();
    }
}
