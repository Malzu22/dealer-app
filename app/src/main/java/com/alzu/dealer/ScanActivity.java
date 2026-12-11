package com.alzu.dealer;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.Image;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Bundle;
import android.util.Size;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.FocusMeteringAction;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.MeteringPoint;
import androidx.camera.core.Preview;
import androidx.camera.core.ZoomState;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.android.gms.tasks.Tasks;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Live scanner, all on the phone with Google ML Kit (free, no account, nothing sent anywhere).
 * VIN mode reads the VIN barcode and also the printed VIN itself (letters and digits),
 * and only accepts a VIN whose check digit is right. License mode reads the PDF417 barcode.
 */
public class ScanActivity extends ComponentActivity {
    static final String EXTRA_MODE = "mode";
    static final String EXTRA_PROMPT = "prompt";
    static final String MODE_VIN = "vin";
    static final String MODE_LICENSE = "license";
    static final String RESULT = "SCAN_RESULT";
    private static final int REQ_CAMERA = 7;
    private static final int REQ_PICK = 8;

    private boolean vinMode;
    private PreviewView preview;
    private TextView status;
    private TextView light;
    private Camera camera;
    private boolean torchOn;
    private ExecutorService exec;
    private BarcodeScanner barcodes;
    private TextRecognizer text;
    private volatile boolean done;
    private String lastRead;
    private int sameReads;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        vinMode = !MODE_LICENSE.equals(getIntent().getStringExtra(EXTRA_MODE));
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        exec = Executors.newSingleThreadExecutor();
        barcodes = BarcodeScanning.getClient(new BarcodeScannerOptions.Builder()
                .setBarcodeFormats(vinMode
                        ? Barcode.FORMAT_CODE_39 | Barcode.FORMAT_CODE_128 | Barcode.FORMAT_DATA_MATRIX | Barcode.FORMAT_QR_CODE
                        : Barcode.FORMAT_PDF417)
                .build());
        if (vinMode) text = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        preview = new PreviewView(this);
        preview.setScaleType(PreviewView.ScaleType.FILL_CENTER);
        root.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        root.addView(new Frame(this), new FrameLayout.LayoutParams(-1, -1));

        // Top: title and close
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(this, 16);
        top.setPadding(p, Ui.dp(this, 36), p, p);
        TextView title = label(vinMode ? "Scan VIN" : "Scan driver license", 20, true);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView close = pill("Close");
        close.setContentDescription("Close scanner");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(close);
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // Bottom: what to point at, what it's doing, and buttons
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setGravity(Gravity.CENTER_HORIZONTAL);
        bottom.setPadding(p, p, p, Ui.dp(this, 32));
        String prompt = getIntent().getStringExtra(EXTRA_PROMPT);
        TextView hint = label(prompt != null ? prompt : vinMode
                ? "Point at the VIN barcode or the printed VIN"
                : "Point at the wide barcode on the back of the license", 16, true);
        hint.setGravity(Gravity.CENTER);
        bottom.addView(hint);
        status = label(vinMode ? "Reads the barcode or the letters and numbers. Tap to focus, pinch to zoom."
                : "Hold the license flat and fill the box. Tap to focus.", 14, false);
        status.setGravity(Gravity.CENTER);
        status.setAlpha(0.85f);
        status.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 14));
        bottom.addView(status);
        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER);
        light = pill("Light");
        light.setContentDescription("Flashlight");
        light.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (camera == null) return;
                torchOn = !torchOn;
                camera.getCameraControl().enableTorch(torchOn);
                light.setText(torchOn ? "Light off" : "Light");
            }
        });
        buttons.addView(light);
        TextView photo = pill("Scan a photo");
        photo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.setType("image/*");
                i.addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(Intent.createChooser(i, "Pick a photo"), REQ_PICK);
            }
        });
        buttons.addView(photo);
        TextView type = pill("Type it");
        type.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        buttons.addView(type);
        bottom.addView(buttons);
        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(root);

        final ScaleGestureDetector pinch = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                if (camera == null) return false;
                ZoomState z = camera.getCameraInfo().getZoomState().getValue();
                if (z == null) return false;
                float r = Math.max(z.getMinZoomRatio(), Math.min(z.getMaxZoomRatio(), z.getZoomRatio() * d.getScaleFactor()));
                camera.getCameraControl().setZoomRatio(r);
                return true;
            }
        });
        preview.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                pinch.onTouchEvent(e);
                if (e.getActionMasked() == MotionEvent.ACTION_UP && !pinch.isInProgress() && camera != null) {
                    MeteringPoint pt = preview.getMeteringPointFactory().createPoint(e.getX(), e.getY());
                    camera.getCameraControl().startFocusAndMetering(new FocusMeteringAction.Builder(pt).build());
                    v.performClick();
                }
                return true;
            }
        });

        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req != REQ_CAMERA) return;
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) startCamera();
        else status.setText("The camera is off for Dealer Desk. You can scan a photo or type it.");
    }

    private void startCamera() {
        final ListenableFuture<ProcessCameraProvider> f = ProcessCameraProvider.getInstance(this);
        f.addListener(new Runnable() {
            @Override
            public void run() {
                try {
                    bind(f.get());
                } catch (Exception e) {
                    status.setText("Couldn't open the camera. You can scan a photo or type it.");
                }
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void bind(ProcessCameraProvider provider) {
        Preview pv = new Preview.Builder().build();
        pv.setSurfaceProvider(preview.getSurfaceProvider());
        // Full HD frames so the small printed VIN is sharp enough to read.
        ResolutionSelector rs = new ResolutionSelector.Builder()
                .setResolutionStrategy(new ResolutionStrategy(new Size(1920, 1080),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                .build();
        ImageAnalysis analysis = new ImageAnalysis.Builder()
                .setResolutionSelector(rs)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build();
        analysis.setAnalyzer(exec, new ImageAnalysis.Analyzer() {
            @Override
            public void analyze(ImageProxy img) {
                onFrame(img);
            }
        });
        provider.unbindAll();
        camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, pv, analysis);
        light.setVisibility(camera.getCameraInfo().hasFlashUnit() ? View.VISIBLE : View.GONE);
    }

    @androidx.camera.core.ExperimentalGetImage
    private void onFrame(ImageProxy img) {
        try {
            if (done) return;
            Image m = img.getImage();
            if (m == null) return;
            read(InputImage.fromMediaImage(m, img.getImageInfo().getRotationDegrees()), false);
        } catch (Exception ignored) {
            // A frame that can't be read is skipped; the next one comes a moment later.
        } finally {
            img.close();
        }
    }

    /** Runs on the scanner thread. A photo only needs one good read; live video needs two the same. */
    private void read(InputImage in, boolean photo) throws Exception {
        List<Barcode> bs = Tasks.await(barcodes.process(in));
        String found = vinMode ? vinFromBarcodes(bs) : licenseFromBarcodes(bs);
        if (found != null) {
            done(found);
            return;
        }
        if (!vinMode && !bs.isEmpty() && !photo) {
            say("That barcode isn't the license barcode. Try the wide one on the back.");
        }
        if (text == null) {
            if (photo) say("No license barcode found in that photo.");
            return;
        }
        Text t = Tasks.await(text.process(in));
        String vin = VinText.find(lines(t));
        if (vin == null) {
            if (photo) say("No VIN found in that photo. Try a closer, sharper one.");
            return;
        }
        if (photo) {
            done(vin);
            return;
        }
        if (vin.equals(lastRead)) sameReads++;
        else {
            lastRead = vin;
            sameReads = 1;
        }
        if (sameReads >= 2) done(vin);
        else say("Reading " + vin + "…");
    }

    static List<String> lines(Text t) {
        List<String> out = new ArrayList<>();
        if (t == null) return out;
        for (Text.TextBlock b : t.getTextBlocks()) {
            for (Text.Line l : b.getLines()) out.add(l.getText());
        }
        return out;
    }

    /** The VIN in a barcode: VIN stickers use Code 39, some use Code 128, Data Matrix or QR. */
    static String vinFromBarcodes(List<Barcode> bs) {
        String fallback = null;
        for (Barcode b : bs) {
            String v = Vin.clean(b.getRawValue());
            if (v.length() != 17 || v.matches(".*[IOQ].*")) continue;
            if (Vin.checkDigitOk(v)) return v;
            if (fallback == null) fallback = v;
        }
        return fallback;
    }

    static String licenseFromBarcodes(List<Barcode> bs) {
        for (Barcode b : bs) {
            String raw = b.getRawValue();
            if (raw != null && License.parse(raw).ok) return raw;
        }
        return null;
    }

    private void say(final String s) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!done) status.setText(s);
            }
        });
    }

    private void done(final String value) {
        if (done) return;
        done = true;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70);
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP, 120);
                } catch (Exception ignored) {
                    // No beep on phones that won't make one.
                }
                preview.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
                setResult(RESULT_OK, new Intent().putExtra(RESULT, value));
                finish();
            }
        });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        status.setText("Reading the photo…");
        exec.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    read(InputImage.fromFilePath(ScanActivity.this, uri), true);
                } catch (Exception e) {
                    say("Couldn't open that photo.");
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        done = true;
        exec.shutdown();
        barcodes.close();
        if (text != null) text.close();
    }

    private TextView label(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.WHITE);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setShadowLayer(6, 0, 1, 0x99000000);
        return t;
    }

    private TextView pill(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(15);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        int h = Ui.dp(this, 16);
        t.setPadding(h, Ui.dp(this, 10), h, Ui.dp(this, 10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x40FFFFFF);
        g.setStroke(Math.max(1, Ui.dp(this, 1)), 0x55FFFFFF);
        g.setCornerRadius(Ui.dp(this, 22));
        t.setBackground(g);
        t.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = lp.rightMargin = Ui.dp(this, 5);
        t.setLayoutParams(lp);
        return t;
    }

    /** Darkens the screen around the box to aim at, with bright corners like the iPhone's scanner. */
    private class Frame extends View {
        private final Paint dim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF box = new RectF();
        private final RectF arc = new RectF();

        Frame(ScanActivity a) {
            super(a);
            dim.setColor(0x8C000000);
            edge.setColor(Color.WHITE);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(Ui.dp(a, 4));
            edge.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float bw = w * 0.88f;
            float bh = vinMode ? bw * 0.32f : bw * 0.5f;
            float cx = w / 2f, cy = h * 0.44f;
            box.set(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2);
            float r = Ui.dp(getContext(), 18);
            path.reset();
            path.setFillType(Path.FillType.EVEN_ODD);
            path.addRect(0, 0, w, h, Path.Direction.CW);
            path.addRoundRect(box, r, r, Path.Direction.CW);
            c.drawPath(path, dim);
            float l = Ui.dp(getContext(), 26);
            // Four corner brackets: a short line each way plus the rounded corner.
            c.drawLine(box.left, box.top + r, box.left, box.top + r + l, edge);
            c.drawLine(box.left + r, box.top, box.left + r + l, box.top, edge);
            arc.set(box.left, box.top, box.left + 2 * r, box.top + 2 * r);
            c.drawArc(arc, 180, 90, false, edge);
            c.drawLine(box.right, box.top + r, box.right, box.top + r + l, edge);
            c.drawLine(box.right - r, box.top, box.right - r - l, box.top, edge);
            arc.set(box.right - 2 * r, box.top, box.right, box.top + 2 * r);
            c.drawArc(arc, 270, 90, false, edge);
            c.drawLine(box.left, box.bottom - r, box.left, box.bottom - r - l, edge);
            c.drawLine(box.left + r, box.bottom, box.left + r + l, box.bottom, edge);
            arc.set(box.left, box.bottom - 2 * r, box.left + 2 * r, box.bottom);
            c.drawArc(arc, 90, 90, false, edge);
            c.drawLine(box.right, box.bottom - r, box.right, box.bottom - r - l, edge);
            c.drawLine(box.right - r, box.bottom, box.right - r - l, box.bottom, edge);
            arc.set(box.right - 2 * r, box.bottom - 2 * r, box.right, box.bottom);
            c.drawArc(arc, 0, 90, false, edge);
        }
    }
}
