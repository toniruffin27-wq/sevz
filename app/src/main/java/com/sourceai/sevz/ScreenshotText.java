package com.sourceai.sevz;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** v0.1.11: pure text rules for screenshot reading (no Android classes, so a plain JVM test can run them). */
final class ScreenshotText {
    private ScreenshotText() {}

    static final String LABEL = "Read the text in your screenshot";
    static final String NOTE = "I read only the words, so I can't see pictures, colors or layout.";
    static final String NO_TEXT = "I couldn't find any readable text in that picture. I can only read words, not see pictures or layout, "
            + "so tell me in a few words what is wrong and I'll help from that.";
    static final int MAX_CHARS = 8000, MIN_LETTERS = 8;

    static int letters(String s) {
        int n = 0;
        if (s != null) for (int i = 0; i < s.length(); i++) if (Character.isLetterOrDigit(s.charAt(i))) n++;
        return n;
    }

    static boolean enough(String text) { return letters(text) >= MIN_LETTERS; }

    /** Tidies recognized text: control characters out, blank lines out, long lines cut, whole text capped (start + end kept). */
    static String clean(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String line : raw.replaceAll("[\\x00-\\x08\\x0b-\\x1f\\x7f]", " ").split("\n")) {
            String t = line.replaceAll("[ \\t]+", " ").trim();
            if (t.isEmpty() || letters(t) == 0) continue;
            if (t.length() > 300) t = t.substring(0, 300);
            sb.append(t).append('\n');
        }
        String out = sb.toString().trim();
        if (out.length() > MAX_CHARS) {
            int head = (int) (MAX_CHARS * 0.55);
            out = out.substring(0, head).trim() + "\n[...]\n" + out.substring(out.length() - (MAX_CHARS - head - 7)).trim();
        }
        return out;
    }

    private static final Pattern SAMSUNG = Pattern.compile("^Screenshot_\\d{8}[-_]\\d{6}[-_](.+?)(?:\\.\\w+)?$", Pattern.CASE_INSENSITIVE);

    /** Samsung names screenshots Screenshot_20261205_134501_Chrome.jpg: the last part is the app. "" if not that pattern. */
    static String nameHint(String displayName) {
        if (displayName == null) return "";
        Matcher m = SAMSUNG.matcher(displayName.trim());
        if (!m.find()) return "";
        String h = m.group(1).replace('_', ' ').replace('-', ' ').trim();
        return h.length() > 60 ? h.substring(0, 60) : h;
    }

    /** "com.android.chrome" -> "chrome" when no app label is available. */
    static String packageHint(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "";
        String last = pkg.substring(pkg.lastIndexOf('.') + 1).toLowerCase(Locale.US);
        return last.length() > 40 ? last.substring(0, 40) : last;
    }
}
