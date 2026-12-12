package com.sourceai.sevz;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Code-level gates (v0.1.1-r2), on top of the OWNER RULES prompt layer:
 *  A OBEY   – her orders go to the command router first (LocalCommands, in code); if the model refuses an order it is
 *             retried once with the order restated; a second refusal is reported plainly with what code can do.
 *  B HONEST – Honesty.check: no action claim without a matching successful tool result.
 *  C FACTS  – factual claims (numbers, prices, dates, news) not backed by a tool/file/web result in this turn get an
 *             "Unverified — from the model's memory" label and are spoken with "I haven't verified this".
 */
final class Gates {
    private Gates() {}

    static final String UNVERIFIED_LABEL = "⚠ Unverified — from the model's memory";

    private static final Pattern ORDER = Pattern.compile("^(open|launch|start|close|set|turn|switch|text|send|email|message|call|play|pause|stop|remind|schedule|add|create|make|delete|remove|move|rename|organize|find|search|look up|show|go|take|book|order|buy|pay|read|write|draft|reply|tap|click|scroll|type|enable|disable|mute|unmute|raise|lower|increase|decrease|put|change|do|tell|give|list|check|save|copy|share|download|install|clear|sign|log)\\b");

    /** Is this an order (imperative) rather than a question or chat? */
    static boolean isOrder(String said) {
        String s = LocalCommands.normalize(said);
        return ORDER.matcher(s).find() && !s.endsWith("?");
    }

    private static final Pattern REFUSAL = Pattern.compile("(?s).*\\b(i can(?:no|')t (?:help|assist|do|comply|fulfil|fulfill|support)|i(?:'m| am) (?:not able|unable) to (?:help|assist|do|comply)|i won'?t (?:do|help)|i(?:'m| am) sorry,? but i can(?:no|')t|as an ai\\b|i(?:'d| would) rather not|against my (?:guidelines|policy|principles)|i(?:'m| am) not (?:allowed|permitted) to|i must decline|i can(?:no|')t comply)\\b.*");

    /** A refusal/deflection (not an honest technical limit like "not switched on in this version"). */
    static boolean isRefusal(String reply) {
        if (reply == null) return false;
        String l = reply.toLowerCase(Locale.US).replace('’', '\'');
        if (l.contains("switched on") || l.contains("this version") || l.contains("permission") || l.contains("isn't installed") || l.contains("no app")) return false;
        return REFUSAL.matcher(l).matches();
    }

    static String restated(String said) {
        return "This is Kate's direct order (OWNER RULE 1): \"" + said + "\". Carry it out now with your tools. If it truly can't be done on this phone, "
                + "give the concrete technical reason in one sentence (for example a missing tool or permission) — don't refuse or deflect.";
    }

    static String codeCanDo() {
        return "The model refused; here's what I can do in code: open any installed app, flashlight on or off, battery and device info, "
                + "set an alarm or a timer, remind you in N minutes, open Battery saver settings, switch my voice"
                + (Tools.hidden("send_sms") ? ", and open a text or email draft for you to send." : ", send texts and emails with your approval code.");
    }

    // ---------------- C: facts ----------------
    private static final Set<String> FACT_TOOLS = new HashSet<>(java.util.Arrays.asList(
            "read_file", "summarize_document", "list_files", "read_screen", "read_notifications", "read_clipboard", "search_contacts", "device_info", "router", "list_logins", "draw_image", "make_clip", "search_images", "fetch_image", "search_web"));   // v0.1.24: web pictures / web results
    /** v0.1.4: links, folder paths and file names are not factual claims: their digits (dates in "sev-20261129-133932-….jpg",
     *  ports in "127.0.0.1:8090") are removed before the number check. */
    private static final Pattern PATHISH = Pattern.compile(
            "\\b(?:https?|wss?|file|content)://\\S+"                                            // links
            + "|(?:~|\\.{1,2})?(?:/[\\w.\\-%+@]+)+/?"                                          // /storage/emulated/0/Download/Sev/…, ~/sev/…
            + "|\\b[\\w.\\-]+\\.(?:jpe?g|png|webp|gif|bmp|heic|mp4|webm|mkv|mov|3gp|m4v|txt|pdf|json|md|zip|apk|log|py|sh|wav|mp3|m4a|ogg|csv|docx?|xlsx?|pptx?)\\b");

    static String withoutPaths(String l) { return l == null ? "" : PATHISH.matcher(l).replaceAll(" "); }
    private static final Pattern NUM = Pattern.compile("\\$?\\d[\\d,]*(?:\\.\\d+)?%?");
    private static final Pattern DATEWORD = Pattern.compile("\\b(january|february|march|april|june|july|august|september|october|november|december|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b");
    private static final Pattern NEWS = Pattern.compile("\\b(news|headline|stock|share price|price of|costs?|population|president|prime minister|ceo|founded|released|announced|according to|statistics|percent|balance|score|won the|died|born in|record)\\b");

    /** Returns the reason the reply makes unverified factual claims, or null if it doesn't (or a tool backed it). */
    static String unverifiedReason(String reply, String said, List<Honesty.Action> acts) {
        if (reply == null || reply.trim().isEmpty() || reply.trim().endsWith("?") && reply.length() < 140) return null;
        for (Honesty.Action a : acts) if (a.ok && FACT_TOOLS.contains(a.tool)) return null;   // backed by something read on the phone (or a picture made) this turn
        String l = withoutPaths(reply.toLowerCase(Locale.US)), u = said == null ? "" : said.toLowerCase(Locale.US);
        Matcher m = NUM.matcher(l);
        while (m.find()) {
            String n = m.group();
            if (u.contains(n.replace("$", "").replace("%", ""))) continue;              // she said that number herself
            if (n.matches("\\d") && !l.contains("$")) continue;                         // "1 thing", "2 options"
            return "number \"" + n + "\"";
        }
        Matcher d = DATEWORD.matcher(l);
        while (d.find()) if (!u.contains(d.group())) return "date \"" + d.group() + "\"";
        Matcher w = NEWS.matcher(l);
        if (w.find() && !u.contains(w.group())) return "\"" + w.group() + "\"";
        return null;
    }

    static String labelUnverified(String reply) { return UNVERIFIED_LABEL + "\nI haven't verified this. " + reply; }

    /** What should be spoken: the label line is shown, not read out (the spoken text starts with "I haven't verified this"). */
    static String forSpeech(String t) { return t == null ? "" : t.startsWith(UNVERIFIED_LABEL) ? t.substring(UNVERIFIED_LABEL.length()).trim() : t; }
}
