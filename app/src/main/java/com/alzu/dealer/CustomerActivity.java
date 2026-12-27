package com.alzu.dealer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Customer file: driver license scan, contact buttons, follow-ups and a contact log. */
public class CustomerActivity extends Activity {

    private Db db;
    private Db.Customer c;
    private EditText first, middle, last, phone, email, street, city, state, zip, dob, dlNumber, dlState, dlExpiry, source, followUp, followUpNote, notes;
    private Spinner status;
    private TextView dlNote;
    private LinearLayout logBox;
    private More more;
    private Unsaved unsaved;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.setup(this);
        db = Db.get(this);
        long id = getIntent().getLongExtra("id", 0);
        c = id > 0 ? db.customer(id) : null;
        final boolean isNew = c == null;
        if (isNew) c = new Db.Customer();
        setTitle(isNew ? "Add a customer" : c.name());

        LinearLayout page = Ui.page(this);

        LinearLayout scan = Ui.card(this);
        scan.addView(Ui.cardHead(this, "Driver license", null, null));
        scan.addView(Ui.muted(this, "Scan the barcode on the back of the license to fill in the name, address, birth date and license details. It's read on this phone, with nothing sent to a scanning service."));
        scan.addView(Ui.button(this, "Scan driver license", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Ui.scan(CustomerActivity.this, Ui.REQ_SCAN_LICENSE, ScanActivity.MODE_LICENSE, "Scan the wide barcode on the back of the license");
            }
        }));
        dlNote = Ui.muted(this, "");
        scan.addView(dlNote);
        page.addView(scan);

        if (!isNew) {
            LinearLayout contact = Ui.row(this);
            contact.addView(Ui.button(this, "Call", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (Fmt.empty(c.phone)) return;
                    startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + c.phone)));
                }
            }), Ui.weight(1));
            contact.addView(Ui.button(this, "Text", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (Fmt.empty(c.phone)) return;
                    startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + c.phone)));
                }
            }), Ui.weight(1));
            contact.addView(Ui.button(this, "Email", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (Fmt.empty(c.email)) return;
                    startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + c.email)));
                }
            }), Ui.weight(1));
            page.addView(contact);
        }

        LinearLayout who = Ui.card(this);
        who.addView(Ui.cardHead(this, "Customer", null, null));
        LinearLayout n1 = Ui.row(this);
        first = Ui.field(n1, "First name", c.first, Ui.TEXT);
        middle = Ui.field(n1, "Middle", c.middle, Ui.TEXT);
        who.addView(n1);
        last = Ui.field(who, "Last name", c.last, Ui.TEXT);
        LinearLayout p1 = Ui.row(this);
        phone = Ui.field(p1, "Phone", c.phone, Ui.PHONE);
        email = Ui.field(p1, "Email", c.email, Ui.EMAIL);
        who.addView(p1);
        street = Ui.field(who, "Street address", c.street, Ui.TEXT);
        LinearLayout a1 = Ui.row(this);
        city = Ui.field(a1, "City", c.city, Ui.TEXT);
        state = Ui.field(a1, "State", c.state, Ui.CAPS);
        zip = Ui.field(a1, "ZIP", c.zip, Ui.NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
        zip.setInputType(Ui.PLAIN);
        who.addView(a1);
        page.addView(who);

        more = new More(c);
        LinearLayout mb = More.fold(this, page, "More customer details", "Business name, county, other phones, ID type", c.business());
        LinearLayout m1 = Ui.row(this);
        Spinner ctype = more.choice(m1, "ctype", "Customer type", Ui.CUST_TYPE, Ui.CUST_TYPE_L);
        more.field(m1, "company", "Business name", Ui.TEXT);
        mb.addView(m1);
        LinearLayout m2 = Ui.row(this);
        more.field(m2, "home_phone", "Home phone", Ui.PHONE);
        more.field(m2, "work_phone", "Work phone", Ui.PHONE);
        mb.addView(m2);
        LinearLayout m3 = Ui.row(this);
        more.field(m3, "county", "County", Ui.TEXT);
        more.choice(m3, "id_type", "ID type", Ui.ID_TYPE, Ui.ID_TYPE_L);
        mb.addView(m3);
        LinearLayout m4 = Ui.row(this);
        more.date(m4, "dl_issued", "ID issued");
        more.choice(m4, "lead_type", "Lead type", Ui.LEAD_TYPE, Ui.LEAD_TYPE_L);
        mb.addView(m4);
        more.field(mb, "sales_rep", "Sales rep", Ui.TEXT);
        final LinearLayout biz = Ui.row(this);
        more.field(biz, "ein", "Company EIN", Ui.PLAIN);
        more.field(biz, "gdn", "Dealer license, if a dealer", Ui.CAPS);
        mb.addView(biz);
        ctype.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                biz.setVisibility("business".equals(Ui.CUST_TYPE[position]) ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        biz.setVisibility(c.business() ? View.VISIBLE : View.GONE);
        creditApplication(page);

        LinearLayout lic = Ui.card(this);
        lic.addView(Ui.cardHead(this, "License details", null, null));
        LinearLayout l1 = Ui.row(this);
        dob = Ui.dateField(l1, "Date of birth", c.dob);
        dlNumber = Ui.field(l1, "License #", c.dlNumber, Ui.CAPS);
        lic.addView(l1);
        LinearLayout l2 = Ui.row(this);
        dlState = Ui.field(l2, "License state", c.dlState, Ui.CAPS);
        dlExpiry = Ui.dateField(l2, "License expires", c.dlExpiry);
        lic.addView(l2);
        if (!Fmt.empty(c.dlExpiry) && c.dlExpiry.compareTo(Fmt.today()) < 0) {
            TextView warn = Ui.text(this, "This license expired on " + Fmt.nice(c.dlExpiry) + ".", 14, true);
            warn.setTextColor(Ui.RED);
            lic.addView(warn);
        }
        page.addView(lic);

        LinearLayout fu = Ui.card(this);
        fu.addView(Ui.cardHead(this, "Follow-up", null, null));
        LinearLayout f1 = Ui.row(this);
        followUp = Ui.dateField(f1, "Follow up on", c.followUp);
        status = Ui.choice(f1, "Status", Ui.CUST_STATUS_L, Ui.indexOf(Ui.CUST_STATUS, c.status));
        fu.addView(f1);
        followUpNote = Ui.field(fu, "What to follow up about", c.followUpNote, Ui.MULTI);
        LinearLayout quick = Ui.row(this);
        quick.addView(snooze("Tomorrow", 1), Ui.weight(1));
        quick.addView(snooze("+3 days", 3), Ui.weight(1));
        quick.addView(snooze("+1 week", 7), Ui.weight(1));
        fu.addView(quick);
        if (!isNew && !Fmt.empty(c.followUp)) {
            fu.addView(Ui.button(this, "Follow-up done", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    db.addNote(c.id, "Follow-up done" + (Fmt.empty(c.followUpNote) ? "" : ": " + c.followUpNote));
                    followUp.setText("");
                    followUpNote.setText("");
                    save(false);
                    Toast.makeText(CustomerActivity.this, "Follow-up cleared and logged", Toast.LENGTH_SHORT).show();
                    recreate();
                }
            }));
        }
        source = Ui.field(fu, "Lead source (walk-in, Facebook, CarGurus…)", c.source, Ui.TEXT);
        notes = Ui.field(fu, "Notes", c.notes, Ui.MULTI);
        page.addView(fu);

        LinearLayout actions = Ui.row(this);
        actions.addView(Ui.primary(this, "Save", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Ui.okWith(CustomerActivity.this, Compliance.customerWarnings(Ui.str(phone), Ui.str(dob), Fmt.today()), new Runnable() {
                    @Override
                    public void run() {
                        if (save(true)) finish();
                    }
                });
            }
        }), Ui.weight(1));
        page.addView(actions);

        if (!isNew) {
            List<Db.Deal> deals = db.deals("customer_id=?", new String[]{String.valueOf(c.id)});
            if (!deals.isEmpty()) {
                page.addView(Ui.header(this, "Deals"));
                for (final Db.Deal d : deals) {
                    Db.Vehicle v = db.vehicle(d.vehicleId);
                    TextView t = Ui.text(this, "#" + d.dealNo + "  " + (v == null ? "" : v.name()) + "  ·  "
                            + Ui.label(Ui.STAGE, Ui.STAGE_L, d.stage), 14, false);
                    t.setTextColor(Ui.BLUE);
                    t.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
                    t.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View x) {
                            startActivity(new Intent(CustomerActivity.this, DealActivity.class).putExtra("id", d.id));
                        }
                    });
                    page.addView(t);
                }
            }
            page.addView(Ui.header(this, "Contact log"));
            LinearLayout add = Ui.row(this);
            final EditText note = new EditText(this);
            note.setHint("Called, left message…");
            note.setContentDescription("New log entry");
            add.addView(note, Ui.weight(1));
            add.addView(Ui.button(this, "Add", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String t = Ui.str(note);
                    if (t.isEmpty()) return;
                    db.addNote(c.id, t);
                    note.setText("");
                    showLog();
                }
            }));
            page.addView(add);
            logBox = new LinearLayout(this);
            logBox.setOrientation(LinearLayout.VERTICAL);
            page.addView(logBox);
            showLog();
        }

        setContentView(Ui.scroll(this, page));
        unsaved = new Unsaved(this);
    }

    @Override
    public void onBackPressed() {
        unsaved.ask(new Runnable() {
            @Override
            public void run() {
                finish();
            }
        });
    }

    private View snooze(String label, final int days) {
        return Ui.button(this, label, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                followUp.setText(Fmt.addDays(Fmt.today(), days));
            }
        });
    }

    private void showLog() {
        logBox.removeAllViews();
        List<Db.Note> list = db.notes(c.id);
        if (list.isEmpty()) logBox.addView(Ui.muted(this, "Nothing logged yet."));
        for (Db.Note n : list) {
            TextView t = Ui.text(this, Fmt.nice(n.date) + "  ·  " + n.text, 14, false);
            t.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            logBox.addView(t);
        }
    }

    /** What the credit application asks beyond who the person is. No Social Security number: that is written on the printed form. */
    private void creditApplication(ViewGroup page) {
        LinearLayout box = More.fold(this, page, "Credit application", "Home, job, income and references", false);
        LinearLayout h1 = Ui.row(this);
        more.choice(h1, "res_type", "Home", Ui.RES_TYPE, Ui.RES_TYPE_L);
        more.field(h1, "res_time", "Time at this address", Ui.TEXT);
        box.addView(h1);
        more.field(box, "res_payment", "Monthly rent or mortgage", More.AMOUNT);
        more.field(box, "landlord", "Landlord or mortgage company, and phone", Ui.TEXT);
        more.field(box, "prev_address", "Previous address, if here less than 2 years", Ui.TEXT);
        more.field(box, "prev_res_time", "Time at previous address", Ui.TEXT);
        more.field(box, "employer", "Employer", Ui.TEXT);
        LinearLayout j1 = Ui.row(this);
        more.field(j1, "job_title", "Position", Ui.TEXT);
        more.field(j1, "job_time", "Time at this job", Ui.TEXT);
        box.addView(j1);
        more.field(box, "employer_address", "Employer address", Ui.TEXT);
        more.field(box, "employer_phone", "Employer phone", Ui.PHONE);
        LinearLayout j2 = Ui.row(this);
        more.field(j2, "income", "Gross income", More.AMOUNT);
        more.choice(j2, "pay_period", "Paid", Ui.PAY_PERIOD, Ui.PAY_PERIOD_L);
        box.addView(j2);
        more.date(box, "next_payday", "Next payday");
        more.field(box, "prev_employer", "Previous employer, if here less than 2 years", Ui.TEXT);
        more.field(box, "prev_job_time", "Time at previous job", Ui.TEXT);
        more.field(box, "other_income", "Other income and its source (optional)", Ui.TEXT);
        more.field(box, "other_income_amount", "Other income amount", More.AMOUNT);
        box.addView(Ui.muted(this, "Nobody has to list alimony, child support or separate maintenance unless they want it counted. Write the Social Security number on the printed form. Dealer Desk doesn't keep it."));
        for (int i = 1; i <= 4; i++) {
            more.field(box, "ref" + i + "_name", "Reference " + i, Ui.TEXT);
            LinearLayout r = Ui.row(this);
            more.field(r, "ref" + i + "_phone", "Reference " + i + " phone", Ui.PHONE);
            more.field(r, "ref" + i + "_rel", "Relationship and city", Ui.TEXT);
            box.addView(r);
        }
    }

    private boolean save(boolean toast) {
        more.save();
        if (Ui.str(first).isEmpty() && Ui.str(last).isEmpty() && Ui.str(phone).isEmpty() && c.get("company").isEmpty()) {
            Toast.makeText(this, "Add a name or a phone number first.", Toast.LENGTH_LONG).show();
            return false;
        }
        c.first = Ui.str(first);
        c.middle = Ui.str(middle);
        c.last = Ui.str(last);
        c.phone = Ui.str(phone);
        c.email = Ui.str(email);
        c.street = Ui.str(street);
        c.city = Ui.str(city);
        c.state = Ui.str(state).toUpperCase(java.util.Locale.US);
        c.zip = Ui.str(zip);
        c.dob = Ui.str(dob);
        c.dlNumber = Ui.str(dlNumber);
        c.dlState = Ui.str(dlState).toUpperCase(java.util.Locale.US);
        c.dlExpiry = Ui.str(dlExpiry);
        c.source = Ui.str(source);
        c.status = Ui.picked(status, Ui.CUST_STATUS, c.status);
        c.followUp = Ui.str(followUp);
        c.followUpNote = Ui.str(followUpNote);
        c.notes = Ui.str(notes);
        db.save(c);
        if (toast) Toast.makeText(this, "Saved " + c.name(), Toast.LENGTH_SHORT).show();
        if (getIntent().getBooleanExtra("return_id", false)) setResult(RESULT_OK, new Intent().putExtra("id", c.id));
        return true;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != Ui.REQ_SCAN_LICENSE || res != RESULT_OK) return;
        String raw = Ui.scanResult(data);
        License.Data d = License.parse(raw);
        if (!d.ok) {
            dlNote.setText("That barcode isn't a driver license barcode. Try the wide barcode on the back.");
            return;
        }
        first.setText(d.first);
        middle.setText(d.middle);
        last.setText(d.suffix.isEmpty() ? d.last : d.last + " " + d.suffix);
        if (!d.street.isEmpty()) street.setText(d.street);
        if (!d.city.isEmpty()) city.setText(d.city);
        if (!d.state.isEmpty()) state.setText(d.state);
        if (!d.zip.isEmpty()) zip.setText(d.zip);
        dob.setText(d.dob);
        dlNumber.setText(d.number);
        dlState.setText(d.issuer);
        dlExpiry.setText(d.expiry);
        String msg = "Filled from the license. Check the details, then Save.";
        if (!d.expiry.isEmpty() && d.expiry.compareTo(Fmt.today()) < 0) msg += "\nThis license expired on " + Fmt.nice(d.expiry) + ".";
        dlNote.setText(msg);
        // Duplicate check by license number or name and birth date
        for (Db.Customer o : db.allCustomers()) {
            if (o.id == c.id) continue;
            boolean same = (!d.number.isEmpty() && d.number.equalsIgnoreCase(o.dlNumber))
                    || (!d.dob.isEmpty() && d.dob.equals(o.dob) && d.last.equalsIgnoreCase(o.last) && d.first.equalsIgnoreCase(o.first));
            if (same) {
                final long otherId = o.id;
                new AlertDialog.Builder(this)
                        .setMessage(o.name() + " is already a customer. Open that file instead?")
                        .setPositiveButton("Open it", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface di, int w) {
                                startActivity(new Intent(CustomerActivity.this, CustomerActivity.class).putExtra("id", otherId));
                                finish();
                            }
                        })
                        .setNegativeButton("Keep this one", null)
                        .show();
                break;
            }
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (c.id > 0) {
            menu.add(0, 1, 0, "Start a deal");
            menu.add(0, 2, 0, "Delete customer");
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 1) {
            startActivity(new Intent(this, DealActivity.class).putExtra("customer_id", c.id));
            return true;
        }
        if (item.getItemId() == 2) {
            if (!Ui.managerOnly(this, "Only a manager can delete a customer.")) return true;
            new AlertDialog.Builder(this)
                    .setMessage("Delete " + c.name() + " and their contact log? Their deals stay.")
                    .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            db.deleteCustomer(c.id);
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
