package com.sourceai.sevz;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;

import java.io.InputStream;
import java.util.Random;

/**
 * v0.1.5 animated background, behind everything (decorative only, hidden from TalkBack).
 *  LIGHT: 5K photoreal day sky (realistic cumulus along the bottom) with a 4K sun made from NASA SDO/HMI imagery; it pulses.
 *  DARK : 5K starfield with the Milky Way, extra twinkling stars, and a 4K moon rendered from the NASA LRO colour map;
 *         it pulses and a soft sheen shimmers across it.
 *  Both : thin, faint sacred geometry spread over the screen, never over or around the sun / moon (clear zone).
 * Images are decoded once, off the UI thread, sized to the screen (inSampleSize), and shared between screens.
 * About 30 frames a second while visible; stops when the app is in the background (setAnimating(false), window hidden)
 * and draws one still frame when "Moving background" is off or Android's "Remove animations" is on.
 */
public class CelestialView extends View {
    private final boolean night;
    private final float dens;
    private boolean animating = true, attachedVisible = true;
    private final long t0 = SystemClock.uptimeMillis();

    /** v0.1.25 metallic gold inks for the sacred geometry (RGB): bright #FFD87A, mid #E6BE68, deep #C89B3C. */
    static final int GOLD_BRIGHT = 0xE2BE62, GOLD_MID = 0xA47620, GOLD_DEEP = 0x7D5512;   // 0.1.32 v7 engraved gold
    static final float SHAPE_ALPHA_NIGHT = 0.62f, SHAPE_ALPHA_DAY = 0.78f, SHAPE_STROKE_DP = 1.0f;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint star = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private Shader sky;
    private int skyW = -1, skyH = -1;

    // 0.1.32 v7 static engraved symbols: main ink, bright highlight, deep shadow.
    private final Sacred.Art flower, metatron, yantra, merkaba, icosa, seedTop, seedBottom;
    private final Sacred.Art flowerHi, metatronHi, yantraHi, merkabaHi, icosaHi, seedTopHi, seedBottomHi;
    private final Sacred.Art flowerLo, metatronLo, yantraLo, merkabaLo, icosaLo, seedTopLo, seedBottomLo;
    // shared, screen-sized images (only the current theme is kept)
    private static Bitmap bgBmp, orbBmp; private static boolean bgNight; private static int bgLong = -1;
    private static final java.util.concurrent.ExecutorService LOADER = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static boolean loading;
    private final Paint orbPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final float[] sx, sy, sr, sph, ssp; // stars: position (0..1), radius dp, phase, speed
    private final boolean geo, room;
    private static Bitmap roomBmp;
    private final RectF dst = new RectF();

    private final float orbX, orbY;   // where the sun / moon sits, as a fraction of the width / height

    public CelestialView(Context c, boolean night) { this(c, night, 0.80f, 0.17f); }

    public CelestialView(Context c, boolean night, float orbX, float orbY) {
        super(c);
        this.night = night;
        this.orbX = orbX; this.orbY = orbY;
        dens = c.getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        geo = S.p().getBoolean("geoShapes", true);
        room = S.p().getBoolean("roomBg", false);
        // v0.1.25 (Kate): every sacred-geometry shape in luminous metallic gold, in Day and Night; they keep rotating (see drawGeometry).
        // 0.1.32 (Kate, v7 final): crisp static fine-line engraved gold symbols; rotation removed.
        float a = SacredGeometryView.ALPHA, sw = SacredGeometryView.STROKE_DP;
        int MAIN = SacredGeometryView.ENGRAVE_MAIN, HI = SacredGeometryView.ENGRAVE_BRIGHT, LO = SacredGeometryView.ENGRAVE_DEEP;
        flower = mk(Sacred.Kind.FLOWER_OF_LIFE, a, sw, MAIN);
        seedTop = mk(Sacred.Kind.SEED_OF_LIFE, a, sw, MAIN);
        metatron = mk(Sacred.Kind.METATRON, a * 0.9f, sw * 0.85f, MAIN);
        yantra = mk(Sacred.Kind.SRI_YANTRA, a, sw, MAIN);
        merkaba = mk(Sacred.Kind.STAR_TETRAHEDRON, a, sw, MAIN);
        icosa = mk(Sacred.Kind.ICOSAHEDRON, a, sw, MAIN);
        seedBottom = mk(Sacred.Kind.SEED_OF_LIFE, a, sw, MAIN);
        flowerHi = mk(Sacred.Kind.FLOWER_OF_LIFE, a * 0.55f, sw * 0.7f, HI);
        seedTopHi = mk(Sacred.Kind.SEED_OF_LIFE, a * 0.55f, sw * 0.7f, HI);
        metatronHi = mk(Sacred.Kind.METATRON, a * 0.5f, sw * 0.6f, HI);
        yantraHi = mk(Sacred.Kind.SRI_YANTRA, a * 0.55f, sw * 0.7f, HI);
        merkabaHi = mk(Sacred.Kind.STAR_TETRAHEDRON, a * 0.55f, sw * 0.7f, HI);
        icosaHi = mk(Sacred.Kind.ICOSAHEDRON, a * 0.55f, sw * 0.7f, HI);
        seedBottomHi = mk(Sacred.Kind.SEED_OF_LIFE, a * 0.55f, sw * 0.7f, HI);
        flowerLo = mk(Sacred.Kind.FLOWER_OF_LIFE, a * 0.6f, sw, LO);
        seedTopLo = mk(Sacred.Kind.SEED_OF_LIFE, a * 0.6f, sw, LO);
        metatronLo = mk(Sacred.Kind.METATRON, a * 0.55f, sw * 0.85f, LO);
        yantraLo = mk(Sacred.Kind.SRI_YANTRA, a * 0.6f, sw, LO);
        merkabaLo = mk(Sacred.Kind.STAR_TETRAHEDRON, a * 0.6f, sw, LO);
        icosaLo = mk(Sacred.Kind.ICOSAHEDRON, a * 0.6f, sw, LO);
        seedBottomLo = mk(Sacred.Kind.SEED_OF_LIFE, a * 0.6f, sw, LO);
        line.setStyle(Paint.Style.STROKE);
        Random r = new Random(1618);
        int n = night ? 150 : 0;   // extra twinkling stars over the starfield picture
        sx = new float[n]; sy = new float[n]; sr = new float[n]; sph = new float[n]; ssp = new float[n];
        for (int i = 0; i < n; i++) {
            sx[i] = r.nextFloat(); sy[i] = (float) Math.pow(r.nextFloat(), 1.3); sr[i] = 0.5f + r.nextFloat() * (i % 11 == 0 ? 1.8f : 1.0f);
            sph[i] = r.nextFloat() * 6.283f; ssp[i] = 0.6f + r.nextFloat() * 2.2f;
        }
        if (room) synchronized (CelestialView.class) {
            if (roomBmp == null || roomBmp.isRecycled()) try (InputStream in = c.getAssets().open("space/r11_room.webp")) { BitmapFactory.Options o = new BitmapFactory.Options(); o.inPreferredConfig = Bitmap.Config.ARGB_8888; o.inScaled = false; roomBmp = BitmapFactory.decodeStream(in, null, o); } catch (Exception ignored) {}
        }
    }

    private Sacred.Art mk(Sacred.Kind k, float a, float sw, int rgb) { return new Sacred.Art(k, a, Sacred.Place.CENTER, 1f, dens, sw, rgb); }

    /** Called from the activity's onResume/onPause so nothing animates in the background. */
    public void setAnimating(boolean on) { animating = on; if (on) invalidate(); }   // 0.1.32 static v7 background

    static boolean motionAllowed() {
        boolean sys = Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled();
        return sys && S.p().getBoolean("bgAnim", true);
    }

    @Override protected void onWindowVisibilityChanged(int v) { super.onWindowVisibilityChanged(v); attachedVisible = v == VISIBLE; if (attachedVisible) invalidate(); }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        boolean moving = animating && attachedVisible && motionAllowed();
        float t = moving ? (SystemClock.uptimeMillis() - t0) / 1000f : 2.0f;
        // v0.1.22: exact SourceBots / Great Source AI wallpaper, not darkened (no photo, no room overlay)
        SourceSuiteUi.drawWallpaper(c, w, h, night, fill);
        Bitmap bg = null;
        if (false) {
            float sc = Math.max(w / (float) bg.getWidth(), h / (float) bg.getHeight());
            float bw = bg.getWidth() * sc, bh = bg.getHeight() * sc;
            dst.set((w - bw) / 2f, h - bh, (w - bw) / 2f + bw, h);   // keep the bottom (clouds / horizon) in view
            bmp.setAlpha(255); c.drawBitmap(bg, null, dst, bmp);
        } else if (false) {   // v0.1.24: the old blue gradient painted over the suite wallpaper (that was the bright sky-blue Kate saw); removed
            if (sky == null || skyW != w || skyH != h) {
                skyW = w; skyH = h;
                sky = night
                        ? new LinearGradient(0, 0, 0, h, new int[]{0xFF000000, 0xFF050507}, null, Shader.TileMode.CLAMP)
                        : new LinearGradient(0, 0, 0, h, new int[]{0xFFFDFBFF, 0xFFF9D5E5, 0xFFFFD8BE}, null, Shader.TileMode.CLAMP);
            }
            fill.setShader(sky); fill.setAlpha(255);
            c.drawRect(0, 0, w, h, fill);
            fill.setShader(null);
        }

        if (false && room && roomBmp != null) {
            float s = Math.max(w / (float) roomBmp.getWidth(), h / (float) roomBmp.getHeight());
            float bw = roomBmp.getWidth() * s, bh = roomBmp.getHeight() * s;
            dst.set((w - bw) / 2f, (h - bh) * 0.3f, (w - bw) / 2f + bw, (h - bh) * 0.3f + bh);
            bmp.setAlpha(night ? 110 : 70);
            c.drawBitmap(roomBmp, null, dst, bmp);
        }

        float m = Math.min(w, h);
        float ox = w * orbX, oy = h * orbY;   // sun / moon position
        // v0.1.22: sun/moon art removed so the suite wallpaper shows as-is
        // 0.1.31: classic pastel sky in both modes; the old white night stars are not drawn over it
        if (geo) drawGeometry(c, w, h, m, ox, oy, t);

        // 0.1.32 v7: background is static (no rotation), so no per-frame redraw loop
    }

    /** Sun / moon radius in px (shared with the geometry clear zone). */
    private float orbR(float m) { return m * (night ? 0.085f : 0.095f); }

    private void drawOrb(Canvas c, float ox, float oy, float r) {
        Bitmap b = orbBmp;
        if (b == null || bgNight != night) {   // still loading: a plain disc of the right colour
            fill.setColor(night ? Color.rgb(214, 214, 206) : Color.rgb(255, 214, 120));
            c.drawCircle(ox, oy, r, fill); return;
        }
        dst.set(ox - r, oy - r, ox + r, oy + r);
        c.drawBitmap(b, null, dst, orbPaint);
    }

    private void drawDay(Canvas c, int w, int h, float m, float ox, float oy, float t) {
        float ph = (float) Math.sin(t * 2 * Math.PI / 4.0);              // one slow breath every 4 s
        float R = orbR(m), r = R * (1f + 0.035f * ph);
        // wide atmospheric glare, breathing
        float g = R * (4.2f + 0.6f * ph);
        glow.setShader(new RadialGradient(ox, oy, g, new int[]{Color.argb(200, 255, 250, 232), Color.argb(90, 255, 236, 190), Color.argb(26, 255, 230, 180), Color.argb(0, 255, 230, 180)},
                new float[]{0f, 0.28f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(ox, oy, g, glow);
        // corona hugging the limb
        float k = r * (1.45f + 0.10f * ph);
        glow.setShader(new RadialGradient(ox, oy, k, new int[]{Color.argb(255, 255, 244, 214), Color.argb((int) (150 + 50 * ph), 255, 200, 110), Color.argb(0, 255, 190, 90)},
                new float[]{0.62f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(ox, oy, k, glow);
        glow.setShader(null);
        drawOrb(c, ox, oy, r);
        // brightness breath on the disc itself
        glow.setShader(new RadialGradient(ox, oy, r, new int[]{Color.argb((int) (40 + 40 * ph), 255, 255, 240), Color.argb(0, 255, 255, 240)}, null, Shader.TileMode.CLAMP));
        c.drawCircle(ox, oy, r, glow);
        glow.setShader(null);
    }

    /** Crisp twinkling stars (white and warm gold, never blue) over the black night sky. */
    private void drawStars(Canvas c, int w, int h, float t) {
        for (int i = 0; i < sx.length; i++) {
            float x = sx[i] * w, y = sy[i] * h;
            float a = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(t * ssp[i] + sph[i]));
            star.setColor(i % 5 == 0 ? Color.argb((int) (240 * a), 255, 226, 150) : Color.argb((int) (240 * a), 255, 255, 255));
            c.drawCircle(x, y, sr[i] * dens * 0.8f, star);
            if (i % 11 == 0 && a > 0.85f) {
                line.setShader(null); line.setStrokeWidth(0.5f * dens); line.setColor(Color.argb((int) (180 * (a - 0.85f) / 0.15f), 255, 255, 255));
                float s = sr[i] * dens * 4f;
                c.drawLine(x - s, y, x + s, y, line); c.drawLine(x, y - s, x, y + s, line);
            }
        }
    }

    /** Decodes the sky and the sun / moon once per theme, sized to this screen, on a background thread. */
    private void ensureImages(int w, int h) {
        final int lng = Math.max(w, h);
        synchronized (CelestialView.class) {
            if (loading || (bgNight == night && bgLong >= lng)) return;   // loaded (or tried) for this theme and size
            loading = true;
        }
        final android.content.res.AssetManager am = getContext().getAssets();
        final boolean n = night; final int orbPx = (int) (orbR(Math.min(w, h)) * 2 * 1.1f);
        LOADER.execute(() -> {
            Bitmap bg = decode(am, n ? "space/sky_night_5k.webp" : "space/sky_day_5k.webp", lng, false);
            Bitmap orb = decode(am, n ? "space/moon_4k.webp" : "space/sun_4k.webp", orbPx, true);
            synchronized (CelestialView.class) {
                bgBmp = bg; orbBmp = orb; bgNight = n; bgLong = lng; loading = false;   // a failed decode is not retried every frame; the gradient stays   // old theme's images are left to the GC
            }
            postInvalidate();
        });
    }

    /** Decodes with the largest power-of-two inSampleSize that still gives at least `want` px on the long edge. */
    static Bitmap decode(android.content.res.AssetManager am, String path, int want, boolean alpha) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
            try (InputStream in = am.open(path)) { BitmapFactory.decodeStream(in, null, o); }
            int lng = Math.max(o.outWidth, o.outHeight), ss = 1;
            while (lng / (ss * 2) >= want) ss *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options(); d.inSampleSize = ss; d.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap b; try (InputStream in = am.open(path)) { b = BitmapFactory.decodeStream(in, null, d); }
            if (b == null) return null;
            int bl = Math.max(b.getWidth(), b.getHeight());
            if (bl > want * 1.25f) {   // trim to about the screen size to save memory
                float s = want / (float) bl;
                Bitmap sc = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * s)), Math.max(1, Math.round(b.getHeight() * s)), true);
                if (sc != b) b.recycle();
                b = sc;
            }
            return b;
        } catch (Throwable e) { return null; }
    }

    private void drawGeometry(Canvas c, int w, int h, float m, float ox, float oy, float t) {
        // 0.1.32 v7: crisp STATIC engraved gold symbols, no rotation, no clear-zone cut-outs. Same layout as the v7 reference.
        SacredGeometryView.place(c, flowerLo, flowerHi, flower, w * 0.21f, h * 0.20f, m * 0.34f, dens);
        SacredGeometryView.place(c, seedTopLo, seedTopHi, seedTop, w * 0.50f, h * 0.125f, m * 0.17f, dens);
        SacredGeometryView.place(c, metatronLo, metatronHi, metatron, w * 0.79f, h * 0.21f, m * 0.32f, dens);
        SacredGeometryView.place(c, yantraLo, yantraHi, yantra, w * 0.50f, h * 0.475f, m * 0.80f, dens);
        SacredGeometryView.place(c, merkabaLo, merkabaHi, merkaba, w * 0.22f, h * 0.775f, m * 0.34f, dens);
        SacredGeometryView.place(c, icosaLo, icosaHi, icosa, w * 0.77f, h * 0.775f, m * 0.32f, dens);
        SacredGeometryView.place(c, seedBottomLo, seedBottomHi, seedBottom, w * 0.50f, h * 0.905f, m * 0.13f, dens);
    }
}
