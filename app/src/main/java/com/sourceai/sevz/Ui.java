package com.sourceai.sevz;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Programmatic settings chrome, styled to match Great Source AI (gold on cream or night). Logic is unchanged. */
final class Ui {
    /** v0.1.7: decorative animations (orb, figure, sky shimmer) redraw at ~30 fps instead of the 120 Hz screen rate: less work per second, less jank. */
    static final long FRAME_MS = 33;
    /** Schedules exactly one redraw ~FRAME_MS from now (a newer request replaces an older one, so redraw chains never pile up). */
    static void nextFrame(android.view.View v, Runnable tick) { v.removeCallbacks(tick); v.postOnAnimationDelayed(tick, FRAME_MS); }

    private Ui() {}
    static float dp(Activity a, float v) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, a.getResources().getDisplayMetrics()); }
    static int dpI(Activity a, float v) { return (int) (dp(a, v) + 0.5f); }

    static Theme theme(Activity a) {
        return Theme.get("night".equals(S.p().getString("theme", "light")));
    }

    /** v0.1.25: Apple-style sans title face (the old serif small-caps face is gone). */
    static Typeface titleFace(Activity a) { return AppleStyle.medium(); }

    static LinearLayout page(Activity a, String title) {
        Theme th = theme(a);
        FrameLayout root = new FrameLayout(a);
        // v0.1.27 Part 9: GSAI lock-screen sky ending in soft light peach behind a gold-trimmed dark glass sheet
        root.setBackground(LuxuryUi.sky(th.night));
        root.setForeground(SourceSuiteUi.appBorder(a.getResources().getDisplayMetrics().density));
        int inset = dpI(a, 16);
        root.setPadding(inset, inset, inset, inset);
        ScrollView sv = new ScrollView(a);
        AppleStyle.bg(sv, AppleStyle.Kind.SCREEN);
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = dpI(a, 20);
        l.setPadding(p, p, p, p * 2);
        sv.addView(l);
        root.addView(sv);
        a.setContentView(root);
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> AppleStyle.restyleTree(root));   // v0.1.25: sans face on every text, including late-added rows
        a.getWindow().setStatusBarColor(th.night ? Color.BLACK : LuxuryTokens.PEACH_SKY[0]);
        a.getWindow().setNavigationBarColor(th.night ? LuxuryTokens.NIGHT_LOCK[3] : LuxuryTokens.LIGHT_PEACH);
        a.getWindow().getDecorView().setSystemUiVisibility(android.os.Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
        TextView t = new TextView(a);
        t.setText(title);
        t.setTextColor(th.dialogAccent);
        t.setTextSize(22);
        AppleStyle.title(t);
        l.addView(t);
        View line = new View(a);
        line.setBackground(AppleStyle.rule());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dpI(a, 1));
        lp.topMargin = dpI(a, 4);
        lp.bottomMargin = dpI(a, 8);
        l.addView(line, lp);
        return l;
    }

    static TextView h(Activity a, LinearLayout l, String s) {
        Theme th = theme(a);
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextColor(th.dialogAccent);
        t.setTextSize(19);
        AppleStyle.title(t);
        t.setPadding(0, dpI(a, 18), 0, dpI(a, 2));
        l.addView(t);
        View line = new View(a);
        line.setBackground(AppleStyle.rule());
        l.addView(line, new LinearLayout.LayoutParams(-1, dpI(a, 1)));
        return t;
    }

    static TextView note(Activity a, LinearLayout l, String s) {
        Theme th = theme(a);
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextColor(th.night ? Color.parseColor("#C8C8C8") : th.hint);
        t.setTextSize(12);
        t.setPadding(0, dpI(a, 6), 0, dpI(a, 4));
        l.addView(t);
        return t;
    }

    static Button btn(Activity a, LinearLayout l, String s, int color, View.OnClickListener on) {
        Theme th = theme(a);
        Button b = new Button(a);
        b.setText(s);
        b.setAllCaps(false);
        AppleStyle.label(b);
        boolean okGreen = color == 0xFF8BE0A4;
        b.setTextColor(okGreen ? 0xFF8BE0A4 : (th.night ? Color.parseColor("#F3E2B3") : th.fieldText));
        b.setTextSize(14);
        AppleStyle.bg(b, okGreen ? AppleStyle.Kind.BUTTON_OK : AppleStyle.Kind.BUTTON);
        b.setMinHeight(dpI(a, 48));
        b.setMinimumHeight(dpI(a, 48));
        int pad = dpI(a, 12);
        b.setPadding(pad, pad, pad, pad);
        b.setContentDescription(s);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dpI(a, 6), 0, 0);
        if (l != null) l.addView(b, lp);
        b.setOnClickListener(LuxuryUi.tap(on));   // v0.1.27: haptic + gold ripple + eased press
        LuxuryUi.touch(b);
        return b;
    }

    static Switch sw(Activity a, LinearLayout l, String s, boolean on, CompoundButton.OnCheckedChangeListener cb) {
        Theme th = theme(a);
        Switch w = new Switch(a);
        w.setText(s);
        w.setTextColor(th.dialogText);
        w.setTextSize(15);
        w.setChecked(on);
        w.setPadding(0, dpI(a, 8), 0, dpI(a, 8));
        w.setOnCheckedChangeListener(cb);
        l.addView(w);
        return w;
    }

    static EditText field(Activity a, LinearLayout l, String hint, String value, boolean multi, boolean secret) {
        Theme th = theme(a);
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setText(value);
        e.setTextColor(th.fieldText);
        e.setHintTextColor(th.hint);
        e.setTextSize(15);
        if (secret) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        else if (multi) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setMinLines(3);
            e.setGravity(android.view.Gravity.TOP);
        }
        AppleStyle.bg(e, AppleStyle.Kind.FIELD);
        int p = dpI(a, 12);
        e.setPadding(p, p, p, p);
        e.setMinHeight(dpI(a, 48));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dpI(a, 4), 0, dpI(a, 4));
        l.addView(e, lp);
        return e;
    }
    static void toast(Activity a, String s) { S.t("toast: " + s); android.widget.Toast.makeText(a, s, android.widget.Toast.LENGTH_LONG).show(); }
}
