package com.sourceai.sevz;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The wake word ("Sevz", "Hey Sev", "OK Sevs"...). ListenService strips it from what the background listener hears;
 *  v0.1.3: the in-app Talk and typed paths strip it the same way, so "Sevz, please draw a picture of a fox" reaches
 *  the brain as "please draw a picture of a fox". Plain Java so a JVM test can run it. */
final class Wake {
    private Wake() {}

    static final Pattern WAKE = Pattern.compile("^(?:hey |hi |ok |okay )?(?:sevz|sevs|sev's|seves|sevez|sev|sebs|sabes)\\b[\\s,.!?:;-]*(.*)$");

    /** Text without the leading wake word, original capitals kept. "" = only the name was said. null = no wake word. */
    static String strip(String text) {
        if (text == null) return null;
        String t = text.replace('\u2019', '\'').trim();
        String l = t.toLowerCase(Locale.US);
        Matcher m = WAKE.matcher(l);
        if (!m.find()) return null;
        // lower-casing never changes the length of ASCII text; if it did, fall back to the lower-cased remainder
        return l.length() == t.length() ? t.substring(m.start(1)).trim() : m.group(1).trim();
    }

    /** The same Heard without the wake word (alternatives too), or null if she did not say it. */
    static Heard without(Heard h) {
        String t = strip(h.text);
        if (t == null) return null;
        List<String> alts = new ArrayList<>();
        for (String a : h.alts) { String s = strip(a); alts.add(s == null || s.isEmpty() ? a : s); }
        return new Heard(t, alts, h.conf, h.voice);
    }
}
