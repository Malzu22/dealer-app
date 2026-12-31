package com.alzu.dealer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Menu;
import android.view.MenuItem;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.util.List;
import java.util.Locale;

/** Deal with a desking calculator: price, fees, Texas tax, trade, down, APR, term and payment. */
public class DealActivity extends Activity {

    private Db db;
    private Prefs prefs;
    private Db.Deal d;
    private Db.Customer customer;
    private Db.Vehicle vehicle;
    private LinearLayout buyerTile, carTile, buyerActions;
    private Spinner type, stage, freq;
    private EditText dealNo, date, lender, price, docFee, taxRate, titleFees, service, gap, other;
    private EditText tradeDesc, tradeAllow, tradePayoff, down, apr, term, fixedPay, firstDue, notes;
    private LinearLayout financeBox;
    private View scheduleBtn;
    private TextView result, sumLabel, sumBig, sumLine;
    private LinearLayout docsList;
    private Button packBtn;
    private TextView packNote;
    private LinearLayout packRows;
    /** The spots the PDF being picked goes in. */
    private List<String> addingTo = new java.util.ArrayList<>();
    private String docsType = "", docsShown = "";
    private Finance.Result last;
    private String originalStage;
    private long originalVehicle;
    private Db.Customer cobuyer;
    private More extra, titleWork;
    private LinearLayout coRow;
    private Unsaved unsaved;
    private EditText invTax, salesperson, backGross, tradeYear, tradeMake, tradeModel, tradeVin;
    /** The state fee lines and the lender's fee, by field name. */
    private final java.util.Map<String, Double> fees = new java.util.LinkedHashMap<>();
    private String firstNo = "", typeBefore, quote = "";
    private EditText lenderAddress, titleDue;
    private Spinner taxStatus, vitType;
    private int taxBefore;
    /** The first payment date this screen worked out; it follows the deal date and schedule until someone picks another. */
    private String autoFirst = "";
    /** Warnings already accepted here, so printing after saving doesn't ask again. */
    private final java.util.Set<String> accepted = new java.util.HashSet<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.setup(this);
        db = Db.get(this);
        prefs = new Prefs(this);
        long id = getIntent().getLongExtra("id", 0);
        d = id > 0 ? db.deal(id) : null;
        boolean isNew = d == null;
        if (isNew) {
            d = new Db.Deal();
            d.date = Fmt.today();
            d.docFee = prefs.docFee();
            d.taxRate = prefs.taxRate();
            d.titleFees = prefs.titleFees();
            d.apr = prefs.defaultApr();
            d.term = 36;
            d.firstDue = Compliance.firstDue(d.date, d.frequency);
            d.customerId = getIntent().getLongExtra("customer_id", 0);
            d.vehicleId = getIntent().getLongExtra("vehicle_id", 0);
            d.dealNo = "";
            if (Sync.linked()) {
                // New deals start like on the website: the dealership's fee lines, inventory tax and this salesperson.
                d.titleFees = 0;
                org.json.JSONObject f = prefs.fees();
                for (String[] l : Finance.FEE_LINES) if (f.optDouble(l[0], 0) > 0) d.set(l[0], f.optDouble(l[0]));
                d.titleFees = Finance.govFees(d);
                d.set("inv_tax_rate", prefs.invTaxRate());
                d.set("salesperson", Sync.who());
            }
        }
        if (d.firstDue.equals(Compliance.firstDue(d.date, d.frequency))) autoFirst = d.firstDue;
        extra = new More(d);
        for (String[] l : Finance.FEE_LINES) fees.put(l[0], d.num(l[0]));
        cobuyer = d.cobuyerId > 0 ? db.customer(d.cobuyerId) : null;
        typeBefore = d.type;
        originalStage = isNew ? "" : d.stage;
        originalVehicle = d.vehicleId;
        customer = d.customerId > 0 ? db.customer(d.customerId) : null;
        vehicle = d.vehicleId > 0 ? db.vehicle(d.vehicleId) : null;
        if (isNew && vehicle != null) d.price = asking(vehicle);
        setTitle(isNew ? "New deal" : "Deal #" + d.dealNo);

        LinearLayout page = Ui.page(this);

        // Blue glass summary with the number that matters
        LinearLayout sum = new LinearLayout(this);
        sum.setOrientation(LinearLayout.VERTICAL);
        int sp = Ui.dp(this, 18);
        sum.setPadding(sp, Ui.dp(this, 14), sp, Ui.dp(this, 16));
        android.graphics.drawable.GradientDrawable sg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{0xFF2F6BFF, 0xFF5856D6});
        sg.setCornerRadius(Ui.dp(this, 22));
        sum.setBackground(sg);
        sumLabel = Ui.text(this, "", 13, false);
        sumLabel.setTextColor(0xB3FFFFFF);
        sumBig = Ui.text(this, "", 30, true);
        sumBig.setTextColor(0xFFFFFFFF);
        sumBig.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
        sumLine = Ui.text(this, "", 13, false);
        sumLine.setTextColor(0xD9FFFFFF);
        sum.addView(sumLabel);
        sum.addView(sumBig);
        sum.addView(sumLine);
        LinearLayout.LayoutParams slp = Ui.wide();
        slp.bottomMargin = Ui.dp(this, 12);
        page.addView(sum, slp);

        LinearLayout who = Ui.card(this);
        who.addView(Ui.step(this, 1, "Buyer and car", null));
        buyerTile = pickTile(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivityForResult(new Intent(DealActivity.this, ListActivity.class)
                        .putExtra("mode", "customers").putExtra("pick", true), Ui.REQ_PICK_CUSTOMER);
            }
        });
        who.addView(buyerTile);
        buyerActions = new LinearLayout(this);
        buyerActions.setOrientation(LinearLayout.HORIZONTAL);
        buyerActions.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 10));
        who.addView(buyerActions);
        // On its own line, since a name can be long.
        coRow = new LinearLayout(this);
        coRow.setPadding(0, 0, 0, Ui.dp(this, 10));
        who.addView(coRow);
        carTile = pickTile(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivityForResult(new Intent(DealActivity.this, ListActivity.class)
                        .putExtra("mode", "vehicles").putExtra("pick", true), Ui.REQ_PICK_VEHICLE);
            }
        });
        who.addView(carTile);
        View spacer = new View(this);
        who.addView(spacer, new LinearLayout.LayoutParams(1, Ui.dp(this, 8)));
        showPicks();
        type = Ui.choice(who, "How are they paying?", Ui.DEAL_TYPE_L, Ui.indexOf(Ui.DEAL_TYPE, d.type));
        lender = Ui.field(who, "Lender (for outside finance)", d.lender, Ui.TEXT);
        lenderAddress = extra.field(who, "lender_address", "Lender's address (for the title)", Ui.TEXT);
        page.addView(who);

        LinearLayout desk = Ui.card(this);
        desk.addView(Ui.step(this, 2, "Price", "Tax, fees and the total are worked out for you"));
        LinearLayout p1 = Ui.row(this);
        price = Ui.field(p1, "Sale price", Ui.money(d.price), Ui.MONEY);
        down = Ui.field(p1, "Cash down", Ui.money(d.cashDown), Ui.MONEY);
        desk.addView(p1);
        LinearLayout p2 = Ui.row(this);
        docFee = Ui.field(p2, "Doc fee", Ui.money(d.docFee), Ui.MONEY);
        taxRate = Ui.field(p2, "Sales tax %", Fmt.rate(d.taxRate), Ui.MONEY);
        desk.addView(p2);
        titleFees = Ui.field(desk, "Title and license", Ui.money(d.titleFees), Ui.MONEY);
        financeBox = new LinearLayout(this);
        financeBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout f1 = Ui.row(this);
        apr = Ui.field(f1, "APR %", Fmt.rate(d.apr), Ui.MONEY);
        term = Ui.field(f1, "Number of payments", d.term > 0 ? String.valueOf(d.term) : "", Ui.NUMBER);
        financeBox.addView(f1);
        LinearLayout f2 = Ui.row(this);
        freq = Ui.choice(f2, "Paid", Finance.FREQ_LABELS, Ui.indexOf(Finance.FREQ_KEYS, d.frequency));
        firstDue = Ui.dateField(f2, "First payment due", d.firstDue);
        financeBox.addView(f2);
        fixedPay = Ui.field(financeBox, "Fixed payment (optional: works out the number of payments)", Ui.money(d.targetPayment), Ui.MONEY);
        desk.addView(financeBox);

        result = Ui.text(this, "", 15, false);
        result.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
        result.setLineSpacing(0, 1.15f);
        desk.addView(result);
        scheduleBtn = Ui.button(this, "Payment schedule", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSchedule();
            }
        });
        desk.addView(scheduleBtn);

        desk.addView(Ui.divider(this));
        LinearLayout tr = More.part(this, desk, "Trade-in", "Only if they're trading a car in", d.tradeAllowance > 0 || d.tradePayoff > 0 || !Fmt.empty(tradeShown()) || !Fmt.empty(d.get("trade_vin")));
        tradeDesc = Ui.field(tr, "Trade-in (year make model)", tradeShown(), Ui.TEXT);
        LinearLayout p4 = Ui.row(this);
        tradeAllow = Ui.field(p4, "Trade allowance", Ui.money(d.tradeAllowance), Ui.MONEY);
        tradePayoff = Ui.field(p4, "Trade payoff", Ui.money(d.tradePayoff), Ui.MONEY);
        tr.addView(p4);
        tradeVin = extra.field(tr, "trade_vin", "Trade-in VIN", Ui.CAPS);
        LinearLayout x2 = Ui.row(this);
        tradeYear = extra.field(x2, "trade_year", "Trade year", More.YEAR);
        tradeMake = extra.field(x2, "trade_make", "Trade make", Ui.TEXT);
        tr.addView(x2);
        LinearLayout x3 = Ui.row(this);
        tradeModel = extra.field(x3, "trade_model", "Trade model", Ui.TEXT);
        extra.field(x3, "trade_miles", "Trade miles", More.WHOLE);
        tr.addView(x3);
        LinearLayout x4 = Ui.row(this);
        extra.field(x4, "trade_body", "Trade body", Ui.TEXT);
        extra.field(x4, "trade_color", "Trade color", Ui.TEXT);
        tr.addView(x4);
        LinearLayout x5 = Ui.row(this);
        extra.field(x5, "trade_title", "Trade title #", Ui.CAPS);
        extra.field(x5, "trade_plate", "Trade plate", Ui.CAPS);
        tr.addView(x5);
        extra.field(tr, "payoff_lender", "Payoff goes to (lienholder)", Ui.TEXT);
        extra.field(tr, "payoff_address", "Lienholder address", Ui.TEXT);
        LinearLayout x6 = Ui.row(this);
        extra.field(x6, "payoff_phone", "Lienholder phone", Ui.PHONE);
        extra.date(x6, "payoff_good", "Payoff good through");
        tr.addView(x6);

        desk.addView(Ui.divider(this));
        LinearLayout fee = More.part(this, desk, "More fees and add-ons", "Fees line by line, service contract, GAP", d.serviceContract > 0 || d.gap > 0 || d.otherFees > 0);
        fee.addView(Ui.button(this, "State and lender fees, line by line", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                feeLines();
            }
        }));
        LinearLayout p3 = Ui.row(this);
        service = Ui.field(p3, "Service contract", Ui.money(d.serviceContract), Ui.MONEY);
        gap = Ui.field(p3, "GAP", Ui.money(d.gap), Ui.MONEY);
        other = Ui.field(p3, "Other fees", Ui.money(d.otherFees), Ui.MONEY);
        fee.addView(p3);
        page.addView(desk);

        // Everything to print, right after the numbers it's filled from.
        LinearLayout docs = Ui.card(this);
        docs.addView(Ui.step(this, 3, "Paperwork", "Filled in from this deal. Signature lines are left blank."));
        packNote = Ui.text(this, "", 14, false);
        packNote.setLineSpacing(Ui.dp(this, 3), 1f);
        packNote.setPadding(Ui.dp(this, 4), Ui.dp(this, 2), 0, Ui.dp(this, 8));
        docs.addView(packNote);
        packRows = new LinearLayout(this);
        packRows.setOrientation(LinearLayout.VERTICAL);
        docs.addView(packRows);
        packBtn = Ui.primary(this, "Print the paperwork", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openDoc(Docs.PACKET);
            }
        });
        docs.addView(packBtn, Ui.wide());
        LinearLayout two = Ui.row(this);
        two.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        two.addView(pill("Other packs", R.drawable.ic_doc, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                choosePack();
            }
        }));
        two.addView(Ui.gap(this, 0), new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        two.addView(pill("Deal jacket", R.drawable.ic_doc, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showJacket();
            }
        }));
        docs.addView(two);
        docs.addView(Ui.button(this, "Paperwork check", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openPage("check");
            }
        }));
        docs.addView(Ui.divider(this));
        LinearLayout one = More.part(this, docs, "Print a single form", "Any form this deal can use", false);
        docsList = new LinearLayout(this);
        docsList.setOrientation(LinearLayout.VERTICAL);
        one.addView(docsList);
        page.addView(docs);

        LinearLayout end = Ui.card(this);
        end.addView(Ui.step(this, 4, "Finish the sale", null));
        LinearLayout r2 = Ui.row(this);
        stage = Ui.choice(r2, "Where is this deal?", Ui.STAGE_L, Ui.indexOf(Ui.STAGE, d.stage));
        date = Ui.dateField(r2, "Sale date", d.date);
        end.addView(r2);
        notes = Ui.field(end, "Deal notes", d.notes, Ui.MULTI);
        View sp2 = new View(this);
        end.addView(sp2, new LinearLayout.LayoutParams(1, Ui.dp(this, 10)));
        end.addView(Ui.divider(this));

        titleWork = new More(d);
        end.addView(Ui.button(this, "Money received", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openPage("money");
            }
        }));
        LinearLayout tw = More.part(this, end, "After the sale: title", "Where the title is and when it's due", !Fmt.empty(d.get("title_work")));
        titleWork.choice(tw, "title_work", "Title status", Ui.TITLE_WORK, Ui.TITLE_WORK_L);
        LinearLayout t1 = Ui.row(this);
        titleWork.field(t1, "title_number", "Title #", Ui.CAPS);
        titleWork.field(t1, "title_state", "Title state", Ui.CAPS);
        tw.addView(t1);
        LinearLayout t2 = Ui.row(this);
        titleWork.field(t2, "title_county", "County it is filed in", Ui.TEXT);
        titleDue = titleWork.date(t2, "title_due", "File title by");
        tw.addView(t2);
        LinearLayout t3 = Ui.row(this);
        titleWork.date(t3, "title_filed", "Filed with the county on");
        titleWork.date(t3, "title_done", "Title issued on");
        tw.addView(t3);
        // Not one of the title details that sales staff may change on a sold deal, so it's saved with the rest of the deal.
        extra.date(tw, "note_sold", "In-house contract sold on");

        end.addView(Ui.divider(this));

        LinearLayout in = More.part(this, end, "Buyer's insurance and We Owe", "Prints on the insurance and We Owe forms", false);
        extra.field(in, "ins_company", "Insurance company", Ui.TEXT);
        LinearLayout n1 = Ui.row(this);
        extra.field(n1, "ins_policy", "Policy #", Ui.CAPS);
        extra.date(n1, "ins_date", "Effective date");
        in.addView(n1);
        LinearLayout n2 = Ui.row(this);
        extra.field(n2, "ins_agent", "Agent", Ui.TEXT);
        extra.field(n2, "ins_phone", "Agent phone", Ui.PHONE);
        in.addView(n2);
        extra.field(in, "ins_deductible", "Maximum deductible you allow", More.AMOUNT);
        extra.field(in, "we_owe", "What you still owe the buyer, one per line", Ui.MULTI);

        end.addView(Ui.divider(this));

        LinearLayout md = More.part(this, end, "Deal number, salesperson and tax settings", null, !Fmt.empty(d.get("tax_status")));
        LinearLayout r1 = Ui.row(this);
        dealNo = Ui.field(r1, "Deal #", Fmt.empty(d.dealNo) ? db.nextDealNo() : d.dealNo, Ui.PLAIN);
        firstNo = isNew ? Ui.str(dealNo) : "";
        salesperson = extra.field(r1, "salesperson", "Salesperson", Ui.TEXT);
        md.addView(r1);
        taxStatus = extra.choice(md, "tax_status", "Sales tax is", Ui.TAX_STATUS, Ui.TAX_STATUS_L);
        taxBefore = taxStatus.getSelectedItemPosition();
        LinearLayout x1 = Ui.row(this);
        invTax = extra.field(x1, "inv_tax_rate", "Inventory tax %", More.AMOUNT);
        backGross = extra.field(x1, "back_gross", "Back-end gross", More.AMOUNT);
        md.addView(x1);
        vitType = extra.choice(md, "vit_type", "Inventory tax type", Ui.VIT_TYPE, Ui.VIT_TYPE_L);
        page.addView(end);

        LinearLayout actions = Ui.row(this);
        actions.addView(Ui.primary(this, "Save deal", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
            }
        }), Ui.weight(1));
        page.addView(actions);

        setContentView(Ui.scroll(this, page));

        TextWatcher w = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(Editable s) {
                recalc();
            }
        };
        for (EditText e : new EditText[]{price, docFee, taxRate, titleFees, service, gap, other, tradeAllow, tradePayoff, down, apr, term, fixedPay, invTax, date, tradeDesc, tradeYear, tradeMake, tradeVin}) {
            e.addTextChangedListener(w);
        }
        AdapterView.OnItemSelectedListener sel = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (parent == type) typeChanged();
                if (parent == taxStatus) taxChanged();
                recalc();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        };
        type.setOnItemSelectedListener(sel);
        freq.setOnItemSelectedListener(sel);
        taxStatus.setOnItemSelectedListener(sel);
        vitType.setOnItemSelectedListener(sel);
        showFees();
        recalc();
        unsaved = new Unsaved(this);
        unsaved.extra = unsaved.extraStart = picks();
    }

    /** What's chosen rather than typed, so leaving asks about it too. */
    private String picks() {
        return (customer == null ? 0 : customer.id) + "/" + (cobuyer == null ? 0 : cobuyer.id) + "/" + (vehicle == null ? 0 : vehicle.id) + "/" + fees;
    }

    @Override
    public void onBackPressed() {
        unsaved.extra = picks();
        unsaved.ask(new Runnable() {
            @Override
            public void run() {
                finish();
            }
        });
    }

    private static double asking(Db.Vehicle v) {
        return v.num("special_price") > 0 ? v.num("special_price") : v.price;
    }

    /** A sale to another dealer has no doc fee or state fees, like on the website. */
    private void typeChanged() {
        String now = Ui.DEAL_TYPE[type.getSelectedItemPosition()];
        if (now.equals(typeBefore)) return;
        boolean was = "wholesale".equals(typeBefore), is = "wholesale".equals(now);
        typeBefore = now;
        if (d.id > 0) return;
        String status = Ui.TAX_STATUS[taxStatus.getSelectedItemPosition()];
        if (is || !"out_of_state".equals(status)) taxStatus.setSelection(Ui.indexOf(Ui.TAX_STATUS, is ? "resale" : "bhph".equals(now) && !prefs.sfPermit().isEmpty() ? "deferred" : ""));
        if (was == is) return;
        docFee.setText(is ? "" : Ui.money(prefs.docFee()));
        titleFees.setText(is ? "" : Ui.money(prefs.titleFees()));
        org.json.JSONObject f = prefs.fees();
        for (String[] l : Finance.FEE_LINES) fees.put(l[0], is || !Sync.linked() ? 0 : f.optDouble(l[0], 0));
        showFees();
    }

    /** A car leaving Texas isn't titled or registered here, so those fees come off. The buyer's temporary plate stays. */
    private void taxChanged() {
        int now = taxStatus.getSelectedItemPosition();
        if (now == taxBefore) return;
        taxBefore = now;
        if (!"out_of_state".equals(Ui.TAX_STATUS[now])) return;
        for (String[] l : Finance.FEE_LINES) if (!l[2].isEmpty() && !"plate_fee".equals(l[0])) fees.put(l[0], 0.0);
        titleFees.setText("");
        showFees();
    }

    /** Older deals can have a "0" here, which means there's no trade-in. */
    private String tradeShown() {
        return "0".equals(d.tradeDesc) ? "" : d.tradeDesc;
    }

    private double govLines() {
        double s = 0;
        for (String[] l : Finance.FEE_LINES) if (!l[2].isEmpty()) s += fees.get(l[0]);
        return Finance.r2(s);
    }

    /** With fee lines filled in, Title and license shows their sum and is changed through the lines. */
    private void showFees() {
        double s = govLines();
        titleFees.setEnabled(s <= 0);
        if (s > 0) titleFees.setText(Ui.money(s));
    }

    private void feeLines() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 18);
        box.setPadding(p, 0, p, p);
        final java.util.Map<String, EditText> in = new java.util.LinkedHashMap<>();
        LinearLayout r = null;
        for (int i = 0; i < Finance.FEE_LINES.length; i++) {
            if (i % 2 == 0) {
                r = Ui.row(this);
                box.addView(r);
            }
            String[] l = Finance.FEE_LINES[i];
            in.put(l[0], Ui.field(r, l[1], Ui.money(fees.get(l[0])), Ui.MONEY));
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this).setTitle("State and lender fees").setView(sv)
                .setPositiveButton("Use these", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        double before = govLines();
                        for (String k : in.keySet()) fees.put(k, Ui.num(in.get(k)));
                        if (before > 0 && govLines() <= 0) titleFees.setText("");
                        showFees();
                        recalc();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** A tappable row for the buyer or the car. */
    private LinearLayout pickTile(View.OnClickListener click) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.HORIZONTAL);
        t.setGravity(android.view.Gravity.CENTER_VERTICAL);
        int p = Ui.dp(this, 12);
        t.setPadding(p, p, Ui.dp(this, 8), p);
        t.setBackground(Ui.pressable(this, Ui.round(this, Ui.dark(this) ? 0x26FFFFFF : 0x0F0F172A, 16), 16));
        t.setOnClickListener(click);
        t.setLayoutParams(Ui.wide());
        return t;
    }

    private void fillTile(LinearLayout t, View lead, String label, String main, String sub, boolean empty) {
        t.removeAllViews();
        t.addView(lead);
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 6), 0);
        TextView l = Ui.text(this, label, 12, true);
        l.setTextColor(Ui.sub(this));
        l.setAllCaps(true);
        l.setLetterSpacing(0.06f);
        tx.addView(l);
        TextView m = Ui.text(this, main, 16, true);
        if (empty) m.setTextColor(Ui.accent(this));
        m.setMaxLines(2);
        tx.addView(m);
        if (!Fmt.empty(sub)) {
            TextView s2 = Ui.text(this, sub, 13, false);
            s2.setTextColor(Ui.sub(this));
            s2.setMaxLines(2);
            tx.addView(s2);
        }
        t.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        t.addView(Ui.icon(this, R.drawable.ic_chevron, Ui.sub(this), 20));
        t.setContentDescription(label + ": " + main);
    }

    private TextView pill(String label, int icon, View.OnClickListener click) {
        TextView b = Ui.text(this, label, 14, true);
        b.setTextColor(Ui.accent(this));
        android.graphics.drawable.Drawable ic = getDrawable(icon);
        if (ic != null) {
            ic = ic.mutate();
            ic.setTint(Ui.accent(this));
            int s = Ui.dp(this, 18);
            ic.setBounds(0, 0, s, s);
            b.setCompoundDrawables(ic, null, null, null);
            b.setCompoundDrawablePadding(Ui.dp(this, 4));
        }
        int ph = Ui.dp(this, 12), pv = Ui.dp(this, 7);
        b.setPadding(Ui.dp(this, 8), pv, ph, pv);
        b.setBackground(Ui.pressable(this, Ui.round(this, Ui.tint(Ui.accent(this), Ui.dark(this) ? 0x33 : 0x1A), 18), 18));
        b.setOnClickListener(click);
        return b;
    }

    private void showPicks() {
        if (customer == null) {
            fillTile(buyerTile, Ui.iconCircle(this, R.drawable.ic_person, Ui.accent(this), 44), "Buyer", "Choose a buyer", "From your customers", true);
        } else {
            StringBuilder sub = new StringBuilder();
            if (!Fmt.empty(customer.phone)) sub.append(customer.phone);
            if (!Fmt.empty(customer.email)) sub.append(sub.length() > 0 ? "  ·  " : "").append(customer.email);
            if (sub.length() == 0 && !Fmt.empty(customer.city)) sub.append(customer.city);
            fillTile(buyerTile, Ui.avatar(this, customer.name(), 44), "Buyer", customer.name(), sub.toString(), false);
        }
        buyerActions.removeAllViews();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        lp.rightMargin = Ui.dp(this, 8);
        buyerActions.addView(pill("New buyer", R.drawable.ic_add, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivityForResult(new Intent(DealActivity.this, CustomerActivity.class).putExtra("return_id", true), Ui.REQ_NEW_BUYER);
            }
        }), lp);
        if (customer != null) {
            final long cid = customer.id;
            buyerActions.addView(pill("Buyer details", R.drawable.ic_person, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivityForResult(new Intent(DealActivity.this, CustomerActivity.class).putExtra("id", cid), Ui.REQ_EDIT_BUYER);
                }
            }), lp);
        }
        coRow.removeAllViews();
        coRow.setVisibility(customer == null ? View.GONE : View.VISIBLE);
        if (customer != null) {
            coRow.addView(pill(cobuyer == null ? "Add co-buyer" : "Co-buyer: " + cobuyer.name(), R.drawable.ic_person, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (cobuyer == null) pickCobuyer();
                    else new AlertDialog.Builder(DealActivity.this).setTitle("Co-buyer: " + cobuyer.name())
                            .setItems(new String[]{"Choose someone else", "Remove from this deal"}, new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
                                    if (which == 0) {
                                        pickCobuyer();
                                    } else {
                                        cobuyer = null;
                                        showPicks();
                                        recalc();
                                    }
                                }
                            }).show();
                }
            }));
        }
        if (vehicle == null) {
            fillTile(carTile, Ui.iconCircle(this, R.drawable.ic_car, Ui.accent(this), 44), "Car", "Choose a car", "From your inventory", true);
        } else {
            StringBuilder sub = new StringBuilder();
            if (!Fmt.empty(vehicle.stock)) sub.append("Stock ").append(vehicle.stock);
            if (vehicle.price > 0) sub.append(sub.length() > 0 ? "  ·  " : "").append(Fmt.money0(vehicle.price));
            if (vehicle.miles > 0) sub.append(sub.length() > 0 ? "  ·  " : "").append(String.format(java.util.Locale.US, "%,d mi", vehicle.miles));
            View lead = Ui.photo(this, vehicle.mainPhoto(), 64, 48);
            fillTile(carTile, lead, "Car", vehicle.name(), sub.toString(), false);
        }
    }

    private void pickCobuyer() {
        startActivityForResult(new Intent(this, ListActivity.class).putExtra("mode", "customers").putExtra("pick", true), Ui.REQ_PICK_COBUYER);
    }

    private Finance.Input input() {
        Finance.Input in = new Finance.Input();
        in.cashPrice = Ui.num(price);
        in.docFee = Ui.num(docFee);
        in.taxRate = Ui.num(taxRate);
        in.titleFees = govLines() > 0 ? govLines() : Finance.r2(Ui.num(titleFees));
        in.lenderFee = fees.get("lender_fee");
        in.invTaxRate = Ui.num(invTax);
        in.serviceContract = Ui.num(service);
        in.gap = Ui.num(gap);
        in.otherFees = Ui.num(other);
        in.tradeAllowance = Ui.num(tradeAllow);
        in.tradePayoff = Ui.num(tradePayoff);
        in.cashDown = Ui.num(down);
        in.apr = Ui.num(apr);
        in.term = (int) Ui.num(term);
        in.frequency = Finance.FREQ_KEYS[freq.getSelectedItemPosition()];
        in.targetPayment = Ui.num(fixedPay);
        String t = Ui.DEAL_TYPE[type.getSelectedItemPosition()];
        in.financed = Finance.financed(t);
        in.taxed(t, Ui.picked(taxStatus, Ui.TAX_STATUS, d.get("tax_status")), Ui.picked(vitType, Ui.VIT_TYPE, d.get("vit_type")));
        return in;
    }

    private void recalc() {
        if (result == null || freq == null) return;
        String due = Compliance.firstDue(dealDate(), Ui.picked(freq, Finance.FREQ_KEYS, d.frequency));
        if (!autoFirst.isEmpty() && Ui.str(firstDue).equals(autoFirst) && !due.equals(autoFirst)) {
            autoFirst = due;
            firstDue.setText(due);
        }
        Finance.Input in = input();
        financeBox.setVisibility(in.financed ? View.VISIBLE : View.GONE);
        scheduleBtn.setVisibility(in.financed ? View.VISIBLE : View.GONE);
        int byLender = "finance".equals(Ui.DEAL_TYPE[type.getSelectedItemPosition()]) ? View.VISIBLE : View.GONE;
        ((View) lender.getParent()).setVisibility(byLender);
        ((View) lenderAddress.getParent()).setVisibility(byLender);
        Finance.Result r = Finance.desk(in);
        last = r;
        StringBuilder s = new StringBuilder();
        s.append("Sales tax: ").append(Fmt.money(r.salesTax)).append('\n');
        if (r.inventoryTax > 0) s.append("Inventory tax: ").append(Fmt.money(r.inventoryTax)).append('\n');
        if (in.titleFees > 0) s.append("Title and state fees: ").append(Fmt.money(in.titleFees)).append('\n');
        if (in.lenderFee > 0) s.append("Lender fee: ").append(Fmt.money(in.lenderFee)).append('\n');
        s.append("Total cash price: ").append(Fmt.money(r.totalCashPrice)).append('\n');
        if (r.negativeEquity > 0) s.append("Negative equity rolled in: ").append(Fmt.money(r.negativeEquity)).append('\n');
        s.append("Total down: ").append(Fmt.money(r.totalDown)).append('\n');
        if (in.financed && r.amountFinanced > 0) {
            s.append("Amount financed: ").append(Fmt.money(r.amountFinanced)).append('\n');
            if (r.paymentTooLow) s.append("That fixed payment doesn't cover the interest. Showing the payment for the number of payments instead.\n");
            s.append("PAYMENT: ").append(Fmt.money(r.payment)).append(' ')
                    .append(Finance.freqLabel(in.frequency).toLowerCase(Locale.US)).append(" × ").append(r.term);
            if (Math.abs(r.lastPayment - r.payment) >= 0.01) s.append(" (last one ").append(Fmt.money(r.lastPayment)).append(')');
            s.append('\n');
            s.append("Finance charge: ").append(Fmt.money(r.financeCharge)).append('\n');
            s.append("Total of payments: ").append(Fmt.money(r.totalOfPayments)).append('\n');
            s.append("Total sale price: ").append(Fmt.money(r.totalSalePrice)).append('\n');
        } else {
            s.append("Balance due at signing: ").append(Fmt.money(Math.max(0, r.amountFinanced))).append('\n');
        }
        quote = s.toString().trim();
        if (vehicle != null) {
            double gross = Finance.front(in.cashPrice, in.docFee, vehicle);
            s.append("Front gross on the car: ").append(Fmt.money0(gross));
        }
        result.setText(s.toString().trim());

        String t = Ui.DEAL_TYPE[type.getSelectedItemPosition()];
        if (in.financed && r.amountFinanced > 0) {
            sumLabel.setText("Payment  \u00B7  " + Ui.label(Ui.DEAL_TYPE, Ui.DEAL_TYPE_L, t));
            sumBig.setText(Fmt.money(r.payment));
            sumLine.setText(Finance.freqLabel(in.frequency) + " \u00D7 " + r.term + "  \u00B7  " + Fmt.rate(in.apr) + "% APR  \u00B7  financed " + Fmt.money0(r.amountFinanced));
        } else {
            sumLabel.setText("Due at signing  \u00B7  " + Ui.label(Ui.DEAL_TYPE, Ui.DEAL_TYPE_L, t));
            sumBig.setText(Fmt.money(Math.max(0, r.amountFinanced)));
            sumLine.setText("Total cash price " + Fmt.money0(r.totalCashPrice) + "  \u00B7  down " + Fmt.money0(r.totalDown));
        }
        if (vehicle != null) sumLine.append("\nFront gross " + Fmt.money0(Finance.front(in.cashPrice, in.docFee, vehicle)) + " on #" + vehicle.stock + " " + vehicle.name());
        renderDocs(t);
    }

    private String dealDate() {
        return Fmt.empty(Ui.str(date)) ? Fmt.today() : Ui.str(date);
    }

    /** What's on screen, as far as choosing its papers goes. */
    private Docs.Data onScreen(String t) {
        Db.Deal p = new Db.Deal();
        p.type = t;
        p.date = dealDate();
        p.tradeDesc = Ui.str(tradeDesc);
        p.tradeAllowance = Ui.num(tradeAllow);
        p.tradePayoff = Ui.num(tradePayoff);
        p.set("trade_year", (long) Ui.num(tradeYear));
        p.set("trade_make", Ui.str(tradeMake));
        p.set("trade_vin", Ui.str(tradeVin));
        p.set("tax_status", Ui.picked(taxStatus, Ui.TAX_STATUS, d.get("tax_status")));
        Docs.Data x = new Docs.Data(p, vehicle, customer, prefs);
        x.co = cobuyer;
        return x;
    }

    /** Another pack for this deal, or a new one of their own. */
    private void choosePack() {
        final List<Packs.Pack> l = Packs.all(prefs);
        boolean own = false;
        final String[] names = new String[l.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = l.get(i).name() + (l.get(i).mine() ? "  \u00B7  yours" : "");
            own |= l.get(i).mine();
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("Print a pack").setItems(names, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                openDoc(l.get(which).key());
            }
        }).setNegativeButton("Cancel", null).setPositiveButton("Make my own pack", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                PackActivity.open(DealActivity.this, null);
            }
        });
        if (own) b.setNeutralButton("Change mine", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                PackActivity.choose(DealActivity.this, prefs);
            }
        });
        b.show();
    }

    private void renderDocs(String t) {
        final List<String[]> forms = Docs.forDeal(onScreen(t));
        StringBuilder which = new StringBuilder(t);
        for (String[] f : forms) which.append(' ').append(f[0]);
        Docs.Data x = onScreen(t);
        Packs.Pack pack = Packs.fits(Packs.all(prefs), t, vehicle);
        List<String> items = Docs.packItems(pack.items(), pack.mine(), x);
        x.spots = true;
        List<String> shown = Docs.packItems(pack.items(), pack.mine(), x);
        which.append(' ').append(pack.o).append(items).append(shown).append(d.more.optJSONObject("papers"));
        if (which.toString().equals(docsShown)) return;
        docsShown = which.toString();
        docsType = t;
        StringBuilder in = new StringBuilder(pack.name());
        boolean own = false;
        for (String k : shown) own |= Papers.spot(k);
        List<String> left = Papers.missing(items, d);
        if (!own) for (int i = 0; i < items.size(); i++) in.append('\n').append(i + 1).append(".  ").append(Docs.docName(items.get(i)));
        else if (!left.isEmpty()) in.append('\n').append(left.size() == 1 ? "1 paper still to add. Print it in DealerCenter for this deal, save as PDF, and add it here." : left.size() + " papers still to add. Print them in DealerCenter for this deal, save as PDF, and add them here.");
        packRows.removeAllViews();
        if (own) showSpots(shown, left);
        android.text.SpannableString bold = new android.text.SpannableString(in);
        bold.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, pack.name().length(), 0);
        packNote.setText(bold);
        docsList.removeAllViews();
        boolean first = true;
        for (final String[] doc : forms) {
            if (!first) docsList.addView(Ui.divider(this));
            first = false;
            LinearLayout r = Ui.row(this);
            r.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
            boolean internal = Docs.RECAP.equals(doc[0]) || Docs.TITLE_WORKSHEET.equals(doc[0]);
            r.addView(Ui.iconCircle(this, internal ? R.drawable.ic_trend : R.drawable.ic_doc, internal ? Ui.GRAY : Ui.accent(this), 38));
            LinearLayout tx = new LinearLayout(this);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 6), 0);
            tx.addView(Ui.text(this, doc[1], 15, true));
            TextView dd = Ui.muted(this, doc[2]);
            dd.setTextSize(12.5f);
            tx.addView(dd);
            r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            r.addView(Ui.icon(this, R.drawable.ic_chevron, Ui.sub(this), 20));
            r.setBackground(Ui.pressable(this, Ui.round(this, 0x00000000, 10), 10));
            r.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openDoc(doc[0]);
                }
            });
            docsList.addView(r);
        }
        docsList.addView(Ui.divider(this));
        docsList.addView(Ui.button(this, "More official forms", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<String> more = OfficialForms.keys();
                for (String[] f : forms) more.remove(f[0]);
                Docs.Data x = onScreen(docsType);
                for (int i = more.size() - 1; i >= 0; i--) if (!Docs.applies(more.get(i), x)) more.remove(i);
                pickForm(DealActivity.this, more, new Picked() {
                    @Override
                    public void form(String key) {
                        openDoc(key);
                    }
                });
            }
        }));
    }

    // ---------- The dealership's own PDFs on this deal ----------

    private void showSpots(List<String> items, final List<String> left) {
        java.util.Map<String, String> first = new java.util.HashMap<>();
        int n = 0;
        for (final String k : items) {
            n++;
            if (!Papers.spot(k)) {
                TextView t = Ui.text(this, n + ".  " + Docs.docName(k), 14, false);
                t.setPadding(Ui.dp(this, 4), Ui.dp(this, 7), 0, Ui.dp(this, 7));
                packRows.addView(t);
                continue;
            }
            final JSONObject p = Papers.of(d, k);
            LinearLayout r = Ui.row(this);
            r.setGravity(android.view.Gravity.CENTER_VERTICAL);
            r.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
            LinearLayout tx = new LinearLayout(this);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.addView(Ui.text(this, n + ".  " + Docs.docName(k).replace(" (your PDF)", ""), 14, true));
            String said = Docs.docDesc(k) + (left.contains(k) ? "" : ". Optional: a car this old doesn't need one");
            if (p != null) {
                String before = first.get(p.optString("id"));
                said = before != null ? "In the same PDF as the " + Papers.word(before) : p.optString("name") + "  \u00B7  " + (p.optInt("pages") == 1 ? "1 page" : p.optInt("pages") + " pages");
                if (before == null) first.put(p.optString("id"), k);
            }
            TextView sub = Ui.muted(this, said);
            sub.setTextSize(12.5f);
            tx.addView(sub);
            r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            Button b = Ui.button(this, p == null ? "Add PDF" : "Added", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (p == null) pickPaper(java.util.Collections.singletonList(k));
                    else paperChoices(p);
                }
            });
            b.setContentDescription((p == null ? "Add PDF: " : "Added: ") + Papers.word(k));
            // As wide as its words: a full-width button would leave no room for the paper's name.
            r.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            packRows.addView(r);
        }
        // A spot that isn't in left may stay empty, but one PDF can still fill it.
        final List<String> empty = Papers.missing(items, d);
        if (empty.size() > 1) packRows.addView(Ui.button(this, empty.size() == 3 ? "One PDF has all three" : "One PDF has both", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickPaper(empty);
            }
        }));
    }

    /** Saves the deal first, so the PDF has a deal to go with. */
    private void pickPaper(final List<String> spots) {
        checked(new Runnable() {
            @Override
            public void run() {
                if (!persist()) return;
                addingTo = new java.util.ArrayList<>(spots);
                try {
                    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf"), Ui.REQ_PAPER);
                } catch (android.content.ActivityNotFoundException e) {
                    Toast.makeText(DealActivity.this, "This phone has no app to pick files with.", Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void addPaper(android.net.Uri uri) {
        if (addingTo.isEmpty()) {
            Toast.makeText(this, "Tap Add PDF and pick the file again.", Toast.LENGTH_LONG).show();
            return;
        }
        String name = fileName(uri);
        try {
            Papers.add(this, db, d, addingTo, uri, name);
            Toast.makeText(this, name + " is on this deal", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, name + " wasn't added: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
        docsShown = "";
        recalc();
    }

    private String fileName(android.net.Uri uri) {
        try {
            android.database.Cursor q = getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (q != null) {
                try {
                    if (q.moveToFirst() && !Fmt.empty(q.getString(0))) return q.getString(0);
                } finally {
                    q.close();
                }
            }
        } catch (RuntimeException ignored) {
            // Some file apps don't give a name.
        }
        return Fmt.empty(uri.getLastPathSegment()) ? "paper.pdf" : uri.getLastPathSegment();
    }

    private void paperChoices(final JSONObject p) {
        final List<String> same = new java.util.ArrayList<>();
        for (String k : Papers.SPOTS) if (Papers.of(d, k) != null && Papers.of(d, k).optString("id").equals(p.optString("id"))) same.add(k);
        new AlertDialog.Builder(this).setTitle(p.optString("name")).setMessage("It's on this deal as the " + Papers.words(same) + ".")
                .setPositiveButton("Open", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        withPapers(same, new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    DocViewActivity.open(DealActivity.this, Papers.copy(DealActivity.this, p), p.optString("name"));
                                } catch (Exception e) {
                                    Toast.makeText(DealActivity.this, "Couldn't open it: " + e.getMessage(), Toast.LENGTH_LONG).show();
                                }
                            }
                        });
                    }
                }).setNegativeButton("Close", null).setNeutralButton("Take it out", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                checked(new Runnable() {
                    @Override
                    public void run() {
                        if (!persist()) return;
                        try {
                            Papers.remove(DealActivity.this, db, d, same);
                            Toast.makeText(DealActivity.this, "Taken out. Packs already printed keep their copy.", Toast.LENGTH_SHORT).show();
                        } catch (Exception e) {
                            Toast.makeText(DealActivity.this, "It wasn't taken out: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                        docsShown = "";
                        recalc();
                    }
                });
            }
        }).show();
    }

    /** Runs then once every PDF these forms need is on this phone. */
    private void withPapers(List<String> items, final Runnable then) {
        withPapers(items, d, then);
    }

    private void withPapers(List<String> items, Db.Deal of, final Runnable then) {
        List<JSONObject> away = Papers.away(this, items, of);
        if (away.isEmpty()) {
            then.run();
            return;
        }
        Toast.makeText(this, "Getting the PDFs for this deal\u2026", Toast.LENGTH_SHORT).show();
        Sync.papers(away, new Sync.Told() {
            @Override
            public void told(String problem) {
                if (isFinishing()) return;
                if (problem.isEmpty()) then.run();
                else Toast.makeText(DealActivity.this, "Couldn't get the PDFs: " + problem, Toast.LENGTH_LONG).show();
            }
        });
    }

    interface Picked {
        void form(String key);
    }

    /** A list of forms by name to print one from. */
    static void pickForm(android.app.Activity a, final List<String> keys, final Picked then) {
        String[] names = new String[keys.size()];
        for (int i = 0; i < names.length; i++) names[i] = Docs.docName(keys.get(i));
        new AlertDialog.Builder(a).setTitle("Print a form").setItems(names, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                then.form(keys.get(which));
            }
        }).setNegativeButton("Cancel", null).show();
    }

    /** Saves the deal, then opens one of the website's pages about it. */
    private void openPage(final String page) {
        checked(new Runnable() {
            @Override
            public void run() {
                if (persist()) WebActivity.open(DealActivity.this, page, "deals", d.id);
            }
        });
    }

    /** Saves the deal, then makes the PDF from the saved records and opens it. */
    private void openDoc(final String key) {
        checked(new Runnable() {
            @Override
            public void run() {
                if (!persist()) return;
                final Db.Vehicle v = db.vehicle(vehicle.id);
                final List<String> items = new java.util.ArrayList<>();
                if (Docs.isPack(key)) {
                    Packs.Pack pack = Docs.pack(key, d, v, prefs);
                    Docs.Data x = new Docs.Data(d, v, db.customer(customer.id), prefs);
                    x.co = d.cobuyerId > 0 ? db.customer(d.cobuyerId) : null;
                    items.addAll(Docs.packItems(pack.items(), pack.mine(), x));
                } else {
                    items.add(key);
                }
                final Runnable print = new Runnable() {
                    @Override
                    public void run() {
                        withPapers(items, new Runnable() {
                            @Override
                            public void run() {
                                showDoc(key);
                            }
                        });
                    }
                };
                List<String> left = Papers.missing(items, d);
                if (left.isEmpty()) {
                    print.run();
                    return;
                }
                new AlertDialog.Builder(DealActivity.this).setTitle("Papers still to add").setMessage("This pack still needs your " + Papers.words(left) + ".")
                        .setPositiveButton("Print the rest", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                print.run();
                            }
                        }).setNegativeButton("Go back", null).show();
            }
        });
    }

    private void showDoc(String key) {
        try {
            Db.Vehicle v = db.vehicle(vehicle.id);
            Db.Customer c = db.customer(customer.id);
            File f = Docs.make(this, key, d, v, c, prefs);
            Packs.Pack pack = Docs.isPack(key) ? Docs.pack(key, d, v, prefs) : null;
            if (pack != null) keepInJacket(pack, v, c);
            DocViewActivity.open(this, f, (pack != null ? pack.name() : Docs.fileTitle(key)) + " \u00B7 Deal #" + d.dealNo);
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't make the document: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** A printed pack stays with its deal. Printing still works when that can't be saved. */
    private void keepInJacket(Packs.Pack pack, Db.Vehicle v, Db.Customer c) {
        try {
            Docs.Data x = new Docs.Data(d, v, c, prefs);
            x.co = d.cobuyerId > 0 ? db.customer(d.cobuyerId) : null;
            x.pays = db.payments(d.id);
            Toast.makeText(this, Jacket.add(db, d, prefs, pack.name(), Docs.packItems(pack.items(), pack.mine(), x)), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Not saved in the deal jacket: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void showJacket() {
        final List<Jacket.Entry> l = Jacket.of(d);
        if (l.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("Deal jacket").setMessage("Nothing here yet. Print a pack and it is saved here.").setPositiveButton("Close", null).show();
            return;
        }
        String[] names = new String[l.size()];
        for (int i = 0; i < names.length; i++) {
            Jacket.Entry e = l.get(i);
            names[i] = e.name + "\n" + android.text.format.DateFormat.format("MMM d, yyyy h:mm a", e.at) + (e.by.isEmpty() ? "" : "  \u00B7  " + e.by) + (e.edition == Jacket.EDITION ? "" : "  \u00B7  wording has changed since");
        }
        new AlertDialog.Builder(this).setTitle("Deal jacket").setItems(names, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                openJacket(l.get(which));
            }
        }).setNegativeButton("Close", null).show();
    }

    private void openJacket(final Jacket.Entry e) {
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(e.name).setMessage("Printed " + android.text.format.DateFormat.format("MMM d, yyyy h:mm a", e.at) + ", " + e.items.size() + " forms. It opens with the details it was printed with.")
                .setPositiveButton("Open", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Db.Deal then = new Db.Deal();
                        then.more = e.all.optJSONObject("deal");
                        withPapers(e.items, then, new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    DocViewActivity.open(DealActivity.this, Jacket.open(DealActivity.this, e, d.dealNo), e.name + " \u00B7 Deal #" + d.dealNo);
                                } catch (Exception x) {
                                    Toast.makeText(DealActivity.this, "Couldn't make the document: " + x.getMessage(), Toast.LENGTH_LONG).show();
                                }
                            }
                        });
                    }
                }).setNegativeButton("Close", null);
        if (Sync.manager()) b.setNeutralButton("Remove", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                new AlertDialog.Builder(DealActivity.this).setMessage("Remove \"" + e.name + "\" from this deal's jacket? This can't be undone. The deal itself stays.")
                        .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d2, int w2) {
                                try {
                                    Jacket.remove(DealActivity.this, db, d, e.id);
                                    Toast.makeText(DealActivity.this, "Removed from the deal jacket", Toast.LENGTH_SHORT).show();
                                } catch (Exception x) {
                                    Toast.makeText(DealActivity.this, "It wasn't removed: " + x.getMessage(), Toast.LENGTH_LONG).show();
                                }
                            }
                        }).setNegativeButton("Keep it", null).show();
            }
        });
        b.show();
    }

    private void showSchedule() {
        Finance.Input in = input();
        if (!in.financed || last == null || last.amountFinanced <= 0) {
            Toast.makeText(this, "No payments on a cash deal.", Toast.LENGTH_SHORT).show();
            return;
        }
        List<Finance.Row> rows = Finance.amortize(last.amountFinanced, in.apr, last.term, in.frequency, last.payment);
        StringBuilder s = new StringBuilder();
        String due = Fmt.empty(Ui.str(firstDue)) ? Compliance.firstDue(dealDate(), in.frequency) : Ui.str(firstDue);
        for (Finance.Row r : rows) {
            s.append(String.format(Locale.US, "%3d  %s  %s  bal %s%n", r.n, Fmt.nice(dueDate(due, in.frequency, r.n - 1)),
                    Fmt.money(r.payment), Fmt.money(r.balance)));
        }
        TextView t = new TextView(this);
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        t.setTextSize(12);
        t.setText(s.toString());
        int p = Ui.dp(this, 16);
        t.setPadding(p, p, p, p);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(t);
        new AlertDialog.Builder(this).setTitle(rows.size() + " payments").setView(sv).setPositiveButton("Close", null).show();
    }

    /** Same due-date rules as the In-House Finance app. */
    static String dueDate(String first, String freq, int i) {
        if ("weekly".equals(freq)) return Fmt.addDays(first, 7 * i);
        if ("biweekly".equals(freq)) return Fmt.addDays(first, 14 * i);
        java.util.Date f = Fmt.parseIso(first);
        if (f == null) return first;
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTime(f);
        int anchor = c.get(java.util.Calendar.DAY_OF_MONTH);
        int months = "semimonthly".equals(freq) ? i / 2 : i;
        java.util.Calendar t = java.util.Calendar.getInstance();
        t.clear();
        t.set(c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH), 1);
        t.add(java.util.Calendar.MONTH, months);
        t.set(java.util.Calendar.DAY_OF_MONTH, Math.min(anchor, t.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)));
        String base = Fmt.iso(t.getTime());
        if ("semimonthly".equals(freq) && i % 2 == 1) return Fmt.addDays(base, 15);
        return base;
    }

    private void save() {
        checked(new Runnable() {
            @Override
            public void run() {
                if (!persist()) return;
                Toast.makeText(DealActivity.this, "Deal #" + d.dealNo + " saved", Toast.LENGTH_SHORT).show();
                finish();
            }
        });
    }

    /** Asks about likely typing mistakes first, once each. Same questions as the website. */
    private void checked(final Runnable go) {
        final List<String> warnings = new java.util.ArrayList<>();
        // Without a buyer and car, or on a sold deal that isn't theirs to change, saving has its own message.
        if (customer != null && vehicle != null && !afterSaleOnly()) {
            Db.Deal p = new Db.Deal();
            p.type = Ui.picked(type, Ui.DEAL_TYPE, d.type);
            p.stage = Ui.picked(stage, Ui.STAGE, d.stage);
            p.date = dealDate();
            p.price = Ui.num(price);
            p.set("trade_vin", Ui.str(tradeVin));
            p.firstDue = Ui.str(firstDue);
            p.frequency = Ui.picked(freq, Finance.FREQ_KEYS, d.frequency);
            p.term = Finance.desk(input()).term;
            warnings.addAll(Compliance.dealWarnings(p, Fmt.today()));
            warnings.removeAll(accepted);
        }
        Ui.okWith(this, warnings, new Runnable() {
            @Override
            public void run() {
                accepted.addAll(warnings);
                go.run();
            }
        });
    }

    private boolean afterSaleOnly() {
        return d.id > 0 && !Sync.manager() && "sold".equals(originalStage);
    }

    /** Saves without leaving the screen. Returns false (with a message) when something is missing. */
    private boolean persist() {
        if (customer == null || vehicle == null) {
            Toast.makeText(this, "Choose the buyer and the car first.", Toast.LENGTH_LONG).show();
            return false;
        }
        if (afterSaleOnly()) return saveAfterSale();
        String newStage = Ui.picked(stage, Ui.STAGE, d.stage);
        if (!"cancelled".equals(newStage) && "sold".equals(vehicle.status) && vehicle.id != originalVehicle) {
            Toast.makeText(this, "That car is already sold. Pick another car.", Toast.LENGTH_LONG).show();
            return false;
        }
        Finance.Input in = input();
        Finance.Result r = Finance.desk(in);
        Db.Deal before = d.id > 0 ? db.deal(d.id) : null;
        d.customerId = customer.id;
        d.cobuyerId = cobuyer == null || cobuyer.id == customer.id ? 0 : cobuyer.id;
        d.vehicleId = vehicle.id;
        d.dealNo = Ui.str(dealNo);
        // Someone else may have taken the suggested number while this form was open.
        if (d.id == 0 && d.dealNo.equals(firstNo) && !db.deals("deal_no=?", new String[]{d.dealNo}).isEmpty()) d.dealNo = db.nextDealNo();
        dealNo.setText(d.dealNo);
        extra.save();
        titleWork.save();
        for (String k : fees.keySet()) if (d.num(k) != fees.get(k)) d.set(k, fees.get(k));
        d.date = dealDate();
        d.type = Ui.picked(type, Ui.DEAL_TYPE, d.type);
        d.stage = newStage;
        d.lender = Ui.str(lender);
        d.price = in.cashPrice;
        d.docFee = in.docFee;
        d.taxRate = in.taxRate;
        d.titleFees = in.titleFees;
        d.serviceContract = in.serviceContract;
        d.gap = in.gap;
        d.otherFees = in.otherFees;
        String trade = (Ui.str(tradeYear) + " " + Ui.str(tradeMake) + " " + Ui.str(tradeModel)).trim().replaceAll("\\s+", " ");
        if (!trade.isEmpty() && Ui.str(tradeDesc).equals(tradeShown())) tradeDesc.setText(trade);
        if (!Ui.str(tradeDesc).equals(tradeShown())) d.tradeDesc = Ui.str(tradeDesc);
        d.tradeAllowance = in.tradeAllowance;
        d.tradePayoff = in.tradePayoff;
        d.cashDown = in.cashDown;
        d.apr = in.apr;
        d.targetPayment = in.targetPayment;
        d.term = in.financed ? r.term : 0;
        d.frequency = Ui.picked(freq, Finance.FREQ_KEYS, d.frequency);
        d.firstDue = Ui.str(firstDue);
        d.amountFinanced = r.amountFinanced;
        d.payment = in.financed ? r.payment : 0;
        d.totalSalePrice = r.totalSalePrice;
        d.notes = Ui.str(notes);
        // Like on the website, the day to file the title by follows the deal until someone picks their own.
        boolean moved = before == null || !before.stage.equals(d.stage) || !before.type.equals(d.type) || !before.date.equals(d.date) || !before.get("tax_status").equals(d.get("tax_status"));
        String worked = before == null ? "" : Compliance.titleDue(before.date, before.type, before.get("tax_status")), had = d.get("title_due");
        if (moved && (had.isEmpty() || had.equals(worked))) {
            boolean sold = "sold".equals(d.stage) || "needs_financing".equals(d.stage) || "in_transit".equals(d.stage);
            d.set("title_due", sold ? Compliance.titleDue(d.date, d.type, d.get("tax_status")) : "");
            titleDue.setText(d.get("title_due"));
        }
        db.save(d);
        db.afterDeal(before, d);
        vehicle = db.vehicle(vehicle.id);
        customer = db.customer(customer.id);
        unsaved.extra = picks();
        unsaved.saved();
        originalStage = d.stage;
        originalVehicle = vehicle.id;
        setTitle("Deal #" + d.dealNo);
        invalidateOptionsMenu();
        return true;
    }

    /** A sold deal is the manager's to change at a connected dealership; staff can still follow the title and add notes. */
    private boolean saveAfterSale() {
        unsaved.extra = picks();
        boolean typed = unsaved.any();
        titleWork.save();
        d.notes = Ui.str(notes);
        db.save(d);
        unsaved.extraStart = unsaved.extra;
        unsaved.saved();
        if (typed) Toast.makeText(this, "This deal is sold, so only its notes and title details were saved. A manager can change the rest.", Toast.LENGTH_LONG).show();
        return true;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == Ui.REQ_EDIT_BUYER && customer != null) {
            Db.Customer fresh = db.customer(customer.id);
            if (fresh != null) customer = fresh;
            showPicks();
            return;
        }
        if (req == Ui.REQ_PACK) {
            docsShown = "";
            recalc();
            return;
        }
        if (res != RESULT_OK || data == null) return;
        if (req == Ui.REQ_PAPER) {
            if (data.getData() != null) addPaper(data.getData());
            return;
        }
        long id = data.getLongExtra("id", 0);
        if (req == Ui.REQ_PICK_CUSTOMER || req == Ui.REQ_NEW_BUYER) {
            customer = db.customer(id);
        } else if (req == Ui.REQ_PICK_COBUYER) {
            cobuyer = customer != null && id == customer.id ? null : db.customer(id);
            if (cobuyer == null) Toast.makeText(this, "The co-buyer has to be a different person.", Toast.LENGTH_LONG).show();
        } else if (req == Ui.REQ_PICK_VEHICLE) {
            vehicle = db.vehicle(id);
            if (vehicle != null && asking(vehicle) > 0) price.setText(Fmt.num(asking(vehicle)));
        }
        showPicks();
        recalc();
    }

    private String summaryText() {
        StringBuilder s = new StringBuilder();
        s.append(Fmt.empty(prefs.dealerName()) ? "" : prefs.dealerName() + " · ").append("Deal #").append(Ui.str(dealNo)).append('\n');
        if (vehicle != null) s.append(vehicle.name()).append(Fmt.empty(vehicle.vin) ? "" : " · VIN " + vehicle.vin).append('\n');
        s.append(quote); // never the dealer's gross
        return s.toString();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 1, 0, "Share payment quote");
        if (d.id > 0) menu.add(0, 2, 0, "Delete deal");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 1) {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, summaryText());
            startActivity(Intent.createChooser(send, "Share quote"));
            return true;
        }
        if (item.getItemId() == 2) {
            if (!Ui.managerOnly(this, "Only a manager can delete a deal.")) return true;
            new AlertDialog.Builder(this)
                    .setMessage("Delete deal #" + d.dealNo + "? The car goes back to available.")
                    .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface di, int w) {
                            Db.Deal before = db.deal(d.id);
                            db.deleteDeal(d.id);
                            db.afterDeal(before, null);
                            finish();
                        }
                    })
                    .setNegativeButton("Keep", null)
                    .show();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
