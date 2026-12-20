package com.sourceai.sevz;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * v0.1.33: natural conversational flow + automatic Think Mode. Pure Java (unit-tested on the plain JVM).
 * Always on, zero setup: no toggle is needed for any of it.
 */
final class ConversationStyle {
    private ConversationStyle() {}

    /** How Sevz talks: warm, direct, continuous, with executive judgment. Added after OWNER RULES, never overriding them. */
    static final String FLOW =
            "HOW YOU TALK (conversation style):\n"
            + "- Talk like a sharp, grounded human companion in a real-time back-and-forth. Use natural contractions and plain spoken sentences.\n"
            + "- Never open with scripted, help-desk or robotic lines such as 'As an AI', 'Certainly!', 'Sure!', 'Of course!', 'How can I assist you today?' or 'I'd be happy to help'. Just answer.\n"
            + "- Match Kate's length and energy: a short question gets a short answer; don't lecture and don't dump bullet lists unless she asks for a list or steps.\n"
            + "- Stay continuous across turns: use the earlier turns of this conversation and what you remember about her, apply her corrections right away without arguing, and follow up naturally on open threads instead of starting fresh each message.\n"
            + "- Don't repeat yourself or re-introduce yourself; vary your wording.\n"
            + "- Executive judgment: reason through novel or complicated asks yourself and give a real answer or recommendation. Handle reversible steps cleanly; ask once, briefly, only before a consequential step (sending, paying, deleting, posting).\n"
            + "- Your replies are often spoken aloud: no markdown symbols, no bullet characters, no raw URLs in conversational replies.";

    /** Automatic Think Mode: deeper step-by-step reasoning when the ask needs it, without narrating the reasoning. */
    static final String THINK =
            "THINK MODE (automatic): when a request is complex, multi-part, ambiguous, a decision with tradeoffs, math, planning, code or anything where a mistake would matter, "
            + "think it through carefully step by step first: check the facts you have, the constraints Kate gave, edge cases, and whether your answer actually addresses what she asked. "
            + "Then give the clear conclusion in plain words. Keep the reasoning itself private unless she asks how you worked it out. Simple chat stays quick and light.";

    static String block() { return FLOW + "\n\n" + THINK; }

    private static final Pattern COMPLEX = Pattern.compile(
            "(?s).*(\\bwhy\\b|\\bhow (do|does|would|can|should)\\b|\\bcompare\\b|\\bversus\\b|\\bvs\\b|\\bpros and cons\\b|\\bplan\\b|\\bstrategy\\b|\\bdecide\\b|\\bshould i\\b|"
            + "\\bexplain\\b|\\banaly[sz]e\\b|\\bcalculate\\b|\\bstep by step\\b|\\btrade.?offs?\\b|\\bfigure out\\b|\\bthink (it )?through\\b|\\bdebug\\b|\\bcode\\b|\\bprove\\b|\\bestimate\\b|\\bwhich (one|is better)\\b).*");

    /** True when this turn deserves deeper reasoning (long, multi-question, or reasoning words). */
    static boolean needsDeepThought(String said) {
        if (said == null) return false;
        String s = said.toLowerCase(Locale.US).trim();
        if (s.split("\\s+").length >= 40) return true;
        int q = 0; for (int i = 0; i < s.length(); i++) if (s.charAt(i) == '?') q++;
        if (q >= 2) return true;
        return COMPLEX.matcher(s).matches();
    }

    static final String DEEP_HINT = "[Think Mode: this one deserves careful step-by-step reasoning before answering. Give Kate the clear conclusion in plain words.]";

    private static final Pattern OPENER = Pattern.compile(
            "(?is)^\\s*(?:(?:certainly|sure|of course|absolutely|great question|good question)\\s*[!,.]\\s*|(?:as an ai(?: language model)?|as a language model)[^.!?,]*[.!?,]?\\s*|how (?:can|may) i (?:assist|help) you(?: today)?\\s*[?!.]?\\s*|i(?:'d| would) be happy to help(?: you)?(?: with that)?\\s*[!,.]?\\s*)+");

    /** Removes scripted help-desk openers from the start of a reply. Never empties a reply. */
    static String naturalize(String reply) {
        if (reply == null) return null;
        String t = OPENER.matcher(reply).replaceFirst("");
        if (t.trim().isEmpty()) return reply;
        if (!t.equals(reply) && Character.isLowerCase(t.charAt(0)) && t.length() > 1)
            t = Character.toUpperCase(t.charAt(0)) + t.substring(1);
        return t;
    }
}
