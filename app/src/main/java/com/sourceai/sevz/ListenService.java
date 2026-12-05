package com.sourceai.sevz;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Keep listening in other apps": a microphone foreground service (persistent notification with Stop / Mute) that
 * keeps listening while she is in other apps. Only utterances that start with her wake word "Sevz" are acted on
 * (or the next thing she says right after "Sevz" on its own). Commands, the brain and spoken replies run here.
 * A small orb bubble shows the state when "Appear on top" is allowed. Started only from the visible app
 * (Android 14 rule for microphone services).
 */
public class ListenService extends Service {
    static volatile ListenService inst;
    static volatile boolean muted;
    static final String CH = "sevz_listen";
    static final int NID = 42;
    static final Pattern WAKE_ANY = Pattern.compile("^(?:\\S+[\\s,]+){0,2}(?:hey |ok )?(?:sevz|sevs|sev's|seves|sevez|sebs)\\b[\\s,.!?]*(.*)$");
    static final Pattern WAKE = Wake.WAKE;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Listener listener;
    private Speaker speaker;
    Brain brain;
    private volatile boolean busy;
    private long awaitUntil;           // "Sevz" said alone: the next utterance within 8 s is the command
    private YantraView bubble;
    private String spokenNow;

    public static boolean wanted() { return S.p().getBoolean("keepListening", false); }
    public static boolean running() { return inst != null; }

    /** Call only while a Sevz screen is visible. */
    static volatile boolean uiStart;   // in-process flag: true only when a visible Sevz screen asked for the start

    static void startFromUi(Context c) {
        uiStart = true;
        Intent i = new Intent(c, ListenService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }
    static void stop(Context c) { c.stopService(new Intent(c, ListenService.class)); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        S.init(this);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CH, "Sevz is listening", NotificationManager.IMPORTANCE_LOW));
        Notification n = notif("Say \"Sevz\" and what you need.");
        if (!uiStart) {
            // Restarted by Android in the background (e.g. after it killed the process). The mic may not start from
            // the background, so ask her to tap to resume instead.
            S.t("service restart without a visible Sevz screen -> resume notification");
            noMic = true;
            try { if (Build.VERSION.SDK_INT >= 29) startForeground(NID, n, 0); else startForeground(NID, n); } catch (Exception ignored) {}
            postResume(this, "Android stopped Sevz listening.");
            stopForeground(true); stopSelf();
            return;
        }
        uiStart = false;
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE); else startForeground(NID, n);
        } catch (Exception e) {
            S.t("service couldn't start the microphone in the foreground: " + e);
            noMic = true; postResume(this, "Sevz couldn't start listening."); stopSelf(); return;
        }
        inst = this;
        cancelResume(this);
        brain = new Brain(new Tools(this));
        LocalCommands.warmApps();
        speaker = new Speaker(this, new Speaker.Events() {
            public void onStart() { setOrb(YantraView.RESPONDING); }
            public void onRange(float p) { if (bubble != null) bubble.pulse(); }
            public void onDone() { spokenNow = null; setOrb(YantraView.LISTENING); if (listener != null && !muted) listener.resume(); }
        });
        listener = new Listener(this, ui, S.p(), new Listener.Callback() {
            public void onListenState(int st, String d) { S.t("service listen state " + st + (d == null ? "" : " " + d)); }
            public void onLevel(float db) { if (bubble != null) bubble.setLevel(db); }
            public void onHeard(String soFar) {
                String l = soFar.toLowerCase(Locale.US).trim();
                if (BuildConfig.TEST_HOOKS) S.t("service heard so far: " + Vault.mask(soFar));
                // a bare "stop"/"cancel" (optionally after the name) halts at once; the word inside a sentence doesn't
                if (l.matches("^(hey |ok )?(sevz|sevs|sev)?[,\\s]*(stop|cancel|halt|be quiet|shut up)[.!]?$") && (busy || speaker.isSpeaking())) { stopNow(); return; }
                // barge-in: she talks over Sevz -> stop speaking (but ignore Sevz hearing its own voice)
                if (spokenNow != null && speaker.isSpeaking() && MainActivity.wordCount(soFar) >= 2 && !MainActivity.isEcho(soFar, spokenNow)) {
                    speaker.stop(); spokenNow = null; S.t("service barge-in: speech stopped"); setOrb(YantraView.LISTENING);
                }
            }
            public void onUtterance(String text) { utterance(text, null, -1); }
            public void onUtterance(String text, java.util.List<String> alts, float conf) { utterance(text, alts, conf); }
        });
        showBubble();
        listener.setSilenceMs(S.pauseMs());
        muted = S.p().getBoolean("micMuted", false);   // v0.1.4: the app's Mute button and this service share one setting
        if (!muted) listener.start();
        setOrb(YantraView.LISTENING);
        S.t("service started (foreground, microphone)");
        SevzWidget.refresh(this);
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        String a = i == null ? null : i.getAction();
        if ("stop".equals(a)) { S.p().edit().putBoolean("keepListening", false).apply(); stopSelf(); return START_NOT_STICKY; }
        if ("mute".equals(a)) toggleMute();
        return START_STICKY;
    }

    void toggleMute() {
        muted = !muted; if (muted) listener.stop(); else listener.start();
        S.p().edit().putBoolean("micMuted", muted).apply();   // v0.1.4: keep the app's Mute button in step
        MainActivity a = MainActivity.inst; if (a != null) a.runOnUiThread(a::syncMuteFromPrefs);
        update(muted ? "Muted. Tap Unmute to listen again." : "Say \"Sevz\" and what you need.");
        S.t("service muted=" + muted);
        SevzWidget.refresh(this);
    }

    private boolean noMic;
    private String echoRef; private long echoUntil;
    private volatile boolean earlyOk;

    @Override public void onTaskRemoved(Intent root) {
        S.t("service: task removed (Sevz swiped away); still listening");
        super.onTaskRemoved(root);
    }

    @Override public void onDestroy() {
        boolean wasRunning = inst == this;
        inst = null;
        if (noMic) { super.onDestroy(); SevzWidget.refresh(this); return; }
        if (wasRunning && wanted()) postResume(this, "Sevz stopped listening.");
        try { listener.release(); } catch (Exception ignored) {}
        try { speaker.shutdown(); } catch (Exception ignored) {}
        hideBubble();
        S.t("service stopped");
        SevzWidget.refresh(this);
        super.onDestroy();
    }

    // ---- what she said ----
    void utterance(String text) { utterance(text, null, -1); }

    void utterance(String text, java.util.List<String> alts, float conf) {
        if (text == null) return;
        String l = text.toLowerCase(Locale.US).trim();
        if ((spokenNow != null && MainActivity.isEcho(text, spokenNow)) || (System.currentTimeMillis() < echoUntil && MainActivity.isEcho(text, echoRef))) { S.t("service: echo of own speech ignored"); if (!muted) listener.resume(); return; }
        if (spokenNow != null && speaker.isSpeaking()) { speaker.stop(); spokenNow = null; }
        S.t("service utterance final: '" + Vault.mask(text) + "' alts=" + alts + " conf=" + conf);
        if (l.matches("^(sevz[,\\s]*)?(stop|cancel|halt)\\b.*")) { stopNow(); return; }
        String cmd = null;
        Matcher m = WAKE.matcher(l);
        if (m.find()) cmd = m.group(1).trim();
        else if (System.currentTimeMillis() < awaitUntil) cmd = l;
        else { // the name may come after a filler word ("um, Sevz open clock") or be heard in an alternative
            Matcher m2 = WAKE_ANY.matcher(l);
            if (m2.find()) cmd = m2.group(1).trim();
            else if (alts != null) for (String a : alts) { Matcher m3 = WAKE.matcher(a.toLowerCase(Locale.US).trim()); if (m3.find()) { cmd = m3.group(1).trim(); break; } }
        }
        if (cmd == null) { S.t("service ignored (no wake word): " + Vault.mask(text)); if (!muted) listener.resume(); return; }
        awaitUntil = 0;
        if (cmd.isEmpty()) { awaitUntil = System.currentTimeMillis() + 8000; say("Yes, Kate?"); return; }
        if (busy) return;
        busy = true;
        setOrb(YantraView.THINKING);
        update("Working on: " + Vault.mask(cmd));
        S.t("service command: " + Vault.mask(cmd));
        final Heard hc = new Heard(cmd, stripWake(alts), conf, true);
        new Thread(() -> brain.run(hc, new Brain.Sink() {
            public void state(int s) { setOrb(s); }
            public void step(String line) { S.t("service step: " + line); }
            public void notice(String line) {}
            public void partial(String t) {}
            public void speakEarly(String sentence) { ui.post(() -> { if (speaker.speakAdd(sentence)) { earlyOk = true; spokenNow = spokenNow == null ? sentence : spokenNow + " " + sentence; echoRef = spokenNow; echoUntil = System.currentTimeMillis() + spokenNow.length() * 90L + 5000; setOrb(YantraView.RESPONDING); } }); }
            public void reply(String t, String already) { if (earlyOk && already != null) { earlyOk = false; ui.post(() -> { busy = false; S.t("service reply: " + Vault.mask(t).replace('\n', ' ')); update(Vault.mask(t)); S.p().edit().putString("lastReply", snippet(t)).apply(); SevzWidget.refresh(ListenService.this); String rest = t.substring(Math.min(t.length(), already.length())).trim(); if (!rest.isEmpty()) speaker.speakAdd(rest); }); } else reply(t); }
            public void reply(String t) { ui.post(() -> { busy = false; S.t("service reply: " + Vault.mask(t).replace('\n', ' ')); update(Vault.mask(t)); S.p().edit().putString("lastReply", snippet(t)).apply(); SevzWidget.refresh(ListenService.this); if (t != null && t.trim().endsWith("?")) awaitUntil = System.currentTimeMillis() + 12000; say(t); }); }
        }), "sevz-bg-agent").start();
    }

    static java.util.List<String> stripWake(java.util.List<String> alts) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (alts != null) for (String a : alts) { Matcher m = WAKE.matcher(a.toLowerCase(Locale.US).trim()); out.add(m.find() ? m.group(1).trim() : a); }
        return out;
    }

    /** Test builds: scripted recognizer events into the service's real Listener ("ms:event;;ms:event"). */
    void speechSim(String script) {
        if (!BuildConfig.TEST_HOOKS) return;
        listener.setSilenceMs(S.pauseMs()); listener.startSimulated();
        long t0 = android.os.SystemClock.elapsedRealtime();
        for (String part : script.split(";;")) {
            int c = part.indexOf(':'); long at = Long.parseLong(part.substring(0, c)); final String ev = part.substring(c + 1);
            ui.postDelayed(() -> { S.t("service speechsim +" + (android.os.SystemClock.elapsedRealtime() - t0) + "ms " + ev); listener.simulate(ev); }, at);
        }
    }

    static String snippet(String t) { String m = Vault.mask(t == null ? "" : t).replace('\n', ' ').trim(); return m.length() > 160 ? m.substring(0, 160) + "…" : m; }

    void say(String t) {
        // keep the mic open while speaking so she can interrupt (barge-in); Sevz's own voice is filtered as echo
        if (listener != null) listener.pause();
        if (listener != null && !muted) ui.postDelayed(() -> { if (spokenNow != null && !muted) listener.resume(); }, 700);
        spokenNow = t; echoRef = t; echoUntil = System.currentTimeMillis() + t.length() * 90L + 5000;
        S.t("service tts: speak called (" + Math.min(t.length(), 400) + " chars)");
        speaker.speak(Gates.forSpeech(t));
        if (!speaker.isReady()) ui.postDelayed(() -> { if (!speaker.isSpeaking()) { spokenNow = null; setOrb(YantraView.LISTENING); if (!muted) listener.resume(); } }, 1500);
    }

    void stopNow() {
        S.t("service STOP word");
        brain.cancel(); Gate.stopAll = true; Gate.cancelAll(); speaker.stop(); spokenNow = null; busy = false;
        if (HandsService.on()) HandsService.stopped = true;
        update("Stopped."); setOrb(YantraView.LISTENING);
        if (!muted) listener.resume();
    }

    // ---- "Tap to resume" (Android only allows the microphone to start while Sevz is on screen) ----
    static final String CH_RESUME = "sevz_resume";
    static final int NID_RESUME = 43;
    static void postResume(Context c, String why) {
        try {
            c = c.getApplicationContext(); S.init(c);
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CH_RESUME, "Resume listening", NotificationManager.IMPORTANCE_DEFAULT));
            Intent i = new Intent(c, MainActivity.class).setAction(SevzWidget.TALK).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(c, 20, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CH_RESUME) : new Notification.Builder(c);
            nm.notify(NID_RESUME, b.setSmallIcon(R.drawable.ic_launcher).setContentTitle("Tap to resume Sevz listening")
                    .setContentText(why + " Android only lets the microphone start while Sevz is on screen.").setStyle(new Notification.BigTextStyle().bigText(why + " Android only lets the microphone start while Sevz is on screen. Tap to resume."))
                    .setContentIntent(pi).setAutoCancel(true).build());
            S.t("resume notification posted: " + why);
            SevzWidget.refresh(c);
        } catch (Exception e) { S.t("resume notification failed " + e); }
    }
    static void cancelResume(Context c) { try { c.getSystemService(NotificationManager.class).cancel(NID_RESUME); } catch (Exception ignored) {} }

    // ---- notification ----
    Notification notif(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, ListenService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent mute = PendingIntent.getService(this, 2, new Intent(this, ListenService.class).setAction("mute"), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        return b.setSmallIcon(R.drawable.ic_launcher).setContentTitle(muted ? "Sevz is muted" : "Sevz is listening").setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setOngoing(true).setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
                .addAction(new Notification.Action.Builder(null, muted ? "Unmute" : "Mute", mute).build()).build();
    }
    void update(String text) { try { getSystemService(NotificationManager.class).notify(NID, notif(text.length() > 300 ? text.substring(0, 300) + "…" : text)); } catch (Exception ignored) {} }

    // ---- floating orb bubble (needs "Appear on top") ----
    void showBubble() {
        if (!Settings.canDrawOverlays(this) || bubble != null) return;
        try {
            bubble = new YantraView(this);
            int px = (int) (64 * getResources().getDisplayMetrics().density);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(px, px,
                    Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.END; lp.y = (int) (120 * getResources().getDisplayMetrics().density);
            bubble.setContentDescription("Sevz orb");
            bubble.setOnClickListener(v -> startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
            getSystemService(WindowManager.class).addView(bubble, lp);
            S.t("service orb bubble shown");
        } catch (Exception e) { bubble = null; S.t("service orb bubble failed: " + e); }
    }
    void hideBubble() { try { if (bubble != null) getSystemService(WindowManager.class).removeView(bubble); } catch (Exception ignored) {} bubble = null; }
    void setOrb(int s) { ui.post(() -> { if (bubble != null) { bubble.setState(s); bubble.setAnimating(true); } }); }
}
