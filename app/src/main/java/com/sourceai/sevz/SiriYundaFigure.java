package com.sourceai.sevz;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.FrameLayout;

import java.io.InputStream;

/**
 * r11: the mecha is a pixel cut-out from Kate's own picture (assets/space/r11_mecha.webp,
 * head + long neck + shoulders, facing right), shown LARGE in the bottom-left and cropped
 * by the screen edges. Motion is a bitmap-mesh warp of those real pixels: idle breathing and
 * head sway; when answering, nods/tilts and shoulder lifts driven by pulse() (word timing).
 * No mouth. Flowing plasma wash + twinkles clipped to the cut-out's alpha. The only orange is the
 * third-eye orb on the front of the brow. TalkBack: "Siri Yunda, {state}".
 */
public class SiriYundaFigure extends FrameLayout {
    public final YantraView orb;
    public static final int ORANGE = Color.rgb(255, 138, 31); // #FF8A1F

    // Landmarks in cut-out bitmap pixels (800 x 1120 asset)
    private static final float BW = 800f, BH = 1120f;
    private static final float NECK_X = 440f, NECK_Y = 500f;   // head/neck pivot (neck base)
    private static final float HEAD_TOP = 440f, HEAD_BOT = 545f; // warp blend band
    private static final float BROW_X = 700f, BROW_Y = 222f;   // front of the brow (third eye)
    private static final int MW = 14, MH = 20;

    private int state = YantraView.IDLE;
    private float level, levelTarget, pulse, respondMix, breath;
    private float headTilt, shoulderRise, sway, chatMix;
    private long last;
    private final long t0 = SystemClock.uptimeMillis();
    private final Runnable tick = this::invalidate;   // v0.1.7: one pending redraw at a time
    private boolean animating = true;
    private long frozenAt = -1;
    private boolean chatMode;

    private static Bitmap mecha;
    private final float[] verts = new float[(MW + 1) * (MH + 1) * 2];
    private final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint atop = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint warm = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix place = new Matrix();
    private final float[] pt = new float[2];
    private float scale, ox, oy; // bitmap -> view
    private static final int NSP = 90;
    private final float[] spx = new float[NSP], spy = new float[NSP], spp = new float[NSP], sps = new float[NSP];
    private boolean spInit;

    public SiriYundaFigure(Context c, Typeface ignored, boolean nightIgnored) {
        super(c);
        setWillNotDraw(false);
        setClipChildren(false);
        setContentDescription("Siri Yunda, idle");
        setFocusable(true);
        setClickable(false);
        ensureMecha(c);
        orb = new YantraView(c);
        orb.setGlowOnly(true);
        orb.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        orb.setFocusable(false);
        orb.setClickable(false);
        addView(orb, new LayoutParams(10, 10, Gravity.TOP | Gravity.START));
        atop.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        initSparkles();
    }

    static synchronized Bitmap ensureMecha(Context c) {
        if (mecha != null && !mecha.isRecycled()) return mecha;
        try (InputStream in = c.getAssets().open("space/r11_mecha.webp")) {
            mecha = BitmapFactory.decodeStream(in);
        } catch (Exception ignored) {}
        return mecha;
    }

    /** Twinkle points sit on bright glitter pixels inside the cut-out. */
    private void initSparkles() {
        java.util.Random rnd = new java.util.Random(20261122L);
        int n = 0, tries = 0;
        while (n < NSP && tries < 20000) {
            tries++;
            float x = rnd.nextFloat() * BW, y = rnd.nextFloat() * BH;
            boolean ok = true;
            if (mecha != null) {
                int px = mecha.getPixel(Math.min(mecha.getWidth() - 1, (int) (x * mecha.getWidth() / BW)),
                        Math.min(mecha.getHeight() - 1, (int) (y * mecha.getHeight() / BH)));
                int lum = (Color.red(px) + Color.green(px) + Color.blue(px)) / 3;
                ok = Color.alpha(px) > 235 && lum > 120;
            }
            if (!ok) continue;
            spx[n] = x; spy[n] = y; spp[n] = rnd.nextFloat() * 6.2832f; sps[n] = 1.3f + rnd.nextFloat() * 1.6f;
            n++;
        }
        for (; n < NSP; n++) { spx[n] = -1; }
        spInit = true;
    }

    public void setNight(boolean n) { invalidate(); }
    public void setChatMode(boolean on) { if (chatMode == on) return; chatMode = on; invalidate(); }
    /** @deprecated use {@link #setChatMode(boolean)} */
    public void setBustMode(boolean bust) { setChatMode(bust); }

    public void setState(int s) {
        state = s;
        orb.setState(s);
        String st = s == YantraView.LISTENING ? "listening"
                : s == YantraView.THINKING ? "thinking"
                : s == YantraView.RESPONDING ? "answering" : "idle";
        setContentDescription("Siri Yunda, " + st);
        invalidate();
    }

    public void setLevel(float rmsDb) { levelTarget = Math.max(0, Math.min(1, (rmsDb + 2f) / 12f)); orb.setLevel(rmsDb); }
    public void pulse() { pulse = 1f; orb.pulse(); invalidate(); }
    public void setAnimating(boolean a) { animating = a; orb.setAnimating(a); if (a && frozenAt < 0) { last = 0; invalidate(); } }
    public void freeze(long ms) { frozenAt = ms; last = 0; orb.freeze(ms); invalidate(); }

    private static float smooth(float e0, float e1, float x) {
        float t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
        return t * t * (3 - 2 * t);
    }

    /** Deform a bitmap-space point: head rotates about the neck base, shoulders lift. */
    private void deform(float x, float y, float[] out) {
        float wHead = 1f - smooth(HEAD_TOP, HEAD_BOT, y);
        float a = headTilt * wHead;
        float dx = x - NECK_X, dy = y - NECK_Y;
        float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
        float rx = NECK_X + dx * cs - dy * sn;
        float ry = NECK_Y + dx * sn + dy * cs;
        float wSh = smooth(380f, 560f, y) * (1f - smooth(760f, 1000f, y));
        ry -= shoulderRise * 26f * wSh;
        out[0] = rx; out[1] = ry;
    }

    private void layoutPlacement(int w, int h) {
        // LARGE, bottom-left, cropped by the left/bottom screen edges.
        float big = Math.min(h * 0.75f / BH, w * 0.82f / BW);
        float small = big * 0.6f;
        scale = big + (small - big) * chatMix;
        float dw = BW * scale, dh = BH * scale;
        ox = -dw * 0.06f;
        oy = h - dh * 0.95f;
    }

    private void toView(float bx, float by, float[] out) { out[0] = ox + bx * scale; out[1] = oy + by * scale; }

    private void positionOrb(float t) {
        deform(BROW_X, BROW_Y, pt);
        pt[0] += (float) Math.sin(t * 0.55) * 4f;
        pt[1] += (float) Math.cos(t * 0.42) * 3f;
        toView(pt[0], pt[1], pt);
        int size = Math.max(10, (int) (BW * scale * 0.11f));
        LayoutParams lp = (LayoutParams) orb.getLayoutParams();
        int lm = Math.round(pt[0] - size / 2f), tm = Math.round(pt[1] - size / 2f);
        if (lp.width != size || lp.leftMargin != lm || lp.topMargin != tm) {
            lp.width = size; lp.height = size; lp.leftMargin = lm; lp.topMargin = tm;
            lp.gravity = Gravity.TOP | Gravity.START;
            orb.setLayoutParams(lp);
        }
    }

    private boolean reduceMotion() {
        return !ValueAnimator.areAnimatorsEnabled();
    }

    @Override protected void dispatchDraw(Canvas c) {
        boolean still = reduceMotion() || frozenAt >= 0 || !animating;
        long now = frozenAt >= 0 ? frozenAt : (reduceMotion() ? 350 : SystemClock.uptimeMillis() - t0);
        float t = now / 1000f;
        float dt = still ? 0f : (last == 0 ? 0.016f : Math.min(0.1f, (now - last) / 1000f));
        last = now;
        level += (levelTarget - level) * Math.min(1, dt * 10);
        pulse *= (float) Math.exp(-dt * 4.0f);
        respondMix += ((state == YantraView.RESPONDING ? 1 : 0) - respondMix) * Math.min(1, dt * 4);
        chatMix += ((chatMode ? 1 : 0) - chatMix) * Math.min(1, dt * 6);
        if (frozenAt >= 0) chatMix = chatMode ? 1 : 0;
        breath = (float) (0.5 + 0.5 * Math.sin(t * 2 * Math.PI / 4.6));

        float tiltT, riseT, swayT = 0.010f * (float) Math.sin(t * 0.5);
        switch (state) {
            case YantraView.LISTENING:  tiltT = 0.05f + 0.03f * level; riseT = 0.25f * level; break;
            case YantraView.RESPONDING: // talk-like: nod per word/chunk + gentle tilt
                tiltT = 0.02f + 0.10f * pulse + 0.025f * (float) Math.sin(t * 2.3);
                riseT = 0.55f * pulse + 0.15f * respondMix; break;
            case YantraView.THINKING:   tiltT = -0.03f + 0.02f * (float) Math.sin(t * 0.8); riseT = 0.1f; break;
            default:                    tiltT = 0.03f * (float) Math.sin(t * 0.45 + 0.4); riseT = 0.35f * breath; break;
        }
        float k = Math.min(1f, dt * 6f);
        headTilt += (tiltT - headTilt) * k;
        shoulderRise += (riseT - shoulderRise) * k;
        sway += (swayT - sway) * k;

        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || mecha == null) { super.dispatchDraw(c); return; }
        layoutPlacement(w, h);

        // Mesh over the real cut-out pixels
        int i = 0;
        for (int gy = 0; gy <= MH; gy++) for (int gx = 0; gx <= MW; gx++) {
            float bx = BW * gx / MW, by = BH * gy / MH;
            deform(bx, by, pt);
            verts[i++] = pt[0] * mecha.getWidth() / BW;
            verts[i++] = pt[1] * mecha.getHeight() / BH;
        }
        int alpha = (int) (255 * (1f - 0.25f * chatMix));
        int layer = c.saveLayerAlpha(0, 0, w, h, alpha);
        c.save();
        float px = ox + BW * scale * 0.4f, py = h; // pivot at the shoulders / screen bottom
        c.rotate((float) Math.toDegrees(sway), px, py);
        c.scale(1f + 0.006f * breath, 1f + 0.012f * breath, px, py);
        c.translate(ox, oy);
        c.scale(scale * BW / mecha.getWidth(), scale * BH / mecha.getHeight());
        c.drawBitmapMesh(mecha, MW, MH, verts, 0, null, 0, bmp);
        // undo to bitmap-space units for overlays
        c.scale(mecha.getWidth() / BW, mecha.getHeight() / BH);

        // In-body plasma: flowing luminous gradients clipped to the cut-out (SRC_ATOP).
        // Reduced motion uses a fixed t, so this reads as a static glow.
        float cyc = (t * 0.09f) % 1f;
        float sx = -480f + cyc * (BW + 960f);
        LinearGradient lg = new LinearGradient(sx - 220, -40, sx + 200, 260,
                new int[]{Color.TRANSPARENT, Color.argb(80, 80, 200, 255), Color.argb(120, 210, 190, 255), Color.argb(100, 255, 250, 230), Color.argb(80, 80, 200, 255), Color.TRANSPARENT},
                new float[]{0f, 0.28f, 0.48f, 0.55f, 0.72f, 1f}, Shader.TileMode.CLAMP);
        atop.setShader(lg);
        c.drawRect(-60, -60, BW + 60, BH + 60, atop);
        atop.setShader(null);
        // Second, slower diagonal plasma river (cyan to violet)
        float cyc2 = (t * 0.055f + 0.35f) % 1f;
        float sx2 = BW + 400f - cyc2 * (BW + 900f);
        atop.setShader(new LinearGradient(sx2 - 80, 80, sx2 + 200, BH - 80,
                new int[]{Color.TRANSPARENT, Color.argb(70, 120, 255, 230), Color.argb(90, 160, 130, 255), Color.TRANSPARENT},
                new float[]{0f, 0.4f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, BW, BH, atop);
        atop.setShader(null);
        // Soft body wash — two drifting plasma orbs
        float s2 = (float) (0.5 + 0.5 * Math.sin(t * 0.7));
        atop.setShader(new RadialGradient(520 + 90 * (float) Math.sin(t * 0.28), 300 + 70 * (float) Math.cos(t * 0.21), 420,
                new int[]{Color.argb((int) (36 + 28 * s2), 140, 230, 255), Color.TRANSPARENT}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, BW, BH, atop);
        atop.setShader(null);
        float s3 = (float) (0.5 + 0.5 * Math.sin(t * 0.45 + 1.2));
        atop.setShader(new RadialGradient(300 + 70 * (float) Math.cos(t * 0.19), 640 + 50 * (float) Math.sin(t * 0.17), 380,
                new int[]{Color.argb((int) (28 + 22 * s3), 190, 160, 255), Color.TRANSPARENT}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, BW, BH, atop);
        atop.setShader(null);
        // Twinkling glitter on real bright pixels (plasma sparks)
        if (spInit) for (int s = 0; s < NSP; s++) {
            if (spx[s] < 0) continue;
            float tw = reduceMotion() ? 0.55f + 0.25f * (s % 3) / 2f
                    : (float) Math.max(0, Math.sin(t * sps[s] + spp[s]));
            if (!reduceMotion()) tw = tw * tw * tw;
            int a = (int) (240 * tw);
            if (a < 10) continue;
            deform(spx[s], spy[s], pt);
            int col = s % 4 == 0 ? Color.argb(a, 255, 236, 190)
                    : s % 4 == 1 ? Color.argb(a, 180, 245, 255)
                    : s % 4 == 2 ? Color.argb(a, 220, 200, 255)
                    : Color.argb(a, 236, 244, 255);
            atop.setColor(col);
            float r = 2.4f + 3.6f * tw;
            c.drawCircle(pt[0], pt[1], r, atop);
            atop.setColor(Color.argb(a / 3, 255, 255, 255));
            c.drawRect(pt[0] - r * 3, pt[1] - 0.6f, pt[0] + r * 3, pt[1] + 0.6f, atop);
            c.drawRect(pt[0] - 0.6f, pt[1] - r * 3, pt[0] + 0.6f, pt[1] + r * 3, atop);
        }
        // Faint warm bloom in the glass under the third eye
        deform(BROW_X, BROW_Y, pt);
        int ba = (int) (state == YantraView.RESPONDING ? 40 + 50 * pulse : 26 + 14 * breath);
        atop.setShader(new RadialGradient(pt[0], pt[1], 110, new int[]{Color.argb(ba, 255, 150, 60), Color.TRANSPARENT}, null, Shader.TileMode.CLAMP));
        c.drawCircle(pt[0], pt[1], 110, atop);
        atop.setShader(null);
        c.restore();
        c.restoreToCount(layer);

        // Orb follows the same transform (approx: sway/breath ignored, they are <1%)
        positionOrb(t);
        super.dispatchDraw(c);
        if (animating && frozenAt < 0 && isShown() && !reduceMotion()) Ui.nextFrame(this, tick);   // v0.1.7: ~30 fps cap (motion is time-based, so speed is unchanged)
    }
}
