package com.sourceai.sevz;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

/**
 * 0.1.29 Part 6 universal memory scoring (pure Java, unit-tested). Local lightweight embeddings: signed
 * feature hashing of words and word bigrams into 256 dims, sublinear TF (1 + ln tf) times a smoothed IDF
 * from the shared store's own document frequencies, L2-normalised; similarity is cosine. Hybrid rank =
 * 0.6 cosine + 0.4 full-text (FTS) rank credit. Nothing leaves the tablet.
 */
final class MemoryVectors {
    private MemoryVectors() {}
    static final int DIM = 256;
    static final double W_VEC = 0.6, W_FTS = 0.4;
    static final Set<String> STOP = new HashSet<>(Arrays.asList("a", "an", "the", "and", "or", "of", "to", "in", "on", "for", "is", "it", "i", "you", "me", "my", "we", "be", "at", "this", "that", "with", "was", "are"));

    static List<String> tokens(String s) {
        List<String> out = new ArrayList<>();
        for (String w : AsrPhrases.normalize(s).split(" ")) if (!w.isEmpty() && !STOP.contains(w)) out.add(w);
        return out;
    }
    /** FNV-1a 32-bit. */
    static int fnv(String s) { int h = 0x811c9dc5; for (int i = 0; i < s.length(); i++) { h ^= s.charAt(i); h *= 0x01000193; } return h; }
    /** idf(term) = ln((N + 1) / (df + 1)) + 1; df map may be null (then idf = 1). */
    static double idf(String term, Map<String, Integer> df, int docs) { if (df == null) return 1.0; Integer d = df.get(term); return Math.log((docs + 1.0) / ((d == null ? 0 : d) + 1.0)) + 1.0; }
    static float[] embed(String text, Map<String, Integer> df, int docs) {
        List<String> t = tokens(text); Map<String, Integer> tf = new HashMap<>();
        for (int i = 0; i < t.size(); i++) { tf.merge(t.get(i), 1, Integer::sum); if (i + 1 < t.size()) tf.merge(t.get(i) + "_" + t.get(i + 1), 1, Integer::sum); }
        float[] v = new float[DIM];
        for (Map.Entry<String, Integer> e : tf.entrySet()) {
            int h = fnv(e.getKey()); int idx = (h >>> 1) % DIM; float sign = (h & 1) == 0 ? 1f : -1f;
            v[idx] += sign * (float) ((1 + Math.log(e.getValue())) * idf(e.getKey(), df, docs));
        }
        return l2(v);
    }
    static float[] l2(float[] v) { double s = 0; for (float x : v) s += x * x; if (s == 0) return v; float n = (float) Math.sqrt(s); for (int i = 0; i < v.length; i++) v[i] /= n; return v; }
    static double cosine(float[] a, float[] b) { if (a == null || b == null || a.length != b.length) return 0; double d = 0, na = 0, nb = 0; for (int i = 0; i < a.length; i++) { d += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i]; } return na == 0 || nb == 0 ? 0 : d / Math.sqrt(na * nb); }
    /** ftsRank: 0-based position in the FTS result list, or -1 when the row wasn't an FTS hit. */
    static double hybrid(double cos, int ftsRank) { double f = ftsRank < 0 ? 0 : 1.0 / (1.0 + ftsRank); return W_VEC * Math.max(0, cos) + W_FTS * f; }
    static byte[] toBytes(float[] v) { ByteBuffer b = ByteBuffer.allocate(v.length * 4).order(ByteOrder.LITTLE_ENDIAN); for (float x : v) b.putFloat(x); return b.array(); }
    static float[] fromBytes(byte[] a) { if (a == null) return null; ByteBuffer b = ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN); float[] v = new float[a.length / 4]; for (int i = 0; i < v.length; i++) v[i] = b.getFloat(); return v; }
    /** Safe FTS MATCH expression: each word double-quoted, OR-joined (no operators from user text). Null when empty. */
    static String ftsQuery(String q) { List<String> t = tokens(q); if (t.isEmpty()) return null; StringBuilder b = new StringBuilder(); for (String w : t) { if (b.length() > 0) b.append(" OR "); b.append('"').append(w.replace("\"", "")).append('"'); } return b.toString(); }
    /** Attribution: only the three suite apps and worker bots ("bot:<name>") may own memory rows. */
    static boolean validSource(String app) { return app != null && (app.equals("com.sourceai.sevz") || app.equals("com.unfiltered.chat") || app.equals("com.sourcebots.app") || app.matches("bot:[A-Za-z0-9 _.-]{1,40}")); }
}
