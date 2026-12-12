package com.sourceai.sevz;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import java.util.Random;

/**
 * v0.1.23: translucent plasma star orb - a living miniature universe inside a feathered, translucent sphere.
 * <ul>
 * <li>Deep volumetric nebula clouds, glowing plasma filaments and dark dust lanes come from 1024 px procedural
 *     RGBA_8888 textures (see {@link NebulaNoise}), built once on a background thread, drifting slowly under
 *     bitmap shaders (no rotation spinner, no per-frame allocation of shaders or paths).</li>
 * <li>Tiny distant star clusters and a fine touch of pearl glitter twinkle slowly (smooth sine envelopes only, no random flicker).</li>
 * <li>The whole body is masked by a radial alpha feather that reaches exactly 0 at its outer boundary:
 *     no stroke, no ring, no hard edge. The translucent body lets the wallpaper bleed through.</li>
 * <li>Colour drifts continuously through rose, magenta, violet, indigo, soft cyan, pearl and celestial gold
 *     (eased interpolation between neighbours, never an abrupt jump).</li>
 * <li>A delicate pearl-pink/gold star core with fixed, tapered, feather-soft 4-point and diagonal diffraction rays.
 *     The v0.1.22 white spinning filament element is gone; nothing in this orb rotates continuously.</li>
 * <li>Voice-reactive: core brightness, corona bloom, ray length and plasma glow follow the (low-pass filtered) energy.</li>
 * </ul>
 * Self-contained, Android framework only.
 */
public final class PlasmaStarOrb {
    private static final int TEX = 512;        // radial plasma tendrils (the detailed layer)
    private static final int TEX_SOFT = 256;   // soft nebula mist and dust lanes (low frequency, upscaled smoothly)
    private static volatile Bitmap cloudBmp, ridgeBmp, plasmaA;
    private static boolean building;

    // palette: electric sapphire blue, luminous cyan, cosmic violet, rose magenta, celestial gold, back to sapphire
    private static final int[] PAL = {0x2860FF, 0x2EDCFF, 0x8A4BFF, 0xFF4FA8, 0xFFC247};
    private static final int NSTAR = 64, NGLIT = 34;
    private static final int[] STAR_RGB = {0xFFF4F0, 0xFFE9B0, 0xC8F0FF, 0xFFD0E8};

    private static final class Tint {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG | Paint.FILTER_BITMAP_FLAG);
        int rgb = -1;
        void set(int c) {
            c &= 0xFFFFFF;
            if (c != rgb || p.getColorFilter() == null) { rgb = c; p.setColorFilter(new PorterDuffColorFilter(0xFF000000 | c, PorterDuff.Mode.SRC_IN)); }
        }
    }

    private View host;
    private final Matrix m = new Matrix();
    private final Path spike = new Path();

    private final RadialGradient glowCorona = glow(), glowBody = glow(), glowCore = glow(), glowHot = glow(), maskRamp, spikeMain, spikeDiag;
    private BitmapShader cloudA, cloudB, plasmaShA, plasmaShB, ridgeB;
    private final Tint corona = new Tint(), body = new Tint(), cA = new Tint(), cB = new Tint(), dust = new Tint(),
            fil = new Tint(), fil2 = new Tint(), core = new Tint(), coreHot = new Tint(), ray = new Tint();
    private final Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final LinearGradient sheenPink, sheenCyan;
    private final PorterDuffXfermode add = new PorterDuffXfermode(PorterDuff.Mode.ADD);

    // stars (positions in units of R) and glitter
    private final float[] sx = new float[NSTAR], sy = new float[NSTAR], ss = new float[NSTAR], sb = new float[NSTAR],
            sp = new float[NSTAR], sv = new float[NSTAR], sd = new float[NSTAR];
    private final int[] sc = new int[NSTAR];
    private final float[] gx = new float[NGLIT], gy = new float[NGLIT], gp = new float[NGLIT], gv = new float[NGLIT], gd = new float[NGLIT];

    private float e, lastT = -1f, busyS;

    public PlasmaStarOrb() {
        // soft luminous falloff (alpha only; tinted later): no hard stop anywhere
        // feather mask: smoothstep-like fall to exactly 0 at the outer boundary
        maskRamp = new RadialGradient(0, 0, 1f, new int[]{0xFFFFFFFF, 0xFFFFFFFF, 0xF2FFFFFF, 0xCCFFFFFF, 0x8CFFFFFF, 0x4CFFFFFF, 0x1EFFFFFF, 0x08FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.30f, 0.42f, 0.54f, 0.66f, 0.77f, 0.87f, 0.94f, 1f}, Shader.TileMode.CLAMP);
        spikeMain = spike(); spikeDiag = spike();
        sheenPink = new LinearGradient(-1f, 0, 1f, 0, new int[]{0x00FFD0E8, 0x34FFD0E8, 0x00FFD0E8}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        sheenCyan = new LinearGradient(-1f, 0, 1f, 0, new int[]{0x00FFE5D4, 0x2AFFE5D4, 0x00FFE5D4}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        initStars();
    }

    private static RadialGradient glow() {
        return new RadialGradient(0, 0, 1f, new int[]{0xFFFFFFFF, 0xCCFFFFFF, 0x80FFFFFF, 0x38FFFFFF, 0x12FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.12f, 0.32f, 0.58f, 0.82f, 1f}, Shader.TileMode.CLAMP);
    }

    private static RadialGradient spike() {
        return new RadialGradient(0, 0, 1f, new int[]{0xFFFFFFFF, 0x99FFFFFF, 0x38FFFFFF, 0x0CFFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.10f, 0.34f, 0.7f, 1f}, Shader.TileMode.CLAMP);
    }

    /** Lets the background texture builder request a redraw when the textures are ready. */
    public void attach(View v) { host = v; }

    private void initStars() {
        Random r = new Random(1223L);
        int n = 0;
        // distant star clusters
        for (int k = 0; k < 6 && n < NSTAR; k++) {
            double ca = r.nextDouble() * 6.2832, cr = 0.15 + 0.55 * r.nextDouble();
            float cx = (float) (Math.cos(ca) * cr), cy = (float) (Math.sin(ca) * cr);
            for (int i = 0; i < 11 && n < NSTAR; i++, n++) { sx[n] = cx + (float) r.nextGaussian() * 0.045f; sy[n] = cy + (float) r.nextGaussian() * 0.045f; }
        }
        for (; n < NSTAR; n++) {
            double a = r.nextDouble() * 6.2832, rr = 0.88 * Math.sqrt(r.nextDouble());
            sx[n] = (float) (Math.cos(a) * rr); sy[n] = (float) (Math.sin(a) * rr);
        }
        for (int i = 0; i < NSTAR; i++) {
            ss[i] = 0.55f + 1.7f * (float) Math.pow(r.nextFloat(), 4);
            sb[i] = 0.30f + 0.70f * (float) Math.pow(r.nextFloat(), 1.6);
            sp[i] = r.nextFloat() * 6.2832f; sv[i] = 0.18f + 0.40f * r.nextFloat(); sd[i] = 0.3f + 0.7f * r.nextFloat();
            sc[i] = STAR_RGB[r.nextInt(STAR_RGB.length)];
        }
        for (int i = 0; i < NGLIT; i++) {
            double a = r.nextDouble() * 6.2832, rr = 0.82 * Math.sqrt(r.nextDouble());
            gx[i] = (float) (Math.cos(a) * rr); gy[i] = (float) (Math.sin(a) * rr);
            gp[i] = r.nextFloat() * 6.2832f; gv[i] = 0.45f + 0.80f * r.nextFloat(); gd[i] = 0.4f + 0.6f * r.nextFloat();
        }
    }

    private void ensureTextures() {
        synchronized (PlasmaStarOrb.class) {
            if (building || cloudBmp != null) return;
            building = true;
        }
        Thread th = new Thread(() -> {
            try {
                Bitmap c = toBitmap(NebulaNoise.cloud(TEX_SOFT, 20261212L), TEX_SOFT);
                Bitmap rg = toBitmap(NebulaNoise.ridge(TEX_SOFT, 20261213L), TEX_SOFT);
                plasmaA = toBitmap(NebulaNoise.plasma(TEX, 20261214L), TEX);
                ridgeBmp = rg; cloudBmp = c;     // cloud last: it is the "ready" flag
                android.util.Log.i("PlasmaStarOrb", "nebula textures ready");
            } catch (Throwable ex) {
                android.util.Log.w("PlasmaStarOrb", "nebula textures failed: " + ex);
            } finally {
                synchronized (PlasmaStarOrb.class) { building = false; }
                View h = host; if (h != null) h.postInvalidate();
            }
        }, "sevz-nebula");
        th.setDaemon(true);
        th.start();
    }

    private static Bitmap toBitmap(byte[] a, int size) {
        int[] px = new int[size * size];
        for (int i = 0; i < px.length; i++) px[i] = ((a[i] & 0xFF) << 24) | 0x00FFFFFF;
        return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888);
    }

    private static float ease(float f) { return 0.5f - 0.5f * (float) Math.cos(Math.PI * f); }

    /** Continuous palette drift: eased blend between neighbouring palette colours (never a jump). */
    static int drift(float t, float off) {
        float x = (((t * 0.016f + off) % 1f) + 1f) % 1f * PAL.length;
        int i = (int) x; float f = ease(x - i);
        int a = PAL[i % PAL.length], b = PAL[(i + 1) % PAL.length];
        int r = Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * f);
        int g = Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * f);
        int bl = Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f);
        return Color.rgb(r, g, bl);
    }

    private static int mix(int a, int b, float f) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * f), Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * f), Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f));
    }

    /** Local matrix first, then bind to the paint (a paint keeps the shader instance it was given). */
    private void ramp(Paint p, Shader s, float cx, float cy, float sxs, float sys) {
        m.setScale(sxs, sys); m.postTranslate(cx, cy); s.setLocalMatrix(m); p.setShader(s);
    }

    private void tex(Paint p, BitmapShader s, float cx, float cy, float cover, float R, float dx, float dy, float deg, boolean flip) {
        int size = s == plasmaShA || s == plasmaShB ? TEX : TEX_SOFT;
        float S = 2f * R * cover / size;
        m.setScale(flip ? -S : S, S);
        m.postTranslate(cx - (flip ? -1 : 1) * 0.5f * size * S + dx, cy - 0.5f * size * S + dy);
        m.postRotate(deg, cx, cy);
        s.setLocalMatrix(m); p.setShader(s);
    }

    /** energy 0..1 (voice level / speaking), busy 0..1 (thinking). Same signature as the v0.1.22 orb. */
    public void draw(Canvas c, float cx, float cy, float r, float t, float energy, float busy) {
        float dt = lastT < 0 ? 0f : Math.max(0f, Math.min(0.1f, t - lastT));
        if (lastT < 0) { e = energy; busyS = busy; }
        lastT = t;
        e += (energy - e) * Math.min(1f, dt * 5f);          // low-pass: voice drives glow smoothly, never flickers
        busyS += (busy - busyS) * Math.min(1f, dt * 3f);
        float en = Math.max(0f, Math.min(1f, e));

        float breath = 0.5f + 0.5f * (float) Math.sin(t * 2.0 * Math.PI / 4.6);
        float R = r * 1.2f * (1f + 0.025f * breath + 0.10f * en);
        float px = Math.max(1f, R / 280f);

        Bitmap cb = cloudBmp, rb = ridgeBmp, pa = plasmaA;
        boolean tex = cb != null && rb != null && pa != null;
        if (!tex) ensureTextures();
        else if (cloudA == null) {
            cloudA = new BitmapShader(cb, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            cloudB = new BitmapShader(cb, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            plasmaShA = new BitmapShader(pa, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            plasmaShB = new BitmapShader(pa, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            ridgeB = new BitmapShader(rb, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            cA.p.setShader(cloudA); cB.p.setShader(cloudB); fil.p.setShader(plasmaShA); fil2.p.setShader(plasmaShB); dust.p.setShader(ridgeB);
        }

        int c1 = drift(t, 0f), c2 = drift(t, 0.31f), c3 = drift(t, 0.62f), c4 = drift(t, 0.85f);

        // 1. outer corona (outside the body, fades to 0)
        corona.set(mix(c1, c2, 0.5f));
        ramp(corona.p, glowCorona, cx, cy, R * 1.75f, R * 1.75f);
        corona.p.setAlpha((int) (46 + 46 * en + 12 * breath));
        c.drawRect(cx - R * 1.8f, cy - R * 1.8f, cx + R * 1.8f, cy + R * 1.8f, corona.p);

        // 2. translucent body: everything inside one layer, then multiplied by the feather mask
        float L = cx - R * 1.3f, T = cy - R * 1.3f, Rr = cx + R * 1.3f, B = cy + R * 1.3f;
        int layer = c.saveLayerAlpha(L, T, Rr, B, 236);

        body.set(mix(0x1A1450, c4, 0.35f));
        ramp(body.p, glowBody, cx, cy, R * 1.0f, R * 1.0f);
        body.p.setAlpha(118);
        c.drawRect(L, T, Rr, B, body.p);

        if (tex) {
            float k1 = 0.55f + 0.45f * en;
            // soft nebula mist (large, slow) under the plasma
            cA.set(c1); cA.p.setXfermode(add);
            tex(cA.p, cloudA, cx, cy, 1.7f, R, t * R * 0.022f, t * R * 0.013f, 4f * (float) Math.sin(t * 0.05), false);
            cA.p.setAlpha((int) (96 * (0.75f + 0.25f * k1)));
            c.drawRect(L, T, Rr, B, cA.p);
            cB.set(c2); cB.p.setXfermode(add);
            tex(cB.p, cloudB, cx, cy, 1.05f, R, -t * R * 0.031f, t * R * 0.019f, 90f + 5f * (float) Math.sin(t * 0.06 + 2f), true);
            cB.p.setAlpha((int) (70 * (0.7f + 0.3f * k1)));
            c.drawRect(L, T, Rr, B, cB.p);
            // faint cosmic dust lanes for depth
            dust.set(0x120A2E);
            tex(dust.p, ridgeB, cx, cy, 1.35f, R, -t * R * 0.017f, t * R * 0.011f, -3f * (float) Math.sin(t * 0.04 + 1f), true);
            dust.p.setAlpha(70);
            c.drawRect(L, T, Rr, B, dust.p);
            // radial electric-plasma tendrils: one baked texture used twice (mirrored, other scale), two translucent layers that sway slowly against each other
            float sc = 1.0f + 0.06f * en + 0.02f * breath;
            fil.set(mix(c3, 0xFFFFFF, 0.22f)); fil.p.setXfermode(add);
            tex(fil.p, plasmaShA, cx, cy, 1.15f * sc, R, 0f, 0f, 14f * (float) Math.sin(t * 0.045) + t * 0.5f, false);
            fil.p.setAlpha((int) (200 + 50 * en));
            c.drawRect(L, T, Rr, B, fil.p);
            fil2.set(mix(c4, 0xFFFFFF, 0.12f)); fil2.p.setXfermode(add);
            tex(fil2.p, plasmaShB, cx, cy, 1.32f * sc, R, 0f, 0f, 18f * (float) Math.sin(t * 0.037 + 1.6f) - t * 0.4f, true);
            fil2.p.setAlpha((int) (150 + 60 * en + 30 * busyS));
            c.drawRect(L, T, Rr, B, fil2.p);
        }

        // 3. distant stars + glitter
        float dX = (float) Math.sin(t * 0.05) * R * 0.05f, dY = (float) Math.cos(t * 0.043) * R * 0.05f;
        for (int i = 0; i < NSTAR; i++) {
            float x = cx + sx[i] * R + dX * sd[i], y = cy + sy[i] * R + dY * sd[i];
            float tw = 0.68f + 0.32f * (float) Math.sin(t * sv[i] + sp[i]);
            int al = (int) (255 * sb[i] * tw);
            int col = sc[i] & 0xFFFFFF;
            float rad = ss[i] * px * 0.62f;
            if (ss[i] > 1.55f) {
                pt.setColor((Math.min(255, al / 7) << 24) | col); c.drawCircle(x, y, rad * 4.2f, pt);
                pt.setColor((Math.min(255, al / 4) << 24) | col); c.drawCircle(x, y, rad * 2.3f, pt);
            }
            pt.setColor((Math.min(255, al) << 24) | col);
            c.drawCircle(x, y, rad, pt);
        }
        pt.setStrokeWidth(Math.max(0.8f, px * 0.7f));
        for (int i = 0; i < NGLIT; i++) {
            float x = cx + gx[i] * R + dX * gd[i] * 1.4f, y = cy + gy[i] * R + dY * gd[i] * 1.4f;
            float s = (float) Math.sin(t * gv[i] + gp[i]);
            float tw = s > 0 ? s * s * s : 0f;               // slow, smooth swell and fade
            if (tw < 0.04f) continue;
            int al = (int) (235 * tw);
            int col = (i % 3 == 0 ? 0xFFE9B0 : i % 3 == 1 ? 0xFFF4F0 : 0xDDF4FF);
            pt.setColor((al << 24) | col);
            float rad = (0.55f + 0.55f * tw) * px;
            c.drawCircle(x, y, rad, pt);
            if (tw > 0.55f) {
                float ln = rad * (2.2f + 3.4f * tw);
                pt.setColor(((int) (al * 0.45f) << 24) | col);
                c.drawLine(x - ln, y, x + ln, y, pt);
                c.drawLine(x, y - ln, x, y + ln, pt);
            }
        }

        // 4. pearlescent shimmer: two broad soft sheens drifting back and forth (not a spinner)
        sheen.setXfermode(add);
        m.setScale(R * 0.55f, R * 1.5f); m.postRotate(28f); m.postTranslate(cx + R * 0.8f * (float) Math.sin(t * 0.11), cy);
        sheenPink.setLocalMatrix(m); sheen.setShader(sheenPink);
        c.drawRect(L, T, Rr, B, sheen);
        m.setScale(R * 0.45f, R * 1.5f); m.postRotate(28f); m.postTranslate(cx + R * 0.8f * (float) Math.sin(t * 0.083 + 2.4), cy);
        sheenCyan.setLocalMatrix(m); sheen.setShader(sheenCyan);
        c.drawRect(L, T, Rr, B, sheen);
        sheen.setShader(null); sheen.setXfermode(null);

        // 5. incandescent core (pearl-pink to gold), brightens and blooms with the voice
        float ct = 0.5f + 0.5f * (float) Math.sin(t * 0.09);
        int coreCol = mix(0xFFFFFF, mix(c1, 0xFFFFFF, 0.8f), 0.18f + 0.1f * ct);   // incandescent, faintly hue-tinted white
        core.set(coreCol); core.p.setXfermode(add);
        ramp(core.p, glowCore, cx, cy, R * (0.42f + 0.14f * en), R * (0.42f + 0.14f * en));
        core.p.setAlpha((int) (170 + 85 * en));
        c.drawRect(L, T, Rr, B, core.p);
        coreHot.set(0xFFFFFF); coreHot.p.setXfermode(add);
        ramp(coreHot.p, glowHot, cx, cy, R * (0.13f + 0.04f * en), R * (0.13f + 0.04f * en));
        coreHot.p.setAlpha(255);
        c.drawRect(L, T, Rr, B, coreHot.p);
        c.drawRect(L, T, Rr, B, coreHot.p);

        // 6. feather mask: alpha reaches exactly 0 at the outer boundary (no stroke, no rim, no hard edge); gentle organic morph
        float mrx = R * 1.18f * (1f + 0.035f * (float) Math.sin(t * 0.37) + 0.02f * en);
        float mry = R * 1.18f * (1f + 0.035f * (float) Math.cos(t * 0.29 + 1f) + 0.02f * en);
        m.setScale(mrx, mry);
        m.postTranslate(cx + R * 0.025f * (float) Math.sin(t * 0.21), cy + R * 0.025f * (float) Math.cos(t * 0.17));
        maskRamp.setLocalMatrix(m); mask.setShader(maskRamp);
        c.drawRect(L, T, Rr, B, mask);
        c.restoreToCount(layer);

        // 7. fixed, tapered, feather-soft diffraction rays (4-point + diagonal), additive; they only breathe in length/brightness
        float Lr = R * (0.62f + 0.30f * en + 0.04f * breath);
        float am = 0.40f + 0.30f * en;
        ray.p.setXfermode(add);
        ray.set(mix(coreCol, 0xFFFFFF, 0.35f));
        ramp(ray.p, spikeMain, cx, cy, Lr, Lr);
        drawRays(c, cx, cy, Lr, R * 0.055f, (int) (58 * am));
        drawRays(c, cx, cy, Lr, R * 0.016f, (int) (150 * am));
        c.save(); c.rotate(45f, cx, cy);
        float Ld = Lr * 0.58f;
        ramp(ray.p, spikeDiag, cx, cy, Ld, Ld);
        drawRays(c, cx, cy, Ld, R * 0.040f, (int) (40 * am));
        drawRays(c, cx, cy, Ld, R * 0.011f, (int) (100 * am));
        c.restore();
    }

    private void drawRays(Canvas c, float cx, float cy, float len, float w, int alpha) {
        ray.p.setAlpha(Math.max(0, Math.min(255, alpha)));
        spike.reset();
        spike.moveTo(cx - len, cy); spike.lineTo(cx, cy - w); spike.lineTo(cx + len, cy); spike.lineTo(cx, cy + w); spike.close();
        c.drawPath(spike, ray.p);
        spike.reset();
        spike.moveTo(cx, cy - len); spike.lineTo(cx + w, cy); spike.lineTo(cx, cy + len); spike.lineTo(cx - w, cy); spike.close();
        c.drawPath(spike, ray.p);
    }
}
