package com.sourceai.sevz;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;

/**
 * Continuous listening with buffered pause detection (v4.4).
 *
 * Android's SpeechRecognizer ends a session at the first short pause. Instead of sending at that point, this class
 * appends the recognised words to a buffer and immediately starts a new session, so the mic stays open. The buffered
 * utterance is only handed to the app after there has been no new speech (no partial results, no beginning-of-speech)
 * for the silence threshold (default 2.5 s). Silence, no-match, busy and client errors restart quietly; nothing here
 * ever stops on its own. All methods must be called on the main thread.
 */
public class Listener {
    public interface Callback {
        /** state: LISTENING, PAUSED, RECONNECTING, UNAVAILABLE, NO_PERMISSION */
        void onListenState(int state, String detail);
        void onLevel(float rmsDb);
        /** Everything heard so far in this utterance (buffer + live partial). */
        void onHeard(String soFar);
        /** A finished utterance (after the silence threshold). Listening is paused; call resume() to continue. */
        void onUtterance(String text);
        /** Same, with the recognizer's other guesses for the whole utterance and its lowest confidence (-1 = unknown). */
        default void onUtterance(String text, java.util.List<String> alternatives, float confidence) { onUtterance(text); }
    }

    public static final int LISTENING = 1, PAUSED = 2, RECONNECTING = 3, UNAVAILABLE = 4, NO_PERMISSION = 5;

    private final Context ctx;
    private final Handler ui;
    private final Callback cb;
    private final SharedPreferences prefs;
    private SpeechRecognizer rec;
    private boolean active, paused, released, sessionOpen;
    private long silenceMs = 2500;
    private final StringBuilder buffer = new StringBuilder();
    private String partial = "";
    private long lastSpeech = 0, sessionStart = 0;
    // v0.1.1-r2: never cut her off. Silence is only counted while the mic is actually open (the gap while the
    // recognizer restarts doesn't count), and never while the engine says she is mid-speech.
    private boolean inSpeech;
    private long closedSince = 0;
    private float minConf = -1;
    private java.util.List<String> lastAlts = new ArrayList<>();   // other guesses for the latest segment
    private String bufferBeforeLast = "";
    private boolean simulated;                                     // test builds: events injected, no recognizer
    private RecognitionListener rl;
    private int errorsInRow = 0, clientErrorsInRow = 0;
    private boolean silenceBeep = true;

    // beep suppression bookkeeping
    private static final int[] BEEP_STREAMS = {AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM};
    private final boolean[] mutedByUs = new boolean[BEEP_STREAMS.length];
    private int ringerBefore = -1;

    private final Runnable sendCheck = this::checkSilence;
    private final Runnable restart = this::listen;
    private final Runnable unmute = this::restoreVolumes;

    public Listener(Context ctx, Handler ui, SharedPreferences prefs, Callback cb) {
        this.ctx = ctx;
        this.ui = ui;
        this.cb = cb;
        this.prefs = prefs;
    }

    public void setSilenceMs(long ms) { silenceMs = Math.max(1000, Math.min(8000, ms)); }
    public void setSilenceBeep(boolean b) { silenceBeep = b; if (!b) restoreVolumes(); }
    public boolean isActive() { return active && !released; }
    public boolean isPaused() { return paused; }

    /** Starts (or restarts) continuous listening with an empty buffer. */
    public void start() {
        if (released) return;
        active = true;
        paused = false;
        errorsInRow = 0;
        clearBuffer();
        if (simulated) return;
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            cb.onListenState(UNAVAILABLE, "Speech recognition isn't available on this phone");
            return;
        }
        if (rec == null && !create()) return;
        listen();
    }

    /** Stops listening without ending the session (e.g. while the AI is speaking). Keeps nothing pending. */
    public void pause() {
        paused = true;
        ui.removeCallbacks(sendCheck);
        ui.removeCallbacks(restart);
        cancelRecognizer();
        restoreVolumes();
        if (active) cb.onListenState(PAUSED, null);
    }

    /** Resumes after pause() with a fresh buffer. */
    public void resume() {
        if (!active || released) return;
        paused = false;
        errorsInRow = 0;
        clearBuffer();
        ui.removeCallbacks(restart);
        if (simulated) return;
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            cb.onListenState(UNAVAILABLE, "Speech recognition isn't available on this phone");
            return;
        }
        if (rec == null && !create()) return;
        listen();
    }

    /** Ends listening and drops anything buffered. */
    public void stop() {
        active = false;
        paused = false;
        ui.removeCallbacks(sendCheck);
        ui.removeCallbacks(restart);
        clearBuffer();
        cancelRecognizer();
        restoreVolumes();
    }

    /** Frees the recognizer; the object can't be used afterwards. */
    public void release() {
        stop();
        released = true;
        ui.removeCallbacks(unmute);
        if (rec != null) { try { rec.destroy(); } catch (Exception ignored) {} rec = null; }
    }

    private void clearBuffer() { buffer.setLength(0); partial = ""; lastSpeech = 0; inSpeech = false; closedSince = 0; minConf = -1; lastAlts = new ArrayList<>(); bufferBeforeLast = ""; }

    private void sessionClosed() { sessionOpen = false; inSpeech = false; if (closedSince == 0) closedSince = SystemClock.elapsedRealtime(); }

    /** Test builds: drive the real buffering logic with scripted recognizer events instead of the microphone. */
    public void startSimulated() {
        if (!BuildConfig.TEST_HOOKS) return;
        simulated = true; active = true; paused = false; released = false; clearBuffer();
        if (rl == null) create();
        cb.onListenState(LISTENING, "simulated");
    }
    /** Event kinds: ready, begin, end, partial:TEXT, result:TEXT|ALT|ALT;CONF, nomatch */
    public void simulate(String ev) {
        if (rl == null) return;
        if (ev.equals("ready")) rl.onReadyForSpeech(null);
        else if (ev.equals("begin")) rl.onBeginningOfSpeech();
        else if (ev.equals("end")) rl.onEndOfSpeech();
        else if (ev.equals("nomatch")) rl.onError(SpeechRecognizer.ERROR_NO_MATCH);
        else if (ev.startsWith("partial:")) { Bundle b = new Bundle(); ArrayList<String> r = new ArrayList<>(); r.add(ev.substring(8)); b.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, r); rl.onPartialResults(b); }
        else if (ev.startsWith("result:")) {
            String body = ev.substring(7); float conf = -1;
            int sc = body.lastIndexOf(';'); if (sc > 0) { conf = Float.parseFloat(body.substring(sc + 1)); body = body.substring(0, sc); }
            ArrayList<String> r = new ArrayList<>(java.util.Arrays.asList(body.split("\\|")));
            Bundle b = new Bundle(); b.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, r);
            if (conf >= 0) { float[] cs = new float[r.size()]; cs[0] = conf; for (int k = 1; k < cs.length; k++) cs[k] = conf / 2; b.putFloatArray(SpeechRecognizer.CONFIDENCE_SCORES, cs); }
            rl.onResults(b);
        }
    }

    private void cancelRecognizer() {
        sessionOpen = false;
        if (rec != null) try { rec.cancel(); } catch (Exception ignored) {}
    }

    private boolean create() {
        if (simulated) { rec = null; }
        else try {
            rec = SpeechRecognizer.createSpeechRecognizer(ctx);
        } catch (Exception e) { rec = null; }
        if (rec == null && !simulated) {
            cb.onListenState(UNAVAILABLE, "Couldn't start the speech recognizer");
            return false;
        }
        rl = new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle b) {
                if (dead()) return;
                // the mic was closed while the recognizer restarted: that gap isn't her silence
                if (closedSince != 0 && lastSpeech != 0) lastSpeech += SystemClock.elapsedRealtime() - closedSince;
                closedSince = 0;
                if (lastSpeech != 0 || buffer.length() > 0) scheduleCheck();
                // the start beep (if any) plays around now; restore volumes shortly after
                ui.removeCallbacks(unmute);
                ui.postDelayed(unmute, 450);
                cb.onListenState(LISTENING, null);
            }
            @Override public void onBeginningOfSpeech() { if (dead()) return; inSpeech = true; heardSpeech(); }
            @Override public void onRmsChanged(float v) { if (!dead()) cb.onLevel(v); }
            @Override public void onBufferReceived(byte[] b) {}
            @Override public void onEndOfSpeech() { if (dead()) return; inSpeech = false; lastSpeech = SystemClock.elapsedRealtime(); scheduleCheck(); }
            @Override public void onError(int error) { if (!dead()) { sessionClosed(); handleError(error); } }
            @Override public void onResults(Bundle b) {
                if (dead()) return;
                sessionClosed();
                errorsInRow = 0; clientErrorsInRow = 0;
                String said = top(b);
                if (said.isEmpty()) said = partial; // some engines only deliver partials
                partial = "";
                if (!said.isEmpty()) {
                    bufferBeforeLast = buffer.toString();
                    lastAlts = alts(b, said);
                    float[] cs = b == null ? null : b.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES);
                    if (cs != null && cs.length > 0 && cs[0] >= 0) minConf = minConf < 0 ? cs[0] : Math.min(minConf, cs[0]);
                    if (buffer.length() > 0) buffer.append(' ');
                    buffer.append(said);
                    cb.onHeard(buffer.toString());
                }
                // never send here: keep listening; checkSilence decides when the utterance is finished
                scheduleCheck();
                restartSoon(60);
            }
            @Override public void onPartialResults(Bundle b) {
                if (dead()) return;
                String p = top(b);
                if (p.isEmpty() || p.equals(partial)) return;
                partial = p;
                heardSpeech();
                cb.onHeard(joined());
            }
            @Override public void onEvent(int t, Bundle b) {}
        };
        if (simulated) return true;
        rec.setRecognitionListener(rl);
        return true;
    }

    private boolean dead() { return released || !active || paused; }

    private static java.util.List<String> alts(Bundle b, String top) {
        java.util.List<String> out = new ArrayList<>();
        ArrayList<String> r = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (r != null) for (String x : r) if (x != null && !x.trim().isEmpty() && !x.trim().equalsIgnoreCase(top) && out.size() < 4) out.add(x.trim());
        return out;
    }

    private static String top(Bundle b) {
        if (b == null) return "";
        ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return r == null || r.isEmpty() || r.get(0) == null ? "" : r.get(0).trim();
    }

    private String joined() {
        if (partial.isEmpty()) return buffer.toString();
        return buffer.length() == 0 ? partial : buffer + " " + partial;
    }

    private void heardSpeech() {
        lastSpeech = SystemClock.elapsedRealtime();
        scheduleCheck();
    }

    private void scheduleCheck() {
        ui.removeCallbacks(sendCheck);
        if (lastSpeech == 0 && buffer.length() == 0) return;
        long wait = lastSpeech == 0 ? silenceMs : Math.max(50, lastSpeech + silenceMs - SystemClock.elapsedRealtime());
        ui.postDelayed(sendCheck, wait);
    }

    private void checkSilence() {
        if (dead()) return;
        if (inSpeech) { ui.postDelayed(sendCheck, 250); return; }                 // she's mid-sentence: never finish
        if (closedSince != 0 && lastSpeech != 0) {                              // mic closed (restarting): clock frozen
            if (SystemClock.elapsedRealtime() - closedSince < 4000) { ui.postDelayed(sendCheck, 250); return; }
        }
        if (lastSpeech != 0 && SystemClock.elapsedRealtime() - lastSpeech < silenceMs - 30) { scheduleCheck(); return; }
        String text = joined().trim();
        if (text.isEmpty()) return;
        java.util.List<String> fullAlts = new ArrayList<>();
        if (partial.isEmpty()) for (String a : lastAlts) fullAlts.add((bufferBeforeLast.isEmpty() ? "" : bufferBeforeLast + " ") + a);
        float conf = minConf;
        // finished: pause (drops any late result from the open session) and hand over the whole utterance
        paused = true;
        ui.removeCallbacks(restart);
        cancelRecognizer();
        restoreVolumes();
        clearBuffer();
        cb.onUtterance(text, fullAlts, conf);
    }

    private void handleError(int error) {
        sessionOpen = false;
        long ranFor = SystemClock.elapsedRealtime() - sessionStart;
        switch (error) {
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                // quiet restart; keep what was heard (a partial with no final result still counts)
                if (!partial.isEmpty()) {
                    if (buffer.length() > 0) buffer.append(' ');
                    buffer.append(partial);
                    partial = "";
                }
                if (buffer.length() > 0) scheduleCheck();
                errorsInRow = ranFor < 600 ? errorsInRow + 1 : 0; // an instant failure loop backs off
                restartSoon(backoff(80));
                break;
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                active = false;
                restoreVolumes();
                cb.onListenState(NO_PERMISSION, "Microphone permission is off");
                break;
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                errorsInRow++;
                cancelRecognizer();
                restartSoon(backoff(500));
                break;
            case SpeechRecognizer.ERROR_CLIENT:
                errorsInRow++;
                if (++clientErrorsInRow >= 4) recreate(); // a wedged recognizer: rebuild it
                restartSoon(backoff(250));
                break;
            default: // network, server, audio, too many requests, server disconnected, language...
                errorsInRow++;
                if (errorsInRow >= 2) cb.onListenState(RECONNECTING, "Reconnecting to speech service (error " + error + ")…");
                if (errorsInRow % 5 == 0) recreate();
                restartSoon(backoff(800));
                break;
        }
    }

    private long backoff(long base) {
        int n = Math.max(0, errorsInRow - 1);
        long d = base << Math.min(n, 4);
        return Math.min(5000, d);
    }

    private void recreate() {
        clientErrorsInRow = 0;
        if (rec != null) { try { rec.destroy(); } catch (Exception ignored) {} rec = null; }
        create();
    }

    private void restartSoon(long delayMs) {
        ui.removeCallbacks(restart);
        ui.postDelayed(restart, delayMs);
    }

    private void listen() {
        if (dead() || simulated) return;
        if (rec == null && !create()) return;
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        if (S.privateMode()) i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);   // v4.6 Private mode: on-device recognition
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.getPackageName());
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);   // keep the other guesses (alternatives)
        // Ask engines that honour these to wait longer before ending a session (many ignore them).
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 3000L);
        muteBeep();
        try {
            sessionStart = SystemClock.elapsedRealtime();
            sessionOpen = true;
            rec.startListening(i);
        } catch (Exception e) {
            sessionOpen = false;
            restoreVolumes();
            errorsInRow++;
            if (errorsInRow % 3 == 0) recreate();
            restartSoon(backoff(500));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Restart-beep suppression: briefly mute the notification and system streams around a restart.
    // Only streams that were audible and that we muted are restored; a pref flag lets the app undo a
    // mute left behind by a crash (see restoreLeftover).
    // ---------------------------------------------------------------------------------------------

    private AudioManager am() { return (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE); }

    private void muteBeep() {
        if (!silenceBeep || Build.VERSION.SDK_INT < 23) return;
        AudioManager a = am();
        if (a == null) return;
        boolean any = false;
        if (ringerBefore < 0) try { ringerBefore = a.getRingerMode(); } catch (Exception ignored) {}
        for (int k = 0; k < BEEP_STREAMS.length; k++) {
            if (mutedByUs[k]) { any = true; continue; }
            try {
                if (a.isStreamMute(BEEP_STREAMS[k])) continue;
                a.adjustStreamVolume(BEEP_STREAMS[k], AudioManager.ADJUST_MUTE, 0);
                mutedByUs[k] = true;
                any = true;
            } catch (Exception ignored) { /* e.g. Do Not Disturb policy: just skip */ }
        }
        if (any) {
            prefs.edit().putBoolean("beepMuteLeftover", true).apply();
            ui.removeCallbacks(unmute);
            ui.postDelayed(unmute, 1500); // safety net if onReadyForSpeech never comes
        }
    }

    private void restoreVolumes() {
        ui.removeCallbacks(unmute);
        if (Build.VERSION.SDK_INT < 23) return;
        AudioManager a = am();
        boolean had = false;
        for (int k = 0; k < BEEP_STREAMS.length; k++) {
            if (!mutedByUs[k]) continue;
            had = true;
            mutedByUs[k] = false;
            if (a != null) try { a.adjustStreamVolume(BEEP_STREAMS[k], AudioManager.ADJUST_UNMUTE, 0); } catch (Exception ignored) {}
        }
        // some phones flip the ringer to vibrate when the notification stream is muted: put it back
        if (had && a != null && ringerBefore >= 0) {
            try { if (a.getRingerMode() != ringerBefore) a.setRingerMode(ringerBefore); } catch (Exception ignored) {}
        }
        ringerBefore = -1;
        if (had) prefs.edit().putBoolean("beepMuteLeftover", false).apply();
    }

    /** Call at app start: if a previous run died while streams were muted by us, unmute them. */
    public static void restoreLeftover(Context ctx, SharedPreferences prefs) {
        if (!prefs.getBoolean("beepMuteLeftover", false)) return;
        prefs.edit().putBoolean("beepMuteLeftover", false).apply();
        if (Build.VERSION.SDK_INT < 23) return;
        AudioManager a = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (a == null) return;
        for (int s : BEEP_STREAMS) try { if (a.isStreamMute(s)) a.adjustStreamVolume(s, AudioManager.ADJUST_UNMUTE, 0); } catch (Exception ignored) {}
    }
}
