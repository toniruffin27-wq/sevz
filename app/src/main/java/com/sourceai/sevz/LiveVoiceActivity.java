package com.sourceai.sevz;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;
import android.os.Bundle;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 0.1.30 Part 5 live voice transcript screen: AudioRecord 16 kHz mono PCM (VOICE_COMMUNICATION source +
 * hardware AcousticEchoCanceler / NoiseSuppressor when available), VoiceTurnController VAD
 * (700 ms pause keeps the turn open, 1200 ms silence ends it), 200 ms barge-in that stops speech at once,
 * and live word-by-word streaming transcript from the bundled sherpa-onnx streaming Zipformer (~70 MB)
 * model (arm64-v8a, zero network, Google speech recognition is never used).
 * Voice-first, zero-tap default: mic starts automatically once the model is loaded and permission is granted.
 */
public class LiveVoiceActivity extends Activity {
    @Override public void finish() { super.finish(); Fx.closed(this); }
    static final int RATE = 16000, FRAME_MS = 20, FRAME = RATE * FRAME_MS / 1000;
    private AudioRecord rec; private AcousticEchoCanceler aec; private NoiseSuppressor ns;
    private volatile boolean running; private Thread worker;
    private VoiceTurnController vtc; private OfflineAsr asr; private TextToSpeech tts;
    private TextView transcript, vad, log, engine; private Level level; private Button micBtn;
    private long speakStart;

    /** Gold level meter (vector-drawn, crisp at any density). */
    static final class Level extends View {
        float v; final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        Level(Activity a) { super(a); bg.setColor(0x33E8B949); }
        void set(float x) { v = Math.max(0, Math.min(1, x)); postInvalidateOnAnimation(); }
        @Override protected void onDraw(Canvas c) {
            float r = getHeight() / 2f; c.drawRoundRect(0, 0, getWidth(), getHeight(), r, r, bg);
            p.setShader(new LinearGradient(0, 0, getWidth(), 0, AppleTokens.GOLD_STOPS, AppleTokens.GOLD_POS, Shader.TileMode.CLAMP));
            c.drawRoundRect(0, 0, Math.max(getHeight(), getWidth() * v), getHeight(), r, r, p);
        }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); S.init(this);
        LuxuryUi.enableHighRefresh(this);
        asr = new OfflineAsr(this);
        tts = new TextToSpeech(this, s -> {});
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            public void onStart(String id) { speakStart = SystemClock.elapsedRealtime(); if (vtc != null) vtc.setBotSpeaking(true); }
            public void onDone(String id) { if (vtc != null) vtc.setBotSpeaking(false); }
            @Override public void onError(String id) { if (vtc != null) vtc.setBotSpeaking(false); }
        });
        vtc = new VoiceTurnController(asr, new VoiceTurnController.Sink() {
            public void livePartial(String t) { runOnUiThread(() -> transcript.setText(t)); }
            public void turnCommitted(String t) { runOnUiThread(() -> { transcript.setText(t); add("Turn: " + t); onTurn(t); }); }
            public void stopSpeakingNow() { tts.stop(); long ms = SystemClock.elapsedRealtime() - speakStart; runOnUiThread(() -> add("Barge-in: speech stopped (you spoke over it for " + vtc.bargeInMs + " ms; " + ms + " ms after it began).")); }
            public void cancelReplyStream() { runOnUiThread(() -> add("Reply stream cancelled.")); }
            public void status(String s) { runOnUiThread(() -> vad.setText(s)); }
        });
        build();
        new Thread(() -> {
            boolean ok = OfflineAsr.load(getApplicationContext());
            runOnUiThread(() -> {
                if (engine != null) engine.setText(asr.status());
                if (ok && transcript != null && !running) transcript.setText("Listening… speak naturally.");
                // Zero-tap voice-first default: auto-start mic when permission is already granted
                if (ok && !running && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    startMic();
                } else if (ok && running) {
                    stopMic();
                    startMic();
                }
            });
        }, "sevz-asr-load").start();
    }

    /** Voice-first commands + shared memory + Drive manual lookup + voice self-upgrade. */
    private void onTurn(String t) {
        new Thread(() -> {
            UniversalMemoryStore.get(getApplicationContext()).append(AdbBootstrap.PKG, "kate", t);
            EcosystemBus.get(getApplicationContext()).memoryFact(t);
        }, "sevz-mem").start();
        String cmd = AsrPhrases.command(t);
        if ("STATUS".equals(cmd) || "RECHECK".equals(cmd)) {
            String s = DeviceAccessActivity.spokenStatus(this);
            add("Status: " + s);
            tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "status");
        } else if ("CONFIRM_DELETE".equals(cmd)) {
            String s = "Open Command Center and tap Delete on the bot first; I only accept yes, delete it while a deletion is waiting for your answer.";
            add(s);
            tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "nodelete");
        } else if ("FIND_MANUAL".equals(cmd)) {
            String q = AsrPhrases.manualQuery(t);
            add("Searching Google Drive manuals for: " + (q.isEmpty() ? "all manuals" : q));
            new Thread(() -> {
                try {
                    String res = GoogleApis.driveFindManual(getApplicationContext(), q);
                    runOnUiThread(() -> { add(res); tts.speak(res, TextToSpeech.QUEUE_FLUSH, null, "manual"); });
                } catch (Exception e) {
                    String msg = "Drive manual lookup needs Google Drive linked first: " + e.getMessage();
                    runOnUiThread(() -> { add(msg); tts.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "manual_err"); });
                }
            }, "sevz-drive-manual").start();
        } else if ("CHECK_UPDATE".equals(cmd)) {
            add("Checking GitHub Releases for a verified Sevz update…");
            SelfUpdateRunner.checkAndInstall(this);
        }
    }

    @Override protected void onResume() { super.onResume(); LockOverlay.guard(this, null); }
    @Override protected void onPause() { super.onPause(); stopMic(); }
    @Override protected void onDestroy() { stopMic(); if (asr != null) asr.close(); if (tts != null) tts.shutdown(); super.onDestroy(); }

    private void add(String s) { String cur = log.getText().toString(); log.setText(s + (cur.isEmpty() ? "" : "\n" + cur)); }

    private void build() {
        LinearLayout body = LuxuryUi.page(this, "Live voice", "Streaming Zipformer · word-by-word · on-device only", R.drawable.ic_wave);
        LinearLayout st = LuxuryUi.card(this, body, "Speech engine");
        engine = LuxuryUi.small(this, st, asr.status());
        LuxuryUi.small(this, st, "Google speech recognition is never used. Echo cancelling: " + (AcousticEchoCanceler.isAvailable() ? "hardware AEC available" : "software fallback") + " · Noise suppressor: " + (NoiseSuppressor.isAvailable() ? "hardware NS available" : "standard") + ".");

        LinearLayout live = LuxuryUi.card(this, body, "Live transcript");
        transcript = LuxuryUi.text(this, live, vtc.setupCheck() == null ? "Listening… speak naturally." : "Loading the streaming Zipformer model…", 24, 0xFFFFF2B2);
        transcript.setTypeface(AppleStyle.serifDisplay()); transcript.setTag(R.id.sevz_apple, Boolean.TRUE);
        level = new Level(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, LuxuryUi.px(this, 10)); lp.topMargin = LuxuryUi.px(this, 12); live.addView(level, lp);
        LinearLayout r = LuxuryUi.row(this, live);
        vad = LuxuryUi.body(this, null, "Mic off");
        r.addView(vad, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout br = LuxuryUi.row(this, live);
        micBtn = LuxuryUi.inRow(this, br, "Start mic", true, v -> { if (running) stopMic(); else startMic(); });
        LuxuryUi.inRow(this, br, "Test barge-in", false, v -> {
            if (!running) startMic();
            tts.speak("This is a long test sentence so you can talk over me. As soon as you speak for a fifth of a second I stop talking and cancel the reply, exactly like a real conversation.", TextToSpeech.QUEUE_FLUSH, null, "bargein");
            add("Speaking now - talk over it to test barge-in.");
        });
        LuxuryUi.small(this, live, "Zero-tap voice commands: say \"status\", \"find manual <topic>\", \"check for update\", or \"yes, delete it\" during a bot deletion.");
        LinearLayout tl = LuxuryUi.card(this, body, "Turn log");
        LuxuryUi.small(this, tl, "Pauses up to " + vtc.pauseToleranceMs + " ms keep your turn open; " + vtc.endOfTurnMs + " ms of silence ends it; " + vtc.bargeInMs + " ms of speech over Sevz stops her.");
        log = LuxuryUi.body(this, tl, "");
    }

    private void startMic() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 7); return; }
        try {
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, FRAME * 8));
            if (AcousticEchoCanceler.isAvailable()) { aec = AcousticEchoCanceler.create(rec.getAudioSessionId()); if (aec != null) aec.setEnabled(true); }
            if (NoiseSuppressor.isAvailable()) { ns = NoiseSuppressor.create(rec.getAudioSessionId()); if (ns != null) ns.setEnabled(true); }
            rec.startRecording();
        } catch (Exception e) { add("Mic couldn't start: " + e.getMessage()); return; }
        running = true; micBtn.setText("Stop mic"); vad.setText("Listening");
        add("Mic on: 16 kHz mono" + (aec != null ? " + hardware echo cancelling" : "") + (ns != null ? " + noise suppression" : "") + ".");
        final boolean full = vtc.setupCheck() == null;
        worker = new Thread(() -> {
            short[] buf = new short[FRAME];
            while (running) {
                int n = rec.read(buf, 0, FRAME); if (n <= 0) continue;
                final float lv = (float) Math.min(1, VoiceTurnController.rms(buf) / 4000.0);
                runOnUiThread(() -> level.set(lv));
                if (full) vtc.onFrame(buf, FRAME_MS);
                else { final String s = vtc.vadOnly(buf, FRAME_MS); if (!"silence".equals(s)) runOnUiThread(() -> vad.setText("speech".equals(s) ? "Hearing you" : "pause".equals(s) ? "Pause - still your turn" : "End of turn")); if ("end".equals(s)) runOnUiThread(() -> add("End of turn detected after " + vtc.endOfTurnMs + " ms of silence.")); }
            }
        }, "sevz-live-voice");
        worker.start();
    }
    private void stopMic() {
        running = false;
        try { if (worker != null) worker.join(300); } catch (InterruptedException ignored) {}
        try { if (rec != null) { rec.stop(); rec.release(); } } catch (Exception ignored) {}
        if (aec != null) aec.release(); if (ns != null) ns.release();
        rec = null; aec = null; ns = null; worker = null;
        if (micBtn != null) micBtn.setText("Start mic"); if (vad != null) vad.setText("Mic off"); if (level != null) level.set(0);
    }
    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] g) { if (rc == 7 && g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) startMic(); else if (rc == 7) add("Microphone permission was declined."); }
}
