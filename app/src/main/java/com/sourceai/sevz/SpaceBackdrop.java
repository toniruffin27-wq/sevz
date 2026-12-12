package com.sourceai.sevz;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

import java.io.InputStream;

/**
 * Main-screen backdrop: a real JWST Carina "Cosmic Cliffs" photograph,
 * darkened and vignetted so the figure, chat bubbles, and GSA chrome stay readable.
 */
public class SpaceBackdrop extends Drawable {
    private static Bitmap tex;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint veil = new Paint();
    private final Paint vig = new Paint();
    private final Matrix matrix = new Matrix();
    private final boolean drift;
    private final long t0 = SystemClock.uptimeMillis();
    private final Runnable tick = this::invalidateSelf;   // v0.1.7: one pending redraw at a time
    private Shader vigShader;
    private int vigW, vigH;

    public SpaceBackdrop(Context c) { this(c, true); }

    public SpaceBackdrop(Context c, boolean drift) {
        this.drift = drift;
        ensure(c);
        veil.setColor(Color.argb(110, 4, 2, 14));
        setCallback(new Callback() {
            @Override public void invalidateDrawable(Drawable d) {}
            @Override public void scheduleDrawable(Drawable d, Runnable r, long when) {}
            @Override public void unscheduleDrawable(Drawable d, Runnable r) {}
        });
    }

    static synchronized Bitmap ensure(Context c) {
        if (tex != null && !tex.isRecycled()) return tex;
        try (InputStream in = c.getAssets().open("space/carina_cliffs.webp")) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;   // v0.1.21: no 16-bit banding
            tex = BitmapFactory.decodeStream(in, null, o);
        } catch (Exception ignored) {}
        return tex;
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        int w = b.width(), h = b.height();
        if (w <= 0 || h <= 0) return;
        c.save();
        c.translate(b.left, b.top);
        if (tex != null) {
            float tw = tex.getWidth(), th = tex.getHeight();
            float scale = Math.max(w / tw, h / th) * 1.06f;
            float dw = tw * scale, dh = th * scale;
            float t = drift ? (SystemClock.uptimeMillis() - t0) / 1000f : 0f;
            float ox = (w - dw) / 2f + (float) Math.sin(t * 0.04) * w * 0.012f;
            float oy = (h - dh) / 2f + (float) Math.cos(t * 0.03) * h * 0.008f;
            matrix.setScale(scale, scale);
            matrix.postTranslate(ox, oy);
            c.drawBitmap(tex, matrix, paint);
        } else {
            c.drawColor(Color.rgb(6, 4, 16));
        }
        c.drawRect(0, 0, w, h, veil);
        if (vigShader == null || vigW != w || vigH != h) {
            vigShader = new RadialGradient(w / 2f, h * 0.42f, Math.max(w, h) * 0.72f,
                    new int[]{Color.TRANSPARENT, Color.argb(40, 0, 0, 0), Color.argb(170, 0, 0, 0)},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
            vigW = w; vigH = h;
            vig.setShader(vigShader);
        }
        c.drawRect(0, 0, w, h, vig);
        c.restore();
        if (drift) {
            // slow shimmer — invalidate the host view if it is a view background
            Callback cb = getCallback();
            if (cb != null) { unscheduleSelf(tick); scheduleSelf(tick, SystemClock.uptimeMillis() + Ui.FRAME_MS); }   // v0.1.7: ~30 fps cap (motion is time-based, so speed is unchanged)
        }
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
