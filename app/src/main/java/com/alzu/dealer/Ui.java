package com.alzu.dealer;

import android.app.ActionBar;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.Calendar;
import java.util.Date;

/** Look and feel, built in code: colors, cards, tiles, fields and the bottom tabs. */
final class Ui {
    static final int NAVY = 0xFF14213D;
    static final int NAVY_2 = 0xFF1F3160;
    // Apple-style system colors
    static final int BLUE = 0xFF007AFF;
    static final int GREEN = 0xFF28A745;
    static final int ORANGE = 0xFFF08C00;
    static final int RED = 0xFFFF3B30;
    static final int PURPLE = 0xFFAF52DE;
    static final int TEAL = 0xFF30A5C2;
    static final int GRAY = 0xFF8E8E93;
    static final int INDIGO = 0xFF5856D6;

    static final int REQ_SCAN_VIN = 41;
    static final int REQ_SCAN_LICENSE = 42;
    static final int REQ_PICK_CUSTOMER = 43;
    static final int REQ_PICK_VEHICLE = 44;
    static final int REQ_BACKUP = 45;
    static final int REQ_RESTORE = 46;
    static final int REQ_CSV = 47;
    static final int REQ_PHOTO_CAMERA = 48;
    static final int REQ_PHOTO_PICK = 49;
    static final int REQ_CAMERA_PERMISSION = 50;
    static final int REQ_NEW_BUYER = 51;
    static final int REQ_EDIT_BUYER = 52;
    static final int REQ_PICK_COBUYER = 53;
    static final int REQ_SAVE_COPY = 54;
    static final int REQ_PACK = 55;
    static final int REQ_PAPER = 56;

    private Ui() {}

    // ---------- Colors that follow light and dark mode ----------

    static boolean dark(Context c) {
        return Build.VERSION.SDK_INT >= 29
                && (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    static int bg(Context c) { return dark(c) ? 0xFF070A12 : 0xFFEEF1F8; }
    /** Top and bottom of the glass background, for the system bars. */
    static int bgTop(Context c) { return dark(c) ? 0xFF0A0F1E : 0xFFE9EEFA; }
    static int bgBottom(Context c) { return dark(c) ? 0xFF05070D : 0xFFF4F1FA; }
    static int surface(Context c) { return dark(c) ? 0x1FFFFFFF : 0xCCFFFFFF; }
    static int ink(Context c) { return dark(c) ? 0xFFF5F5F7 : 0xFF1C1C1E; }
    static int sub(Context c) { return dark(c) ? 0xFF9A9AA2 : 0xFF6E6E73; }
    static int line(Context c) { return dark(c) ? 0x2EFFFFFF : 0x1F3C3C43; }
    static int fieldBg(Context c) { return dark(c) ? 0x14FFFFFF : 0x99FFFFFF; }
    static int accent(Context c) { return dark(c) ? 0xFF0A84FF : BLUE; }

    /** Soft tint of a color for backgrounds. */
    static int tint(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /** Call first in every screen: colors the window, top bar and system bars. */
    static void setup(Activity a) {
        Window w = a.getWindow();
        w.setBackgroundDrawable(new GlassBackground(dark(a)));
        w.setStatusBarColor(bgTop(a));
        w.setNavigationBarColor(bgBottom(a));
        if (!dark(a)) {
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 27) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            w.getDecorView().setSystemUiVisibility(flags);
        }
        ActionBar bar = a.getActionBar();
        if (bar != null) {
            bar.setBackgroundDrawable(new ColorDrawable(bgTop(a)));
            bar.setElevation(0);
        }
    }

    /**
     * The "liquid glass" backdrop: a soft gradient with a few large, blurred color glows.
     * Cards sit on top of it as frosted panes.
     */
    static final class GlassBackground extends Drawable {
        private final boolean dark;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        GlassBackground(boolean dark) {
            this.dark = dark;
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            paint.setShader(new android.graphics.LinearGradient(0, 0, 0, h,
                    dark ? 0xFF0A0F1E : 0xFFE9EEFA, dark ? 0xFF05070D : 0xFFF4F1FA, android.graphics.Shader.TileMode.CLAMP));
            canvas.drawRect(b, paint);
            glow(canvas, w * 0.05f, h * 0.10f, w * 0.85f, dark ? 0x552F6BFF : 0x663B82F6);
            glow(canvas, w * 1.00f, h * 0.30f, w * 0.80f, dark ? 0x44A855F7 : 0x55C084FC);
            glow(canvas, w * 0.15f, h * 0.70f, w * 0.90f, dark ? 0x3314B8A6 : 0x4D5EEAD4);
            glow(canvas, w * 0.95f, h * 0.95f, w * 0.75f, dark ? 0x33F472B6 : 0x40F9A8D4);
            paint.setShader(null);
        }

        private void glow(android.graphics.Canvas canvas, float x, float y, float r, int color) {
            paint.setShader(new android.graphics.RadialGradient(x, y, r, new int[]{color, color & 0x00FFFFFF},
                    null, android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(x, y, r, paint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(android.graphics.ColorFilter cf) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
    }

    /** A frosted glass pane: light from the top, a fine bright edge, see-through body. */
    static Drawable glass(Context c, float radiusDp) {
        boolean d = dark(c);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                d ? new int[]{0x2BFFFFFF, 0x12FFFFFF} : new int[]{0xEBFFFFFF, 0xB3FFFFFF});
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(Math.max(1, dp(c, 1)), d ? 0x30FFFFFF : 0xF2FFFFFF);
        if (d) return g;
        // A faint outer line so white glass still reads on a pale background.
        GradientDrawable edge = new GradientDrawable();
        edge.setCornerRadius(dp(c, radiusDp + 1));
        edge.setColor(0x00000000);
        edge.setStroke(Math.max(1, dp(c, 1)), 0x0F1C1C3C);
        android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(new Drawable[]{edge, g});
        int i = Math.max(1, dp(c, 1));
        l.setLayerInset(1, i, i, i, i);
        return l;
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static int dpSys(float v) {
        return Math.round(v * Resources.getSystem().getDisplayMetrics().density);
    }

    // ---------- Text ----------

    static TextView text(Context c, String s, float sp, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(ink(c));
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    static TextView muted(Context c, String s) {
        TextView t = text(c, s, 13, false);
        t.setTextColor(sub(c));
        t.setLineSpacing(0, 1.1f);
        return t;
    }

    static TextView title(Context c, String s) {
        TextView t = text(c, s, 17, true);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return t;
    }

    // ---------- Shapes ----------

    static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static GradientDrawable outlined(Context c, int fill, int stroke, float radiusDp) {
        GradientDrawable g = round(c, fill, radiusDp);
        g.setStroke(Math.max(1, dp(c, 1)), stroke);
        return g;
    }

    static GradientDrawable oval(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    /** Background that ripples when tapped. */
    static Drawable pressable(Context c, Drawable content, float radiusDp) {
        int ripple = dark(c) ? 0x33FFFFFF : 0x1F0F172A;
        return new RippleDrawable(ColorStateList.valueOf(ripple), content, round(c, 0xFFFFFFFF, radiusDp));
    }

    // ---------- Layout ----------

    static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, 18);
        l.setPadding(p, dp(c, 16), p, p);
        l.setBackground(glass(c, 22));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 14);
        l.setLayoutParams(lp);
        return l;
    }

    /** Card title with an optional link on the right, like "View all". */
    static LinearLayout cardHead(Context c, String title, String link, View.OnClickListener click) {
        LinearLayout r = row(c);
        r.setPadding(dp(c, 4), 0, dp(c, 4), dp(c, 8));
        r.addView(title(c, title), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (link != null) {
            TextView l = text(c, link, 14, true);
            l.setTextColor(accent(c));
            int p = dp(c, 6);
            l.setPadding(p, p, 0, p);
            l.setOnClickListener(click);
            r.addView(l);
        }
        return r;
    }

    /** The heading of one step: its number on a blue circle, what it is, and a line on what to do there. */
    static LinearLayout step(Context c, int n, String title, String note) {
        LinearLayout r = row(c);
        r.setPadding(dp(c, 4), 0, dp(c, 4), dp(c, 8));
        TextView i = text(c, String.valueOf(n), 15, true);
        i.setTextColor(0xFFFFFFFF);
        i.setGravity(Gravity.CENTER);
        i.setBackground(oval(accent(c)));
        r.addView(i, new LinearLayout.LayoutParams(dp(c, 30), dp(c, 30)));
        LinearLayout tx = new LinearLayout(c);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(c, 10), 0, 0, 0);
        tx.addView(title(c, title));
        if (!Fmt.empty(note)) tx.addView(muted(c, note));
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return r;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        // Children get 4dp on each side, so pull the row out by 4dp to line up with full-width fields.
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = -dp(c, 4);
        lp.rightMargin = -dp(c, 4);
        l.setLayoutParams(lp);
        return l;
    }

    static LinearLayout.LayoutParams weight(float w) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        lp.leftMargin = dpSys(4);
        lp.rightMargin = dpSys(4);
        return lp;
    }

    static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static View gap(Context c, float dpH) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, dpH)));
        return v;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(line(c));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 1)));
        lp.topMargin = dp(c, 8);
        lp.bottomMargin = dp(c, 8);
        v.setLayoutParams(lp);
        return v;
    }

    static ScrollView scroll(Activity a, View content) {
        ScrollView s = new ScrollView(a);
        s.setFillViewport(true);
        s.setBackgroundColor(0x00000000);
        s.addView(content);
        return s;
    }

    static LinearLayout page(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, 16);
        l.setPadding(p, p, p, dp(c, 40));
        return l;
    }

    static TextView header(Context c, String s) {
        TextView t = text(c, s.toUpperCase(java.util.Locale.US), 12, true);
        t.setTextColor(sub(c));
        t.setLetterSpacing(0.06f);
        t.setPadding(dp(c, 4), dp(c, 10), 0, dp(c, 8));
        return t;
    }

    // ---------- Icons, badges, avatars ----------

    static ImageView icon(Context c, int res, int color, float sizeDp) {
        ImageView i = new ImageView(c);
        Drawable d = c.getDrawable(res);
        if (d != null) {
            d = d.mutate();
            d.setTint(color);
        }
        i.setImageDrawable(d);
        int s = dp(c, sizeDp);
        i.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        return i;
    }

    /** Icon on a soft circle of its color. */
    static FrameLayout iconCircle(Context c, int res, int color, float sizeDp) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(oval(tint(color, dark(c) ? 0x40 : 0x1F)));
        ImageView i = icon(c, res, color, sizeDp * 0.55f);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(c, sizeDp * 0.55f), dp(c, sizeDp * 0.55f), Gravity.CENTER);
        f.addView(i, ip);
        int s = dp(c, sizeDp);
        f.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        return f;
    }

    static TextView badge(Context c, String s, int color) {
        TextView b = text(c, s, 12, true);
        b.setTextColor(dark(c) ? lighten(color) : color);
        int ph = dp(c, 9), pv = dp(c, 3);
        b.setPadding(ph, pv, ph, pv);
        b.setBackground(round(c, tint(color, dark(c) ? 0x3A : 0x1C), 20));
        b.setMaxLines(2);
        return b;
    }

    static int lighten(int color) {
        int r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;
        r = r + (255 - r) * 2 / 5;
        g = g + (255 - g) * 2 / 5;
        b = b + (255 - b) * 2 / 5;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    static int darken(int color) {
        int r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;
        return 0xFF000000 | ((r * 6 / 10) << 16) | ((g * 6 / 10) << 8) | (b * 6 / 10);
    }

    private static final int[] AVATAR = {BLUE, TEAL, PURPLE, ORANGE, GREEN, 0xFFDB2777, 0xFF0891B2};

    static TextView avatar(Context c, String name, float sizeDp) {
        String n = name == null ? "" : name.trim();
        StringBuilder ini = new StringBuilder();
        for (String part : n.split("\\s+")) {
            if (!part.isEmpty() && ini.length() < 2 && Character.isLetterOrDigit(part.charAt(0))) ini.append(Character.toUpperCase(part.charAt(0)));
        }
        TextView t = text(c, ini.length() == 0 ? "?" : ini.toString(), sizeDp * 0.38f, true);
        t.setTextColor(0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        t.setBackground(oval(AVATAR[(n.hashCode() & 0x7FFFFFFF) % AVATAR.length]));
        int s = dp(c, sizeDp);
        t.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        return t;
    }

    /** Rounded photo, or a car icon when there isn't one. */
    static View photo(Context c, String file, float wDp, float hDp) {
        int w = dp(c, wDp), h = dp(c, hDp);
        Bitmap bm = Fmt.empty(file) ? null : Photos.thumb(c, file, Math.max(w, h));
        if (bm == null) {
            FrameLayout f = new FrameLayout(c);
            f.setBackground(round(c, tint(BLUE, dark(c) ? 0x33 : 0x14), 12));
            float s = Math.min(wDp, hDp) * 0.5f;
            ImageView i = icon(c, R.drawable.ic_car, tint(accent(c), 0xB0), s);
            f.addView(i, new FrameLayout.LayoutParams(dp(c, s), dp(c, s), Gravity.CENTER));
            f.setLayoutParams(new LinearLayout.LayoutParams(w, h));
            return f;
        }
        ImageView i = new ImageView(c);
        i.setScaleType(ImageView.ScaleType.CENTER_CROP);
        i.setImageBitmap(bm);
        i.setBackground(round(c, 0xFF000000, 12));
        i.setClipToOutline(true);
        i.setLayoutParams(new LinearLayout.LayoutParams(w, h));
        return i;
    }

    // ---------- Dashboard tiles ----------

    /** A count tile like DealerCenter's dashboard. Screen readers and tests read "label count". */
    static View tile(Context c, String label, int count, int color, View.OnClickListener click) {
        return tile(c, label, count, color, 0, click);
    }

    static View tile(Context c, String label, int count, int color, int iconRes, View.OnClickListener click) {
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, 10);
        t.setPadding(p, p, p, dp(c, 12));
        t.setBackground(pressable(c, round(c, tint(color, dark(c) ? 0x26 : 0x12), 14), 14));
        if (iconRes != 0) t.addView(iconCircle(c, iconRes, dark(c) ? lighten(color) : color, 30));
        TextView n = text(c, String.valueOf(count), 24, true);
        n.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        n.setTextColor(count > 0 ? (dark(c) ? lighten(color) : color) : sub(c));
        n.setPadding(0, dp(c, 6), 0, 0);
        TextView l = text(c, label, 12, false);
        l.setTextColor(sub(c));
        l.setMaxLines(2);
        t.addView(n);
        t.addView(l);
        t.setContentDescription(label + " " + count);
        t.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        int m = dp(c, 4);
        lp.setMargins(m, m, m, m);
        t.setLayoutParams(lp);
        return t;
    }

    /** A tidy list row for the dashboard: icon, label, count, chevron. Screen readers and tests read "label count". */
    static View statRow(Context c, String label, int count, int color, int iconRes, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        int ph = dp(c, 4);
        r.setPadding(ph, dp(c, 10), ph, dp(c, 10));
        r.setBackground(pressable(c, new ColorDrawable(0x00000000), 12));
        int col = dark(c) ? lighten(color) : color;
        r.addView(iconCircle(c, iconRes, col, 34));
        TextView l = text(c, label, 16, false);
        l.setPadding(dp(c, 14), 0, dp(c, 8), 0);
        r.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView n = text(c, String.valueOf(count), 17, true);
        n.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        n.setTextColor(count > 0 ? col : sub(c));
        r.addView(n);
        r.addView(chevron(c));
        r.setContentDescription(label + " " + count);
        r.setOnClickListener(click);
        r.setLayoutParams(wide());
        return r;
    }

    /** A list row that opens a page: icon, label, a short note, chevron. */
    static View linkRow(Context c, String label, String note, int color, int iconRes, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        int ph = dp(c, 4);
        r.setPadding(ph, dp(c, 10), ph, dp(c, 10));
        r.setBackground(pressable(c, new ColorDrawable(0x00000000), 12));
        r.addView(iconCircle(c, iconRes, dark(c) ? lighten(color) : color, 34));
        LinearLayout tx = new LinearLayout(c);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(c, 14), 0, dp(c, 8), 0);
        tx.addView(text(c, label, 16, false));
        if (!Fmt.empty(note)) tx.addView(muted(c, note));
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r.addView(chevron(c));
        r.setContentDescription(label);
        r.setOnClickListener(click);
        r.setLayoutParams(wide());
        return r;
    }

    static ImageView chevron(Context c) {
        ImageView i = icon(c, R.drawable.ic_chevron, tint(sub(c), 0x99), 18);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c, 18), dp(c, 18));
        lp.leftMargin = dp(c, 6);
        i.setLayoutParams(lp);
        return i;
    }

    /** Hairline between rows inside a glass card, indented past the icon. */
    static View hairline(Context c, float indentDp) {
        View v = new View(c);
        v.setBackgroundColor(line(c));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 0.7f)));
        lp.leftMargin = dp(c, indentDp);
        v.setLayoutParams(lp);
        return v;
    }

    interface OnPick { void pick(int index); }

    /** iOS-style segmented control. Each segment reads "<label> segment" for screen readers and tests. */
    static LinearLayout segmented(Context c, String[] labels, int selected, final OnPick onPick) {
        LinearLayout s = new LinearLayout(c);
        s.setOrientation(LinearLayout.HORIZONTAL);
        int pad = dp(c, 3);
        s.setPadding(pad, pad, pad, pad);
        s.setBackground(round(c, dark(c) ? 0x33767680 : 0x1F767680, 12));
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean on = i == selected;
            TextView t = text(c, labels[i], 14, on);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setPadding(0, dp(c, 8), 0, dp(c, 8));
            if (on) {
                t.setBackground(round(c, dark(c) ? 0xFF5A5A63 : 0xFFFFFFFF, 10));
                t.setElevation(dp(c, 2));
            }
            t.setContentDescription(labels[i] + " segment");
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onPick.pick(idx);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            s.addView(t, lp);
        }
        LinearLayout.LayoutParams lp = wide();
        lp.bottomMargin = dp(c, 14);
        s.setLayoutParams(lp);
        return s;
    }

    /** Big bold page title, the way iOS apps head their main screens. */
    static TextView largeTitle(Context c, String s) {
        TextView t = text(c, s, 32, true);
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        t.setLetterSpacing(-0.01f);
        return t;
    }

    // ---------- Buttons ----------

    static Button button(Context c, String label, View.OnClickListener click) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(ink(c));
        b.setStateListAnimator(null);
        b.setMinHeight(dp(c, 46));
        b.setMinimumHeight(dp(c, 46));
        int ph = dp(c, 14);
        b.setPadding(ph, 0, ph, 0);
        b.setTextColor(accent(c));
        b.setBackground(pressable(c, glass(c, 14), 14));
        b.setOnClickListener(click);
        LinearLayout.LayoutParams lp = wide();
        lp.topMargin = dp(c, 8);
        b.setLayoutParams(lp);
        return b;
    }

    static Button primary(Context c, String label, View.OnClickListener click) {
        Button b = button(c, label, click);
        b.setTextColor(0xFFFFFFFF);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setBackground(pressable(c, round(c, accent(c), 14), 14));
        return b;
    }

    /** Outlined button with an icon to the left of its label. */
    static Button iconButton(Context c, String label, int iconRes, View.OnClickListener click) {
        Button b = button(c, label, click);
        Drawable d = c.getDrawable(iconRes);
        if (d != null) {
            d = d.mutate();
            d.setTint(accent(c));
            int s = dp(c, 18);
            d.setBounds(0, 0, s, s);
            b.setCompoundDrawables(d, null, null, null);
            b.setCompoundDrawablePadding(dp(c, 8));
        }
        return b;
    }

    /** A highlighted note. */
    static TextView callout(Context c, String s, int color) {
        TextView t = text(c, s, 13, false);
        t.setTextColor(dark(c) ? lighten(color) : darken(color));
        int p = dp(c, 12);
        t.setPadding(p, dp(c, 10), p, dp(c, 10));
        t.setBackground(round(c, tint(color, dark(c) ? 0x2E : 0x18), 12));
        t.setLineSpacing(0, 1.1f);
        LinearLayout.LayoutParams lp = wide();
        lp.topMargin = dp(c, 4);
        lp.bottomMargin = dp(c, 6);
        t.setLayoutParams(lp);
        return t;
    }

    // ---------- Bottom tabs ----------

    static final String TAB_HOME = "home", TAB_SETTINGS = "settings";

    /** Wraps a screen with the bottom tabs: Home, Inventory, Deals, Customers, Settings. */
    static LinearLayout withTabs(final Activity a, View content, final String current) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0x00000000);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        // A floating glass capsule, like iOS's tab bar.
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable barBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                dark(a) ? new int[]{0xE62A2A33, 0xE61C1C22} : new int[]{0xF7FFFFFF, 0xE6FFFFFF});
        barBg.setCornerRadius(dp(a, 30));
        barBg.setStroke(Math.max(1, dp(a, 1)), dark(a) ? 0x33FFFFFF : 0x141C1C3C);
        bar.setBackground(barBg);
        bar.setElevation(dp(a, 6));
        bar.setPadding(dp(a, 6), dp(a, 6), dp(a, 6), dp(a, 6));
        String[][] tabs = {
                {TAB_HOME, "Home"}, {"vehicles", "Inventory"}, {"deals", "Deals"}, {"customers", "Customers"}, {TAB_SETTINGS, "Settings"}};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_car, R.drawable.ic_deal, R.drawable.ic_person, R.drawable.ic_settings};
        for (int i = 0; i < tabs.length; i++) {
            final String key = tabs[i][0];
            boolean on = key.equals(current);
            int color = on ? accent(a) : sub(a);
            LinearLayout t = new LinearLayout(a);
            t.setOrientation(LinearLayout.VERTICAL);
            t.setGravity(Gravity.CENTER_HORIZONTAL);
            t.setPadding(0, dp(a, 4), 0, dp(a, 2));
            t.setBackground(pressable(a, new ColorDrawable(0x00000000), 12));
            FrameLayout pill = new FrameLayout(a);
            if (on) pill.setBackground(round(a, tint(accent(a), dark(a) ? 0x38 : 0x1C), 14));
            ImageView ic = icon(a, icons[i], color, 22);
            pill.addView(ic, new FrameLayout.LayoutParams(dp(a, 22), dp(a, 22), Gravity.CENTER));
            t.addView(pill, new LinearLayout.LayoutParams(dp(a, 52), dp(a, 28)));
            TextView l = text(a, tabs[i][1], 11, on);
            l.setTextColor(color);
            l.setPadding(0, dp(a, 2), 0, 0);
            l.setGravity(Gravity.CENTER);
            l.setSingleLine(true);
            t.addView(l, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            t.setContentDescription(tabs[i][1] + " tab");
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    goTab(a, key, current);
                }
            });
            bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMargins(dp(a, 14), dp(a, 4), dp(a, 14), dp(a, 10));
        root.addView(bar, blp);
        return root;
    }

    /** Opens a web address in the phone's browser. */
    static void openUrl(Context c, String url) {
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        } catch (Exception e) {
            android.widget.Toast.makeText(c, "No browser found to open " + url, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    static void goTab(Activity a, String key, String current) {
        if (key.equals(current)) return;
        if (TAB_SETTINGS.equals(key)) {
            a.startActivity(new Intent(a, SettingsActivity.class));
            return;
        }
        Intent i;
        if (TAB_HOME.equals(key)) {
            i = new Intent(a, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        } else {
            i = new Intent(a, ListActivity.class).putExtra("mode", key);
        }
        a.startActivity(i);
        a.overridePendingTransition(0, 0);
        if (!(a instanceof MainActivity)) {
            a.finish();
            a.overridePendingTransition(0, 0);
        }
    }

    // ---------- Form fields ----------

    static final int TEXT = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS;
    static final int PLAIN = InputType.TYPE_CLASS_TEXT;
    static final int CAPS = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
    static final int MONEY = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
    static final int NUMBER = InputType.TYPE_CLASS_NUMBER;
    static final int PHONE = InputType.TYPE_CLASS_PHONE;
    static final int EMAIL = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
    static final int MULTI = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;

    private static void addToParent(ViewGroup parent, View box) {
        boolean horizontal = parent instanceof LinearLayout && ((LinearLayout) parent).getOrientation() == LinearLayout.HORIZONTAL;
        parent.addView(box, horizontal ? weight(1) : wide());
    }

    private static TextView fieldLabel(Context c, String label) {
        TextView l = text(c, label, 12, true);
        l.setTextColor(sub(c));
        l.setPadding(dp(c, 2), 0, 0, dp(c, 4));
        return l;
    }

    static void styleInput(Context c, EditText e) {
        e.setTextColor(ink(c));
        e.setHintTextColor(tint(sub(c), 0x99));
        e.setTextSize(15);
        e.setBackground(outlined(c, fieldBg(c), line(c), 12));
        int ph = dp(c, 12), pv = dp(c, 11);
        e.setPadding(ph, pv, ph, pv);
    }

    /** Label above an input. Returns the input. */
    static EditText field(ViewGroup parent, String label, String value, int type) {
        Context c = parent.getContext();
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(c, 10), 0, 0);
        EditText e = new EditText(c);
        e.setInputType(type);
        e.setText(value == null ? "" : value);
        e.setHint(label);
        e.setContentDescription(label);
        styleInput(c, e);
        if (type == MULTI) {
            e.setMinLines(2);
            e.setGravity(Gravity.TOP | Gravity.START);
        } else {
            e.setSingleLine(true);
        }
        box.addView(fieldLabel(c, label));
        box.addView(e);
        addToParent(parent, box);
        return e;
    }

    static String money(double v) {
        return v == 0 ? "" : Fmt.num(v);
    }

    /** Date field that opens a calendar on tap. Stores yyyy-MM-dd. */
    static EditText dateField(final ViewGroup parent, String label, String value) {
        final EditText e = field(parent, label, value, InputType.TYPE_NULL);
        e.setFocusable(false);
        e.setHint("Tap to pick");
        Context c = parent.getContext();
        Drawable d = c.getDrawable(R.drawable.ic_calendar);
        if (d != null) {
            d = d.mutate();
            d.setTint(sub(c));
            int s = dp(c, 18);
            d.setBounds(0, 0, s, s);
            e.setCompoundDrawables(null, null, d, null);
        }
        e.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Calendar cal = Calendar.getInstance();
                Date d = Fmt.parseIso(e.getText().toString());
                if (d != null) cal.setTime(d);
                DatePickerDialog dlg = new DatePickerDialog(parent.getContext(), new DatePickerDialog.OnDateSetListener() {
                    @Override
                    public void onDateSet(android.widget.DatePicker view, int y, int m, int day) {
                        e.setText(String.format(java.util.Locale.US, "%04d-%02d-%02d", y, m + 1, day));
                    }
                }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));
                dlg.setButton(DatePickerDialog.BUTTON_NEUTRAL, "Clear", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d2, int which) {
                        e.setText("");
                    }
                });
                dlg.show();
            }
        });
        return e;
    }

    static Spinner choice(ViewGroup parent, String label, String[] labels, int selected) {
        Context c = parent.getContext();
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(c, 10), 0, 0);
        box.addView(fieldLabel(c, label));
        FrameLayout frame = new FrameLayout(c);
        frame.setBackground(outlined(c, fieldBg(c), line(c), 10));
        Spinner s = new Spinner(c);
        ArrayAdapter<String> a = new ArrayAdapter<>(c, android.R.layout.simple_spinner_item, labels);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        s.setSelection(Math.max(0, selected));
        s.setContentDescription(label);
        frame.addView(s, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 46)));
        box.addView(frame);
        addToParent(parent, box);
        return s;
    }

    static int indexOf(String[] keys, String key) {
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(key)) return i;
        return 0;
    }

    /** The picked value, or the record's own value when the choice wasn't changed (it may be one this app doesn't list). */
    static String picked(Spinner s, String[] keys, String was) {
        int i = s.getSelectedItemPosition();
        return was != null && i == indexOf(keys, was) ? was : keys[i];
    }

    /** False, with a message, when a connected dealership leaves this to managers. */
    static boolean managerOnly(Activity a, String what) {
        if (Sync.manager()) return true;
        new AlertDialog.Builder(a).setMessage(what + " Ask the owner or a manager.").setPositiveButton("OK", null).show();
        return false;
    }

    static String str(EditText e) {
        return e.getText().toString().trim();
    }

    static double num(EditText e) {
        return Fmt.parse(e.getText().toString());
    }

    /** Asks before saving something that looks like a mistake. go runs at once when there's nothing to ask. */
    static void okWith(Activity a, java.util.List<String> warnings, final Runnable go) {
        if (warnings.isEmpty()) {
            go.run();
            return;
        }
        StringBuilder b = new StringBuilder();
        for (String w : warnings) b.append(b.length() > 0 ? "\n\n" : "").append(w);
        new AlertDialog.Builder(a).setTitle("Check before saving").setMessage(b.toString())
                .setPositiveButton("Save anyway", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        go.run();
                    }
                })
                .setNegativeButton("Go back", null).show();
    }

    // ---------- Scanning (on the phone, Google ML Kit) ----------

    static void scan(Activity a, int request, String mode, String prompt) {
        Intent i = new Intent(a, ScanActivity.class);
        i.putExtra(ScanActivity.EXTRA_MODE, mode);
        i.putExtra(ScanActivity.EXTRA_PROMPT, prompt);
        a.startActivityForResult(i, request);
    }

    static String scanResult(Intent data) {
        return data == null ? null : data.getStringExtra(ScanActivity.RESULT);
    }

    // ---------- Labels ----------

    static final String[] VEHICLE_STATUS = {"available", "pending", "sold"};
    static final String[] VEHICLE_STATUS_L = {"Available", "Pending deal", "Sold"};
    static final String[] TITLE = {"in_hand", "missing", "at_dmv"};
    static final String[] TITLE_L = {"Title in hand", "Title missing", "Title at DMV / in process"};
    static final String[] CUST_STATUS = {"lead", "active", "sold", "lost"};
    static final String[] CUST_STATUS_L = {"Lead", "Working", "Sold", "Lost"};
    static final String[] DEAL_TYPE = {"cash", "bhph", "finance", "wholesale"};
    static final String[] DEAL_TYPE_L = {"Cash", "BHPH (in-house)", "Outside finance", "Wholesale"};
    static final String[] STAGE = {"pending", "needs_financing", "in_transit", "sold", "cancelled"};
    static final String[] STAGE_L = {"Pending", "Sold, needs financing", "Contract in transit", "Sold / funded", "Dead deal"};
    static final String[] WARRANTY = {"as_is", "implied"};
    static final String[] WARRANTY_L = {"As is, no dealer warranty", "Implied warranties only"};
    // The same lists as web/js/logic.js
    static final String[] SALE_TYPE = {"", "retail", "wholesale", "both"};
    static final String[] SALE_TYPE_L = {"Not set", "Retail", "Wholesale", "Retail or wholesale"};
    static final String[] CONDITION = {"", "excellent", "good", "fair", "rough"};
    static final String[] CONDITION_L = {"Not set", "Excellent", "Good", "Fair", "Rough"};
    static final String[] INSPECTION = {"", "passed", "needed", "na"};
    static final String[] INSPECTION_L = {"Not checked", "Passed", "Needs inspection", "Not required"};
    static final String[] SOURCE = {"", "auction", "trade", "street", "dealer", "repo", "other"};
    static final String[] SOURCE_L = {"Not set", "Auction", "Trade-in", "Bought from a person", "From a dealer", "Repossession", "Other"};
    static final String[] CUST_TYPE = {"", "individual", "business"};
    static final String[] CUST_TYPE_L = {"Not set", "Individual", "Business"};
    static final String[] ID_TYPE = {"", "dl", "passport", "military", "other"};
    static final String[] ID_TYPE_L = {"Not set", "Driver license / state ID", "Passport", "U.S. military ID", "Other ID"};
    static final String[] RES_TYPE = {"", "own", "rent", "other"};
    static final String[] RES_TYPE_L = {"Not set", "Owns", "Rents", "Other"};
    static final String[] RES_PRINT = {"", "Owns", "Rents", "Other"};
    static final String[] PAY_PERIOD = {"", "weekly", "biweekly", "semimonthly", "monthly", "yearly"};
    static final String[] PAY_PERIOD_L = {"Not set", "Weekly", "Bi-weekly", "Semi-monthly", "Monthly", "Yearly"};
    static final String[] PAY_PRINT = {"", "Weekly", "Bi-weekly", "Semi-monthly", "Monthly", "Yearly"};
    static final String[] LEAD_TYPE = {"", "walk_in", "phone", "internet", "referral", "repeat"};
    static final String[] LEAD_TYPE_L = {"Not set", "Walk-in", "Phone", "Internet", "Referral", "Repeat customer"};
    static final String[] TITLE_WORK = {"", "waiting", "sent", "done"};
    static final String[] TITLE_WORK_L = {"Not started", "Waiting on title", "Sent to county", "Title issued"};
    static final String[] TAX_STATUS = {"", "deferred", "out_of_state", "resale"};
    static final String[] TAX_STATUS_L = {"Paid to the county with the title", "In-house: paid to the Comptroller as payments come in", "Exempt: leaving Texas (Form 14-312)",
            "Exempt: resale to a dealer (Form 14-313)"};
    static final String[] VIT_TYPE = {"", "MV", "FL", "DL", "SS"};
    static final String[] VIT_TYPE_L = {"Work it out from the deal", "Motor vehicle inventory", "Fleet (5 or more to one buyer in the year)", "Sale to a dealer",
            "Subsequent sale (dealer-financed again in the same year)"};
    static final String[] BRAND = {"", "rebuilt", "salvage", "flood"};
    static final String[] BRAND_L = {"Clean (no brand)", "Rebuilt salvage", "Salvage", "Flood damage"};

    static String label(String[] keys, String[] labels, String key) {
        return labels[indexOf(keys, key)];
    }

    static int stageColor(String stage) {
        if ("sold".equals(stage)) return GREEN;
        if ("in_transit".equals(stage)) return PURPLE;
        if ("needs_financing".equals(stage)) return ORANGE;
        if ("cancelled".equals(stage)) return GRAY;
        return BLUE;
    }
}
