package com.sourceai.sevz;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 0.1.27 Part 9 luxury layer (Android side of {@link LuxuryTokens}): the Great Source AI lock-screen sky
 * ending in soft light peach, gold-trimmed glass cards, gold ripple + haptic on every control, eased
 * press motion, and one look for empty / loading / error states. Every icon is a VectorDrawable.
 */
final class LuxuryUi {
    /** 0.1.30 Tab S11 (2560x1600, 120 Hz): request the highest available display refresh rate. */
    static void enableHighRefresh(Activity a) {
        if (a == null || a.getWindow() == null || android.os.Build.VERSION.SDK_INT < 23) return;
        try {
            android.view.Display d = android.os.Build.VERSION.SDK_INT >= 30 ? a.getDisplay() : a.getWindowManager().getDefaultDisplay();
            if (d == null) return;
            android.view.Display.Mode best = null;
            for (android.view.Display.Mode m : d.getSupportedModes()) {
                if (best == null || m.getRefreshRate() > best.getRefreshRate()) best = m;
            }
            if (best != null) {
                android.view.WindowManager.LayoutParams lp = a.getWindow().getAttributes();
                lp.preferredDisplayModeId = best.getModeId();
                a.getWindow().setAttributes(lp);
            }
        } catch (Throwable ignored) {}
    }
    private LuxuryUi() {}

    static float dp(Activity a, float v) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, a.getResources().getDisplayMetrics()); }
    static int px(Activity a, float v) { return (int) (dp(a, v) + 0.5f); }
    static boolean night() { return "night".equals(S.p().getString("theme", "light")); }

    /** Vertical four-stop sky (GSAI lock-screen positions) at full resolution, any size. */
    static final class Sky extends Drawable {
        private final int[] colors; private final Paint p = new Paint(Paint.DITHER_FLAG);
        Sky(int[] colors) { this.colors = colors; }
        @Override protected void onBoundsChange(Rect b) { p.setShader(new LinearGradient(0, b.top, 0, b.bottom, colors, colors.length == LuxuryTokens.PEACH_POS.length ? LuxuryTokens.PEACH_POS : null, Shader.TileMode.CLAMP)); }
        @Override public void draw(Canvas c) { c.drawRect(getBounds(), p); }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
    static Drawable sky(boolean night) { return new Sky(night ? LuxuryTokens.NIGHT_LOCK : LuxuryTokens.PEACH_SKY); }

    // ---------------- touch: gold ripple, haptic tick, eased press scale ----------------
    static void touch(View v) {
        GradientDrawable mask = new GradientDrawable(); mask.setColor(Color.WHITE); mask.setCornerRadius(AppleTokens.R_BUTTON * v.getResources().getDisplayMetrics().density);
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(LuxuryTokens.RIPPLE), null, mask));
        v.setHapticFeedbackEnabled(true);
        v.setOnTouchListener((x, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) x.animate().scaleX(LuxuryTokens.PRESS_SCALE).scaleY(LuxuryTokens.PRESS_SCALE).setDuration(LuxuryTokens.MOTION_FAST).start();
            else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) x.animate().scaleX(1f).scaleY(1f).setDuration(LuxuryTokens.MOTION_MED).start();
            return false;
        });
    }
    static void tick(View v) { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); }
    static View.OnClickListener tap(View.OnClickListener l) { return v -> { tick(v); if (l != null) l.onClick(v); }; }
    static void reject(View v) { if (Build.VERSION.SDK_INT >= 30) v.performHapticFeedback(HapticFeedbackConstants.REJECT); else v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); }
    static void confirm(View v) { if (Build.VERSION.SDK_INT >= 30) v.performHapticFeedback(HapticFeedbackConstants.CONFIRM); else v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); }

    // ---------------- page ----------------
    /** Full luxury page: peach sky, gold-trimmed header with Back, title, subtitle and vector emblem; returns the scrolling column. */
    static LinearLayout page(Activity a, String title, String subtitle, int iconRes) {
        boolean n = night();
        a.getWindow().setStatusBarColor(n ? Color.BLACK : LuxuryTokens.PEACH_SKY[0]);
        a.getWindow().setNavigationBarColor(n ? LuxuryTokens.NIGHT_LOCK[3] : LuxuryTokens.LIGHT_PEACH);
        int flags = 0;
        if (!n) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;   // 0.1.28: the bottom edge is light peach in both modes, so dark nav icons
        a.getWindow().getDecorView().setSystemUiVisibility(flags);
        FrameLayout root = new FrameLayout(a);
        root.setBackground(sky(n));
        root.addView(new SacredGeometryView(a), new FrameLayout.LayoutParams(-1, -1));   // 0.1.31 rotating metallic gold Sri Yantra + tetrahedrons
        root.setForeground(SourceSuiteUi.appBorder(a.getResources().getDisplayMetrics().density));
        LinearLayout col = new LinearLayout(a); col.setOrientation(LinearLayout.VERTICAL);
        int g = px(a, LuxuryTokens.GAP_M);
        col.setPadding(g, g, g, 0);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout bar = new LinearLayout(a); bar.setOrientation(LinearLayout.HORIZONTAL); bar.setGravity(Gravity.CENTER_VERTICAL);
        AppleStyle.bg(bar, AppleStyle.Kind.HEADER);
        bar.setPadding(px(a, 8), px(a, 8), px(a, 16), px(a, 8));
        Button back = new Button(a); back.setText("‹ Back"); back.setAllCaps(false); back.setTextSize(16); back.setTextColor(0xFFF3E2B3);
        back.setBackgroundColor(Color.TRANSPARENT); back.setMinHeight(px(a, 48)); back.setMinimumHeight(px(a, 48)); back.setContentDescription("Back");
        AppleStyle.label(back); touch(back); back.setOnClickListener(tap(v -> a.finish()));
        bar.addView(back);
        LinearLayout tt = new LinearLayout(a); tt.setOrientation(LinearLayout.VERTICAL); tt.setPadding(px(a, 8), 0, 0, 0);
        TextView t = new TextView(a); t.setText(title); t.setTextSize(LuxuryTokens.TITLE_SP); t.setTextColor(0xFFF3D27A); AppleStyle.title(t);
        if (Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        tt.addView(t);
        if (subtitle != null) { TextView s = new TextView(a); s.setText(subtitle); s.setTextSize(LuxuryTokens.SMALL_SP); s.setTextColor(0xFFD9C48A); AppleStyle.body(s); tt.addView(s); }
        bar.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
        if (iconRes != 0) { ImageView ic = new ImageView(a); ic.setImageResource(iconRes); ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); bar.addView(ic, new LinearLayout.LayoutParams(px(a, 36), px(a, 36))); }
        col.addView(bar);

        ScrollView sv = new ScrollView(a); sv.setClipToPadding(false);
        LinearLayout body = new LinearLayout(a); body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, px(a, LuxuryTokens.GAP_M), 0, px(a, LuxuryTokens.GAP_XL * 2));
        // Tab S11 landscape: keep reading width comfortable (max ~ 920dp), centred
        FrameLayout centre = new FrameLayout(a);
        float wDp = a.getResources().getDisplayMetrics().widthPixels / a.getResources().getDisplayMetrics().density;
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(wDp > 1000 ? px(a, 920) : -1, -2, Gravity.CENTER_HORIZONTAL);
        centre.addView(body, blp);
        sv.addView(centre);
        col.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        a.setContentView(root);
        root.setAlpha(0f); root.animate().alpha(1f).setDuration(LuxuryTokens.MOTION_MED).start();
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> AppleStyle.restyleTree(root));
        return body;
    }

    // ---------------- building blocks ----------------
    static LinearLayout card(Activity a, LinearLayout parent, String heading) {
        LinearLayout c = new LinearLayout(a); c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(AppleStyle.trim(a.getResources().getDisplayMetrics().density, AppleStyle.Kind.CARD));
        int p = px(a, LuxuryTokens.GAP_L); c.setPadding(p, px(a, 20), p, p);
        if (heading != null) { TextView h = new TextView(a); h.setText(heading); h.setTextSize(LuxuryTokens.H_SP); h.setTextColor(0xFFF3D27A); AppleStyle.title(h); c.addView(h);
            View r = new View(a); r.setBackground(AppleStyle.rule()); LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, Math.max(1, px(a, 1))); rl.topMargin = px(a, 6); rl.bottomMargin = px(a, 10); c.addView(r, rl); }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = px(a, LuxuryTokens.GAP_M);
        if (parent != null) parent.addView(c, lp);
        c.setAlpha(0f); c.setTranslationY(dp(a, 12)); c.animate().alpha(1f).translationY(0).setDuration(LuxuryTokens.MOTION_SLOW).start();
        return c;
    }
    static TextView text(Activity a, LinearLayout parent, String s, float sp, int color) {
        TextView t = new TextView(a); t.setText(s); t.setTextSize(sp); t.setTextColor(color); AppleStyle.body(t); t.setLineSpacing(0, 1.15f);
        t.setPadding(0, px(a, 4), 0, px(a, 4)); if (parent != null) parent.addView(t); return t;
    }
    static TextView body(Activity a, LinearLayout p, String s) { return text(a, p, s, LuxuryTokens.BODY_SP, 0xFFF4E4C1); }
    static TextView small(Activity a, LinearLayout p, String s) { return text(a, p, s, LuxuryTokens.SMALL_SP, 0xFFD9C48A); }
    static TextView mono(Activity a, LinearLayout p, String s) { TextView t = text(a, p, s, 14, 0xFFFFF2B2); AppleStyle.label(t); t.setLetterSpacing(0.02f); t.setTextIsSelectable(true);
        t.setBackground(AppleStyle.trim(a.getResources().getDisplayMetrics().density, AppleStyle.Kind.FIELD)); int q = px(a, 12); t.setPadding(q, q, q, q); return t; }

    /** Primary = solid metallic gold with dark ink; secondary = dark glass with cream text. */
    static Button button(Activity a, LinearLayout parent, String label, boolean primary, View.OnClickListener on) {
        Button b = new Button(a); b.setText(label); b.setAllCaps(false); b.setTextSize(15); AppleStyle.label(b);
        b.setTextColor(primary ? LuxuryTokens.INK : 0xFFF3E2B3);
        AppleStyle.bg(b, primary ? AppleStyle.Kind.BUTTON_GOLD : AppleStyle.Kind.BUTTON);
        b.setMinHeight(px(a, LuxuryTokens.TOUCH_MIN)); b.setMinimumHeight(px(a, LuxuryTokens.TOUCH_MIN));
        int q = px(a, 14); b.setPadding(q * 2, q, q * 2, q); b.setContentDescription(label);
        touch(b); b.setOnClickListener(tap(on));
        if (parent != null) { LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = px(a, 8); parent.addView(b, lp); }
        return b;
    }
    static LinearLayout row(Activity a, LinearLayout parent) { LinearLayout r = new LinearLayout(a); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); if (parent != null) parent.addView(r, new LinearLayout.LayoutParams(-1, -2)); return r; }
    static Button inRow(Activity a, LinearLayout row, String label, boolean primary, View.OnClickListener on) {
        Button b = button(a, null, label, primary, on); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1); lp.setMargins(px(a, 4), px(a, 8), px(a, 4), 0); row.addView(b, lp); return b;
    }
    static EditText field(Activity a, LinearLayout parent, String hint, String value, boolean secret) {
        EditText e = new EditText(a); e.setHint(hint); e.setText(value); e.setTextSize(16); e.setTextColor(0xFFF3E2B3); e.setHintTextColor(0xFFB8A67E);
        if (secret) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        AppleStyle.bg(e, AppleStyle.Kind.FIELD); int q = px(a, 14); e.setPadding(q, q, q, q); e.setMinHeight(px(a, 52)); AppleStyle.body(e);
        if (parent != null) { LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = px(a, 6); parent.addView(e, lp); }
        return e;
    }
    /** Rounded status chip (idle / busy / linked ...). */
    static TextView chip(Activity a, String s, int fill, int ink) {
        TextView t = new TextView(a); t.setText(s); t.setTextSize(12); t.setTextColor(ink); AppleStyle.label(t);
        GradientDrawable g = new GradientDrawable(); g.setColor(fill); g.setCornerRadius(dp(a, AppleTokens.R_PILL)); t.setBackground(g);
        t.setPadding(px(a, 12), px(a, 4), px(a, 12), px(a, 4)); return t;
    }

    // ---------------- states ----------------
    enum State { EMPTY, LOADING, ERROR }
    /** One polished look for empty, loading and error states; retry may be null. */
    static LinearLayout state(Activity a, LinearLayout parent, State s, String title, String detail, String retryLabel, View.OnClickListener retry) {
        LinearLayout c = card(a, parent, null); c.setGravity(Gravity.CENTER_HORIZONTAL);
        if (s == State.LOADING) {
            ProgressBar pb = new ProgressBar(a); pb.setIndeterminate(true);
            pb.setIndeterminateTintList(ColorStateList.valueOf(0xFFE6BE68));
            c.addView(pb, new LinearLayout.LayoutParams(px(a, 44), px(a, 44)));
        } else {
            ImageView ic = new ImageView(a); ic.setImageResource(s == State.ERROR ? R.drawable.ic_alert : R.drawable.ic_sparkle);
            ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            c.addView(ic, new LinearLayout.LayoutParams(px(a, 44), px(a, 44)));
        }
        TextView t = text(a, c, title, 18, s == State.ERROR ? 0xFFFFB4A8 : 0xFFF3D27A); t.setGravity(Gravity.CENTER); AppleStyle.title(t);
        if (detail != null) { TextView d = small(a, c, detail); d.setGravity(Gravity.CENTER); }
        if (retry != null) { Button b = button(a, c, retryLabel == null ? "Try again" : retryLabel, true, retry); ((LinearLayout.LayoutParams) b.getLayoutParams()).width = ViewGroup.LayoutParams.WRAP_CONTENT; }
        return c;
    }
}
