package com.sourceai.sevz;

import java.util.ArrayList;
import java.util.List;

/**
 * v0.1.24 smooth voice helpers. Pure Java (unit-tested on the JVM, tests/r024).
 *  - clean(): text the way a person would say it: no markdown/emoji/URLs read aloud, line breaks become sentence breaks,
 *    "..." becomes one pause, bullet lists become a flowing sentence. Prevents the harsh stops and spelled-out symbols.
 *  - Android TTS defaults: the old Soft Low pitch 0.70 made Google's voice gravelly/robotic (pitch-shifting artefacts);
 *    0.90 pitch / 0.95 rate sounds natural and is still low and calm.
 *  - WAV/PCM helpers for the neural voice (Source Voice): parse, trim long silences, 6 ms fades at each join so
 *    sentences flow into one continuous stream with no clicks.
 */
final class VoiceText {
    private VoiceText() {}

    /** Soft Low defaults (v0.1.24). Old defaults were pitch 0.70 / rate 0.85. */
    static final float SOFT_PITCH = 0.90f, SOFT_RATE = 0.95f, OLD_SOFT_PITCH = 0.70f, OLD_SOFT_RATE = 0.85f;
    /** Lowest pitch allowed: below ~0.80 Google's engine starts to sound robotic. */
    static final float MIN_PITCH = 0.80f;
    /** ElevenLabs voice settings for a smooth, steady, natural read. */
    static final double EL_STABILITY = 0.55, EL_SIMILARITY = 0.80, EL_STYLE = 0.15;
    static final boolean EL_SPEAKER_BOOST = true;

    static String clean(String text) {
        if (text == null) return "";
        String s = text;
        s = s.replaceAll("\\x60{3}[\\s\\S]*?\\x60{3}", " ");                    // code blocks are not read aloud
        s = s.replaceAll("\\[(.*?)\\]\\((.*?)\\)", "$1");                       // [label](link) -> label
        s = s.replaceAll("https?://\\S+", "the link");
        s = s.replaceAll("(?m)^\\s*(?:[-*•▪◦]|\\d+[.)])\\s+", "");              // bullets / numbered list markers
        s = s.replaceAll("[*#\\x60_>|~]", "");
        s = s.replaceAll("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{FE0F}\\x{200D}\\x{2B50}\\x{2B06}\\x{2194}-\\x{21FF}]", "");   // emoji / symbols
        s = s.replaceAll("\\s*(?:\\.\\s*){3,}|…", ", ");                        // ellipsis: one soft pause
        s = s.replaceAll("\\s*[—–]\\s*", ", ");                                  // dashes: a breath, not a stop
        s = s.replaceAll("([^.!?:;,\\s])\\s*\\n+\\s*", "$1. ");                 // a line without punctuation ends a sentence
        s = s.replaceAll("\\s*\\n+\\s*", " ");
        s = s.replaceAll("\\s*,\\s*(,\\s*)+", ", ").replaceAll("\\s+([,.!?;:])", "$1").replaceAll("([.!?]){2,}", "$1");
        s = s.replaceAll("[ \\t]{2,}", " ").trim();
        s = s.replaceAll("^[,.;:\\s]+", "");
        return s;
    }

    /** Splits a reply into speakable chunks: whole sentences, short ones joined (>= minChars) so the voice keeps its flow. */
    static List<String> chunks(String text, int minChars, int maxChars) {
        List<String> out = new ArrayList<>();
        String s = clean(text);
        if (s.isEmpty()) return out;
        String[] parts = s.split("(?<=[.!?])\\s+");
        StringBuilder cur = new StringBuilder();
        for (String p : parts) {
            if (cur.length() > 0 && cur.length() + p.length() + 1 > maxChars) { out.add(cur.toString()); cur.setLength(0); }
            if (cur.length() > 0) cur.append(' ');
            cur.append(p);
            if (cur.length() >= minChars) { out.add(cur.toString()); cur.setLength(0); }
        }
        if (cur.length() > 0) {
            if (!out.isEmpty() && cur.length() < minChars / 2 && out.get(out.size() - 1).length() + cur.length() < maxChars) out.set(out.size() - 1, out.get(out.size() - 1) + " " + cur);
            else out.add(cur.toString());
        }
        return out;
    }

    /** Fast start: the first sentence alone (so the voice starts as soon as it is made), then flowing chunks. */
    static List<String> chunksFastStart(String text, int minChars, int maxChars) {
        List<String> out = new ArrayList<>();
        String s = clean(text);
        if (s.isEmpty()) return out;
        String[] two = s.split("(?<=[.!?])\\s+", 2);
        out.add(two[0]);
        if (two.length > 1) out.addAll(chunks(two[1], minChars, maxChars));
        return out;
    }

    /** Migration: her pitch/rate if she changed them, else the new smooth defaults. */
    static float migratePitch(float stored) { return Math.abs(stored - OLD_SOFT_PITCH) < 0.001f ? SOFT_PITCH : Math.max(MIN_PITCH, stored); }
    static float migrateRate(float stored) { return Math.abs(stored - OLD_SOFT_RATE) < 0.001f ? SOFT_RATE : stored; }

    // ---------------- WAV / PCM (16-bit little-endian) ----------------
    static final class Wav { final int rate, channels, bits, offset, length; Wav(int r, int c, int b, int o, int l) { rate = r; channels = c; bits = b; offset = o; length = l; } }

    static int le16(byte[] b, int i) { return (b[i] & 0xff) | (b[i + 1] & 0xff) << 8; }
    static int le32(byte[] b, int i) { return (b[i] & 0xff) | (b[i + 1] & 0xff) << 8 | (b[i + 2] & 0xff) << 16 | (b[i + 3] & 0xff) << 24; }

    /** Parses a PCM WAV; null if it isn't one. */
    static Wav parseWav(byte[] b) {
        if (b == null || b.length < 44 || b[0] != 'R' || b[1] != 'I' || b[2] != 'F' || b[3] != 'F' || b[8] != 'W' || b[9] != 'A' || b[10] != 'V' || b[11] != 'E') return null;
        int i = 12, rate = 0, ch = 0, bits = 0, fmt = 0;
        while (i + 8 <= b.length) {
            int id0 = b[i], id1 = b[i + 1], id2 = b[i + 2], id3 = b[i + 3]; int len = le32(b, i + 4);
            if (id0 == 'd' && id1 == 'a' && id2 == 't' && id3 == 'a') {
                if (fmt != 1 || bits != 16 || ch < 1 || rate <= 0) return null;
                int avail = b.length - i - 8;
                int l = len <= 0 || len > avail ? avail : len;           // streamed WAVs may carry 0 / 0xFFFFFFFF as the size
                l -= l % (2 * ch);
                return new Wav(rate, ch, bits, i + 8, l);
            }
            if (len < 0) return null;
            if (id0 == 'f' && id1 == 'm' && id2 == 't' && id3 == ' ' && i + 24 <= b.length) { fmt = le16(b, i + 8); ch = le16(b, i + 10); rate = le32(b, i + 12); bits = le16(b, i + 22); }
            i += 8 + len + (len & 1);
        }
        return null;
    }

    /** Copies the PCM, trims silence beyond keepMs at both ends, and fades the first/last fadeMs (no clicks at joins). */
    static byte[] smoothPcm(byte[] b, Wav w, int threshold, int keepMs, int fadeMs) {
        int frame = 2 * w.channels, frames = w.length / frame;
        int first = 0, last = frames - 1;
        while (first < frames && peak(b, w, first) < threshold) first++;
        while (last > first && peak(b, w, last) < threshold) last--;
        if (first >= frames) return new byte[0];
        int keep = w.rate * keepMs / 1000;
        first = Math.max(0, first - keep); last = Math.min(frames - 1, last + keep);
        int n = last - first + 1;
        byte[] out = new byte[n * frame];
        System.arraycopy(b, w.offset + first * frame, out, 0, out.length);
        int fade = Math.min(n / 2, w.rate * fadeMs / 1000);
        for (int f = 0; f < fade; f++) {
            float g = f / (float) fade;
            for (int c = 0; c < w.channels; c++) { scale(out, f * frame + c * 2, g); scale(out, (n - 1 - f) * frame + c * 2, g); }
        }
        return out;
    }

    private static int peak(byte[] b, Wav w, int f) {
        int m = 0;
        for (int c = 0; c < w.channels; c++) { int v = (short) le16(b, w.offset + f * 2 * w.channels + c * 2); m = Math.max(m, Math.abs(v)); }
        return m;
    }
    private static void scale(byte[] b, int i, float g) { int v = (short) le16(b, i); v = Math.round(v * g); b[i] = (byte) v; b[i + 1] = (byte) (v >> 8); }

    /** Silence (frames of zeros) for a natural gap between sentences. */
    static byte[] silence(int rate, int channels, int ms) { return new byte[rate * ms / 1000 * 2 * channels]; }
}
