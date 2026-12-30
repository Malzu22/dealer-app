package com.alzu.dealer;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Home: this month's numbers, quick actions and the same counts DealerCenter shows on its dashboard. */
public class MainActivity extends Activity implements Sync.Listener {

    private Db db;
    private Prefs prefs;
    private LinearLayout page;
    private ScrollView scroll;
    private TextView syncLine;
    /** Which list the dashboard switcher shows: 0 deals, 1 inventory, 2 customers. */
    private int section;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.setup(this);
        if (getActionBar() != null) getActionBar().hide();
        db = Db.get(this);
        prefs = new Prefs(this);
        // Test builds and first-time tours can ask for sample cars. Only when the app is empty.
        if (getIntent() != null && getIntent().getBooleanExtra("sample_data", false)
                && db.allVehicles().isEmpty() && db.allCustomers().isEmpty()) {
            // Drawing the sample photos takes a few seconds on slow phones, so do it off the screen thread.
            final android.content.Context app = getApplicationContext();
            new Thread(new Runnable() {
                @Override
                public void run() {
                    Sample.load(app, db, prefs);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing()) render();
                        }
                    });
                }
            }).start();
        }
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        scroll = Ui.scroll(this, page);
        setContentView(Ui.withTabs(this, scroll, Ui.TAB_HOME));
    }

    @Override
    protected void onResume() {
        super.onResume();
        setTitle(dealership());
        Sync.listen(this);
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Sync.unlisten(this);
    }

    @Override
    public void synced(boolean records) {
        if (isFinishing()) return;
        if (records || (syncLine != null) != Sync.linked()) render();
        else showSync();
    }

    private String dealership() {
        return Fmt.empty(prefs.dealerName()) ? "Dealer Desk" : prefs.dealerName();
    }

    private void showSync() {
        if (syncLine == null) return;
        syncLine.setText(Sync.status());
        syncLine.setTextColor(Sync.trouble() ? Ui.RED : Ui.sub(this));
    }

    private void render() {
        page.removeAllViews();
        final Db.Counts k = db.counts(prefs.attentionDays());
        int p = Ui.dp(this, 16);
        page.setPadding(p, Ui.dp(this, 12), p, Ui.dp(this, 24));

        // Large title, iOS style
        TextView date = Ui.text(this, new SimpleDateFormat("EEEE, MMMM d", Locale.US).format(new Date()).toUpperCase(Locale.US), 13, true);
        date.setTextColor(Ui.sub(this));
        date.setLetterSpacing(0.03f);
        date.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), 0, 0);
        page.addView(date);
        TextView name = Ui.largeTitle(this, dealership());
        name.setPadding(Ui.dp(this, 4), 0, 0, Ui.dp(this, Sync.linked() ? 2 : 14));
        page.addView(name);
        syncLine = null;
        if (Sync.linked()) {
            syncLine = Ui.text(this, "", 13, true);
            syncLine.setPadding(Ui.dp(this, 4), Ui.dp(this, 2), 0, Ui.dp(this, 14));
            syncLine.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    AccountActivity.open(MainActivity.this);
                }
            });
            page.addView(syncLine);
            showSync();
        }

        // This month, on one glass card
        LinearLayout hero = Ui.card(this);
        hero.addView(Ui.text(this, "This month", 15, true));
        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(0, Ui.dp(this, 10), 0, 0);
        stats.addView(stat("Sold", String.valueOf(k.soldThisMonth), Ui.GREEN), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        stats.addView(stat("Front gross", Fmt.money0(db.frontGrossSince(Fmt.monthStart())), Ui.accent(this)), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
        stats.addView(stat("In stock", String.valueOf(k.active), Ui.INDIGO), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        hero.addView(stats);
        page.addView(hero);

        // Quick actions: four glass buttons
        LinearLayout quick = Ui.row(this);
        quick.addView(quick("+ Car", R.drawable.ic_car, Ui.BLUE, VehicleActivity.class), Ui.weight(1));
        quick.addView(quick("+ Customer", R.drawable.ic_person, Ui.TEAL, CustomerActivity.class), Ui.weight(1));
        quick.addView(quick("+ Deal", R.drawable.ic_deal, Ui.PURPLE, DealActivity.class), Ui.weight(1));
        quick.addView(quick("Docs", R.drawable.ic_doc, Ui.ORANGE, DocsActivity.class), Ui.weight(1));
        LinearLayout.LayoutParams qlp = Ui.wide();
        qlp.leftMargin = -Ui.dp(this, 4);
        qlp.rightMargin = -Ui.dp(this, 4);
        qlp.bottomMargin = Ui.dp(this, 16);
        page.addView(quick, qlp);

        boolean empty = db.allVehicles().isEmpty() && db.allCustomers().isEmpty();
        if (empty) {
            LinearLayout e = Ui.card(this);
            LinearLayout r = Ui.row(this);
            r.addView(Ui.iconCircle(this, R.drawable.ic_car, Ui.accent(this), 44));
            LinearLayout tx = new LinearLayout(this);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(Ui.dp(this, 12), 0, 0, 0);
            tx.addView(Ui.text(this, "Start by adding a car", 16, true));
            tx.addView(Ui.muted(this, "Scan or type a VIN and the car's details fill in. " + (Sync.linked() ? "It shows up on the website and your team's phones too." : "Everything you add stays on this phone unless you connect to your website. Settings has backup and a sample lot to try the app.")));
            r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            e.addView(r);
            page.addView(e);
        }

        if (Fmt.empty(prefs.dealerName()) && !Sync.linked()) {
            LinearLayout e = Ui.card(this);
            e.addView(Ui.text(this, "What's your dealership called?", 16, true));
            e.addView(Ui.muted(this, "The name, address and license number print on your forms. Until you add them, forms have a blank line there."));
            e.addView(Ui.button(this, "Add your dealership", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                }
            }));
            page.addView(e);
        }

        // One switcher instead of three busy cards, like DealerCenter's dashboard tabs
        page.addView(Ui.segmented(this, new String[]{"Deals", "Inventory", "Customers"}, section, new Ui.OnPick() {
            @Override
            public void pick(int index) {
                section = index;
                render();
            }
        }));
        LinearLayout list = Ui.card(this);
        list.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
        if (section == 0) {
            list.addView(Ui.statRow(this, "Pending deals", k.pendingDeals, Ui.BLUE, R.drawable.ic_deal, open("deals", "pending")));
            list.addView(Ui.hairline(this, 52));
            if (k.needsFinancing > 0) {
                list.addView(Ui.statRow(this, "Sold, needs financing", k.needsFinancing, Ui.ORANGE, R.drawable.ic_money, open("deals", "needs_financing")));
                list.addView(Ui.hairline(this, 52));
            }
            list.addView(Ui.statRow(this, "Contracts in transit", k.inTransit, Ui.PURPLE, R.drawable.ic_truck, open("deals", "in_transit")));
            list.addView(Ui.hairline(this, 52));
            list.addView(Ui.statRow(this, "Sold this month", k.soldThisMonth, Ui.GREEN, R.drawable.ic_check, open("deals", "sold_month")));
            list.addView(Ui.hairline(this, 52));
            list.addView(Ui.statRow(this, "Open deals", k.pendingDeals + k.needsFinancing + k.inTransit, Ui.GRAY, R.drawable.ic_trend, open("deals", "open")));
        } else if (section == 1) {
            list.addView(Ui.statRow(this, "Active cars", k.active, Ui.BLUE, R.drawable.ic_car, open("vehicles", "active")));
            list.addView(Ui.hairline(this, 52));
            list.addView(Ui.statRow(this, "Need attention", k.attention, Ui.ORANGE, R.drawable.ic_warning, open("vehicles", "attention")));
            list.addView(Ui.hairline(this, 52));
            list.addView(Ui.statRow(this, "Missing titles", k.missingTitles, Ui.RED, R.drawable.ic_doc, open("vehicles", "missing_title")));
        } else {
            list.addView(Ui.statRow(this, "Follow-ups due", k.followUpsDue, Ui.BLUE, R.drawable.ic_calendar, open("customers", "due")));
            list.addView(Ui.hairline(this, 52));
            list.addView(Ui.statRow(this, "Overdue", k.overdue, Ui.RED, R.drawable.ic_clock, open("customers", "overdue")));
            list.addView(Ui.hairline(this, 52));
            list.addView(Ui.statRow(this, "Open leads", k.leads, Ui.GREEN, R.drawable.ic_person, open("customers", "leads")));
        }
        page.addView(list);
        business();

        // Newest cars, as photo cards
        List<Db.Vehicle> newest = db.vehicles("status<>'sold'", null, "id DESC");
        if (!newest.isEmpty()) {
            page.addView(Ui.header(this, "Newest on the lot"));
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setClipToPadding(false);
            LinearLayout strip = new LinearLayout(this);
            strip.setOrientation(LinearLayout.HORIZONTAL);
            int shown = 0;
            for (final Db.Vehicle v : newest) {
                if (shown++ >= 8) break;
                strip.addView(carCard(v));
            }
            hs.addView(strip);
            LinearLayout.LayoutParams hlp = Ui.wide();
            hlp.bottomMargin = Ui.dp(this, 14);
            page.addView(hs, hlp);
        }

        // Today's follow-ups, right on the dashboard
        List<Db.Customer> due = db.customers("follow_up<>'' AND follow_up IS NOT NULL AND follow_up<=?",
                new String[]{Fmt.today()}, "follow_up, last COLLATE NOCASE");
        if (!due.isEmpty()) {
            LinearLayout fu = Ui.card(this);
            fu.addView(Ui.cardHead(this, "Call today", due.size() > 5 ? "See all " + due.size() : null, open("customers", "due")));
            int shown = 0;
            for (final Db.Customer c : due) {
                if (shown++ >= 5) break;
                if (shown > 1) fu.addView(Ui.hairline(this, 56));
                fu.addView(callRow(c));
            }
            page.addView(fu);
        }

        String last = prefs.lastBackup();
        TextView lb = Ui.muted(this, Sync.linked() ? "Shared with " + Sync.acc.dealerName() : Fmt.empty(last) ? "No backup saved yet. Settings > Save backup." : "Last backup: " + last);
        lb.setGravity(Gravity.CENTER);
        lb.setPadding(0, Ui.dp(this, 4), 0, 0);
        page.addView(lb);
    }

    /** The website's money and office pages, on this phone's records. */
    private void business() {
        boolean on = Sync.linked(), boss = Sync.manager();
        org.json.JSONObject add = null;
        if (on && prefs.websiteDoc() != null) add = prefs.websiteDoc().optJSONObject("addons");
        page.addView(Ui.header(this, "Money"));
        LinearLayout money = rows();
        if (boss) {
            link(money, "Taxes", "What's due, and month, quarter and year reports", Ui.GREEN, R.drawable.ic_calendar, "taxes");
            link(money, "Expenses", "Rent, wages, ads and the like", Ui.ORANGE, R.drawable.ic_money, "taxes/expenses");
        }
        link(money, "In-house accounts", "Balances, payments and who is behind", Ui.BLUE, R.drawable.ic_trend, "accounts");
        page.addView(money);
        page.addView(Ui.header(this, "Office"));
        LinearLayout office = rows();
        if (!on || (add != null && add.optBoolean("lenders"))) link(office, "Lenders", "Portals and credit applications", Ui.PURPLE, R.drawable.ic_deal, "lenders");
        if (!on || (add != null && add.optBoolean("credit"))) link(office, "Credit checks", "Send customers your pre-qualification link", Ui.TEAL, R.drawable.ic_check, "credit");
        if (on) {
            link(office, "Team", "Who works here and what they can do", Ui.BLUE, R.drawable.ic_person, "team");
            link(office, "Approvals", "Changes waiting for a manager", Ui.ORANGE, R.drawable.ic_clock, "approvals");
            if (add != null && add.optBoolean("website")) {
                if (boss) link(office, "Public website", "The cars you show online", Ui.INDIGO, R.drawable.ic_car, "website");
                link(office, "Website leads", "People who asked about a car", Ui.GREEN, R.drawable.ic_phone, "leads");
            }
        }
        if (boss) link(office, "Recently deleted", "Bring back cars, customers and deals", Ui.GRAY, R.drawable.ic_doc, "deleted");
        if (!on) office.addView(Ui.muted(this, "Team, approvals and your public website show here once this phone is connected to your website. Settings has Connect."));
        page.addView(office);
    }

    private LinearLayout rows() {
        LinearLayout l = Ui.card(this);
        l.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
        return l;
    }

    private void link(LinearLayout to, String label, String note, int color, int icon, final String open) {
        if (to.getChildCount() > 0) to.addView(Ui.hairline(this, 52));
        to.addView(Ui.linkRow(this, label, note, color, icon, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                WebActivity.open(MainActivity.this, open);
            }
        }));
    }

    private View stat(String label, String value, int color) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        TextView v = Ui.text(this, value, 26, true);
        v.setTextColor(Ui.dark(this) ? Ui.lighten(color) : color);
        v.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        v.setSingleLine(true);
        TextView t = Ui.text(this, label, 13, false);
        t.setTextColor(Ui.sub(this));
        l.addView(v);
        l.addView(t);
        l.setContentDescription(label + " " + value);
        return l;
    }

    private View quick(String label, int icon, int color, final Class<?> target) {
        LinearLayout q = new LinearLayout(this);
        q.setOrientation(LinearLayout.VERTICAL);
        q.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = Ui.dp(this, 8);
        q.setPadding(p, p, p, p);
        q.setPadding(p, Ui.dp(this, 12), p, Ui.dp(this, 10));
        q.setBackground(Ui.pressable(this, Ui.glass(this, 20), 20));
        q.addView(Ui.iconCircle(this, icon, Ui.dark(this) ? Ui.lighten(color) : color, 40));
        TextView t = Ui.text(this, label, 13, true);
        t.setPadding(0, Ui.dp(this, 6), 0, 0);
        t.setGravity(Gravity.CENTER);
        q.addView(t);
        q.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, target));
            }
        });
        return q;
    }

    private View carCard(final Db.Vehicle v) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.pressable(this, Ui.glass(this, 18), 18));
        int cp = Ui.dp(this, 8);
        c.setPadding(cp, cp, cp, Ui.dp(this, 10));
        c.addView(Ui.photo(this, v.mainPhoto(), 150, 100));
        TextView n = Ui.text(this, (v.year > 0 ? v.year + " " : "") + Fmt.nz(v.make) + " " + Fmt.nz(v.model), 13, true);
        n.setSingleLine(true);
        n.setPadding(Ui.dp(this, 2), Ui.dp(this, 8), 0, 0);
        c.addView(n, new LinearLayout.LayoutParams(Ui.dp(this, 150), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView pr = Ui.text(this, v.price > 0 ? Fmt.money0(v.price) : "No price", 13, false);
        pr.setTextColor(v.price > 0 ? Ui.accent(this) : Ui.ORANGE);
        pr.setPadding(Ui.dp(this, 2), 0, 0, 0);
        c.addView(pr);
        c.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                startActivity(new Intent(MainActivity.this, VehicleActivity.class).putExtra("id", v.id));
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(this, 10);
        c.setLayoutParams(lp);
        return c;
    }

    private View callRow(final Db.Customer c) {
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 4), Ui.dp(this, 2));
        r.addView(Ui.avatar(this, c.name(), 40));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        boolean overdue = c.followUp.compareTo(Fmt.today()) < 0;
        tx.addView(Ui.text(this, c.name() + "  ·  " + (overdue ? "overdue since " + Fmt.nice(c.followUp) : "today"), 15, true));
        if (!Fmt.empty(c.followUpNote)) tx.addView(Ui.muted(this, c.followUpNote));
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (!Fmt.empty(c.phone)) {
            FrameLayout dial = Ui.iconCircle(this, R.drawable.ic_phone, Ui.GREEN, 40);
            dial.setContentDescription("Call " + c.name());
            dial.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(c.phone))));
                }
            });
            r.addView(dial);
        }
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, CustomerActivity.class).putExtra("id", c.id));
            }
        });
        return r;
    }

    private View.OnClickListener open(final String mode, final String filter) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, ListActivity.class).putExtra("mode", mode).putExtra("filter", filter));
            }
        };
    }
}
