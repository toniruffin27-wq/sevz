package com.sourceai.sevz;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** v0.1.25 Apple-style finish: sans typography, generous roundness and anti-aliased full-density metallic gold trim. Tokens live in {@link AppleTokens}. */
final class AppleStyle {
    private AppleStyle() {}

    // ---------------- typography ----------------
    private static Typeface reg, med, lit;
    static Typeface regular() { if (reg == null) reg = Typeface.create(AppleTokens.FONT_REGULAR, Typeface.NORMAL); return reg; }
    static Typeface medium() { if (med == null) med = Typeface.create(AppleTokens.FONT_MEDIUM, Typeface.NORMAL); return med; }
    static Typeface light() { if (lit == null) lit = Typeface.create(AppleTokens.FONT_LIGHT, Typeface.NORMAL); return lit; }
    private static Typeface ser;
    /** 0.1.30 SEVZ distinct structure: editorial serif voice sanctuary display face. */
    static Typeface serifDisplay() { if (ser == null) ser = Typeface.create(Typeface.SERIF, Typeface.NORMAL); return ser; }

    /** Title / heading: medium weight with the slight negative tracking. */
    static TextView title(TextView t) { t.setTypeface(medium()); t.setLetterSpacing(AppleTokens.TITLE_SPACING); t.setTag(R.id.sevz_apple, Boolean.TRUE); return t; }
    /** Body text: regular weight, no tracking. */
    static TextView body(TextView t) { t.setTypeface(regular()); t.setLetterSpacing(AppleTokens.BODY_SPACING); t.setTag(R.id.sevz_apple, Boolean.TRUE); return t; }
    /** Buttons, labels and values: medium weight. */
    static TextView label(TextView t) { t.setTypeface(medium()); t.setTag(R.id.sevz_apple, Boolean.TRUE); return t; }

    /** Keeps a view's weight (bold or not) but moves any serif, script, mono or default face onto the Apple-style sans. Runs once per view. */
    static void font(TextView t) {
        if (t.getTag(R.id.sevz_apple) != null) return;
        Typeface cur = t.getTypeface();
        boolean heavy = cur != null && cur.isBold();
        t.setTypeface(heavy ? medium() : regular());
        t.setTag(R.id.sevz_apple, Boolean.TRUE);
    }

    /** Applies the sans face to every TextView (buttons, inputs, switches, chat bubbles, dialogs) under a view. */
    static void restyleTree(View v) {
        if (v == null) return;
        if (v instanceof TextView) font((TextView) v);
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) restyleTree(g.getChildAt(i)); }
    }

    // ---------------- surfaces ----------------
    enum Kind { SCREEN, HEADER, AVATAR_FRAME, CARD, PANEL, BUTTON, BUTTON_GOLD, BUTTON_OK, BUTTON_STOP, INPUT_BAR, FIELD }

    static float density(View v) { return v.getResources().getDisplayMetrics().density; }

    static void bg(View v, Kind k) { v.setBackground(trim(density(v), k)); }

    static GoldTrim trim(float d, Kind k) {
        switch (k) {
            case SCREEN: return new GoldTrim(d, AppleTokens.R_SCREEN, AppleTokens.STROKE_DP, 0xF004060C, null, false, true);
            case HEADER: return new GoldTrim(d, AppleTokens.R_BAR, AppleTokens.STROKE_DP, 0xCC050810, null, true, true);
            case AVATAR_FRAME: return new GoldTrim(d, AppleTokens.R_CARD, AppleTokens.STROKE_DP, 0, null, false, true);
            case CARD: return new GoldTrim(d, AppleTokens.R_CARD, AppleTokens.STROKE_DP, LuxuryTokens.GLASS_DARK, null, true, true);
            case PANEL: return new GoldTrim(d, AppleTokens.R_PANEL, AppleTokens.STROKE_DP, LuxuryTokens.GLASS_DARK, null, true, true);
            case BUTTON_GOLD: return new GoldTrim(d, AppleTokens.R_BUTTON, AppleTokens.STROKE_DP, 0, new int[]{0xFFF3D27A, 0xFFD4AF37, 0xFFB8902E}, true, true);
            case BUTTON_OK: return new GoldTrim(d, AppleTokens.R_BUTTON, AppleTokens.STROKE_DP, LuxuryTokens.GLASS_DARK, null, true, true);
            case BUTTON_STOP: return new GoldTrim(d, AppleTokens.R_BUTTON, AppleTokens.STROKE_DP, 0xFFC62828, null, true, true);
            case INPUT_BAR: return new GoldTrim(d, AppleTokens.R_BAR, AppleTokens.STROKE_DP, 0xE6050810, null, true, true);
            case FIELD: return new GoldTrim(d, AppleTokens.R_INPUT, AppleTokens.STROKE_THIN_DP, LuxuryTokens.GLASS_DARK, null, false, true);
            default: return new GoldTrim(d, AppleTokens.R_BUTTON, AppleTokens.STROKE_DP, LuxuryTokens.GLASS_DARK, null, true, true);
        }
    }

    /** A gold-trimmed rounded surface with an arbitrary fill. Radius is snapped to an Apple token. */
    static GoldTrim trim(float d, float radiusDp, int fill, boolean thin) {
        return new GoldTrim(d, radiusDp, thin ? AppleTokens.STROKE_THIN_DP : AppleTokens.STROKE_DP, fill, null, true, true);
    }

    /** Gold trim only (transparent inside), e.g. the whole-window frame. */
    static GoldTrim border(float d) { return new GoldTrim(d, AppleTokens.R_SCREEN, AppleTokens.STROKE_DP, 0, null, false, true); }

    /** Horizontal metallic gold rule (replaces the old pale-blue divider lines). */
    static android.graphics.drawable.GradientDrawable rule() {
        return new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, AppleTokens.GOLD_STOPS);
    }

    /** A gold-trimmed chat bubble with a diagonal two-colour fill. */
    static GoldTrim bubble(float d, int a, int b) {
        return new GoldTrim(d, AppleTokens.R_BUBBLE, AppleTokens.STROKE_THIN_DP, 0, new int[]{a, b}, true, true);
    }

    /**
     * Rounded surface framed in a multi-stop metallic gold gradient (AppleTokens.GOLD_STOPS), anti-aliased, stroke = dp x DisplayMetrics.density,
     * with a thin inner highlight line and an optional glass sheen. A gradient array fills top-to-bottom (3 stops) or diagonally (2 stops).
     */
    static final class GoldTrim extends Drawable {
        private final float d, radiusDp, strokeDp;
        private final int fill;
        private final int[] grad;
        private final boolean glass, trim;
        private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Paint sheenP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokeP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Paint hiP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF(), rh = new RectF();
        private int alpha = 255;

        GoldTrim(float density, float radiusDp, float strokeDp, int fill, int[] grad, boolean glass, boolean trim) {
            this.d = density; this.radiusDp = radiusDp; this.strokeDp = strokeDp; this.fill = fill; this.grad = grad; this.glass = glass; this.trim = trim;
            strokeP.setStyle(Paint.Style.STROKE); hiP.setStyle(Paint.Style.STROKE);
            strokeP.setStrokeWidth(strokeDp * d);
            hiP.setStrokeWidth(Math.max(1f, AppleTokens.INNER_HIGHLIGHT_DP * d)); hiP.setColor(AppleTokens.INNER_HIGHLIGHT);
            fillP.setColor(fill);
        }

        float radiusDp() { return radiusDp; }
        float strokeDp() { return strokeDp; }

        @Override protected void onBoundsChange(Rect b) {
            if (b.width() <= 0 || b.height() <= 0) return;
            strokeP.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, AppleTokens.GOLD_STOPS, AppleTokens.GOLD_POS, Shader.TileMode.CLAMP));
            if (grad != null) {
                if (grad.length == 2) fillP.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, grad[0], grad[1], Shader.TileMode.CLAMP));
                else fillP.setShader(new LinearGradient(0, b.top, 0, b.bottom, grad, null, Shader.TileMode.CLAMP));
            }
            if (glass) sheenP.setShader(new LinearGradient(0, b.top, 0, b.top + b.height() * 0.55f, AppleTokens.SHEEN_TOP, 0x00FFFFFF, Shader.TileMode.CLAMP));
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            float sw = strokeDp * d;
            float r = Math.min(radiusDp * d, Math.min(b.width(), b.height()) / 2f);
            rf.set(b.left + sw / 2f, b.top + sw / 2f, b.right - sw / 2f, b.bottom - sw / 2f);
            float rr = Math.max(0f, r - sw / 2f);
            if (grad != null || (fill >>> 24) != 0) { fillP.setAlpha(grad != null ? alpha : (int) ((fill >>> 24) * alpha / 255f)); c.drawRoundRect(rf, rr, rr, fillP); }
            if (glass) { sheenP.setAlpha(alpha); c.drawRoundRect(rf, rr, rr, sheenP); }
            if (trim) {
                strokeP.setAlpha(alpha);
                c.drawRoundRect(rf, rr, rr, strokeP);
                float in = sw + hiP.getStrokeWidth() / 2f;
                rh.set(b.left + in, b.top + in, b.right - in, b.bottom - in);
                float rh2 = Math.max(0f, r - in);
                if (rh.width() > 2 && rh.height() > 2) { hiP.setAlpha((int) ((AppleTokens.INNER_HIGHLIGHT >>> 24) * alpha / 255f)); c.drawRoundRect(rh, rh2, rh2, hiP); }
            }
        }

        @Override public void getOutline(Outline o) {
            Rect b = getBounds();
            o.setRoundRect(b, Math.min(radiusDp * d, Math.min(b.width(), b.height()) / 2f));
            o.setAlpha(1f);
        }
        @Override public void setAlpha(int a) { alpha = a; invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter cf) { fillP.setColorFilter(cf); strokeP.setColorFilter(cf); sheenP.setColorFilter(cf); hiP.setColorFilter(cf); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
