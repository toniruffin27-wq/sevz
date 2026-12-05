package com.sourceai.sevz;

/** Small string similarity helpers for misheard words (0..1, 1 = same). */
final class Fuzzy {
    private Fuzzy() {}
    static int lev(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }
    static double sim(String a, String b) {
        if (a == null || b == null) return 0;
        a = a.replace(" ", ""); b = b.replace(" ", "");
        if (a.isEmpty() || b.isEmpty()) return 0;
        if (a.equals(b)) return 1;
        return 1.0 - (double) lev(a, b) / Math.max(a.length(), b.length());
    }
}
