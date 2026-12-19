package com.sourceai.sevz;

import android.content.Context;

import com.k2fsa.sherpa.onnx.EndpointConfig;
import com.k2fsa.sherpa.onnx.EndpointRule;
import com.k2fsa.sherpa.onnx.FeatureConfig;
import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizer;
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizerResult;
import com.k2fsa.sherpa.onnx.OnlineStream;
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig;

import java.io.File;

/**
 * 0.1.30 real offline streaming speech recognition for {@link VoiceTurnController}:
 * sherpa-onnx 2.0.4 (libsherpa-onnx-jni.so + libonnxruntime.so for arm64-v8a) with the bundled
 * streaming Zipformer English model (~70 MB), extracted from APK assets and SHA-256 verified by
 * {@link HydrationManager}. 16 kHz mono PCM in, live word-by-word streaming partial + final text out.
 * Works completely offline; Google speech recognition is never used and never a fallback.
 */
final class OfflineAsr implements VoiceTurnController.Asr {
    static final String ID = "sherpa-onnx-zipformer-en";
    private static volatile OnlineRecognizer recognizer;
    private static volatile String loadError;
    private OnlineStream stream;
    private final StringBuilder committed = new StringBuilder();
    private final File dir;

    OfflineAsr(Context c) { dir = HydrationManager.modelDir(c.getFilesDir()); }

    static boolean engineBundled() {
        try { Class.forName("com.k2fsa.sherpa.onnx.OnlineRecognizer"); return true; }
        catch (Throwable t) { return false; }
    }
    File modelDir() { return dir; }
    boolean modelFilesPresent() {
        for (String f : AsrPhrases.REQUIRED) if (!new File(dir, f).isFile()) return false;
        return true;
    }

    /** Loads the shared streaming Zipformer model once per process (call off the UI thread). Hydrates first if needed. */
    static synchronized boolean load(Context c) {
        if (recognizer != null) return true;
        try {
            File d = HydrationManager.modelDir(c.getFilesDir());
            if (!HydrationManager.stamp(c.getFilesDir()).isFile()) HydrationRunner.runBlocking(c.getApplicationContext());
            if (!HydrationManager.stamp(c.getFilesDir()).isFile()) {
                loadError = "The offline streaming Zipformer model hasn't been unpacked and verified yet.";
                return false;
            }
            FeatureConfig feat = new FeatureConfig();
            feat.setSampleRate(AsrPhrases.SAMPLE_RATE);
            feat.setFeatureDim(80);

            OnlineTransducerModelConfig transducer = new OnlineTransducerModelConfig();
            transducer.setEncoder(new File(d, "encoder.onnx").getAbsolutePath());
            transducer.setDecoder(new File(d, "decoder.onnx").getAbsolutePath());
            transducer.setJoiner(new File(d, "joiner.onnx").getAbsolutePath());

            OnlineModelConfig modelConfig = new OnlineModelConfig();
            modelConfig.setTransducer(transducer);
            modelConfig.setTokens(new File(d, "tokens.txt").getAbsolutePath());
            modelConfig.setNumThreads(2);
            modelConfig.setProvider("cpu");
            modelConfig.setModelType("zipformer2");

            EndpointConfig ep = new EndpointConfig();
            ep.setRule1(new EndpointRule(false, 2.4f, 0f));
            ep.setRule2(new EndpointRule(true, 1.2f, 0f));
            ep.setRule3(new EndpointRule(false, 0f, 20f));

            OnlineRecognizerConfig cfg = new OnlineRecognizerConfig();
            cfg.setFeatConfig(feat);
            cfg.setModelConfig(modelConfig);
            cfg.setEndpointConfig(ep);
            cfg.setEnableEndpoint(true);
            cfg.setDecodingMethod("greedy_search");

            recognizer = new OnlineRecognizer(null, cfg);
            loadError = null;
            return true;
        } catch (Throwable t) {
            loadError = "Offline streaming speech engine couldn't start: " + t.getMessage();
            return false;
        }
    }
    static boolean loaded() { return recognizer != null; }

    private synchronized OnlineStream ensureStream() {
        if (stream == null && recognizer != null) stream = recognizer.createStream("");
        return stream;
    }

    @Override public String id() { return ID; }
    @Override public boolean modelInstalled() { return engineBundled() && recognizer != null; }

    /** Feeds one 16 kHz PCM frame; returns all live words of the current turn so far (committed + live partial). */
    @Override public synchronized String partial(short[] pcm) {
        try {
            OnlineRecognizer r = recognizer;
            OnlineStream s = ensureStream();
            if (r == null || s == null || pcm == null || pcm.length == 0) return null;
            float[] samples = new float[pcm.length];
            for (int i = 0; i < pcm.length; i++) samples[i] = pcm[i] / 32768.0f;
            s.acceptWaveform(samples, AsrPhrases.SAMPLE_RATE);
            while (r.isReady(s)) r.decode(s);
            OnlineRecognizerResult res = r.getResult(s);
            String live = res == null || res.getText() == null ? "" : res.getText().trim();
            if (r.isEndpoint(s)) {
                if (!live.isEmpty()) {
                    if (committed.length() > 0) committed.append(' ');
                    committed.append(live);
                }
                r.reset(s);
                return committed.toString().trim();
            }
            if (live.isEmpty()) return committed.toString().trim();
            return (committed.length() > 0 ? committed + " " + live : live).trim();
        } catch (Throwable t) {
            return null;
        }
    }

    @Override public synchronized String finish() {
        try {
            OnlineRecognizer r = recognizer;
            OnlineStream s = ensureStream();
            if (r == null || s == null) return committed.toString().trim();
            s.inputFinished();
            while (r.isReady(s)) r.decode(s);
            OnlineRecognizerResult res = r.getResult(s);
            String tail = res == null || res.getText() == null ? "" : res.getText().trim();
            if (!tail.isEmpty()) {
                if (committed.length() > 0) committed.append(' ');
                committed.append(tail);
            }
            r.reset(s);
            return committed.toString().trim();
        } catch (Throwable t) {
            return committed.toString().trim();
        }
    }

    @Override public synchronized void reset() {
        committed.setLength(0);
        try {
            if (recognizer != null && stream != null) recognizer.reset(stream);
        } catch (Throwable ignored) {}
    }

    synchronized void close() {
        try { if (stream != null) stream.release(); } catch (Throwable ignored) {}
        stream = null;
    }

    String status() {
        if (!engineBundled()) return "Offline speech engine (" + AsrPhrases.ENGINE + ") missing from build.";
        if (recognizer != null) return "Ready · " + AsrPhrases.ENGINE + " · model " + AsrPhrases.MODEL_ID + " (on-device, zero network).";
        if (loadError != null) return loadError;
        return modelFilesPresent() ? "Loading " + AsrPhrases.MODEL_ID + "…" : "Unpacking and verifying " + AsrPhrases.MODEL_ID + "…";
    }
}
