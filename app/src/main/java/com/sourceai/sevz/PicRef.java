package com.sourceai.sevz;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.1.4: finds the picture Sev core just made in its reply text, e.g.
 * "Your picture is ready. I saved it to /storage/emulated/0/Download/Sev/sev-20261129-133932-a-red-balloon-in-the-galaxy.jpg".
 * Returns only a bare, safe file name (no folders), which is then loaded from Sev's screen at 127.0.0.1:8090/img/&lt;name&gt;.
 * Pure Java (unit-tested on the JVM).
 */
final class PicRef {
    private PicRef() {}

    /** Same rule as screen.py NAME_OK + an image extension. */
    static final Pattern SAFE = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,200}\\.(?:jpe?g|png|webp|gif)$", Pattern.CASE_INSENSITIVE);
    static final Pattern SAFE_VIDEO = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,200}\\.(?:mp4|webm|mkv|mov|3gp|m4v)$", Pattern.CASE_INSENSITIVE);

    // a Sev picture name anywhere ("sev-YYYYMMDD-HHMMSS-...ext"), or any image name right after a Sev folder path
    private static final Pattern SEV_NAME = Pattern.compile("(?<![A-Za-z0-9._-])(sev-[A-Za-z0-9._-]{1,200}?\\.(?:jpe?g|png|webp|gif))(?![A-Za-z0-9_-])", Pattern.CASE_INSENSITIVE);
    private static final Pattern IN_SEV_DIR = Pattern.compile("(?:/Download/Sev/|/sev/data/images/)([A-Za-z0-9][A-Za-z0-9._-]{0,200}?\\.(?:jpe?g|png|webp|gif))(?![A-Za-z0-9_-])", Pattern.CASE_INSENSITIVE);

    // v0.1.7: an animated clip Sev core made ("...I saved it to /storage/emulated/0/Download/Sev/sev-20261129-170000-a-fox.mp4")
    private static final Pattern SEV_VNAME = Pattern.compile("(?<![A-Za-z0-9._-])(sev-[A-Za-z0-9._-]{1,200}?\\.(?:mp4|webm|m4v))(?![A-Za-z0-9_-])", Pattern.CASE_INSENSITIVE);
    private static final Pattern IN_SEV_DIR_V = Pattern.compile("(?:/Download/Sev/|/sev/data/images/)([A-Za-z0-9][A-Za-z0-9._-]{0,200}?\\.(?:mp4|webm|m4v))(?![A-Za-z0-9_-])", Pattern.CASE_INSENSITIVE);

    /** v0.1.7: the clip file name mentioned in a reply, or null (the last one if several). */
    static String findVideo(String reply) {
        if (reply == null || reply.isEmpty()) return null;
        String found = null;
        Matcher m = IN_SEV_DIR_V.matcher(reply);
        while (m.find()) found = m.group(1);
        if (found == null) { m = SEV_VNAME.matcher(reply); while (m.find()) found = m.group(1); }
        return found != null && safeVideo(found) ? found : null;
    }

    /** v0.1.7: Sev core said the clip is still being made (it shows up by itself when it's done). */
    static boolean clipPending(String reply) {
        return reply != null && reply.toLowerCase(java.util.Locale.US).contains("animated clip is still being made");
    }

    /** The picture file name mentioned in a reply, or null. If several, the last one (the newest mention). */
    static String find(String reply) {
        if (reply == null || reply.isEmpty()) return null;
        String found = null;
        Matcher m = IN_SEV_DIR.matcher(reply);
        while (m.find()) found = m.group(1);
        if (found == null) { m = SEV_NAME.matcher(reply); while (m.find()) found = m.group(1); }
        return found != null && safe(found) ? found : null;
    }

    static boolean safe(String name) { return name != null && SAFE.matcher(name).matches() && !name.contains(".."); }
    static boolean safeVideo(String name) { return name != null && SAFE_VIDEO.matcher(name).matches() && !name.contains(".."); }

    /** "sev-20261129-133932-a-red-balloon-in-the-galaxy.jpg" -> "a red balloon in the galaxy" (for TalkBack and titles). */
    static String alt(String name) {
        if (name == null) return "Sev picture";
        String stem = name.replaceAll("\\.[A-Za-z0-9]+$", "");
        Matcher m = Pattern.compile("^sev-\\d{8}-\\d{6}-(.+)$").matcher(stem);
        String s = (m.matches() ? m.group(1) : stem).replace('-', ' ').replace('_', ' ').trim();
        return s.isEmpty() ? "Sev picture" : s;
    }

    static String mime(String name) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".webp")) return "image/webp";
        if (n.endsWith(".gif")) return "image/gif";
        if (n.endsWith(".mp4") || n.endsWith(".m4v")) return "video/mp4";
        if (n.endsWith(".webm")) return "video/webm";
        if (n.endsWith(".mkv")) return "video/x-matroska";
        if (n.endsWith(".mov")) return "video/quicktime";
        if (n.endsWith(".3gp")) return "video/3gpp";
        return "image/jpeg";
    }

    /** Spoken text: a long picture file path is read as "your Sev folder in Downloads", not letter by letter. */
    static String sayable(String s) {
        if (s == null) return "";
        return s.replaceAll("(?:~|/storage/emulated/0|/sdcard)?(?:/[\\w.\\-]+)+\\.(?:jpe?g|png|webp|gif|mp4|webm|m4v)", "your Sev folder in Downloads");
    }
}
