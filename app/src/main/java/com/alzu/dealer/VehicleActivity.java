package com.alzu.dealer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Add or edit a car. VIN scan or typing fills in the details. */
public class VehicleActivity extends Activity {

    private Db db;
    private Prefs prefs;
    private Db.Vehicle v;
    private EditText vin, year, make, model, trim, body, engine, color, miles, stock, acquired, cost, recon, price, notes;
    private Spinner status, title;
    private TextView vinNote, numbers;
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        db = Db.get(this);
        prefs = new Prefs(this);
        long id = getIntent().getLongExtra("id", 0);
        v = id > 0 ? db.vehicle(id) : null;
        boolean isNew = v == null;
        if (isNew) {
            v = new Db.Vehicle();
            v.acquired = Fmt.today();
        }
        setTitle(isNew ? "Add a car" : v.name());

        LinearLayout page = Ui.page(this);

        LinearLayout vinCard = Ui.card(this);
        vinCard.addView(Ui.text(this, "VIN", 16, true));
        vin = Ui.field(vinCard, "VIN (17 characters)", v.vin, Ui.CAPS);
        vinNote = Ui.muted(this, "");
        vinCard.addView(vinNote);
        LinearLayout vinButtons = Ui.row(this);
        vinButtons.addView(Ui.button(this, "Scan VIN", new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                Ui.scan(VehicleActivity.this, Ui.REQ_SCAN_VIN, "CODE_39,CODE_128,DATA_MATRIX,QR_CODE",
                        "Scan the VIN barcode on the door jamb or windshield");
            }
        }), Ui.weight(1));
        vinButtons.addView(Ui.button(this, "Decode VIN", new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                decode(true);
            }
        }), Ui.weight(1));
        vinCard.addView(vinButtons);
        page.addView(vinCard);

        LinearLayout car = Ui.card(this);
        car.addView(Ui.text(this, "Car", 16, true));
        LinearLayout r1 = Ui.row(this);
        year = Ui.field(r1, "Year", v.year > 0 ? String.valueOf(v.year) : "", Ui.NUMBER);
        make = Ui.field(r1, "Make", v.make, Ui.TEXT);
        car.addView(r1);
        LinearLayout r2 = Ui.row(this);
        model = Ui.field(r2, "Model", v.model, Ui.TEXT);
        trim = Ui.field(r2, "Trim", v.trim, Ui.TEXT);
        car.addView(r2);
        LinearLayout r3 = Ui.row(this);
        body = Ui.field(r3, "Body", v.body, Ui.TEXT);
        engine = Ui.field(r3, "Engine", v.engine, Ui.PLAIN);
        car.addView(r3);
        LinearLayout r4 = Ui.row(this);
        color = Ui.field(r4, "Color", v.color, Ui.TEXT);
        miles = Ui.field(r4, "Miles", v.miles > 0 ? String.valueOf(v.miles) : "", Ui.NUMBER);
        car.addView(r4);
        page.addView(car);

        LinearLayout stockCard = Ui.card(this);
        stockCard.addView(Ui.text(this, "Stock and money", 16, true));
        LinearLayout r5 = Ui.row(this);
        stock = Ui.field(r5, "Stock #", Fmt.empty(v.stock) ? db.nextStock() : v.stock, Ui.CAPS);
        acquired = Ui.dateField(r5, "Date in stock", v.acquired);
        stockCard.addView(r5);
        LinearLayout r6 = Ui.row(this);
        cost = Ui.field(r6, "Cost", Ui.money(v.cost), Ui.MONEY);
        recon = Ui.field(r6, "Recon / repairs", Ui.money(v.recon), Ui.MONEY);
        price = Ui.field(r6, "Asking price", Ui.money(v.price), Ui.MONEY);
        stockCard.addView(r6);
        numbers = Ui.muted(this, "");
        stockCard.addView(numbers);
        status = Ui.choice(stockCard, "Status", Ui.VEHICLE_STATUS_L, Ui.indexOf(Ui.VEHICLE_STATUS, v.status));
        title = Ui.choice(stockCard, "Title", Ui.TITLE_L, Ui.indexOf(Ui.TITLE, v.title));
        notes = Ui.field(stockCard, "Notes", v.notes, Ui.MULTI);
        page.addView(stockCard);

        LinearLayout actions = Ui.row(this);
        actions.addView(Ui.primary(this, "Save", new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                save();
            }
        }), Ui.weight(1));
        page.addView(actions);

        if (!isNew) {
            List<Db.Deal> deals = db.deals("vehicle_id=?", new String[]{String.valueOf(v.id)});
            if (!deals.isEmpty()) {
                page.addView(Ui.header(this, "Deals on this car"));
                for (final Db.Deal d : deals) {
                    Db.Customer c = db.customer(d.customerId);
                    TextView t = Ui.text(this, "#" + d.dealNo + "  " + (c == null ? "" : c.name()) + "  ·  "
                            + Ui.label(Ui.STAGE, Ui.STAGE_L, d.stage), 14, false);
                    t.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
                    t.setTextColor(Ui.BLUE);
                    t.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View x) {
                            startActivity(new Intent(VehicleActivity.this, DealActivity.class).putExtra("id", d.id));
                        }
                    });
                    page.addView(t);
                }
            }
        }

        setContentView(Ui.scroll(this, page));

        TextWatcher money = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(Editable s) {
                showNumbers();
            }
        };
        cost.addTextChangedListener(money);
        recon.addTextChangedListener(money);
        price.addTextChangedListener(money);
        vin.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(Editable s) {
                String clean = Vin.clean(s.toString());
                if (clean.length() == 17) {
                    String p = Vin.problem(clean);
                    vinNote.setText(p == null ? "VIN looks right. Tap Decode VIN to fill in the car." : p);
                } else {
                    vinNote.setText(clean.isEmpty() ? "" : clean.length() + " of 17 characters");
                }
            }
        });
        showNumbers();
    }

    private void showNumbers() {
        double c = Ui.num(cost), r = Ui.num(recon), p = Ui.num(price);
        StringBuilder b = new StringBuilder();
        b.append("All-in cost ").append(Fmt.money0(c + r));
        if (p > 0) b.append("  ·  gross at asking ").append(Fmt.money0(p - c - r));
        if (!Fmt.empty(v.acquired) || !Fmt.empty(Ui.str(acquired))) {
            String start = Fmt.empty(Ui.str(acquired)) ? v.acquired : Ui.str(acquired);
            b.append("  ·  ").append(Math.max(0, Fmt.daysBetween(start, Fmt.today()))).append(" days in stock");
        }
        numbers.setText(b.toString());
    }

    private void decode(final boolean fromButton) {
        final String clean = Vin.clean(Ui.str(vin));
        vin.setText(clean);
        String p = Vin.problem(clean);
        if (p != null) {
            vinNote.setText(p);
            if (fromButton) Toast.makeText(this, p, Toast.LENGTH_LONG).show();
            if (clean.length() != 17) return;
        }
        Db.Vehicle dup = db.vehicleByVin(clean, v.id);
        if (dup != null) vinNote.setText("This VIN is already in inventory as #" + dup.stock + " (" + dup.name() + ").");
        Vin.Decoded off = Vin.offline(clean);
        fill(off, false);
        if (!prefs.vinOnline()) {
            vinNote.setText("Filled the year" + (off.make.isEmpty() ? "" : " and make") + " from the VIN. Online decoding is off in Settings.");
            return;
        }
        vinNote.setText("Decoding with NHTSA…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final Vin.Decoded d = Vin.decodeOnline(clean);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) return;
                            fill(d, true);
                            vinNote.setText("Filled from NHTSA: " + d.year + " " + d.make + " " + d.model
                                    + (Fmt.empty(d.note) ? "" : "\nNHTSA note: " + d.note));
                        }
                    });
                } catch (final Exception e) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) return;
                            vinNote.setText("No connection to the VIN service, so only the year"
                                    + (Fmt.empty(Vin.makeFromWmi(clean)) ? "" : " and make") + " were filled. Try Decode VIN again later.");
                        }
                    });
                }
            }
        }).start();
    }

    private void fill(Vin.Decoded d, boolean online) {
        if (d.year > 0) year.setText(String.valueOf(d.year));
        set(make, d.make, online);
        set(model, d.model, online);
        set(trim, d.trim, online);
        set(body, d.body, online);
        set(engine, d.engine, online);
    }

    private static void set(EditText e, String value, boolean overwrite) {
        if (Fmt.empty(value)) return;
        if (overwrite || Fmt.empty(Ui.str(e))) e.setText(value);
    }

    private void save() {
        String clean = Vin.clean(Ui.str(vin));
        if (!clean.isEmpty() && Vin.problem(clean) != null) {
            final String cl = clean;
            new AlertDialog.Builder(this)
                    .setMessage(Vin.problem(clean) + "\n\nSave it anyway?")
                    .setPositiveButton("Save anyway", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            doSave(cl);
                        }
                    })
                    .setNegativeButton("Fix it", null)
                    .show();
            return;
        }
        doSave(clean);
    }

    private void doSave(String clean) {
        v.vin = clean;
        v.year = (int) Ui.num(year);
        v.make = Ui.str(make);
        v.model = Ui.str(model);
        v.trim = Ui.str(trim);
        v.body = Ui.str(body);
        v.engine = Ui.str(engine);
        v.color = Ui.str(color);
        v.miles = (int) Ui.num(miles);
        v.stock = Ui.str(stock);
        v.acquired = Fmt.empty(Ui.str(acquired)) ? Fmt.today() : Ui.str(acquired);
        v.cost = Ui.num(cost);
        v.recon = Ui.num(recon);
        v.price = Ui.num(price);
        String newStatus = Ui.VEHICLE_STATUS[status.getSelectedItemPosition()];
        if ("sold".equals(newStatus) && !"sold".equals(v.status) && Fmt.empty(v.soldDate)) v.soldDate = Fmt.today();
        if (!"sold".equals(newStatus)) v.soldDate = "";
        v.status = newStatus;
        v.title = Ui.TITLE[title.getSelectedItemPosition()];
        v.notes = Ui.str(notes);
        db.save(v);
        Toast.makeText(this, "Saved " + v.name(), Toast.LENGTH_SHORT).show();
        if (getIntent().getBooleanExtra("return_id", false)) setResult(RESULT_OK, new Intent().putExtra("id", v.id));
        finish();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == Ui.REQ_SCAN_VIN && res == RESULT_OK) {
            String raw = Ui.scanResult(data);
            if (raw == null) return;
            vin.setText(Vin.clean(raw));
            decode(false);
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (v.id > 0) {
            menu.add(0, 1, 0, "Start a deal");
            menu.add(0, 2, 0, "Delete car");
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 1) {
            startActivity(new Intent(this, DealActivity.class).putExtra("vehicle_id", v.id));
            return true;
        }
        if (item.getItemId() == 2) {
            final boolean hasDeals = !db.deals("vehicle_id=?", new String[]{String.valueOf(v.id)}).isEmpty();
            new AlertDialog.Builder(this)
                    .setMessage(hasDeals ? "This car has deals. Delete the car anyway? The deals stay but lose the car." : "Delete " + v.name() + "?")
                    .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            db.deleteVehicle(v.id);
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
