package com.alzu.dealer;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Runs the sharing with the website in the background: when the app opens, shortly after each save and about once
 * a minute while it's open. Without an account it does nothing at all.
 */
final class Sync {
    private Sync() {}

    static final int EVERY = 60;

    private static Context app;
    static volatile Account acc;
    static Cloud cloud;
    private static SyncEngine engine;
    private static ScheduledThreadPoolExecutor worker;
    private static ScheduledFuture<?> soon, ticking;
    private static volatile boolean busy, open;
    private static volatile Cloud.Err last;

    static synchronized void start(Context c) {
        if (app == null) start(c, new Secret(), new Cloud());
    }

    /** Tests bring their own lock and servers. */
    static synchronized void start(Context c, Secret secret, Cloud servers) {
        if (worker != null) worker.shutdownNow();
        ticking = null;
        soon = null;
        last = null;
        app = c.getApplicationContext();
        acc = new Account(app, "account", secret);
        template = servers;
        worker = new ScheduledThreadPoolExecutor(1);
        // A name for this phone, only so the website can tell two phones' backups apart.
        android.content.SharedPreferences p = app.getSharedPreferences("dealer_settings", Context.MODE_PRIVATE);
        Backup.device = p.getString("device", "");
        if (Backup.device.isEmpty()) {
            Backup.device = Cloud.newId().substring(0, 10);
            p.edit().putString("device", Backup.device).apply();
        }
        fresh();
    }

    /** A connection for whoever is signed in now. */
    private static void fresh() {
        cloud = connection();
        acc.into(cloud);
        engine = null;
    }

    private static Cloud template;

    private static Cloud connection() {
        Cloud c = new Cloud();
        c.apiKey = template.apiKey;
        c.project = template.project;
        c.authBase = template.authBase;
        c.tokenBase = template.tokenBase;
        c.dataBase = template.dataBase;
        return c;
    }

    static boolean linked() {
        Account a = acc;
        return a != null && a.linked();
    }

    static String who() {
        Account a = acc;
        return a == null || !a.linked() ? "" : a.who();
    }

    /** False only for sales staff at a connected dealership. */
    static boolean manager() {
        return !linked() || acc.manager();
    }

    private static SQLiteDatabase db() {
        return Db.get(app).getWritableDatabase();
    }

    private static synchronized SyncEngine engine() {
        if (engine == null) {
            engine = new SyncEngine(db(), cloud, acc, new Photos.Files(app), new SyncEngine.SettingsSaver() {
                @Override
                public void save(JSONObject dealer) {
                    new Prefs(app).saveDealerDoc(dealer);
                }
            });
        }
        return engine;
    }

    // ---------- When it runs ----------

    /** The app came to the front or went away. */
    static synchronized void visible(boolean on) {
        if (worker == null) return;
        open = on;
        if (ticking != null) ticking.cancel(false);
        ticking = null;
        if (on && linked()) ticking = worker.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                go(false, false);
            }
        }, 0, EVERY, TimeUnit.SECONDS);
    }

    /** Something was saved: send it in a moment, together with whatever is saved right after it. */
    static synchronized void kick() {
        if (worker == null || !linked()) return;
        if (soon != null) soon.cancel(false);
        soon = worker.schedule(new Runnable() {
            @Override
            public void run() {
                go(true, false);
            }
        }, 1500, TimeUnit.MILLISECONDS);
        tell(false);
    }

    /** A money page opened: bring in what others recorded. */
    static synchronized void money() {
        if (worker == null || !linked()) return;
        worker.execute(new Runnable() {
            @Override
            public void run() {
                if (!linked()) return;
                engine().money = true;
                go(false, false);
            }
        });
    }

    /** Reads the whole dealership again and retries what was refused. */
    static void now() {
        if (worker == null || !linked()) return;
        worker.execute(new Runnable() {
            @Override
            public void run() {
                for (String t : Db.TABLES) db().execSQL("UPDATE " + t + " SET problem=NULL WHERE problem IS NOT NULL");
                go(false, true);
            }
        });
    }

    private static void go(boolean sendOnly, boolean all) {
        if (!linked()) return;
        busy = true;
        tell(false);
        boolean changed = false;
        try {
            SyncEngine e = engine();
            e.changed = false;
            try {
                if (sendOnly && last == null) e.push();
                else e.run(all);
                last = null;
            } finally {
                changed = e.changed;
            }
        } catch (Cloud.Err e) {
            last = e;
        } catch (RuntimeException e) {
            // Never let a surprise in one record take the whole app down.
            last = new Cloud.Err(Cloud.Err.BAD, "Something went wrong while updating (" + e.getClass().getSimpleName() + ").");
        }
        busy = false;
        tell(changed);
    }

    /** Runs a job on the sync thread, so it never meets a sync halfway. done gets null when it worked. */
    interface Job {
        void run() throws Exception;
    }

    /** Connected phones: only the owner changes the dealership's packs, like on the website. */
    static boolean mayChangePacks() {
        return !linked() || "owner".equals(acc.role());
    }

    /**
     * Saves one pack, or takes it out. A connected phone changes it at the website first, starting from the packs that
     * are there now, so nobody else's pack is lost. Run it off the screen's thread.
     */
    static void savePack(Prefs prefs, Packs.Pack p, boolean gone) throws Exception {
        org.json.JSONArray now;
        if (linked()) {
            String path = "dealers/" + acc.dealer();
            Cloud.Doc d = cloud.get(path);
            if (d == null) throw new Cloud.Err(Cloud.Err.DENIED, "The dealership wasn't found.");
            now = Packs.json(Packs.with(Packs.of(d.data.optJSONArray("packs"), (int) SyncStore.number(d.data.opt("packsV"))), p, gone));
            cloud.commit(Cloud.Write.change(path, new JSONObject().put("packs", now).put("packsV", Packs.V), d.updateTime, false));
        } else {
            now = Packs.json(Packs.with(Packs.all(prefs), p, gone));
        }
        prefs.savePacks(now, Packs.V);
    }

    /**
     * Changes settings at the website, starting from what is there now, so nobody else's change is lost. A name with a
     * dot changes one part of a group. Run it off the screen's thread.
     */
    static void saveDealer(Context c, JSONObject changes) throws Exception {
        for (int tries = 0; ; tries++) {
            Cloud.Doc d = cloud.get("dealers/" + acc.dealer());
            if (d == null) throw new Cloud.Err(Cloud.Err.DENIED, "The dealership wasn't found.");
            JSONObject set = new JSONObject();
            for (String k : SyncStore.keys(changes)) {
                String top = k.split("\\.")[0];
                Site.put(d.data, k, changes.get(k));
                set.put(top, d.data.get(top));
            }
            try {
                cloud.commit(Cloud.Write.change("dealers/" + acc.dealer(), set, d.updateTime, false));
            } catch (Cloud.Err e) {
                if (e.kind == Cloud.Err.CHANGED && tries < 4) continue;
                throw e;
            }
            acc.dealerDoc(d.data);
            new Prefs(c).saveDealerDoc(d.data);
            return;
        }
    }

    interface Done {
        void done(Exception problem);
    }

    static void job(final Job j, final Done done) {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                Exception p = null;
                try {
                    j.run();
                } catch (Exception e) {
                    p = e;
                }
                final Exception problem = p;
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        done.done(problem);
                    }
                });
            }
        });
    }

    // ---------- Telling the screens ----------

    interface Listener {
        /** records: something came in from the website, so lists should be drawn again. */
        void synced(boolean records);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    static void listen(Listener l) {
        if (!LISTENERS.contains(l)) LISTENERS.add(l);
    }

    static void unlisten(Listener l) {
        LISTENERS.remove(l);
    }

    private static void tell(final boolean records) {
        if (LISTENERS.isEmpty()) return;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : LISTENERS) l.synced(records);
            }
        });
    }

    /** One line for the screen: "Up to date", "Waiting for internet · 3 changes to send". */
    static String status() {
        if (!linked()) return "";
        SQLiteDatabase d = db();
        return line(acc.removed(), last, busy, SyncStore.waiting(d), SyncStore.stuck(d));
    }

    static String line(boolean removed, Cloud.Err e, boolean busy, int waiting, int stuck) {
        String more = waiting > 0 ? waiting + (waiting == 1 ? " change to send" : " changes to send") : "";
        if (removed) return "You no longer have access. " + (more.isEmpty() ? "Nothing on this phone was erased." : capital(more) + ".");
        if (e != null) {
            String s = e.kind == Cloud.Err.OFFLINE ? "Waiting for internet" : e.kind == Cloud.Err.SIGN_IN ? "Sign in again to keep up to date" : e.getMessage();
            return more.isEmpty() ? s : (s.endsWith(".") ? s.substring(0, s.length() - 1) : s) + " · " + more;
        }
        if (busy) return more.isEmpty() ? "Updating…" : "Sending " + waiting + (waiting == 1 ? " change…" : " changes…");
        if (stuck > 0) return stuck + (stuck == 1 ? " change needs" : " changes need") + " your attention";
        return more.isEmpty() ? "Up to date" : capital(more);
    }

    private static String capital(String s) {
        return s.substring(0, 1).toUpperCase(java.util.Locale.US) + s.substring(1);
    }

    /** True when the status line is bad news. */
    static boolean trouble() {
        return linked() && (acc.removed() || (last != null && last.kind != Cloud.Err.OFFLINE) || SyncStore.stuck(db()) > 0);
    }

    static boolean signInEnded() {
        return linked() && last != null && last.kind == Cloud.Err.SIGN_IN;
    }

    /** The same person signs in again after their sign-in ended. */
    static void again(String password) throws Cloud.Err {
        signIn(acc.email(), password);
        acc.signedIn(cloud);
        last = null;
    }

    static boolean waitingToSend() {
        return linked() && SyncStore.waiting(db()) + SyncStore.stuck(db()) > 0;
    }

    // ---------- Joining and leaving (call from a job) ----------

    /** Starts sharing with a dealership. combine: join this phone's records with the website's; otherwise the website's replace them. */
    static void join(Connect.Plan p, boolean combine) throws Exception {
        boolean back = p.dealer.equals(acc.dealer());
        if (!p.phoneEmpty()) keepCopy("before connecting to " + p.dealerName);
        if (!combine && !p.phoneEmpty()) {
            Db.get(app).wipe();
            Photos.wipe(app);
            Papers.wipe(app);
        } else if (!back) {
            Connect.combine(db(), p);
        }
        acc.link(p.dealer, p.dealerName);
        acc.signedIn(cloud);
        last = null;
        engine = null;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                visible(open);
                tell(true);
            }
        });
        SyncEngine e = engine();
        busy = true;
        try {
            e.run(true);
        } catch (Cloud.Err x) {
            last = x;
            throw x;
        } finally {
            busy = false;
            tell(true);
        }
    }

    /** Signs in without joining yet. */
    static void signIn(String email, String password) throws Cloud.Err {
        Cloud c = connection();
        c.signIn(email, password);
        final Account a = acc;
        c.saver = new Cloud.TokenSaver() {
            @Override
            public void save(String t) {
                a.saveToken(t);
            }
        };
        cloud = c;
        engine = null;
    }

    /** Stops sharing. keep: the records stay on the phone; otherwise they're removed here and stay on the website. */
    static void leave(boolean keep) throws Exception {
        if (!keep) {
            if (waitingToSend()) keepCopy("before signing out");
            Db.get(app).wipe();
            Photos.wipe(app);
            Papers.wipe(app);
            acc.forget();
        } else {
            acc.signOut();
        }
        last = null;
        fresh();
        tell(true);
    }

    /** For restore and "erase everything": this phone stops sharing first, so nothing on the website is touched. */
    static void unlink() {
        if (acc == null || acc.dealer().isEmpty()) return;
        acc.forget();
        last = null;
        fresh();
        tell(true);
    }

    /** A full backup inside the app before a big step. Keeps the newest three. Settings can save one elsewhere. */
    static File keepCopy(String why) throws Exception {
        File dir = copies(app);
        File f = new File(dir, "auto-" + new java.text.SimpleDateFormat("yyyy-MM-dd-HHmmss", java.util.Locale.US).format(new java.util.Date()) + ".zip");
        File tmp = new File(dir, "writing.tmp");
        OutputStream out = new FileOutputStream(tmp);
        try {
            Backup.writeZip(app, Db.get(app), out);
        } finally {
            out.close();
        }
        if (!tmp.renameTo(f)) throw new Exception("Couldn't save a backup first, so nothing was changed.");
        SyncStore.log(db(), "Saved a backup on this phone " + why + ".");
        File[] all = saved(app);
        for (int i = 3; i < all.length; i++) all[i].delete();
        return f;
    }

    private static File copies(Context c) {
        File d = new File(c.getFilesDir(), "backups");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** Automatic backups, newest first. */
    static File[] saved(Context c) {
        File[] all = copies(c).listFiles(new java.io.FilenameFilter() {
            @Override
            public boolean accept(File d, String n) {
                return n.startsWith("auto-") && n.endsWith(".zip");
            }
        });
        if (all == null) return new File[0];
        Arrays.sort(all, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return b.getName().compareTo(a.getName());
            }
        });
        return all;
    }

    /** Takes the website's version of a record that can't be sent. */
    static void useWebsite(String table, long id) throws Cloud.Err {
        engine().useWebsite(table, id);
        tell(true);
    }

    // ---------- Photos ----------

    private static final ExecutorService PHOTOS = Executors.newFixedThreadPool(2);
    private static final Set<String> FETCHING = new HashSet<>();

    /** Downloads a deal's PDFs that aren't on this phone, then runs done on the screen thread with "" or what went wrong. */
    static void papers(final List<org.json.JSONObject> want, final Told done) {
        if (!linked() || app == null) {
            done.told("they were added on another phone or the website, and this phone isn't connected");
            return;
        }
        PHOTOS.execute(new Runnable() {
            @Override
            public void run() {
                String why = "";
                try {
                    for (org.json.JSONObject p : want) if (!engine().fetchPaper(p.optString("id"), Math.max(1, Math.min(20, p.optInt("parts", 1))))) why = "\"" + p.optString("name") + "\" isn't on the website yet. Open the app on the phone it was added on";
                } catch (Cloud.Err e) {
                    why = e.getMessage();
                }
                final String said = why;
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        done.told(said);
                    }
                });
            }
        });
    }

    interface Told {
        void told(String problem);
    }

    /** Downloads a photo this phone only has a small copy of, then runs ready on the screen thread. */
    static void photo(final String name, final Runnable ready) {
        if (!linked() || app == null) return;
        synchronized (FETCHING) {
            if (!FETCHING.add(name)) return;
        }
        PHOTOS.execute(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                try {
                    ok = engine().fetchPhoto(name);
                } catch (Cloud.Err ignored) {
                } finally {
                    synchronized (FETCHING) {
                        FETCHING.remove(name);
                    }
                }
                if (ok && ready != null) MAIN.post(ready);
            }
        });
    }
}
