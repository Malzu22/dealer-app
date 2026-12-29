package com.alzu.dealer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Making a pack of their own: search the forms, tick them, put them in order and save. */
public class PackActivity extends Activity {
    private static final String[] TYPES = {"", "cash", "bhph", "finance", "wholesale"};
    private static final String[] TYPES_L = {"No deal, I choose it myself", "Cash deals", "BHPH deals", "Outside finance deals", "Wholesale deals"};

    private Prefs prefs;
    private Packs.Pack was;
    private final List<String> items = new ArrayList<>();
    private String before, open = "";
    private EditText name, search;
    private Spinner type;
    private LinearLayout order, found;
    private TextView count;
    private View save;

    /** pack is the one to change, or null for a new one. */
    static void open(Activity a, Packs.Pack pack) {
        if (!Sync.mayChangePacks()) {
            new AlertDialog.Builder(a).setMessage("The dealership's packs are shared with everyone, so only the owner can make or change them.").setPositiveButton("OK", null).show();
            return;
        }
        a.startActivityForResult(new Intent(a, PackActivity.class).putExtra("pack", pack == null ? "" : pack.key()), Ui.REQ_PACK);
    }

    /** Which of their own packs to change. */
    static void choose(final Activity a, Prefs prefs) {
        final List<Packs.Pack> mine = new ArrayList<>();
        for (Packs.Pack p : Packs.all(prefs)) if (p.mine()) mine.add(p);
        if (mine.size() == 1) {
            open(a, mine.get(0));
            return;
        }
        String[] names = new String[mine.size()];
        for (int i = 0; i < names.length; i++) names[i] = mine.get(i).name();
        new AlertDialog.Builder(a).setTitle("Which pack?").setItems(names, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                open(a, mine.get(which));
            }
        }).setNegativeButton("Cancel", null).show();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.setup(this);
        prefs = new Prefs(this);
        was = Packs.find(Packs.all(prefs), Fmt.nz(getIntent().getStringExtra("pack")));
        if (was != null) items.addAll(was.all());
        setTitle(was == null ? "Make my own pack" : "Change this pack");
        LinearLayout page = Ui.page(this);
        page.addView(Ui.largeTitle(this, was == null ? "Make my own pack" : "Change this pack"));

        LinearLayout top = Ui.card(this);
        top.addView(Ui.step(this, 1, "Name it", null));
        name = Ui.field(top, "Pack name", was == null ? "" : was.name(), Ui.TEXT);
        type = Ui.choice(top, "Pick it for me on", TYPES_L, Ui.indexOf(TYPES, was == null ? "" : was.type()));
        page.addView(top);

        LinearLayout pick = Ui.card(this);
        pick.addView(Ui.step(this, 2, "Find and tick forms", null));
        search = Ui.field(pick, "Search forms, like title or odometer", "", Ui.TEXT);
        found = new LinearLayout(this);
        found.setOrientation(LinearLayout.VERTICAL);
        found.setPadding(0, Ui.dp(this, 8), 0, 0);
        pick.addView(found);
        page.addView(pick);

        LinearLayout put = Ui.card(this);
        LinearLayout h = Ui.step(this, 3, "Print order", null);
        count = Ui.muted(this, "");
        h.addView(count);
        put.addView(h);
        order = new LinearLayout(this);
        order.setOrientation(LinearLayout.VERTICAL);
        put.addView(order);
        TextView note = Ui.muted(this, was != null && !was.mine() ? "This is a starting pack, so papers the deal has to have are still added when it prints."
                : "This pack prints these forms and no others. A form the deal can't use, like a co-buyer form with no co-buyer, is left out.");
        note.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), 0, 0);
        put.addView(note);
        page.addView(put);

        save = Ui.primary(this, "Save pack", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
            }
        });
        page.addView(save, Ui.wide());
        if (was != null && was.mine()) {
            LinearLayout.LayoutParams lp = Ui.wide();
            lp.topMargin = Ui.dp(this, 8);
            page.addView(Ui.button(this, "Delete this pack", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    delete();
                }
            }), lp);
        }
        setContentView(Ui.scroll(this, page));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) {}
            public void afterTextChanged(Editable s) {
                showFound();
            }
        });
        showFound();
        showOrder();
        before = typed();
    }

    private String typed() {
        return Ui.str(name) + "/" + type.getSelectedItemPosition() + "/" + items;
    }

    /** What matches the search. With nothing typed, the sections to open. */
    private void showFound() {
        found.removeAllViews();
        boolean searching = !Ui.str(search).isEmpty();
        String section = "";
        for (final String k : Docs.library()) {
            if (!Packs.finds(k, Ui.str(search))) continue;
            final String in = Docs.section(k);
            if (!in.equals(section)) {
                section = in;
                if (searching) {
                    found.addView(Ui.header(this, section));
                } else {
                    if (found.getChildCount() > 0) found.addView(Ui.divider(this));
                    found.addView(sectionRow(in));
                }
            }
            if (!searching && !in.equals(open)) continue;
            CheckBox c = new CheckBox(this);
            c.setText(Docs.docName(k));
            c.setTextSize(15);
            c.setTextColor(Ui.ink(this));
            c.setPadding(Ui.dp(this, 6), Ui.dp(this, 9), 0, Ui.dp(this, 9));
            c.setChecked(items.contains(k));
            c.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean on = ((CheckBox) v).isChecked();
                    items.remove(k);
                    if (on) items.add(k);
                    showOrder();
                }
            });
            found.addView(c, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (found.getChildCount() == 0) found.addView(Ui.muted(this, "No forms match. Try one word, like title."));
    }

    private View sectionRow(final String name) {
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(this, 4), Ui.dp(this, 11), Ui.dp(this, 4), Ui.dp(this, 11));
        r.addView(Ui.text(this, name, 15, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView t = Ui.text(this, name.equals(open) ? "Hide" : "Show", 14, true);
        t.setTextColor(Ui.accent(this));
        r.addView(t);
        r.setContentDescription(name);
        r.setBackground(Ui.pressable(this, Ui.round(this, 0x00000000, 10), 10));
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open = name.equals(open) ? "" : name;
                showFound();
            }
        });
        return r;
    }

    private void showOrder() {
        order.removeAllViews();
        count.setText(items.size() + (items.size() == 1 ? " form" : " forms"));
        if (items.isEmpty()) {
            TextView t = Ui.muted(this, "Tick a form and it shows here.");
            t.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), 0, Ui.dp(this, 6));
            order.addView(t);
        }
        for (int i = 0; i < items.size(); i++) {
            final int at = i;
            final String k = items.get(i);
            String n = Docs.known(k) ? Docs.docName(k) : "A form that only prints on the website";
            if (i > 0) order.addView(Ui.divider(this));
            LinearLayout r = Ui.row(this);
            TextView t = Ui.text(this, (i + 1) + ".  " + n, 14, false);
            t.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
            r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (i > 0) r.addView(small("\u2191", "Move up: " + n, at, -1));
            if (i < items.size() - 1) r.addView(small("\u2193", "Move down: " + n, at, 1));
            r.addView(small("\u00D7", "Take out: " + n, at, 0));
            order.addView(r);
        }
    }

    private View small(String sign, String says, final int at, final int by) {
        TextView t = Ui.text(this, sign, 18, true);
        t.setTextColor(Ui.accent(this));
        t.setGravity(android.view.Gravity.CENTER);
        t.setContentDescription(says);
        t.setBackground(Ui.pressable(this, Ui.round(this, 0x00000000, 10), 10));
        t.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 44)));
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String k = items.remove(at);
                if (by != 0) items.add(at + by, k);
                showOrder();
                if (by == 0) showFound();
            }
        });
        return t;
    }

    private void save() {
        String bad = Packs.problem(Packs.all(prefs), was == null ? "" : was.id(), Ui.str(name), items);
        if (!bad.isEmpty()) {
            Toast.makeText(this, bad, Toast.LENGTH_LONG).show();
            return;
        }
        try {
            JSONObject o = was == null ? new JSONObject().put("id", "p" + Long.toString(System.currentTimeMillis(), 36)).put("mine", true) : new JSONObject(was.o.toString());
            o.put("name", Ui.str(name)).put("for", TYPES[type.getSelectedItemPosition()]).put("items", new JSONArray(items));
            send(new Packs.Pack(o), false, "Pack saved");
        } catch (JSONException e) {
            Toast.makeText(this, "It wasn't saved: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void delete() {
        new AlertDialog.Builder(this).setMessage("Delete the pack \"" + was.name() + "\"? The forms stay, and packs already printed stay in their deal jackets.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        send(was, true, "Pack deleted");
                    }
                }).setNegativeButton("Keep it", null).show();
    }

    private void send(final Packs.Pack p, final boolean gone, final String done) {
        if (!Sync.linked()) {
            try {
                Sync.savePack(prefs, p, gone);
                finished(done);
            } catch (Exception e) {
                Toast.makeText(this, "It wasn't saved: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
            return;
        }
        save.setEnabled(false);
        Sync.job(new Sync.Job() {
            @Override
            public void run() throws Exception {
                Sync.savePack(prefs, p, gone);
            }
        }, new Sync.Done() {
            @Override
            public void done(Exception problem) {
                if (isFinishing()) return;
                save.setEnabled(true);
                if (problem == null) finished(done);
                else new AlertDialog.Builder(PackActivity.this).setTitle("It wasn't saved").setMessage(Fmt.nz(problem.getMessage()) + " Try again when the phone is online.").setPositiveButton("OK", null).show();
            }
        });
    }

    private void finished(String done) {
        Toast.makeText(this, done, Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK);
        finish();
    }

    @Override
    public void onBackPressed() {
        if (typed().equals(before)) {
            finish();
            return;
        }
        new AlertDialog.Builder(this).setMessage("Leave without saving this pack?").setPositiveButton("Leave", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                finish();
            }
        }).setNegativeButton("Keep working", null).show();
    }
}
