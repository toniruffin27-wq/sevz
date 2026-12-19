package com.sourceai.sevz;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/**
 * 0.1.31 classic Source background layer for the luxury pages (Command Center, Connectors, Device access, Live voice)
 * and the 0110 lock screen: crisp metallic-gold Sri Yantra and tetrahedrons / star tetrahedron (Merkaba), continuously
 * rotating clockwise and counter-clockwise, redrawn on every display frame (60/120 Hz via postInvalidateOnAnimation).
 * Decorative only: never clickable, never focusable, and it does not consume touches, so everything above stays usable.
 */
final class SacredGeometryView extends View {
    private final float dens;
    private final long t0 = SystemClock.uptimeMillis();
    private final Sacred.Art yantraBig, yantraSmall, tetraA, tetraB, merkaba;
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean running = true;

    SacredGeometryView(Context c) {
        super(c);
        dens = c.getResources().getDisplayMetrics().density;
        setClickable(false); setFocusable(false); setEnabled(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        float a = 0.62f, sw = 1.1f;
        yantraBig = new Sacred.Art(Sacred.Kind.SRI_YANTRA, a, Sacred.Place.CENTER, 1f, dens, sw, 0xD4AF5A);
        yantraSmall = new Sacred.Art(Sacred.Kind.SRI_YANTRA, a * 0.85f, Sacred.Place.CENTER, 1f, dens, sw, 0xC69D45);
        tetraA = new Sacred.Art(Sacred.Kind.TETRAHEDRON, a, Sacred.Place.CENTER, 1f, dens, sw, 0xD4AF5A);
        tetraB = new Sacred.Art(Sacred.Kind.TETRAHEDRON, a, Sacred.Place.CENTER, 1f, dens, sw, 0xC69D45);
        merkaba = new Sacred.Art(Sacred.Kind.STAR_TETRAHEDRON, a, Sacred.Place.CENTER, 1f, dens, sw, 0xD4AF5A);
        ring.setStyle(Paint.Style.STROKE);
    }

    /** Clockwise degrees per second (negative = counter-clockwise). Alternating directions across the shapes. */
    static final float SPIN_YANTRA_BIG = 1.5f, SPIN_MERKABA = -2.2f, SPIN_TETRA_A = 3.0f, SPIN_YANTRA_SMALL = -3.6f, SPIN_TETRA_B = 4.5f;

    void setRunning(boolean on) { running = on; if (on) postInvalidateOnAnimation(); }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); running = true; postInvalidateOnAnimation(); }
    @Override protected void onDetachedFromWindow() { running = false; super.onDetachedFromWindow(); }
    @Override protected void onWindowVisibilityChanged(int v) { super.onWindowVisibilityChanged(v); if (v == VISIBLE) postInvalidateOnAnimation(); }

    private static void place(Canvas c, Sacred.Art art, float cx, float cy, float size, float deg) {
        c.save();
        c.rotate(deg, cx, cy);
        art.setBounds((int) (cx - size / 2), (int) (cy - size / 2), (int) (cx + size / 2), (int) (cy + size / 2));
        art.draw(c);
        c.restore();
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        boolean moving = running && CelestialView.motionAllowed();
        float t = moving ? (SystemClock.uptimeMillis() - t0) / 1000f : 2f;
        float m = Math.min(w, h);
        float cx = w / 2f, cy = h * 0.52f, F = m * 0.86f;
        place(c, yantraBig, cx, cy, F, t * SPIN_YANTRA_BIG);                                   // clockwise
        place(c, merkaba, w * 0.16f, h * 0.82f, m * 0.40f, t * SPIN_MERKABA);                 // counter-clockwise
        place(c, tetraA, w * 0.14f, h * 0.16f, m * 0.22f, t * SPIN_TETRA_A);                  // clockwise
        place(c, yantraSmall, w * 0.87f, h * 0.18f, m * 0.24f, t * SPIN_YANTRA_SMALL);        // counter-clockwise
        place(c, tetraB, w * 0.86f, h * 0.86f, m * 0.18f, t * SPIN_TETRA_B);                  // clockwise
        // thin metallic-gold ring frame with a soft gleam sweeping around it
        float gleam = (float) (0.5 + 0.5 * Math.sin(t * 0.6));
        ring.setStrokeWidth(0.9f * dens);
        ring.setShader(new LinearGradient(cx - F / 2, cy - F / 2, cx + F / 2, cy + F / 2,
                new int[]{Color.argb(90, 198, 157, 69), Color.argb((int) (110 + 70 * gleam), 212, 175, 90), Color.argb(90, 198, 157, 69)}, null, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, F * 0.60f, ring);
        c.drawCircle(cx, cy, F * 0.63f, ring);
        ring.setShader(null);
        if (moving && getWindowVisibility() == VISIBLE) postInvalidateOnAnimation();
    }
}
