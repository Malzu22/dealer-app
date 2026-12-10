package com.alzu.dealer;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Dashboard: the same counts DealerCenter shows on its home screen. */
public class MainActivity extends Activity {

    private Db db;
    private Prefs prefs;
    private LinearLayout page;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        db = Db.get(this);
        prefs = new Prefs(this);
        // Test builds and first-time tours can ask for sample cars. Only when the app is empty.
        if (getIntent() != null && getIntent().getBooleanExtra("sample_data", false)
                && db.allVehicles().isEmpty() && db.allCustomers().isEmpty()) {
            Sample.load(db, prefs);
        }
        page = Ui.page(this);
        setContentView(Ui.scroll(this, page));
    }

    @Override
    protected void onResume() {
        super.onResume();
        setTitle(prefs.dealerName());
        render();
    }

    private void render() {
        page.removeAllViews();
        final Db.Counts k = db.counts(prefs.attentionDays());

        // Quick add
        LinearLayout quick = Ui.row(this);
        quick.addView(Ui.primary(this, "+ Car", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, VehicleActivity.class));
            }
        }), Ui.weight(1));
        quick.addView(gap());
        quick.addView(Ui.primary(this, "+ Customer", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, CustomerActivity.class));
            }
        }), Ui.weight(1));
        quick.addView(gap());
        quick.addView(Ui.primary(this, "+ Deal", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, DealActivity.class));
            }
        }), Ui.weight(1));
        page.addView(quick);
        page.addView(space(12));

        // Deals
        LinearLayout deals = section("Deals", "deals", "open");
        LinearLayout dr = Ui.row(this);
        dr.addView(Ui.tile(this, "Pending deals", k.pendingDeals, Ui.BLUE, open("deals", "pending")));
        dr.addView(Ui.tile(this, "Contracts in transit", k.inTransit, Ui.PURPLE, open("deals", "in_transit")));
        dr.addView(Ui.tile(this, "Sold this month", k.soldThisMonth, Ui.GREEN, open("deals", "sold_month")));
        deals.addView(dr);
        page.addView(deals);

        // Inventory
        LinearLayout inv = section("Inventory", "vehicles", "active");
        LinearLayout ir = Ui.row(this);
        ir.addView(Ui.tile(this, "Active cars", k.active, Ui.BLUE, open("vehicles", "active")));
        ir.addView(Ui.tile(this, "Need attention", k.attention, Ui.ORANGE, open("vehicles", "attention")));
        ir.addView(Ui.tile(this, "Missing titles", k.missingTitles, Ui.RED, open("vehicles", "missing_title")));
        inv.addView(ir);
        page.addView(inv);

        // Customers
        LinearLayout cust = section("Customers", "customers", "all");
        LinearLayout cr = Ui.row(this);
        cr.addView(Ui.tile(this, "Follow-ups due", k.followUpsDue, Ui.BLUE, open("customers", "due")));
        cr.addView(Ui.tile(this, "Overdue", k.overdue, Ui.RED, open("customers", "overdue")));
        cr.addView(Ui.tile(this, "Open leads", k.leads, Ui.GREEN, open("customers", "leads")));
        cust.addView(cr);
        page.addView(cust);

        // Today's follow-ups, right on the dashboard
        List<Db.Customer> due = db.customers("follow_up<>'' AND follow_up IS NOT NULL AND follow_up<=?",
                new String[]{Fmt.today()}, "follow_up, last COLLATE NOCASE");
        if (!due.isEmpty()) {
            LinearLayout fu = Ui.card(this);
            fu.addView(Ui.text(this, "Call today", 16, true));
            int shown = 0;
            for (final Db.Customer c : due) {
                if (shown++ >= 5) break;
                TextView t = Ui.text(this, c.name() + "  ·  " + (c.followUp.compareTo(Fmt.today()) < 0 ? "overdue since " + Fmt.nice(c.followUp) : "today")
                        + (Fmt.empty(c.followUpNote) ? "" : "\n" + c.followUpNote), 14, false);
                t.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
                t.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(MainActivity.this, CustomerActivity.class).putExtra("id", c.id));
                    }
                });
                fu.addView(t);
            }
            if (due.size() > 5) fu.addView(Ui.button(this, "See all " + due.size(), open("customers", "due")));
            page.addView(fu);
        }

        if (db.allVehicles().isEmpty() && db.allCustomers().isEmpty()) {
            LinearLayout empty = Ui.card(this);
            empty.addView(Ui.text(this, "Start by adding a car", 16, true));
            empty.addView(Ui.muted(this, "Scan or type a VIN and the car's details fill in. Everything you add stays on this phone. Settings has backup and a sample lot to try the app."));
            page.addView(empty);
        }

        String last = prefs.lastBackup();
        page.addView(Ui.muted(this, Fmt.empty(last) ? "No backup saved yet. Settings > Save backup." : "Last backup: " + last));
    }

    private LinearLayout section(String title, final String mode, final String filter) {
        LinearLayout card = Ui.card(this);
        LinearLayout head = Ui.row(this);
        TextView t = Ui.text(this, title, 17, true);
        head.addView(t, Ui.weight(1));
        TextView all = Ui.text(this, "View all ›", 14, false);
        all.setTextColor(Ui.BLUE);
        all.setOnClickListener(open(mode, filter));
        head.addView(all);
        card.addView(head);
        return card;
    }

    private View.OnClickListener open(final String mode, final String filter) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, ListActivity.class).putExtra("mode", mode).putExtra("filter", filter));
            }
        };
    }

    private View gap() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        return v;
    }

    private View space(int dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, Ui.dp(this, dp)));
        return v;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 1, 0, "Inventory");
        menu.add(0, 2, 0, "Deals");
        menu.add(0, 3, 0, "Customers");
        menu.add(0, 4, 0, "Settings and backup");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case 1:
                open("vehicles", "active").onClick(null);
                return true;
            case 2:
                open("deals", "open").onClick(null);
                return true;
            case 3:
                open("customers", "all").onClick(null);
                return true;
            case 4:
                startActivity(new Intent(this, SettingsActivity.class));
                return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
