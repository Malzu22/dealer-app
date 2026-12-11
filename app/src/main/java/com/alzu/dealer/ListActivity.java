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
public class ListActivity extends Activity {

    private Db db;
    private Prefs prefs;
    private String mode;
    private String filter;
    private boolean pick;
    private String query = "";
    private LinearLayout chips;
    private TextView summary;
    private final Adapter adapter = new Adapter();

    private static final class Item {
        long id;
        String title, line2, badge, right, photo, avatar;
        int badgeColor, icon, iconColor;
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
        root.addView(summary);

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
                {"open", "Open"}, {"pending", "Pending"}, {"in_transit", "In transit"},
                {"sold_month", "Sold this month"}, {"sold", "Sold"}, {"cancelled", "Cancelled"}, {"all", "All"}};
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
        for (Db.Vehicle v : db.vehicles(null, null, null)) {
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
            String vin = Fmt.empty(v.vin) ? "no VIN" : "…" + v.vin.substring(Math.max(0, v.vin.length() - 8));
            it.line2 = "#" + v.stock + "  ·  " + vin + "  ·  " + (v.miles > 0 ? String.format(java.util.Locale.US, "%,d mi", v.miles) : "miles not set")
                    + "\n" + (v.price > 0 ? "" : "No price  ·  ") + v.daysInStock() + " days"
                    + ("sold".equals(v.status) ? "" : "  ·  " + Ui.label(Ui.TITLE, Ui.TITLE_L, v.title));
            String reason = Db.attentionReason(v, days);
            if ("sold".equals(v.status)) {
                it.badge = "Sold";
                it.badgeColor = Ui.GREEN;
            } else if ("pending".equals(v.status)) {
                it.badge = "Pending";
                it.badgeColor = Ui.PURPLE;
            } else if (!reason.isEmpty()) {
                it.badge = reason;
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
                case "open": keep = "pending".equals(d.stage) || "in_transit".equals(d.stage); break;
                case "pending": keep = "pending".equals(d.stage); break;
                case "in_transit": keep = "in_transit".equals(d.stage); break;
                case "sold_month": keep = "sold".equals(d.stage) && d.date.compareTo(month) >= 0; break;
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
            it.icon = "bhph".equals(d.type) ? R.drawable.ic_money : "finance".equals(d.type) ? R.drawable.ic_trend : R.drawable.ic_doc;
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
        MenuItem add = menu.add(0, 1, 0, "vehicles".equals(mode) ? "+ Car" : "deals".equals(mode) ? "+ Deal" : "+ Customer");
        add.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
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

        public int getCount() { return items.size(); }
        public Object getItem(int i) { return items.get(i); }
        public long getItemId(int i) { return items.get(i).id; }

        public View getView(int i, View convert, ViewGroup parent) {
            Item it = items.get(i);
            ListActivity c = ListActivity.this;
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
    }
}
