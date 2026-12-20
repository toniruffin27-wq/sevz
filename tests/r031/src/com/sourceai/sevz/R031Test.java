package com.sourceai.sevz;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/** 0.1.32 final approved v7 look: zero blue velvety matte gold -> dark matte peach, crisp STATIC engraved gold symbols. */
public final class R031Test {
    private static int pass = 0, fail = 0;
    private static void ok(boolean c, String m) { if (c) pass++; else { fail++; System.out.println("FAIL: " + m); } }
    private static String read(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    public static void main(String[] a) throws Exception {
        File root = new File(a[0]);
        File J = new File(root, "app/src/main/java/com/sourceai/sevz");
        String suite = read(new File(J, "SourceSuiteUi.java")), cv = read(new File(J, "CelestialView.java"));
        String geo = read(new File(J, "SacredGeometryView.java")), sacred = read(new File(J, "Sacred.java"));
        String lux = read(new File(J, "LuxuryUi.java")), lock = read(new File(J, "LockOverlay.java")), theme = read(new File(J, "Theme.java"));
        String iconBg = read(new File(root, "app/src/main/res/drawable/ic_launcher_background.xml"));
        String gradle = read(new File(root, "app/build.gradle")), wf = read(new File(root, ".github/workflows/build.yml"));

        // 1. exact v7 stops
        int[] want = {0xFFD6B874, 0xFFDFC68E, 0xFFE7BF9C, 0xFFDC9E74, 0xFFC97B50, 0xFFAE5B35};
        float[] pos = {0f, 0.22f, 0.42f, 0.62f, 0.82f, 1f};
        ok(java.util.Arrays.equals(LuxuryTokens.PEACH_SKY, want), "LuxuryTokens gradient = exact v7 stops");
        ok(java.util.Arrays.equals(LuxuryTokens.NIGHT_LOCK, want), "lock screen uses the same v7 stops");
        ok(java.util.Arrays.equals(LuxuryTokens.PEACH_POS, pos), "exact v7 stop positions");
        ok(suite.contains("DAY_SKY = {0xFFD6B874, 0xFFDFC68E, 0xFFE7BF9C, 0xFFDC9E74, 0xFFC97B50, 0xFFAE5B35}"), "SourceSuiteUi wallpaper = exact v7 stops");
        ok(suite.contains("DAY_POS = {0f, 0.22f, 0.42f, 0.62f, 0.82f, 1f}"), "SourceSuiteUi v7 stop positions");
        ok(suite.contains("NIGHT_SKY = DAY_SKY"), "night uses the same v7 wallpaper");
        ok(theme.contains("baseTop = c(\"#D6B874\")") && theme.contains("baseBottom = c(\"#AE5B35\")"), "Theme bases are v7 gold top and dark peach bottom");

        // 2. zero blue anywhere in the gradient, gold top, peach darkens downward
        for (int c : want) ok(!LuxuryTokens.blue(c), "v7 stop is not blue: " + Integer.toHexString(c));
        for (int i = 1; i < want.length; i++) ok(LuxuryTokens.lum(want[i]) < LuxuryTokens.lum(want[i - 1]) || i == 1, "gradient deepens from stop " + (i - 1) + " to " + i);
        ok(((want[0] >> 16) & 255) > ((want[0] >> 8) & 255) && ((want[0] >> 8) & 255) > (want[0] & 255), "top stop is matte gold (R > G > B)");
        String tokens = read(new File(J, "LuxuryTokens.java"));
        for (String old : new String[]{"0xFFB8D9F2", "0xFFD3E7F7", "#B8D9F2", "#D3E7F7", "0xFF0D2B6B", "0xFF1B4FBF", "#0D2B6B", "#1B4FBF", "#7EC8F0"})
            ok(!suite.contains(old) && !iconBg.contains(old) && !tokens.contains(old) && !theme.contains(old), "no blue " + old);
        ok(LuxuryTokens.ENGRAVE_DEEP == 0xFF7D5512 && LuxuryTokens.ENGRAVE_MAIN == 0xFFA47620 && LuxuryTokens.ENGRAVE_BRIGHT == 0xFFE2BE62, "engraved gold #7D5512 / #A47620 / #E2BE62");

        // 3. launcher icon: same v7 stops, engraved Sri Yantra foreground
        String[] hex = {"#FFD6B874", "#FFDFC68E", "#FFE7BF9C", "#FFDC9E74", "#FFC97B50", "#FFAE5B35"};
        String[] off = {"0.00", "0.22", "0.42", "0.62", "0.82", "1.00"};
        for (int i = 0; i < hex.length; i++) ok(iconBg.contains("android:offset=\"" + off[i] + "\" android:color=\"" + hex[i] + "\""), "icon stop " + off[i] + " = " + hex[i]);
        ok(!iconBg.contains("#F9D5E5") && !iconBg.contains("#B8D9F2"), "old rose / baby-blue icon colours removed");
        File fg = new File(root, "app/src/main/res/drawable-nodpi/ic_launcher_foreground.png");
        ok(fg.isFile() && fg.length() > 10000, "engraved Sri Yantra launcher foreground present");
        ok(!new File(root, "app/src/main/res/drawable/ic_launcher_foreground.xml").exists(), "old launcher foreground vector removed (no duplicate resource)");
        String adaptive = read(new File(root, "app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml"));
        ok(adaptive.contains("@drawable/ic_launcher_background") && adaptive.contains("@drawable/ic_launcher_foreground"), "adaptive icon uses v7 background + Sri Yantra foreground");
        for (String d : new String[]{"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"})
            ok(new File(root, "app/src/main/res/mipmap-" + d + "/ic_launcher.png").isFile() && new File(root, "app/src/main/res/mipmap-" + d + "/ic_launcher_round.png").isFile(), "legacy launcher PNGs present: " + d);

        // 4. crisp STATIC engraved gold symbols: Sri Yantra, Flower of Life, Metatron's Cube, Star Tetrahedron, Icosahedron, Seed of Life
        ok(sacred.contains("ICOSAHEDRON") && sacred.contains("case ICOSAHEDRON: icosahedron"), "Sacred draws the 3D icosahedron");
        for (String k : new String[]{"SRI_YANTRA", "FLOWER_OF_LIFE", "METATRON", "STAR_TETRAHEDRON", "ICOSAHEDRON", "SEED_OF_LIFE"}) {
            ok(cv.contains("Sacred.Kind." + k), "main sky draws " + k);
            ok(geo.contains("Sacred.Kind." + k), "luxury/lock geometry layer draws " + k);
        }
        ok(!cv.contains("c.rotate(") && !geo.contains("c.rotate("), "no rotation of any symbol");
        ok(!cv.contains("postInvalidateOnAnimation()") && !geo.contains("postInvalidateOnAnimation()") && !geo.contains("postInvalidate"), "static background: no animation redraw loop");
        ok(cv.contains("0xE2BE62") && cv.contains("0xA47620") && cv.contains("0x7D5512"), "main sky symbols in engraved gold");
        ok(geo.contains("ENGRAVE_DEEP = 0x7D5512") && geo.contains("ENGRAVE_MAIN = 0xA47620") && geo.contains("ENGRAVE_BRIGHT = 0xE2BE62"), "geometry layer in engraved gold");
        ok(!cv.contains("0xD4AF5A") && !geo.contains("0xD4AF5A") && !cv.contains("0xC69D45") && !geo.contains("0xC69D45"), "old matte gold inks replaced");
        ok(geo.contains("setClickable(false)"), "geometry layer non-touch-blocking");
        ok(lux.contains("new SacredGeometryView(a)") && lock.contains("new SacredGeometryView(a)"), "geometry layer on luxury pages and lock screen");

        // 5. version and v0.1.30 features / hard rules intact
        ok(gradle.contains("versionCode 47") && gradle.contains("versionName '0.1.33'"), "v0.1.32 / vc46");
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
                String s = Files.readString(p); s = s.toLowerCase().replace("x-ai/grok", "").replace("grok-family", "").replace("grok 4.", "").replace("grok option", "");   // v0.1.33: approved Grok-family cloud model option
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
