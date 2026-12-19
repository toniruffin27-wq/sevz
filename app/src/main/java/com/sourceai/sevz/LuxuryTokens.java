package com.sourceai.sevz;

/**
 * 0.1.30 Unified Bold Color Grade shared across SEVZ, SourceBots, and Great Source AI (pure Java, unit-tested).
 * One shared color language — deep blue (#0D2B6B -> #1B4FBF) fading into luminous sky (#4B8DF0 -> #8EC0FA),
 * off-white (#FAF7F2), and bold warm peach (#FFAD7A -> #FF945E) with rich metallic gold (#E8B949 / #D49B2A) —
 * while SEVZ stays visually distinct through its centered serif voice sanctuary layout and celestial gold-line glyphs.
 */
final class LuxuryTokens {
    private LuxuryTokens() {}

    static final int DEEP_BLUE  = 0xFF0D2B6B;
    static final int ROYAL_BLUE = 0xFF1B4FBF;
    static final int SKY_BLUE   = 0xFF4B8DF0;
    static final int SKY_LIGHT  = 0xFF8EC0FA;
    static final int OFF_WHITE  = 0xFFFAF7F2;
    static final int WARM_PEACH = 0xFFFFAD7A;
    static final int BOLD_PEACH = 0xFFFF945E;
    static final int GOLD_RICH  = 0xFFE8B949;
    static final int GOLD_DEEP  = 0xFFD49B2A;

    /** Unified bold 7-stop vertical sky gradient (0.1.30). */
    static final int[] PEACH_SKY = {DEEP_BLUE, ROYAL_BLUE, SKY_BLUE, SKY_LIGHT, OFF_WHITE, WARM_PEACH, BOLD_PEACH};
    static final float[] PEACH_POS = {0f, 0.18f, 0.36f, 0.52f, 0.68f, 0.85f, 1f};
    /** Night lock screen: deep blue top warming through luminous sky/off-white into bold warm peach at the bottom. */
    static final int[] NIGHT_LOCK = {DEEP_BLUE, ROYAL_BLUE, OFF_WHITE, BOLD_PEACH};
    static final float[] NIGHT_LOCK_POS = {0f, 0.35f, 0.72f, 1f};
    static final int SOFT_PEACH = WARM_PEACH, LIGHT_PEACH = BOLD_PEACH;

    /** Lock code shared by the suite (process-lifetime, cold start only). */
    static final String LOCK_CODE = "0110";
    static final int LOCK_DIGITS = 4;

    // text on off-white / bold warm peach sky (contrast >= 7:1)
    static final int INK = 0xFF101D3B, INK_SOFT = 0xFF2B3E66, GOLD_INK = 0xFF7A5610;
    // translucent glass cards over the unified gradient
    static final int GLASS_DARK = 0xEB0D1B3E, GLASS_LIGHT = 0xEBFAF7F2, GLASS_KEY = 0xF0152852;

    // spacing (dp) for the Tab S11 (2560x1600, 120 Hz, S Pen, DeX/Multi-Window)
    static final int GAP_XS = 4, GAP_S = 8, GAP_M = 16, GAP_L = 24, GAP_XL = 32;
    static final int TOUCH_MIN = 48;
    static final float TITLE_SP = 28f, H_SP = 20f, BODY_SP = 16f, SMALL_SP = 13f;
    /** Motion: 120 Hz friendly, short and eased. */
    static final long MOTION_FAST = 140, MOTION_MED = 220, MOTION_SLOW = 360;
    static final float PRESS_SCALE = 0.97f;
    /** Rich metallic gold ripple on every touch. */
    static final int RIPPLE = 0x55E8B949;

    // ---- lock card geometry (pure math, unit-tested; all values in dp) ----
    static final float LOCK_CARD_TARGET_DP = 360f, LOCK_SCREEN_MARGIN_DP = 32f, LOCK_PAD_DP = 24f, LOCK_KEY_MAX_DP = 76f, LOCK_KEY_MARGIN_DP = 8f, LOCK_KEY_MIN_DP = 40f, LOCK_COLS = 3;
    static float lockCardWidthDp(float windowWidthDp) { return Math.max(200f, Math.min(LOCK_CARD_TARGET_DP, windowWidthDp - LOCK_SCREEN_MARGIN_DP)); }
    static float lockInnerWidthDp(float cardWidthDp) { return cardWidthDp - 2f * LOCK_PAD_DP; }
    static float lockKeySizeDp(float cardWidthDp) { float fit = lockInnerWidthDp(cardWidthDp) / LOCK_COLS - 2f * LOCK_KEY_MARGIN_DP; return Math.max(LOCK_KEY_MIN_DP, Math.min(LOCK_KEY_MAX_DP, fit)); }
    static float lockPadWidthDp(float cardWidthDp) { return LOCK_COLS * (lockKeySizeDp(cardWidthDp) + 2f * LOCK_KEY_MARGIN_DP); }

    /** Relative luminance contrast ratio (WCAG). */
    static double contrast(int a, int b) { double la = lum(a), lb = lum(b); return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05); }
    static double lum(int c) { return 0.2126 * ch((c >> 16) & 255) + 0.7152 * ch((c >> 8) & 255) + 0.0722 * ch(c & 255); }
    private static double ch(int v) { double s = v / 255.0; return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4); }
    /** True when blue clearly dominates (used to verify deep/sky blue stops in the unified gradient). */
    static boolean blue(int c) { int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255; return b > r + 20 && b > g + 10; }
}
