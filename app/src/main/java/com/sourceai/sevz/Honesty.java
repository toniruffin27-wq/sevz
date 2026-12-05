package com.sourceai.sevz;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Honesty guard (v0.1.1-r2). Sevz may only say an action happened if a tool in this turn returned success.
 * Any reply that claims an action without a matching successful tool result is rewritten into a plain statement.
 */
final class Honesty {
    private Honesty() {}

    static final class Action {
        final String tool, result; final boolean ok;
        Action(String tool, String result) { this.tool = tool; this.result = result == null ? "" : result; this.ok = succeeded(tool, this.result); }
    }

    static final String NOT_ON = "NOT_SWITCHED_ON";

    /** Did this tool result mean the action really happened? */
    static boolean succeeded(String tool, String r) {
        String l = r.toLowerCase(Locale.US);
        if (r.startsWith("No ") || r.contains(" has no ") || r.startsWith("She declined") || r.startsWith(NOT_ON) || r.startsWith("Error") || r.startsWith("Unknown tool") || r.startsWith("Android refused") || r.startsWith("STOPPED")) return false;
        return !l.matches("(?s).*(isn't granted|isn't installed|no app called|couldn't|could not|can't|cannot|refused|failed|not available|isn't available|cancelled|canceled|declined|denied|blocked|not allowed|wasn't|isn't switched on|not found|no such).*");
    }

    // which tools can back which claim
    private static final String[][] CLAIMS = {
            // claim regex (on the lowercased reply), tools that prove it ("*" = any successful action tool)
            {"\\b((?:i(?:'ve| have)?(?: just| now)?|and|also) (?:sent|texted|emailed|messaged|replied)|(?:message|text|email|reply|sms)(?: has been| was|'s| is)? sent|sent (?:it|the (?:message|text|email))|(?:has|have) been sent)\\b", "send_sms,send_email,send_message"},
            {"\\b((?:i(?:'ve| have)?(?: just| now)?|and|also) (?:ordered|bought|purchased|paid|booked|placed (?:the|your|an) order|checked out)|(?:order|payment|booking)(?: has been| was|'s| is)? (?:placed|made|confirmed|complete)|(?:pizza|food|order) is on (?:its|the) way)\\b", "checkout_checkpoint"},
            {"\\b((?:i(?:'ve| have)?(?: just| now)?|and|also) (?:tapped|clicked|pressed|liked|typed|scrolled|swiped|filled|logged (?:you )?in|signed (?:you )?in)|(?:tapped|clicked|pressed|liked) (?:it|the|that))\\b", "tap,type_text,scroll,back,home"},
            {"\\b((?:i(?:'ve| have)?(?: just| now)?|and|also) (?:called|dialed|rang|phoned))\\b", "none_call"},
            {"\\b(i(?:'ve| have)?(?: just| now)? (?:set|scheduled|created|added)(?: (?:up|you))? (?:an?|the|your)? ?(?:alarm|timer|reminder|event|appointment|meeting)|(?:alarm|timer|reminder|event)(?: has been| is| was|'s) (?:set|scheduled|created|added))\\b", "set_alarm,set_timer,set_reminder,create_calendar_event"},
            {"\\b((?:i(?:'ve| have)?(?: just| now)?|and|also) (?:deleted|removed|trashed|moved|renamed|organized|cleaned up|cleared|wiped)|(?:files?|folder|photos?)(?: have| has)? been (?:deleted|moved|trashed|renamed))\\b", "delete_file,move_file,rename_file,create_folder"},
            {"\\b(i(?:'ve| have)?(?: just| now)? (?:turned|switched) (?:on|off)|(?:is|are) now (?:on|off)|(?:flashlight|torch|wi-?fi|bluetooth|volume|brightness)(?: is| has been)? (?:on|off|up|down|turned|set))\\b", "flashlight"},
            {"\\b(now playing|is (?:now )?playing|i(?:'ve| have)?(?: just| now)? (?:started|put on|queued) (?:the |your |some )?(?:music|song|playlist|video|podcast))\\b", "none_media"},
            {"\\b(i(?:'ve| have)?(?: just| now)? (?:opened|launched|started|pulled up|brought up)|(?:opened|launched) (?:it|the|your|[a-z]+ for you))\\b", "*"},
            {"^\\s*(done|all done|all set|sent|ordered|opened|finished|taken care of)\\b|\\b(i(?:'ve| have) (?:done|finished|completed|taken care of|handled) (?:it|that|this|everything))\\b", "*"},
    };

    /** Tools that don't change anything on the phone (reading never proves an action). */
    private static boolean readOnly(String t) {
        return t.startsWith("read_") || t.startsWith("list_") || t.startsWith("search_") || t.equals("device_info") || t.equals("wait") || t.equals("summarize_document") || t.equals("router");
    }

    /** Returns the reply unchanged if every claim in it is backed by a successful tool call; otherwise an honest rewrite. */
    static String check(String reply, List<Action> acts) {
        if (reply == null) return null;
        String low = reply.toLowerCase(Locale.US).replace('’', '\'');
        List<String> unbacked = new ArrayList<>();
        for (String[] c : CLAIMS) {
            Matcher m = Pattern.compile(c[0]).matcher(low);
            if (!m.find()) continue;
            if (negated(low, m.start())) continue;
            if (!backed(c[1], acts)) unbacked.add(c[1]);
        }
        if (unbacked.isEmpty()) return reply;
        S.t("honesty: rewrote a reply claiming an action without a successful tool result: " + Vault.mask(reply).replace('\n', ' '));
        return honest(unbacked, acts);
    }

    private static boolean negated(String low, int at) {
        String before = low.substring(Math.max(0, at - 30), at);
        return before.matches("(?s).*\\b(not|never|didn't|did not|haven't|have not|couldn't|can't|cannot|won't|wasn't|isn't|unable to|if|once|when|before|after|should|would|could|will|can|to)\\s*$");
    }

    private static boolean backed(String tools, List<Action> acts) {
        for (Action a : acts) {
            if (!a.ok || readOnly(a.tool) || a.tool.startsWith("draft_")) continue;
            if (tools.equals("*")) return true;
            for (String t : tools.split(",")) if (a.tool.equals(t)) return true;
        }
        return false;
    }

    private static String honest(List<String> unbacked, List<Action> acts) {
        StringBuilder sb = new StringBuilder();
        Action notOn = null, failed = null, draft = null;
        for (Action a : acts) {
            if (a.result.startsWith(NOT_ON)) notOn = a;
            else if (!a.ok && !readOnly(a.tool)) failed = a;
            else if (a.ok && a.tool.startsWith("draft_")) draft = a;
        }
        if (notOn != null) sb.append("I didn't do that, Kate: ").append(feature(notOn.tool)).append(" isn't switched on in this version of Sevz.");
        else if (failed != null) sb.append("That didn't work, Kate: ").append(shortRes(failed.result));
        else {
            String what = unbacked.get(0);
            String f = what.contains("send_") ? "sending messages" : what.contains("checkout") ? "ordering and paying" : what.contains("tap") ? "tapping and typing in other apps" : what.contains("none_call") ? "phone calls" : what.contains("none_media") ? "playing media" : null;
            if (f != null && (what.startsWith("none_") || !featureOn(what))) sb.append("I can't do that yet, Kate: ").append(f).append(" isn't switched on in this version of Sevz.");
            else sb.append("I can't do that yet, Kate. I didn't actually do it, so nothing has changed.");
        }
        if (draft != null) sb.append(" I did open a draft for you to check and send yourself.");
        List<String> did = new ArrayList<>();
        for (Action a : acts) if (a.ok && !readOnly(a.tool) && !a.tool.startsWith("draft_")) did.add(shortRes(a.result));
        if (!did.isEmpty()) sb.append(" What did happen: ").append(android.text.TextUtils.join(" ", did));
        return sb.toString();
    }

    private static boolean featureOn(String tools) {
        for (String t : tools.split(",")) if (!t.startsWith("none_") && !Tools.hidden(t)) return true;
        return false;
    }

    static String feature(String tool) {
        switch (tool) {
            case "read_screen": case "tap": case "type_text": case "scroll": case "back": case "home": return "Controlling other apps (Sevz hands)";
            case "list_logins": return "Saved logins";
            case "get_2fa_code": return "Reading 2FA codes";
            case "checkout_checkpoint": case "request_approval": return "Ordering and paying";
            case "send_message": return "Sending in chat apps";
            case "send_sms": case "send_email": return "Sending texts and emails";
            case "set_voice": return "Changing the voice by tool";
            case "router": return "Router access";
            default: return "That feature (" + tool + ")";
        }
    }

    static String shortRes(String r) { String s = r.replace('\n', ' ').trim(); return s.length() > 160 ? s.substring(0, 160) + "…" : s; }

    /** Line for the system prompt: what is NOT switched on in this build. */
    static String offList() {
        List<String> off = new ArrayList<>();
        if (Tools.hidden("tap")) off.add("controlling other apps (tapping, typing, scrolling, reading their screens)");
        if (Tools.hidden("send_sms")) off.add("sending texts or emails (you can only open a draft she sends herself)");
        if (Tools.hidden("send_message")) off.add("sending in chat apps like WhatsApp");
        if (Tools.hidden("checkout_checkpoint")) off.add("ordering, buying, booking or paying for anything");
        if (Tools.hidden("list_logins")) off.add("using saved logins");
        if (!S.on(S.V_JOBS)) off.add("saved jobs");
        if (Tools.hidden("router")) off.add("router access");
        off.add("placing phone calls"); off.add("playing music or videos");
        return android.text.TextUtils.join("; ", off);
    }
}
