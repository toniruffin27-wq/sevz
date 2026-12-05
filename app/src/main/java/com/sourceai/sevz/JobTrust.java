package com.sourceai.sevz;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * v0.1.12: who may make Sev start a job by itself (pure rules; no Android classes, so a plain JVM test runs them).
 * Only Great Source AI and SourceBots, identified by Android as the caller AND signed with their known certificate,
 * AND allowed once by Kate. Anything else lands as a draft that waits for her Send.
 */
public final class JobTrust {
    private JobTrust() {}

    public static final String ACTION = "com.sourceai.sevz.action.SEND_TO_SEV";
    public static final Map<String, String> TRUSTED = new HashMap<>();
    static {
        TRUSTED.put("com.unfiltered.chat", "74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683");   // Great Source AI
        TRUSTED.put("com.sourcebots.app", "f449f737e0f64ec420e78c5b722640538e6855b3f8656b5958669f987cefcc18");   // SourceBots
    }
    public static final int MAX_TEXT = 4000;

    public enum Result { DRAFT, ASK, START }

    public static String label(String pkg) {
        if ("com.unfiltered.chat".equals(pkg)) return "Great Source AI";
        if ("com.sourcebots.app".equals(pkg)) return "SourceBots";
        return "another app";
    }

    /** The certificate Sevz expects for this caller, or null when the caller is not on the list. */
    public static String expectedCert(String pkg) { return pkg == null ? null : TRUSTED.get(pkg); }

    /**
     * @param callerPkg  package Android reports as the caller (null when Android doesn't say)
     * @param certOk     PackageManager confirmed callerPkg is signed with expectedCert(callerPkg)
     * @param start      the caller asked Sev to start right away
     * @param allowed    Kate already said yes once for this caller (null = never asked, false = said no)
     */
    public static Result decide(String callerPkg, boolean certOk, boolean start, Boolean allowed) {
        if (!start || expectedCert(callerPkg) == null || !certOk) return Result.DRAFT;
        if (allowed == null) return Result.ASK;
        return allowed ? Result.START : Result.DRAFT;
    }

    public static String hex(byte[] d) { StringBuilder sb = new StringBuilder(); for (byte x : d) sb.append(String.format(Locale.US, "%02x", x)); return sb.toString(); }

    public static byte[] unhex(String h) {
        byte[] b = new byte[h.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16);
        return b;
    }

    public static String cleanText(String t) {
        if (t == null) return "";
        t = t.trim();
        return t.length() > MAX_TEXT ? t.substring(0, MAX_TEXT) : t;
    }
}
