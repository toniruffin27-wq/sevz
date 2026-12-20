package com.sourceai.sevz;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/**
 * v0.1.4 page kit for Settings and Library: the animated sky behind, a title bar, optional section list on the left
 * (wide screens), and rounded cards holding rows of "label + short description + control on the right".
 * Every row is one TalkBack stop that says its label, description and state.
 */
final class Kit {
    final Activity a;
    final Theme th;
    final CelestialView sky;
    final ScrollView scroll;
    final LinearLayout body;        // cards go here
    final LinearLayout nav;         // section list (null on narrow screens)
    final boolean wide;

    interface Toggle { void set(boolean on); }
    interface Slide { void set(int progress, boolean fromUser); }

    float dp(float v) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, a.getResources().getDisplayMetrics()); }
    int dpI(float v) { return (int) (dp(v) + 0.5f); }

    Kit(Activity a, String title, Runnable back) { this(a, title, back, true); }

    Kit(Activity a, String title, Runnable back, boolean sideList) {
        this.a = a;
        th = Ui.theme(a);
        a.getWindow().setStatusBarColor(th.night ? Color.parseColor("#000000") : Color.parseColor("#FDFBFF"));
        a.getWindow().setNavigationBarColor(th.night ? Color.parseColor("#000000") : Color.parseColor("#FFD8BE"));   // v0.1.27 soft light peach
        int flags = 0;
        if (!th.night) { flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR; if (Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR; }
        a.getWindow().getDecorView().setSystemUiVisibility(flags);

        FrameLayout root = new FrameLayout(a);
        AppleStyle.bg(root, AppleStyle.Kind.SCREEN);   // the themed plasma border stays
        int inset = dpI(6);
        root.setPadding(inset, inset, inset, inset);
        sky = new CelestialView(a, th.night);
        root.addView(sky, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // title bar
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dpI(8), dpI(6), dpI(12), dpI(6));
        AppleStyle.bg(bar, AppleStyle.Kind.HEADER);
        Button bk = new Button(a);
        bk.setText("‹ Back"); bk.setAllCaps(false); bk.setTextColor(Color.parseColor("#F3E2B3")); bk.setTextSize(16);
        bk.setBackgroundColor(Color.TRANSPARENT); bk.setContentDescription("Back");
        bk.setMinHeight(dpI(48)); bk.setMinimumHeight(dpI(48));
        bk.setOnClickListener(v -> back.run());
        bar.addView(bk);
        TextView t = new TextView(a);
        t.setText(title); t.setTextSize(24); AppleStyle.title(t); t.setTextColor(Color.parseColor("#F3D27A"));
        t.setPadding(dpI(8), 0, 0, 0);
        if (Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        View hx = new View(a);
        hx.setBackground(new Sacred.Art(Sacred.Kind.HEXAGRAM, 0.95f, Sacred.Place.CENTER, 0.9f, a.getResources().getDisplayMetrics().density, 1.2f, 0xD4AF37));
        hx.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        bar.addView(hx, new LinearLayout.LayoutParams(dpI(26), dpI(26)));
        col.addView(bar);

        float widthDp = a.getResources().getDisplayMetrics().widthPixels / a.getResources().getDisplayMetrics().density;
        wide = widthDp >= 840;
        boolean useNav = wide && sideList;
        LinearLayout main = new LinearLayout(a);
        main.setOrientation(LinearLayout.HORIZONTAL);
        col.addView(main, new LinearLayout.LayoutParams(-1, 0, 1));
        if (useNav) {
            ScrollView ns = new ScrollView(a);
            nav = new LinearLayout(a);
            nav.setOrientation(LinearLayout.VERTICAL);
            nav.setPadding(dpI(10), dpI(14), dpI(10), dpI(14));
            ns.addView(nav);
            ns.setBackground(rounded(th.navBg, th.cardStroke, 18));
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(dpI(250), -1);
            nlp.setMargins(dpI(12), dpI(12), 0, dpI(12));
            main.addView(ns, nlp);
        } else nav = null;
        scroll = new ScrollView(a);
        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        int p = dpI(wide ? 20 : 12);
        body.setPadding(p, dpI(12), p, dpI(40));
        scroll.addView(body);
        main.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1));
        a.setContentView(root);
        Fx.attach(a.getWindow(), th.night);   // v0.1.11: pressed states, gold outlines, haptic tick
    }

    /** v0.1.25: Apple radii; surfaces with a visible stroke get the metallic gold trim, plain fills (chips, selections) stay trim-free. */
    android.graphics.drawable.Drawable rounded(int fill, int stroke, float r) {
        float rad = AppleTokens.snap(r);
        float d = a.getResources().getDisplayMetrics().density;
        if (stroke == Color.TRANSPARENT || stroke == fill) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(fill); g.setCornerRadius(rad * d);
            return g;
        }
        return AppleStyle.trim(d, rad, fill, r < 18f);
    }

    /** A section: heading + rounded card. Returns the card to add rows to. Adds a link in the side list on wide screens. */
    LinearLayout section(String title, String icon) {
        TextView h = new TextView(a);
        h.setText(title); h.setTextSize(20); AppleStyle.title(h); h.setTextColor(th.night ? Color.parseColor("#F3D27A") : th.accent);
        h.setShadowLayer(6f, 0, 0, th.captionShadow);
        if (Build.VERSION.SDK_INT >= 28) h.setAccessibilityHeading(true);
        h.setPadding(dpI(6), dpI(18), 0, dpI(8));
        body.addView(h);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(th.cardBg, th.cardStroke, 18));
        card.setPadding(dpI(6), dpI(6), dpI(6), dpI(6));
        if (Build.VERSION.SDK_INT >= 21) { card.setElevation(dp(6)); card.setClipToOutline(false); }   // v0.1.33: subtle executive elevation
        body.addView(card, new LinearLayout.LayoutParams(-1, -2));
        if (nav != null) {
            TextView n = new TextView(a);
            n.setText(icon + "  " + title); n.setTextSize(16); n.setTextColor(th.pageText);
            n.setPadding(dpI(14), dpI(12), dpI(12), dpI(12));
            n.setMinHeight(dpI(48));
            n.setBackground(rounded(Color.TRANSPARENT, Color.TRANSPARENT, 12));
            n.setContentDescription("Go to " + title);
            n.setOnClickListener(v -> {
                scroll.smoothScrollTo(0, Math.max(0, h.getTop() - dpI(4)));
                for (int i = 0; i < nav.getChildCount(); i++) nav.getChildAt(i).setBackground(rounded(Color.TRANSPARENT, Color.TRANSPARENT, 12));
                n.setBackground(rounded(th.navSel, th.navSel, 12));
                h.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
            });
            nav.addView(n, new LinearLayout.LayoutParams(-1, -2));
        }
        return card;
    }

    private void divider(LinearLayout card) {
        if (card.getChildCount() == 0) return;
        View d = new View(a); d.setBackgroundColor(th.cardDivider);
        d.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dpI(1)));
        lp.setMargins(dpI(14), 0, dpI(14), 0);
        card.addView(d, lp);
    }

    /** Label + description on the left, control on the right. */
    LinearLayout row(LinearLayout card, String label, String desc, View control) {
        divider(card);
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dpI(16), dpI(14), dpI(16), dpI(14));   // v0.1.33: cleaner, more generous spacing
        r.setMinimumHeight(dpI(56));
        LinearLayout txt = new LinearLayout(a);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView l = new TextView(a); l.setText(label); l.setTextSize(16); l.setTextColor(th.pageText); AppleStyle.label(l);
        txt.addView(l);
        if (desc != null && !desc.isEmpty()) {
            TextView d = new TextView(a); d.setText(desc); d.setTextSize(13.5f); d.setTextColor(th.pageSub); d.setPadding(0, dpI(2), 0, 0);
            txt.addView(d);
        }
        r.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
        if (control != null) {
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
            clp.leftMargin = dpI(12);
            r.addView(control, clp);
        }
        card.addView(r, new LinearLayout.LayoutParams(-1, -2));
        return r;
    }

    TextView label(LinearLayout row) { return (TextView) ((LinearLayout) row.getChildAt(0)).getChildAt(0); }
    TextView desc(LinearLayout row) { LinearLayout t = (LinearLayout) row.getChildAt(0); return t.getChildCount() > 1 ? (TextView) t.getChildAt(1) : null; }

    /** A switch row: tapping anywhere on the row flips it; TalkBack hears "label, description, switch, on/off". */
    Switch toggle(LinearLayout card, String label, String desc, boolean on, Toggle cb) {
        final Switch sw = new Switch(a);
        sw.setChecked(on);
        sw.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        sw.setClickable(false); sw.setFocusable(false);
        final LinearLayout r = row(card, label, desc, sw);
        r.setClickable(true); r.setFocusable(true);
        r.setBackground(rippleBg());
        r.setContentDescription(label + (desc == null ? "" : ". " + desc));
        r.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Switch.class.getName()); info.setCheckable(true); info.setChecked(sw.isChecked());
            }
        });
        r.setOnClickListener(v -> {
            sw.setChecked(!sw.isChecked());
            cb.set(sw.isChecked());
            r.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED);
        });
        return sw;
    }

    /** A row that does something when tapped, with a chevron or a short value on the right. */
    LinearLayout action(LinearLayout card, String label, String desc, String right, Runnable on) {
        TextView v = new TextView(a);
        v.setText(right == null ? "›" : right); v.setTextSize(right == null ? 24 : 14); v.setTextColor(th.night ? Color.parseColor("#F3D27A") : th.accent);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout r = row(card, label, desc, v);
        r.setClickable(true); r.setFocusable(true);
        r.setBackground(rippleBg());
        r.setContentDescription(label + (right != null && !right.equals("›") ? ", " + right : "") + (desc == null ? "" : ". " + desc));
        r.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) { super.onInitializeAccessibilityNodeInfo(host, info); info.setClassName(Button.class.getName()); }
        });
        r.setOnClickListener(x -> on.run());
        return r;
    }

    /** One of several choices (radio). */
    LinearLayout choice(LinearLayout card, String label, String desc, boolean selected, Runnable pick) {
        TextView v = new TextView(a);
        v.setText(selected ? "●" : "○"); v.setTextSize(20); v.setTextColor(th.night ? Color.parseColor("#F3D27A") : th.accent);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout r = row(card, label, desc, v);
        r.setClickable(true); r.setFocusable(true);
        r.setBackground(rippleBg());
        r.setContentDescription(label + (desc == null ? "" : ". " + desc));
        r.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.RadioButton.class.getName()); info.setCheckable(true); info.setChecked(selected);
            }
        });
        r.setOnClickListener(x -> pick.run());
        return r;
    }

    /** Label + live value on the right, description, then a slider across the card. */
    SeekBar slider(LinearLayout card, String label, String desc, String value, int max, int progress, Slide cb) {
        TextView val = new TextView(a);
        val.setText(value); val.setTextSize(15); AppleStyle.label(val);
        val.setTextColor(th.night ? Color.parseColor("#F3D27A") : th.accent);
        val.setPadding(dpI(10), dpI(4), dpI(10), dpI(4));
        val.setBackground(rounded(th.chipBg, th.chipBg, 10));
        val.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout r = row(card, label, desc, val);
        r.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        SeekBar sb = new SeekBar(a);
        sb.setMax(max); sb.setProgress(progress);
        sb.setContentDescription(label + (desc == null ? "" : ". " + desc));
        if (Build.VERSION.SDK_INT >= 30) sb.setStateDescription(value);
        sb.setPadding(dpI(22), dpI(4), dpI(22), dpI(14));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) { cb.set(p, user); }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        sb.setTag(val);
        card.addView(sb, new LinearLayout.LayoutParams(-1, dpI(52)));
        return sb;
    }

    static void sliderValue(SeekBar sb, String v) {
        ((TextView) sb.getTag()).setText(v);
        if (Build.VERSION.SDK_INT >= 30) sb.setStateDescription(v);
    }

    TextView note(LinearLayout card, String text) {
        divider(card);
        TextView t = new TextView(a);
        t.setText(text); t.setTextSize(13.5f); t.setTextColor(th.pageSub);
        t.setPadding(dpI(14), dpI(10), dpI(14), dpI(12));
        card.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    /** A pill button (gold = main action, outline = secondary, red text = delete). */
    Button pill(String text, int kind, View.OnClickListener on) {
        Button b = new Button(a);
        b.setText(text); b.setAllCaps(false); b.setTextSize(15); AppleStyle.label(b);
        b.setMinHeight(dpI(48)); b.setMinimumHeight(dpI(48)); b.setMinWidth(dpI(48)); b.setMinimumWidth(dpI(48));
        b.setPadding(dpI(14), 0, dpI(14), 0);
        if (kind == 0) { AppleStyle.bg(b, AppleStyle.Kind.BUTTON_GOLD); b.setTextColor(Color.BLACK); AppleStyle.label(b); }
        else { b.setBackground(rounded(th.chipBg, kind == 2 ? th.dangerText : th.cardStroke, 14)); b.setTextColor(kind == 2 ? th.dangerText : th.pageText); }
        b.setOnClickListener(on);
        return b;
    }

    HorizontalScrollView chips(LinearLayout parent) {
        HorizontalScrollView h = new HorizontalScrollView(a);
        LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.HORIZONTAL);
        h.addView(l); parent.addView(h, new LinearLayout.LayoutParams(-1, -2));
        return h;
    }

    private android.graphics.drawable.Drawable rippleBg() {
        TypedValue tv = new TypedValue();
        a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        return tv.resourceId != 0 ? a.getDrawable(tv.resourceId) : null;
    }

    static void announce(View v, String text) { if (v != null) v.announceForAccessibility(text); }

    /** v0.1.21: live "Search settings" field at the top of the page; hides rows, cards and headings that don't match. */
    android.widget.EditText addSearch() {
        final android.widget.EditText q = new android.widget.EditText(a);
        q.setHint("Search settings"); q.setSingleLine(true); q.setTextSize(16);
        q.setTextColor(th.night ? Color.parseColor("#F3E2B3") : Color.parseColor("#2A1A04"));
        q.setHintTextColor(th.night ? Color.parseColor("#B0B0B0") : Color.parseColor("#4A3A22"));
        q.setBackground(rounded(th.night ? Color.parseColor("#CC151112") : Color.parseColor("#FFFFFDF8"), Color.parseColor("#D4AF37"), 24));
        q.setPadding(dpI(18), dpI(12), dpI(18), dpI(12));
        q.setContentDescription("Search settings");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(dpI(4), dpI(4), dpI(4), dpI(6));
        body.addView(q, 0, lp);
        q.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
            public void onTextChanged(CharSequence s, int st, int b, int c) {}
            public void afterTextChanged(android.text.Editable e) { filter(e.toString()); }
        });
        return q;
    }

    private static String textOf(View v) {
        StringBuilder sb = new StringBuilder();
        if (v instanceof TextView) sb.append(((TextView) v).getText()).append(' ');
        if (v.getContentDescription() != null) sb.append(v.getContentDescription()).append(' ');
        if (v instanceof android.view.ViewGroup) { android.view.ViewGroup g = (android.view.ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) sb.append(textOf(g.getChildAt(i))); }
        return sb.toString().toLowerCase(java.util.Locale.ROOT);
    }

    void filter(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(java.util.Locale.ROOT);
        TextView heading = null;
        for (int i = 1; i < body.getChildCount(); i++) {
            View v = body.getChildAt(i);
            if (v instanceof TextView && !(v instanceof android.widget.EditText)) { heading = (TextView) v; continue; }
            if (!(v instanceof LinearLayout)) continue;
            LinearLayout card = (LinearLayout) v;
            boolean headHit = q.isEmpty() || (heading != null && heading.getText().toString().toLowerCase(java.util.Locale.ROOT).contains(q));
            boolean any = false;
            for (int r = 0; r < card.getChildCount(); r++) {
                View row = card.getChildAt(r);
                boolean hit = headHit || textOf(row).contains(q);
                row.setVisibility(hit ? View.VISIBLE : View.GONE);
                any |= hit;
            }
            card.setVisibility(any ? View.VISIBLE : View.GONE);
            if (heading != null) heading.setVisibility(any ? View.VISIBLE : View.GONE);
            heading = null;
        }
    }
}
