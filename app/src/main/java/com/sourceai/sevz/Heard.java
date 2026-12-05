package com.sourceai.sevz;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What she said: the recognizer's best guess, its other guesses and its confidence (-1 = unknown / typed). */
final class Heard {
    final String text;
    final List<String> alts;
    final float conf;
    final boolean voice;
    Heard(String text, List<String> alts, float conf, boolean voice) {
        this.text = text == null ? "" : text.trim();
        this.alts = alts == null ? new ArrayList<>() : alts;
        this.conf = conf;
        this.voice = voice;
    }
    static Heard typed(String t) { return new Heard(t, null, -1, false); }

    /** Below this the recognizer is guessing; ask instead of acting. */
    static final float LOW_CONF = 0.4f;
    boolean lowConfidence() { return voice && conf >= 0 && conf < LOW_CONF; }

    /** Alternatives that really differ from the best guess (not just punctuation or case). */
    List<String> distinctAlts() {
        List<String> out = new ArrayList<>();
        String a = norm(text);
        for (String x : alts) { String n = norm(x); if (!n.isEmpty() && !n.equals(a) && !out.contains(x)) out.add(x); }
        return out;
    }
    static String norm(String s) { return s == null ? "" : s.toLowerCase(Locale.US).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim(); }

    // ---- clarifying question waiting for her answer (shared by the app and the background service) ----
    static volatile List<String> pending;      // options offered
    static volatile long pendingUntil;
    static void ask(List<String> options) { pending = options; pendingUntil = System.currentTimeMillis() + 30000; }
    static void clearPending() { pending = null; }

    /** If she is answering a clarifying question, returns what she meant; "" means "no, say it again"; null = not an answer. */
    static String answer(String said) {
        List<String> p = pending;
        if (p == null || System.currentTimeMillis() > pendingUntil) { pending = null; return null; }
        String s = norm(said);
        if (s.matches("(yes|yeah|yep|yup|right|correct|that's right|thats right|exactly|uh huh|sure)( .*)?")) { pending = null; return p.get(0); }
        if (s.matches("(no|nope|neither|wrong|not that)( .*)?")) { pending = null; return ""; }
        if (s.matches(".*\\b(first|the first one|number one)\\b.*")) { pending = null; return p.get(0); }
        if (p.size() > 1 && s.matches(".*\\b(second|the other|other one|number two)\\b.*")) { pending = null; return p.get(1); }
        String best = null; double bs = 0;
        for (String o : p) { double sc = Fuzzy.sim(s, norm(o)); if (sc > bs) { bs = sc; best = o; } }
        // she may answer with just the differing word ("clock")
        for (String o : p) if (!s.isEmpty() && norm(o).contains(s)) { pending = null; return o; }
        if (best != null && bs >= 0.7) { pending = null; return best; }
        pending = null;   // a new request: drop the question
        return null;
    }
}
