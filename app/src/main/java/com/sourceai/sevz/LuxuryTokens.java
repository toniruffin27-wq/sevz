package com.sourceai.sevz;

/**
 * 0.1.31 unified medium-pastel matte Source look (Kate, Dec 19 2026): medium-pastel matte baby blue only in the top ~15% band,
 * then cream, soft matte gold, and matte peach from very light to deeper warm peach. No dark blue, not washed out. Pure Java, unit-tested.
 */
final class LuxuryTokens {
    private LuxuryTokens() {}

    /** 0.1.31 unified medium-pastel matte palette (Kate, Dec 19 2026) — identical on SEVZ, SourceBots, Great Source AI, SourceHub. */
    static final int BABY_BLUE = 0xFFB8D9F2, BABY_BLUE_SOFT = 0xFFD3E7F7;
    static final int OFF_WHITE = 0xFFF7F3EA, CREAM = 0xFFF7F3EA, GOLD_SHIMMER = 0xFFEFE1BD;
    static final int PEACH_VERY_LIGHT = 0xFFF8DFC9, PEACH_LIGHT = 0xFFF3C4A2, PEACH_MID = 0xFFF3C4A2, PEACH_RICH = 0xFFE8A882;
    static final int MATTE_GOLD = 0xFFD4AF5A, MATTE_GOLD_DEEP = 0xFFC69D45;
    static final int GOLD_RICH = MATTE_GOLD, GOLD_DEEP = MATTE_GOLD_DEEP;
    /** Top baby-blue band: ~15% of the screen height (1.5-2 in on the Tab S11). */
    static final float BABY_BLUE_BAND = 0.15f;

    /** Exact unified stops: baby blue (top band) -> soft baby blue -> cream -> matte pastel gold -> light / medium / deeper matte peach. */
    static final int[] PEACH_SKY = {BABY_BLUE, BABY_BLUE_SOFT, OFF_WHITE, GOLD_SHIMMER, PEACH_VERY_LIGHT, PEACH_LIGHT, PEACH_RICH};
    static final float[] PEACH_POS = {0f, 0.15f, 0.30f, 0.48f, 0.66f, 0.83f, 1f};
    /** Same unified gradient on the lock screen in both modes (no dark blue). */
    static final int[] NIGHT_LOCK = PEACH_SKY;
    static final float[] NIGHT_LOCK_POS = PEACH_POS;
    static final int SOFT_PEACH = PEACH_VERY_LIGHT, LIGHT_PEACH = PEACH_LIGHT, WARM_PEACH = PEACH_LIGHT, BOLD_PEACH = PEACH_RICH;
    static final int SKY_LIGHT = BABY_BLUE_SOFT;

    /** Lock code shared by the suite (process-lifetime, cold start only). */
    static final String LOCK_CODE = "0110";
    static final int LOCK_DIGITS = 4;

    // text on off-white / bold warm peach sky (contrast >= 7:1)
    static final int INK = 0xFF2A1A04, INK_SOFT = 0xFF5A4424, GOLD_INK = 0xFF7A5A12;
    // translucent glass cards over the unified gradient
    static final int GLASS_DARK = 0xEB151112, GLASS_LIGHT = 0xEBFFFDF8, GLASS_KEY = 0xF01E1816;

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
