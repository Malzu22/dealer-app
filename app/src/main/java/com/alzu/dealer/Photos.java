package com.alzu.dealer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.util.Base64;
import android.util.LruCache;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Car photos, kept in the app's own storage on the phone. A car's photos are a comma list of file names; the first is the main one. */
final class Photos {
    private Photos() {}

    private static final int MAX_SIDE = 1600;
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(32 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "photos");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static File file(Context c, String name) {
        return new File(dir(c), name);
    }

    static List<String> list(String photos) {
        List<String> out = new ArrayList<>();
        if (photos == null) return out;
        for (String s : photos.split(",")) {
            s = s.trim();
            if (safeName(s)) out.add(s);
        }
        return out;
    }

    static String join(List<String> names) {
        StringBuilder b = new StringBuilder();
        for (String n : names) {
            if (b.length() > 0) b.append(',');
            b.append(n);
        }
        return b.toString();
    }

    static String main(String photos) {
        List<String> l = list(photos);
        return l.isEmpty() ? "" : l.get(0);
    }

    /** File names look like p_1733900000000_1.jpg, or c_<website id>.jpg for photos from the website. Anything else is ignored. */
    static boolean safeName(String s) {
        return s != null && s.matches("[A-Za-z0-9_.-]{1,80}") && !s.startsWith(".");
    }

    private static String newName() {
        return "p_" + System.currentTimeMillis() + "_" + (int) (Math.random() * 1000) + ".jpg";
    }

    /** Small copy for lists, cached in memory. */
    static Bitmap thumb(Context c, String name, int sizePx) {
        if (!safeName(name)) return null;
        String key = name + "@" + sizePx;
        Bitmap b = CACHE.get(key);
        if (b != null) return b;
        File f = file(c, name);
        if (!f.exists()) {
            b = small(c, name);
            if (b != null) CACHE.put(key, b);
            return b;
        }
        b = decode(f, sizePx);
        if (b != null) CACHE.put(key, b);
        return b;
    }

    /** A photo scaled to fit a card's width, for the big inventory pictures. */
    static Bitmap wide(Context c, String name, int widthPx) {
        if (!safeName(name) || widthPx <= 0) return null;
        String key = name + "#w" + widthPx;
        Bitmap b = CACHE.get(key);
        if (b != null) return b;
        File f = file(c, name);
        if (!f.exists()) return small(c, name);
        b = decode(f, widthPx);
        if (b == null) return null;
        if (b.getWidth() > widthPx) {
            int h = Math.max(1, Math.round(b.getHeight() * (widthPx / (float) b.getWidth())));
            b = Bitmap.createScaledBitmap(b, widthPx, h, true);
        }
        CACHE.put(key, b);
        return b;
    }

    static boolean here(Context c, String name) {
        return safeName(name) && file(c, name).exists();
    }

    /** The website's small copy of a photo this phone hasn't downloaded yet. */
    private static Bitmap small(Context c, String name) {
        String line = Db.text(Db.get(c).getReadableDatabase(), "SELECT entry FROM photo_map WHERE name=?", name);
        if (line.isEmpty()) return null;
        byte[] b = bytes(Db.json(line).optString("thumb"));
        return b == null ? null : BitmapFactory.decodeByteArray(b, 0, b.length);
    }

    /** The picture inside a "data:image/jpeg;base64,…" address. */
    private static byte[] bytes(String dataUrl) {
        int i = dataUrl.indexOf("base64,");
        if (!dataUrl.startsWith("data:image/") || i < 0) return null;
        try {
            return Base64.decode(dataUrl.substring(i + 7), Base64.DEFAULT);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String dataUrl(Bitmap b, int side, int quality) {
        float k = Math.min(1f, side / (float) Math.max(b.getWidth(), b.getHeight()));
        Bitmap s = k < 1f ? Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true) : b;
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        s.compress(Bitmap.CompressFormat.JPEG, quality, o);
        if (s != b) s.recycle();
        return "data:image/jpeg;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
    }

    /** The phone's photo files as the sync engine sees them. Same sizes as the website makes. */
    static final class Files implements SyncEngine.PhotoFiles {
        private static final int[][] SIZES = {{1400, 80}, {1200, 72}, {1000, 66}, {800, 60}, {640, 55}};
        static final int MAX = 900000;
        private final Context c;

        Files(Context c) {
            this.c = c;
        }

        @Override
        public boolean has(String name) {
            return here(c, name);
        }

        @Override
        public String full(String name) {
            Bitmap b = decode(file(c, name), MAX_SIDE);
            if (b == null) return null;
            try {
                for (int[] s : SIZES) {
                    String u = dataUrl(b, s[0], s[1]);
                    if (u.length() <= MAX) return u;
                }
                return null;
            } finally {
                b.recycle();
            }
        }

        private String copy(String name, int side, int quality) {
            Bitmap b = decode(file(c, name), side);
            if (b == null) return "";
            String u = dataUrl(b, side, quality);
            b.recycle();
            return u;
        }

        @Override
        public String thumb(String name) {
            return copy(name, 280, 70);
        }

        @Override
        public byte[] paper(String id) {
            File f = Papers.file(c, id);
            try {
                return f.exists() ? Papers.read(new java.io.FileInputStream(f), Papers.MAX_BYTES) : null;
            } catch (Exception e) {
                return null;
            }
        }

        @Override
        public void storePaper(String id, byte[] pdf) throws Exception {
            Papers.write(Papers.file(c, id), pdf);
        }

        @Override
        public String cover(String name, String small) {
            String u = has(name) ? copy(name, 720, 72) : "";
            return u.isEmpty() ? small : u;
        }

        @Override
        public void store(String name, String dataUrl) throws Exception {
            byte[] b = bytes(dataUrl);
            if (b == null || !safeName(name)) throw new Exception("not a picture");
            File tmp = new File(dir(c), name + ".part");
            OutputStream out = new FileOutputStream(tmp);
            try {
                out.write(b);
            } finally {
                out.close();
            }
            if (!tmp.renameTo(file(c, name))) throw new Exception("couldn't save the picture");
            CACHE.evictAll();
        }
    }

    /** Removes every photo file from the phone. */
    static void wipe(Context c) {
        File[] all = dir(c).listFiles();
        if (all != null) for (File f : all) f.delete();
        CACHE.evictAll();
    }

    static Bitmap decode(File f, int maxSide) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        if (o.outWidth <= 0) return null;
        o.inSampleSize = sample(o.outWidth, o.outHeight, maxSide);
        o.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
    }

    private static int sample(int w, int h, int maxSide) {
        int s = 1;
        while (Math.max(w, h) / (s * 2) >= maxSide) s *= 2;
        return s;
    }

    /** Copies a picture from the camera or gallery into the app, shrunk and turned upright. Returns the new file name. */
    static String importUri(Context c, Uri uri) throws Exception {
        File tmp = new File(c.getCacheDir(), "import.tmp");
        InputStream in = c.getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("couldn't open the picture");
        OutputStream out = new FileOutputStream(tmp);
        try {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            in.close();
            out.close();
        }
        try {
            return importFile(c, tmp);
        } finally {
            tmp.delete();
        }
    }

    static String importFile(Context c, File src) throws Exception {
        Bitmap b = decode(src, MAX_SIDE);
        if (b == null) throw new Exception("that file isn't a picture");
        int rotate = 0;
        try {
            int o = new ExifInterface(src.getAbsolutePath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            if (o == ExifInterface.ORIENTATION_ROTATE_90) rotate = 90;
            else if (o == ExifInterface.ORIENTATION_ROTATE_180) rotate = 180;
            else if (o == ExifInterface.ORIENTATION_ROTATE_270) rotate = 270;
        } catch (Exception ignored) {
        }
        float scale = Math.min(1f, MAX_SIDE / (float) Math.max(b.getWidth(), b.getHeight()));
        if (rotate != 0 || scale < 1f) {
            Matrix m = new Matrix();
            m.postScale(scale, scale);
            m.postRotate(rotate);
            Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            if (r != b) b.recycle();
            b = r;
        }
        String name = newName();
        save(b, file(c, name));
        b.recycle();
        return name;
    }

    private static void save(Bitmap b, File f) throws Exception {
        OutputStream out = new FileOutputStream(f);
        try {
            b.compress(Bitmap.CompressFormat.JPEG, 85, out);
        } finally {
            out.close();
        }
    }

    static void clearCache() {
        CACHE.evictAll();
    }

    static void delete(Context c, String name) {
        if (!safeName(name)) return;
        file(c, name).delete();
        CACHE.evictAll();
    }

    /** Placeholder picture for the sample lot, so it's clear it isn't a real car photo. */
    static String sample(Context c, int color, String label) {
        try {
            int w = 800, h = 560;
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new LinearGradient(0, 0, w, h, Ui.lighten(color), Ui.darken(color), Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, w, h, p);
            Drawable car = c.getDrawable(R.drawable.ic_car);
            if (car != null) {
                car = car.mutate();
                car.setTint(0xE6FFFFFF);
                car.setBounds(w / 2 - 170, h / 2 - 190, w / 2 + 170, h / 2 + 150);
                car.draw(cv);
            }
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setColor(0xCCFFFFFF);
            t.setTextSize(34);
            t.setTextAlign(Paint.Align.CENTER);
            cv.drawText(label, w / 2f, h - 40, t);
            String name = newName();
            save(b, file(c, name));
            b.recycle();
            return name;
        } catch (Exception e) {
            return "";
        }
    }
}
