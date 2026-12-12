package com.sourceai.sevz;

/**
 * Live voice turn controller (0.1.26, Part 5). Feeds 16 kHz PCM frames (AudioRecord +
 * AcousticEchoCanceler on device) through an energy VAD. Pauses up to pauseToleranceMs keep the
 * turn open; silence of endOfTurnMs commits it. Speech lasting bargeInMs while the bot speaks stops
 * TTS and cancels the stream at once. Partial words go straight to the live transcript.
 * The ASR engine is an offline adapter (sherpa-onnx streaming Zipformer recommended); Google speech
 * recognition is never used. If the model isn't installed we say so instead of falling back.
 */
public final class VoiceTurnController {
    public interface Asr { String id(); boolean modelInstalled(); String partial(short[] pcm); String finish(); void reset(); }
    public interface Sink { void livePartial(String text); void turnCommitted(String text); void stopSpeakingNow(); void cancelReplyStream(); void status(String s); }

    public int pauseToleranceMs = 700, endOfTurnMs = 1200, bargeInMs = 200;
    public double speechRms = 500;
    private final Asr asr; private final Sink sink;
    private boolean inTurn, botSpeaking; private long speechRunMs, silenceMs; private String last = "";

    public VoiceTurnController(Asr asr, Sink sink) {
        if (asr != null && asr.id().toLowerCase().contains("google")) throw new IllegalArgumentException("Google speech recognition is not allowed");
        this.asr = asr; this.sink = sink;
    }
    public String setupCheck() {
        if (asr == null) return "No offline speech engine set up yet. Download the on-device model in Settings > Voice (about 70 MB, one time).";
        if (!asr.modelInstalled()) return "The offline speech model (" + asr.id() + ") isn't downloaded yet. Settings > Voice > Download model. Voice typing stays off until then.";
        return null;
    }
    public void setBotSpeaking(boolean b) { botSpeaking = b; }
    public boolean inTurn() { return inTurn; }

    public static double rms(short[] f) { if (f == null || f.length == 0) return 0; double s = 0; for (short x : f) s += (double) x * x; return Math.sqrt(s / f.length); }

    /** One frame of 16 kHz mono PCM; frameMs is its duration. */
    public void onFrame(short[] pcm, int frameMs) {
        if (setupCheck() != null) return;
        boolean speech = rms(pcm) >= speechRms;
        if (speech) {
            speechRunMs += frameMs; silenceMs = 0;
            if (botSpeaking && speechRunMs >= bargeInMs) { botSpeaking = false; sink.stopSpeakingNow(); sink.cancelReplyStream(); sink.status("Listening"); }
            if (!inTurn) { inTurn = true; sink.status("Listening"); }
        } else {
            speechRunMs = 0;
            if (inTurn) silenceMs += frameMs;
        }
        if (inTurn) {
            String p = asr.partial(pcm);
            if (p != null && !p.equals(last)) { last = p; sink.livePartial(p); }
            if (silenceMs >= endOfTurnMs) commit();
        }
    }
    /**
     * 0.1.27: VAD + barge-in without an ASR engine (offline model not installed yet). The live screen still
     * shows speech / pause / end-of-turn and a 200 ms barge-in still stops speech, but no words are invented.
     * Returns "speech", "pause", "end" or "silence".
     */
    public String vadOnly(short[] pcm, int frameMs) {
        boolean speech = rms(pcm) >= speechRms;
        if (speech) {
            speechRunMs += frameMs; silenceMs = 0;
            if (botSpeaking && speechRunMs >= bargeInMs) { botSpeaking = false; sink.stopSpeakingNow(); sink.cancelReplyStream(); sink.status("Listening"); }
            if (!inTurn) { inTurn = true; sink.status("Listening"); }
            return "speech";
        }
        speechRunMs = 0;
        if (!inTurn) return "silence";
        silenceMs += frameMs;
        if (silenceMs >= endOfTurnMs) { inTurn = false; silenceMs = 0; sink.status("End of turn"); return "end"; }
        return "pause";
    }
    /** True while a silence is still a mid-sentence pause (turn stays open). */
    public boolean inPause() { return inTurn && silenceMs > 0 && silenceMs < endOfTurnMs; }
    void commit() {
        String f = asr.finish(); if (f == null || f.trim().isEmpty()) f = last;
        inTurn = false; silenceMs = 0; last = ""; asr.reset();
        if (f != null && !f.trim().isEmpty()) sink.turnCommitted(f.trim());
        sink.status("Thinking");
    }

    /** Sentence-chunked streaming TTS feed: returns complete sentences ready to speak, keeps the rest. */
    public static final class SentenceChunker {
        private final StringBuilder buf = new StringBuilder();
        public java.util.List<String> push(String delta) {
            java.util.List<String> out = new java.util.ArrayList<>(); buf.append(delta == null ? "" : delta);
            int i;
            while ((i = firstEnd()) >= 0) { String s = buf.substring(0, i + 1).trim(); buf.delete(0, i + 1); if (!s.isEmpty()) out.add(s); }
            return out;
        }
        public String flush() { String s = buf.toString().trim(); buf.setLength(0); return s; }
        private int firstEnd() { for (int i = 0; i < buf.length(); i++) { char c = buf.charAt(i); if ((c == '.' || c == '!' || c == '?') && (i + 1 < buf.length() && Character.isWhitespace(buf.charAt(i + 1)))) return i; } return -1; }
    }
}
