package com.sourceai.sevz;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sevz's bundled manual (assets/Sevz-Manual-TabS11.md). r5: the complete manual, all 22 sections verbatim (only
 * Jarvis renamed Sevz and the two host-line swaps), plus the marked Sevz app appendix. Loaded whole, never truncated. The brain consults it in full: nothing is cut. Whole sections are handed to the model; the complete
 * text is handed over when she asks for the whole manual. The section list goes into every online system prompt.
 */
final class Manual {
    private Manual() {}

    static final String ASSET = "Sevz-Manual-TabS11.md";
    private static String text;

    static final class Sec { final String id, title, body; Sec(String i, String t, String b) { id = i; title = t; body = b; } }

    private static final Pattern HEAD = Pattern.compile("^(\\d{1,2})\\. ([A-Z][A-Z0-9 :&/-]{3,}.*)$");

    static synchronized String full(Context c) {
        if (text == null) {
            try (InputStream in = c.getAssets().open(ASSET)) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] b = new byte[16384]; int n;
                while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                text = new String(bo.toByteArray(), StandardCharsets.UTF_8);
            } catch (Exception e) { text = ""; }
        }
        return text;
    }

    static synchronized List<Sec> sections(Context c) {
        List<Sec> out = new ArrayList<>();
        String t = full(c);
        if (t.isEmpty()) return out;
        String[] lines = t.split("\n", -1);
        String id = "title", title = "Title"; StringBuilder cur = new StringBuilder();
        for (int li = 0; li < lines.length; li++) {
            String ln = lines[li];
            if (li == lines.length - 1 && ln.isEmpty()) break;   // text ends with '\n': no extra empty line
            Matcher m = HEAD.matcher(ln);
            String nid = null, ntitle = null;
            if (m.matches()) { nid = m.group(1); ntitle = ln; }
            else if (ln.equals("REALITY CHECK")) { nid = "reality"; ntitle = ln; }
            else if (ln.startsWith("APPENDIX — ")) { nid = "appendix"; ntitle = ln; }
            if (nid != null) {
                out.add(new Sec(id, title, cur.toString()));
                id = nid; title = ntitle; cur.setLength(0);
            }
            cur.append(ln).append('\n');
        }
        out.add(new Sec(id, title, cur.toString()));
        return out;
    }

    /** Section titles only (goes into the online system prompt). */
    static String toc(Context c) {
        StringBuilder sb = new StringBuilder();
        for (Sec s : sections(c)) if (!s.id.equals("title")) sb.append("- [").append(s.id).append("] ").append(s.title).append('\n');
        return sb.toString();
    }

    private static final Pattern MANUAL_Q = Pattern.compile(
            "\\b(manual|termux|proot|tab ?s11|bootstrap|prerequisites?|section \\d+|f-droid|developer options|usb debugging|wireless debugging|"
            + "battery optimi[sz]ation|background activity|sevz-start)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WHOLE = Pattern.compile("\\b(whole|entire|full|complete|all of (the|your))\\b.*\\bmanual\\b|\\bmanual\\b.*\\b(in full|word for word|verbatim)\\b", Pattern.CASE_INSENSITIVE);

    static boolean wantsWhole(String q) { return q != null && WHOLE.matcher(q).find(); }
    static boolean relevant(String q) { return q != null && MANUAL_Q.matcher(q).find(); }

    /** Whole sections that best match the question (never cut), up to about budget characters (always at least one). */
    static String retrieve(Context c, String q, int budget) {
        List<Sec> ss = sections(c);
        if (ss.isEmpty() || q == null) return "";
        Matcher sm = Pattern.compile("\\bsection (\\d{1,2})\\b", Pattern.CASE_INSENSITIVE).matcher(q);
        List<Sec> pick = new ArrayList<>();
        while (sm.find()) for (Sec s : ss) if (s.id.equals(sm.group(1)) && !pick.contains(s)) pick.add(s);
        String[] words = q.toLowerCase(Locale.US).replaceAll("[^a-z0-9.+_/ -]", " ").split("\\s+");
        final double[] score = new double[ss.size()];
        for (int i = 0; i < ss.size(); i++) {
            String body = ss.get(i).body.toLowerCase(Locale.US), title = ss.get(i).title.toLowerCase(Locale.US);
            for (String w : words) {
                if (w.length() < 3 || STOP.contains(w)) continue;
                if (title.contains(w)) score[i] += 5;
                int k = 0, from = 0; while ((from = body.indexOf(w, from)) >= 0 && k < 20) { k++; from += w.length(); }
                score[i] += Math.min(k, 10);
            }
        }
        Integer[] idx = new Integer[ss.size()]; for (int i = 0; i < idx.length; i++) idx[i] = i;
        java.util.Arrays.sort(idx, (a, b) -> Double.compare(score[b], score[a]));
        int used = 0; for (Sec s : pick) used += s.body.length();
        for (Integer i : idx) {
            if (score[i] <= 0 || pick.contains(ss.get(i))) continue;
            if (!pick.isEmpty() && used + ss.get(i).body.length() > budget) break;
            pick.add(ss.get(i)); used += ss.get(i).body.length();
            if (pick.size() >= 4) break;
        }
        StringBuilder sb = new StringBuilder();
        for (Sec s : pick) sb.append("----- [section ").append(s.id).append("] -----\n").append(s.body).append('\n');
        return sb.toString();
    }

    private static final java.util.Set<String> STOP = new java.util.HashSet<>(java.util.Arrays.asList(
            "the", "and", "for", "what", "how", "does", "you", "your", "with", "this", "that", "are", "can", "about", "sevz", "manual", "say", "tell", "from", "into", "which", "where", "when", "why", "who"));

    /** read_manual tool: "toc", "full", a section id ("7", "reality", "appendix"), or search words. Always whole text, never cut. */
    static String read(Context c, String part) {
        String t = full(c);
        if (t.isEmpty()) return "The manual asset could not be read.";
        String p = part == null ? "" : part.trim().toLowerCase(Locale.US);
        if (p.isEmpty() || p.equals("toc") || p.equals("contents")) return "SEVZ MANUAL (" + t.length() + " characters). Sections:\n" + toc(c);
        if (p.equals("full") || p.equals("all") || p.equals("whole")) return t;
        String id = p.replaceFirst("^section\\s*", "");
        for (Sec s : sections(c)) if (s.id.equals(id)) return s.body;
        String r = retrieve(c, part, 12000);
        return r.isEmpty() ? "No section of the manual matches \"" + part + "\". Sections:\n" + toc(c) : r;
    }
}
