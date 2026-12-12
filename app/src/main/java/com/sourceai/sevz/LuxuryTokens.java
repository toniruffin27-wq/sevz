package com.sourceai.sevz;

/**
 * 0.1.27 Part 9 luxury visual standard, shared with Great Source AI and SourceBots (pure Java, unit-tested).
 * Backgrounds follow the Great Source AI lock-screen sky: a four-stop vertical gradient at the same stop
 * positions (0 / 0.35 / 0.72 / 1) that ends in soft light peach (#FFE5D4 > #FFD8BE). Sevz keeps Kate's
 * pearl / blush-rose top (zero blue), so only the bottom half is the GSAI peach.
 */
final class LuxuryTokens {
    private LuxuryTokens() {}
    /** Day sky and lock screen: pearl > blush rose > soft peach > light peach. */
    static final int[] PEACH_SKY = {0xFFFDFBFF, 0xFFF9D5E5, 0xFFFFE5D4, 0xFFFFD8BE};
    static final float[] PEACH_POS = {0f, 0.35f, 0.72f, 1f};
    /** Night lock screen (0.1.28): pure black on top, warming through rose-brown into a genuine luminous soft light peach at the bottom edge (same stops as PEACH_POS, zero blue). */
    static final int[] NIGHT_LOCK = {0xFF000000, 0xFF120B0D, 0xFF8A5344, 0xFFF5C6AA};
    static final int SOFT_PEACH = 0xFFFFE5D4, LIGHT_PEACH = 0xFFFFD8BE;
    /** Lock code shared by the suite (process-lifetime, cold start only). */
    static final String LOCK_CODE = "0110";
    static final int LOCK_DIGITS = 4;
    // text on the light peach sky (contrast >= 7:1 on #FFD8BE)
    static final int INK = 0xFF2A1A04, INK_SOFT = 0xFF5A4424, GOLD_INK = 0xFF7A5A12;
    // glass cards over the sky
    // 0.1.28: warm obsidian (zero blue) replaces the old navy glass
    static final int GLASS_DARK = 0xEB151112, GLASS_LIGHT = 0xEBFFFDF8, GLASS_KEY = 0xF01E1816;
    // spacing (dp) for the Tab S11 (2560x1600, ~ 1280dp wide in landscape)
    static final int GAP_XS = 4, GAP_S = 8, GAP_M = 16, GAP_L = 24, GAP_XL = 32;
    static final int TOUCH_MIN = 48;
    static final float TITLE_SP = 28f, H_SP = 20f, BODY_SP = 16f, SMALL_SP = 13f;
    /** Motion: 120 Hz friendly, short and eased. */
    static final long MOTION_FAST = 140, MOTION_MED = 220, MOTION_SLOW = 360;
    static final float PRESS_SCALE = 0.97f;
    /** Gold ripple on every touch. */
    static final int RIPPLE = 0x55E6BE68;

    // ---- lock card geometry (0.1.28; pure math so it is unit-tested; all values in dp) ----
    static final float LOCK_CARD_TARGET_DP = 360f, LOCK_SCREEN_MARGIN_DP = 32f, LOCK_PAD_DP = 24f, LOCK_KEY_MAX_DP = 76f, LOCK_KEY_MARGIN_DP = 8f, LOCK_KEY_MIN_DP = 40f, LOCK_COLS = 3;
    /** Explicit lock card width: 360dp, capped to the window width minus 32dp (split-screen safe), never below 200dp. Never WRAP_CONTENT. */
    static float lockCardWidthDp(float windowWidthDp) { return Math.max(200f, Math.min(LOCK_CARD_TARGET_DP, windowWidthDp - LOCK_SCREEN_MARGIN_DP)); }
    /** Inner (content) width of the card. */
    static float lockInnerWidthDp(float cardWidthDp) { return cardWidthDp - 2f * LOCK_PAD_DP; }
    /** Square key size so 3 columns + both margins of every key always fit inside the inner width. */
    static float lockKeySizeDp(float cardWidthDp) { float fit = lockInnerWidthDp(cardWidthDp) / LOCK_COLS - 2f * LOCK_KEY_MARGIN_DP; return Math.max(LOCK_KEY_MIN_DP, Math.min(LOCK_KEY_MAX_DP, fit)); }
    /** Total width of the keypad grid (3 keys + margins). */
    static float lockPadWidthDp(float cardWidthDp) { return LOCK_COLS * (lockKeySizeDp(cardWidthDp) + 2f * LOCK_KEY_MARGIN_DP); }

    /** Relative luminance contrast ratio (WCAG). */
    static double contrast(int a, int b) { double la = lum(a), lb = lum(b); return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05); }
    static double lum(int c) { return 0.2126 * ch((c >> 16) & 255) + 0.7152 * ch((c >> 8) & 255) + 0.0722 * ch(c & 255); }
    private static double ch(int v) { double s = v / 255.0; return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4); }
    /** True when blue clearly dominates (Kate: zero blue in Sevz). */
    static boolean blue(int c) { int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255; return b > r + 20 && b > g + 10; }
}
