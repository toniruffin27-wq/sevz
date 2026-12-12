package com.sourceai.sevz;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import java.util.Random;

/**
 * Themed background (base gradient, haze, seeded starfield, sacred geometry, motifs) rendered ONCE into a
 * bitmap per size and drawn from that cache afterwards.
 */
public class Backdrop extends Drawable {
    public enum Kind { PLAIN, CHAT, LOCK }

    private final Theme t;
    private final Kind kind;
    private final float density;
    private final MotifSet motifs;
    private Bitmap cache;

    public Backdrop(Theme t, Kind kind, float density, MotifSet motifs) {
        this.t = t; this.kind = kind; this.density = density; this.motifs = motifs;
    }

    @Override protected void onBoundsChange(Rect b) { super.onBoundsChange(b); }

    private void render(int w, int h) {
        if (cache != null) cache.recycle();
        cache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(cache);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, h, t.baseTop, t.baseBottom, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        float r = Math.max(w, h);
        p.setShader(new RadialGradient(w * 0.15f, h * 0.2f, r * 0.6f, t.hazeA, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(new RadialGradient(w * 0.9f, h * 0.75f, r * 0.55f, t.hazeB, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        Random rnd = new Random(20261114L);
        int stars = (int) (w * (long) h / ((t.night ? 520 : 900) * density * density));   // v4.5: denser night sky
        for (int i = 0; i < stars; i++) {
            float x = rnd.nextFloat() * w, y = rnd.nextFloat() * h;
            float size = (rnd.nextFloat() < 0.9f ? 0.5f + rnd.nextFloat() * 0.7f : 1.2f + rnd.nextFloat()) * density;
            if (t.night && rnd.nextFloat() < 0.04f) {   // a few brighter stars with a soft glow
                Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
                g.setShader(new RadialGradient(x, y, size * 5f, 0x55FFFFFF & 0x55FFFFFF | 0x00FFF2E6, 0x00000000, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, size * 5f, g);
            }
            int alpha = t.night ? 60 + rnd.nextInt(196) : 50 + rnd.nextInt(150);
            int base = rnd.nextFloat() < (t.night ? 0.25f : 0.5f) ? t.starB : t.starA;
            p.setColor((alpha << 24) | (base & 0xFFFFFF));
            c.drawCircle(x, y, size, p);
        }
        Rect full = new Rect(0, 0, w, h);
        if (kind == Kind.CHAT) {
            draw(c, full, new Sacred.Art(Sacred.Kind.FLOWER_OF_LIFE, t.geoAlpha, Sacred.Place.CENTER, 0.80f, density, 1f, t.lineRgb));
            draw(c, full, new Sacred.Art(Sacred.Kind.METATRON, t.geoAlpha, Sacred.Place.TOP_RIGHT, 0.30f, density, 0.8f, t.lineRgb));
            if (motifs != null) motifs.drawChat(c, w, h, stroke(t.motifAlpha), density);
        } else if (kind == Kind.LOCK) {
            draw(c, full, new Sacred.Art(Sacred.Kind.SRI_YANTRA, t.lockAlpha, Sacred.Place.CENTER, 0.96f, density, 1.2f, t.lineRgb));
            if (motifs != null) motifs.drawLock(c, w, h, stroke(t.motifAlpha * 1.4f), density);
        }
    }

    private Paint stroke(float alpha) {
        Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE);
        s.setStrokeWidth(0.9f * density);
        s.setColor(((int) (Math.min(1f, alpha) * 255) << 24) | t.lineRgb);
        return s;
    }

    private static void draw(Canvas c, Rect b, Drawable d) { d.setBounds(b); d.draw(c); }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.width() <= 0 || b.height() <= 0) return;
        if (cache == null || cache.getWidth() != b.width() || cache.getHeight() != b.height()) render(b.width(), b.height());
        canvas.drawBitmap(cache, b.left, b.top, null);
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter cf) {}
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
