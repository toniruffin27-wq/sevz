package com.sourceai.sevz;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** Programmatic gold sacred-geometry drawables (line art only). */
public final class Sacred {
    private Sacred() {}
    static final int GOLD_RGB = 0xD4AF37;

    public enum Kind { FLOWER_OF_LIFE, METATRON, SEED_OF_LIFE, SRI_YANTRA, HEXAGRAM, DIVIDER, TETRAHEDRON, STAR_TETRAHEDRON, ICOSAHEDRON }

    /** Where the figure sits inside its bounds. */
    public enum Place { CENTER, TOP_RIGHT }

    public static class Art extends Drawable {
        private final Kind kind; private final Place place;
        private final float scale; // figure size as fraction of min(w,h)
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;

        public Art(Kind kind, float alpha, Place place, float scale, float density, float strokeDp) {
            this(kind, alpha, place, scale, density, strokeDp, GOLD_RGB);
        }

        public Art(Kind kind, float alpha, Place place, float scale, float density, float strokeDp, int rgb) {
            this.kind = kind; this.place = place; this.scale = scale; this.density = density;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(strokeDp * density);
            p.setColor(((int) (Math.min(1f, alpha) * 255) << 24) | (rgb & 0xFFFFFF));
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            if (kind == Kind.DIVIDER) { divider(c, b); return; }
            float size = Math.min(w, h) * scale;
            float cx, cy;
            if (place == Place.TOP_RIGHT) { cx = b.right - size * 0.55f; cy = b.top + h * 0.12f + size * 0.5f; }
            else { cx = b.exactCenterX(); cy = b.exactCenterY(); }
            float R = size / 2f;
            switch (kind) {
                case FLOWER_OF_LIFE: flower(c, cx, cy, R); break;
                case METATRON: metatron(c, cx, cy, R); break;
                case SEED_OF_LIFE: seed(c, cx, cy, R); break;
                case SRI_YANTRA: sriYantra(c, cx, cy, R); break;
                case HEXAGRAM: hexagram(c, cx, cy, R); break;
                case TETRAHEDRON: tetrahedron(c, cx, cy, R, false); break;
                case STAR_TETRAHEDRON: tetrahedron(c, cx, cy, R, true); break;
                case ICOSAHEDRON: icosahedron(c, cx, cy, R); break;
                default: break;
            }
        }

        /** 19 circles on a hex lattice (centre, 6 at r, 6 at r*sqrt3, 6 at 2r) inside a bounding circle of 3r. */
        private void flower(Canvas c, float cx, float cy, float R) {
            float r = R / 3f;
            c.drawCircle(cx, cy, r, p);
            for (int k = 0; k < 6; k++) {
                double a = Math.toRadians(60 * k), a2 = Math.toRadians(60 * k + 30);
                c.drawCircle(cx + (float) (r * Math.cos(a)), cy + (float) (r * Math.sin(a)), r, p);
                c.drawCircle(cx + (float) (2 * r * Math.cos(a)), cy + (float) (2 * r * Math.sin(a)), r, p);
                c.drawCircle(cx + (float) (r * Math.sqrt(3) * Math.cos(a2)), cy + (float) (r * Math.sqrt(3) * Math.sin(a2)), r, p);
            }
            c.drawCircle(cx, cy, 3 * r, p);
        }

        /** 7 circles + bounding circle. */
        private void seed(Canvas c, float cx, float cy, float R) {
            float r = R / 2f;
            c.drawCircle(cx, cy, r, p);
            for (int k = 0; k < 6; k++) {
                double a = Math.toRadians(60 * k - 90);
                c.drawCircle(cx + (float) (r * Math.cos(a)), cy + (float) (r * Math.sin(a)), r, p);
            }
            c.drawCircle(cx, cy, 2 * r, p);
        }

        /** 13 circles (Fruit of Life layout) with all 78 centre-to-centre lines. */
        private void metatron(Canvas c, float cx, float cy, float R) {
            float s = R / 2.5f; // spacing; outer centres at 2s, circle radius s/2
            float[] xs = new float[13], ys = new float[13];
            xs[0] = cx; ys[0] = cy;
            for (int k = 0; k < 6; k++) {
                double a = Math.toRadians(60 * k - 90);
                xs[1 + k] = cx + (float) (s * Math.cos(a)); ys[1 + k] = cy + (float) (s * Math.sin(a));
                xs[7 + k] = cx + (float) (2 * s * Math.cos(a)); ys[7 + k] = cy + (float) (2 * s * Math.sin(a));
            }
            for (int i = 0; i < 13; i++) c.drawCircle(xs[i], ys[i], s / 2f, p);
            for (int i = 0; i < 13; i++) for (int j = i + 1; j < 13; j++) c.drawLine(xs[i], ys[i], xs[j], ys[j], p);
        }

        private void hexagram(Canvas c, float cx, float cy, float R) {
            Path t = new Path();
            for (int up = 0; up < 2; up++) {
                t.reset();
                for (int k = 0; k < 3; k++) {
                    double a = Math.toRadians(120 * k + (up == 0 ? -90 : 90));
                    float x = cx + (float) (R * Math.cos(a)), y = cy + (float) (R * Math.sin(a));
                    if (k == 0) t.moveTo(x, y); else t.lineTo(x, y);
                }
                t.close();
                c.drawPath(t, p);
            }
        }

        /** Stylised Sri Yantra: 4 upward + 5 downward interlocking triangles, bindu, 8- and 16-petal lotus rings, 3 circles and a square gate (bhupura). */
        private void sriYantra(Canvas c, float cx, float cy, float S) {
            float R = S / 2.1f; // triangle circle radius; gate half-side ~ 2.05R fits in S
            // {baseY, apexY, halfWidthFactor} in units of R; downward triangles have base above apex
            float[][] down = {{-0.80f, 0.98f, 1f}, {-0.60f, 0.74f, 0.92f}, {-0.36f, 0.56f, 0.80f}, {-0.16f, 0.40f, 0.66f}, {0.02f, 0.24f, 0.36f}};
            float[][] up = {{0.80f, -0.98f, 1f}, {0.58f, -0.72f, 0.92f}, {0.40f, -0.50f, 0.80f}, {0.22f, -0.30f, 0.62f}};
            Path t = new Path();
            for (float[][] set : new float[][][]{down, up}) {
                for (float[] tr : set) {
                    float by = tr[0], ay = tr[1];
                    float hw = (float) Math.sqrt(Math.max(0, 1 - by * by)) * tr[2] * R;
                    t.reset();
                    t.moveTo(cx - hw, cy + by * R);
                    t.lineTo(cx + hw, cy + by * R);
                    t.lineTo(cx, cy + ay * R);
                    t.close();
                    c.drawPath(t, p);
                }
            }
            Paint dot = new Paint(p); dot.setStyle(Paint.Style.FILL);
            c.drawCircle(cx, cy + 0.12f * R, 2.2f * density, dot); // bindu
            c.drawCircle(cx, cy, R * 1.02f, p);
            petals(c, cx, cy, R * 1.04f, R * 1.30f, 8);
            c.drawCircle(cx, cy, R * 1.32f, p);
            petals(c, cx, cy, R * 1.34f, R * 1.58f, 16);
            for (float k : new float[]{1.62f, 1.68f, 1.74f}) c.drawCircle(cx, cy, R * k, p);
            gate(c, cx, cy, R * 2.0f, R * 0.32f, R * 0.12f);
            gate(c, cx, cy, R * 1.92f, R * 0.26f, R * 0.08f);
        }

        private void petals(Canvas c, float cx, float cy, float r0, float r1, int n) {
            Path pp = new Path();
            double half = Math.PI / n;
            for (int i = 0; i < n; i++) {
                double a = 2 * Math.PI * i / n - Math.PI / 2;
                pp.reset();
                pp.moveTo(cx + (float) (r0 * Math.cos(a - half)), cy + (float) (r0 * Math.sin(a - half)));
                pp.quadTo(cx + (float) (r1 * 1.08 * Math.cos(a - half * 0.5)), cy + (float) (r1 * 1.08 * Math.sin(a - half * 0.5)),
                        cx + (float) (r1 * Math.cos(a)), cy + (float) (r1 * Math.sin(a)));
                pp.quadTo(cx + (float) (r1 * 1.08 * Math.cos(a + half * 0.5)), cy + (float) (r1 * 1.08 * Math.sin(a + half * 0.5)),
                        cx + (float) (r0 * Math.cos(a + half)), cy + (float) (r0 * Math.sin(a + half)));
                c.drawPath(pp, p);
            }
        }

        /** Square with a T-shaped gate in the middle of each side. */
        private void gate(Canvas c, float cx, float cy, float h, float gw, float gd) {
            Path g = new Path();
            // build one side (top) as points, then rotate 4 times
            float[][] side = {{-h, -h}, {-gw, -h}, {-gw, -h - gd}, {-gw * 1.6f, -h - gd}, {-gw * 1.6f, -h - 2.2f * gd},
                    {gw * 1.6f, -h - 2.2f * gd}, {gw * 1.6f, -h - gd}, {gw, -h - gd}, {gw, -h}};
            boolean first = true;
            for (int r = 0; r < 4; r++) {
                for (float[] pt : side) {
                    float x = pt[0], y = pt[1], rx, ry;
                    switch (r) { case 0: rx = x; ry = y; break; case 1: rx = -y; ry = x; break; case 2: rx = -x; ry = -y; break; default: rx = y; ry = -x; }
                    if (first) { g.moveTo(cx + rx, cy + ry); first = false; } else g.lineTo(cx + rx, cy + ry);
                }
            }
            g.close();
            c.drawPath(g, p);
        }

        /** 0.1.31 tetrahedron (3D wireframe: outer triangle + three edges to the inner vertex) or, for the Merkaba, the
         *  star tetrahedron: upward + downward tetrahedra interlaced (hexagram outline with both inner vertices joined). */
        private void tetrahedron(Canvas c, float cx, float cy, float R, boolean star) {
            float r = R * 0.92f;
            Path t = new Path();
            tri(t, cx, cy, r, true);
            c.drawPath(t, p);
            float ix = cx, iy = cy + r * 0.18f;
            for (int k = 0; k < 3; k++) {
                double a = Math.toRadians(-90 + 120 * k);
                c.drawLine(ix, iy, cx + (float) (r * Math.cos(a)), cy + (float) (r * Math.sin(a)), p);
            }
            if (star) {
                t.reset(); tri(t, cx, cy, r, false); c.drawPath(t, p);
                float jx = cx, jy = cy - r * 0.18f;
                for (int k = 0; k < 3; k++) {
                    double a = Math.toRadians(90 + 120 * k);
                    c.drawLine(jx, jy, cx + (float) (r * Math.cos(a)), cy + (float) (r * Math.sin(a)), p);
                }
            }
        }
        private static void tri(Path t, float cx, float cy, float r, boolean up) {
            double off = up ? -90 : 90;
            for (int k = 0; k < 3; k++) {
                double a = Math.toRadians(off + 120 * k);
                float x = cx + (float) (r * Math.cos(a)), y = cy + (float) (r * Math.sin(a));
                if (k == 0) t.moveTo(x, y); else t.lineTo(x, y);
            }
            t.close();
        }


        /** 0.1.32 3D icosahedron wireframe (orthographic projection): outer hexagon, inner triangle, vertex spokes. */
        private void icosahedron(Canvas c, float cx, float cy, float R) {
            float[][] v = new float[12][];
            double phi = (1 + Math.sqrt(5)) / 2;
            int n = 0;
            for (int s1 = -1; s1 <= 1; s1 += 2) for (int s2 = -1; s2 <= 1; s2 += 2) {
                v[n++] = new float[]{0, (float) s1, (float) (s2 * phi)};
                v[n++] = new float[]{(float) s1, (float) (s2 * phi), 0};
                v[n++] = new float[]{(float) (s1 * phi), 0, (float) s2};
            }
            // slight tilt so the projection reads as a solid, matching the reference
            double ax = Math.toRadians(12), ay = Math.toRadians(18);
            float[] px = new float[12], py = new float[12];
            float maxr = 0;
            for (int i = 0; i < 12; i++) {
                double x = v[i][0], y = v[i][1], z = v[i][2];
                double y1 = y * Math.cos(ax) - z * Math.sin(ax), z1 = y * Math.sin(ax) + z * Math.cos(ax);
                double x2 = x * Math.cos(ay) + z1 * Math.sin(ay);
                px[i] = (float) x2; py[i] = (float) -y1;
                maxr = Math.max(maxr, (float) Math.hypot(px[i], py[i]));
            }
            float k = R * 0.92f / maxr;
            double edge = 2.0; // adjacent vertices are 2 apart in these coordinates
            for (int i = 0; i < 12; i++) for (int j = i + 1; j < 12; j++) {
                double dx = v[i][0] - v[j][0], dy = v[i][1] - v[j][1], dz = v[i][2] - v[j][2];
                if (Math.abs(Math.sqrt(dx * dx + dy * dy + dz * dz) - edge) < 0.01)
                    c.drawLine(cx + px[i] * k, cy + py[i] * k, cx + px[j] * k, cy + py[j] * k, p);
            }
            c.drawCircle(cx, cy, R * 0.98f, faintCircle());
        }
        private Paint faintCircle() { Paint q = new Paint(p); q.setAlpha(Math.max(40, p.getAlpha() / 2)); return q; }

        /** Thin gold line with small circle nodes. */
        private void divider(Canvas c, Rect b) {
            float y = b.exactCenterY();
            float gap = 36 * density, nr = 2.5f * density;
            Paint fill = new Paint(p); fill.setStyle(Paint.Style.FILL);
            c.drawLine(b.left, y, b.right, y, p);
            int n = Math.max(2, (int) (b.width() / gap));
            float step = b.width() / (float) n;
            for (int i = 0; i <= n; i++) {
                float x = b.left + i * step;
                if (i == n / 2) { c.drawCircle(x, y, nr * 1.6f, fill); c.drawCircle(x, y, nr * 2.6f, p); }
                else c.drawCircle(x, y, nr, (i % 2 == 0) ? fill : p);
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
