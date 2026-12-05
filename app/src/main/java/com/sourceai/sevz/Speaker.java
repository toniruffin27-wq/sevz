package com.sourceai.sevz;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Speech out. Two named presets, "Southern Gentleman" (male, default) and "Southern Lady" (female), plus any other
 * installed voice. Each preset can use an ElevenLabs voice ID when she has set an ElevenLabs key. Secrets are masked
 * before anything is spoken.
 */
public class Speaker {
    public interface Events { void onStart(); void onRange(float progress); void onDone(); }

    public static final String GENT = "gentleman", LADY = "lady", SOFT = "softlow";
    /** Google en-US voice codes in preference order (Google doesn't report gender; these are its known male/female codes). */
    static final String[] GENT_CODES = {"iom", "iol", "tpd"};
    static final String[] LADY_CODES = {"tpf", "iog", "iob", "sfg", "tpc"};

    private final Context ctx;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private boolean ready;
    private Events ev;
    private MediaPlayer mp;
    private volatile boolean speaking;
    private String current = "";
    private Voice chosen;

    public Speaker(Context c, Events ev) {
        this.ctx = c.getApplicationContext();
        this.ev = ev;
        tts = new TextToSpeech(ctx, st -> { ready = st == TextToSpeech.SUCCESS; if (ready) apply(); }, pickEngine());
    }

    private String pickEngine() {
        try { ctx.getPackageManager().getPackageInfo("com.google.android.tts", 0); return "com.google.android.tts"; } catch (Exception e) { return null; }
    }

    /** One-time 0.1.2 migration: Soft Low becomes the active preset after install, with no taps. */
    public static void ensureDefault() {
        android.content.SharedPreferences sp = S.p();
        if (sp.getInt("voiceSchema", 0) < 12) {
            sp.edit().putString("voicePreset", SOFT).putInt("voiceSchema", 12).apply();
        }
    }

    public static String preset() {
        ensureDefault();
        return S.p().getString("voicePreset", SOFT);
    }
    public static String presetName(String p) {
        return SOFT.equals(p) ? "Soft Low" : LADY.equals(p) ? "Southern Lady" : GENT.equals(p) ? "Southern Gentleman" : "Custom voice";
    }

    public void setPreset(String p) { S.p().edit().putString("voicePreset", p).apply(); apply(); }
    public void setCustomVoice(String name) { S.p().edit().putString("voicePreset", "custom").putString("customVoice", name).apply(); apply(); }

    public boolean isReady() { return ready; }
    public String chosenVoiceName() { return chosen == null ? "(engine default)" : chosen.getName(); }

    private static float clampVoice(float v) { return Math.max(0.50f, Math.min(1.20f, v)); }
    float rate() {
        if (SOFT.equals(preset())) return clampVoice(S.p().getFloat("voiceRate", 0.85f));
        return LADY.equals(preset()) ? 0.92f : 0.95f;
    }
    float pitch() {
        if (SOFT.equals(preset())) return clampVoice(S.p().getFloat("voicePitch", 0.70f));
        return LADY.equals(preset()) ? 0.95f : 0.98f;
    }

    void apply() {
        if (!ready) return;
        tts.setSpeechRate(rate());
        tts.setPitch(pitch());
        String p = preset();
        Voice v = null;
        if ("custom".equals(p)) v = byName(S.p().getString("customVoice", ""));
        else v = byCodes(LADY.equals(p) ? LADY_CODES : GENT_CODES);
        if (v == null) v = natural(LADY.equals(p));
        if (v != null) try { tts.setVoice(v); } catch (Exception ignored) {}
        chosen = v;
        S.t("voice preset " + p + " -> " + chosenVoiceName() + " rate=" + rate() + " pitch=" + pitch());
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) { ui.post(() -> { if (ev != null) ev.onStart(); }); }
            @Override public void onDone(String id) { if (queued.decrementAndGet() <= 0) { queued.set(0); finish(); } }
            @Override public void onError(String id) { if (queued.decrementAndGet() <= 0) { queued.set(0); finish(); } }
            @Override public void onStop(String id, boolean interrupted) { speaking = false; }
            @Override public void onRangeStart(String id, int start, int end, int frame) {
                final float pr = current.isEmpty() ? 0 : start / (float) current.length();
                ui.post(() -> { if (ev != null) ev.onRange(pr); });
            }
        });
    }

    public List<Voice> voices() {
        List<Voice> l = new ArrayList<>();
        try { Set<Voice> all = tts.getVoices(); if (all != null) for (Voice v : all) if (v.getLocale() != null && "en".equals(v.getLocale().getLanguage())) l.add(v); } catch (Exception ignored) {}
        java.util.Collections.sort(l, (a, b) -> b.getQuality() != a.getQuality() ? b.getQuality() - a.getQuality() : a.getName().compareTo(b.getName()));
        return l;
    }

    Voice byName(String n) { for (Voice v : voices()) if (v.getName().equals(n)) return v; return null; }

    Voice byCodes(String[] codes) {
        List<Voice> all = voices();
        for (String c : codes) {
            Voice net = null, local = null;
            for (Voice v : all) {
                String n = v.getName().toLowerCase(Locale.US);
                if (!n.startsWith("en-us-x-" + c + "-")) continue;
                if (v.getFeatures() != null && v.getFeatures().contains("notInstalled")) continue;
                if (n.endsWith("-network")) net = v; else local = v;
            }
            boolean online = !S.privateMode();
            if (online && net != null) return net;
            if (local != null) return local;
        }
        return null;
    }

    Voice natural(boolean female) {
        Voice best = null; int bestS = Integer.MIN_VALUE;
        for (Voice v : voices()) {
            if (v.getFeatures() != null && v.getFeatures().contains("notInstalled")) continue;
            int s = v.getQuality();
            if ("US".equals(v.getLocale().getCountry())) s += 1000;
            if (v.isNetworkConnectionRequired()) s += S.privateMode() ? -5000 : 20;
            String n = v.getName().toLowerCase(Locale.US);
            if (female && n.contains("female")) s += 50;
            if (!female && n.contains("male") && !n.contains("female")) s += 50;
            if (s > bestS) { bestS = s; best = v; }
        }
        return best;
    }

    public boolean isSpeaking() { return speaking; }

    private final java.util.concurrent.atomic.AtomicInteger queued = new java.util.concurrent.atomic.AtomicInteger();

    /** r3: speak a sentence now, or queue it after what is already being said (first sentence starts while the rest streams). */
    public boolean speakAdd(String text) {
        String clean = Vault.mask(text).replaceAll("[*#`_>|]", "").replaceAll("\\[(.*?)\\]\\(.*?\\)", "$1").trim();
        if (clean.isEmpty()) return true;
        if (!S.p().getString("eleven_" + preset(), "").trim().isEmpty() && !S.p().getString("elevenKey", "").trim().isEmpty() && !S.privateMode()) return false;   // ElevenLabs: whole reply at the end
        if (BuildConfig.TEST_HOOKS) S.t("timing: tts speak requested (queued sentence, " + clean.length() + " chars, engine ready=" + ready + "): " + (clean.length() > 60 ? clean.substring(0, 60) + "…" : clean));
        if (!ready) return false;   // no engine yet: the caller speaks the whole reply at the end
        boolean first = !speaking;
        speaking = true;
        current = first ? clean : current + " " + clean;
        queued.incrementAndGet();
        tts.speak(clean, first ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, "sevzq" + System.nanoTime());
        return true;
    }

    public void speak(String text) {
        stop();
        String clean = Vault.mask(text).replaceAll("[*#`_>|]", "").replaceAll("\\[(.*?)\\]\\(.*?\\)", "$1").trim();
        if (clean.isEmpty()) return;
        if (BuildConfig.TEST_HOOKS) S.t("timing: tts speak requested (" + clean.length() + " chars, engine ready=" + ready + "): " + (clean.length() > 60 ? clean.substring(0, 60) + "…" : clean));
        current = clean;
        speaking = true;
        String eleven = S.p().getString("eleven_" + preset(), "").trim();
        String ek = S.p().getString("elevenKey", "").trim();
        if (!eleven.isEmpty() && !ek.isEmpty() && !S.privateMode()) { speakEleven(eleven, ek, clean); return; }
        if (!ready) { finish(); return; }
        queued.set(1);
        tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "sevz" + System.nanoTime());
    }

    private void speakEleven(String voiceId, String key, String text) {
        ui.post(() -> { if (ev != null) ev.onStart(); });
        new Thread(() -> {
            try {
                HttpURLConnection c = Net.open("POST", "https://api.elevenlabs.io/v1/text-to-speech/" + java.net.URLEncoder.encode(voiceId, "UTF-8") + "?output_format=mp3_44100_128", null, 60000);
                c.setRequestProperty("xi-api-key", key);
                c.setRequestProperty("Content-Type", "application/json");
                c.setDoOutput(true);
                try (OutputStream os = c.getOutputStream()) { os.write(new JSONObject().put("text", text).put("model_id", "eleven_multilingual_v2").toString().getBytes("UTF-8")); }
                if (c.getResponseCode() / 100 != 2) throw new Exception("ElevenLabs HTTP " + c.getResponseCode());
                File f = new File(ctx.getCacheDir(), "say.mp3");
                try (InputStream is = c.getInputStream(); FileOutputStream fo = new FileOutputStream(f)) { byte[] b = new byte[16384]; int n; while ((n = is.read(b)) > 0) fo.write(b, 0, n); }
                if (!speaking) return;
                ui.post(() -> {
                    try {
                        mp = new MediaPlayer();
                        mp.setDataSource(f.getAbsolutePath());
                        mp.setOnCompletionListener(m -> finish());
                        mp.prepare(); mp.start();
                        pulseWhilePlaying();
                    } catch (Exception e) { fallbackGoogle(text); }
                });
            } catch (Exception e) { ui.post(() -> fallbackGoogle(text)); }
        }).start();
    }

    private void pulseWhilePlaying() {
        ui.postDelayed(new Runnable() { public void run() {
            MediaPlayer m = mp;
            if (m == null || !speaking) return;
            try { if (ev != null) ev.onRange(m.getCurrentPosition() / (float) Math.max(1, m.getDuration())); } catch (Exception ignored) {}
            ui.postDelayed(this, 180);
        }}, 180);
    }

    private void fallbackGoogle(String text) { if (ready && speaking) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "sevzfb"); else finish(); }

    private void finish() { speaking = false; ui.post(() -> { releaseMp(); if (ev != null) ev.onDone(); }); }

    private void releaseMp() { if (mp != null) { try { mp.stop(); } catch (Exception ignored) {} try { mp.release(); } catch (Exception ignored) {} mp = null; } }

    /** Barge-in / STOP. */
    public void stop() {
        speaking = false;
        queued.set(0);
        try { if (tts != null) tts.stop(); } catch (Exception ignored) {}
        releaseMp();
    }

    public void shutdown() { stop(); try { tts.shutdown(); } catch (Exception ignored) {} }
}
