package com.sourceai.sevz;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.ActionMode;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.SearchEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.SeekBar;

/**
 * v0.1.11 touch polish, one place for every screen and pop-up:
 *  - a visible pressed state (gold highlight + ripple) on everything tappable, and a thin gold outline on tappable things that had none;
 *  - a light haptic tick when a finger lands on something tappable (View.performHapticFeedback, so the system's touch-feedback setting is respected);
 *  - slide-in / slide-out between screens and for full-screen pop-ups.
 */
final class Fx {
    private Fx() {}

    /** Thin gold line that reads on the dark chrome and on the light cards (3:1 or better on white and on navy). */
    static int gold(boolean night) { return night ? 0xFFE8C25A : 0xFFB8860B; }

    // ---- slide transitions
    static void start(Activity a, Intent i) { a.startActivity(i); a.overridePendingTransition(R.anim.sevz_slide_in_right, R.anim.sevz_hold); }
    static void closed(Activity a) { a.overridePendingTransition(R.anim.sevz_hold, R.anim.sevz_slide_out_right); }
    static void dialog(android.app.Dialog d) {
        Window w = d.getWindow();
        if (w == null) return;
        w.getAttributes().windowAnimations = R.style.SevzSlideDialog;
        SourceSuiteUi.fullScreen(d);   // v0.1.22: every window opens/closes full screen
        attach(w, "night".equals(S.p().getString("theme", "light")));
    }

    // ---- haptics + pressed states
    static void attach(final Window w, final boolean night) {
        if (w == null) return;
        Window.Callback orig = w.getCallback();
        if (orig == null || orig instanceof Tick) return;
        w.setCallback(new Tick(orig));
        final View decor = w.getDecorView();
        decor.getViewTreeObserver().addOnGlobalLayoutListener(() -> decorate(decor, night));
    }

    static void decorate(View v, boolean night) {
        if (v == null) return;
        if (v instanceof android.widget.TextView) AppleStyle.font((android.widget.TextView) v);   // v0.1.25: Apple-style sans on every text
        if (v.getTag(R.id.sevz_fx) == null && v.isClickable() && !(v instanceof EditText) && !(v instanceof SeekBar) && !(v instanceof AbsListView)
                && v.getWidth() > 0 && v.getHeight() > 0 && v.getHeight() < v.getResources().getDisplayMetrics().heightPixels * 0.9f) {
            v.setTag(R.id.sevz_fx, Boolean.TRUE);
            try { press(v, night); } catch (Exception e) { S.t("fx: " + e); }
        }
        if (v instanceof ViewGroup && !(v instanceof AbsListView)) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) decorate(g.getChildAt(i), night);
        }
    }

    private static void press(View v, boolean night) {
        float d = v.getResources().getDisplayMetrics().density;
        float r = Math.min(AppleTokens.R_BUTTON * d, Math.min(v.getWidth(), v.getHeight()) / 2f);
        int gold = gold(night);
        Drawable bg = v.getBackground();
        int pl = v.getPaddingLeft(), pt = v.getPaddingTop(), pr = v.getPaddingRight(), pb = v.getPaddingBottom();
        GradientDrawable on = new GradientDrawable(); on.setCornerRadius(r); on.setColor((gold & 0x00FFFFFF) | 0x66000000);
        StateListDrawable pressed = new StateListDrawable();
        pressed.addState(new int[]{android.R.attr.state_pressed}, on);
        pressed.addState(new int[]{}, new ColorDrawable(Color.TRANSPARENT));
        Drawable[] layers;
        if (bg == null || bg instanceof ColorDrawable) {
            GradientDrawable line = new GradientDrawable(); line.setCornerRadius(r); line.setStroke(Math.max(1, (int) (d + 0.5f)), gold); line.setColor(Color.TRANSPARENT);
            layers = bg == null ? new Drawable[]{line, pressed} : new Drawable[]{bg, line, pressed};
        } else layers = new Drawable[]{bg, pressed};
        GradientDrawable mask = new GradientDrawable(); mask.setCornerRadius(r); mask.setColor(Color.BLACK);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf((gold & 0x00FFFFFF) | 0x88000000), new LayerDrawable(layers), mask));
        v.setPadding(pl, pt, pr, pb);
    }

    /** The deepest tappable view under a touch point, or null. */
    static View tappableAt(View root, float x, float y) {
        if (root == null || root.getVisibility() != View.VISIBLE) return null;
        Rect r = new Rect();
        int[] loc = new int[2];
        root.getLocationOnScreen(loc);
        r.set(loc[0], loc[1], loc[0] + root.getWidth(), loc[1] + root.getHeight());
        if (!r.contains((int) x, (int) y)) return null;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View hit = tappableAt(g.getChildAt(i), x, y);
                if (hit != null) return hit;
            }
        }
        return root.isClickable() && root.isEnabled() && !(root instanceof EditText) ? root : null;
    }

    private static final class Tick implements Window.Callback {
        private final Window.Callback c;
        Tick(Window.Callback c) { this.c = c; }
        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                try {
                    Activity a = c instanceof Activity ? (Activity) c : null;
                    View root = a != null ? a.getWindow().getDecorView() : (c instanceof android.app.Dialog ? ((android.app.Dialog) c).getWindow().getDecorView() : null);
                    View hit = tappableAt(root, e.getRawX(), e.getRawY());
                    if (hit != null) hit.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);   // respects the system touch-feedback setting
                } catch (Exception ignored) {}
            }
            return c.dispatchTouchEvent(e);
        }
        @Override public boolean dispatchKeyEvent(KeyEvent e) { return c.dispatchKeyEvent(e); }
        @Override public boolean dispatchKeyShortcutEvent(KeyEvent e) { return c.dispatchKeyShortcutEvent(e); }
        @Override public boolean dispatchTrackballEvent(MotionEvent e) { return c.dispatchTrackballEvent(e); }
        @Override public boolean dispatchGenericMotionEvent(MotionEvent e) { return c.dispatchGenericMotionEvent(e); }
        @Override public boolean dispatchPopulateAccessibilityEvent(AccessibilityEvent e) { return c.dispatchPopulateAccessibilityEvent(e); }
        @Override public View onCreatePanelView(int f) { return c.onCreatePanelView(f); }
        @Override public boolean onCreatePanelMenu(int f, Menu m) { return c.onCreatePanelMenu(f, m); }
        @Override public boolean onPreparePanel(int f, View v, Menu m) { return c.onPreparePanel(f, v, m); }
        @Override public boolean onMenuOpened(int f, Menu m) { return c.onMenuOpened(f, m); }
        @Override public boolean onMenuItemSelected(int f, MenuItem i) { return c.onMenuItemSelected(f, i); }
        @Override public void onWindowAttributesChanged(WindowManager.LayoutParams a) { c.onWindowAttributesChanged(a); }
        @Override public void onContentChanged() { c.onContentChanged(); }
        @Override public void onWindowFocusChanged(boolean h) { c.onWindowFocusChanged(h); }
        @Override public void onAttachedToWindow() { c.onAttachedToWindow(); }
        @Override public void onDetachedFromWindow() { c.onDetachedFromWindow(); }
        @Override public void onPanelClosed(int f, Menu m) { c.onPanelClosed(f, m); }
        @Override public boolean onSearchRequested() { return c.onSearchRequested(); }
        @Override public boolean onSearchRequested(SearchEvent e) { return c.onSearchRequested(e); }
        @Override public ActionMode onWindowStartingActionMode(ActionMode.Callback cb) { return c.onWindowStartingActionMode(cb); }
        @Override public ActionMode onWindowStartingActionMode(ActionMode.Callback cb, int t) { return c.onWindowStartingActionMode(cb, t); }
        @Override public void onActionModeStarted(ActionMode m) { c.onActionModeStarted(m); }
        @Override public void onActionModeFinished(ActionMode m) { c.onActionModeFinished(m); }
    }
}
