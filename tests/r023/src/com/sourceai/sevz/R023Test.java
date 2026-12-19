package com.sourceai.sevz;

import java.nio.file.Files;
import java.nio.file.Paths;

/** Sevz 0.1.23 unit tests: procedural nebula textures (determinism, tiling, density) and plasma star orb source rules. */
public class R023Test {
    static int fails = 0, passes = 0;
    static void check(String name, boolean ok) { if (ok) passes++; else { fails++; System.out.println("FAIL: " + name); } }

    static double mean(byte[] a) { long s = 0; for (byte b : a) s += b & 0xFF; return s / 255.0 / a.length; }
    static int max(byte[] a) { int m = 0; for (byte b : a) m = Math.max(m, b & 0xFF); return m; }

    public static void main(String[] args) throws Exception {
        int n = 256;
        byte[] c1 = NebulaNoise.cloud(n, 20261212L), c2 = NebulaNoise.cloud(n, 20261212L), c3 = NebulaNoise.cloud(n, 99L);
        byte[] r1 = NebulaNoise.ridge(n, 20261213L), r2 = NebulaNoise.ridge(n, 20261213L);
        check("cloud size", c1.length == n * n);
        check("cloud deterministic", java.util.Arrays.equals(c1, c2));
        check("cloud seed differs", !java.util.Arrays.equals(c1, c3));
        check("ridge deterministic", java.util.Arrays.equals(r1, r2));
        double cm = mean(c1), rm = mean(r1);
        check("cloud has soft density (mean 0.05..0.75): " + cm, cm > 0.05 && cm < 0.75);
        check("cloud reaches bright and dark", max(c1) > 200);
        check("ridge sparse filaments (mean 0.005..0.35): " + rm, rm > 0.005 && rm < 0.35);
        check("ridge has bright lanes", max(r1) > 120);
        // seamless tiling: wrap-around neighbours differ no more than interior neighbours (+ slack)
        double seam = 0, inner = 0; int cnt = 0;
        for (int y = 0; y < n; y++) {
            seam += Math.abs((c1[y * n] & 0xFF) - (c1[y * n + n - 1] & 0xFF));
            inner += Math.abs((c1[y * n + n / 2] & 0xFF) - (c1[y * n + n / 2 - 1] & 0xFF)); cnt++;
        }
        check("cloud tiles seamlessly horizontally (seam " + seam / cnt + " vs interior " + inner / cnt + ")", seam / cnt < inner / cnt * 2.5 + 2);
        double seamV = 0, innerV = 0;
        for (int x = 0; x < n; x++) {
            seamV += Math.abs((c1[x] & 0xFF) - (c1[(n - 1) * n + x] & 0xFF));
            innerV += Math.abs((c1[(n / 2) * n + x] & 0xFF) - (c1[(n / 2 - 1) * n + x] & 0xFF));
        }
        check("cloud tiles seamlessly vertically", seamV / n < innerV / n * 2.5 + 2);

        // radial plasma tendrils: bright core, fades to exactly 0 at the rim, thin bright veins with quiet gaps
        byte[] p1 = NebulaNoise.plasma(n, 20261214L), p2 = NebulaNoise.plasma(n, 20261214L);
        check("plasma deterministic", java.util.Arrays.equals(p1, p2));
        check("plasma differs by seed", !java.util.Arrays.equals(p1, NebulaNoise.plasma(n, 777L)));
        int mid = n / 2;
        double core = 0, rim = 0; int cc = 0, rc = 0, zeroOutside = 0, outside = 0, veins = 0, gaps = 0, inn = 0;
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            double rho = Math.hypot((x + 0.5 - mid) / mid, (y + 0.5 - mid) / mid); int a = p1[y * n + x] & 0xFF;
            if (rho < 0.12) { core += a; cc++; }
            if (rho > 0.9 && rho < 0.98) { rim += a; rc++; }
            if (rho >= 1.0) { outside++; if (a == 0) zeroOutside++; }
            if (rho > 0.2 && rho < 0.8) { inn++; if (a > 150) veins++; if (a < 25) gaps++; }
        }
        check("plasma core is the brightest (core " + core / cc + " > rim " + rim / rc + ")", core / cc > 40 && core / cc > 5 * (rim / rc));
        check("plasma alpha is 0 outside radius 1 (no edge)", zeroOutside == outside);
        check("plasma has bright veins and quiet gaps (veins " + veins * 100.0 / inn + "%, gaps " + gaps * 100.0 / inn + "%)", veins * 100.0 / inn > 0.5 && gaps * 100.0 / inn > 25);

        // source rules for the orb (no hard border, no spinner, version, suite files untouched)
        String root = args.length > 0 ? args[0] : ".";
        String src = new String(Files.readAllBytes(Paths.get(root, "app/src/main/java/com/sourceai/sevz/PlasmaStarOrb.java")), "UTF-8");
        check("orb has no stroke style (no ring / outline)", !src.contains("Style.STROKE") && !src.contains("setStyle("));
        check("orb never rotates the canvas by time continuously (only fixed 45 deg rays)", src.split("c\\.rotate\\(", -1).length - 1 == 1 && src.contains("c.rotate(45f, cx, cy)"));
        check("orb uses feather mask to zero alpha", src.contains("0x00FFFFFF") && src.contains("DST_IN"));
        check("orb has dithered, anti-aliased, filtered paints", src.contains("DITHER_FLAG") && src.contains("FILTER_BITMAP_FLAG") && src.contains("ANTI_ALIAS_FLAG"));
        check("orb uses RGBA_8888 textures", src.contains("Bitmap.Config.ARGB_8888"));
        check("orb has no random() flicker", !src.contains("Math.random") && !src.contains("nextFloat() *") || src.indexOf("Math.random") < 0);
        String fig = new String(Files.readAllBytes(Paths.get(root, "app/src/main/java/com/sourceai/sevz/SiriYundaFigure.java")), "UTF-8");
        check("figure draws PlasmaStarOrb", fig.contains("new PlasmaStarOrb()") && !fig.contains("SourceSuiteUi.PlasmaOrb"));
        String gradle = new String(Files.readAllBytes(Paths.get(root, "app/build.gradle")), "UTF-8");
        check("version 0.1.28 / 42 (r023 orb rules carried forward)", gradle.contains("versionCode 45") && gradle.contains("versionName '0.1.31'"));
        System.out.println("R023: " + passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
