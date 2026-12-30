package com.alzu.dealer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Sign in to the dealership's website, and see how the sharing is going. */
public class AccountActivity extends Activity implements Sync.Listener {
    private LinearLayout page;
    private EditText email, password;
    private TextView message, status;
    private boolean working, signingIn;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.setup(this);
        setTitle("Website account");
        page = Ui.page(this);
        setContentView(Ui.scroll(this, page));
        draw();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Sync.listen(this);
        if (!working && !signingIn) draw();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Sync.unlisten(this);
    }

    @Override
    public void synced(boolean records) {
        if (working || !Sync.linked()) return;
        if (records || Sync.trouble()) draw();
        else if (status != null) status.setText(Sync.status());
    }

    private void draw() {
        page.removeAllViews();
        status = null;
        if (Sync.linked()) connected();
        else signIn();
        history();
    }

    // ---------- Not connected ----------

    private void signIn() {
        signingIn = true;
        LinearLayout c = Ui.card(this);
        c.addView(Ui.cardHead(this, "Share with your dealership's website", null, null));
        c.addView(Ui.muted(this, "Sign in with your Dealer Desk website login. Cars, customers, deals and photos then stay the same on this phone, the website and your team's phones. Without an account the app keeps working on this phone alone."));
        String known = Sync.acc == null ? "" : Sync.acc.email();
        email = Ui.field(c, "Email", known, Ui.EMAIL);
        password = Ui.field(c, "Password", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        message = Ui.text(this, "", 14, false);
        message.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), 0);
        c.addView(message);
        c.addView(Ui.primary(this, "Sign in", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                go();
            }
        }));
        c.addView(Ui.button(this, "Email me a link to set a password", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                reset();
            }
        }));
        TextView help = Ui.muted(this, "Use Google on the website? The app needs a password, so set one there under your account, or with the link above. New to Dealer Desk? Create your dealership on the website first.");
        help.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), 0);
        c.addView(help);
        page.addView(c);
    }

    private void say(String s, boolean bad) {
        message.setText(s);
        message.setTextColor(bad ? Ui.RED : Ui.sub(this));
    }

    private boolean emailOk() {
        String e = Ui.str(email);
        if (e.isEmpty()) say("Type your email first.", true);
        else if (!e.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) say("That doesn't look like an email address.", true);
        else return true;
        return false;
    }

    private void go() {
        if (working || !emailOk()) return;
        final String e = Ui.str(email), p = password.getText().toString();
        if (p.isEmpty()) {
            say("Type your password.", true);
            return;
        }
        working = true;
        say("Signing in…", false);
        final List<Cloud.Doc> found = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        Sync.job(new Sync.Job() {
            @Override
            public void run() throws Exception {
                Sync.signIn(e, p);
                for (Cloud.Doc m : Sync.cloud.memberships()) {
                    String id = m.path.split("/")[1];
                    Cloud.Doc d = Sync.cloud.get("dealers/" + id);
                    if (d == null) continue;
                    found.add(d);
                    names.add(d.data.optString("name").isEmpty() ? "Dealership" : d.data.optString("name"));
                }
            }
        }, new Sync.Done() {
            @Override
            public void done(Exception problem) {
                working = false;
                if (isFinishing()) return;
                if (problem != null) {
                    say(plain(problem), true);
                } else if (found.isEmpty()) {
                    say("This login isn't part of a dealership yet. Create one on the website, or ask the owner to invite " + e + ".", true);
                } else if (found.size() == 1) {
                    chosen(found.get(0).id, names.get(0));
                } else {
                    new AlertDialog.Builder(AccountActivity.this).setTitle("Which dealership?")
                            .setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
                                    chosen(found.get(which).id, names.get(which));
                                }
                            }).show();
                    say("", false);
                }
            }
        });
    }

    private static String plain(Exception e) {
        return e instanceof Cloud.Err ? e.getMessage() : "That didn't work: " + e.getMessage();
    }

    private void reset() {
        if (working || !emailOk()) return;
        final String e = Ui.str(email);
        working = true;
        say("Sending…", false);
        Sync.job(new Sync.Job() {
            @Override
            public void run() throws Exception {
                Sync.cloud.sendPasswordEmail(e);
            }
        }, new Sync.Done() {
            @Override
            public void done(Exception problem) {
                working = false;
                if (isFinishing()) return;
                if (problem != null) say(plain(problem), true);
                else say("If " + e + " has a Dealer Desk login, an email with a link is on its way.", false);
            }
        });
    }

    /** Works out what would be combined and asks before anything is sent. */
    private void chosen(final String dealer, final String name) {
        working = true;
        say("Comparing this phone with " + name + "…", false);
        final boolean back = dealer.equals(Sync.acc.dealer());
        final boolean other = !back && !Sync.acc.dealer().isEmpty();
        final Connect.Plan[] plan = {null};
        Sync.job(new Sync.Job() {
            @Override
            public void run() throws Exception {
                if (back) {
                    plan[0] = new Connect.Plan();
                    plan[0].dealer = dealer;
                    plan[0].dealerName = name;
                    plan[0].phone.put("vehicles", 1); // take a backup first either way
                } else {
                    plan[0] = Connect.plan(Db.get(AccountActivity.this).getWritableDatabase(), Sync.cloud, dealer, name);
                }
            }
        }, new Sync.Done() {
            @Override
            public void done(Exception problem) {
                working = false;
                if (isFinishing()) return;
                if (problem != null) {
                    say(plain(problem), true);
                } else if (back || plan[0].phoneEmpty()) {
                    join(plan[0], true);
                } else if (other) {
                    say("", false);
                    new AlertDialog.Builder(AccountActivity.this).setTitle("Switch to " + name + "?")
                            .setMessage("The records on this phone belong to " + Sync.acc.dealerName() + ", so they won't be sent to " + name
                                    + ". They'll be replaced here by " + name + "'s records. A backup is kept on this phone first (Settings > Backup).")
                            .setPositiveButton("Switch", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int w) {
                                    join(plan[0], false);
                                }
                            })
                            .setNegativeButton("Cancel", null).show();
                } else {
                    ask(plan[0]);
                }
            }
        });
    }

    private void ask(final Connect.Plan p) {
        say("", false);
        new AlertDialog.Builder(this).setTitle("Connect to " + p.dealerName + "?")
                .setMessage(p.text() + "\n\nNothing has been sent yet. A backup is kept on this phone first (Settings > Backup).")
                .setPositiveButton("Combine and share", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        join(p, true);
                    }
                })
                .setNeutralButton("Website's only", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        new AlertDialog.Builder(AccountActivity.this)
                                .setMessage("Replace what's on this phone with the website's records? This phone's own records are not sent. They stay only in the backup kept on this phone.")
                                .setPositiveButton("Replace", new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d2, int w2) {
                                        join(p, false);
                                    }
                                })
                                .setNegativeButton("Cancel", null).show();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void join(final Connect.Plan p, final boolean combine) {
        working = true;
        say("Connecting to " + p.dealerName + "… The first time can take a few minutes.", false);
        Sync.job(new Sync.Job() {
            @Override
            public void run() throws Exception {
                Sync.join(p, combine);
            }
        }, new Sync.Done() {
            @Override
            public void done(Exception problem) {
                working = false;
                signingIn = false;
                if (isFinishing()) return;
                if (problem != null && !Sync.linked()) {
                    signingIn = true;
                    say(plain(problem), true);
                    return;
                }
                draw();
            }
        });
    }

    // ---------- Connected ----------

    private void connected() {
        signingIn = false;
        final Account a = Sync.acc;
        LinearLayout c = Ui.card(this);
        c.addView(Ui.cardHead(this, a.dealerName().isEmpty() ? "Your dealership" : a.dealerName(), null, null));
        status = Ui.text(this, Sync.status(), 17, true);
        status.setTextColor(Sync.trouble() ? Ui.RED : Ui.GREEN);
        status.setPadding(Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 4), Ui.dp(this, 6));
        c.addView(status);
        String role = "owner".equals(a.role()) ? "Owner" : "manager".equals(a.role()) ? "Manager" : a.role().isEmpty() ? "" : "Sales";
        c.addView(Ui.muted(this, a.who() + (role.isEmpty() ? "" : "  ·  " + role) + "\n" + a.email()
                + (a.lastOk() == 0 ? "" : "\nLast up to date " + new SimpleDateFormat("MMM d, h:mm a", Locale.US).format(new Date(a.lastOk())))));
        c.addView(Ui.primary(this, "Update now", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Sync.now();
            }
        }));
        c.addView(Ui.button(this, "Sign out", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                leave();
            }
        }));
        page.addView(c);

        // A sign-in that ended needs the password again. The records and unsent changes stay.
        if (Sync.signInEnded()) {
            LinearLayout s = Ui.card(this);
            s.addView(Ui.cardHead(this, "Sign in again", null, null));
            s.addView(Ui.muted(this, "Everything on this phone, with any changes still to send, is kept."));
            final EditText pw = Ui.field(s, "Password", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            message = Ui.text(this, "", 14, false);
            s.addView(message);
            s.addView(Ui.primary(this, "Sign in", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (working) return;
                    final String p = pw.getText().toString();
                    if (p.isEmpty()) {
                        say("Type your password.", true);
                        return;
                    }
                    working = true;
                    say("Signing in…", false);
                    Sync.job(new Sync.Job() {
                        @Override
                        public void run() throws Exception {
                            Sync.again(p);
                        }
                    }, new Sync.Done() {
                        @Override
                        public void done(Exception problem) {
                            working = false;
                            if (isFinishing()) return;
                            if (problem != null) {
                                say(plain(problem), true);
                                return;
                            }
                            Sync.now();
                            draw();
                        }
                    });
                }
            }));
            page.addView(s);
        }
        stuck();
    }

    /** Changes the website refused, with the reason and a way out. */
    private void stuck() {
        LinearLayout c = null;
        for (final String t : Db.TABLES) {
            Cursor q = Db.get(this).getReadableDatabase().rawQuery("SELECT id, problem FROM " + t + " WHERE IFNULL(problem,'')<>'' LIMIT 20", null);
            try {
                while (q.moveToNext()) {
                    if (c == null) {
                        c = Ui.card(this);
                        c.addView(Ui.cardHead(this, "Needs your attention", null, null));
                        c.addView(Ui.muted(this, "These changes are on this phone but the website didn't take them."));
                    }
                    final long id = q.getLong(0);
                    TextView n = Ui.text(this, name(t, id) + "\n" + q.getString(1), 14, false);
                    n.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), 0);
                    c.addView(n);
                    Button u = Ui.button(this, "Use the website's version", new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            Sync.job(new Sync.Job() {
                                @Override
                                public void run() throws Exception {
                                    Sync.useWebsite(t, id);
                                }
                            }, new Sync.Done() {
                                @Override
                                public void done(Exception problem) {
                                    if (isFinishing()) return;
                                    if (problem != null) new AlertDialog.Builder(AccountActivity.this).setMessage(plain(problem)).setPositiveButton("OK", null).show();
                                    draw();
                                }
                            });
                        }
                    });
                    c.addView(u);
                }
            } finally {
                q.close();
            }
        }
        if (c != null) page.addView(c);
    }

    private String name(String t, long id) {
        String[] a = {String.valueOf(id)};
        android.database.sqlite.SQLiteDatabase d = Db.get(this).getReadableDatabase();
        if ("deals".equals(t)) return "Deal #" + Db.text(d, "SELECT deal_no FROM deals WHERE id=?", a);
        if ("vehicles".equals(t)) return "Car " + Db.text(d, "SELECT TRIM(IFNULL(year,'')||' '||IFNULL(make,'')||' '||IFNULL(model,'')||' #'||IFNULL(stock,'')) FROM vehicles WHERE id=?", a);
        if ("customers".equals(t)) return "Customer " + Db.text(d, "SELECT TRIM(IFNULL(first,'')||' '||IFNULL(last,'')) FROM customers WHERE id=?", a);
        if ("payments".equals(t)) return "A payment of " + Fmt.money(Fmt.parse(Db.text(d, "SELECT amount FROM payments WHERE id=?", a)));
        if ("expenses".equals(t)) return "An expense of " + Fmt.money(Fmt.parse(Db.text(d, "SELECT amount FROM expenses WHERE id=?", a)));
        if ("taxperiods".equals(t)) return "Tax period " + Db.text(d, "SELECT period FROM taxperiods WHERE id=?", a);
        return "A contact log entry";
    }

    private void leave() {
        boolean unsent = Sync.waitingToSend();
        new AlertDialog.Builder(this).setTitle("Sign out of " + Sync.acc.dealerName() + "?")
                .setMessage((unsent ? "Some changes on this phone haven't reached the website yet. Connect to the internet and tap Update now first if you want them there.\n\n" : "")
                        + "Nothing on the website changes. You can keep the dealership's records on this phone, or remove them from it.")
                .setPositiveButton("Keep them here", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        out(true);
                    }
                })
                .setNeutralButton("Remove them", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        out(false);
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void out(final boolean keep) {
        working = true;
        Sync.job(new Sync.Job() {
            @Override
            public void run() throws Exception {
                Sync.leave(keep);
            }
        }, new Sync.Done() {
            @Override
            public void done(Exception problem) {
                working = false;
                if (isFinishing()) return;
                if (problem != null) new AlertDialog.Builder(AccountActivity.this).setMessage(plain(problem)).setPositiveButton("OK", null).show();
                draw();
            }
        });
    }

    private void history() {
        Cursor q = Db.get(this).getReadableDatabase().rawQuery("SELECT at, text FROM sync_log ORDER BY id DESC LIMIT 15", null);
        try {
            if (q.getCount() == 0) return;
            page.addView(Ui.header(this, "What happened"));
            SimpleDateFormat f = new SimpleDateFormat("MMM d, h:mm a", Locale.US);
            while (q.moveToNext()) {
                TextView t = Ui.muted(this, f.format(new Date(q.getLong(0))) + "  ·  " + q.getString(1));
                t.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
                page.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        } finally {
            q.close();
        }
    }

    static void open(Activity a) {
        a.startActivity(new Intent(a, AccountActivity.class));
    }
}
