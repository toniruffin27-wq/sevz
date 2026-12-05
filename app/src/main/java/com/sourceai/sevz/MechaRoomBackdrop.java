package com.sourceai.sevz;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

/**
 * Procedural cool-blue chamber behind the mecha: a dark room, a large pale-blue
 * porthole onto a moonlit cloudy sky, faint icy stone at the edges, and a soft
 * window-grid glow on the left. Original drawing — no film frames.
 */
public class MechaRoomBackdrop extends Drawable {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sky = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cloud = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stone = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final long t0 = SystemClock.uptimeMillis();
    private final Runnable tick = this::invalidateSelf;   // v0.1.7: one pending redraw at a time

    public MechaRoomBackdrop() {
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeCap(Paint.Cap.SQUARE);
        stone.setStyle(Paint.Style.STROKE);
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        int w = b.width(), h = b.height();
        if (w <= 0 || h <= 0) return;
        c.save();
        c.translate(b.left, b.top);
        float t = (SystemClock.uptimeMillis() - t0) / 1000f;

        // Dark navy / black room
        fill.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{Color.rgb(6, 12, 28), Color.rgb(3, 6, 16), Color.rgb(1, 2, 8)},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, fill);
        fill.setShader(null);

        // Porthole: ~70% of width, centred upper-middle / slightly right
        float pr = w * 0.35f;
        float pcx = w * 0.62f;
        float pcy = h * 0.36f;
        oval.set(pcx - pr, pcy - pr, pcx + pr, pcy + pr);

        c.save();
        c.clipPath(circlePath(pcx, pcy, pr));
        // Moonlit cloudy night sky inside the ring
        sky.setShader(new RadialGradient(pcx, pcy - pr * 0.35f, pr * 1.25f,
                new int[]{Color.rgb(48, 68, 110), Color.rgb(18, 28, 52), Color.rgb(6, 10, 24)},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(pcx - pr, pcy - pr, pcx + pr, pcy + pr, sky);
        sky.setShader(null);

        // Soft grey-blue clouds (slow drift)
        float dx = (float) Math.sin(t * 0.07) * pr * 0.04f;
        cloudBlob(c, pcx - pr * 0.28f + dx, pcy + pr * 0.08f, pr * 0.42f, 70);
        cloudBlob(c, pcx + pr * 0.18f - dx, pcy + pr * 0.22f, pr * 0.36f, 55);
        cloudBlob(c, pcx + pr * 0.02f + dx * 0.5f, pcy - pr * 0.06f, pr * 0.30f, 40);
        cloudBlob(c, pcx - pr * 0.08f, pcy + pr * 0.38f, pr * 0.48f, 45);

        // Bright moon glow sitting at the top edge of the circle
        float mx = pcx + pr * 0.08f;
        float my = pcy - pr * 0.86f;
        glow.setShader(new RadialGradient(mx, my, pr * 0.42f,
                new int[]{Color.argb(240, 230, 236, 255), Color.argb(140, 190, 210, 255), Color.TRANSPARENT},
                new float[]{0f, 0.28f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(mx, my, pr * 0.42f, glow);
        glow.setShader(null);
        fill.setColor(Color.argb(230, 236, 240, 255));
        c.drawCircle(mx, my, pr * 0.11f, fill);
        c.restore();

        // Thin bright pale-blue rim + soft outer glow
        glow.setShader(new RadialGradient(pcx, pcy, pr * 1.12f,
                new int[]{Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(70, 150, 200, 255), Color.TRANSPARENT},
                new float[]{0f, 0.86f, 0.95f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(pcx, pcy, pr * 1.12f, glow);
        glow.setShader(null);
        ring.setStrokeWidth(Math.max(3f, w * 0.0075f));
        ring.setColor(Color.argb(220, 190, 220, 255));
        c.drawOval(oval, ring);
        ring.setStrokeWidth(Math.max(1.2f, w * 0.0028f));
        ring.setColor(Color.argb(255, 230, 242, 255));
        c.drawOval(oval, ring);

        // Faint icy-blue stone-block wall, stronger at the edges and lower area
        drawStone(c, w, h);

        // Faint blue-lit window-grid panel at the left edge
        drawWindowGrid(c, w, h, t);

        // Keep the lower-centre dark so gold chrome and chat bubbles stay readable
        fill.setShader(new LinearGradient(0, h * 0.55f, 0, h,
                new int[]{Color.TRANSPARENT, Color.argb(140, 0, 0, 4)},
                null, Shader.TileMode.CLAMP));
        c.drawRect(0, h * 0.55f, w, h, fill);
        fill.setShader(null);

        c.restore();
        Callback cb = getCallback();
        if (cb != null) { unscheduleSelf(tick); scheduleSelf(tick, SystemClock.uptimeMillis() + Ui.FRAME_MS); }   // v0.1.7: ~30 fps cap (motion is time-based, so speed is unchanged)
    }

    private android.graphics.Path circlePath(float cx, float cy, float r) {
        android.graphics.Path p = new android.graphics.Path();
        p.addCircle(cx, cy, r, android.graphics.Path.Direction.CW);
        return p;
    }

    private void cloudBlob(Canvas c, float x, float y, float r, int a) {
        cloud.setShader(new RadialGradient(x, y, r,
                Color.argb(a, 150, 170, 200), Color.TRANSPARENT, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, cloud);
        cloud.setShader(null);
    }

    private void drawStone(Canvas c, int w, int h) {
        float bh = Math.max(18f, h * 0.038f);
        float bw = bh * 1.85f;
        stone.setStrokeWidth(Math.max(1f, w * 0.0016f));
        for (int row = 0; row < 14; row++) {
            float y = h - (row + 1) * bh;
            if (y < h * 0.28f) break;
            float inset = (row % 2) * (bw * 0.5f);
            for (int col = -1; col < 10; col++) {
                float x = col * bw + inset;
                // Fade: stronger at the sides and the bottom
                float edge = Math.min(x / (w * 0.22f), (w - x - bw) / (w * 0.18f));
                edge = Math.max(0f, Math.min(1f, edge));
                float bot = Math.max(0f, Math.min(1f, (h - y) / (h * 0.55f)));
                int a = (int) (16 * bot * (0.20f + 0.80f * (1f - edge)));
                if (a < 3) continue;
                stone.setColor(Color.argb(a, 140, 180, 210));
                c.drawRect(x + 2, y + 2, x + bw - 2, y + bh - 2, stone);
            }
        }
    }

    private void drawWindowGrid(Canvas c, int w, int h, float t) {
        float gw = w * 0.16f;
        float pulse = 0.75f + 0.25f * (float) Math.sin(t * 0.4);
        fill.setShader(new LinearGradient(0, 0, gw, 0,
                new int[]{Color.argb((int) (40 * pulse), 60, 110, 170), Color.TRANSPARENT},
                null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, gw, h, fill);
        fill.setShader(null);
        grid.setStrokeWidth(Math.max(1.2f, w * 0.0022f));
        int a = (int) (50 * pulse);
        grid.setColor(Color.argb(a, 150, 200, 255));
        float cell = h * 0.07f;
        for (int i = 0; i < 16; i++) {
            float y = i * cell;
            c.drawLine(0, y, gw * 0.85f, y, grid);
        }
        for (int i = 0; i < 4; i++) {
            float x = (i + 1) * (gw * 0.22f);
            c.drawLine(x, 0, x, h, grid);
        }
        // A couple of panes a little brighter
        fill.setColor(Color.argb((int) (16 * pulse), 120, 180, 230));
        c.drawRect(gw * 0.08f, h * 0.18f, gw * 0.40f, h * 0.30f, fill);
        c.drawRect(gw * 0.08f, h * 0.34f, gw * 0.40f, h * 0.46f, fill);
    }

    @Override public void setAlpha(int alpha) { fill.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { fill.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
