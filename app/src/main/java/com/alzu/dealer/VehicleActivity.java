package com.alzu.dealer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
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

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Add or edit a car. VIN scan or typing fills in the details. */
public class VehicleActivity extends Activity {

    private Db db;
    private Prefs prefs;
    private Db.Vehicle v;
    private EditText vin, year, make, model, trim, body, engine, color, miles, stock, acquired, cost, recon, price, notes;
    private Spinner status, title, warranty, brand;
    private EditText sellerName, sellerAddress, sellerPhone;
    private List<String> photos = new ArrayList<>();
    private LinearLayout photoStrip;
    private TextView photoCount;
    private TextView vinNote, numbers;
    private More more;
    private Unsaved unsaved;
    private String firstStock = "";
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.setup(this);
        db = Db.get(this);
        prefs = new Prefs(this);
        long id = getIntent().getLongExtra("id", 0);
        v = id > 0 ? db.vehicle(id) : null;
        boolean isNew = v == null;
        if (isNew) {
            v = new Db.Vehicle();
            v.acquired = Fmt.today();
            v.warranty = prefs.warranty();
        }
        photos = new ArrayList<>(Photos.list(v.photos));
        setTitle(isNew ? "Add a car" : v.name());

        LinearLayout page = Ui.page(this);

        // Photos
        LinearLayout photoCard = Ui.card(this);
        LinearLayout ph = Ui.row(this);
        ph.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), Ui.dp(this, 8));
        ph.addView(Ui.title(this, "Photos"), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        photoCount = Ui.muted(this, "");
        ph.addView(photoCount);
        photoCard.addView(ph);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        photoStrip = new LinearLayout(this);
        photoStrip.setOrientation(LinearLayout.HORIZONTAL);
        hs.addView(photoStrip);
        photoCard.addView(hs);
        page.addView(photoCard);
        renderPhotos();

        LinearLayout vinCard = Ui.card(this);
        vinCard.addView(Ui.cardHead(this, "VIN", null, null));
        vin = Ui.field(vinCard, "VIN (17 characters)", v.vin, Ui.CAPS);
        vinNote = Ui.muted(this, "");
        vinCard.addView(vinNote);
        LinearLayout vinButtons = Ui.row(this);
        vinButtons.addView(Ui.iconButton(this, "Scan VIN", R.drawable.ic_camera, new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                Ui.scan(VehicleActivity.this, Ui.REQ_SCAN_VIN, ScanActivity.MODE_VIN,
                        "Point at the VIN barcode or the printed VIN on the door, dash or title");
            }
        }), Ui.weight(1));
        vinButtons.addView(Ui.iconButton(this, "Decode VIN", R.drawable.ic_search, new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                decode(true);
            }
        }), Ui.weight(1));
        vinCard.addView(vinButtons);
        page.addView(vinCard);

        LinearLayout car = Ui.card(this);
        car.addView(Ui.cardHead(this, "Car", null, null));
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
        stockCard.addView(Ui.cardHead(this, "Stock and money", null, null));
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
        warranty = Ui.choice(stockCard, "Warranty on the Buyers Guide", Ui.WARRANTY_L, Math.max(0, Ui.indexOf(Ui.WARRANTY, v.warranty)));
        brand = Ui.choice(stockCard, "Title brand", Ui.BRAND_L, Math.max(0, Ui.indexOf(Ui.BRAND, v.brand)));
        notes = Ui.field(stockCard, "Notes", v.notes, Ui.MULTI);
        if (!isNew) stockCard.addView(Ui.button(this, "Window sticker and mirror tags", new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                WebActivity.open(VehicleActivity.this, "car", "vehicles", v.id);
            }
        }));
        page.addView(stockCard);
        firstStock = isNew ? Ui.str(stock) : "";

        more = new More(v);
        LinearLayout mb = More.fold(this, page, "More car details", "Special price, pack, location, key code and more", false);
        LinearLayout m1 = Ui.row(this);
        more.field(m1, "special_price", "Special price", More.AMOUNT);
        more.field(m1, "min_down", "Minimum down", More.AMOUNT);
        mb.addView(m1);
        LinearLayout m2 = Ui.row(this);
        EditText pack = more.field(m2, "pack", "Lot pack", More.AMOUNT);
        EditText writeDown = more.field(m2, "write_down", "Write-down", More.AMOUNT);
        more.field(m2, "msrp", "MSRP", More.AMOUNT);
        mb.addView(m2);
        LinearLayout m3 = Ui.row(this);
        more.field(m3, "int_color", "Interior color", Ui.TEXT);
        more.choice(m3, "condition", "Condition", Ui.CONDITION, Ui.CONDITION_L);
        mb.addView(m3);
        LinearLayout m4 = Ui.row(this);
        more.field(m4, "location", "Location on the lot", Ui.TEXT);
        more.field(m4, "key_code", "Key code", Ui.PLAIN);
        mb.addView(m4);
        LinearLayout m5 = Ui.row(this);
        more.choice(m5, "inspection", "State inspection", Ui.INSPECTION, Ui.INSPECTION_L);
        more.choice(m5, "sale_type", "Sell as", Ui.SALE_TYPE, Ui.SALE_TYPE_L);
        mb.addView(m5);
        more.field(mb, "public_description", "Description for your public website", Ui.MULTI);
        if (!isNew && !Sync.manager()) {
            for (EditText e : new EditText[]{cost, recon, pack, writeDown}) e.setEnabled(false);
            stockCard.addView(Ui.muted(this, "Only a manager can change what a car cost."));
        }

        LinearLayout boughtCard = Ui.card(this);
        boughtCard.addView(Ui.cardHead(this, "Bought from", null, null));
        boughtCard.addView(Ui.muted(this, "Who sold the car to you. It goes on the dealer purchase order and your records."));
        sellerName = Ui.field(boughtCard, "Seller name", v.sellerName, Ui.TEXT);
        sellerAddress = Ui.field(boughtCard, "Seller address", v.sellerAddress, Ui.TEXT);
        sellerPhone = Ui.field(boughtCard, "Seller phone", v.sellerPhone, Ui.PHONE);
        LinearLayout b1 = Ui.row(this);
        more.choice(b1, "source", "Where it came from", Ui.SOURCE, Ui.SOURCE_L);
        more.field(b1, "pay_method", "Paid by (check #, wire)", Ui.PLAIN);
        boughtCard.addView(b1);
        page.addView(boughtCard);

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
                    t.setTextColor(Ui.accent(this));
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
        unsaved = new Unsaved(this);
    }

    @Override
    public void onBackPressed() {
        // Photos on a car that was never saved would be lost with it.
        unsaved.extra = v.id > 0 ? "" : Photos.join(photos);
        unsaved.ask(new Runnable() {
            @Override
            public void run() {
                finish();
            }
        });
    }

    private void showNumbers() {
        double c = Ui.num(cost), r = Ui.num(recon), p = Ui.num(price);
        StringBuilder b = new StringBuilder();
        b.append("All-in cost ").append(Fmt.money0(c + r));
        if (p > 0) b.append("  ·  gross at asking ").append(Fmt.money0(p - c - r));
        if (!Fmt.empty(v.acquired) || !Fmt.empty(Ui.str(acquired))) {
            String start = Fmt.empty(Ui.str(acquired)) ? v.acquired : Ui.str(acquired);
            b.append("  ·  ").append(Fmt.days(Math.max(0, Fmt.daysBetween(start, Fmt.today())))).append(" in stock");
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
        // Someone else may have taken the suggested number while this form was open.
        if (v.id == 0 && v.stock.equals(firstStock) && !db.vehicles("stock=?", new String[]{v.stock}, null).isEmpty()) v.stock = db.nextStock();
        v.acquired = Fmt.empty(Ui.str(acquired)) ? Fmt.today() : Ui.str(acquired);
        v.cost = Ui.num(cost);
        v.recon = Ui.num(recon);
        v.price = Ui.num(price);
        String newStatus = Ui.picked(status, Ui.VEHICLE_STATUS, v.status);
        if ("sold".equals(newStatus) && !"sold".equals(v.status) && Fmt.empty(v.soldDate)) v.soldDate = Fmt.today();
        if (!"sold".equals(newStatus)) v.soldDate = "";
        v.status = newStatus;
        v.title = Ui.picked(title, Ui.TITLE, v.title);
        v.notes = Ui.str(notes);
        v.warranty = Ui.picked(warranty, Ui.WARRANTY, v.warranty);
        v.brand = Ui.picked(brand, Ui.BRAND, v.brand);
        v.sellerName = Ui.str(sellerName);
        v.sellerAddress = Ui.str(sellerAddress);
        v.sellerPhone = Ui.str(sellerPhone);
        v.photos = Photos.join(photos);
        more.save();
        db.save(v);
        Toast.makeText(this, "Saved " + v.name(), Toast.LENGTH_SHORT).show();
        if (getIntent().getBooleanExtra("return_id", false)) setResult(RESULT_OK, new Intent().putExtra("id", v.id));
        finish();
    }

    // ---------- Photos ----------

    private void renderPhotos() {
        photoStrip.removeAllViews();
        photoCount.setText(photos.isEmpty() ? "None yet" : photos.size() + (photos.size() == 1 ? " photo" : " photos"));
        for (int i = 0; i < photos.size(); i++) {
            final String name = photos.get(i);
            final int index = i;
            FrameLayout f = new FrameLayout(this);
            if (!Photos.here(this, name)) Sync.photo(name, new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing()) renderPhotos();
                }
            });
            f.addView(Ui.photo(this, name, 120, 90));
            if (i == 0 && photos.size() > 1) {
                TextView m = Ui.badge(this, "Main", Ui.BLUE);
                m.setBackground(Ui.round(this, 0xCC14213D, 10));
                m.setTextColor(0xFFFFFFFF);
                FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
                mp.setMargins(Ui.dp(this, 6), Ui.dp(this, 6), 0, 0);
                f.addView(m, mp);
            }
            f.setContentDescription("Photo " + (i + 1));
            f.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View x) {
                    photoMenu(index, name);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 10);
            photoStrip.addView(f, lp);
        }
        LinearLayout add = new LinearLayout(this);
        add.setOrientation(LinearLayout.VERTICAL);
        add.setGravity(Gravity.CENTER);
        add.setBackground(Ui.pressable(this, Ui.outlined(this, Ui.fieldBg(this), Ui.line(this), 12), 12));
        add.addView(Ui.icon(this, R.drawable.ic_camera, Ui.accent(this), 26));
        TextView t = Ui.text(this, "Add photo", 13, true);
        t.setTextColor(Ui.accent(this));
        t.setPadding(0, Ui.dp(this, 4), 0, 0);
        t.setGravity(Gravity.CENTER);
        add.addView(t);
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                addPhoto();
            }
        });
        photoStrip.addView(add, new LinearLayout.LayoutParams(Ui.dp(this, 120), Ui.dp(this, 90)));
    }

    private void addPhoto() {
        new AlertDialog.Builder(this)
                .setTitle("Add a photo")
                .setItems(new String[]{"Take a photo", "Pick from gallery", "Google Drive, Dropbox or other drives"}, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            if (checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                                requestPermissions(new String[]{android.Manifest.permission.CAMERA}, Ui.REQ_CAMERA_PERMISSION);
                            } else {
                                takePhoto();
                            }
                        } else if (which == 2) {
                            // The system file picker lists Google Drive, Dropbox, OneDrive and any other
                            // cloud drive app installed on the phone in its side menu.
                            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                            i.setType("image/*");
                            i.addCategory(Intent.CATEGORY_OPENABLE);
                            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                            try {
                                startActivityForResult(i, Ui.REQ_PHOTO_PICK);
                            } catch (Exception e) {
                                Toast.makeText(VehicleActivity.this, "No file picker found", Toast.LENGTH_LONG).show();
                            }
                        } else {
                            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                            i.setType("image/*");
                            i.addCategory(Intent.CATEGORY_OPENABLE);
                            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                            try {
                                startActivityForResult(Intent.createChooser(i, "Pick photos"), Ui.REQ_PHOTO_PICK);
                            } catch (Exception e) {
                                Toast.makeText(VehicleActivity.this, "No gallery app found", Toast.LENGTH_LONG).show();
                            }
                        }
                    }
                })
                .show();
    }

    private File cameraFile() {
        File dir = new File(getCacheDir(), "camera");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "shot.jpg");
    }

    private void takePhoto() {
        File f = cameraFile();
        if (f.exists()) f.delete();
        try {
            Uri uri = androidx.core.content.FileProvider.getUriForFile(this, "com.alzu.dealer.files", f);
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(MediaStore.EXTRA_OUTPUT, uri);
            i.setClipData(ClipData.newRawUri("photo", uri));
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(i, Ui.REQ_PHOTO_CAMERA);
        } catch (Exception e) {
            Toast.makeText(this, "No camera app found", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == Ui.REQ_CAMERA_PERMISSION) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) takePhoto();
            else Toast.makeText(this, "Camera permission is needed to take photos", Toast.LENGTH_LONG).show();
        }
    }

    private void photoMenu(final int index, final String name) {
        String[] items = index == 0 ? new String[]{"Delete photo"} : new String[]{"Make main photo", "Delete photo"};
        new AlertDialog.Builder(this)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        boolean delete = index == 0 || which == 1;
                        if (delete) {
                            photos.remove(index);
                            Photos.delete(VehicleActivity.this, name);
                        } else {
                            photos.remove(index);
                            photos.add(0, name);
                        }
                        photosChanged();
                    }
                })
                .show();
    }

    private void photosChanged() {
        if (v.id > 0) {
            v.photos = Photos.join(photos);
            db.setPhotos(v.id, v.photos);
        }
        renderPhotos();
    }

    private void importPhotos(final List<Uri> uris, final File file) {
        Toast.makeText(this, "Adding photos…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<String> added = new ArrayList<>();
                int failed = 0;
                if (file != null) {
                    try {
                        added.add(Photos.importFile(VehicleActivity.this, file));
                    } catch (Exception e) {
                        failed++;
                    }
                }
                for (Uri u : uris) {
                    try {
                        added.add(Photos.importUri(VehicleActivity.this, u));
                    } catch (Exception e) {
                        failed++;
                    }
                }
                final int bad = failed;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) return;
                        photos.addAll(added);
                        if (Sync.linked() && photos.size() > 20) {
                            // The website keeps up to 20 photos of a car.
                            while (photos.size() > 20) Photos.delete(VehicleActivity.this, photos.remove(photos.size() - 1));
                            Toast.makeText(VehicleActivity.this, "A car can have 20 photos, so the extra ones were left out.", Toast.LENGTH_LONG).show();
                        }
                        photosChanged();
                        if (bad > 0) Toast.makeText(VehicleActivity.this, bad + " photo(s) couldn't be read", Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == Ui.REQ_PHOTO_CAMERA && res == RESULT_OK) {
            File f = cameraFile();
            if (f.exists() && f.length() > 0) importPhotos(new ArrayList<Uri>(), f);
            return;
        }
        if (req == Ui.REQ_PHOTO_PICK && res == RESULT_OK && data != null) {
            List<Uri> uris = new ArrayList<>();
            if (data.getClipData() != null) {
                ClipData cd = data.getClipData();
                for (int i = 0; i < cd.getItemCount() && i < 20; i++) uris.add(cd.getItemAt(i).getUri());
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            if (!uris.isEmpty()) importPhotos(uris, null);
            return;
        }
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
            menu.add(0, 3, 0, "Print Buyers Guide (window form)");
            menu.add(0, 4, 0, "Print dealer purchase order");
            if (v.branded()) menu.add(0, 5, 0, "Print title brand window notice");
            menu.add(0, 6, 0, "Print another form");
            menu.add(0, 2, 0, "Delete car");
        }
        return true;
    }

    private void print(String key) {
        try {
            File f = Docs.forCar(this, key, db.vehicle(v.id), prefs);
            DocViewActivity.open(this, f, Docs.docName(key));
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't make the form: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 1) {
            startActivity(new Intent(this, DealActivity.class).putExtra("vehicle_id", v.id));
            return true;
        }
        if (item.getItemId() == 3) {
            try {
                File f = Docs.buyersGuide(this, db.vehicle(v.id), prefs);
                DocViewActivity.open(this, f, "Buyers Guide");
            } catch (Exception e) {
                Toast.makeText(this, "Couldn't make the Buyers Guide: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
            return true;
        }
        if (item.getItemId() == 4 || item.getItemId() == 5) {
            print(item.getItemId() == 4 ? Docs.PURCHASE_ORDER : Docs.BRAND_SIGN);
            return true;
        }
        if (item.getItemId() == 6) {
            // The same forms the website prints from a car.
            java.util.List<String> keys = new java.util.ArrayList<>(java.util.Arrays.asList(Docs.BUYERS_GUIDE_ES, "tx_certcopy", "tx_sof"));
            if (v.branded()) keys.addAll(java.util.Arrays.asList(Docs.TX_REBUILT, "tx_salvage_title"));
            DealActivity.pickForm(this, keys, new DealActivity.Picked() {
                @Override
                public void form(String key) {
                    print(key);
                }
            });
            return true;
        }
        if (item.getItemId() == 2) {
            if (!Ui.managerOnly(this, "Only a manager can delete a car.")) return true;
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
