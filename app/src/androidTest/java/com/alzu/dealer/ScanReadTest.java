package com.alzu.dealer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.pdf417.encoder.Compaction;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Runs the scanner's reading code on the emulator with ML Kit, on pictures drawn here:
 * a printed VIN, VIN barcodes and a driver license barcode. Proves the reading works;
 * how fast it locks on with a real camera can only be judged on a phone.
 */
@RunWith(AndroidJUnit4.class)
public class ScanReadTest {

    private static final String VIN = "1HGCM82633A004352";
    private static final String LICENSE = "@\n\u001e\rANSI 636015090002DL00410266ZT03070008DLDAQ12345678\n"
            + "DCSGARCIA\nDDEN\nDACMARIA\nDDFN\nDADELENA\nDDGN\nDCAC\nDCBNONE\nDCDNONE\n"
            + "DBD01152022\nDBB07041990\nDBA07042028\nDBC2\nDAYBRO\nDAU064 IN\n"
            + "DAG1234 MAIN ST\nDAISAN ANTONIO\nDAJTX\nDAK782510000  \nDCF12345678901234567890\nDCGUSA\n"
            + "DAW140\nDCK12345678TX\nDDB07162021\r\nZTZTAN\nZTB\n";

    private static Bitmap printed(float size, float angle, String... lines) {
        Bitmap b = Bitmap.createBitmap(1600, 700, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Color.WHITE);
        c.rotate(angle, 800, 350);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF222222);
        p.setTextSize(size);
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        float y = 160;
        for (String l : lines) {
            c.drawText(l, 80, y, p);
            y += size * 1.8f;
        }
        return b;
    }

    private static Bitmap barcode(String content, BarcodeFormat f, int w, int h) throws Exception {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.MARGIN, 20);
        if (f == BarcodeFormat.PDF_417) {
            hints.put(EncodeHintType.PDF417_COMPACTION, Compaction.BYTE);
            hints.put(EncodeHintType.CHARACTER_SET, "ISO-8859-1");
        }
        BitMatrix m = new MultiFormatWriter().encode(content, f, w, h, hints);
        int mw = m.getWidth(), mh = m.getHeight();
        int[] px = new int[mw * mh];
        for (int y = 0; y < mh; y++) {
            for (int x = 0; x < mw; x++) px[y * mw + x] = m.get(x, y) ? Color.BLACK : Color.WHITE;
        }
        Bitmap b = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888);
        b.setPixels(px, 0, mw, 0, 0, mw, mh);
        // White border all round, like a real label (ZXing leaves none on Data Matrix).
        int pad = 60;
        Bitmap out = Bitmap.createBitmap(mw + 2 * pad, mh + 2 * pad, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(Color.WHITE);
        c.drawBitmap(b, pad, pad, null);
        return out;
    }

    private static List<String> readText(Bitmap b) throws Exception {
        TextRecognizer r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        try {
            Text t = Tasks.await(r.process(InputImage.fromBitmap(b, 0)));
            return ScanActivity.lines(t);
        } finally {
            r.close();
        }
    }

    private static List<Barcode> readBarcodes(Bitmap b, int formats) throws Exception {
        BarcodeScanner s = BarcodeScanning.getClient(new BarcodeScannerOptions.Builder().setBarcodeFormats(formats).build());
        try {
            return Tasks.await(s.process(InputImage.fromBitmap(b, 0)));
        } finally {
            s.close();
        }
    }

    @Test
    public void readsPrintedVinWithNoBarcode() throws Exception {
        List<String> lines = readText(printed(64, 0, "MFD BY HONDA 05/03", "VIN " + VIN, "GVWR 4200 LB"));
        assertEquals("text read: " + lines, VIN, VinText.find(lines));
    }

    @Test
    public void readsSmallTiltedPrintedVin() throws Exception {
        List<String> lines = readText(printed(40, -4, "VEHICLE IDENTIFICATION NO.", "1HGCM8 2633A 004352"));
        assertEquals("text read: " + lines, VIN, VinText.find(lines));
    }

    @Test
    public void readsCode39VinBarcode() throws Exception {
        List<Barcode> bs = readBarcodes(barcode(VIN, BarcodeFormat.CODE_39, 1400, 220),
                Barcode.FORMAT_CODE_39 | Barcode.FORMAT_CODE_128 | Barcode.FORMAT_DATA_MATRIX | Barcode.FORMAT_QR_CODE);
        assertEquals(VIN, ScanActivity.vinFromBarcodes(bs));
    }

    @Test
    public void readsWindshieldDataMatrix() throws Exception {
        List<Barcode> bs = readBarcodes(barcode(VIN, BarcodeFormat.DATA_MATRIX, 400, 400),
                Barcode.FORMAT_CODE_39 | Barcode.FORMAT_CODE_128 | Barcode.FORMAT_DATA_MATRIX | Barcode.FORMAT_QR_CODE);
        assertEquals(VIN, ScanActivity.vinFromBarcodes(bs));
    }

    @Test
    public void readsDriverLicenseBarcode() throws Exception {
        List<Barcode> bs = readBarcodes(barcode(LICENSE, BarcodeFormat.PDF_417, 1400, 500), Barcode.FORMAT_PDF417);
        String raw = ScanActivity.licenseFromBarcodes(bs);
        assertNotNull("no license barcode read from " + bs.size() + " barcodes", raw);
        License.Data d = License.parse(raw);
        assertTrue(d.ok);
        assertEquals("Maria", d.first);
        assertEquals("Garcia", d.last);
        assertEquals("San Antonio", d.city);
        assertEquals("1990-07-04", d.dob);
    }
}
