package com.sourceai.sevz;

/**
 * v0.1.25 Apple-style finish: the design tokens in one pure-Java place (no Android imports, so plain-JVM unit tests can read them).
 * Typography is the platform's clean sans (Roboto/Google Sans on Android, the closest thing to SF Pro there); no serif or script UI fonts.
 * Corner radii are generous, and every surface is framed in 4K-crisp metallic gold trim drawn at full DisplayMetrics.density.
 */
final class AppleTokens {
    private AppleTokens() {}

    // ---- typography ----
    static final String FONT_REGULAR = "sans-serif";
    static final String FONT_MEDIUM = "sans-serif-medium";
    static final String FONT_LIGHT = "sans-serif-light";
    /** SF-Pro-like slight tightening on titles (em units for TextView.setLetterSpacing). */
    static final float TITLE_SPACING = -0.015f;
    static final float BODY_SPACING = 0f;

    // ---- roundness (dp) ----
    static final float R_BUTTON = 24f;
    static final float R_PILL = 22f;
    static final float R_CARD = 20f;
    static final float R_PANEL = 18f;
    static final float R_INPUT = 16f;
    static final float R_BAR = 20f;
    static final float R_DIALOG = 20f;
    static final float R_BUBBLE = 20f;
    static final float R_SCREEN = 22f;

    // ---- metallic gold trim ----
    /** Highlight, light gold, gold, deep gold (top-left to bottom-right). */
    static final int[] GOLD_STOPS = {0xFFFFF2B2, 0xFFE6BE68, 0xFFC89B3C, 0xFF8F6B24};
    static final float[] GOLD_POS = {0f, 0.38f, 0.7f, 1f};
    /** Strokes in dp, multiplied by DisplayMetrics.density when drawn (full resolution, anti-aliased). */
    static final float STROKE_DP = 1.5f;
    static final float STROKE_THIN_DP = 1.25f;
    /** Subtle inner highlight line just inside the trim. */
    static final int INNER_HIGHLIGHT = 0x59FFF2B2;
    static final float INNER_HIGHLIGHT_DP = 0.6f;
    /** Soft glass sheen over the top of a surface (ARGB at the top edge, fading to clear). */
    static final int SHEEN_TOP = 0x2EFFFFFF;

    /** Maps an older ad-hoc radius to the nearest Apple token (buttons/pills, cards/panels, inputs). */
    static float snap(float dp) {
        if (dp >= 22f) return R_BUTTON;
        if (dp >= 17f) return R_CARD;
        if (dp >= 13f) return R_PILL;
        return R_INPUT;
    }
}
