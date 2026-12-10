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
    private CheckBox vinOnline;
    private String pendingCsv;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        db = Db.get(this);
        prefs = new Prefs(this);
        setTitle("Settings and backup");
        LinearLayout page = Ui.page(this);

        LinearLayout s = Ui.card(this);
        s.addView(Ui.text(this, "Dealership", 16, true));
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

        LinearLayout bk = Ui.card(this);
        bk.addView(Ui.text(this, "Backup", 16, true));
        bk.addView(Ui.muted(this, "Your cars, customers and deals live only on this phone. Save a backup file to your Drive, a computer or a USB stick, and restore it on a new phone."));
        bk.addView(Ui.button(this, "Save backup file", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/json");
                i.putExtra(Intent.EXTRA_TITLE, "dealer-desk-backup-" + Fmt.today() + ".json");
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
        ex.addView(Ui.text(this, "Spreadsheets", 16, true));
        ex.addView(Ui.muted(this, "Save a CSV file that opens in Excel or Google Sheets."));
        LinearLayout er = Ui.row(this);
        er.addView(csvButton("Inventory", "inventory"), Ui.weight(1));
        er.addView(csvButton("Customers", "customers"), Ui.weight(1));
        er.addView(csvButton("Deals", "deals"), Ui.weight(1));
        ex.addView(er);
        page.addView(ex);

        LinearLayout tryIt = Ui.card(this);
        tryIt.addView(Ui.text(this, "Try it out", 16, true));
        tryIt.addView(Ui.button(this, "Load a sample lot (only when the app is empty)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!db.allVehicles().isEmpty() || !db.allCustomers().isEmpty()) {
                    Toast.makeText(SettingsActivity.this, "The app already has data, so no sample was added.", Toast.LENGTH_LONG).show();
                    return;
                }
                Sample.load(db, prefs);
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

        page.addView(Ui.muted(this, "Dealer Desk 1.0 · Barcode reading by ZXing (Apache 2.0) · VIN data from NHTSA vPIC"));
        setContentView(Ui.scroll(this, page));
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
                write(uri, Backup.toJson(db));
                prefs.setLastBackup(new SimpleDateFormat("MMM d, yyyy h:mm a", Locale.US).format(new Date()));
                Toast.makeText(this, "Backup saved", Toast.LENGTH_SHORT).show();
            } else if (req == Ui.REQ_RESTORE) {
                String msg = Backup.restore(db, read(uri));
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
