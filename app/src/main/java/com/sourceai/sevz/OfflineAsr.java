package com.sourceai.sevz;

import android.content.Context;

import java.io.File;

/**
 * 0.1.29 real offline speech recognition for {@link VoiceTurnController}: Vosk (Kaldi) with libvosk.so for
 * arm64-v8a and the bundled vosk-model-small-en-us-0.15, extracted from the APK and SHA-256 verified by
 * {@link HydrationManager}. 16 kHz mono PCM in, live partial + final words out. Works with no network;
 * Google speech recognition is never used and never a fallback.
 */
final class OfflineAsr implements VoiceTurnController.Asr {
    static final String ID = "vosk-offline-en-us";
    private static volatile org.vosk.Model model;
    private static volatile String loadError;
    private org.vosk.Recognizer rec;
    private final StringBuilder committed = new StringBuilder();
    private final File dir;

    OfflineAsr(Context c) { dir = HydrationManager.modelDir(c.getFilesDir()); }

    static boolean engineBundled() { try { Class.forName("org.vosk.Recognizer"); return true; } catch (Throwable t) { return false; } }
    File modelDir() { return dir; }
    boolean modelFilesPresent() { for (String f : AsrPhrases.REQUIRED) if (!new File(dir, f).isFile()) return false; return true; }

    /** Loads the shared model once per process (a few seconds; call off the UI thread). Hydrates first if needed. */
    static synchronized boolean load(Context c) {
        if (model != null) return true;
        try {
            File d = HydrationManager.modelDir(c.getFilesDir());
            if (!HydrationManager.stamp(c.getFilesDir()).isFile()) HydrationRunner.runBlocking(c.getApplicationContext());
            if (!HydrationManager.stamp(c.getFilesDir()).isFile()) { loadError = "The offline speech model hasn't been unpacked and verified yet."; return false; }
            org.vosk.LibVosk.setLogLevel(org.vosk.LogLevel.WARNINGS);
            model = new org.vosk.Model(d.getAbsolutePath());
            loadError = null; return true;
        } catch (Throwable t) { loadError = "Offline speech engine couldn't start: " + t.getMessage(); return false; }
    }
    static boolean loaded() { return model != null; }

    private synchronized org.vosk.Recognizer rec() throws java.io.IOException { if (rec == null && model != null) rec = new org.vosk.Recognizer(model, AsrPhrases.SAMPLE_RATE); return rec; }

    @Override public String id() { return ID; }
    @Override public boolean modelInstalled() { return engineBundled() && model != null; }
    /** Feeds one PCM frame; returns all words of the current turn so far (finished segments + live partial). */
    @Override public synchronized String partial(short[] pcm) {
        try {
            org.vosk.Recognizer r = rec(); if (r == null) return null;
            if (r.acceptWaveForm(pcm, pcm.length)) { String t = AsrPhrases.field(r.getResult(), "text"); if (t != null && !t.isEmpty()) { if (committed.length() > 0) committed.append(' '); committed.append(t); } return committed.toString(); }
            String p = AsrPhrases.field(r.getPartialResult(), "partial");
            return (committed.toString() + (p == null || p.isEmpty() ? "" : (committed.length() > 0 ? " " : "") + p)).trim();
        } catch (Throwable t) { return null; }
    }
    @Override public synchronized String finish() {
        try {
            org.vosk.Recognizer r = rec(); if (r == null) return committed.toString();
            String t = AsrPhrases.field(r.getFinalResult(), "text");
            if (t != null && !t.isEmpty()) { if (committed.length() > 0) committed.append(' '); committed.append(t); }
            return committed.toString().trim();
        } catch (Throwable t) { return committed.toString().trim(); }
    }
    @Override public synchronized void reset() { committed.setLength(0); try { if (rec != null) rec.reset(); } catch (Throwable ignored) {} }
    synchronized void close() { try { if (rec != null) rec.close(); } catch (Throwable ignored) {} rec = null; }

    String status() {
        if (!engineBundled()) return "Offline speech engine is missing from this build.";
        if (model != null) return "Offline speech ready: " + AsrPhrases.ENGINE + ", model " + AsrPhrases.MODEL_ID + " (SHA-256 verified, works with no internet).";
        if (loadError != null) return loadError;
        return "Loading the offline speech model (" + AsrPhrases.MODEL_ID + ")…";
    }
}
