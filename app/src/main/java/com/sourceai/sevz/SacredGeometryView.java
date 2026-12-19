package com.sourceai.sevz;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

/**
 * 0.1.32 final approved v7 background layer for the luxury pages (Command Center, Connectors, Device access, Live voice)
 * and the 0110 lock screen: crisp STATIC fine-line engraved gold sacred geometry, no rotation (Kate: leave rotation out).
 * Layout follows the v7 reference: Flower of Life (upper left), Seed of Life (top centre), Metatron's Cube (upper right),
 * Sri Yantra centrepiece, 3D Star Tetrahedron (lower left), 3D Icosahedron (lower right), small Seed of Life (bottom centre).
 * Decorative only: never clickable, never focusable, and it does not consume touches.
 */
final class SacredGeometryView extends View {
    private final float dens;
    private final Sacred.Art flower, seedTop, metatron, yantra, merkaba, icosa, seedBottom;
    private final Sacred.Art flowerHi, seedTopHi, metatronHi, yantraHi, merkabaHi, icosaHi, seedBottomHi;
    private final Sacred.Art flowerLo, seedTopLo, metatronLo, yantraLo, merkabaLo, icosaLo, seedBottomLo;

    /** Engraved fine-line metallic gold inks (RGB). */
    static final int ENGRAVE_DEEP = 0x7D5512, ENGRAVE_MAIN = 0xA47620, ENGRAVE_BRIGHT = 0xE2BE62;
    static final float ALPHA = 0.86f, STROKE_DP = 0.9f;

    SacredGeometryView(Context c) {
        super(c);
        dens = c.getResources().getDisplayMetrics().density;
        setClickable(false); setFocusable(false); setEnabled(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        float a = ALPHA, sw = STROKE_DP;
        flower = art(Sacred.Kind.FLOWER_OF_LIFE, a, sw, ENGRAVE_MAIN);
        seedTop = art(Sacred.Kind.SEED_OF_LIFE, a, sw, ENGRAVE_MAIN);
        metatron = art(Sacred.Kind.METATRON, a * 0.9f, sw * 0.85f, ENGRAVE_MAIN);
        yantra = art(Sacred.Kind.SRI_YANTRA, a, sw, ENGRAVE_MAIN);
        merkaba = art(Sacred.Kind.STAR_TETRAHEDRON, a, sw, ENGRAVE_MAIN);
        icosa = art(Sacred.Kind.ICOSAHEDRON, a, sw, ENGRAVE_MAIN);
        seedBottom = art(Sacred.Kind.SEED_OF_LIFE, a, sw, ENGRAVE_MAIN);
        flowerHi = art(Sacred.Kind.FLOWER_OF_LIFE, a * 0.55f, sw * 0.7f, ENGRAVE_BRIGHT);
        seedTopHi = art(Sacred.Kind.SEED_OF_LIFE, a * 0.55f, sw * 0.7f, ENGRAVE_BRIGHT);
        metatronHi = art(Sacred.Kind.METATRON, a * 0.5f, sw * 0.6f, ENGRAVE_BRIGHT);
        yantraHi = art(Sacred.Kind.SRI_YANTRA, a * 0.55f, sw * 0.7f, ENGRAVE_BRIGHT);
        merkabaHi = art(Sacred.Kind.STAR_TETRAHEDRON, a * 0.55f, sw * 0.7f, ENGRAVE_BRIGHT);
        icosaHi = art(Sacred.Kind.ICOSAHEDRON, a * 0.55f, sw * 0.7f, ENGRAVE_BRIGHT);
        seedBottomHi = art(Sacred.Kind.SEED_OF_LIFE, a * 0.55f, sw * 0.7f, ENGRAVE_BRIGHT);
        flowerLo = art(Sacred.Kind.FLOWER_OF_LIFE, a * 0.6f, sw, ENGRAVE_DEEP);
        seedTopLo = art(Sacred.Kind.SEED_OF_LIFE, a * 0.6f, sw, ENGRAVE_DEEP);
        metatronLo = art(Sacred.Kind.METATRON, a * 0.55f, sw * 0.85f, ENGRAVE_DEEP);
        yantraLo = art(Sacred.Kind.SRI_YANTRA, a * 0.6f, sw, ENGRAVE_DEEP);
        merkabaLo = art(Sacred.Kind.STAR_TETRAHEDRON, a * 0.6f, sw, ENGRAVE_DEEP);
        icosaLo = art(Sacred.Kind.ICOSAHEDRON, a * 0.6f, sw, ENGRAVE_DEEP);
        seedBottomLo = art(Sacred.Kind.SEED_OF_LIFE, a * 0.6f, sw, ENGRAVE_DEEP);
    }

    private Sacred.Art art(Sacred.Kind k, float a, float sw, int rgb) {
        return new Sacred.Art(k, a, Sacred.Place.CENTER, 1f, dens, sw, rgb);
    }

    /** Static engraved placement: deep shadow down-right, bright highlight up-left, main line on top. No rotation. */
    static void place(Canvas c, Sacred.Art lo, Sacred.Art hi, Sacred.Art main, float cx, float cy, float size, float dens) {
        float e = Math.max(0.6f, 0.7f * dens);
        draw(c, lo, cx + e, cy + e, size);
        draw(c, hi, cx - e * 0.7f, cy - e * 0.7f, size);
        draw(c, main, cx, cy, size);
    }

    private static void draw(Canvas c, Sacred.Art art, float cx, float cy, float size) {
        art.setBounds(Math.round(cx - size / 2), Math.round(cy - size / 2), Math.round(cx + size / 2), Math.round(cy + size / 2));
        art.draw(c);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float m = Math.min(w, h);
        place(c, flowerLo, flowerHi, flower, w * 0.21f, h * 0.20f, m * 0.34f, dens);
        place(c, seedTopLo, seedTopHi, seedTop, w * 0.50f, h * 0.125f, m * 0.17f, dens);
        place(c, metatronLo, metatronHi, metatron, w * 0.79f, h * 0.21f, m * 0.32f, dens);
        place(c, yantraLo, yantraHi, yantra, w * 0.50f, h * 0.475f, m * 0.80f, dens);
        place(c, merkabaLo, merkabaHi, merkaba, w * 0.22f, h * 0.775f, m * 0.34f, dens);
        place(c, icosaLo, icosaHi, icosa, w * 0.77f, h * 0.775f, m * 0.32f, dens);
        place(c, seedBottomLo, seedBottomHi, seedBottom, w * 0.50f, h * 0.905f, m * 0.13f, dens);
        // static: no invalidate loop, no rotation
    }
}
