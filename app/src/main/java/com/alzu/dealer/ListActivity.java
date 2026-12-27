package com.alzu.dealer;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Lists for inventory, deals and customers, with the dashboard's filters. Also used to pick one. */
public class ListActivity extends Activity implements Sync.Listener {

    private Db db;
    private Prefs prefs;
    private String mode;
    private String filter;
    private boolean pick;
    private String query = "";
    private LinearLayout chips;
    private TextView summary;
    private final Adapter adapter = new Adapter();
    private String sort = "newest";
    private String layout = "large";
    private TextView sortPill;
    private LinearLayout layoutSwitch;

    static final String[][] SORTS = {
            {"newest", "Newest in stock", "Newest"},
            {"oldest", "Oldest in stock", "Oldest"},
            {"price_low", "Price: low to high", "Price low"},
            {"price_high", "Price: high to low", "Price high"},
            {"miles_low", "Mileage: low to high", "Miles low"},
            {"miles_high", "Mileage: high to low", "Miles high"},
            {"make", "Make: A to Z", "Make"},
            {"type", "Type: SUV, truck, sedan...", "Type"},
            {"year", "Year: newest first", "Year"}};

    private static final class Item {
        long id;
        String title, line2, badge, right, photo, avatar;
        int badgeColor, icon, iconColor;
        // Inventory cards only
        String specs, vin, titleStatus, miles;
        int titleColor;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        db = Db.get(this);
        prefs = new Prefs(this);
        mode = getIntent().getStringExtra("mode");
        filter = getIntent().getStringExtra("filter");
        pick = getIntent().getBooleanExtra("pick", false);
        if (mode == null) mode = "vehicles";
        if (filter == null) filter = defaultFilter();

        Ui.setup(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0x00000000);
        int p = Ui.dp(this, 14);
        root.setPadding(p, Ui.dp(this, 10), p, 0);

        // Search box with an icon
        LinearLayout sb = new LinearLayout(this);
        sb.setOrientation(LinearLayout.HORIZONTAL);
        sb.setGravity(android.view.Gravity.CENTER_VERTICAL);
        sb.setBackground(Ui.round(this, Ui.dark(this) ? 0x33767680 : 0x1F767680, 12));
        sb.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 6), 0);
        sb.addView(Ui.icon(this, R.drawable.ic_search, Ui.sub(this), 20));
        EditText search = new EditText(this);
        search.setHint(searchHint());
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setTextColor(Ui.ink(this));
        search.setHintTextColor(Ui.sub(this));
        search.setBackground(null);
        search.setPadding(Ui.dp(this, 10), Ui.dp(this, 12), 0, Ui.dp(this, 12));
        search.setContentDescription("Search");
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(Editable s) {
                query = s.toString();
                refresh();
            }
        });
        sb.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(sb);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 2));
        hs.addView(chips);
        root.addView(hs);

        summary = Ui.muted(this, "");
        summary.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), 0, Ui.dp(this, 6));
        if ("vehicles".equals(mode)) {
            android.content.SharedPreferences sp = getSharedPreferences("dealer_settings", MODE_PRIVATE);
            sort = sp.getString("inv_sort", "newest");
            layout = pick ? "list" : sp.getString("inv_layout", "large");
            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
            bar.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            bar.addView(summary, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            sortPill = sortButton();
            bar.addView(sortPill);
            if (!pick) {
                layoutSwitch = new LinearLayout(this);
                layoutSwitch.setOrientation(LinearLayout.HORIZONTAL);
                layoutSwitch.setBackground(Ui.round(this, Ui.dark(this) ? 0x33767680 : 0x1F767680, 18));
                int lp2 = Ui.dp(this, 3);
                layoutSwitch.setPadding(lp2, lp2, lp2, lp2);
                LinearLayout.LayoutParams sw = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                sw.leftMargin = Ui.dp(this, 8);
                bar.addView(layoutSwitch, sw);
                buildLayoutSwitch();
            }
            root.addView(bar);
        } else {
            root.addView(summary);
        }

        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setCacheColorHint(0);
        list.setBackgroundColor(0);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Ui.dp(this, 12));
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Item it = adapter.items.get(position);
                if (pick) {
                    setResult(RESULT_OK, new Intent().putExtra("id", it.id));
                    finish();
                    return;
                }
                startActivity(new Intent(ListActivity.this, editor()).putExtra("id", it.id));
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(pick ? root : Ui.withTabs(this, root, mode));
    }

    @Override
    protected void onResume() {
        super.onResume();
        setTitle((pick ? "Pick " : "") + ("vehicles".equals(mode) ? (pick ? "a car" : "Inventory")
                : "deals".equals(mode) ? "Deals" : (pick ? "a customer" : "Customers")));
        buildChips();
        refresh();
        Sync.listen(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        Sync.unlisten(this);
    }

    @Override
    public void synced(boolean records) {
        if (records && !isFinishing()) refresh();
    }

    private String defaultFilter() {
        if ("vehicles".equals(mode)) return pick ? "available" : "active";
        if ("deals".equals(mode)) return "open";
        return "all";
    }

    private String searchHint() {
        if ("vehicles".equals(mode)) return "Search stock #, VIN, make, model";
        if ("deals".equals(mode)) return "Search deal #, customer, car";
        return "Search name, phone, email";
    }

    private Class<?> editor() {
        if ("vehicles".equals(mode)) return VehicleActivity.class;
        if ("deals".equals(mode)) return DealActivity.class;
        return CustomerActivity.class;
    }

    private String[][] filters() {
        if ("vehicles".equals(mode)) return new String[][]{
                {"active", "In stock"}, {"available", "Available"}, {"attention", "Need attention"},
                {"missing_title", "Missing titles"}, {"sold", "Sold"}, {"all", "All"}};
        if ("deals".equals(mode)) return new String[][]{
                {"open", "Open"}, {"pending", "Pending"}, {"needs_financing", "Needs financing"}, {"in_transit", "In transit"},
                {"sold_month", "Sold this month"}, {"sold", "Sold"}, {"cancelled", "Dead"}, {"all", "All"}};
        return new String[][]{
                {"all", "All"}, {"due", "Follow-ups due"}, {"overdue", "Overdue"}, {"leads", "Leads"},
                {"working", "Working"}, {"sold", "Sold"}};
    }

    private void buildChips() {
        chips.removeAllViews();
        for (final String[] f : filters()) {
            TextView t = Ui.text(this, f[1], 14, f[0].equals(filter));
            int ph = Ui.dp(this, 14), pv = Ui.dp(this, 7);
            t.setPadding(ph, pv, ph, pv);
            if (f[0].equals(filter)) {
                t.setBackground(Ui.round(this, Ui.accent(this), 18));
                t.setTextColor(0xFFFFFFFF);
            } else {
                t.setBackground(Ui.pressable(this, Ui.glass(this, 18), 18));
                t.setTextColor(Ui.ink(this));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 6);
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    filter = f[0];
                    buildChips();
                    refresh();
                }
            });
            chips.addView(t, lp);
        }
    }

    private void sortVehicles(List<Db.Vehicle> list) {
        java.util.Comparator<Db.Vehicle> cmp;
        switch (sort) {
            case "oldest": cmp = (a, b) -> Fmt.nz(a.acquired).compareTo(Fmt.nz(b.acquired)); break;
            case "price_low": cmp = (a, b) -> Double.compare(a.price <= 0 ? Double.MAX_VALUE : a.price, b.price <= 0 ? Double.MAX_VALUE : b.price); break;
            case "price_high": cmp = (a, b) -> Double.compare(b.price, a.price); break;
            case "miles_low": cmp = (a, b) -> Integer.compare(a.miles <= 0 ? Integer.MAX_VALUE : a.miles, b.miles <= 0 ? Integer.MAX_VALUE : b.miles); break;
            case "miles_high": cmp = (a, b) -> Integer.compare(b.miles, a.miles); break;
            case "make": cmp = (a, b) -> {
                int m = Fmt.nz(a.make).compareToIgnoreCase(Fmt.nz(b.make));
                return m != 0 ? m : Fmt.nz(a.model).compareToIgnoreCase(Fmt.nz(b.model));
            }; break;
            case "type": cmp = (a, b) -> {
                String x = Fmt.empty(a.body) ? "~" : a.body, y = Fmt.empty(b.body) ? "~" : b.body;
                int m = x.compareToIgnoreCase(y);
                return m != 0 ? m : Fmt.nz(a.make).compareToIgnoreCase(Fmt.nz(b.make));
            }; break;
            case "year": cmp = (a, b) -> Integer.compare(b.year, a.year); break;
            default: cmp = (a, b) -> {
                int m = Fmt.nz(b.acquired).compareTo(Fmt.nz(a.acquired));
                return m != 0 ? m : Long.compare(b.id, a.id);
            };
        }
        java.util.Collections.sort(list, cmp);
    }

    private static String sortShort(String key) {
        for (String[] s : SORTS) if (s[0].equals(key)) return s[2];
        return "Newest";
    }

    private TextView sortButton() {
        TextView t = Ui.text(this, "Sort: " + sortShort(sort), 13, true);
        t.setTextColor(Ui.ink(this));
        android.graphics.drawable.Drawable ic = getDrawable(R.drawable.ic_sort);
        if (ic != null) {
            ic = ic.mutate();
            ic.setTint(Ui.ink(this));
            int s = Ui.dp(this, 16);
            ic.setBounds(0, 0, s, s);
            t.setCompoundDrawables(ic, null, null, null);
            t.setCompoundDrawablePadding(Ui.dp(this, 5));
        }
        int ph = Ui.dp(this, 11), pv = Ui.dp(this, 7);
        t.setPadding(ph, pv, ph + Ui.dp(this, 2), pv);
        t.setBackground(Ui.pressable(this, Ui.round(this, Ui.dark(this) ? 0x33767680 : 0x1F767680, 18), 18));
        t.setContentDescription("Sort cars");
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String[] labels = new String[SORTS.length];
                int checked = 0;
                for (int i = 0; i < SORTS.length; i++) {
                    labels[i] = SORTS[i][1];
                    if (SORTS[i][0].equals(sort)) checked = i;
                }
                new android.app.AlertDialog.Builder(ListActivity.this)
                        .setTitle("Sort cars by")
                        .setSingleChoiceItems(labels, checked, new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int which) {
                                sort = SORTS[which][0];
                                getSharedPreferences("dealer_settings", MODE_PRIVATE).edit().putString("inv_sort", sort).apply();
                                sortPill.setText("Sort: " + sortShort(sort));
                                d.dismiss();
                                refresh();
                            }
                        })
                        .show();
            }
        });
        return t;
    }

    private void buildLayoutSwitch() {
        layoutSwitch.removeAllViews();
        String[][] opts = {{"large", "Large photos"}, {"list", "List"}, {"grid", "Grid"}};
        int[] icons = {R.drawable.ic_view_large, R.drawable.ic_view_list, R.drawable.ic_view_grid};
        for (int i = 0; i < opts.length; i++) {
            final String key = opts[i][0];
            boolean on = key.equals(layout);
            android.widget.FrameLayout f = new android.widget.FrameLayout(this);
            int pad = Ui.dp(this, 5);
            f.setPadding(Ui.dp(this, 8), pad, Ui.dp(this, 8), pad);
            if (on) f.setBackground(Ui.round(this, Ui.accent(this), 15));
            android.widget.ImageView ic = Ui.icon(this, icons[i], on ? 0xFFFFFFFF : Ui.sub(this), 18);
            f.addView(ic, new android.widget.FrameLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
            f.setContentDescription(opts[i][1] + " layout" + (on ? ", selected" : ""));
            f.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    layout = key;
                    getSharedPreferences("dealer_settings", MODE_PRIVATE).edit().putString("inv_layout", layout).apply();
                    buildLayoutSwitch();
                    adapter.notifyDataSetChanged();
                }
            });
            layoutSwitch.addView(f);
        }
    }

    private void open(Item it) {
        if (pick) {
            setResult(RESULT_OK, new Intent().putExtra("id", it.id));
            finish();
            return;
        }
        startActivity(new Intent(this, editor()).putExtra("id", it.id));
    }

    private void refresh() {
        List<Item> out = new ArrayList<>();
        if ("vehicles".equals(mode)) vehicles(out);
        else if ("deals".equals(mode)) deals(out);
        else customers(out);
        adapter.items = out;
        adapter.notifyDataSetChanged();
    }

    private void vehicles(List<Item> out) {
        int days = prefs.attentionDays();
        double total = 0;
        List<Db.Vehicle> all = db.vehicles(null, null, null);
        sortVehicles(all);
        for (Db.Vehicle v : all) {
            boolean keep;
            switch (filter) {
                case "active": keep = !"sold".equals(v.status); break;
                case "available": keep = "available".equals(v.status); break;
                case "attention": keep = Db.needsAttention(v, days); break;
                case "missing_title": keep = "missing".equals(v.title); break;
                case "sold": keep = "sold".equals(v.status); break;
                default: keep = true;
            }
            if (!keep || !Db.matches(query, v.stock, v.vin, v.make, v.model, v.trim, v.color, String.valueOf(v.year))) continue;
            Item it = new Item();
            it.id = v.id;
            it.title = v.name();
            it.photo = v.mainPhoto();
            it.right = v.price > 0 ? Fmt.money0(v.price) : null;
            if (v.price <= 0) it.right = "No price";
            StringBuilder sp = new StringBuilder();
            sp.append(v.miles > 0 ? String.format(java.util.Locale.US, "%,d mi", v.miles) : "Miles not set");
            if (!Fmt.empty(v.stock)) sp.append("   ·   Stock ").append(v.stock);
            if (!"sold".equals(v.status)) sp.append("   ·   ").append(Fmt.days(v.daysInStock()));
            it.specs = sp.toString();
            it.miles = v.miles > 0 ? String.format(java.util.Locale.US, "%,d mi", v.miles) : "Miles not set";
            it.vin = Fmt.empty(v.vin) ? "No VIN" : "VIN " + v.vin;
            if (!"sold".equals(v.status)) {
                it.titleStatus = Ui.label(Ui.TITLE, Ui.TITLE_L, v.title);
                it.titleColor = "missing".equals(v.title) ? Ui.RED : "in_hand".equals(v.title) ? Ui.GREEN : Ui.ORANGE;
            }
            String reason = Db.attentionReason(v, days);
            if ("sold".equals(v.status)) {
                it.badge = "Sold";
                it.badgeColor = Ui.GREEN;
            } else if ("pending".equals(v.status)) {
                it.badge = "Pending";
                it.badgeColor = Ui.PURPLE;
            } else {
                // The title status already shows under the car, so the photo tag leaves it out.
                reason = reason.replace("title missing, ", "").replace("title missing", "");
            }
            if (it.badge == null && !reason.isEmpty()) {
                it.badge = Character.toUpperCase(reason.charAt(0)) + reason.substring(1);
                it.badgeColor = "missing".equals(v.title) ? Ui.RED : Ui.ORANGE;
            }
            total += v.price;
            out.add(it);
        }
        summary.setText(out.size() + (out.size() == 1 ? " car" : " cars") + (total > 0 ? "  ·  asking " + Fmt.money0(total) : ""));
    }

    private void deals(List<Item> out) {
        Map<Long, Db.Customer> cs = new HashMap<>();
        for (Db.Customer c : db.allCustomers()) cs.put(c.id, c);
        Map<Long, Db.Vehicle> vs = new HashMap<>();
        for (Db.Vehicle v : db.allVehicles()) vs.put(v.id, v);
        String month = Fmt.monthStart();
        for (Db.Deal d : db.allDeals()) {
            boolean keep;
            switch (filter) {
                case "open": keep = "pending".equals(d.stage) || "needs_financing".equals(d.stage) || "in_transit".equals(d.stage); break;
                case "needs_financing": keep = "needs_financing".equals(d.stage); break;
                case "pending": keep = "pending".equals(d.stage); break;
                case "in_transit": keep = "in_transit".equals(d.stage); break;
                case "sold_month": keep = ("sold".equals(d.stage) || "in_transit".equals(d.stage)) && d.date.startsWith(month.substring(0, 7)); break;
                case "sold": keep = "sold".equals(d.stage); break;
                case "cancelled": keep = "cancelled".equals(d.stage); break;
                default: keep = true;
            }
            Db.Customer c = cs.get(d.customerId);
            Db.Vehicle v = vs.get(d.vehicleId);
            String cn = c == null ? "No customer" : c.name();
            String vn = v == null ? "No car" : v.name();
            if (!keep || !Db.matches(query, d.dealNo, cn, vn, v == null ? "" : v.stock, d.lender)) continue;
            Item it = new Item();
            it.id = d.id;
            it.title = "#" + d.dealNo + "  " + cn;
            it.icon = "bhph".equals(d.type) ? R.drawable.ic_money : "finance".equals(d.type) ? R.drawable.ic_trend : R.drawable.ic_deal;
            String money = d.financed() && d.payment > 0
                    ? Fmt.money(d.payment) + " " + Finance.freqLabel(d.frequency).toLowerCase(java.util.Locale.US) + " × " + d.term
                    : Fmt.money0(d.totalSalePrice);
            it.line2 = vn + "\n" + Ui.label(Ui.DEAL_TYPE, Ui.DEAL_TYPE_L, d.type) + (Fmt.empty(d.lender) ? "" : " (" + d.lender + ")")
                    + "  ·  " + money + "  ·  " + Fmt.nice(d.date);
            it.badge = Ui.label(Ui.STAGE, Ui.STAGE_L, d.stage);
            it.badgeColor = "sold".equals(d.stage) ? Ui.GREEN : "in_transit".equals(d.stage) ? Ui.PURPLE
                    : "cancelled".equals(d.stage) ? Ui.GRAY : Ui.BLUE;
            it.iconColor = it.badgeColor;
            out.add(it);
        }
        summary.setText(out.size() + (out.size() == 1 ? " deal" : " deals"));
    }

    private void customers(List<Item> out) {
        String today = Fmt.today();
        String order = ("due".equals(filter) || "overdue".equals(filter)) ? "follow_up, last COLLATE NOCASE" : null;
        for (Db.Customer c : db.customers(null, null, order)) {
            boolean hasFu = !Fmt.empty(c.followUp);
            boolean keep;
            switch (filter) {
                case "due": keep = hasFu && c.followUp.compareTo(today) <= 0; break;
                case "overdue": keep = hasFu && c.followUp.compareTo(today) < 0; break;
                case "leads": keep = "lead".equals(c.status); break;
                case "working": keep = "active".equals(c.status); break;
                case "sold": keep = "sold".equals(c.status); break;
                default: keep = true;
            }
            if (!keep || !Db.matches(query, c.first, c.last, c.phone, c.email, c.city)) continue;
            Item it = new Item();
            it.id = c.id;
            it.title = c.name();
            it.avatar = c.name();
            StringBuilder l2 = new StringBuilder();
            l2.append(Fmt.empty(c.phone) ? "No phone" : c.phone);
            l2.append("  ·  ").append(Ui.label(Ui.CUST_STATUS, Ui.CUST_STATUS_L, c.status));
            if (hasFu) l2.append("\nFollow up ").append(Fmt.nice(c.followUp)).append(Fmt.empty(c.followUpNote) ? "" : ": " + c.followUpNote);
            it.line2 = l2.toString();
            if (hasFu && c.followUp.compareTo(today) < 0) {
                it.badge = "Overdue";
                it.badgeColor = Ui.RED;
            } else if (hasFu && c.followUp.equals(today)) {
                it.badge = "Due today";
                it.badgeColor = Ui.BLUE;
            }
            out.add(it);
        }
        summary.setText(out.size() + (out.size() == 1 ? " customer" : " customers"));
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        String what = "vehicles".equals(mode) ? "car" : "deals".equals(mode) ? "deal" : "customer";
        final MenuItem add = menu.add(0, 1, 0, "Add " + what);
        add.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        android.widget.FrameLayout wrap = new android.widget.FrameLayout(this);
        wrap.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 14), 0);
        android.widget.FrameLayout btn = new android.widget.FrameLayout(this);
        btn.setBackground(Ui.pressable(this, Ui.oval(Ui.accent(this)), 20));
        btn.setElevation(Ui.dp(this, 3));
        android.widget.ImageView plus = Ui.icon(this, R.drawable.ic_add, 0xFFFFFFFF, 24);
        btn.addView(plus, new android.widget.FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), android.view.Gravity.CENTER));
        btn.setContentDescription("Add " + what);
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onOptionsItemSelected(add);
            }
        });
        wrap.addView(btn, new android.widget.FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), android.view.Gravity.CENTER_VERTICAL));
        add.setActionView(wrap);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 1) {
            Intent i = new Intent(this, editor());
            if (pick) {
                i.putExtra("return_id", true);
                startActivityForResult(i, 7);
            } else {
                startActivity(i);
            }
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 7 && res == RESULT_OK && data != null) {
            setResult(RESULT_OK, data);
            finish();
        }
    }

    private final class Adapter extends BaseAdapter {
        List<Item> items = new ArrayList<>();

        private boolean grid() { return "vehicles".equals(mode) && "grid".equals(layout); }
        public int getCount() { return grid() ? (items.size() + 1) / 2 : items.size(); }
        public Object getItem(int i) { return items.get(grid() ? i * 2 : i); }
        public long getItemId(int i) { return items.get(grid() ? i * 2 : i).id; }

        public View getView(int i, View convert, ViewGroup parent) {
            ListActivity c = ListActivity.this;
            if (grid()) {
                LinearLayout pair = new LinearLayout(c);
                pair.setOrientation(LinearLayout.HORIZONTAL);
                pair.setPadding(0, 0, 0, Ui.dp(c, 4));
                for (int k = 0; k < 2; k++) {
                    int idx = i * 2 + k;
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
                    if (k == 0) lp.rightMargin = Ui.dp(c, 4); else lp.leftMargin = Ui.dp(c, 4);
                    pair.addView(idx < items.size() ? clickable(gridCard(c, items.get(idx)), items.get(idx)) : new View(c), lp);
                }
                return pair;
            }
            Item it = items.get(i);
            if ("vehicles".equals(mode)) {
                return clickable("list".equals(layout) ? listCard(c, it) : carCard(c, it), it);
            }
            LinearLayout card = Ui.card(c);
            card.setPadding(Ui.dp(c, 12), Ui.dp(c, 12), Ui.dp(c, 12), Ui.dp(c, 12));
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            View lead;
            if ("vehicles".equals(mode)) lead = Ui.photo(c, it.photo, 84, 62);
            else if (it.avatar != null) lead = Ui.avatar(c, it.avatar, 44);
            else lead = Ui.iconCircle(c, it.icon == 0 ? R.drawable.ic_doc : it.icon, it.iconColor == 0 ? Ui.accent(c) : it.iconColor, 44);
            row.addView(lead);
            LinearLayout tx = new LinearLayout(c);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(Ui.dp(c, 12), 0, 0, 0);
            LinearLayout top = new LinearLayout(c);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(android.view.Gravity.CENTER_VERTICAL);
            TextView title = Ui.text(c, it.title, 15, true);
            title.setMaxLines(2);
            top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (it.right != null) {
                TextView r = Ui.text(c, it.right, 15, true);
                r.setTextColor(Ui.accent(c));
                r.setPadding(Ui.dp(c, 8), 0, 0, 0);
                top.addView(r);
            }
            tx.addView(top);
            TextView l2 = Ui.muted(c, it.line2);
            l2.setTextSize(13);
            l2.setPadding(0, Ui.dp(c, 2), 0, 0);
            tx.addView(l2);
            if (it.badge != null) {
                TextView b = Ui.badge(c, it.badge, it.badgeColor);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.topMargin = Ui.dp(c, 6);
                tx.addView(b, blp);
            }
            row.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row.addView(Ui.icon(c, R.drawable.ic_chevron, Ui.sub(c), 20));
            card.addView(row);
            card.setBackground(Ui.pressable(c, card.getBackground(), 16));
            LinearLayout wrap = new LinearLayout(c);
            wrap.setPadding(Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 8));
            wrap.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return wrap;
        }

        private View clickable(final View v, final Item it) {
            View target = v instanceof LinearLayout && ((LinearLayout) v).getChildCount() > 0 ? ((LinearLayout) v).getChildAt(0) : v;
            target.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View x) {
                    open(it);
                }
            });
            return v;
        }

        private TextView price(ListActivity c, Item it, float sp) {
            boolean noPrice = it.right == null || "No price".equals(it.right);
            TextView r = Ui.text(c, noPrice ? "No price" : it.right, noPrice ? sp - 3 : sp, true);
            r.setTextColor(noPrice ? Ui.sub(c) : Ui.accent(c));
            return r;
        }

        private View tag(ListActivity c, Item it) {
            TextView b = Ui.text(c, it.badge, 11, true);
            b.setTextColor(0xFFFFFFFF);
            int ph = Ui.dp(c, 8), pv = Ui.dp(c, 3);
            b.setPadding(ph, pv, ph, pv);
            b.setBackground(Ui.round(c, (it.badgeColor & 0x00FFFFFF) | 0xE6000000, 20));
            b.setMaxLines(1);
            b.setEllipsize(android.text.TextUtils.TruncateAt.END);
            return b;
        }

        /** Big cards show the full photo, so fetch it when this phone only has the small copy. */
        private void bring(final ListActivity c, String photo) {
            if (Fmt.empty(photo) || Photos.here(c, photo)) return;
            Sync.photo(photo, new Runnable() {
                @Override
                public void run() {
                    if (!c.isFinishing()) notifyDataSetChanged();
                }
            });
        }

        private View picture(ListActivity c, Item it, int widthPx, int hPx, float radius) {
            android.widget.FrameLayout pic = new android.widget.FrameLayout(c);
            bring(c, it.photo);
            android.graphics.Bitmap bm = Fmt.empty(it.photo) ? null : Photos.wide(c, it.photo, widthPx);
            if (bm != null) {
                android.widget.ImageView img = new android.widget.ImageView(c);
                img.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                img.setImageBitmap(bm);
                img.setBackground(Ui.round(c, 0xFF000000, radius));
                img.setClipToOutline(true);
                pic.addView(img, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, hPx));
            } else {
                android.widget.FrameLayout empty = new android.widget.FrameLayout(c);
                empty.setBackground(Ui.round(c, Ui.tint(Ui.BLUE, Ui.dark(c) ? 0x33 : 0x14), radius));
                int s = Math.min(Ui.dp(c, 40), hPx / 2);
                empty.addView(Ui.icon(c, R.drawable.ic_car, Ui.tint(Ui.accent(c), 0xB0), 40),
                        new android.widget.FrameLayout.LayoutParams(s, s, android.view.Gravity.CENTER));
                pic.addView(empty, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, hPx));
            }
            return pic;
        }

        /** Compact list row: photo on the left, the essentials on the right. */
        private View listCard(ListActivity c, Item it) {
            LinearLayout card = Ui.card(c);
            int pad = Ui.dp(c, 10);
            card.setPadding(pad, pad, Ui.dp(c, 14), pad);
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            int pw = Ui.dp(c, 118), ph = Ui.dp(c, 88);
            View pic = picture(c, it, pw, ph, 12);
            pic.setContentDescription("Car photo, small");
            row.addView(pic, new LinearLayout.LayoutParams(pw, ph));
            LinearLayout tx = new LinearLayout(c);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(Ui.dp(c, 12), 0, 0, 0);
            TextView title = Ui.text(c, it.title, 16, true);
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tx.addView(title);
            TextView pr = price(c, it, 16);
            pr.setPadding(0, Ui.dp(c, 2), 0, 0);
            tx.addView(pr);
            TextView sp = Ui.text(c, it.specs, 13, false);
            sp.setTextColor(Ui.sub(c));
            sp.setMaxLines(2);
            sp.setPadding(0, Ui.dp(c, 2), 0, 0);
            tx.addView(sp);
            if (it.badge != null) {
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.topMargin = Ui.dp(c, 5);
                tx.addView(tag(c, it), blp);
            }
            row.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            card.addView(row);
            card.setBackground(Ui.pressable(c, card.getBackground(), 22));
            LinearLayout wrap = new LinearLayout(c);
            wrap.setPadding(Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 6));
            wrap.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return wrap;
        }

        /** Grid tile: photo on top, name, price and miles under it. */
        private View gridCard(ListActivity c, Item it) {
            LinearLayout card = Ui.card(c);
            int pad = Ui.dp(c, 8);
            card.setPadding(pad, pad, pad, Ui.dp(c, 12));
            int ph = Ui.dp(c, 112);
            int pw = c.getResources().getDisplayMetrics().widthPixels / 2;
            android.widget.FrameLayout pic = (android.widget.FrameLayout) picture(c, it, pw, ph, 12);
            pic.setContentDescription("Car photo, grid");
            if (it.badge != null) {
                android.widget.FrameLayout.LayoutParams blp = new android.widget.FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.TOP | android.view.Gravity.START);
                blp.setMargins(Ui.dp(c, 6), Ui.dp(c, 6), Ui.dp(c, 6), 0);
                pic.addView(tag(c, it), blp);
            }
            card.addView(pic, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ph));
            LinearLayout tx = new LinearLayout(c);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(Ui.dp(c, 4), Ui.dp(c, 8), Ui.dp(c, 4), 0);
            TextView title = Ui.text(c, it.title, 14, true);
            title.setMaxLines(2);
            title.setMinLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tx.addView(title);
            TextView pr = price(c, it, 15);
            pr.setPadding(0, Ui.dp(c, 3), 0, 0);
            tx.addView(pr);
            TextView mi = Ui.text(c, it.miles, 12, false);
            mi.setTextColor(Ui.sub(c));
            tx.addView(mi);
            card.addView(tx);
            card.setBackground(Ui.pressable(c, card.getBackground(), 22));
            LinearLayout wrap = new LinearLayout(c);
            wrap.setPadding(Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 4));
            wrap.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return wrap;
        }

        /** Inventory card: a big photo on top, then the car, price and a few clean lines. */
        private View carCard(ListActivity c, Item it) {
            LinearLayout card = Ui.card(c);
            int pad = Ui.dp(c, 10);
            card.setPadding(pad, pad, pad, Ui.dp(c, 14));

            android.widget.FrameLayout pic = new android.widget.FrameLayout(c);
            int photoH = Ui.dp(c, 190);
            int widthPx = c.getResources().getDisplayMetrics().widthPixels - Ui.dp(c, 52);
            bring(c, it.photo);
            android.graphics.Bitmap bm = Fmt.empty(it.photo) ? null : Photos.wide(c, it.photo, widthPx);
            if (bm != null) {
                android.widget.ImageView img = new android.widget.ImageView(c);
                img.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                img.setImageBitmap(bm);
                img.setBackground(Ui.round(c, 0xFF000000, 14));
                img.setClipToOutline(true);
                img.setContentDescription("Car photo");
                pic.addView(img, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, photoH));
            } else {
                photoH = Ui.dp(c, 120);
                android.widget.FrameLayout empty = new android.widget.FrameLayout(c);
                empty.setBackground(Ui.round(c, Ui.tint(Ui.BLUE, Ui.dark(c) ? 0x33 : 0x14), 14));
                empty.setContentDescription("No photo yet");
                android.widget.ImageView ic = Ui.icon(c, R.drawable.ic_car, Ui.tint(Ui.accent(c), 0xB0), 48);
                empty.addView(ic, new android.widget.FrameLayout.LayoutParams(Ui.dp(c, 48), Ui.dp(c, 48), android.view.Gravity.CENTER));
                pic.addView(empty, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, photoH));
            }
            if (it.badge != null) {
                TextView b = Ui.text(c, it.badge, 12, true);
                b.setTextColor(0xFFFFFFFF);
                int ph = Ui.dp(c, 10), pv = Ui.dp(c, 4);
                b.setPadding(ph, pv, ph, pv);
                b.setBackground(Ui.round(c, (it.badgeColor & 0x00FFFFFF) | 0xE6000000, 20));
                b.setMaxLines(1);
                b.setEllipsize(android.text.TextUtils.TruncateAt.END);
                android.widget.FrameLayout.LayoutParams blp = new android.widget.FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.TOP | android.view.Gravity.START);
                blp.setMargins(Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10), 0);
                pic.addView(b, blp);
            }
            card.addView(pic, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, photoH));

            LinearLayout body = new LinearLayout(c);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(Ui.dp(c, 6), Ui.dp(c, 12), Ui.dp(c, 6), 0);

            LinearLayout top = new LinearLayout(c);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(android.view.Gravity.TOP);
            TextView title = Ui.text(c, it.title, 18, true);
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (it.right != null) {
                boolean noPrice = "No price".equals(it.right);
                TextView r = Ui.text(c, it.right, noPrice ? 14 : 18, true);
                r.setTextColor(noPrice ? Ui.sub(c) : Ui.accent(c));
                r.setPadding(Ui.dp(c, 10), noPrice ? Ui.dp(c, 3) : 0, 0, 0);
                top.addView(r);
            }
            body.addView(top);

            TextView specs = Ui.text(c, it.specs, 14, false);
            specs.setTextColor(Ui.sub(c));
            specs.setPadding(0, Ui.dp(c, 4), 0, 0);
            body.addView(specs);

            View hr = new View(c);
            hr.setBackgroundColor(Ui.line(c));
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(c, 1)));
            hlp.topMargin = Ui.dp(c, 12);
            hlp.bottomMargin = Ui.dp(c, 10);
            body.addView(hr, hlp);

            LinearLayout foot = new LinearLayout(c);
            foot.setOrientation(LinearLayout.HORIZONTAL);
            foot.setGravity(android.view.Gravity.CENTER_VERTICAL);
            if (it.titleStatus != null) {
                View dot = new View(c);
                dot.setBackground(Ui.oval(Ui.dark(c) ? Ui.lighten(it.titleColor) : it.titleColor));
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(c, 8), Ui.dp(c, 8));
                dlp.rightMargin = Ui.dp(c, 7);
                foot.addView(dot, dlp);
                TextView ts = Ui.text(c, it.titleStatus, 13, false);
                ts.setTextColor(Ui.ink(c));
                ts.setMaxLines(1);
                foot.addView(ts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            } else {
                foot.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1));
            }
            TextView vin = Ui.text(c, it.vin, 12, false);
            vin.setTextColor(Ui.sub(c));
            vin.setTypeface(android.graphics.Typeface.MONOSPACE);
            vin.setLetterSpacing(0.02f);
            vin.setMaxLines(1);
            vin.setPadding(Ui.dp(c, 8), 0, 0, 0);
            foot.addView(vin);
            body.addView(foot);

            card.addView(body);
            card.setBackground(Ui.pressable(c, card.getBackground(), 22));
            LinearLayout wrap = new LinearLayout(c);
            wrap.setPadding(Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 6));
            wrap.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return wrap;
        }
    }
}
