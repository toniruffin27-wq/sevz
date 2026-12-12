package com.sourceai.sevz;

import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.ViewGroup;
import android.view.Window;

/**
 * v0.1.22 Source suite UI module (same API in Sevz, SourceBots and Great Source AI):
 * shared wallpaper, detailed app border, full-screen windows, 4K constants and the living plasma orb.
 * Self-contained: depends only on the Android framework.
 */
public final class SourceSuiteUi {
    private SourceSuiteUi() {}

    /** True 4K long edge used by every picture decode path. */
    public static final int MAX_4K_PX = 3840;

    // v0.1.24 (Kate: not blue): the shared Great Source AI / SourceBots palette without the sky-blue top stop.
    // Day: GSAI cream window background #FBF7EE into the suite's sunrise gold #FAD6A0 and light-peach finish #FFD8BE / #FFE5D4.
    // Night: SourceBots / GSAI lock-screen charcoal #1C1C20 to #0A0A0C with the peach glow #3B3330 (exact).
    public static final int[] DAY_SKY = {0xFFFBF7EE, 0xFFFAD6A0, 0xFFFFD8BE, 0xFFFFE5D4};
    public static final float[] DAY_POS = {0f, 0.5f, 0.82f, 1f};
    public static final int[] NIGHT_SKY = {0xFF1C1C20, 0xFF0A0A0C, 0xFF3B3330};
    public static final float[] NIGHT_POS = {0f, 0.62f, 1f};
    public static final int GOLD = 0xFFD4AF37, GOLD_LIGHT = 0xFFF3D27A, GOLD_DEEP = 0xFF9A741E, CREAM = 0xFFFFFDF8, CREAM_TEXT = 0xFFF3E2B3, NAVY = 0xFF0A0F24, CHARCOAL = 0xFF1C1C20;

    /** Orb colour cycle: pink, purple, then the exact suite background colours. */
    public static final int[] ORB_CYCLE = {0xFFFF6EC7, 0xFF9B4DFF, 0xFF7EC8F0, 0xFFFAD6A0, 0xFFFFD8BE, 0xFFFFE5D4, 0xFFC86BFF};

    private static LinearGradient wp; private static int wpW, wpH; private static boolean wpNight;
    public static void drawWallpaper(Canvas c, int w, int h, boolean night, Paint p) {
        if (wp == null || wpW != w || wpH != h || wpNight != night) {
            wpW = w; wpH = h; wpNight = night;
            wp = new LinearGradient(0, 0, 0, h, night ? NIGHT_SKY : DAY_SKY, night ? NIGHT_POS : DAY_POS, Shader.TileMode.CLAMP);
        }
        p.setShader(wp); p.setAlpha(255); c.drawRect(0, 0, w, h, p); p.setShader(null);
    }

    /** Detailed double border (gold outer line, soft gold inner line) around the whole app window. */
    public static Drawable appBorder(float density) {
        GradientDrawable outer = new GradientDrawable();
        outer.setColor(Color.TRANSPARENT); outer.setCornerRadius(22 * density); outer.setStroke(Math.round(2 * density), GOLD);
        GradientDrawable inner = new GradientDrawable();
        inner.setColor(Color.TRANSPARENT); inner.setCornerRadius(18 * density); inner.setStroke(Math.max(1, Math.round(density)), 0x80F3D27A);
        LayerDrawable l = new LayerDrawable(new Drawable[]{outer, inner});
        int in = Math.round(4 * density);
        l.setLayerInset(1, in, in, in, in);
        return l;
    }

    /** Every window/dialog opens and closes full screen (MATCH_PARENT x MATCH_PARENT). */
    public static void fullScreen(Dialog d) {
        Window w = d.getWindow();
        if (w == null) return;
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    static int lerp(int a, int b, float f) {
        return Color.argb(255, (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * f), (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * f), (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f));
    }
    static int cycle(float t, float offset) {
        float x = ((t * 0.08f + offset) % 1f + 1f) % 1f * ORB_CYCLE.length;
        int i = (int) x; float f = x - i; f = f * f * (3 - 2 * f);
        return lerp(ORB_CYCLE[i % ORB_CYCLE.length], ORB_CYCLE[(i + 1) % ORB_CYCLE.length], f);
    }

    /** Living plasma / moonstone orb: organic morphing outline, voice-synced pulse, luminous specular highlights, colour cycle. Drawn with vector shaders so it stays crisp at any density. */
    public static final class PlasmaOrb {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private static final int N = 96;

        /** energy 0..1 (voice level / speaking), busy 0..1 (thinking). */
        public void draw(Canvas c, float cx, float cy, float r, float t, float energy, float busy) {
            float beat = 1f + 0.035f * (float) Math.sin(t * 2.2) + 0.16f * energy;
            float R = r * beat;
            int a = cycle(t, 0f), b = cycle(t, 0.33f), d = cycle(t, 0.66f);
            // outer halo
            glow.setShader(new RadialGradient(cx, cy, R * 1.9f, new int[]{Color.argb(140, Color.red(a), Color.green(a), Color.blue(a)), Color.argb(50, Color.red(b), Color.green(b), Color.blue(b)), Color.TRANSPARENT}, new float[]{0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, R * 1.9f, glow);
            // organic morphing outline
            float amp = 0.05f + 0.10f * energy + 0.04f * busy;
            path.reset();
            for (int i = 0; i <= N; i++) {
                double th = i * 2 * Math.PI / N;
                float k = 1f + amp * (float) (0.55 * Math.sin(3 * th + t * 1.3) + 0.30 * Math.sin(5 * th - t * 1.9) + 0.15 * Math.sin(8 * th + t * 3.1 + energy * 4));
                float x = cx + (float) Math.cos(th) * R * k, y = cy + (float) Math.sin(th) * R * k;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
            float hx = cx - R * 0.35f + R * 0.1f * (float) Math.sin(t * 0.7), hy = cy - R * 0.4f;
            fill.setShader(new RadialGradient(hx, hy, R * 1.6f, new int[]{0xFFFFFFFF, a, b, d, Color.argb(255, 40, 20, 70)}, new float[]{0f, 0.18f, 0.5f, 0.8f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(path, fill);
            // inner plasma filaments
            line.setStyle(Paint.Style.STROKE); line.setStrokeCap(Paint.Cap.ROUND);
            c.save(); c.clipPath(path);
            for (int f = 0; f < 7; f++) {
                float ang = (float) (f * 2 * Math.PI / 7 + t * (0.25f + 0.05f * f));
                float len = R * (0.55f + 0.35f * (float) Math.sin(t * 1.7 + f) + 0.3f * energy);
                line.setStrokeWidth(Math.max(1f, R * 0.018f));
                line.setColor(Color.argb((int) (110 + 120 * Math.max(energy, busy)), 255, 240, 255));
                float mx = cx + (float) Math.cos(ang + 0.6) * len * 0.5f, my = cy + (float) Math.sin(ang + 0.6) * len * 0.5f;
                Path fp = new Path(); fp.moveTo(cx, cy); fp.quadTo(mx, my, cx + (float) Math.cos(ang) * len, cy + (float) Math.sin(ang) * len);
                c.drawPath(fp, line);
            }
            // moonstone sheen sweeping across
            float sweep = (t * 0.18f) % 1f;
            float sx = cx - R * 1.4f + sweep * R * 2.8f;
            glow.setShader(new LinearGradient(sx - R * 0.3f, cy - R, sx + R * 0.3f, cy + R, new int[]{Color.TRANSPARENT, 0x55FFFFFF, Color.TRANSPARENT}, null, Shader.TileMode.CLAMP));
            c.drawRect(cx - R * 1.3f, cy - R * 1.3f, cx + R * 1.3f, cy + R * 1.3f, glow);
            c.restore();
            // specular highlights
            glow.setShader(new RadialGradient(hx, hy, R * 0.32f, new int[]{0xEEFFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            c.drawCircle(hx, hy, R * 0.32f, glow);
            float sx2 = cx + R * 0.42f, sy2 = cy + R * 0.38f;
            glow.setShader(new RadialGradient(sx2, sy2, R * 0.12f, new int[]{0x99FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            c.drawCircle(sx2, sy2, R * 0.12f, glow);
            glow.setShader(null);
            // fine gold rim
            line.setStrokeWidth(Math.max(1f, R * 0.01f)); line.setColor(0x99F3D27A);
            c.drawPath(path, line);
        }
    }
}
