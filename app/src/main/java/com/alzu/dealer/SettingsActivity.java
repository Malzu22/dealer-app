package com.alzu.dealer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Dealer settings, backup and restore, spreadsheet export. */
public class SettingsActivity extends Activity {

    private Db db;
    private Prefs prefs;
    private EditText name, tax, doc, title, apr, days;
    private EditText street, city, state, zip, phone, email, license, complaints, lateFee, lateDays;
    private CheckBox vinOnline, serviceContracts;
    private android.widget.Spinner warranty;
    private String pendingCsv;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.setup(this);
        db = Db.get(this);
        prefs = new Prefs(this);
        setTitle("Settings and backup");
        LinearLayout page = Ui.page(this);

        LinearLayout s = Ui.card(this);
        s.addView(Ui.cardHead(this, "Dealership", null, null));
        name = Ui.field(s, "Dealership name", prefs.dealerName(), Ui.TEXT);
        LinearLayout r1 = Ui.row(this);
        tax = Ui.field(r1, "Sales tax %", Fmt.num(prefs.taxRate()), Ui.MONEY);
        doc = Ui.field(r1, "Doc fee", Fmt.num(prefs.docFee()), Ui.MONEY);
        s.addView(r1);
        LinearLayout r2 = Ui.row(this);
        title = Ui.field(r2, "Title and license", Fmt.num(prefs.titleFees()), Ui.MONEY);
        apr = Ui.field(r2, "Usual APR %", Fmt.num(prefs.defaultApr()), Ui.MONEY);
        s.addView(r2);
        days = Ui.field(s, "A car needs attention after this many days in stock", String.valueOf(prefs.attentionDays()), Ui.NUMBER);
        vinOnline = new CheckBox(this);
        vinOnline.setText("Decode VINs online with NHTSA's free service (sends only the VIN)");
        vinOnline.setChecked(prefs.vinOnline());
        vinOnline.setTextColor(Ui.ink(this));
        s.addView(vinOnline);
        s.addView(Ui.primary(this, "Save settings", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.save(Ui.str(name).isEmpty() ? "My dealership" : Ui.str(name), Ui.num(tax), Ui.num(doc), Ui.num(title),
                        Ui.num(apr), Math.max(1, (int) Ui.num(days)), vinOnline.isChecked());
                Toast.makeText(SettingsActivity.this, "Settings saved. New deals use them.", Toast.LENGTH_SHORT).show();
            }
        }));
        page.addView(s);

        LinearLayout dd = Ui.card(this);
        dd.addView(Ui.cardHead(this, "Dealership details for documents", null, null));
        dd.addView(Ui.muted(this, "These print on the Buyers Guide, bill of sale, odometer statement and contracts."));
        street = Ui.field(dd, "Street address", prefs.street(), Ui.TEXT);
        LinearLayout a1 = Ui.row(this);
        city = Ui.field(a1, "City", prefs.city(), Ui.TEXT);
        state = Ui.field(a1, "State", prefs.state(), Ui.CAPS);
        zip = Ui.field(a1, "ZIP", prefs.zip(), Ui.NUMBER);
        dd.addView(a1);
        LinearLayout a2 = Ui.row(this);
        phone = Ui.field(a2, "Phone", prefs.phone(), Ui.PHONE);
        email = Ui.field(a2, "Email", prefs.email(), Ui.EMAIL);
        dd.addView(a2);
        license = Ui.field(dd, "Dealer license (GDN)", prefs.license(), Ui.CAPS);
        complaints = Ui.field(dd, "For complaints after sale, contact (name, phone)", prefs.complaints(), Ui.TEXT);
        LinearLayout a3 = Ui.row(this);
        lateFee = Ui.field(a3, "BHPH late charge $", prefs.lateFee() > 0 ? Fmt.num(prefs.lateFee()) : "", Ui.MONEY);
        lateDays = Ui.field(a3, "Late after days", prefs.lateDays() > 0 ? String.valueOf(prefs.lateDays()) : "", Ui.NUMBER);
        dd.addView(a3);
        warranty = Ui.choice(dd, "Default warranty for new cars", Ui.WARRANTY_L, Math.max(0, Ui.indexOf(Ui.WARRANTY, prefs.warranty())));
        serviceContracts = new CheckBox(this);
        serviceContracts.setText("We offer service contracts (ticks the box on the Buyers Guide)");
        serviceContracts.setTextColor(Ui.ink(this));
        serviceContracts.setChecked(prefs.serviceContracts());
        dd.addView(serviceContracts);
        dd.addView(Ui.callout(this, "The late charge prints on in-house contracts. Leave it blank to fill it in by hand. Have your attorney check the amounts Texas allows.", Ui.ORANGE));
        dd.addView(Ui.primary(this, "Save details", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.saveDealer(Ui.str(street), Ui.str(city), Ui.str(state), Ui.str(zip), Ui.str(phone), Ui.str(email),
                        Ui.str(license), Ui.str(complaints), Ui.num(lateFee), (int) Ui.num(lateDays),
                        Ui.WARRANTY[warranty.getSelectedItemPosition()], serviceContracts.isChecked());
                Toast.makeText(SettingsActivity.this, "Dealership details saved", Toast.LENGTH_SHORT).show();
            }
        }));
        page.addView(dd);

        LinearLayout bk = Ui.card(this);
        bk.addView(Ui.cardHead(this, "Backup", null, null));
        bk.addView(Ui.muted(this, "Your cars, customers, deals and photos live only on this phone. Save a backup file to your Drive, a computer or a USB stick, and restore it on a new phone."));
        bk.addView(Ui.button(this, "Save backup file", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/zip");
                i.putExtra(Intent.EXTRA_TITLE, "dealer-desk-backup-" + Fmt.today() + ".zip");
                startActivityForResult(i, Ui.REQ_BACKUP);
            }
        }));
        bk.addView(Ui.button(this, "Restore from backup file", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(SettingsActivity.this)
                        .setMessage("Restoring replaces everything on this phone with the backup. Go ahead?")
                        .setPositiveButton("Pick backup file", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                                i.addCategory(Intent.CATEGORY_OPENABLE);
                                i.setType("*/*");
                                startActivityForResult(i, Ui.REQ_RESTORE);
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
        }));
        page.addView(bk);

        LinearLayout ex = Ui.card(this);
        ex.addView(Ui.cardHead(this, "Spreadsheets", null, null));
        ex.addView(Ui.muted(this, "Save a CSV file that opens in Excel or Google Sheets."));
        LinearLayout er = Ui.row(this);
        er.addView(csvButton("Inventory", "inventory"), Ui.weight(1));
        er.addView(csvButton("Customers", "customers"), Ui.weight(1));
        er.addView(csvButton("Deals", "deals"), Ui.weight(1));
        ex.addView(er);
        page.addView(ex);

        LinearLayout tryIt = Ui.card(this);
        tryIt.addView(Ui.cardHead(this, "Try it out", null, null));
        tryIt.addView(Ui.button(this, "Load a sample lot (only when the app is empty)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!db.allVehicles().isEmpty() || !db.allCustomers().isEmpty()) {
                    Toast.makeText(SettingsActivity.this, "The app already has data, so no sample was added.", Toast.LENGTH_LONG).show();
                    return;
                }
                Sample.load(SettingsActivity.this, db, prefs);
                Toast.makeText(SettingsActivity.this, "Sample lot added. Erase everything when you're done trying it.", Toast.LENGTH_LONG).show();
            }
        }));
        tryIt.addView(Ui.button(this, "Erase everything on this phone", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(SettingsActivity.this)
                        .setMessage("Erase every car, customer and deal on this phone? This can't be undone without a backup file.")
                        .setPositiveButton("Erase", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                db.wipe();
                                Toast.makeText(SettingsActivity.this, "Everything erased.", Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton("Keep", null)
                        .show();
            }
        }));
        page.addView(tryIt);

        page.addView(Ui.muted(this, "Dealer Desk 3.1 · Scanning by Google ML Kit, on the phone · VIN data from NHTSA vPIC"));
        setContentView(Ui.withTabs(this, Ui.scroll(this, page), Ui.TAB_SETTINGS));
    }

    private View csvButton(String label, final String which) {
        return Ui.button(this, label, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pendingCsv = which;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("text/csv");
                i.putExtra(Intent.EXTRA_TITLE, which + "-" + Fmt.today() + ".csv");
                startActivityForResult(i, Ui.REQ_CSV);
            }
        });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (req == Ui.REQ_BACKUP) {
                OutputStream out = getContentResolver().openOutputStream(uri, "wt");
                if (out == null) throw new Exception("couldn't open the file");
                try {
                    Backup.writeZip(this, db, out);
                } finally {
                    out.close();
                }
                prefs.setLastBackup(new SimpleDateFormat("MMM d, yyyy h:mm a", Locale.US).format(new Date()));
                Toast.makeText(this, "Backup saved", Toast.LENGTH_SHORT).show();
            } else if (req == Ui.REQ_RESTORE) {
                String msg = Backup.restoreAny(this, db, readBytes(uri));
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            } else if (req == Ui.REQ_CSV) {
                String csv = "customers".equals(pendingCsv) ? Backup.csvCustomers(db)
                        : "deals".equals(pendingCsv) ? Backup.csvDeals(db) : Backup.csvVehicles(db, prefs.attentionDays());
                write(uri, csv);
                Toast.makeText(this, "Spreadsheet saved", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            new AlertDialog.Builder(this).setMessage("That didn't work: " + e.getMessage()).setPositiveButton("OK", null).show();
        }
    }

    private void write(Uri uri, String text) throws Exception {
        OutputStream out = getContentResolver().openOutputStream(uri, "wt");
        if (out == null) throw new Exception("couldn't open the file");
        try {
            out.write(text.getBytes("UTF-8"));
        } finally {
            out.close();
        }
    }

    private byte[] readBytes(Uri uri) throws Exception {
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("couldn't open the file");
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        try {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                if (bo.size() > 300L * 1024 * 1024) throw new Exception("The file is too large to be a backup.");
            }
        } finally {
            in.close();
        }
        return bo.toByteArray();
    }

    private String read(Uri uri) throws Exception {
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("couldn't open the file");
        StringBuilder sb = new StringBuilder();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        try {
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
        } finally {
            r.close();
        }
        return sb.toString();
    }
}
