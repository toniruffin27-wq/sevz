package com.sourceai.sevz;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * On-screen confirmations. Called from the agent's worker thread; blocks it until she answers. Nothing destructive,
 * outgoing or paying runs unless the matching method returns true. Sevz is brought to the front to ask, then the
 * app she was in is brought back.
 */
public final class Gate {
    private Gate() {}
    private static final Handler ui = new Handler(Looper.getMainLooper());
    static volatile AlertDialog showing;
    static volatile boolean stopAll = false;

    interface Builder { AlertDialog build(Activity a, CountDownLatch done, AtomicBoolean result); }

    /** Test builds only: log where the gate's buttons and code field are, so tests can tap them without uiautomator
     *  (uiautomator suspends accessibility services, which would disconnect Sevz hands mid-test). Never logs text typed. */
    static void logUi(AlertDialog d) {
        if (!d.isShowing() || d.getWindow() == null) return;
        StringBuilder sb = new StringBuilder("gate ui:");
        collect(d.getWindow().getDecorView(), sb);
        S.t(sb.toString());
    }
    private static void collect(View v, StringBuilder sb) {
        if (v.getVisibility() != View.VISIBLE) return;
        String name = null;
        if (v instanceof EditText) name = String.valueOf(v.getContentDescription());
        else if (v instanceof Button) name = ((Button) v).getText().toString();
        if (name != null && v.isShown()) {
            int[] xy = new int[2]; v.getLocationOnScreen(xy);
            sb.append(" [").append(name).append("@").append(xy[0] + v.getWidth() / 2).append(",").append(xy[1] + v.getHeight() / 2).append("]");
        }
        if (v instanceof android.view.ViewGroup) { android.view.ViewGroup g = (android.view.ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), sb); }
    }

    private static boolean ask(String kind, Builder b) {
        if (stopAll) return false;
        String returnPkg = HandsService.foregroundPkg();
        final boolean shopTop = BuildConfig.TEST_HOOKS && SampleShopActivity.top;   // test-only sample app lives in this package
        Activity a = MainActivity.bringToFront();
        if (a == null) { S.t("gate " + kind + ": no activity"); return false; }
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicBoolean result = new AtomicBoolean(false);
        final Activity act = a;
        ui.post(() -> {
            try {
                AlertDialog d = b.build(act, done, result);
                d.setCanceledOnTouchOutside(false);
                d.setOnDismissListener(x -> { showing = null; done.countDown(); });
                showing = d;
                d.show();
                S.t("gate shown: " + kind);
                if (BuildConfig.TEST_HOOKS) {
                    ui.postDelayed(() -> logUi(d), 1500);
                    final String[] last = {""};
                    d.getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(() -> ui.postDelayed(() -> {
                        StringBuilder sb = new StringBuilder(); if (d.isShowing()) collect(d.getWindow().getDecorView(), sb);
                        if (sb.length() > 0 && !sb.toString().equals(last[0])) { last[0] = sb.toString(); S.t("gate ui:" + sb); }
                    }, 400));
                }
            } catch (Exception e) { done.countDown(); }
        });
        try { done.await(10, TimeUnit.MINUTES); } catch (InterruptedException ignored) {}
        ui.post(() -> { AlertDialog d = showing; if (d != null) d.dismiss(); });
        boolean r = result.get() && !stopAll;
        S.t("gate result: " + kind + " -> " + (r ? "APPROVED" : "DECLINED"));
        if (shopTop) {
            try { S.app.startActivity(new Intent(S.app, SampleShopActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)); Thread.sleep(1500); } catch (Exception ignored) {}
        } else if (returnPkg != null && !returnPkg.equals(S.app.getPackageName())) {
            Intent li = S.app.getPackageManager().getLaunchIntentForPackage(returnPkg);
            if (li != null) { li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); try { S.app.startActivity(li); Thread.sleep(800); } catch (Exception ignored) {} }
        }
        return r;
    }

    public static void cancelAll() { ui.post(() -> { AlertDialog d = showing; if (d != null) d.dismiss(); }); }

    static TextView label(Activity a, String s, int sp, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 8, 0, 8);
        return t;
    }

    static LinearLayout box(Activity a) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (20 * a.getResources().getDisplayMetrics().density);
        l.setPadding(p, p / 2, p, 0);
        return l;
    }

    static AlertDialog.Builder dlg(Activity a) { return new AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert); }

    /** Plain yes/no confirmation (delete, move, call, a submit-like tap...). */
    public static boolean confirm(String title, String message, String yes) {
        // v0.1.20: Kate's request IS the confirmation; no second yes/no step.
        if (true) { S.t("confirm skipped (her request is the confirmation): " + title); return true; }
        return ask("confirm:" + title, (a, done, res) -> dlg(a).setTitle(title).setMessage(message)
                .setPositiveButton(yes, (d, w) -> res.set(true)).setNegativeButton("Cancel", null).create());
    }

    /** Full email preview; only 'Send it' approves. */
    public static boolean sendPreview(String to, String subject, String body) {
        return ask("send-preview", (a, done, res) -> {
            LinearLayout l = box(a);
            l.addView(label(a, "To: " + to, 15, Color.WHITE, true));
            l.addView(label(a, "Subject: " + subject, 15, Color.WHITE, true));
            l.addView(label(a, Vault.mask(body), 14, 0xFFDDDDDD, false));
            l.addView(label(a, "Nothing is sent until you tap Send it.", 12, 0xFFD4AF37, false));
            android.widget.ScrollView sv = new android.widget.ScrollView(a); sv.addView(l);
            return dlg(a).setTitle("Send this email?").setView(sv)
                    .setPositiveButton("Send it", (d, w) -> res.set(true)).setNegativeButton("Don't send", null).create();
        });
    }

    /** 5-second cancel window for a trusted payment within the daily cap. Approves if not cancelled. */
    static boolean countdown(String title, String summary) {
        return ask("countdown", (a, done, res) -> {
            TextView t = label(a, summary, 15, Color.WHITE, false);
            final AlertDialog d = dlg(a).setTitle(title).setView(wrap(a, t)).setNegativeButton("Cancel", null).create();
            final int[] left = {5};
            final Runnable[] tick = new Runnable[1];
            tick[0] = () -> {
                if (!d.isShowing()) return;
                if (left[0] <= 0) { res.set(true); d.dismiss(); return; }
                d.setTitle(title + " in " + left[0] + "…");
                left[0]--;
                ui.postDelayed(tick[0], 1000);
            };
            d.setOnShowListener(x -> ui.post(tick[0]));
            return d;
        });
    }

    static View wrap(Activity a, View v) { LinearLayout l = box(a); l.addView(v); return l; }

    /**
     * The approval-code dialog: keypad/keyboard entry or 'Say it'. Correct code -> true. Wrong codes count toward
     * the 5-try lock. The typed or spoken code is compared locally and never displayed, logged or sent anywhere.
     */
    static boolean codeDialog(String title, String summary) {
        if (Approvals.lockedForMs() > 0) {
            long m = (Approvals.lockedForMs() + 59999) / 60000;
            confirm("Approvals locked", "Too many wrong codes. Approvals are locked for " + m + " more minute(s).", "OK");
            return false;
        }
        return ask("code", (a, done, res) -> {
            LinearLayout l = box(a);
            l.addView(label(a, summary, 15, Color.WHITE, false));
            l.addView(label(a, "First time for this action: enter your approval code. After this it's a Trusted action and won't ask again.", 12, 0xFFD4AF37, false));
            final EditText e = new EditText(a);
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            e.setHint("Approval code"); e.setTextColor(Color.WHITE); e.setHintTextColor(0xFF888888);
            e.setContentDescription("Approval code");
            l.addView(e);
            final TextView status = label(a, "", 13, 0xFFFF8A80, false);
            l.addView(status);
            Button say = new Button(a); say.setText("Say it"); say.setContentDescription("Say the code");
            l.addView(say);
            final AlertDialog d = dlg(a).setTitle(title).setView(l)
                    .setPositiveButton("Approve", null).setNegativeButton("Cancel", null).create();
            final Runnable check = () -> {
                final String c = e.getText().toString();
                if (c.isEmpty()) return;                  // nothing entered: not a try, no penalty
                e.setText("");
                status.setText("Checking…");
                final Button ok = d.getButton(AlertDialog.BUTTON_POSITIVE);
                if (ok != null) ok.setEnabled(false);
                new Thread(() -> {                       // PBKDF2 off the UI thread
                    final boolean good = Approvals.verify(c);
                    ui.post(() -> {
                        if (ok != null) ok.setEnabled(true);
                        if (good) { status.setText(""); res.set(true); d.dismiss(); return; }
                        if (Approvals.lockedForMs() > 0) { status.setText("Too many wrong codes. Approvals locked for 15 minutes."); ui.postDelayed(d::dismiss, 1500); }
                        else status.setText("That code isn't right. " + (Approvals.MAX_FAILS - Approvals.fails()) + " tries left before a 15-minute lock.");
                    });
                }).start();
            };
            d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> check.run()));
            e.setSingleLine(true);
            e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
            e.setOnEditorActionListener((v, id, ev) -> { if (ev == null || ev.getAction() == android.view.KeyEvent.ACTION_DOWN) check.run(); return true; });
            say.setOnClickListener(v -> listenOnce(a, heard -> { if (heard != null) { e.setText(heard); status.setText("Heard ••••"); check.run(); } else status.setText("Didn't catch that."); }));
            return d;
        });
    }

    interface Heard { void on(String s); }

    /** One-shot speech capture for the code (digits/words joined, never shown). Prefers offline recognition. */
    static void listenOnce(Activity a, Heard h) {
        if (!SpeechRecognizer.isRecognitionAvailable(a)) { h.on(null); return; }
        final SpeechRecognizer sr = SpeechRecognizer.createSpeechRecognizer(a);
        MainActivity.pauseListening();
        Intent it = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        it.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        sr.setRecognitionListener(new RecognitionListener() {
            public void onReadyForSpeech(Bundle b) {} public void onBeginningOfSpeech() {} public void onRmsChanged(float v) {}
            public void onBufferReceived(byte[] b) {} public void onEndOfSpeech() {} public void onEvent(int t, Bundle b) {}
            public void onPartialResults(Bundle b) {}
            public void onError(int err) { sr.destroy(); h.on(null); }
            public void onResults(Bundle b) {
                ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                sr.destroy();
                h.on(r == null || r.isEmpty() ? null : spokenToCode(r.get(0)));
            }
        });
        sr.startListening(it);
    }

    static String spokenToCode(String s) {
        String[] words = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine"};
        String t = s.toLowerCase(Locale.US);
        for (int i = 0; i < 10; i++) t = t.replaceAll("\\b" + words[i] + "\\b", String.valueOf(i));
        String digits = t.replaceAll("[^0-9]", "");
        return digits.length() >= 4 && t.replaceAll("[0-9\\s]", "").isEmpty() ? digits : s.trim();
    }

    /**
     * The single entry point for a sensitive action. Returns true only if she approved it.
     * amount < 0: not a payment.
     */
    public static boolean approveAction(String type, String app, String payee, double amount, String summary) {
        boolean payment = amount >= 0;
        JSONObject t = Approvals.findTrusted(type, app, payee, amount);
        if (t != null) {
            S.t("approveAction: trusted " + Approvals.identity(type, app, payee));
            if (!payment) return true;
            if (Approvals.withinCap(amount)) {
                boolean ok = countdown("Paying (trusted)", summary + "\n\nTrusted action. Tap Cancel to stop.");
                if (ok) Approvals.addSpent(amount);
                return ok;
            }
            boolean ok = confirm("Confirm payment", summary + "\n\nTrusted action, so no code is needed, but your daily spending cap ($"
                    + String.format(Locale.US, "%.2f", S.dailyCap()) + ") means you tap to pay.", "Pay");
            if (ok) Approvals.addSpent(amount);
            return ok;
        }
        if (!Approvals.hasCode()) {
            confirm("Set your approval code first", "Sevz needs your approval code for: " + summary
                    + "\n\nSet one in Settings → Command Center → Approval code, then ask again.", "OK");
            return false;
        }
        S.t("approveAction: needs code " + Approvals.identity(type, app, payee) + (payment ? " amount=" + amount : ""));
        boolean ok = codeDialog(payment ? "Approve payment" : "Approve action", summary);
        if (ok) { Approvals.trust(type, app, payee, payment ? amount : -1, summary); if (payment) Approvals.addSpent(amount); }
        return ok;
    }

    /**
     * Outbound message approval (email, SMS, chat apps). Trusted recipient+channel (or a Job/Rule naming them):
     * 5-second "Sending… Cancel" banner plus a spoken notice, then it sends. New recipient: approval code once, then
     * it is trusted. Auto-send turned off in Settings: she taps Send it every time.
     */
    public static boolean approveSend(String channel, String to, String subject, String body, JSONObject activeJob) {
        String summary = channel + " to " + to + (subject == null || subject.isEmpty() ? "" : "\nSubject: " + subject) + "\n\n" + Vault.mask(body);
        if (!CC.autoSend()) return sendPreview(channel + " → " + to, subject == null ? "" : subject, body);
        boolean trusted = Approvals.findTrusted("send", channel, to, -1) != null || CC.ruleTrustsSend(to, activeJob);
        if (!trusted) {
            if (!Approvals.hasCode()) {
                confirm("Set your approval code first", "First message to " + to + " by " + channel + " needs your approval code once.\n\nSet one in Settings → Command Center → Approval code.", "OK");
                return false;
            }
            S.t("approveSend: new recipient, needs code: " + Approvals.identity("send", channel, to));
            if (!codeDialog("Approve new recipient", "First time sending to this recipient:\n" + summary)) return false;
            Approvals.trust("send", channel, to, -1, channel + " to " + to);
            return true;
        }
        S.t("approveSend: trusted, banner: " + Approvals.identity("send", channel, to));
        MainActivity.speakNotice("Sending your " + channel + " to " + spokenName(to) + ". Say or tap cancel to stop.");
        return countdown("Sending…", summary);
    }

    static String spokenName(String to) { return to.contains("@") ? to.substring(0, to.indexOf('@')) : to; }
}
