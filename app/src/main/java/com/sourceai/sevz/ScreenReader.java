package com.sourceai.sevz;

import android.content.ContentResolver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.provider.OpenableColumns;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.InputStream;
import java.util.concurrent.TimeUnit;

/**
 * v0.1.11: reads the words in a screenshot or picture ON THIS TABLET. Google ML Kit Text Recognition, the bundled (offline) Latin model:
 * nothing is downloaded and the picture never leaves the device. Only the recognized text goes on, to Sevz core on 127.0.0.1.
 * It reads words only; it cannot see pictures, colors or layout.
 */
final class ScreenReader {
    private ScreenReader() {}

    static final int OCR_EDGE = 3000, THUMB_EDGE = 1280;
    private static volatile TextRecognizer rec;

    static final class Shot { Bitmap thumb; String text = ""; String name = ""; String error; }

    /** Decodes the picture (sampled so its long edge is at most maxEdge) and applies the camera's EXIF rotation. */
    static Bitmap decode(ContentResolver cr, Uri uri, int maxEdge) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = cr.openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
        if (o.outWidth <= 0) throw new Exception("That isn't a picture I can open.");
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= maxEdge) sample *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample; d.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bm;
        try (InputStream in = cr.openInputStream(uri)) { bm = BitmapFactory.decodeStream(in, null, d); }
        if (bm == null) throw new Exception("That isn't a picture I can open.");
        int rot = 0;
        try (InputStream in = cr.openInputStream(uri)) {
            int ori = new android.media.ExifInterface(in).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
            rot = ori == 6 ? 90 : ori == 3 ? 180 : ori == 8 ? 270 : 0;
        } catch (Exception ignored) {}
        if (rot != 0) { Matrix m = new Matrix(); m.postRotate(rot); Bitmap r = Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true); if (r != bm) bm.recycle(); bm = r; }
        return bm;
    }

    static String displayName(ContentResolver cr, Uri uri) {
        if ("file".equals(uri.getScheme())) return uri.getLastPathSegment() == null ? "" : uri.getLastPathSegment();
        try (Cursor c = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) { String n = c.getString(0); return n == null ? "" : n; }
        } catch (Exception ignored) {}
        return "";
    }

    /** Blocking (call off the main thread). Recognizes the words with the bundled offline model. */
    static String recognize(Bitmap bm) throws Exception {
        TextRecognizer r = rec;
        if (r == null) { r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS); rec = r; }
        return Tasks.await(r.process(InputImage.fromBitmap(bm, 0)), 40, TimeUnit.SECONDS).getText();
    }

    /** Loads the picture, makes the thumbnail, reads the words. Never throws: problems come back in Shot.error. */
    static Shot read(ContentResolver cr, Uri uri) {
        Shot s = new Shot();
        try {
            s.name = displayName(cr, uri);
            Bitmap bm = decode(cr, uri, OCR_EDGE);
            float k = (float) THUMB_EDGE / Math.max(bm.getWidth(), bm.getHeight());
            s.thumb = k < 1f ? Bitmap.createScaledBitmap(bm, Math.max(1, (int) (bm.getWidth() * k)), Math.max(1, (int) (bm.getHeight() * k)), true) : bm;
            s.text = ScreenshotText.clean(recognize(bm));
        } catch (OutOfMemoryError e) {
            s.error = "That picture is too big for me to read here.";
        } catch (Exception e) {
            s.error = e.getMessage() != null && e.getMessage().startsWith("That") ? e.getMessage() : "I couldn't read that picture (" + e.getClass().getSimpleName() + ").";
        }
        return s;
    }
}
