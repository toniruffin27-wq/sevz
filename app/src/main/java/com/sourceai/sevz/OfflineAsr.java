package com.sourceai.sevz;

import android.content.Context;

import java.io.File;

/**
 * 0.1.27 offline (non-Google) ASR hook for {@link VoiceTurnController}. Looks for a sherpa-onnx streaming
 * Zipformer model in files/asr/ and for the sherpa-onnx engine classes. This build does not bundle the
 * engine, so modelInstalled() stays false and the live screen says exactly that; no words are invented and
 * Google speech recognition is never used as a fallback.
 */
final class OfflineAsr implements VoiceTurnController.Asr {
    static final String ID = "sherpa-onnx-streaming-zipformer-en";
    static final String[] FILES = {"encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt"};
    private final File dir;
    OfflineAsr(Context c) { dir = new File(c.getFilesDir(), "asr/" + ID); }

    static boolean engineBundled() { try { Class.forName("com.k2fsa.sherpa.onnx.OnlineRecognizer"); return true; } catch (Throwable t) { return false; } }
    boolean modelFilesPresent() { for (String f : FILES) if (!new File(dir, f).isFile()) return false; return true; }
    File modelDir() { return dir; }

    @Override public String id() { return ID; }
    @Override public boolean modelInstalled() { return engineBundled() && modelFilesPresent(); }
    @Override public String partial(short[] pcm) { return null; }
    @Override public String finish() { return null; }
    @Override public void reset() {}

    String status() {
        if (!engineBundled()) return "Offline speech engine (sherpa-onnx) isn't bundled in this build yet, so words can't be transcribed on the tablet. Listening, pause / end-of-turn detection and barge-in below are live.";
        if (!modelFilesPresent()) return "Offline speech model isn't downloaded yet. Put " + String.join(", ", FILES) + " in " + dir.getAbsolutePath() + ".";
        return "Offline speech model ready (" + ID + ").";
    }
}
