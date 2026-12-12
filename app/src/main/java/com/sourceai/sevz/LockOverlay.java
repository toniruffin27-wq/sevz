package com.sourceai.sevz;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 0.1.27: the process-lifetime 0110 lock screen in the Great Source AI lock-screen style (sky ending in
 * soft light peach, gold-trimmed glass card, vector emblem, round gold keypad, haptics). It is drawn over
 * the decor view only while {@link ProcessSession#needsPin()} is true, i.e. after a fresh cold start or the
 * manual Lock button. Home, app switching, screen-off, DeX and Multi-Window never bring it back.
 */
final class LockOverlay {
    private LockOverlay() {}
    static final String TAG = "sevz-lock";

    /** Shows the lock if the session is locked. Returns true while locked. */
    static boolean guard(Activity a, Runnable onUnlocked) {
        ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
        View old = decor.findViewWithTag(TAG);
        if (!ProcessSession.needsPin()) { if (old != null) decor.removeView(old); return false; }
        if (old != null) return true;
        decor.addView(build(a, decor, onUnlocked), new FrameLayout.LayoutParams(-1, -1));
        return true;
    }
    /** Manual Lock: ends the session, revokes every suite token, shows the lock at once. */
    static void lockNow(Activity a, Runnable onUnlocked) {
        EcosystemAuthBroker.lockAndRevoke();
        guard(a, onUnlocked);
    }

    private static View build(Activity a, ViewGroup decor, Runnable onUnlocked) {
        boolean night = LuxuryUi.night();
        FrameLayout ov = new FrameLayout(a); ov.setTag(TAG);
        ov.setBackground(LuxuryUi.sky(night));
        ov.setClickable(true); ov.setFocusable(true);   // swallows every touch behind it
        ov.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);

        LinearLayout card = new LinearLayout(a); card.setOrientation(LinearLayout.VERTICAL); card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(AppleStyle.trim(a.getResources().getDisplayMetrics().density, AppleStyle.Kind.CARD));
        int p = LuxuryUi.px(a, 32); card.setPadding(p, p, p, p);
        ImageView em = new ImageView(a); em.setImageResource(R.drawable.ic_sevz_emblem); em.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(em, new LinearLayout.LayoutParams(LuxuryUi.px(a, 72), LuxuryUi.px(a, 72)));
        TextView t = new TextView(a); t.setText("Source AI Sevz"); t.setTextSize(26); t.setTextColor(0xFFF3D27A); AppleStyle.title(t); t.setGravity(Gravity.CENTER);
        t.setPadding(0, LuxuryUi.px(a, 12), 0, 0); card.addView(t);
        TextView sub = new TextView(a); sub.setText("Enter your code"); sub.setTextSize(15); sub.setTextColor(0xFFD9C48A); AppleStyle.body(sub); sub.setGravity(Gravity.CENTER);
        card.addView(sub);

        final StringBuilder code = new StringBuilder();
        LinearLayout dots = new LinearLayout(a); dots.setGravity(Gravity.CENTER); dots.setPadding(0, LuxuryUi.px(a, 18), 0, LuxuryUi.px(a, 18));
        final View[] d = new View[LuxuryTokens.LOCK_DIGITS];
        for (int i = 0; i < d.length; i++) { d[i] = new View(a); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LuxuryUi.px(a, 16), LuxuryUi.px(a, 16)); lp.setMargins(LuxuryUi.px(a, 10), 0, LuxuryUi.px(a, 10), 0); dots.addView(d[i], lp); }
        card.addView(dots);
        Runnable paint = () -> { for (int i = 0; i < d.length; i++) { GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setStroke(LuxuryUi.px(a, 1.5f), 0xFFE6BE68); g.setColor(i < code.length() ? 0xFFE6BE68 : Color.TRANSPARENT); d[i].setBackground(g); } };
        paint.run();

        GridLayout pad = new GridLayout(a); pad.setColumnCount(3);
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫"};
        for (String k : keys) {
            Button b = new Button(a); b.setText(k); b.setAllCaps(false); b.setTextSize(24); b.setTextColor(0xFFF3E2B3); b.setTypeface(AppleStyle.light()); b.setTag(R.id.sevz_apple, Boolean.TRUE);
            int s = LuxuryUi.px(a, 76);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(); lp.width = s; lp.height = s; lp.setMargins(LuxuryUi.px(a, 8), LuxuryUi.px(a, 8), LuxuryUi.px(a, 8), LuxuryUi.px(a, 8));
            if (k.isEmpty()) { View sp = new View(a); pad.addView(sp, lp); continue; }
            b.setBackground(AppleStyle.trim(a.getResources().getDisplayMetrics().density, 40f, 0xE60A0F24, true));
            b.setContentDescription(k.equals("⌫") ? "Delete digit" : k);
            LuxuryUi.touch(b);
            b.setOnClickListener(v -> {
                LuxuryUi.tick(v);
                if (k.equals("⌫")) { if (code.length() > 0) code.setLength(code.length() - 1); paint.run(); return; }
                if (code.length() >= LuxuryTokens.LOCK_DIGITS) return;
                code.append(k); paint.run();
                if (code.length() == LuxuryTokens.LOCK_DIGITS) {
                    if (ProcessSession.unlockWithCode(code.toString())) {
                        LuxuryUi.confirm(v);
                        ov.animate().alpha(0f).setDuration(LuxuryTokens.MOTION_SLOW).withEndAction(() -> { decor.removeView(ov); if (onUnlocked != null) onUnlocked.run(); }).start();
                    } else {
                        LuxuryUi.reject(v); sub.setText("That code isn't right. Try again."); sub.setTextColor(0xFFFFB4A8);
                        dots.animate().translationX(LuxuryUi.dp(a, 12)).setDuration(60).withEndAction(() -> dots.animate().translationX(-LuxuryUi.dp(a, 12)).setDuration(60).withEndAction(() -> dots.animate().translationX(0).setDuration(80).start()).start()).start();
                        code.setLength(0); paint.run();
                    }
                }
            });
            pad.addView(b, lp);
        }
        card.addView(pad);
        TextView note = new TextView(a); note.setText("Asked only after a fresh start or when you tap Lock."); note.setTextSize(12); note.setTextColor(0xFFB8A67E); AppleStyle.body(note); note.setGravity(Gravity.CENTER);
        note.setPadding(0, LuxuryUi.px(a, 10), 0, 0); card.addView(note);

        ov.addView(card, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        ov.setAlpha(0f); ov.animate().alpha(1f).setDuration(LuxuryTokens.MOTION_MED).start();
        return ov;
    }
}
