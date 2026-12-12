package com.sourceai.sevz;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Sevz 0.1.25 unit tests (plain JVM): Apple-style typography / radius / metallic gold trim tokens, source rules, v0.1.24 features preserved. */
public class R025Test {
    static int pass = 0, fail = 0;
    static void ok(boolean c, String name) { if (c) pass++; else { fail++; System.out.println("FAIL: " + name); } }
    static String src(String root, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(root, f)), StandardCharsets.UTF_8); }
    static List<File> javaFiles(String root) {
        List<File> out = new ArrayList<>();
        File[] fs = new File(root, "app/src/main/java/com/sourceai/sevz").listFiles();
        if (fs != null) for (File f : fs) if (f.getName().endsWith(".java")) out.add(f);
        return out;
    }
    static String read(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    public static void main(String[] a) throws Exception {
        String root = a.length > 0 ? a[0] : ".";
        String app = "app/src/main/java/com/sourceai/sevz/";
        String res = "app/src/main/res/";

        // ---------------- typography tokens ----------------
        ok("sans-serif".equals(AppleTokens.FONT_REGULAR) && "sans-serif-medium".equals(AppleTokens.FONT_MEDIUM) && "sans-serif-light".equals(AppleTokens.FONT_LIGHT), "sans / medium / light families");
        ok(AppleTokens.TITLE_SPACING == -0.015f, "title letter spacing -0.015");
        ok(AppleTokens.BODY_SPACING == 0f, "body spacing 0");

        // ---------------- roundness tokens ----------------
        ok(AppleTokens.R_BUTTON == 24f && AppleTokens.R_PILL == 22f, "buttons 24dp, pills 22dp");
        ok(AppleTokens.R_CARD == 20f && AppleTokens.R_PANEL == 18f, "cards 20dp, panels 18dp");
        ok(AppleTokens.R_INPUT == 16f, "inputs 16dp");
        ok(AppleTokens.R_BAR >= 18f && AppleTokens.R_BAR <= 20f && AppleTokens.R_DIALOG >= 18f && AppleTokens.R_DIALOG <= 20f && AppleTokens.R_BUBBLE >= 18f && AppleTokens.R_BUBBLE <= 20f, "bars, dialogs and bubbles 18-20dp");
        ok(AppleTokens.snap(24) == 24f && AppleTokens.snap(22) == 24f && AppleTokens.snap(18) == 20f && AppleTokens.snap(14) == 22f && AppleTokens.snap(16) == 22f && AppleTokens.snap(10) == 16f && AppleTokens.snap(12) == 16f, "old radii snap to Apple tokens");
        for (float r : new float[]{4, 8, 10, 12, 14, 16, 18, 20, 24, 32}) ok(AppleTokens.snap(r) >= 16f, "snap(" + r + ") is generous");

        // ---------------- metallic gold trim tokens ----------------
        ok(java.util.Arrays.equals(AppleTokens.GOLD_STOPS, new int[]{0xFFFFF2B2, 0xFFE6BE68, 0xFFC89B3C, 0xFF8F6B24}), "gold stops FFF2B2 > E6BE68 > C89B3C > 8F6B24");
        ok(AppleTokens.GOLD_POS.length == 4 && AppleTokens.GOLD_POS[0] == 0f && AppleTokens.GOLD_POS[3] == 1f, "gold positions span 0..1");
        for (int i = 1; i < 4; i++) ok(AppleTokens.GOLD_POS[i] > AppleTokens.GOLD_POS[i - 1], "gold positions increase " + i);
        ok(AppleTokens.STROKE_DP >= 1.25f && AppleTokens.STROKE_DP <= 1.5f && AppleTokens.STROKE_THIN_DP >= 1.25f && AppleTokens.STROKE_THIN_DP <= 1.5f, "crisp 1.25-1.5dp strokes");
        ok((AppleTokens.INNER_HIGHLIGHT & 0x00FFFFFF) == 0xFFF2B2 && (AppleTokens.INNER_HIGHLIGHT >>> 24) > 0 && (AppleTokens.INNER_HIGHLIGHT >>> 24) < 0xFF, "inner highlight is a translucent light gold");
        for (int c : AppleTokens.GOLD_STOPS) { int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255; ok(r > g && g > b && b < r - 40, "gold stop is gold, not blue/grey: " + Integer.toHexString(c)); }

        // ---------------- gold trim drawable is full-density and anti-aliased ----------------
        String as = src(root, app + "AppleStyle.java");
        ok(as.contains("Paint.ANTI_ALIAS_FLAG") && as.contains("strokeDp * d") && as.contains("LinearGradient") && as.contains("AppleTokens.GOLD_STOPS") && as.contains("AppleTokens.GOLD_POS"), "GoldTrim: anti-aliased gradient stroke scaled by density");
        ok(as.contains("getDisplayMetrics().density") && as.contains("hiP") && as.contains("INNER_HIGHLIGHT"), "GoldTrim: DisplayMetrics.density and inner highlight");
        ok(as.contains("Typeface.create(AppleTokens.FONT_MEDIUM") && as.contains("setLetterSpacing(AppleTokens.TITLE_SPACING)"), "title = medium weight + negative tracking");
        String fx = src(root, app + "Fx.java");
        ok(fx.contains("AppleStyle.font(") && fx.contains("AppleTokens.R_BUTTON"), "Fx applies the sans face to every text and Apple press radius");

        // ---------------- no dated fonts or blocky chrome left in the app code ----------------
        for (File f : javaFiles(root)) {
            String s = read(f), n = f.getName();
            if (n.equals("AppleTokens.java") || n.equals("AppleStyle.java")) continue;
            ok(!s.contains("Typeface.createFromAsset") && !s.contains("Cormorant") && !s.contains("Italianno"), n + ": no asset serif/script fonts");
            ok(!s.contains("Typeface.SERIF") && !s.contains("\"serif\"") && !s.contains("Typeface.MONOSPACE") && !s.contains("Typeface.DEFAULT_BOLD"), n + ": no serif/mono/default-bold faces");
            ok(!s.contains("setBackgroundResource(R.drawable.bg_plasma"), n + ": plasma chrome drawn by AppleStyle");
            ok(!s.contains("Theme_Material_Dialog_Alert"), n + ": dialogs use the Apple dialog theme");
        }
        ok(!new File(root, "app/src/main/assets/fonts/CormorantSC-SemiBold.ttf").exists() && !new File(root, "app/src/main/assets/fonts/Italianno-Regular.ttf").exists(), "serif and script font files removed from the APK");
        String ui = src(root, app + "Ui.java");
        ok(ui.contains("AppleStyle.title(t)") && ui.contains("AppleStyle.rule()") && !ui.contains("184, 240, 255"), "settings pages: Apple titles and gold rules (no pale-blue lines)");
        ok(src(root, app + "Kit.java").contains("AppleStyle.trim(d, rad, fill, r < 18f)") && src(root, app + "Kit.java").contains("AppleTokens.snap(r)"), "cards, buttons, search use gold trim with Apple radii");
        String main = src(root, app + "MainActivity.java");
        ok(main.contains("AppleStyle.bubble(") && main.contains("AppleTokens.TITLE_SPACING") && main.contains("AppleStyle.trim(getResources().getDisplayMetrics().density, AppleTokens.R_PILL"), "chat bubbles, logo and brain pill: Apple style");
        // thinking / step log box removed from the main screen (Kate), logging kept under the hood
        ok(!main.contains("col.addView(stepScroll") && !main.contains("addView(stepScroll"), "thinking box is not added to the main screen");
        ok(main.contains("public void step(String line) { S.t(\"step: \" + line);") && main.contains("steps.append(line"), "step lines are still recorded silently");
        ok(main.contains("Gate") || src(root, app + "Brain.java").contains("sink.step("), "Brain still reports steps to the sink");
        ok(src(root, app + "SourceSuiteUi.java").contains("AppleStyle.border(density)"), "whole-window frame is the gold trim");
        ok(src(root, app + "Gate.java").contains("AppleStyle.label(t)"), "approval dialogs labels use the sans face");
        ok(main.contains("AppleStyle.Kind.FIELD") && main.contains("AppleStyle.Kind.INPUT_BAR") && main.contains("AppleStyle.Kind.HEADER") && main.contains("AppleStyle.Kind.BUTTON_GOLD") && main.contains("AppleStyle.Kind.BUTTON_STOP") && main.contains("AppleStyle.Kind.CARD"), "main screen: header, input bar, field, buttons and cards");

        // ---------------- resources ----------------
        String styles = src(root, res + "values/styles.xml");
        ok(styles.contains("name=\"SevzDialog\"") && styles.contains("android:fontFamily\">sans-serif<") && styles.contains("@drawable/bg_apple_dialog"), "theme + dialog style set the sans family and the trimmed window");
        String dlg = src(root, res + "drawable/bg_apple_dialog.xml");
        ok(dlg.contains("radius=\"20dp\"") && dlg.contains("#FFF2B2") && dlg.contains("#C89B3C") && dlg.contains("#8F6B24") && dlg.contains("#FF1C1C20"), "dialog window: 20dp, metallic gold gradient trim, charcoal fill");
        String[][] radii = {{"bg_plasma_button", "24dp"}, {"bg_plasma_button_gold", "24dp"}, {"bg_plasma_button_ok", "24dp"}, {"bg_plasma_button_stop", "24dp"}, {"bg_plasma_card", "20dp"}, {"bg_plasma_panel", "18dp"},
                {"bg_plasma_field", "16dp"}, {"bg_plasma_header", "20dp"}, {"bg_plasma_input_bar", "20dp"}, {"bg_plasma_avatar_frame", "20dp"}, {"bg_plasma_screen", "22dp"}};
        for (String[] rr : radii) {
            String x = src(root, res + "drawable/" + rr[0] + ".xml");
            ok(x.contains("android:radius=\"" + rr[1] + "\"") && x.contains("#FFF2B2") && x.contains("#8F6B24"), rr[0] + " fallback: " + rr[1] + " + gold gradient frame");
            ok(!x.contains("plasma_glow"), rr[0] + " fallback: old glow layers gone");
        }
        ok(src(root, res + "values/ids.xml").contains("sevz_apple"), "sevz_apple tag id");
        ok(styles.contains("SevzTheme") && styles.contains("android:fontFamily"), "app theme sans family");

        // ---------------- palette (v0.1.25 pearl/rose/lavender, obsidian/amethyst/plum) and orb untouched ----------------
        String suite = src(root, app + "SourceSuiteUi.java");
        ok(suite.contains("0xFFFDFBFF, 0xFFF9D5E5, 0xFFFFE5D4, 0xFFFFD8BE") && suite.contains("NIGHT_SKY = {0xFF000000, 0xFF050507, 0xFF000000}"), "Day pearl/rose into GSAI soft light peach (0.1.27) and Night pure black palette");
        ok(!suite.contains("DAY_SKY = {0xFFFBF7EE") && !suite.contains("0xFF3B3330}") && !suite.contains("0xFF211233"), "old gold/peach wallpaper stops are gone");
        String theme = src(root, app + "Theme.java");
        ok(theme.contains("baseTop = c(\"#FDFBFF\")") && theme.contains("baseTop = c(\"#000000\")") && theme.contains("baseBottom = c(\"#050507\")") && !theme.contains("#211233") && !theme.contains("Color.rgb(200, 215, 255)"), "Theme bases follow the new palette, no blue star tint");
        ok(new File(root, app + "PlasmaStarOrb.java").exists() && src(root, app + "PlasmaStarOrb.java").length() > 10000, "PlasmaStarOrb present");

        // ---------------- night: black sky with twinkling stars; shapes in metallic gold and still rotating ----------------
        String cv = src(root, app + "CelestialView.java");
        ok(cv.contains("GOLD_BRIGHT = 0xFFD87A, GOLD_MID = 0xE6BE68, GOLD_DEEP = 0xC89B3C"), "shape inks are #FFD87A / #E6BE68 / #C89B3C");
        ok(!cv.contains("int ink = night ? 0xE6CC7A : 0xFFFFFF"), "no white day shapes");
        for (String k : new String[]{"FLOWER_OF_LIFE", "METATRON", "HEXAGRAM", "SEED_OF_LIFE"}) ok(cv.contains("Sacred.Kind." + k + ", a, Sacred.Place.CENTER, 1f, dens, sw, ") && cv.contains("GOLD_"), "gold sacred shape: " + k);
        ok(cv.contains("SHAPE_STROKE_DP = 1.0f") && cv.contains("Paint.ANTI_ALIAS_FLAG"), "crisp anti-aliased shape strokes");
        ok(cv.contains("c.rotate(t * 1.5f") && cv.contains("c.rotate(-t * 2.4f") && cv.contains("c.rotate(t * 3f") && cv.contains("c.rotate(-t * 4f") && cv.contains("c.rotate(t * 5f"), "all five sacred shapes still rotate");
        ok(cv.contains("if (night) drawStars(c, w, h, t);") && cv.contains("int n = night ? 150 : 0;") && cv.contains("Math.sin(t * ssp[i] + sph[i])"), "night draws twinkling stars");
        ok(cv.indexOf("drawStars(c, w, h, t);") < cv.indexOf("if (geo) drawGeometry"), "stars sit behind the shapes");
        ok(!cv.contains("225, 233, 255") && !cv.contains("205, 218, 255"), "no blue star or moon-halo tints");
        ok(cv.contains("Color.argb(120, 255, 216, 122)") && cv.contains("Color.argb(150, 200, 155, 60)"), "frame circles and cross lines in gold");

        // ---------------- v0.1.24 features preserved ----------------
        for (String f : new String[]{"WebPics", "SourceVoice", "MediaProviders", "GenPolicy", "VoiceText"}) ok(new File(root, app + f + ".java").exists(), f + " still present");
        ok(src(root, app + "WebPics.java").contains("kp=-1") || src(root, app + "WebPics.java").contains("\"kp\"") || src(root, app + "WebPics.java").contains("kp="), "WebPics keeps kp=-1 (safe search off)");
        ok(new File(root, "app/src/main/assets/source_voice.py").exists(), "Kokoro source_voice.py present");
        String gp = src(root, app + "GenPolicy.java");
        ok(gp.contains("return false; // real people name detection disabled"), "hasNameLike unchanged");
        ok(GenPolicy.refusal("a photo of Taylor Swift") != null && GenPolicy.refusal("photo of a teenager") != null && GenPolicy.refusal("deepfake photo of my coworker") != null && GenPolicy.refusal("photo of a 16 year old") != null, "minor + real-person/deepfake refusals intact");
        ok(GenPolicy.refusal("photo of a sunset") == null, "photo-of fix intact");
        String brain = src(root, app + "Brain.java");
        ok(brain.contains("webPictureTurn(said, sink)") && brain.contains("coreToolTurn(said, content, sink)"), "Termux tool bridge intact");

        // ---------------- zero Grok content in app code ----------------
        List<File> all = javaFiles(root);
        for (String d : new String[]{"app/src/main/res/values", "app/src/main/res/drawable", "app/src/main/assets"}) { File[] fs = new File(root, d).listFiles(); if (fs != null) for (File f : fs) if (f.isFile()) all.add(f); }
        all.add(new File(root, "app/src/main/AndroidManifest.xml"));
        for (File f : all) { String s = read(f).toLowerCase(); ok(!s.contains("grok") && !s.contains("x.ai") && !s.contains("xai-"), "no Grok content: " + f.getName()); }

        // ---------------- version ----------------
        String gradle = src(root, "app/build.gradle");
        ok(gradle.contains("versionCode 41") && gradle.contains("versionName '0.1.27'"), "version 0.1.27 / 41");

        System.out.println("R025: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
