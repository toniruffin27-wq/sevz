package com.sourceai.sevz;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * "Sevz hands": the optional, opt-in accessibility service (off until she turns it on in Android settings). It only
 * acts when the agent loop asks; it never acts on its own. The big STOP button sets 'stopped', which refuses every
 * action until hands are re-armed. Password fields are always shown to the model as ••• and filled from the vault.
 */
public class HandsService extends AccessibilityService {
    static volatile HandsService inst;
    static volatile boolean stopped = false;
    static volatile String lastPkg = null;
    private final List<AccessibilityNodeInfo> nodes = new ArrayList<>();

    /** Words on a button that submit something outward: tapping them needs her confirmation. */
    static final Pattern PAY = Pattern.compile("(?i)\\b(pay|place( your)? order|buy|purchase|checkout|check out|confirm (payment|order|purchase)|complete (order|purchase|payment)|transfer|subscribe|donate|book now|order now)\\b");
    static final Pattern SEND = Pattern.compile("(?i)^\\s*(send|post|share|reply|tweet|publish|submit|send message|send email)\\s*$");
    static final Pattern SUBMITISH = Pattern.compile("(?i)\\b(submit|confirm|delete|remove|accept|agree|authorize|approve|sign)\\b");
    static final Pattern SAFE = Pattern.compile("(?i)^\\s*(sign in|log ?in|next|continue|ok|done|cancel|back|search|close)\\s*$");

    static volatile long payAllowanceUntil = 0, sendAllowanceUntil = 0;
    /** The app Sevz is working in (set by open_app or the last screen read). Sevz never acts on its own windows. */
    static volatile String targetPkg = null;

    /** True for Sevz's own HUD/settings/dialog windows. (Test builds: the Demo Shop sample shares the package.) */
    static boolean isSevz(AccessibilityNodeInfo root) {
        if (root == null || root.getPackageName() == null) return true;
        if (!S.app.getPackageName().contentEquals(root.getPackageName())) return false;
        return !(BuildConfig.TEST_HOOKS && SampleShopActivity.top && !MainActivity.resumed && Gate.showing == null);
    }

    static boolean sameApp(AccessibilityNodeInfo r, String pkg) { return r != null && r.getPackageName() != null && pkg != null && pkg.contentEquals(r.getPackageName()); }

    void bringTarget() {
        String t = targetPkg;
        if (t == null) return;
        try {
            Intent i;
            if (BuildConfig.TEST_HOOKS && t.equals(getPackageName())) i = new Intent(this, SampleShopActivity.class);
            else i = getPackageManager().getLaunchIntentForPackage(t);
            if (i == null) return;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(i);
            S.t("hands: brought target " + t + " to front");
        } catch (Exception ignored) {}
    }

    /**
     * The root of the app window Sevz should act on. If Sevz's own screen is in front, the target app is brought
     * back first; if that fails, returns null and nothing is touched.
     */
    AccessibilityNodeInfo targetRoot() {
        for (int attempt = 0; attempt < 5; attempt++) {
            AccessibilityNodeInfo r = getRootInActiveWindow();
            if (r == null) r = topAppWindowRoot();                 // focus can be briefly null while windows change
            if (r != null && !isSevz(r)) return r;
            if (targetPkg == null) return null;
            bringTarget();
            try { Thread.sleep(1500); } catch (InterruptedException e) { return null; }
        }
        return null;
    }

    /** Root of the top-most application window (windows are listed top first). */
    AccessibilityNodeInfo topAppWindowRoot() {
        try {
            for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) {
                if (w.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                return w.getRoot();
            }
        } catch (Exception ignored) {}
        return null;
    }

    static final String SEVZ_FRONT = "Sevz's own screen is in front and Sevz never acts on itself. Use open_app to open the app you want to work in, then read_screen.";

    public static boolean on() { return inst != null; }
    public static String foregroundPkg() {
        HandsService s = inst;
        if (s != null) try { AccessibilityNodeInfo r = s.getRootInActiveWindow(); if (r != null && r.getPackageName() != null) return r.getPackageName().toString(); } catch (Exception ignored) {}
        return lastPkg;
    }

    @Override protected void onServiceConnected() { inst = this; stopped = false; S.init(this); S.t("hands: connected"); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e != null && e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && e.getPackageName() != null) lastPkg = e.getPackageName().toString();
    }
    @Override public void onInterrupt() {}
    @Override public void onDestroy() { inst = null; super.onDestroy(); }

    static String need() {
        if (inst == null) return "Sevz hands is off. Ask her to turn it on: Settings → Accessibility → Sevz hands (it's optional).";
        if (stopped) return "Sevz hands was stopped with the STOP button. She can re-arm it in Sevz.";
        return null;
    }

    /** Accessibility tree as numbered text lines. Node numbers are valid until the next read_screen. */
    public synchronized String readScreen() {
        String n = need(); if (n != null) return n;
        nodes.clear();
        AccessibilityNodeInfo root = targetRoot();
        if (root == null) return getRootInActiveWindow() != null ? SEVZ_FRONT : "The screen can't be read right now (no window, or the app blocks accessibility).";
        targetPkg = String.valueOf(root.getPackageName());
        StringBuilder sb = new StringBuilder("App: " + root.getPackageName() + "\n");
        walk(root, 0, sb);
        if (nodes.size() <= 1) sb.append("(This screen exposes no readable content. Some apps, e.g. banking apps, hide it from accessibility services.)\n");
        String s = sb.toString();
        return s.length() > 7000 ? s.substring(0, 7000) + "\n…(truncated)" : s;
    }

    private void walk(AccessibilityNodeInfo node, int depth, StringBuilder sb) {
        if (node == null || depth > 40 || nodes.size() > 400) return;
        if (!node.isVisibleToUser()) return;
        CharSequence txt = node.getText(), desc = node.getContentDescription();
        String cls = node.getClassName() == null ? "View" : node.getClassName().toString().replaceAll(".*\\.", "");
        boolean interesting = txt != null || desc != null || node.isClickable() || node.isEditable() || node.isScrollable() || node.isCheckable();
        if (interesting) {
            int id = nodes.size();
            nodes.add(node);
            StringBuilder line = new StringBuilder();
            for (int i = 0; i < Math.min(depth, 8); i++) line.append(' ');
            line.append('[').append(id).append("] ").append(cls);
            if (node.isPassword()) line.append(" PASSWORD FIELD (value hidden)");
            else if (txt != null) line.append(" \"").append(clip(Vault.scrub(txt.toString()))).append('"');
            if (desc != null) line.append(" desc=\"").append(clip(desc.toString())).append('"');
            if (node.getViewIdResourceName() != null) line.append(" id=").append(node.getViewIdResourceName().replaceAll(".*/", ""));
            if (node.isEditable()) line.append(" editable");
            if (node.isClickable()) line.append(" clickable");
            if (node.isScrollable()) line.append(" scrollable");
            if (node.isCheckable()) line.append(node.isChecked() ? " checked" : " unchecked");
            if (node.isFocused()) line.append(" focused");
            sb.append(line).append('\n');
        }
        for (int i = 0; i < node.getChildCount(); i++) walk(node.getChild(i), depth + 1, sb);
    }

    static String clip(String s) { s = s.replace('\n', ' '); return s.length() > 160 ? s.substring(0, 160) + "…" : s; }

    synchronized AccessibilityNodeInfo node(int id) { return id >= 0 && id < nodes.size() ? nodes.get(id) : null; }

    /** Best visible match for text: exact label first (clickable preferred), then contains. Only inside the target app. */
    synchronized AccessibilityNodeInfo findByText(String text) {
        AccessibilityNodeInfo root = targetRoot();
        if (root == null || text == null) return null;
        List<AccessibilityNodeInfo> l = root.findAccessibilityNodeInfosByText(text);
        if (l == null || l.isEmpty()) return null;
        String w = text.trim().toLowerCase(Locale.US);
        AccessibilityNodeInfo exactClick = null, exact = null, any = null;
        for (AccessibilityNodeInfo n : l) {
            if (!n.isVisibleToUser()) continue;
            boolean eq = labelOf(n).trim().toLowerCase(Locale.US).equals(w);
            if (eq && n.isClickable() && exactClick == null) exactClick = n;
            if (eq && exact == null) exact = n;
            if (any == null) any = n;
        }
        return exactClick != null ? exactClick : exact != null ? exact : any;
    }

    static String labelOf(AccessibilityNodeInfo n) {
        CharSequence t = n.getText(), d = n.getContentDescription();
        return t != null ? t.toString() : d != null ? d.toString() : "";
    }

    /** What kind of gate a tap needs: "pay", "send", "submit" or null. */
    static String gateFor(String label) {
        if (label == null || label.trim().isEmpty() || SAFE.matcher(label).matches()) return null;
        if (PAY.matcher(label).find()) return "pay";
        if (SEND.matcher(label).find()) return "send";
        if (SUBMITISH.matcher(label).find()) return "submit";
        return null;
    }

    public String tap(Integer id, String text) {
        String n = need(); if (n != null) return n;
        AccessibilityNodeInfo front = targetRoot();
        if (front == null) return SEVZ_FRONT;
        AccessibilityNodeInfo node = id != null ? node(id) : findByText(text);
        if (node == null) return "No such element on screen. Call read_screen again.";
        node.refresh();
        if (!sameApp(front, String.valueOf(node.getPackageName())) || (S.app.getPackageName().contentEquals(node.getPackageName()) && isSevz(front)))
            return "The screen changed (that element isn't in the app in front). Call read_screen again.";
        String label = labelOf(node);
        String g = gateFor(label);
        if ("pay".equals(g)) {
            if (System.currentTimeMillis() > payAllowanceUntil) return "BLOCKED: '" + label + "' would pay or place an order. Call checkout_checkpoint with merchant, items, total and payment method first; she must approve it.";
            payAllowanceUntil = 0;
        } else if ("send".equals(g)) {
            if (System.currentTimeMillis() > sendAllowanceUntil) return "BLOCKED: '" + label + "' sends or posts something. Use the send_message / send_email / send_sms tool, which handles her approval (approval code the first time per recipient, then a 5-second cancel banner).";
            sendAllowanceUntil = 0;
        } else if ("submit".equals(g)) {
            if (!Gate.confirm("Allow this tap?", "Sevz wants to tap '" + label + "' in " + foregroundPkg() + ".", "Tap " + label))
                return "She declined the tap on '" + label + "'.";
        }
        if (stopped) return need();
        front = targetRoot();                                   // re-check right before tapping (a gate dialog may have been shown)
        if (front == null || !sameApp(front, String.valueOf(node.getPackageName()))) return SEVZ_FRONT;
        node.refresh();
        AccessibilityNodeInfo c = node;
        while (c != null && !c.isClickable()) c = c.getParent();
        boolean ok = c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        if (!ok) ok = gestureTap(node);
        S.t("hands: tap '" + label + "' -> " + ok);
        return ok ? "Tapped '" + label + "'." : "Couldn't tap '" + label + "'.";
    }

    boolean gestureTap(AccessibilityNodeInfo node) {
        Rect r = new Rect(); node.getBoundsInScreen(r);
        Path p = new Path(); p.moveTo(r.exactCenterX(), r.exactCenterY());
        return gesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build());
    }

    boolean gesture(GestureDescription g) {
        final CountDownLatch l = new CountDownLatch(1);
        final boolean[] ok = {false};
        boolean sent = dispatchGesture(g, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription d) { ok[0] = true; l.countDown(); }
            @Override public void onCancelled(GestureDescription d) { l.countDown(); }
        }, null);
        if (!sent) return false;
        try { l.await(3, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
        return ok[0];
    }

    /** Types into a field. Vault/OTP placeholders are substituted here, locally, after the approval gate. */
    public String type(Integer id, String text, String realText) { return type(id, null, text, realText); }

    /** Finds an editable field by its hint, label text or description (e.g. "Email", "Password"). */
    synchronized AccessibilityNodeInfo findField(AccessibilityNodeInfo n, String want) {
        if (n == null) return null;
        if (n.isEditable() && n.isVisibleToUser()) {
            String w = want.toLowerCase(Locale.US);
            CharSequence h = n.getHintText(), d = n.getContentDescription(), id = n.getViewIdResourceName(), t = n.isPassword() ? null : n.getText();
            if ((h != null && h.toString().toLowerCase(Locale.US).contains(w)) || (d != null && d.toString().toLowerCase(Locale.US).contains(w))
                    || (id != null && id.toString().toLowerCase(Locale.US).contains(w)) || (t != null && t.toString().toLowerCase(Locale.US).contains(w))
                    || (n.isPassword() && w.contains("password"))) return n;
        }
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo r = findField(n.getChild(i), want); if (r != null) return r; }
        return null;
    }

    public String type(Integer id, String field, String text, String realText) {
        String n = need(); if (n != null) return n;
        AccessibilityNodeInfo front = targetRoot();
        if (front == null) return SEVZ_FRONT;
        AccessibilityNodeInfo node = id != null ? node(id) : null;
        if (node != null) { node.refresh(); if (!sameApp(front, String.valueOf(node.getPackageName()))) return "The screen changed. Call read_screen again."; }
        if (node == null && field != null && !field.isEmpty()) node = findField(front, field);
        if (node == null) node = front.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (node == null || !node.isEditable()) return "That element isn't a text field. Call read_screen and pass a field number.";
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, realText);
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        boolean ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
        S.t("hands: type into " + (node.isPassword() ? "password field" : "field") + " '" + Vault.mask(text) + "' -> " + ok);
        return ok ? "Typed " + Vault.mask(text) + " into the field." : "Couldn't type into that field.";
    }

    public String scroll(String dir) {
        String n = need(); if (n != null) return n;
        AccessibilityNodeInfo root = targetRoot();
        if (root == null) return SEVZ_FRONT;
        AccessibilityNodeInfo s = findScrollable(root);
        boolean fwd = !"up".equalsIgnoreCase(dir) && !"back".equalsIgnoreCase(dir);
        if (s != null && s.performAction(fwd ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) return "Scrolled " + (fwd ? "down" : "up") + ".";
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        Path p = new Path();
        float x = dm.widthPixels / 2f, y1 = dm.heightPixels * (fwd ? 0.75f : 0.3f), y2 = dm.heightPixels * (fwd ? 0.3f : 0.75f);
        p.moveTo(x, y1); p.lineTo(x, y2);
        boolean ok = gesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, 350)).build());
        return ok ? "Swiped " + (fwd ? "down" : "up") + "." : "Couldn't scroll.";
    }

    AccessibilityNodeInfo findScrollable(AccessibilityNodeInfo n) {
        if (n == null) return null;
        if (n.isScrollable() && n.isVisibleToUser()) return n;
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo r = findScrollable(n.getChild(i)); if (r != null) return r; }
        return null;
    }

    public String global(String what) {
        String n = need(); if (n != null) return n;
        if (!"home".equals(what) && targetRoot() == null) return SEVZ_FRONT;   // Back must never land on Sevz's own screen
        int a = "home".equals(what) ? GLOBAL_ACTION_HOME : "recents".equals(what) ? GLOBAL_ACTION_RECENTS : "notifications".equals(what) ? GLOBAL_ACTION_NOTIFICATIONS : "quick_settings".equals(what) ? GLOBAL_ACTION_QUICK_SETTINGS : GLOBAL_ACTION_BACK;   // v0.1.22: + notifications / quick settings
        return performGlobalAction(a) ? "Pressed " + what + "." : "Couldn't press " + what + ".";
    }

    static String lower(String s) { return s == null ? "" : s.toLowerCase(Locale.US); }
}
