package com.alzu.dealer;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A page of the Dealer Desk website, carried inside the app and working on the phone's own records: taxes, money
 * received, the paperwork check, team and the rest. The page can open nothing from the internet; see Site for what it
 * may read and save.
 */
public class WebActivity extends Activity implements Sync.Listener {
    /** Set aside by Google for files inside an app, so it never belongs to a real site. */
    private static final String HOST = "appassets.androidplatform.net";
    private static final int REQ_FILE = 71;
    private static final String MISSING = "This page needs Android's web view, and it isn't answering. Update \"Android System WebView\" and Chrome in the Play Store, then open this page again. Your records are safe.";

    private WebView web;
    private TextView wait;
    private Site site;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService online = Executors.newSingleThreadExecutor();
    private byte[] file;
    private volatile boolean shown;

    static void open(Context c, String page) {
        c.startActivity(intent(c, page));
    }

    static Intent intent(Context c, String page) {
        return new Intent(c, WebActivity.class).putExtra("page", page);
    }

    /** A page about one of this phone's records, for example money and a deal. */
    static void open(Context c, String page, String table, long id) {
        open(c, page + "/" + new Site(c).name(table, id));
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.setup(this);
        setTitle("Dealer Desk");
        site = new Site(this);
        FrameLayout box = new FrameLayout(this);
        wait = Ui.muted(this, "Opening…");
        wait.setGravity(Gravity.CENTER);
        int p = Ui.dp(this, 24);
        wait.setPadding(p, p, p, p);
        try {
            web = new WebView(this);
        } catch (RuntimeException e) {
            // Android is updating its web part, or it is turned off.
            wait.setText(MISSING);
            box.addView(wait);
            setContentView(box);
            return;
        }
        web.setVisibility(View.INVISIBLE);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setGeolocationEnabled(false);
        s.setSupportMultipleWindows(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.addJavascriptInterface(new Bridge(), "PhoneApp");
        web.setWebViewClient(new Pages());
        web.setWebChromeClient(new Asks());
        box.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        box.addView(wait, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(box);
        String page = getIntent().getStringExtra("page");
        if (page == null || !page.matches("[A-Za-z0-9/_-]+")) page = "taxes";
        web.loadUrl("https://" + HOST + "/index.html#/" + page);
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!shown) wait.setText(MISSING);
            }
        }, 20000);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Sync.listen(this);
        Sync.money();
        if (web != null) {
            web.onResume();
            js("window.__phoneChanged && __phoneChanged()"); // something may have been changed on another screen
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        Sync.unlisten(this);
        if (web != null) web.onPause();
    }

    @Override
    protected void onDestroy() {
        online.shutdown();
        main.removeCallbacksAndMessages(null);
        if (web != null) {
            ((ViewGroup) web.getParent()).removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    @Override
    public void synced(boolean records) {
        if (records) js("window.__phoneChanged && __phoneChanged()");
    }

    @Override
    public void onBackPressed() {
        if (web == null) {
            finish();
            return;
        }
        web.evaluateJavascript("!!(window.__phoneBack && __phoneBack())", new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String did) {
                if ("true".equals(did) || web == null) return;
                if (web.canGoBack()) web.goBack();
                else finish();
            }
        });
    }

    @Override
    public boolean onOptionsItemSelected(android.view.MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void js(String code) {
        if (web != null) web.evaluateJavascript(code, null);
    }

    // ---------- What the page can ask the app ----------

    private final class Bridge {
        @JavascriptInterface
        public String session() { return site.session(); }

        @JavascriptInterface
        public String dealer() { return site.dealer(); }

        @JavascriptInterface
        public String saveDealer(String json) { return site.saveDealer(json); }

        @JavascriptInterface
        public String rows(String table) { return site.rows(table); }

        @JavascriptInterface
        public String save(String table, String id, String mode, String json) { return site.save(table, id, mode, json); }

        @JavascriptInterface
        public String newId() { return Cloud.newId(); }

        @JavascriptInterface
        public void remote(final String id, final String json) {
            online.execute(new Runnable() {
                @Override
                public void run() {
                    final String answer = site.remote(json);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            js("__phoneDone(" + JSONObject.quote(id) + "," + safe(answer) + ")");
                        }
                    });
                }
            });
        }

        @JavascriptInterface
        public void open(final String kind, final String id) {
            final long row = "deal".equals(kind) ? site.find("deals", id) : 0;
            if (row > 0) main.post(new Runnable() {
                @Override
                public void run() {
                    startActivity(new Intent(WebActivity.this, DealActivity.class).putExtra("id", row));
                }
            });
        }

        @JavascriptInterface
        public void title(final String t) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    setTitle(t);
                }
            });
        }

        @JavascriptInterface
        public void shown() {
            if (shown) return;
            shown = true;
            main.post(new Runnable() {
                @Override
                public void run() {
                    wait.setVisibility(View.GONE);
                    if (web != null) web.setVisibility(View.VISIBLE);
                }
            });
        }

        @JavascriptInterface
        public void close() {
            main.post(new Runnable() {
                @Override
                public void run() {
                    finish();
                }
            });
        }

        @JavascriptInterface
        public void copy(final String text) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    ClipboardManager m = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (m != null) m.setPrimaryClip(ClipData.newPlainText("Dealer Desk", text));
                }
            });
        }

        @JavascriptInterface
        public void print(final String title) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    PrintManager pm = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                    if (pm == null || web == null) {
                        Toast.makeText(WebActivity.this, "Printing isn't available on this phone", Toast.LENGTH_LONG).show();
                        return;
                    }
                    String name = Fmt.empty(title) ? "Dealer Desk" : title.replaceAll("[^A-Za-z0-9 #._-]", " ").replaceAll(" +", " ").trim();
                    pm.print(name, web.createPrintDocumentAdapter(name), new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.NA_LETTER)
                            .setMinMargins(PrintAttributes.Margins.NO_MARGINS).build());
                }
            });
        }

        @JavascriptInterface
        public void file(final String name, final String type, final String data) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    file = Base64.decode(data, Base64.DEFAULT);
                    try {
                        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type).putExtra(Intent.EXTRA_TITLE, name), REQ_FILE);
                    } catch (RuntimeException e) {
                        Toast.makeText(WebActivity.this, "No app on this phone can save files", Toast.LENGTH_LONG).show();
                    }
                }
            });
        }
    }

    /** JSON is almost JavaScript: two line marks are allowed in one and not in the other. */
    private static String safe(String json) {
        return json.replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_FILE || res != RESULT_OK || data == null || data.getData() == null || file == null) return;
        try {
            OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt");
            if (out == null) throw new IOException("couldn't open the file");
            try {
                out.write(file);
            } finally {
                out.close();
            }
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't save it: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
        file = null;
    }

    // ---------- The page's files ----------

    private final class Pages extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            Uri u = r.getUrl();
            if ("blob".equals(u.getScheme()) || "data".equals(u.getScheme())) return null;
            InputStream in = HOST.equals(u.getHost()) ? asset(WebActivity.this, Fmt.nz(u.getPath())) : null;
            Map<String, String> h = new HashMap<>();
            h.put("Cache-Control", "no-store");
            if (in == null) return new WebResourceResponse("text/plain", "utf-8", 404, "Not found", h, new ByteArrayInputStream(new byte[0]));
            return new WebResourceResponse(type(u.getPath()), "utf-8", 200, "OK", h, in);
        }

        /** The page never leaves the app. Links to other places open in the app they belong to. */
        @Override
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            Uri u = r.getUrl();
            if (HOST.equals(u.getHost())) return false;
            String s = Fmt.nz(u.getScheme());
            if (s.equals("https") || s.equals("http") || s.equals("sms") || s.equals("mailto") || s.equals("tel")) {
                try {
                    startActivity(new Intent(s.equals("sms") || s.equals("mailto") ? Intent.ACTION_SENDTO : Intent.ACTION_VIEW, u));
                } catch (RuntimeException e) {
                    Toast.makeText(WebActivity.this, "No app on this phone can open that", Toast.LENGTH_LONG).show();
                }
            }
            return true;
        }

        @Override
        public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            if (web != null) {
                ((ViewGroup) web.getParent()).removeView(web);
                web.destroy();
                web = null;
            }
            finish();
            return true;
        }
    }

    /** One of the page's files, or null. js/fb.js is the phone's own version; everything else is the website's. */
    static InputStream asset(Context c, String path) {
        try {
            if (path.contains("..")) return null;
            if (path.startsWith("/photo/")) {
                String n = path.substring(7);
                File f = Photos.safeName(n) ? Photos.file(c, n) : null;
                return f == null || !f.exists() ? null : new FileInputStream(f);
            }
            if (path.equals("/js/fb.js")) return c.getAssets().open("phone/fb.js");
            if (path.startsWith("/phone/")) return c.getAssets().open(path.substring(1));
            return c.getAssets().open("web" + path);
        } catch (IOException e) {
            return null;
        }
    }

    static String type(String path) {
        String[][] all = {{".html", "text/html"}, {".js", "text/javascript"}, {".css", "text/css"}, {".json", "application/json"}, {".png", "image/png"}, {".jpg", "image/jpeg"},
                {".svg", "image/svg+xml"}, {".woff2", "font/woff2"}, {".ttf", "font/ttf"}};
        String p = Fmt.nz(path).toLowerCase(Locale.US);
        for (String[] t : all) if (p.endsWith(t[0])) return t[1];
        return "application/octet-stream";
    }

    // ---------- Questions the page asks ----------

    private final class Asks extends WebChromeClient {
        private void ask(String text, final EditText in, final JsResult r, boolean no) {
            if (isFinishing()) {
                r.cancel();
                return;
            }
            AlertDialog.Builder b = new AlertDialog.Builder(WebActivity.this).setMessage(text).setPositiveButton("OK", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int w) {
                    if (in != null) ((JsPromptResult) r).confirm(in.getText().toString());
                    else r.confirm();
                }
            }).setOnCancelListener(new DialogInterface.OnCancelListener() {
                @Override
                public void onCancel(DialogInterface d) {
                    r.cancel();
                }
            });
            if (no) b.setNegativeButton("Cancel", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int w) {
                    r.cancel();
                }
            });
            if (in != null) b.setView(in);
            b.show();
        }

        @Override
        public boolean onJsAlert(WebView v, String url, String text, JsResult r) {
            ask(text, null, r, false);
            return true;
        }

        @Override
        public boolean onJsConfirm(WebView v, String url, String text, JsResult r) {
            ask(text, null, r, true);
            return true;
        }

        @Override
        public boolean onJsPrompt(WebView v, String url, String text, String was, JsPromptResult r) {
            EditText e = new EditText(WebActivity.this);
            e.setText(was);
            e.setContentDescription(text);
            ask(text, e, r, true);
            return true;
        }

        @Override
        public boolean onJsBeforeUnload(WebView v, String url, String text, JsResult r) {
            r.confirm();
            return true;
        }
    }
}
