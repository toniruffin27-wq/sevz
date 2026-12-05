package com.sourceai.sevz;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * On-device engine for GGUF models she adds herself (Settings -> Brain -> Add a model), run with llama.cpp through our
 * own small JNI bridge (libgsllm.so). No on-device model is built in.
 */
public final class LocalLlm {
    private LocalLlm() {}

    static final int N_CTX = 2048;          // ~230 MB KV cache (r3: smaller for RAM); prompt budget ~4,000 chars + 512-token reply
    static final int MAX_REPLY_TOKENS = 512;
    static final int PROMPT_BUDGET_CHARS = 4000;

    public interface Piece { void onPiece(byte[] utf8); }

    private static boolean libLoaded = false;
    private static String libError = null;
    private static long handle = 0;
    private static String loadedPath;
    private static final Object LOCK = new Object();

    static native long nLoad(String path, int nCtx, int nThreads);
    static native int nGenerate(long h, String prompt, int maxTokens, float temp, Piece cb);
    static native void nCancel(long h);
    static native void nFree(long h);

    public static boolean isLocal(String model) { return model != null && model.startsWith("local/"); }


    /** Null when this phone can run the model, else a plain reason. */
    public static synchronized String unsupportedReason() {
        if (!libLoaded && libError == null) {
            try { System.loadLibrary("gsllm"); libLoaded = true; }
            catch (Throwable t) { libError = "The on-device engine isn't built for this phone's processor (" + android.os.Build.SUPPORTED_ABIS[0] + ")."; }
        }
        if (!libLoaded) return libError;
        if ("arm64-v8a".equals(android.os.Build.SUPPORTED_ABIS[0]) && !cpuHas("asimddp"))
            return "This phone's processor is too old for the on-device model (it needs ARMv8.2 dot-product support, phones from about 2018 on).";
        return null;
    }

    private static boolean cpuHas(String flag) {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/cpuinfo"))) {
            String l;
            while ((l = r.readLine()) != null) if (l.startsWith("Features") && (" " + l + " ").contains(" " + flag + " ")) return true;
        } catch (Exception ignored) { return true; } // can't tell: let it try
        return false;
    }

    public static long totalRamMb(Context c) {
        android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        return mi.totalMem / (1024 * 1024);
    }

    public interface Progress { void onProgress(long done, long total); boolean cancelled(); }


    /**
     * Robust resumable download (v0.1.1-r3): HTTP Range resume, 30 s connect / 120 s read timeouts, up to 8 attempts
     * with backoff (each attempt continues from the bytes already on disk), progress with speed, and the sha256 is
     * computed while the bytes arrive (a resumed file first hashes what it already has). stopAfterBytes > 0 is a
     * test hook: stop (keeping the partial file) after that many new bytes.
     */
    public static void download(Context c, Progress p, String url, File out, long size, String sha, long stopAfterBytes) throws Exception {
        NetPolicy.modelDownload = true;            // huggingface.co is reachable only while this runs
        try { downloadInner(c, p, url, out, size, sha, stopAfterBytes); } finally { NetPolicy.modelDownload = false; }
    }

    public static final int MAX_ATTEMPTS = 8;

    private static void downloadInner(Context c, Progress p, String startUrl, File out, long size, String sha, long stopAfter) throws Exception {
        File dir = out.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) throw new Exception("Couldn't create the models folder");
        File part = new File(out.getPath() + ".part");
        if (size > 0 && part.length() > size) part.delete();
        if (size > 0 && dir != null && dir.getUsableSpace() < (size - part.length()) + 200L * 1024 * 1024)
            throw new Exception("Not enough free space: the model needs " + (size / 1048576) + " MB plus some room.");
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        long hashed = 0;
        Exception lastErr = null;
        long newBytes = 0;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            if (p.cancelled()) throw new InterruptedException("cancelled");
            long have = part.exists() ? part.length() : 0;
            if (hashed < have) {   // bring the running hash up to what's on disk (resume)
                S.t("download: hashing the " + have / 1048576 + " MB already downloaded");
                try (java.io.FileInputStream in = new java.io.FileInputStream(part)) {
                    if (hashed > 0) { long sk = hashed; while (sk > 0) { long k = in.skip(sk); if (k <= 0) break; sk -= k; } }
                    byte[] b = new byte[1 << 20]; int n; long left = have - hashed;
                    while (left > 0 && (n = in.read(b, 0, (int) Math.min(b.length, left))) > 0) { md.update(b, 0, n); left -= n; hashed += n; }
                }
            }
            if (size > 0 && have == size) break;
            HttpURLConnection conn = null;
            try {
                String url = startUrl;
                for (int hop = 0; hop < 6; hop++) {     // follow redirects (HF -> CDN) manually so Range survives
                    NetPolicy.checkModel(url);
                    conn = (HttpURLConnection) new URL(url).openConnection();
                    conn.setInstanceFollowRedirects(false);
                    conn.setConnectTimeout(30000);
                    conn.setReadTimeout(120000);
                    conn.setRequestProperty("User-Agent", "SourceAISevz/" + BuildConfig.VERSION_NAME);
                    conn.setRequestProperty("Accept-Encoding", "identity");
                    if (have > 0) conn.setRequestProperty("Range", "bytes=" + have + "-");
                    int code = conn.getResponseCode();
                    if (code >= 300 && code < 400) {
                        String loc = conn.getHeaderField("Location");
                        conn.disconnect(); conn = null;
                        if (loc == null) throw new Exception("Download redirect without a location");
                        url = new URL(new URL(url), loc).toString();
                        continue;
                    }
                    if (code == 416 && have > 0) { conn.disconnect(); conn = null; S.t("download: server says the file is complete (416)"); break; }
                    if (code == 200 && have > 0) { S.t("download: server ignored Range, starting over"); part.delete(); have = 0; md.reset(); hashed = 0; }
                    else if (code != 200 && code != 206) { int cd = code; conn.disconnect(); conn = null; throw new Net.HttpError(cd, "model download failed"); }
                    S.t("download attempt " + attempt + "/" + MAX_ATTEMPTS + ": HTTP " + code + (have > 0 ? ", resuming at " + have / 1048576 + " MB (Range)" : ", from the start"));
                    break;
                }
                if (conn == null) { if (part.length() == size) break; throw new Exception("Download failed"); }
                long total = size > 0 ? size : have + Math.max(0, conn.getContentLengthLong());
                try (InputStream in = conn.getInputStream(); FileOutputStream fo = new FileOutputStream(part, have > 0)) {
                    byte[] buf = new byte[256 * 1024];
                    long done = have, lastTick = 0, t0 = System.currentTimeMillis(), startDone = done;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (p.cancelled()) throw new InterruptedException("cancelled");
                        fo.write(buf, 0, n);
                        md.update(buf, 0, n); hashed += n;
                        done += n; newBytes += n;
                        long now = System.currentTimeMillis();
                        if (now - lastTick > 250) { lastTick = now; p.onProgress(done, total); lastSpeedKBs = (done - startDone) * 1000 / Math.max(1, now - t0) / 1024; }
                        if (stopAfter > 0 && newBytes >= stopAfter) { fo.flush(); p.onProgress(done, total); throw new StoppedForTest(done); }
                    }
                    p.onProgress(done, total);
                }
                if (size <= 0 || part.length() == size) break;
                throw new java.io.IOException("connection ended early at " + part.length() / 1048576 + " MB");
            } catch (InterruptedException | StoppedForTest e) {
                throw e;
            } catch (Net.HttpError e) {
                if (e.code == 404 || e.code == 401 || e.code == 403) throw new Exception("The model file isn't available at that address (HTTP " + e.code + ").");
                lastErr = e;
            } catch (Exception e) {
                lastErr = e;
            } finally { if (conn != null) conn.disconnect(); }
            long wait = Math.min(30000, 2000L << Math.min(4, attempt - 1));
            S.t("download attempt " + attempt + " failed (" + lastErr + "); have " + part.length() / 1048576 + " MB; retrying in " + wait / 1000 + " s");
            for (long w = 0; w < wait && !p.cancelled(); w += 200) Thread.sleep(200);
            if (attempt == MAX_ATTEMPTS) throw new Exception("The download kept failing (" + lastErr.getMessage() + "). " + part.length() / 1048576 + " MB are saved; tap Download again to resume.");
        }
        if (size > 0 && part.length() != size) throw new Exception("The download was incomplete (" + part.length() / (1024 * 1024) + " MB). Tap again to resume.");
        if (!checkMagic(part)) { part.delete(); throw new Exception("The downloaded file isn't a valid model. Try again."); }
        String got = hex(md.digest());
        S.t("download: size " + part.length() + " sha256 " + got + (sha == null || sha.isEmpty() ? " (no expected hash given)" : sha.equalsIgnoreCase(got) ? " MATCH" : " MISMATCH"));
        if (sha != null && !sha.isEmpty() && !sha.equalsIgnoreCase(got)) { part.delete(); throw new Exception("The downloaded model didn't pass its checksum (it may be damaged). It was removed; tap Download to fetch it again."); }
        if (!part.renameTo(out)) throw new Exception("Couldn't save the model file");
    }

    static volatile long lastSpeedKBs;
    static final class StoppedForTest extends Exception { StoppedForTest(long at) { super("stopped for test at " + at / 1048576 + " MB"); } }

    static String hex(byte[] d) { StringBuilder sb = new StringBuilder(); for (byte x : d) sb.append(String.format("%02x", x)); return sb.toString(); }

    public static String sha256(File f) {
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] b = new byte[1 << 20]; int n;
            while ((n = in.read(b)) > 0) md.update(b, 0, n);
            StringBuilder sb = new StringBuilder();
            for (byte x : md.digest()) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    private static boolean checkMagic(File f) {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            byte[] m = new byte[4]; r.readFully(m);
            return m[0] == 'G' && m[1] == 'G' && m[2] == 'U' && m[3] == 'F';
        } catch (Exception e) { return false; }
    }

    /** Loads the model once (a few seconds); later calls reuse it. Background thread only. */
    public static void ensureLoaded(Context c) throws Exception {
        synchronized (LOCK) {
            String want = S.model();
            File f = isLocal(want) ? Models.fileFor(c, want) : null;
            if (f == null) throw new Exception("No on-device model is selected. Add one in Settings, Brain, Add a model.");
            if (handle != 0 && f.getAbsolutePath().equals(loadedPath)) return;
            if (handle != 0) { nFree(handle); handle = 0; }
            String why = unsupportedReason();
            if (why != null) throw new Exception(why);
            if (!Models.downloaded(c, want)) throw new Exception("The on-device model isn't downloaded yet. Pick it again in Settings to download it.");
            int cores = Runtime.getRuntime().availableProcessors();
            int threads = Math.max(2, Math.min(4, cores <= 4 ? cores : cores / 2));
            handle = nLoad(f.getAbsolutePath(), N_CTX, threads);
            loadedPath = f.getAbsolutePath();
            if (handle == 0) throw new Exception("The on-device model couldn't be loaded (the phone may be low on memory).");
            touchIdle();
        }
    }

    public static boolean loaded() { return handle != 0; }

    /** Frees the model's RAM after it has been idle this long (it reloads on the next on-device question). */
    static final long IDLE_UNLOAD_MS = 3 * 60 * 1000L;
    private static final android.os.Handler idleH = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final Runnable idleUnload = () -> new Thread(() -> { if (handle != 0) { unload(); S.t("local model unloaded after " + IDLE_UNLOAD_MS / 60000 + " min idle (RAM freed)"); } }, "sevz-unload").start();
    static void touchIdle() { idleH.removeCallbacks(idleUnload); idleH.postDelayed(idleUnload, IDLE_UNLOAD_MS); }

    public static void cancel() { long h = handle; if (h != 0) nCancel(h); }

    public static void unload() { synchronized (LOCK) { if (handle != 0) { nFree(handle); handle = 0; } } }

    /** Streams a reply for a ChatML prompt. Returns the native result code (0 done, 1 cancelled, 2 length). */
    public static int generate(String prompt, int maxTokens, Piece cb) throws Exception {
        synchronized (LOCK) {
            if (handle == 0) throw new Exception("Model not loaded");
            int rc = nGenerate(handle, prompt, maxTokens, 0.7f, cb);
            touchIdle();
            if (rc == -3) throw new Exception("This chat is too long for the on-device model. Start a new chat.");
            if (rc < 0) throw new Exception("The on-device model hit an error (" + rc + ").");
            return rc;
        }
    }

    static String utf8(byte[] b) { return new String(b, StandardCharsets.UTF_8); }

    /**
     * ChatML prompt from OpenAI-style messages (system first). Keeps the newest turns that fit the budget;
     * photos are replaced by a note (this small model is text-only). Thinking is switched off with an empty
     * think block, as common ChatML templates do for enable_thinking=false (much faster on a phone).
     */
    static String chatml(org.json.JSONArray msgs, boolean think) {
        String sys = "";
        java.util.List<String> turns = new java.util.ArrayList<>();
        for (int i = 0; i < msgs.length(); i++) {
            org.json.JSONObject m = msgs.optJSONObject(i);
            if (m == null) continue;
            String role = m.optString("role");
            String text;
            Object c = m.opt("content");
            if (c instanceof org.json.JSONArray) {
                StringBuilder sb = new StringBuilder();
                org.json.JSONArray parts = (org.json.JSONArray) c;
                boolean img = false;
                for (int k = 0; k < parts.length(); k++) {
                    org.json.JSONObject pt = parts.optJSONObject(k);
                    if (pt == null) continue;
                    if ("text".equals(pt.optString("type"))) sb.append(pt.optString("text"));
                    else img = true;
                }
                if (img) sb.append("\n[A photo was attached, but the on-device model can't see images.]");
                text = sb.toString();
            } else text = c == null ? "" : String.valueOf(c);
            if ("system".equals(role)) { sys = sys.isEmpty() ? text : sys + "\n\n" + text; continue; }   // v4.7: all system messages kept, owner rules first
            if (!"user".equals(role) && !"assistant".equals(role)) continue;
            turns.add("<|im_start|>" + role + "\n" + text.trim() + "<|im_end|>\n");
        }
        StringBuilder body = new StringBuilder();
        int used = sys.length();
        for (int i = turns.size() - 1; i >= 0; i--) {
            String t = turns.get(i);
            if (used + t.length() > PROMPT_BUDGET_CHARS && i < turns.size() - 1) break;
            if (t.length() > PROMPT_BUDGET_CHARS) t = "<|im_start|>user\n" + t.substring(t.length() - PROMPT_BUDGET_CHARS + 40);
            body.insert(0, t);
            used += t.length();
        }
        return "<|im_start|>system\n" + sys.trim() + "<|im_end|>\n" + body + "<|im_start|>assistant\n" + (think ? "" : "<think>\n\n</think>\n\n");
    }
}
