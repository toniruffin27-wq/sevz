package com.sourceai.sevz;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/**
 * The "Sri Yundura" orb: the gold Sri-Yantra-style symbol from her mask (4 upward + 5 inverted nested triangles,
 * bindu, two circles, 8- and 16-petal rings; no square frame), drawn with Canvas paths every frame so it scales
 * crisply. States: IDLE breathing glow, LISTENING pulse with mic RMS, THINKING counter-rotating layers,
 * RESPONDING wavy lines + gold/white/pink/purple/cyan colour cycle + shimmer sweep + speech-rhythm pulse.
 * Animates only while visible (stops when the screen is hidden or the activity pauses).
 */
public class YantraView extends View {
    public static final int IDLE = 0, LISTENING = 1, THINKING = 2, RESPONDING = 3;
    static final float[][] UP = {{-0.70f, 0.97f}, {-0.47f, 0.62f}, {-0.27f, 0.36f}, {-0.10f, 0.16f}};
    static final float[][] DOWN = {{0.70f, -0.97f}, {0.52f, -0.68f}, {0.33f, -0.42f}, {0.16f, -0.24f}, {0.02f, -0.10f}};
    static final int GOLD = Color.rgb(212, 165, 55);
    /** Heart glow. Line work stays GOLD; this is the orange halo Kate asked for. */
    static final int ORANGE = Color.rgb(255, 138, 31); // #FF8A1F
    static final int[] PALETTE = {GOLD, Color.rgb(255, 250, 240), Color.rgb(255, 138, 200), Color.rgb(166, 107, 255), Color.rgb(63, 224, 255)};
    static final int SEG = 14;

    private int state = IDLE;
    private float level = 0, levelTarget = 0, pulse = 0, rot = 0, respondMix = 0;
    private long last = 0;
    private final long t0 = SystemClock.uptimeMillis();
    private final Runnable tick = this::invalidate;   // v0.1.7: one pending redraw at a time
    private boolean animating = true;
    private boolean glowOnly = false;
    private long frozenAt = -1;          // test screenshots
    private int frames = 0; private long fpsStart = 0; float fps = 0;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG), shimmer = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG), halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tri = new Path(), ring = new Path();
    private static final float[] RINGS = {1.05f, 1.13f};
    private Shader haloShader; private int haloShaderKey;
    private final float[] px = new float[3], py = new float[3];
    private LinearGradient sweep;
    private final Matrix sweepM = new Matrix();

    public YantraView(Context c) {
        super(c);
        for (Paint p : new Paint[]{line, glow, shimmer}) { p.setStyle(Paint.Style.STROKE); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeCap(Paint.Cap.ROUND); }
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    public void setState(int s) { if (s != state) { state = s; S.t("orb state " + name(s)); } invalidate(); }
    public int getState() { return state; }
    static String name(int s) { return s == LISTENING ? "LISTENING" : s == THINKING ? "THINKING" : s == RESPONDING ? "RESPONDING" : "IDLE"; }
    /** Mic RMS in dB from SpeechRecognizer.onRmsChanged (about -2..10). */
    public void setLevel(float rmsDb) { levelTarget = Math.max(0, Math.min(1, (rmsDb + 2f) / 12f)); }
    /** Speech rhythm: called on each TTS word (onRangeStart) or streamed chunk. */
    public void pulse() { pulse = 1f; }
    public void setAnimating(boolean a) { animating = a; if (a) { last = 0; invalidate(); } }
    public void freeze(long ms) { frozenAt = ms; last = 0; invalidate(); }
    /** When true, draw only the soft orange heart glow (used inside SiriYundaFigure). */
    public void setGlowOnly(boolean g) { glowOnly = g; invalidate(); }

    @Override protected void onVisibilityChanged(View v, int vis) { super.onVisibilityChanged(v, vis); if (vis == VISIBLE) invalidate(); }

    private void P(float cx, float cy, float R, float x, float y, float rotDeg, int i) {
        double a = Math.toRadians(rotDeg);
        float rx = (float) (x * Math.cos(a) - y * Math.sin(a)), ry = (float) (x * Math.sin(a) + y * Math.cos(a));
        px[i] = cx + rx * R; py[i] = cy - ry * R;
    }

    private void buildTri(float cx, float cy, float R, float base, float apex, float rotDeg, float wave, float t, float phase) {
        float hw = (float) Math.min(Math.sqrt(Math.max(0, 1 - base * base)), Math.abs(apex - base) * 0.62);
        P(cx, cy, R, -hw, base, rotDeg, 0); P(cx, cy, R, hw, base, rotDeg, 1); P(cx, cy, R, 0, apex, rotDeg, 2);
        tri.rewind();
        if (wave <= 0.001f) { tri.moveTo(px[0], py[0]); tri.lineTo(px[1], py[1]); tri.lineTo(px[2], py[2]); tri.close(); return; }
        for (int e = 0; e < 3; e++) {
            float ax = px[e], ay = py[e], bx = px[(e + 1) % 3], by = py[(e + 1) % 3];
            float dx = bx - ax, dy = by - ay, len = (float) Math.hypot(dx, dy);
            float nx = -dy / len, ny = dx / len;
            for (int k = 0; k <= SEG; k++) {
                float u = k / (float) SEG;
                float env = (float) Math.sin(Math.PI * u);           // vertices stay put, mid-edges ripple
                float d = wave * env * (float) Math.sin(u * Math.PI * 4 + t * 5.5f + phase + e);
                float x = ax + dx * u + nx * d, y = ay + dy * u + ny * d;
                if (e == 0 && k == 0) tri.moveTo(x, y); else tri.lineTo(x, y);
            }
        }
        tri.close();
    }

    static int lerp(int a, int b, float f) {
        return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * f), (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * f), (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f));
    }

    int cycle(float t, float phase) {
        float x = (t * 0.35f + phase) % PALETTE.length; if (x < 0) x += PALETTE.length;
        int i = (int) x; return lerp(PALETTE[i], PALETTE[(i + 1) % PALETTE.length], x - i);
    }

    private void stroke(Canvas c, Path p, int color, float lw, float glowA) {
        glow.setColor(color); glow.setAlpha((int) Math.max(0, Math.min(255, glowA * 255))); glow.setStrokeWidth(lw * 3.2f);
        c.drawPath(p, glow);
        line.setColor(color); line.setStrokeWidth(lw);
        c.drawPath(p, line);
        if (state == RESPONDING) { shimmer.setStrokeWidth(lw * 1.2f); c.drawPath(p, shimmer); }
    }

    @Override protected void onDraw(Canvas c) {
        long now = frozenAt >= 0 ? frozenAt : SystemClock.uptimeMillis() - t0;
        float t = now / 1000f;
        float dt = last == 0 ? 0.016f : Math.min(0.1f, (now - last) / 1000f);
        last = now;
        level += (levelTarget - level) * Math.min(1, dt * 12);
        pulse *= (float) Math.exp(-dt * 4.5f);
        respondMix += ((state == RESPONDING ? 1 : 0) - respondMix) * Math.min(1, dt * 4);
        if (state == THINKING) rot += dt * 18; else rot *= (float) Math.exp(-dt * 2);

        float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2;
        float scale = 1f;
        float breath = (float) (0.5 + 0.5 * Math.sin(t * 2 * Math.PI / 4.2));
        float glowA;
        switch (state) {
            case LISTENING: scale = 1f + level * 0.09f; glowA = 0.14f + level * 0.45f; break;
            case RESPONDING: scale = 1f + pulse * 0.05f + 0.01f * (float) Math.sin(t * 7); glowA = 0.22f + pulse * 0.3f; break;
            case THINKING: scale = 1f + 0.012f * (float) Math.sin(t * 3); glowA = 0.18f + 0.1f * breath; break;
            default: scale = 1f + 0.012f * breath; glowA = 0.08f + 0.22f * breath;
        }
        float R = Math.min(w, h) / 2f / 1.68f * scale;
        float lw = Math.max(1.5f, R * 0.016f);

        // Orange heart glow (#FF8A1F → transparent), pulses when answering.
        float orangeAmt = state == RESPONDING ? (0.62f + 0.38f * pulse)
                : state == LISTENING ? (0.40f + 0.35f * level)
                : state == THINKING ? (0.36f + 0.14f * breath)
                : (0.30f + 0.18f * breath);
        int oa = (int) ((glowOnly ? 240 : 220) * orangeAmt);
        float glowR = glowOnly ? Math.min(w, h) * 0.50f : R * 2.25f;
        halo.setShader(new RadialGradient(cx, cy, glowR,
                new int[]{Color.argb(oa, 255, 138, 31), Color.argb(oa * 2 / 3, 255, 96, 16), Color.TRANSPARENT},
                new float[]{0.10f, 0.40f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, glowR, halo);
        if (glowOnly) {
            if (animating && frozenAt < 0 && isShown()) Ui.nextFrame(this, tick);   // v0.1.7: ~30 fps cap (motion is time-based, so speed is unchanged)
            return;
        }

        // soft gold halo behind the symbol (original)
        int haloC = state == RESPONDING ? cycle(t, 0) : state == LISTENING ? lerp(GOLD, Color.rgb(63, 224, 255), level * 0.6f) : GOLD;
        // r3: reuse the halo gradient; only rebuild when its colour/alpha step or size changes (no per-frame allocation)
        int haloA = ((int) (90 * glowA + 20)) & ~3;
        int haloKey = (haloA << 24) ^ haloC ^ (int) (R * 7) ^ ((int) cx << 12) ^ (int) cy;
        if (haloShader == null || haloKey != haloShaderKey) {
            haloShader = new RadialGradient(cx, cy, R * 1.75f, new int[]{Color.argb(haloA, Color.red(haloC), Color.green(haloC), Color.blue(haloC)), Color.TRANSPARENT}, null, Shader.TileMode.CLAMP);
            haloShaderKey = haloKey;
        }
        halo.setShader(haloShader);
        c.drawCircle(cx, cy, R * 1.75f, halo);

        if (state == RESPONDING) {
            if (sweep == null || sweepM == null) sweep = new LinearGradient(0, 0, R * 0.9f, 0, new int[]{Color.TRANSPARENT, Color.argb(220, 255, 255, 255), Color.TRANSPARENT}, null, Shader.TileMode.CLAMP);
            float sx = cx - R * 2.2f + ((t * 0.55f) % 1f) * R * 4.4f;
            sweepM.setRotate(-30); sweepM.postTranslate(sx, cy);
            sweep.setLocalMatrix(sweepM);
            shimmer.setShader(sweep);
        }

        float wave = respondMix * lw * (2.2f + 2.5f * pulse);
        // triangles: up layers rotate clockwise, down layers counter-clockwise (thinking)
        for (int i = 0; i < UP.length; i++) {
            buildTri(cx, cy, R, UP[i][0], UP[i][1], -rot * (1 + i * 0.35f), wave, t, i * 1.3f);
            stroke(c, tri, respondMix > 0.05f ? lerp(GOLD, cycle(t, i * 0.7f), respondMix) : GOLD, lw, glowA);
        }
        for (int i = 0; i < DOWN.length; i++) {
            buildTri(cx, cy, R, DOWN[i][0], DOWN[i][1], rot * (1 + i * 0.3f), wave, t, 2 + i * 1.1f);
            stroke(c, tri, respondMix > 0.05f ? lerp(GOLD, cycle(t, 2.5f + i * 0.6f), respondMix) : GOLD, lw, glowA);
        }
        // bindu
        dot.setColor(respondMix > 0.05f ? lerp(GOLD, Color.WHITE, respondMix * (0.5f + 0.5f * pulse)) : GOLD);
        c.drawCircle(cx, cy, lw * (1.4f + pulse * 1.2f + (state == LISTENING ? level : 0)), dot);

        // circles and petal rings (slow counter-drift while thinking)
        int ringC = respondMix > 0.05f ? lerp(GOLD, cycle(t, 4), respondMix * 0.6f) : GOLD;
        line.setShader(null);
        for (float rr : RINGS) { ring.rewind(); ring.addCircle(cx, cy, rr * R, Path.Direction.CW); stroke(c, ring, ringC, lw, glowA * 0.7f); }
        petals(c, cx, cy, R, 8, 1.13f, 1.38f, rot * 0.25f, ringC, lw, glowA * 0.7f);
        ring.rewind(); ring.addCircle(cx, cy, 1.38f * R, Path.Direction.CW); stroke(c, ring, ringC, lw * 0.8f, glowA * 0.5f);
        petals(c, cx, cy, R, 16, 1.38f, 1.6f, -rot * 0.18f, ringC, lw * 0.9f, glowA * 0.6f);
        ring.rewind(); ring.addCircle(cx, cy, 1.6f * R, Path.Direction.CW); stroke(c, ring, ringC, lw * 0.8f, glowA * 0.5f);

        // sparkles while responding
        if (respondMix > 0.1f) {
            for (int k = 0; k < 14; k++) {
                float a = (float) (k * 2.399963 + t * 0.4);
                float rr = R * (0.25f + 1.3f * ((k * 0.618034f) % 1f));
                float tw = (float) Math.max(0, Math.sin(t * 3.1 + k * 1.7));
                dot.setColor(PALETTE[k % PALETTE.length]); dot.setAlpha((int) (230 * tw * respondMix));
                c.drawCircle(cx + rr * (float) Math.cos(a), cy + rr * (float) Math.sin(a), lw * (0.6f + 1.2f * tw), dot);
            }
            dot.setAlpha(255);
        }

        // fps bookkeeping (test logs only)
        frames++;
        long wall = SystemClock.uptimeMillis();
        if (fpsStart == 0) fpsStart = wall;
        if (wall - fpsStart >= 5000) { fps = frames * 1000f / (wall - fpsStart); S.t("orb fps " + String.format(java.util.Locale.US, "%.1f", fps) + " state " + name(state)); frames = 0; fpsStart = wall; }

        if (animating && frozenAt < 0 && isShown()) Ui.nextFrame(this, tick);   // v0.1.7: ~30 fps cap (motion is time-based, so speed is unchanged)
    }

    private void petals(Canvas c, float cx, float cy, float R, int n, float r1, float r2, float rotDeg, int color, float lw, float glowA) {
        ring.rewind();
        double off = Math.toRadians(rotDeg);
        for (int k = 0; k < n; k++) {
            double a0 = 2 * Math.PI * k / n + off, a1 = 2 * Math.PI * (k + 1) / n + off, am = (a0 + a1) / 2;
            ring.moveTo(cx + r1 * R * (float) Math.cos(a0), cy + r1 * R * (float) Math.sin(a0));
            ring.lineTo(cx + r2 * R * (float) Math.cos(am), cy + r2 * R * (float) Math.sin(am));
            ring.lineTo(cx + r1 * R * (float) Math.cos(a1), cy + r1 * R * (float) Math.sin(a1));
        }
        stroke(c, ring, color, lw, glowA);
    }
}
