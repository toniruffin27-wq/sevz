package com.sourceai.sevz;

/**
 * 0.1.32 final approved v7 Source look (Kate, Dec 19 2026): ZERO blue. Velvety matte gold at the top, through champagne gold and
 * light / medium / deep matte peach, to rich dark matte peach at the bottom. Engraved fine-line gold symbols are static.
 * Identical across SEVZ, SourceBots, Great Source AI and SourceHub. Pure Java, unit-tested.
 */
final class LuxuryTokens {
    private LuxuryTokens() {}

    /** v7 velvety matte gold-to-dark-peach stops. */
    static final int V7_GOLD = 0xFFD6B874, V7_CHAMPAGNE = 0xFFDFC68E, V7_PEACH_LIGHT = 0xFFE7BF9C,
            V7_PEACH_MED = 0xFFDC9E74, V7_PEACH_DEEP = 0xFFC97B50, V7_PEACH_DARK = 0xFFAE5B35;
    /** Engraved fine-line metallic gold: deep, main, bright highlight. */
    static final int ENGRAVE_DEEP = 0xFF7D5512, ENGRAVE_MAIN = 0xFFA47620, ENGRAVE_BRIGHT = 0xFFE2BE62;

    // Legacy names kept so existing call sites compile; each now holds a v7 zero-blue stop.
    static final int BABY_BLUE = V7_GOLD, BABY_BLUE_SOFT = V7_CHAMPAGNE;
    static final int OFF_WHITE = V7_CHAMPAGNE, CREAM = V7_CHAMPAGNE, GOLD_SHIMMER = V7_PEACH_LIGHT;
    static final int PEACH_VERY_LIGHT = V7_PEACH_LIGHT, PEACH_LIGHT = V7_PEACH_MED, PEACH_MID = V7_PEACH_DEEP, PEACH_RICH = V7_PEACH_DARK;
    static final int MATTE_GOLD = ENGRAVE_MAIN, MATTE_GOLD_DEEP = ENGRAVE_DEEP;
    static final int GOLD_RICH = ENGRAVE_MAIN, GOLD_DEEP = ENGRAVE_DEEP;
    static final float BABY_BLUE_BAND = 0f;   // 0.1.32: no blue band at all

    /** Exact v7 stops and positions. */
    static final int[] PEACH_SKY = {V7_GOLD, V7_CHAMPAGNE, V7_PEACH_LIGHT, V7_PEACH_MED, V7_PEACH_DEEP, V7_PEACH_DARK};
    static final float[] PEACH_POS = {0f, 0.22f, 0.42f, 0.62f, 0.82f, 1f};
    /** Same v7 gradient on the lock screen in both modes. */
    static final int[] NIGHT_LOCK = PEACH_SKY;
    static final float[] NIGHT_LOCK_POS = PEACH_POS;
    static final int SOFT_PEACH = V7_PEACH_LIGHT, LIGHT_PEACH = V7_PEACH_MED, WARM_PEACH = V7_PEACH_DEEP, BOLD_PEACH = V7_PEACH_DARK;
    static final int SKY_LIGHT = V7_CHAMPAGNE;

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
