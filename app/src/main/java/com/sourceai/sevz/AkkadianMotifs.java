package com.sourceai.sevz;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.Random;

/**
 * Ancient Mesopotamian (Akkadian) decorative motifs, abstract line art only:
 * eight-pointed star of Shamash/Ishtar, rosette border, stepped ziggurats, a cuneiform-style wedge frieze
 * (random abstract wedges, not real text) and a winged sun disc.
 */
public class AkkadianMotifs implements MotifSet {

    @Override
    public void drawChat(Canvas c, int w, int h, Paint p, float d) {
        float minSide = Math.min(w, h);
        shamashStar(c, w * 0.17f, h * 0.17f, minSide * 0.10f, p);
        rosetteBorder(c, w, 12 * d, 8 * d, 30 * d, p);
        float base = h - 4 * d;
        ziggurats(c, w, base, d, p);
        frieze(c, w, base - 64 * d, d, p);
    }

    @Override
    public void drawLock(Canvas c, int w, int h, Paint p, float d) {
        wingedSun(c, w / 2f, h * 0.13f, Math.min(w, h) * 0.20f, p);
        rosetteBorder(c, w, h - 16 * d, 8 * d, 30 * d, p);
        shamashStar(c, w * 0.12f, h * 0.88f, Math.min(w, h) * 0.06f, p);
        shamashStar(c, w * 0.88f, h * 0.88f, Math.min(w, h) * 0.06f, p);
    }

    /** Disc with 4 straight (pointed) rays and 4 wavy rays between them. */
    static void shamashStar(Canvas c, float cx, float cy, float R, Paint p) {
        c.drawCircle(cx, cy, R * 0.28f, p);
        c.drawCircle(cx, cy, R * 0.18f, p);
        Path path = new Path();
        for (int k = 0; k < 8; k++) {
            double a = Math.toRadians(45 * k - 90);
            double ca = Math.cos(a), sa = Math.sin(a), px = -sa, py = ca;
            float r0 = R * 0.34f;
            if (k % 2 == 0) { // straight pointed ray
                float hw = R * 0.12f;
                path.reset();
                path.moveTo((float) (cx + ca * r0 + px * hw), (float) (cy + sa * r0 + py * hw));
                path.lineTo((float) (cx + ca * R), (float) (cy + sa * R));
                path.lineTo((float) (cx + ca * r0 - px * hw), (float) (cy + sa * r0 - py * hw));
                c.drawPath(path, p);
            } else { // wavy ray: two sinuous lines
                for (int side = -1; side <= 1; side += 2) {
                    path.reset();
                    int steps = 24;
                    for (int i = 0; i <= steps; i++) {
                        float t = i / (float) steps;
                        float r = r0 + (R * 0.92f - r0) * t;
                        float wv = (float) (Math.sin(t * Math.PI * 3) * R * 0.05f) + side * R * 0.05f * (1 - t);
                        float x = (float) (cx + ca * r + px * wv), y = (float) (cy + sa * r + py * wv);
                        if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                    }
                    c.drawPath(path, p);
                }
            }
        }
    }

    /** A horizontal band of small 8-petal rosettes between two rules. */
    static void rosetteBorder(Canvas c, int w, float y, float r, float gap, Paint p) {
        c.drawLine(0, y - r - 3, w, y - r - 3, p);
        c.drawLine(0, y + r + 3, w, y + r + 3, p);
        int n = (int) (w / gap) + 1;
        float off = (w - (n - 1) * gap) / 2f;
        Path petal = new Path();
        for (int i = 0; i < n; i++) {
            float cx = off + i * gap;
            c.drawCircle(cx, y, r * 0.22f, p);
            for (int k = 0; k < 8; k++) {
                double a = Math.toRadians(45 * k);
                float ex = (float) (cx + Math.cos(a) * r), ey = (float) (y + Math.sin(a) * r);
                double a1 = a - 0.35, a2 = a + 0.35;
                petal.reset();
                petal.moveTo((float) (cx + Math.cos(a) * r * 0.25), (float) (y + Math.sin(a) * r * 0.25));
                petal.quadTo((float) (cx + Math.cos(a1) * r * 0.75), (float) (y + Math.sin(a1) * r * 0.75), ex, ey);
                petal.quadTo((float) (cx + Math.cos(a2) * r * 0.75), (float) (y + Math.sin(a2) * r * 0.75),
                        (float) (cx + Math.cos(a) * r * 0.25), (float) (y + Math.sin(a) * r * 0.25));
                c.drawPath(petal, p);
            }
        }
    }

    /** Three stepped ziggurat outlines standing on the bottom edge. */
    static void ziggurats(Canvas c, int w, float base, float d, Paint p) {
        float[][] z = {{0.16f, 0.24f, 44}, {0.52f, 0.34f, 60}, {0.86f, 0.22f, 40}}; // centreX frac, width frac, height dp
        c.drawLine(0, base, w, base, p);
        for (float[] zz : z) {
            float cx = w * zz[0], half = w * zz[1] / 2f, ht = zz[2] * d;
            int steps = 4;
            Path path = new Path();
            path.moveTo(cx - half, base);
            for (int s = 0; s < steps; s++) {
                float hw = half * (1 - s * 0.22f);
                float y0 = base - ht * s / steps, y1 = base - ht * (s + 1) / steps;
                path.lineTo(cx - hw, y0);
                path.lineTo(cx - hw, y1);
                path.lineTo(cx - half * (1 - (s + 1) * 0.22f), y1);
            }
            float topHw = half * (1 - steps * 0.22f) * 0.6f;
            float top = base - ht;
            path.lineTo(cx - topHw, top);
            path.lineTo(cx - topHw, top - 6 * d);
            path.lineTo(cx + topHw, top - 6 * d);
            path.lineTo(cx + topHw, top);
            for (int s = steps - 1; s >= 0; s--) {
                float hw = half * (1 - s * 0.22f);
                float y0 = base - ht * s / steps, y1 = base - ht * (s + 1) / steps;
                path.lineTo(cx + hw, y1);
                path.lineTo(cx + hw, y0);
            }
            path.lineTo(cx + half, base);
            c.drawPath(path, p);
            // central stair
            c.drawLine(cx - 3 * d, base, cx - 2 * d, base - ht, p);
            c.drawLine(cx + 3 * d, base, cx + 2 * d, base - ht, p);
        }
    }

    /** Abstract cuneiform-style wedge marks between two rules (decorative only, not real text). */
    static void frieze(Canvas c, int w, float y, float d, Paint p) {
        float hh = 9 * d;
        c.drawLine(0, y - hh, w, y - hh, p);
        c.drawLine(0, y + hh, w, y + hh, p);
        Random rnd = new Random(2334L);
        Paint fill = new Paint(p);
        fill.setStyle(Paint.Style.FILL);
        float x = 6 * d;
        Path wedge = new Path();
        while (x < w - 6 * d) {
            int kind = rnd.nextInt(3);
            float s = (3 + rnd.nextInt(3)) * d;
            wedge.reset();
            if (kind == 0) { // vertical wedge: head on top
                wedge.moveTo(x - s * 0.6f, y - hh * 0.7f); wedge.lineTo(x + s * 0.6f, y - hh * 0.7f); wedge.lineTo(x, y - hh * 0.7f + s);
                wedge.close(); c.drawPath(wedge, fill); c.drawLine(x, y - hh * 0.7f + s, x, y + hh * 0.7f, p);
            } else if (kind == 1) { // horizontal wedge: head on left
                wedge.moveTo(x, y - s * 0.6f); wedge.lineTo(x, y + s * 0.6f); wedge.lineTo(x + s, y);
                wedge.close(); c.drawPath(wedge, fill); c.drawLine(x + s, y, x + s * 2.4f, y, p);
                x += s * 1.6f;
            } else { // diagonal "winkelhaken"
                wedge.moveTo(x - s * 0.5f, y - s * 0.6f); wedge.lineTo(x + s * 0.7f, y); wedge.lineTo(x - s * 0.5f, y + s * 0.6f);
                wedge.close(); c.drawPath(wedge, p);
            }
            x += (5 + rnd.nextInt(5)) * d;
        }
    }

    /** Winged sun disc: a disc with a ring, layered feathered wings and a tail. */
    static void wingedSun(Canvas c, float cx, float cy, float R, Paint p) {
        float r = R * 0.16f;
        c.drawCircle(cx, cy, r, p);
        c.drawCircle(cx, cy, r * 0.6f, p);
        for (int side = -1; side <= 1; side += 2) {
            for (int layer = 0; layer < 3; layer++) {
                float len = R * (1.0f - layer * 0.18f);
                float yOff = r * (0.1f + layer * 0.45f);
                Path wing = new Path();
                wing.moveTo(cx + side * r * 1.1f, cy - r * 0.2f + yOff);
                wing.quadTo(cx + side * len * 0.6f, cy - r * 1.3f + yOff, cx + side * len, cy - r * 0.9f + yOff);
                wing.lineTo(cx + side * len * 0.92f, cy - r * 0.2f + yOff);
                wing.quadTo(cx + side * len * 0.55f, cy + r * 0.2f + yOff, cx + side * r * 1.1f, cy + r * 0.3f + yOff);
                c.drawPath(wing, p);
                for (int f = 1; f < 6; f++) { // feather lines
                    float t = f / 6f;
                    float fx = cx + side * (r * 1.1f + (len - r * 1.1f) * t);
                    c.drawLine(fx, cy - r * 0.9f * (1 - t * 0.3f) + yOff, fx - side * r * 0.4f, cy + r * 0.2f + yOff, p);
                }
            }
        }
        // tail
        Path tail = new Path();
        tail.moveTo(cx - r * 0.6f, cy + r * 1.1f);
        tail.lineTo(cx, cy + r * 2.4f);
        tail.lineTo(cx + r * 0.6f, cy + r * 1.1f);
        c.drawPath(tail, p);
    }
}
