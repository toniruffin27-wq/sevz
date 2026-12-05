package com.sourceai.sevz;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * v0.1.12: pure rules for Sev's long-term memory (no Android classes, so a plain JVM test runs them).
 * Ranking is simple keyword overlap; the block sent with each request stays inside a small token budget
 * (~300 tokens, estimated at 4 characters per token) so the existing 2048-token fit logic is untouched.
 */
public final class MemoryRank {
    private MemoryRank() {}

    public static final int BUDGET_TOKENS = 300;
    public static final int MAX_ITEMS = 5;
    public static final int MAX_LEN = 500;
    public static final String HEAD = "[What Sev remembers about Kate (her saved notes):]\n";

    public static final class Item {
        public final String id, text; public final long at;
        public Item(String id, String text, long at) { this.id = id; this.text = text; this.at = at; }
    }

    static int tokens(String s) { return s == null ? 0 : (s.length() + 3) / 4; }

    private static final Set<String> STOP = new HashSet<>(Arrays.asList(
            "the", "and", "for", "are", "but", "not", "you", "your", "all", "any", "can", "had", "her", "was", "one", "our", "out",
            "has", "him", "his", "how", "its", "may", "new", "now", "see", "two", "who", "did", "get", "let", "say", "she", "too",
            "use", "what", "when", "where", "which", "with", "that", "this", "than", "then", "them", "they", "there", "their",
            "have", "from", "will", "would", "could", "should", "about", "into", "just", "like", "some", "does", "been", "were",
            "kate", "sev", "sevz", "please", "tell", "know", "want", "need", "make", "much", "very", "also", "here", "more", "only"));

    static Set<String> words(String s) {
        Set<String> out = new HashSet<>();
        if (s == null) return out;
        for (String w : s.toLowerCase(Locale.US).split("[^a-z0-9]+")) {
            if (w.length() < 3 || STOP.contains(w)) continue;
            if (w.length() > 3 && w.endsWith("s") && !w.endsWith("ss")) w = w.substring(0, w.length() - 1);   // dogs -> dog
            out.add(w);
        }
        return out;
    }

    static int score(Set<String> q, String text) { int n = 0; for (String w : words(text)) if (q.contains(w)) n++; return n; }

    /** The most relevant few memories (overlap > 0), best first; ties go to the newer one; stops at the token budget. */
    public static List<Item> pick(List<Item> all, String query, int budgetTokens, int maxItems) {
        final Set<String> q = words(query);
        List<Item> out = new ArrayList<>();
        if (q.isEmpty() || all == null) return out;
        List<Item> scored = new ArrayList<>();
        final java.util.Map<Item, Integer> sc = new java.util.HashMap<>();
        for (Item it : all) { int s = score(q, it.text); if (s > 0) { sc.put(it, s); scored.add(it); } }
        java.util.Collections.sort(scored, (a, b) -> sc.get(b) != sc.get(a).intValue() ? sc.get(b) - sc.get(a) : Long.compare(b.at, a.at));
        int used = tokens(HEAD);
        for (Item it : scored) {
            if (out.size() >= maxItems) break;
            int t = tokens("- " + it.text + "\n");
            if (used + t > budgetTokens) continue;   // a long one may not fit; a shorter, lower one still can
            out.add(it); used += t;
        }
        return out;
    }

    /** The text block for Sev, or "" when nothing is relevant. Always within budgetTokens. */
    public static String block(List<Item> all, String query, int budgetTokens) {
        List<Item> p = pick(all, query, budgetTokens, MAX_ITEMS);
        if (p.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(HEAD);
        for (Item it : p) sb.append("- ").append(it.text).append('\n');
        return sb.toString();
    }

    private static final Pattern SECRET_WORD = Pattern.compile(
            "\\b(pass ?words?|passwd|pass ?codes?|pass ?phrases?|pins?|pin numbers?|cvv|cvc|security codes?|verification codes?|one[- ]time codes?|otp|2fa|"
            + "(door|gate|alarm|access|garage|safe|lock|bank|atm|unlock|backup|recovery) codes?|card numbers?|credit card numbers?|account numbers?|routing numbers?|ssn|social security numbers?|private key|seed phrase)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LONG_DIGITS = Pattern.compile("(\\d[ -]?){6,}");   // card numbers, codes, account numbers
    private static final Pattern SHORT_DIGITS = Pattern.compile("\\b\\d{4,5}\\b");
    private static final Pattern YEAR = Pattern.compile("\\b(19|20)\\d\\d\\b");
    private static final Pattern MIXED_TOKEN = Pattern.compile("\\b(?=\\S*[A-Za-z])(?=\\S*\\d)\\S{8,}\\b");   // e.g. Xk9#pq2Lm

    /** True when the text looks like a password, PIN, code or card number: such text is never saved. */
    public static boolean looksSecret(String s) {
        if (s == null) return false;
        if (SECRET_WORD.matcher(s).find()) return true;
        if (LONG_DIGITS.matcher(s).find()) return true;
        if (MIXED_TOKEN.matcher(s).find()) return true;
        String noYears = YEAR.matcher(s).replaceAll(" ");
        return SHORT_DIGITS.matcher(noYears).find();
    }

    /** Cleans text before saving; null when empty or secret-looking. */
    public static String clean(String s) {
        if (s == null) return null;
        s = s.trim().replaceAll("\\s+", " ");
        if (s.isEmpty() || looksSecret(s)) return null;
        return s.length() > MAX_LEN ? s.substring(0, MAX_LEN) : s;
    }
}
