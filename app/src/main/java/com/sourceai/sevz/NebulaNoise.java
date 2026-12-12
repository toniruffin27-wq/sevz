package com.sourceai.sevz;

import java.util.Random;

/**
 * v0.1.23: pure-Java, Android-free procedural deep-space textures for the plasma star orb.
 * Everything is built from periodic (seamlessly tileable) value noise, so the textures can drift
 * forever inside the orb without a visible seam. Output is an 8-bit density map (0..255).
 */
final class NebulaNoise {
    private NebulaNoise() {}

    private static final int OCTAVES = 6;      // lattice frequencies 4, 8, 16, 32, 64, 128 cells per tile
    private static final int BASE = 4;

    private static final class Lattice {
        final float[][] g = new float[OCTAVES][];
        final int[] f = new int[OCTAVES];
        Lattice(long seed) {
            Random r = new Random(seed);
            for (int o = 0; o < OCTAVES; o++) {
                f[o] = BASE << o;
                g[o] = new float[f[o] * f[o]];
                for (int i = 0; i < g[o].length; i++) g[o][i] = r.nextFloat();
            }
        }
        float octave(int o, float u, float v) {
            int n = f[o];
            float x = u * n, y = v * n;
            int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
            float fx = x - xi, fy = y - yi;
            fx = fx * fx * fx * (fx * (fx * 6f - 15f) + 10f);
            fy = fy * fy * fy * (fy * (fy * 6f - 15f) + 10f);
            int x0 = ((xi % n) + n) % n, x1 = (x0 + 1) % n, y0 = ((yi % n) + n) % n, y1 = (y0 + 1) % n;
            float a = g[o][y0 * n + x0], b = g[o][y0 * n + x1], c = g[o][y1 * n + x0], d = g[o][y1 * n + x1];
            float top = a + (b - a) * fx, bot = c + (d - c) * fx;
            return top + (bot - top) * fy;
        }
        /** Fractal sum, normalised to 0..1, using octaves [from, OCTAVES). */
        float fbm(float u, float v, int from) {
            float amp = 1f, sum = 0f, norm = 0f;
            for (int o = from; o < OCTAVES; o++) { sum += amp * octave(o, u, v); norm += amp; amp *= 0.52f; }
            return sum / norm;
        }
    }

    /** v^2.5 without Math.pow (fast sharp power for bright veins). */
    private static float sharp(float v) { return v * v * (float) Math.sqrt(v); }

    static float smooth(float e0, float e1, float x) {
        float t = Math.max(0f, Math.min(1f, (x - e0) / (e1 - e0)));
        return t * t * (3f - 2f * t);
    }

    private static float fract(float x) { return x - (float) Math.floor(x); }

    /** Soft volumetric cloud density (domain-warped fractal noise), seamlessly tileable. */
    static byte[] cloud(int n, long seed) {
        Lattice a = new Lattice(seed), w = new Lattice(seed * 31 + 7);
        byte[] out = new byte[n * n];
        for (int y = 0; y < n; y++) {
            float v = (y + 0.5f) / n;
            for (int x = 0; x < n; x++) {
                float u = (x + 0.5f) / n;
                float wu = fract(u + 0.16f * (w.fbm(u, v, 0) - 0.5f) * 2f);
                float wv = fract(v + 0.16f * (w.fbm(v + 0.37f, u + 0.61f, 0) - 0.5f) * 2f);
                float d = a.fbm(wu, wv, 0);
                float s = smooth(0.36f, 0.80f, d);
                s = (float) Math.pow(s, 1.25);
                out[y * n + x] = (byte) Math.round(255f * s);
            }
        }
        return out;
    }

    /** Thin glowing plasma filaments / dust lanes (ridged noise), patchy, seamlessly tileable. */
    static byte[] ridge(int n, long seed) {
        Lattice a = new Lattice(seed), w = new Lattice(seed * 17 + 3), e = new Lattice(seed * 5 + 11);
        byte[] out = new byte[n * n];
        for (int y = 0; y < n; y++) {
            float v = (y + 0.5f) / n;
            for (int x = 0; x < n; x++) {
                float u = (x + 0.5f) / n;
                float wu = fract(u + 0.2f * (w.fbm(u, v, 0) - 0.5f) * 2f);
                float wv = fract(v + 0.2f * (w.fbm(v + 0.21f, u + 0.77f, 0) - 0.5f) * 2f);
                float d = a.fbm(wu, wv, 1);
                float r = 1f - Math.abs(2f * d - 1f);
                r = r * r;
                r = r * r * r;                               // thin lane
                float env = smooth(0.38f, 0.72f, e.fbm(u, v, 0));
                out[y * n + x] = (byte) Math.round(255f * Math.min(1f, r * 1.15f * env));
            }
        }
        return out;
    }

    /**
     * v0.1.23: radial electric-plasma tendrils. Ridged multifractal noise sampled in polar space
     * (angle around, radius along) so lacy, crinkly ionised-gas filaments erupt outward from the centre
     * in a square texture. Dense and bright near the core, finer and fainter toward the rim, alpha 0 at
     * and beyond radius 1 (no edge). Rotating it about its centre keeps it seamless.
     */
    static byte[] plasma(int n, long seed) {
        Lattice a = new Lattice(seed), w = new Lattice(seed * 13 + 5), m = new Lattice(seed * 3 + 1);
        float half = n / 2f;
        float[] d = new float[n * n];
        float max = 1e-6f;
        for (int y = 0; y < n; y++) {
            float dy = (y + 0.5f - half) / half;
            for (int x = 0; x < n; x++) {
                float dx = (x + 0.5f - half) / half;
                float rho = (float) Math.sqrt(dx * dx + dy * dy);
                if (rho >= 1f) continue;
                float u = (float) (Math.atan2(dy, dx) / (2 * Math.PI)) + 0.5f;
                float v = rho * 0.25f;                                   // radial features are ~5x longer than wide
                float wu = fract(u + 0.030f * (w.fbm(u, v * 2.5f, 0) - 0.5f) * 2f * (0.3f + rho));   // swirl / crinkle
                float wv = v + 0.020f * (w.fbm(v + 0.31f, u + 0.17f, 1) - 0.5f) * 2f;
                float sum = 0f, amp = 1f, norm = 0f, weight = 1f;
                for (int o = 1; o < OCTAVES; o++) {
                    float nz = a.octave(o, wu, wv);
                    float r = 1f - Math.abs(2f * nz - 1f);               // ridge
                    r *= r;
                    r *= weight;
                    weight = Math.max(0f, Math.min(1f, r * 2f));
                    float rw = o <= 2 ? (1f - 0.55f * rho) : (0.7f + 1.3f * rho);   // coarse veins near the core, finer lace outward
                    sum += r * amp * rw; norm += amp;
                    amp *= 0.66f;
                }
                float val = sum / norm;
                float mist = 0.30f * smooth(0.3f, 0.8f, m.fbm(u, v * 2f, 0));
                val = val + mist * (1f - rho) * 0.25f;
                d[y * n + x] = val;
                if (val > max) max = val;
            }
        }
        byte[] out = new byte[n * n];
        for (int y = 0; y < n; y++) {
            float dy = (y + 0.5f - half) / half;
            for (int x = 0; x < n; x++) {
                float dx = (x + 0.5f - half) / half;
                float rho = (float) Math.sqrt(dx * dx + dy * dy);
                if (rho >= 1f) continue;
                float val = sharp(d[y * n + x] / max);    // sharp power: bright veins, quiet gaps
                float env = ((1f - rho) * (1f + 0.15f * rho)) * smooth(0f, 0.06f, rho + 0.02f);
                out[y * n + x] = (byte) Math.round(255f * Math.min(1f, val * 2.4f * env));
            }
        }
        return out;
    }
}
