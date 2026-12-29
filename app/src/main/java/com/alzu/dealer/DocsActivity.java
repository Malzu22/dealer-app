package com.alzu.dealer;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/** All the documents in one place: the deal packs, the official Texas forms and blank forms to print. */
public class DocsActivity extends Activity {

    private Prefs prefs;
    private LinearLayout packs;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.setup(this);
        prefs = new Prefs(this);
        setTitle("Documents");
        LinearLayout page = Ui.page(this);
        page.addView(Ui.largeTitle(this, "Documents"));
        TextView intro = Ui.muted(this, "Open a deal and tap Print the paperwork to fill a pack with the buyer and car. Here you can make your own packs, see what each one holds and print blank copies.");
        intro.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), Ui.dp(this, 12));
        page.addView(intro);

        page.addView(Ui.header(this, "Deal packs"));
        page.addView(Ui.primary(this, "Make my own pack", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PackActivity.open(DocsActivity.this, null);
            }
        }), Ui.wide());
        packs = new LinearLayout(this);
        packs.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams pl = Ui.wide();
        pl.topMargin = Ui.dp(this, 12);
        page.addView(packs, pl);
        showPacks();

        page.addView(Ui.header(this, "Blank forms"));
        LinearLayout bl = Ui.card(this);
        for (String key : Docs.BLANK_FORMS) addForm(bl, key);
        page.addView(bl);

        page.addView(Ui.header(this, "Official state and IRS forms"));
        TextView note = Ui.muted(this, "The real forms, built into the app. From a deal they print filled in with your dealership, the car and the buyer; here they print blank.");
        note.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), Ui.dp(this, 8));
        page.addView(note);
        String cat = "";
        LinearLayout tx = null;
        for (String key : official()) {
            if (tx == null || !OfficialForms.category(key).equals(cat)) {
                cat = OfficialForms.category(key);
                tx = Ui.card(this);
                tx.addView(Ui.text(this, cat, 13, true));
                page.addView(tx);
            }
            addForm(tx, key);
        }
        LinearLayout more = Ui.card(this);
        more.addView(link("All TxDMV forms", Docs.URL_FORMS));
        more.addView(Ui.divider(this));
        more.addView(link("All Comptroller property tax forms", Docs.URL_TAX_FORMS));
        page.addView(more);

        TextView foot = Ui.muted(this, "KBB and Black Book value pages print from those services.");
        foot.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 20));
        page.addView(foot);
        setContentView(Ui.scroll(this, page));
    }

    /** Their own packs first, newest on top, then the starting ones. */
    private void showPacks() {
        packs.removeAllViews();
        java.util.List<Packs.Pack> l = new java.util.ArrayList<>();
        for (Packs.Pack p : Packs.all(prefs)) if (p.mine()) l.add(0, p);
        for (Packs.Pack p : Packs.all(prefs)) if (!p.mine()) l.add(p);
        for (final Packs.Pack pack : l) {
            LinearLayout c = Ui.card(this);
            LinearLayout head = Ui.row(this);
            head.addView(Ui.iconCircle(this, R.drawable.ic_deal, pack.mine() ? Ui.GREEN : Ui.accent(this), 38));
            LinearLayout tx = new LinearLayout(this);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(Ui.dp(this, 12), 0, 0, 0);
            tx.addView(Ui.text(this, pack.name(), 17, true));
            String t = pack.type().isEmpty() ? "" : "Picked for you on " + Ui.label(Ui.DEAL_TYPE, Ui.DEAL_TYPE_L, pack.type()) + " deals";
            TextView note = Ui.muted(this, (pack.mine() ? "Your own pack" : "") + (pack.mine() && !t.isEmpty() ? "  \u00B7  " : "") + t);
            note.setTextSize(12.5f);
            tx.addView(note);
            head.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            c.addView(head);
            java.util.List<String> items = pack.items();
            StringBuilder list = new StringBuilder();
            for (int i = 0; i < items.size(); i++) {
                if (i > 0) list.append('\n');
                list.append(i + 1).append(".  ").append(Docs.docName(items.get(i)));
                if (Docs.isOfficial(items.get(i))) list.append("  (official)");
            }
            if (!pack.mine()) list.append("\nPlus what the deal calls for, such as trade-in papers.");
            TextView body = Ui.text(this, list.toString(), 14, false);
            body.setLineSpacing(Ui.dp(this, 3), 1f);
            body.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), 0, Ui.dp(this, 10));
            c.addView(body);
            c.addView(Ui.button(this, "Print blank " + (pack.mine() ? pack.name() : pack.name().toLowerCase(java.util.Locale.US)), new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openBlank(pack.key());
                }
            }));
            if (pack.mine()) {
                View ch = Ui.button(this, "Change this pack", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        PackActivity.open(DocsActivity.this, pack);
                    }
                });
                ch.setContentDescription("Change " + pack.name());
                c.addView(ch);
            }
            packs.addView(c);
        }
    }

    @Override
    protected void onActivityResult(int request, int result, android.content.Intent data) {
        super.onActivityResult(request, result, data);
        if (request == Ui.REQ_PACK && result == RESULT_OK) showPacks();
    }

    /** The official forms, section by section. The power of attorney and the transfer notice are listed once: blank, they're the same page. */
    private static java.util.List<String> official() {
        java.util.List<String> cats = new java.util.ArrayList<>(), out = new java.util.ArrayList<>(), all = OfficialForms.keys();
        all.removeAll(java.util.Arrays.asList(Docs.TX_POA_CO, Docs.TX_POA_TRADE, Docs.TX_VTN_TRADE));
        for (String k : all) if (!cats.contains(OfficialForms.category(k))) cats.add(OfficialForms.category(k));
        for (String cat : cats) for (String k : all) if (cat.equals(OfficialForms.category(k))) out.add(k);
        return out;
    }

    private void addForm(LinearLayout card, final String key) {
        if (card.getChildCount() > 0) card.addView(Ui.divider(this));
        card.addView(row(Docs.docName(key), R.drawable.ic_doc, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openBlank(key);
            }
        }));
    }

    private View link(String label, final String url) {
        return row(label, R.drawable.ic_doc, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Ui.openUrl(DocsActivity.this, url);
            }
        });
    }

    private View row(String label, int icon, View.OnClickListener click) {
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8));
        r.addView(Ui.iconCircle(this, icon, Ui.accent(this), 34));
        TextView t = Ui.text(this, label, 15, true);
        t.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 6), 0);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r.addView(Ui.icon(this, R.drawable.ic_chevron, Ui.sub(this), 20));
        r.setBackground(Ui.pressable(this, Ui.round(this, 0x00000000, 10), 10));
        r.setContentDescription(label);
        r.setOnClickListener(click);
        return r;
    }

    private void openBlank(String key) {
        try {
            File f = Docs.blank(this, key, prefs);
            DocViewActivity.open(this, f, (Docs.isPack(key) ? Docs.pack(key, null, null, prefs).name() : Docs.docName(key)) + " · blank");
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't make the form: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
