package com.sourceai.sevz;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.Locale;

/** 0.1.28: lock screen collapse fix (136dp strip), night peach bottom, zero-blue lock fills. */
public class R028Test {
    static int pass = 0, fail = 0;
    static void ok(boolean c, String m) { if (c) pass++; else { fail++; System.out.println("FAIL: " + m); } }
    static String root;
    static String src(String rel) throws Exception { return new String(Files.readAllBytes(Paths.get(root, rel)), "UTF-8"); }
    static String app(String f) throws Exception { return src("app/src/main/java/com/sourceai/sevz/" + f); }
    static int ch(int c, int sh) { return (c >> sh) & 255; }

    public static void main(String[] a) throws Exception {
        root = a[0];
        // ---- card width: never the 72dp emblem collapse (136dp total) ----
        float[] windows = {360f, 411f, 600f, 800f, 1280f, 1600f, 2560f};   // split-screen third ... Tab S11 portrait / landscape
        for (float w : windows) {
            float card = LuxuryTokens.lockCardWidthDp(w);
            ok(card > 136f && card > 72f, "card not collapsed at window " + w);
            ok(card <= w - LuxuryTokens.LOCK_SCREEN_MARGIN_DP + 0.001f, "card fits the window with 32dp margin at " + w);
            float key = LuxuryTokens.lockKeySizeDp(card), pad = LuxuryTokens.lockPadWidthDp(card), inner = LuxuryTokens.lockInnerWidthDp(card);
            ok(pad <= inner + 0.001f, "3 columns + margins fit the card inner width at window " + w + " (pad " + pad + " <= inner " + inner + ")");
            ok(pad + 2 * LuxuryTokens.LOCK_PAD_DP <= card + 0.001f, "columns + margins + padding <= card width at " + w);
            ok(key >= LuxuryTokens.LOCK_KEY_MIN_DP && key <= LuxuryTokens.LOCK_KEY_MAX_DP, "key size in range at " + w);
        }
        for (float w : new float[]{800f, 1280f, 1600f, 2560f}) { ok(LuxuryTokens.lockCardWidthDp(w) >= 300f, "card >= 300dp on Tab S11 portrait/landscape window " + w); ok(LuxuryTokens.lockCardWidthDp(w) == 360f, "card 360dp target at " + w); }
        ok(LuxuryTokens.lockKeySizeDp(360f) == 76f, "76dp keys on a 360dp card");
        ok(LuxuryTokens.lockCardWidthDp(400f) == 360f && LuxuryTokens.lockCardWidthDp(340f) == 308f, "cap to window - 32dp");
        ok(LuxuryTokens.lockCardWidthDp(100f) >= 200f, "never collapses on a tiny window");
        ok(LuxuryTokens.lockKeySizeDp(LuxuryTokens.lockCardWidthDp(340f)) < 76f, "keys scale down in narrow multi-window");

        // ---- zero blue ----
        ok(!LuxuryTokens.blue(LuxuryTokens.GLASS_DARK), "lock card fill has no blue");
        ok(!LuxuryTokens.blue(LuxuryTokens.GLASS_KEY), "keypad fill has no blue");
        ok(ch(LuxuryTokens.GLASS_DARK, 0) <= ch(LuxuryTokens.GLASS_DARK, 16) + 20, "card fill is warm (b <= r + 20)");
        ok(LuxuryTokens.GLASS_DARK != 0xE60A0F24 && LuxuryTokens.GLASS_KEY != 0xE60A0F24, "navy #0A0F24 is gone from the tokens");
        ok(LuxuryTokens.contrast(0xFFF3E2B3, LuxuryTokens.GLASS_KEY | 0xFF000000) >= 7.0, "cream keys text on key fill >= 7:1");
        ok(LuxuryTokens.contrast(0xFFF3D27A, LuxuryTokens.GLASS_DARK | 0xFF000000) >= 7.0, "gold title on card >= 7:1");

        // ---- night gradient: black top, soft light peach bottom ----
        int[] n = LuxuryTokens.NIGHT_LOCK;
        ok(n.length == 4 && n.length == LuxuryTokens.PEACH_POS.length, "four stops at GSAI positions");
        ok(n[0] == 0xFF000000, "night top stays pure black");
        for (int c : n) ok(!LuxuryTokens.blue(c), "night lock stop has no blue " + Integer.toHexString(c));
        int b = n[3];
        ok(ch(b, 16) >= 0xF0 && ch(b, 8) >= 0xB8 && ch(b, 0) >= 0x90, "bottom stop is bright (R>=F0, G>=B8, B>=90)");
        ok(ch(b, 16) > ch(b, 8) && ch(b, 8) > ch(b, 0), "bottom stop is peach (R > G > B)");
        ok(LuxuryTokens.lum(b) > 0.5, "bottom stop is light (luminance > 0.5), not dark brown");
        ok(LuxuryTokens.lum(b) > 8 * LuxuryTokens.lum(0xFF3D2A22), "far brighter than the old murky #3D2A22");
        for (int i = 1; i < n.length; i++) ok(LuxuryTokens.lum(n[i]) > LuxuryTokens.lum(n[i - 1]), "night gradient brightens monotonically " + i);
        ok(LuxuryTokens.PEACH_SKY[2] == 0xFFFFE5D4 && LuxuryTokens.PEACH_SKY[3] == 0xFFFFD8BE, "day sky still ends in #FFE5D4 > #FFD8BE");
        for (int c : LuxuryTokens.PEACH_SKY) ok(!LuxuryTokens.blue(c), "day sky has no blue");

        // ---- wiring / source ----
        String lo = app("LockOverlay.java");
        ok(lo.contains("setFillViewport(true)") && lo.contains("new ScrollView(a)"), "lock card sits in a fill-viewport ScrollView");
        ok(!lo.contains("FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)"), "card is never added WRAP_CONTENT wide");
        ok(lo.contains("LuxuryTokens.LOCK_CARD_TARGET_DP") && lo.contains("lockCardWidthDp") && lo.contains("lockKeySizeDp"), "card + keys sized from LuxuryTokens math");
        ok(lo.contains("plp.gravity = Gravity.CENTER_HORIZONTAL") && lo.contains("new LinearLayout.LayoutParams(-2, -2)"), "keypad has explicit wrap params, centred");
        ok(lo.contains("LuxuryTokens.GLASS_DARK") && lo.contains("LuxuryTokens.GLASS_KEY"), "lock fills come from the warm tokens");
        for (String f : new String[]{"LockOverlay.java", "LuxuryTokens.java", "AppleStyle.java"}) ok(!app(f).toLowerCase(Locale.ROOT).contains("0a0f24"), f + " has no navy #0A0F24");
        ok(lo.contains("\"⌫\"") && lo.contains("\"0\"") && lo.contains("LuxuryTokens.LOCK_DIGITS"), "0 and delete keys and 4 digits still defined");
        ok(LuxuryTokens.LOCK_CODE.equals("0110") && LuxuryTokens.LOCK_DIGITS == 4, "lock code unchanged");
        for (String f : new String[]{"LockOverlay", "LuxuryTokens", "LuxuryUi", "AppleStyle", "Ui"}) { String s = app(f + ".java").toLowerCase(Locale.ROOT); ok(!s.contains("gr" + "ok") && !s.contains("x" + "ai"), f + " has no forbidden strings"); }
        byte[] gp = Files.readAllBytes(Paths.get(root, "app/src/main/java/com/sourceai/sevz/GenPolicy.java"));
        StringBuilder hx = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(gp)) hx.append(String.format("%02x", x));
        ok(hx.toString().equals("74f93a607a7ece4676a040b3bd8d3b1993cbf312d45cf8183d917e92c5bdb3b8"), "GenPolicy byte-identical to 0.1.26/0.1.27");
        String gr = src("app/build.gradle");
        ok(gr.contains("versionCode 43") && gr.contains("versionName '0.1.29'"), "version 0.1.28 / 42");

        System.out.println("R028: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
