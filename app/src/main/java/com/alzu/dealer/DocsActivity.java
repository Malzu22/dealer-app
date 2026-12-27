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

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.setup(this);
        prefs = new Prefs(this);
        setTitle("Documents");
        LinearLayout page = Ui.page(this);
        page.addView(Ui.largeTitle(this, "Documents"));
        TextView intro = Ui.muted(this, "Open a deal and tap Print to fill a pack with the buyer and car. Here you can see what each pack holds and print blank copies.");
        intro.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), Ui.dp(this, 12));
        page.addView(intro);

        page.addView(Ui.header(this, "Deal packs"));
        for (final String pack : Docs.PACKS) {
            LinearLayout c = Ui.card(this);
            LinearLayout head = Ui.row(this);
            head.addView(Ui.iconCircle(this, R.drawable.ic_deal, Ui.accent(this), 38));
            LinearLayout tx = new LinearLayout(this);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(Ui.dp(this, 12), 0, 0, 0);
            tx.addView(Ui.text(this, Docs.packName(pack), 17, true));
            TextView note = Ui.muted(this, Docs.packNote(pack));
            note.setTextSize(12.5f);
            tx.addView(note);
            head.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            c.addView(head);
            java.util.List<String> items = Docs.packList(pack);
            StringBuilder list = new StringBuilder();
            for (int i = 0; i < items.size(); i++) {
                if (i > 0) list.append('\n');
                list.append(i + 1).append(".  ").append(Docs.docName(items.get(i)));
                if (Docs.isOfficial(items.get(i))) list.append("  (TxDMV)");
            }
            list.append("\nPlus what the deal calls for, such as trade-in or co-buyer papers.");
            TextView l = Ui.text(this, list.toString(), 14, false);
            l.setLineSpacing(Ui.dp(this, 3), 1f);
            l.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), 0, Ui.dp(this, 10));
            c.addView(l);
            View btn = Ui.button(this, "Print blank " + Docs.packName(pack).toLowerCase(java.util.Locale.US), new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openBlank(pack);
                }
            });
            c.addView(btn);
            page.addView(c);
        }

        page.addView(Ui.header(this, "Official state and IRS forms"));
        LinearLayout tx = Ui.card(this);
        tx.addView(Ui.muted(this, "The real state forms, built into the app. From a deal they print filled in with your dealership and the buyer; here they print blank. The others open on the state or IRS website."));
        tx.addView(row(Docs.docName(Docs.TX_130U), R.drawable.ic_doc, new View.OnClickListener() {
            @Override
            public void onClick(View v) { openBlank(Docs.TX_130U); }
        }));
        tx.addView(Ui.divider(this));
        tx.addView(row(Docs.docName(Docs.TX_POA), R.drawable.ic_doc, new View.OnClickListener() {
            @Override
            public void onClick(View v) { openBlank(Docs.TX_POA); }
        }));
        tx.addView(Ui.divider(this));
        tx.addView(row(Docs.docName(Docs.TX_REBUILT), R.drawable.ic_doc, new View.OnClickListener() {
            @Override
            public void onClick(View v) { openBlank(Docs.TX_REBUILT); }
        }));
        tx.addView(Ui.divider(this));
        tx.addView(link("Repossessed vehicle affidavit (Form VTR-264)", Docs.URL_REPO));
        tx.addView(Ui.divider(this));
        tx.addView(link("Statement of fact (Form VTR-130-SOF)", Docs.URL_SOF));
        tx.addView(Ui.divider(this));
        tx.addView(link("Out-of-state buyer tax exemption (Comptroller 14-312)", Docs.URL_14312));
        tx.addView(Ui.divider(this));
        tx.addView(link("Cash over $10,000 report (IRS Form 8300)", Docs.URL_8300));
        tx.addView(Ui.divider(this));
        tx.addView(link("All TxDMV forms", Docs.URL_FORMS));
        page.addView(tx);

        page.addView(Ui.header(this, "Blank forms"));
        LinearLayout bl = Ui.card(this);
        boolean first = true;
        for (final String key : Docs.BLANK_FORMS) {
            if (!first) bl.addView(Ui.divider(this));
            first = false;
            bl.addView(row(Docs.docName(key), R.drawable.ic_doc, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openBlank(key);
                }
            }));
        }
        page.addView(bl);

        TextView foot = Ui.muted(this, "Have your attorney or lender check the wording of the dealer forms before customers sign. KBB and Black Book value pages print from those services.");
        foot.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 20));
        page.addView(foot);
        setContentView(Ui.scroll(this, page));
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
            DocViewActivity.open(this, f, Docs.docName(key) + " · blank");
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't make the form: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
