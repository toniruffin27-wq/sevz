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
        if (sp.getInt("voiceSchema", 0) < 13) {   // v0.1.24 smooth voice: old robotic defaults (pitch 0.70 / rate 0.85) move to 0.90 / 0.95; her own changes stay
            android.content.SharedPreferences.Editor e = sp.edit().putInt("voiceSchema", 13);
            if (sp.contains("voicePitch")) e.putFloat("voicePitch", VoiceText.migratePitch(sp.getFloat("voicePitch", VoiceText.SOFT_PITCH)));
            if (sp.contains("voiceRate")) e.putFloat("voiceRate", VoiceText.migrateRate(sp.getFloat("voiceRate", VoiceText.SOFT_RATE)));
            e.apply();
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
        if (SOFT.equals(preset())) return clampVoice(S.p().getFloat("voiceRate", VoiceText.SOFT_RATE));
        return LADY.equals(preset()) ? 0.95f : 0.97f;
    }
    float pitch() {
        if (SOFT.equals(preset())) return Math.max(VoiceText.MIN_PITCH, clampVoice(S.p().getFloat("voicePitch", VoiceText.SOFT_PITCH)));
        return LADY.equals(preset()) ? 0.98f : 0.96f;
    }

    void apply() {
        if (!ready) return;
        try { tts.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANT).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build()); } catch (Exception ignored) {}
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
            @Override public void onDone(String id) { ttsDone(); }
            @Override public void onError(String id) { ttsDone(); }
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

    /** v0.1.24: one engine utterance finished; queued sentences that arrived meanwhile go out as ONE utterance (no choppy per-sentence gaps). */
    private void ttsDone() {
        String next;
        synchronized (pendingAndroid) { next = pendingAndroid.length() > 0 ? pendingAndroid.toString() : null; pendingAndroid.setLength(0); }
        if (next != null && speaking) { tts.speak(next, TextToSpeech.QUEUE_ADD, null, "sevzq" + System.nanoTime()); return; }   // queued count unchanged: this replaces the one that finished
        if (queued.decrementAndGet() <= 0) { queued.set(0); if (!neuralPlaying) finish(); }
    }
    private final StringBuilder pendingAndroid = new StringBuilder();

    /** Android voice: speak now, keep one sentence queued ahead (the engine prepares it while the first plays), merge the rest. */
    private void androidAdd(String clean, boolean first) {
        if (first) { synchronized (pendingAndroid) { pendingAndroid.setLength(0); } queued.set(1); tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "sevzq" + System.nanoTime()); return; }
        if (queued.get() >= 2) { synchronized (pendingAndroid) { if (pendingAndroid.length() > 0) pendingAndroid.append(' '); pendingAndroid.append(clean); } return; }
        queued.incrementAndGet();
        tts.speak(clean, TextToSpeech.QUEUE_ADD, null, "sevzq" + System.nanoTime());
    }

    static boolean elevenOn() { return !S.p().getString("eleven_" + preset(), "").trim().isEmpty() && !S.p().getString("elevenKey", "").trim().isEmpty() && !S.privateMode(); }
    /** v0.1.24: Source Voice (Kokoro-82M neural voice in Termux) unless she turned it off. Falls back to Android's voice by itself. */
    static boolean neuralWanted() { return S.p().getBoolean("neuralVoice", true) && !elevenOn(); }

    /** r3: speak a sentence now, or queue it after what is already being said (first sentence starts while the rest streams). */
    public boolean speakAdd(String text) {
        String clean = VoiceText.clean(Vault.mask(text));
        if (clean.isEmpty()) return true;
        if (elevenOn()) return false;   // ElevenLabs: whole reply at the end
        if (BuildConfig.TEST_HOOKS) S.t("timing: tts speak requested (queued sentence, " + clean.length() + " chars, engine ready=" + ready + "): " + (clean.length() > 60 ? clean.substring(0, 60) + "…" : clean));
        if (neuralWanted()) {
            boolean first = !speaking;
            speaking = true;
            current = first ? clean : current + " " + clean;
            if (first) neuralStart();
            neuralQueue(clean);
            return true;
        }
        if (!ready) return false;   // no engine yet: the caller speaks the whole reply at the end
        boolean first = !speaking;
        speaking = true;
        current = first ? clean : current + " " + clean;
        androidAdd(clean, first);
        return true;
    }

    public void speak(String text) {
        stop();
        String clean = VoiceText.clean(Vault.mask(text));
        if (clean.isEmpty()) return;
        if (BuildConfig.TEST_HOOKS) S.t("timing: tts speak requested (" + clean.length() + " chars, engine ready=" + ready + "): " + (clean.length() > 60 ? clean.substring(0, 60) + "…" : clean));
        current = clean;
        speaking = true;
        String eleven = S.p().getString("eleven_" + preset(), "").trim();
        String ek = S.p().getString("elevenKey", "").trim();
        if (!eleven.isEmpty() && !ek.isEmpty() && !S.privateMode()) { speakEleven(eleven, ek, clean); return; }
        if (neuralWanted()) { neuralStart(); for (String c : VoiceText.chunksFastStart(clean, 80, 320)) neuralQueue(c); return; }
        if (!ready) { finish(); return; }
        androidAdd(clean, true);
    }

    // ---------------- v0.1.24 Source Voice: neural, streamed, gapless ----------------
    private static final class NText { final int gen; final String text; NText(int g, String t) { gen = g; text = t; } }
    private static final class NPcm { final int gen, rate; final byte[] pcm; NPcm(int g, int r, byte[] p) { gen = g; rate = r; pcm = p; } }
    private final java.util.concurrent.LinkedBlockingQueue<NText> nText = new java.util.concurrent.LinkedBlockingQueue<>();
    private final java.util.concurrent.LinkedBlockingQueue<NPcm> nPcm = new java.util.concurrent.LinkedBlockingQueue<>();
    private volatile int nGen;
    private volatile boolean neuralPlaying, synthBusy, fellBack;
    private Thread synthThread, playThread;
    private android.media.AudioTrack track; private int trackRate;
    private long written;   // frames written to the track in this utterance

    private void neuralStart() {
        nGen++; fellBack = false;
        nText.clear(); nPcm.clear();
        if (synthThread == null) { synthThread = new Thread(this::synthLoop, "sevz-voice-synth"); synthThread.setDaemon(true); synthThread.start(); }
        if (playThread == null) { playThread = new Thread(this::playLoop, "sevz-voice-play"); playThread.setDaemon(true); playThread.start(); }
    }
    private void neuralQueue(String text) { nText.offer(new NText(nGen, text)); }

    /** Sentences -> neural audio, one ahead of playback (the next sentence is made while the current one plays). */
    private void synthLoop() {
        while (true) {
            NText t;
            try { t = nText.take(); } catch (InterruptedException e) { return; }
            if (t.gen != nGen) continue;
            synthBusy = true;
            try {
                if (fellBack || !SourceVoice.available()) { fallbackAndroid(t); continue; }
                long t0 = System.currentTimeMillis();
                byte[] wav = SourceVoice.synth(t.text, S.p().getString("neuralVoiceId", SourceVoice.voiceFor(preset())), SOFT.equals(preset()) ? Math.max(0.8f, Math.min(1.2f, rate() + 0.03f)) : 1.0f);
                VoiceText.Wav w = VoiceText.parseWav(wav);
                byte[] pcm = VoiceText.smoothPcm(wav, w, 200, 70, 6);
                if (BuildConfig.TEST_HOOKS) S.t("timing: source voice " + t.text.length() + " chars in " + (System.currentTimeMillis() - t0) + " ms (" + SourceVoice.engine() + ")");
                if (t.gen == nGen && pcm.length > 0) nPcm.offer(new NPcm(t.gen, w.rate, pcm));
            } catch (Exception e) {
                S.t("source voice failed, Android voice instead: " + e.getMessage());
                SourceVoice.forget();
                fallbackAndroid(t);
            } finally { synthBusy = false; }
        }
    }

    /** Source Voice isn't running: this sentence (and the rest of this reply) uses Android's voice. */
    private void fallbackAndroid(NText t) {
        fellBack = true;
        ui.post(() -> {
            if (t.gen != nGen || !speaking) return;
            if (!ready) { if (!neuralPlaying && nText.isEmpty()) finish(); return; }
            androidAdd(t.text, queued.get() == 0 && !neuralPlaying);
        });
    }

    /** One continuous AudioTrack stream: sentences join with a short natural breath and 6 ms fades (no clicks). */
    private void playLoop() {
        while (true) {
            NPcm p;
            try { p = nPcm.poll(120, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (InterruptedException e) { return; }
            if (p == null) {
                if (neuralPlaying && nText.isEmpty() && nPcm.isEmpty() && !synthBusy && drained()) {
                    neuralPlaying = false;
                    if (queued.get() == 0) finish();
                } else if (neuralPlaying && track != null && written > 0) {
                    final float pr = Math.min(1f, track.getPlaybackHeadPosition() / (float) written);
                    ui.post(() -> { if (ev != null) ev.onRange(pr); });
                }
                continue;
            }
            if (p.gen != nGen) continue;
            try {
                ensureTrack(p.rate);
                if (!neuralPlaying) { neuralPlaying = true; written = 0; track.flush(); track.play(); ui.post(() -> { if (ev != null) ev.onStart(); }); }
                int off = 0, step = p.rate / 5 * 2;   // ~200 ms per write so STOP is quick
                while (off < p.pcm.length && p.gen == nGen) { int n = track.write(p.pcm, off, Math.min(step, p.pcm.length - off)); if (n <= 0) break; off += n; }
                written += off / 2;
                if (p.gen == nGen) { byte[] gap = VoiceText.silence(p.rate, 1, 110); track.write(gap, 0, gap.length); written += gap.length / 2; }
            } catch (Exception e) { S.t("voice playback error: " + e); neuralPlaying = false; finish(); }
        }
    }

    private boolean drained() {
        try { return track == null || track.getPlaybackHeadPosition() >= written; } catch (Exception e) { return true; }
    }

    private void ensureTrack(int rate) {
        if (track != null && trackRate == rate) return;
        if (track != null) { try { track.release(); } catch (Exception ignored) {} }
        int min = android.media.AudioTrack.getMinBufferSize(rate, android.media.AudioFormat.CHANNEL_OUT_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT);
        track = new android.media.AudioTrack.Builder()
                .setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANT).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new android.media.AudioFormat.Builder().setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(Math.max(min * 4, rate / 2 * 2))   // ~0.5 s buffer: smooth, and STOP is still quick
                .setTransferMode(android.media.AudioTrack.MODE_STREAM).build();
        trackRate = rate;
    }

    private void neuralStop() {
        nGen++;
        nText.clear(); nPcm.clear();
        neuralPlaying = false;
        android.media.AudioTrack t = track;
        if (t != null) try { t.pause(); t.flush(); } catch (Exception ignored) {}
    }

    private void speakEleven(String voiceId, String key, String text) {
        ui.post(() -> { if (ev != null) ev.onStart(); });
        new Thread(() -> {
            try {
                HttpURLConnection c = Net.open("POST", "https://api.elevenlabs.io/v1/text-to-speech/" + java.net.URLEncoder.encode(voiceId, "UTF-8") + "?output_format=mp3_44100_128", null, 60000);
                c.setRequestProperty("xi-api-key", key);
                c.setRequestProperty("Content-Type", "application/json");
                c.setDoOutput(true);
                JSONObject vs = new JSONObject().put("stability", VoiceText.EL_STABILITY).put("similarity_boost", VoiceText.EL_SIMILARITY).put("style", VoiceText.EL_STYLE).put("use_speaker_boost", VoiceText.EL_SPEAKER_BOOST);   // v0.1.24: steady, natural read
                try (OutputStream os = c.getOutputStream()) { os.write(new JSONObject().put("text", text).put("model_id", "eleven_multilingual_v2").put("voice_settings", vs).toString().getBytes("UTF-8")); }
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
        synchronized (pendingAndroid) { pendingAndroid.setLength(0); }
        neuralStop();
        try { if (tts != null) tts.stop(); } catch (Exception ignored) {}
        releaseMp();
    }

    public void shutdown() { stop(); try { tts.shutdown(); } catch (Exception ignored) {} try { if (track != null) track.release(); } catch (Exception ignored) {} track = null; }
}
