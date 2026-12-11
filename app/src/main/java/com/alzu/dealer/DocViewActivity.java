package com.alzu.dealer;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import android.view.Menu;
import android.view.MenuItem;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Shows a PDF the app made, with Print and Share. */
public class DocViewActivity extends Activity {

    static final String AUTHORITY = "com.alzu.dealer.files";

    private File file;
    private String name;

    static void open(Context c, File f, String title) {
        c.startActivity(new Intent(c, DocViewActivity.class).putExtra("path", f.getAbsolutePath()).putExtra("title", title));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.setup(this);
        String path = getIntent().getStringExtra("path");
        name = getIntent().getStringExtra("title");
        if (name == null) name = "Document";
        setTitle(name);
        // Only files this app wrote to its own docs folder.
        File f = path == null ? null : new File(path);
        try {
            if (f == null || !f.getCanonicalPath().startsWith(Docs.dir(this).getCanonicalPath() + File.separator) || !f.exists()) {
                finish();
                return;
            }
        } catch (Exception e) {
            finish();
            return;
        }
        file = f;

        LinearLayout page = Ui.page(this);
        page.addView(Ui.callout(this, "Check every page before anyone signs. Signature lines are blank on purpose, and contract wording should be checked by your attorney or lender.", Ui.ORANGE));
        int pages = 0;
        try {
            ParcelFileDescriptor pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
            PdfRenderer r = new PdfRenderer(pfd);
            pages = r.getPageCount();
            int width = Math.min(getResources().getDisplayMetrics().widthPixels, 1600);
            for (int i = 0; i < pages; i++) {
                PdfRenderer.Page pg = r.openPage(i);
                int w = width;
                int h = (int) ((long) w * pg.getHeight() / pg.getWidth());
                Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                bm.eraseColor(Color.WHITE);
                pg.render(bm, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                pg.close();
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(bm);
                iv.setAdjustViewBounds(true);
                iv.setContentDescription("Page " + (i + 1));
                iv.setBackgroundColor(Color.WHITE);
                iv.setElevation(Ui.dp(this, 2));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = Ui.dp(this, 10);
                page.addView(iv, lp);
            }
            r.close();
            pfd.close();
        } catch (Exception e) {
            page.addView(Ui.muted(this, "Couldn't show the PDF here. Use Share or Open in another app."));
        }
        TextView count = Ui.muted(this, pages + (pages == 1 ? " page" : " pages") + "  ·  " + file.getName());
        count.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), 0, 0);
        page.addView(count);
        setContentView(Ui.scroll(this, page));
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        MenuItem print = menu.add(0, 1, 0, "Print");
        print.setIcon(tinted(R.drawable.ic_print));
        print.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        MenuItem share = menu.add(0, 2, 0, "Share");
        share.setIcon(tinted(R.drawable.ic_share));
        share.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        menu.add(0, 3, 0, "Open in another app");
        return true;
    }

    private android.graphics.drawable.Drawable tinted(int res) {
        android.graphics.drawable.Drawable d = getDrawable(res);
        if (d != null) {
            d = d.mutate();
            d.setTint(Ui.ink(this));
        }
        return d;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (file == null) return super.onOptionsItemSelected(item);
        try {
            switch (item.getItemId()) {
                case 1:
                    print();
                    return true;
                case 2: {
                    Uri uri = FileProvider.getUriForFile(this, AUTHORITY, file);
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("application/pdf");
                    send.putExtra(Intent.EXTRA_STREAM, uri);
                    send.putExtra(Intent.EXTRA_SUBJECT, name);
                    send.setClipData(ClipData.newRawUri(name, uri));
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(send, "Share " + name));
                    return true;
                }
                case 3: {
                    Uri uri = FileProvider.getUriForFile(this, AUTHORITY, file);
                    Intent view = new Intent(Intent.ACTION_VIEW);
                    view.setDataAndType(uri, "application/pdf");
                    view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(view, "Open with"));
                    return true;
                }
            }
        } catch (Exception e) {
            Toast.makeText(this, "No app on this phone can do that: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void print() {
        PrintManager pm = (PrintManager) getSystemService(Context.PRINT_SERVICE);
        if (pm == null) {
            Toast.makeText(this, "Printing isn't available on this phone", Toast.LENGTH_LONG).show();
            return;
        }
        final File f = file;
        final String jobName = name;
        pm.print(jobName, new PrintDocumentAdapter() {
            @Override
            public void onLayout(PrintAttributes oldA, PrintAttributes newA, CancellationSignal cancel, LayoutResultCallback cb, Bundle extras) {
                if (cancel.isCanceled()) {
                    cb.onLayoutCancelled();
                    return;
                }
                cb.onLayoutFinished(new PrintDocumentInfo.Builder(jobName.replaceAll("[^A-Za-z0-9 #._-]", "") + ".pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true);
            }

            @Override
            public void onWrite(PageRange[] ranges, ParcelFileDescriptor dest, CancellationSignal cancel, WriteResultCallback cb) {
                InputStream in = null;
                OutputStream out = null;
                try {
                    in = new FileInputStream(f);
                    out = new FileOutputStream(dest.getFileDescriptor());
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    cb.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
                } catch (Exception e) {
                    cb.onWriteFailed(e.getMessage());
                } finally {
                    try {
                        if (in != null) in.close();
                        if (out != null) out.close();
                    } catch (Exception ignored) {
                    }
                }
            }
        }, new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.NA_LETTER).build());
    }
}
