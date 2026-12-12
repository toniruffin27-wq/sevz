package com.sourceai.sevz;

import java.io.*;
import java.security.MessageDigest;
import java.util.*;

/**
 * 0.1.29 Part 8 first-run hydration (pure Java state machine; the Android side is {@link HydrationRunner}).
 * After the 0110 unlock: init the auth broker, register Sevz on the local control plane (broker + shared
 * memory), extract the bundled offline speech model from the APK and SHA-256-verify every file against the
 * CI manifest, then READY. Optional voice models download only with a pinned SHA-256 and are kept only on
 * an exact match. Progress is spoken. A failed check never leaves a half-trusted file in place.
 */
final class HydrationManager {
    enum State { IDLE, BROKER, REGISTER, EXTRACT, VERIFY, READY, FAILED }
    static final Map<State, EnumSet<State>> NEXT = new EnumMap<>(State.class);
    static {
        NEXT.put(State.IDLE, EnumSet.of(State.BROKER));
        NEXT.put(State.BROKER, EnumSet.of(State.REGISTER, State.FAILED));
        NEXT.put(State.REGISTER, EnumSet.of(State.EXTRACT, State.FAILED));
        NEXT.put(State.EXTRACT, EnumSet.of(State.VERIFY, State.FAILED));
        NEXT.put(State.VERIFY, EnumSet.of(State.READY, State.FAILED));
        NEXT.put(State.READY, EnumSet.noneOf(State.class));
        NEXT.put(State.FAILED, EnumSet.of(State.BROKER));   // retry from the top
    }
    interface Env {
        InputStream openAsset(String path) throws IOException;
        File filesDir();
        boolean initBroker();
        boolean registerControlPlane();
        void say(String s);
        void progress(State s, String detail);
    }
    /** Optional offline voice models (download on request; SHA-256 pinned). */
    static final class VoiceModel { final String id, url, sha256, file, note; VoiceModel(String i, String u, String s, String f, String n) { id = i; url = u; sha256 = s; file = f; note = n; } }
    static final List<VoiceModel> OPTIONAL = Collections.unmodifiableList(Arrays.asList(
            new VoiceModel("silero-vad", "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx",
                    "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6", "voice-models/silero_vad.onnx",
                    "Silero VAD (sherpa-onnx build, 644 KB). Stored for the next engine; this build's turn detection is the built-in energy VAD.")));

    private State state = State.IDLE;
    private final List<State> history = new ArrayList<>();
    String lastError;
    State state() { return state; }
    List<State> history() { return Collections.unmodifiableList(history); }
    boolean to(State s) { if (!NEXT.get(state).contains(s)) return false; state = s; history.add(s); return true; }

    static String sha256(InputStream in) throws IOException {
        try { MessageDigest md = MessageDigest.getInstance("SHA-256"); byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) md.update(b, 0, n); return hex(md.digest()); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IOException(e); }
    }
    static String sha256(File f) throws IOException { try (InputStream in = new FileInputStream(f)) { return sha256(in); } }
    static String hex(byte[] d) { StringBuilder s = new StringBuilder(); for (byte x : d) s.append(String.format("%02x", x)); return s.toString(); }
    static boolean verify(File f, String expectedHex) { try { return f.isFile() && expectedHex != null && sha256(f).equalsIgnoreCase(expectedHex); } catch (IOException e) { return false; } }

    /** Copies src to dest through a .part file, hashing on the way; keeps it only when the hash matches. */
    static boolean copyVerified(InputStream src, File dest, String expectedHex) throws IOException {
        File part = new File(dest.getPath() + ".part"); File parent = dest.getParentFile(); if (parent != null) parent.mkdirs();
        MessageDigest md; try { md = MessageDigest.getInstance("SHA-256"); } catch (Exception e) { throw new IOException(e); }
        try (InputStream in = src; OutputStream out = new FileOutputStream(part)) { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) { md.update(b, 0, n); out.write(b, 0, n); } }
        if (!hex(md.digest()).equalsIgnoreCase(expectedHex)) { part.delete(); return false; }
        if (dest.exists()) dest.delete();
        return part.renameTo(dest);
    }
    static File modelDir(File filesDir) { return new File(filesDir, AsrPhrases.ASSET_DIR); }
    static File stamp(File filesDir) { return new File(modelDir(filesDir), ".verified"); }
    static String manifestHash(Map<String, String> m) { StringBuilder b = new StringBuilder(); for (Map.Entry<String, String> e : new TreeMap<>(m).entrySet()) b.append(e.getValue()).append(' ').append(e.getKey()).append('\n'); try { return sha256(new ByteArrayInputStream(b.toString().getBytes("UTF-8"))); } catch (IOException e) { return ""; } }

    /** Runs the whole hydration once. Returns the final state (READY or FAILED). */
    State run(Env env) {
        if (state == State.READY) return state;
        if (!to(State.BROKER)) return state;
        env.progress(state, "Starting the suite auth broker");
        if (!env.initBroker()) return fail(env, "The auth broker didn't start.");
        to(State.REGISTER); env.progress(state, "Registering Sevz on the local control plane");
        if (!env.registerControlPlane()) return fail(env, "Couldn't register Sevz on the control plane.");
        to(State.EXTRACT);
        Map<String, String> manifest;
        try (InputStream in = env.openAsset(AsrPhrases.MANIFEST_ASSET)) { ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) b.write(buf, 0, n); manifest = AsrPhrases.parseManifest(b.toString("UTF-8")); }
        catch (IOException e) { return fail(env, "This build has no offline speech model inside it."); }
        List<String> miss = AsrPhrases.missingFromManifest(manifest);
        if (!miss.isEmpty()) return fail(env, "Offline speech model manifest is missing " + miss + ".");
        File dir = modelDir(env.filesDir()), st = stamp(env.filesDir());
        String mh = manifestHash(manifest);
        boolean stamped = false;
        try { stamped = st.isFile() && mh.equals(new String(readAll(new FileInputStream(st)), "UTF-8").trim()); } catch (IOException ignored) {}
        if (stamped) { for (String rel : manifest.keySet()) if (!new File(dir, rel).isFile()) { stamped = false; break; } }
        if (!stamped) {
            env.say("Setting up offline voice on this tablet. One moment.");
            int i = 0;
            for (Map.Entry<String, String> e : manifest.entrySet()) {
                i++; env.progress(state, "Unpacking speech model " + i + " of " + manifest.size());
                File f = new File(dir, e.getKey());
                if (verify(f, e.getValue())) continue;
                try { if (!copyVerified(env.openAsset(AsrPhrases.ASSET_DIR + "/" + e.getKey()), f, e.getValue())) return fail(env, "Checksum mismatch on " + e.getKey() + "; it was not kept."); }
                catch (IOException x) { return fail(env, "Couldn't unpack " + e.getKey() + ": " + x.getMessage()); }
            }
        }
        to(State.VERIFY); env.progress(state, "Checking every model file's SHA-256");
        if (!stamped) {
            for (Map.Entry<String, String> e : manifest.entrySet()) if (!verify(new File(dir, e.getKey()), e.getValue())) return fail(env, "Verification failed for " + e.getKey() + ".");
            try (OutputStream o = new FileOutputStream(st)) { o.write(mh.getBytes("UTF-8")); } catch (IOException ignored) {}
            env.say("Offline voice is ready.");
        }
        to(State.READY); env.progress(state, "Ready: offline speech verified (" + manifest.size() + " files)");
        return state;
    }
    private State fail(Env env, String why) { lastError = why; to(State.FAILED); env.progress(state, why); env.say(why); return state; }
    static byte[] readAll(InputStream in) throws IOException { try (InputStream i = in) { ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n; while ((n = i.read(buf)) > 0) b.write(buf, 0, n); return b.toByteArray(); } }
}
