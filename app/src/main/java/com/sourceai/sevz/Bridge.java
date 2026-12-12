package com.sourceai.sevz;

import android.content.Context;
import android.content.Intent;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.1.20: "hey Sevz, tell the SourceBots to ..." / "tell Great Source to ..." goes straight to that app.
 * Her request is the confirmation: no extra prompt here. The receiving app still runs its own caller checks.
 */
public final class Bridge {
    private Bridge() {}

    public static final String SB_PKG = "com.sourcebots.app", SB_ACTION = "com.sourcebots.action.SEND_TO_BOT";
    public static final String GS_PKG = "com.unfiltered.chat", GS_ACTION = "com.unfiltered.chat.action.SEND_TO_GSAI";

    private static final Pattern TELL = Pattern.compile(
            "^\\s*(hey\\s+)?(sevz?|sev)?[\\s,:-]*(please\\s+)?(tell|ask|have)\\s+(the\\s+)?(source\\s*bots?|great\\s*source(\\s*ai)?|gsai)"
            + "(\\s+(bot\\s+)?(named\\s+)?([A-Za-z][\\w-]*))??\\s*(to|that)\\s+(.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** {targetPkg, text} or null when this isn't a "tell the SourceBots / Great Source to ..." request. */
    public static String[] parse(String said) {
        if (said == null) return null;
        Matcher m = TELL.matcher(said.trim());
        if (!m.find()) return null;
        String who = m.group(6).toLowerCase(java.util.Locale.US).replace(" ", "");
        String text = m.group(13).trim();
        if (text.isEmpty()) return null;
        return new String[]{ who.startsWith("source") ? SB_PKG : GS_PKG, text };
    }

    /** Sends the explicit intent; returns a short status line for Sev to show. */
    public static String send(Context c, String pkg, String text) {
        Intent i = new Intent(SB_PKG.equals(pkg) ? SB_ACTION : GS_ACTION).setPackage(pkg)
                .putExtra("text", text).putExtra("source", "sevz").putExtra("source_app", "com.sourceai.sevz").putExtra("start", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (SB_PKG.equals(pkg)) i.putExtra("bot_name", "");
        String name = SB_PKG.equals(pkg) ? "SourceBots" : "Great Source AI";
        try { c.startActivity(i); return "Sent to " + name + ": \u201c" + text + "\u201d"; }
        catch (Exception e) { return name + " didn't take it (" + e.getClass().getSimpleName() + "). Is the current version installed?"; }
    }
}
