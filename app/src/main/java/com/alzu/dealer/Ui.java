package com.alzu.dealer;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.Calendar;
import java.util.Date;

/** Small helpers for building screens in code. */
final class Ui {
    static final int BLUE = 0xFF1F6FEB;
    static final int GREEN = 0xFF1A7F37;
    static final int ORANGE = 0xFFD9822B;
    static final int RED = 0xFFCF222E;
    static final int PURPLE = 0xFF8250DF;
    static final int CARD = 0x1A888888;

    static final int REQ_SCAN_VIN = 41;
    static final int REQ_SCAN_LICENSE = 42;
    static final int REQ_PICK_CUSTOMER = 43;
    static final int REQ_PICK_VEHICLE = 44;
    static final int REQ_BACKUP = 45;
    static final int REQ_RESTORE = 46;
    static final int REQ_CSV = 47;

    private Ui() {}

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context c, String s, float sp, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    static TextView muted(Context c, String s) {
        TextView t = text(c, s, 13, false);
        t.setAlpha(0.7f);
        return t;
    }

    static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, 14);
        l.setPadding(p, p, p, p);
        l.setBackground(round(c, CARD, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 12);
        l.setLayoutParams(lp);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    /** A count tile like DealerCenter's dashboard. */
    static View tile(Context c, String label, int count, int color, View.OnClickListener click) {
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        int p = dp(c, 8);
        t.setPadding(p, dp(c, 12), p, dp(c, 12));
        t.setBackground(round(c, (color & 0x00FFFFFF) | 0x22000000, 12));
        TextView n = text(c, String.valueOf(count), 26, true);
        n.setTextColor(color);
        n.setGravity(Gravity.CENTER);
        TextView l = text(c, label, 12, false);
        l.setGravity(Gravity.CENTER);
        t.addView(n);
        t.addView(l);
        t.setContentDescription(label + " " + count);
        t.setOnClickListener(click);
        LinearLayout.LayoutParams lp = weight(1);
        int m = dp(c, 4);
        lp.setMargins(m, m, m, m);
        t.setLayoutParams(lp);
        return t;
    }

    static Button button(Context c, String label, View.OnClickListener click) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(click);
        return b;
    }

    static Button primary(Context c, String label, View.OnClickListener click) {
        Button b = button(c, label, click);
        b.setTextColor(0xFFFFFFFF);
        b.setBackground(round(c, BLUE, 10));
        return b;
    }

    static ScrollView scroll(Activity a, View content) {
        ScrollView s = new ScrollView(a);
        s.setFillViewport(true);
        s.addView(content);
        return s;
    }

    static LinearLayout page(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, 14);
        l.setPadding(p, p, p, dp(c, 40));
        return l;
    }

    static TextView header(Context c, String s) {
        TextView t = text(c, s, 15, true);
        t.setPadding(0, dp(c, 10), 0, dp(c, 6));
        return t;
    }

    // ---------- Form fields ----------

    static final int TEXT = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS;
    static final int PLAIN = InputType.TYPE_CLASS_TEXT;
    static final int CAPS = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
    static final int MONEY = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
    static final int NUMBER = InputType.TYPE_CLASS_NUMBER;
    static final int PHONE = InputType.TYPE_CLASS_PHONE;
    static final int EMAIL = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
    static final int MULTI = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;

    /** Label above an input. Returns the input. */
    static EditText field(ViewGroup parent, String label, String value, int type) {
        Context c = parent.getContext();
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(c, 4), 0, 0);
        TextView l = muted(c, label);
        EditText e = new EditText(c);
        e.setInputType(type);
        e.setText(value == null ? "" : value);
        e.setHint(label);
        e.setContentDescription(label);
        if (type == MULTI) {
            e.setMinLines(2);
            e.setGravity(Gravity.TOP | Gravity.START);
        } else {
            e.setSingleLine(true);
        }
        box.addView(l);
        box.addView(e);
        parent.addView(box, parent instanceof LinearLayout && ((LinearLayout) parent).getOrientation() == LinearLayout.HORIZONTAL
                ? weight(1) : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }

    static String money(double v) {
        return v == 0 ? "" : Fmt.num(v);
    }

    /** Date field that opens a calendar on tap. Stores yyyy-MM-dd. */
    static EditText dateField(final ViewGroup parent, String label, String value) {
        final EditText e = field(parent, label, value, InputType.TYPE_NULL);
        e.setFocusable(false);
        e.setHint("Tap to pick");
        e.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Calendar cal = Calendar.getInstance();
                Date d = Fmt.parseIso(e.getText().toString());
                if (d != null) cal.setTime(d);
                DatePickerDialog dlg = new DatePickerDialog(parent.getContext(), new DatePickerDialog.OnDateSetListener() {
                    @Override
                    public void onDateSet(android.widget.DatePicker view, int y, int m, int day) {
                        e.setText(String.format(java.util.Locale.US, "%04d-%02d-%02d", y, m + 1, day));
                    }
                }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));
                dlg.setButton(DatePickerDialog.BUTTON_NEUTRAL, "Clear", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d2, int which) {
                        e.setText("");
                    }
                });
                dlg.show();
            }
        });
        return e;
    }

    static Spinner choice(ViewGroup parent, String label, String[] labels, int selected) {
        Context c = parent.getContext();
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(c, 4), 0, 0);
        box.addView(muted(c, label));
        Spinner s = new Spinner(c);
        ArrayAdapter<String> a = new ArrayAdapter<>(c, android.R.layout.simple_spinner_item, labels);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        s.setSelection(Math.max(0, selected));
        s.setContentDescription(label);
        box.addView(s);
        parent.addView(box, parent instanceof LinearLayout && ((LinearLayout) parent).getOrientation() == LinearLayout.HORIZONTAL
                ? weight(1) : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return s;
    }

    static int indexOf(String[] keys, String key) {
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(key)) return i;
        return 0;
    }

    static String str(EditText e) {
        return e.getText().toString().trim();
    }

    static double num(EditText e) {
        return Fmt.parse(e.getText().toString());
    }

    // ---------- Barcode scanning (on the phone, ZXing) ----------

    static void scan(Activity a, int request, String formats, String prompt) {
        Intent i = new Intent(a, ScanActivity.class);
        i.setAction("com.google.zxing.client.android.SCAN");
        i.putExtra("SCAN_FORMATS", formats);
        i.putExtra("PROMPT_MESSAGE", prompt);
        i.putExtra("SCAN_ORIENTATION_LOCKED", false);
        i.putExtra("BEEP_ENABLED", true);
        i.putExtra("TRY_HARDER", true);
        a.startActivityForResult(i, request);
    }

    static String scanResult(Intent data) {
        return data == null ? null : data.getStringExtra("SCAN_RESULT");
    }

    // ---------- Labels ----------

    static final String[] VEHICLE_STATUS = {"available", "pending", "sold"};
    static final String[] VEHICLE_STATUS_L = {"Available", "Pending deal", "Sold"};
    static final String[] TITLE = {"in_hand", "missing", "at_dmv"};
    static final String[] TITLE_L = {"Title in hand", "Title missing", "Title at DMV / in process"};
    static final String[] CUST_STATUS = {"lead", "active", "sold", "lost"};
    static final String[] CUST_STATUS_L = {"Lead", "Working", "Sold", "Lost"};
    static final String[] DEAL_TYPE = {"cash", "bhph", "finance"};
    static final String[] DEAL_TYPE_L = {"Cash", "BHPH (in-house)", "Outside finance"};
    static final String[] STAGE = {"pending", "in_transit", "sold", "cancelled"};
    static final String[] STAGE_L = {"Pending", "Contract in transit", "Sold / funded", "Cancelled"};

    static String label(String[] keys, String[] labels, String key) {
        return labels[indexOf(keys, key)];
    }
}
