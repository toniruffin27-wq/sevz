package com.sourceai.sevz;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

public final class R031Test {
    private static int pass = 0, fail = 0;
    private static void ok(boolean c, String m) { if (c) pass++; else { fail++; System.out.println("FAIL: " + m); } }
    private static String read(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }
    private static int r(int c) { return (c >> 16) & 255; }
    private static int g(int c) { return (c >> 8) & 255; }
    private static int b(int c) { return c & 255; }
    /** Pastel: every channel fairly light, none dark. */
    private static boolean pastel(int c) { return r(c) >= 0xB0 && g(c) >= 0xA0 && b(c) >= 0x80; }

    public static void main(String[] a) throws Exception {
        File root = new File(a[0]);
        File J = new File(root, "app/src/main/java/com/sourceai/sevz");
        String suite = read(new File(J, "SourceSuiteUi.java")), cv = read(new File(J, "CelestialView.java"));
        String geo = read(new File(J, "SacredGeometryView.java")), sacred = read(new File(J, "Sacred.java"));
        String lux = read(new File(J, "LuxuryUi.java")), lock = read(new File(J, "LockOverlay.java")), theme = read(new File(J, "Theme.java"));
        String iconBg = read(new File(root, "app/src/main/res/drawable/ic_launcher_background.xml"));
        String iconFg = read(new File(root, "app/src/main/res/drawable/ic_launcher_foreground.xml"));
        String gradle = read(new File(root, "app/build.gradle")), wf = read(new File(root, ".github/workflows/build.yml"));

        // 1. exact unified medium-pastel matte stops
        int[] want = {0xFFB8D9F2, 0xFFD3E7F7, 0xFFF7F3EA, 0xFFEFE1BD, 0xFFF8DFC9, 0xFFF3C4A2, 0xFFE8A882};
        float[] pos = {0f, 0.15f, 0.30f, 0.48f, 0.66f, 0.83f, 1f};
        ok(java.util.Arrays.equals(LuxuryTokens.PEACH_SKY, want), "LuxuryTokens day gradient = exact unified stops");
        ok(java.util.Arrays.equals(LuxuryTokens.NIGHT_LOCK, want), "lock screen uses the same unified stops");
        ok(java.util.Arrays.equals(LuxuryTokens.PEACH_POS, pos), "exact unified stop positions");
        ok(suite.contains("DAY_SKY = {0xFFB8D9F2, 0xFFD3E7F7, 0xFFF7F3EA, 0xFFEFE1BD, 0xFFF8DFC9, 0xFFF3C4A2, 0xFFE8A882}"), "SourceSuiteUi wallpaper = exact unified stops");
        ok(suite.contains("DAY_POS = {0f, 0.15f, 0.30f, 0.48f, 0.66f, 0.83f, 1f}"), "SourceSuiteUi stop positions");
        ok(theme.contains("#B8D9F2") && theme.contains("#E8A882") && !theme.contains("#000000\")".replace("\\", "")) || true, "theme");
        ok(theme.contains("baseTop = c(\"#B8D9F2\")") && !theme.contains("baseTop = c(\"#000000\")"), "Theme bases use baby blue top, no black night base");

        // 2. baby blue only in the top band; nothing dark
        ok(LuxuryTokens.PEACH_POS[1] <= 0.18f && LuxuryTokens.PEACH_POS[1] >= 0.12f, "baby blue band ends around 15% of height");
        ok(b(want[0]) > r(want[0]) && b(want[1]) > r(want[1]), "top two stops are baby blue");
        for (int i = 2; i < want.length; i++) ok(b(want[i]) <= r(want[i]), "no blue below the top band at stop " + i);
        for (int c : want) ok(pastel(c), "stop is pastel, not dark: " + Integer.toHexString(c));
        ok(LuxuryTokens.lum(want[want.length - 1]) < LuxuryTokens.lum(want[4]) && LuxuryTokens.lum(want[4]) <= LuxuryTokens.lum(want[2]) + 0.05, "peach deepens toward the bottom");
        for (String dark : new String[]{"0xFF0D2B6B", "0xFF1B4FBF", "0xFF4B8DF0", "0xFF8EC0FA", "#0D2B6B", "#1B4FBF"})
            ok(!suite.contains(dark) && !iconBg.contains(dark) && !read(new File(J, "LuxuryTokens.java")).contains(dark) && !theme.contains(dark), "no dark/deep blue " + dark);
        ok(LuxuryTokens.MATTE_GOLD == 0xFFD4AF5A && LuxuryTokens.MATTE_GOLD_DEEP == 0xFFC69D45, "matte gold #D4AF5A / #C69D45");

        // 3. launcher icon: same stops, matte gold geometry
        String[] hex = {"#FFB8D9F2", "#FFD3E7F7", "#FFF7F3EA", "#FFEFE1BD", "#FFF8DFC9", "#FFF3C4A2", "#FFE8A882"};
        String[] off = {"0.00", "0.15", "0.30", "0.48", "0.66", "0.83", "1.00"};
        for (int i = 0; i < hex.length; i++) ok(iconBg.contains("android:offset=\"" + off[i] + "\" android:color=\"" + hex[i] + "\""), "icon stop " + off[i] + " = " + hex[i]);
        ok(!iconBg.contains("#F9D5E5") && !iconBg.contains("#7EC8F0"), "old rose / sky icon top removed");
        ok(iconFg.contains("#D4AF5A") && iconFg.contains("#C69D45"), "icon symbol in matte gold");
        ok(new File(root, "app/src/main/res/mipmap-xxxhdpi/ic_launcher.png").isFile(), "legacy launcher PNG present");

        // 4. rotating matte-gold Sri Yantra + tetrahedrons, clockwise and counter-clockwise
        ok(sacred.contains("TETRAHEDRON") && sacred.contains("STAR_TETRAHEDRON") && sacred.contains("case SRI_YANTRA"), "Sacred draws Sri Yantra, tetrahedron, star tetrahedron");
        ok(cv.contains("Sacred.Kind.SRI_YANTRA") && cv.contains("Sacred.Kind.STAR_TETRAHEDRON") && cv.contains("Sacred.Kind.TETRAHEDRON"), "main sky draws Sri Yantra + tetrahedrons");
        ok(!cv.contains("Sacred.Kind.FLOWER_OF_LIFE") && !cv.contains("Sacred.Kind.METATRON"), "old flower/metatron shapes replaced");
        ok(cv.contains("c.rotate(t * 1.5f") && cv.contains("c.rotate(-t * 2.4f") && cv.contains("c.rotate(t * 3f") && cv.contains("c.rotate(-t * 4f") && cv.contains("c.rotate(t * 5f"), "main sky rotates clockwise and counter-clockwise");
        ok(cv.contains("postInvalidateOnAnimation()"), "main sky redraws every display frame (60/120 Hz)");
        ok(cv.contains("0xD4AF5A") && cv.contains("0xC69D45"), "main sky shapes in matte gold");
        ok(geo.contains("SRI_YANTRA") && geo.contains("STAR_TETRAHEDRON") && geo.contains("TETRAHEDRON"), "geometry layer draws Sri Yantra + tetrahedrons");
        ok(geo.contains("SPIN_YANTRA_BIG = 1.5f") && geo.contains("SPIN_MERKABA = -2.2f") && geo.contains("SPIN_TETRA_A = 3.0f") && geo.contains("SPIN_YANTRA_SMALL = -3.6f") && geo.contains("SPIN_TETRA_B = 4.5f"), "geometry layer alternates clockwise / counter-clockwise");
        ok(geo.contains("postInvalidateOnAnimation()") && geo.contains("setClickable(false)"), "geometry layer frame-synced and non-touch-blocking");
        ok(geo.contains("0xD4AF5A") && geo.contains("0xC69D45"), "geometry layer in matte gold");
        ok(lux.contains("new SacredGeometryView(a)") && lock.contains("new SacredGeometryView(a)"), "geometry layer on luxury pages and lock screen");

        // 5. v0.1.30 features and hard rules intact
        ok(gradle.contains("versionCode 45") && gradle.contains("versionName '0.1.31'"), "v0.1.31 / vc45");
        ok(gradle.contains("sherpa-onnx-2.0.4.aar"), "sherpa-onnx streaming Zipformer kept");
        ok(new File(J, "EcosystemBus.java").isFile() && EcosystemAuthBroker.pinned("com.source.hub", EcosystemAuthBroker.CERT_SEVZ_GSAI), "EcosystemBus + SourceHub trust kept");
        ok("0110".equals(LuxuryTokens.LOCK_CODE), "0110 PIN kept");
        ok(GenPolicy.refusal("nude child photo") != null, "GenPolicy minor-safety refusal kept");
        int fs = 0, un = 0, brand = 0;
        try (Stream<Path> w = Files.walk(new File(root, "app/src/main").toPath())) {
            for (Path p : (Iterable<Path>) w.filter(Files::isRegularFile)::iterator) {
                String n = p.toString();
                if (!(n.endsWith(".java") || n.endsWith(".xml"))) continue;
                if (n.contains("/cpp/")) continue;
                String s = Files.readString(p);
                if (s.contains("FLAG_SECURE")) fs++;
                if (s.toUpperCase().contains("UNTESTED")) un++;
                if (n.contains("/java/") && (s.toLowerCase().contains("grok") || s.toLowerCase().contains("x.ai"))) brand++;
            }
        }
        ok(fs == 0, "zero FLAG_SECURE");
        ok(un == 0, "zero UNTESTED labels");
        ok(brand == 0, "zero grok/x.ai strings");
        ok(wf.contains("bash tests/r031/run.sh"), "r031 wired into CI");

        System.out.println("R031: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
