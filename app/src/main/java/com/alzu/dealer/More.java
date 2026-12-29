package com.alzu.dealer;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Form fields for details the website keeps that have no column on the phone. Only a field the person changed is
 * written back, so a value this app doesn't recognise stays as it is.
 */
final class More {
    static final int YEAR = -10, WHOLE = -11, AMOUNT = -12;

    private static final class Entry {
        String key, start;
        String[] keys;
        EditText text;
        Spinner choice;
        boolean number;

        String now() {
            return choice != null ? keys[choice.getSelectedItemPosition()] : Ui.str(text);
        }
    }

    private final Db.Rec rec;
    private final List<Entry> all = new ArrayList<>();

    More(Db.Rec rec) {
        this.rec = rec;
    }

    /** type is one of Ui's text types, or YEAR, WHOLE or AMOUNT for numbers. */
    EditText field(ViewGroup parent, String key, String label, int type) {
        Entry e = new Entry();
        e.key = key;
        e.number = type <= YEAR;
        double n = e.number ? rec.num(key) : 0;
        String value = e.number ? (n == 0 ? "" : Fmt.rate(n)) : rec.get(key);
        e.text = Ui.field(parent, label, value, type == AMOUNT ? Ui.MONEY : e.number ? Ui.NUMBER : type);
        e.start = e.now();
        all.add(e);
        return e.text;
    }

    EditText date(ViewGroup parent, String key, String label) {
        Entry e = new Entry();
        e.key = key;
        e.text = Ui.dateField(parent, label, rec.get(key));
        e.start = e.now();
        all.add(e);
        return e.text;
    }

    Spinner choice(ViewGroup parent, String key, String label, String[] keys, String[] labels) {
        Entry e = new Entry();
        e.key = key;
        e.keys = keys;
        e.choice = Ui.choice(parent, label, labels, Ui.indexOf(keys, rec.get(key)));
        e.start = e.now();
        all.add(e);
        return e.choice;
    }

    /** Puts what was changed into the record. */
    void save() {
        for (Entry e : all) {
            String v = e.now();
            if (v.equals(e.start)) continue;
            if (e.number) {
                double n = Fmt.parse(v);
                if (n == Math.rint(n)) rec.set(e.key, (long) n);
                else rec.set(e.key, n);
            } else {
                rec.set(e.key, v);
            }
            e.start = v;
        }
    }

    /** A card that opens and closes, for details not needed on every car, customer or deal. */
    static LinearLayout fold(final Activity a, ViewGroup page, final String title, String note, boolean open) {
        LinearLayout card = Ui.card(a);
        page.addView(card);
        return part(a, card, title, note, open);
    }

    /** The same inside a card that's already there. */
    static LinearLayout part(final Activity a, ViewGroup card, final String title, String note, boolean open) {
        final LinearLayout inside = new LinearLayout(a);
        inside.setOrientation(LinearLayout.VERTICAL);
        final LinearLayout head = Ui.row(a);
        head.setPadding(Ui.dp(a, 4), Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 6));
        LinearLayout tx = new LinearLayout(a);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Ui.title(a, title));
        if (!Fmt.empty(note)) tx.addView(Ui.muted(a, note));
        head.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final TextView show = Ui.text(a, open ? "Hide" : "Show", 14, true);
        show.setTextColor(Ui.accent(a));
        head.addView(show);
        head.setContentDescription(title);
        head.setBackground(Ui.pressable(a, Ui.round(a, 0x00000000, 10), 10));
        head.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean on = inside.getVisibility() != View.VISIBLE;
                inside.setVisibility(on ? View.VISIBLE : View.GONE);
                show.setText(on ? "Hide" : "Show");
            }
        });
        inside.setVisibility(open ? View.VISIBLE : View.GONE);
        card.addView(head);
        card.addView(inside);
        return inside;
    }
}
