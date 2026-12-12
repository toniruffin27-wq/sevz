package com.sourceai.sevz;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;

/**
 * 0.1.29 voice-first confirmation: while a bot deletion is armed, listens offline (Vosk, no Google) for the
 * exact phrase "yes, delete it" and calls back once. Times out on its own; any other words do nothing.
 * The tap button keeps working alongside it. Never deletes by itself: the caller does the confirmed delete.
 */
final class SpokenConfirm {
    interface Callback { void confirmed(); void heard(String words); void stopped(String why); }
    private volatile boolean running;
    private Thread t;

    static boolean canListen(Context c) { return c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }

    void start(Context c, long timeoutMs, Callback cb) {
        stop();
        final Context app = c.getApplicationContext(); final Handler ui = new Handler(Looper.getMainLooper());
        running = true;
        t = new Thread(() -> {
            if (!OfflineAsr.load(app)) { running = false; ui.post(() -> cb.stopped("Offline speech isn't ready, so tap the button instead.")); return; }
            OfflineAsr asr = new OfflineAsr(app); AudioRecord rec = null;
            try {
                int frame = AsrPhrases.SAMPLE_RATE / 50;   // 20 ms
                int min = AudioRecord.getMinBufferSize(AsrPhrases.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, AsrPhrases.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, frame * 8));
                rec.startRecording();
                short[] buf = new short[frame]; long end = System.currentTimeMillis() + timeoutMs; String last = "";
                while (running && System.currentTimeMillis() < end) {
                    int n = rec.read(buf, 0, frame); if (n <= 0) continue;
                    String words = asr.partial(n == frame ? buf : java.util.Arrays.copyOf(buf, n));
                    if (words == null || words.equals(last)) continue;
                    last = words; final String w = words;
                    ui.post(() -> cb.heard(w));
                    if (AsrPhrases.isDeleteConfirmation(words)) { running = false; ui.post(cb::confirmed); return; }
                    if (AsrPhrases.normalize(words).split(" ").length > 6) asr.reset();   // long unrelated speech: start over
                }
                final String fin = asr.finish();
                if (running && AsrPhrases.isDeleteConfirmation(fin)) { running = false; ui.post(cb::confirmed); return; }
                final boolean timedOut = running;
                ui.post(() -> cb.stopped(timedOut ? "I didn't hear \"yes, delete it\", so nothing was deleted." : "Stopped listening."));
            } catch (Throwable e) { ui.post(() -> cb.stopped("Couldn't listen: " + e.getMessage())); }
            finally { running = false; try { if (rec != null) { rec.stop(); rec.release(); } } catch (Exception ignored) {} asr.close(); }
        }, "sevz-spoken-confirm");
        t.start();
    }
    void stop() { running = false; }
}
