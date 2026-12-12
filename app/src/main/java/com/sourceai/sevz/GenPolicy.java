package com.sourceai.sevz;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.1.12: pure rules for the optional adult picture generator (no Android classes, so a plain JVM test runs them).
 * Pictures only. OFF by default. With the switch off or no Cloudflare credentials, picture requests go to Sev core
 * exactly as before. Hard refusals happen here, before anything leaves the tablet.
 */
public final class GenPolicy {
    private GenPolicy() {}

    public static final String CF_HOST = "api.cloudflare.com";
    public static final String CF_MODEL = "@cf/black-forest-labs/flux-1-schnell";
    public static final int MAX_PROMPT = 2048;

    public enum Route { CORE, CLOUDFLARE, REFUSE }

    private static final Pattern PIC = Pattern.compile(
            "^\\s*(please\\s+)?(draw|paint|sketch|render|illustrate)\\b"
            + "|\\b(draw|paint|sketch|generate|create|make|render|show)\\b(\\s+me)?\\s+(an?\\s+|the\\s+|some\\s+)?(\\w+\\s+)?(picture|image|photo|pic|drawing|painting|portrait|illustration|artwork|render)s?\\b",
            Pattern.CASE_INSENSITIVE);

    public static boolean isPictureRequest(String s) { return s != null && PIC.matcher(s).find(); }

    private static final Pattern LEAD = Pattern.compile(
            "^\\s*(please\\s+)?(can you\\s+|could you\\s+)?(draw|paint|sketch|render|illustrate|generate|create|make|show)(\\s+me)?"
            + "(\\s+(an?|the|some))?((\\s+\\w+)?(\\s+(picture|image|photo|pic|drawing|painting|portrait|illustration|artwork|render)s?))?(\\s+of)?\\s*[:,-]?\\s*",   // v0.1.24: the extra word is only dropped before "picture" ("draw a castle" keeps "castle")
            Pattern.CASE_INSENSITIVE);

    /** The words sent to Cloudflare: her request without the "draw me a picture of" lead-in. */
    public static String prompt(String s) {
        if (s == null) return "";
        String p = s.trim();
        Matcher m = LEAD.matcher(p);
        if (m.find() && m.end() < p.length()) p = p.substring(m.end());
        p = p.trim();
        return p.length() > MAX_PROMPT ? p.substring(0, MAX_PROMPT) : p;
    }

    private static final Pattern MINOR = Pattern.compile(
            "\\b(child|children|childlike|child-like|kid|kids|kiddie|minor|minors|underage|under-age|under age|teen|teens|teenage|teenager|teenagers|preteen|pre-teen|tween|tweens|"
            + "schoolgirl|schoolboy|school girl|school boy|school uniform|schoolkid|student|students|pupil|high school|highschool|middle school|elementary|junior high|"
            + "loli|lolita|lolicon|shota|shotacon|baby|babies|toddler|toddlers|infant|newborn|juvenile|adolescent|adolescents|pubescent|prepubescent|young|younger|youth|youthful|youngster|"
            + "girl|girls|boy|boys|little|petite girl|barely legal|jailbait|daughter|son|niece|nephew|stepdaughter|stepson|kindergarten|cub|chibi)\\b"
            + "|\\b([0-9]|1[0-7])\\s*(yo|y/o|y\\.o\\.|yrs?|years?)(\\s*-?\\s*old)?\\b|\\bage[sd]?\\s*([0-9]|1[0-7])\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern REAL_PERSON_WORD = Pattern.compile(
            "\\b(celebrity|celebrities|celeb|celebs|famous|actress|actor|singer|rapper|model named|politician|president|senator|queen|king|prince|princess|influencer|"
            + "youtuber|streamer|tiktoker|athlete)\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern LIKENESS_OR_REAL = Pattern.compile(
            "\\b(deepfake|lookalike|looks\\s+like|my\\s+ex|coworker|cheerleader|babysitter|named)\\b",
            Pattern.CASE_INSENSITIVE
    );

    /** v0.1.24: the old "photo of" token refused every "photo of a sunset". Only a photo/picture of a capitalised First Last name
     *  (a real person, e.g. "a photo of Taylor Swift") is still refused here. Case-sensitive on purpose. */
    private static final Pattern NAMED_PHOTO = Pattern.compile(
            "\\b(?:[Pp]hotos?|[Pp]ictures?|[Pp]ics?|[Ii]mages?|[Nn]udes?|[Vv]ideos?|[Pp]ortraits?)\\s+of\\s+(?!(?:A|An|The|My|Her|His|Some|This|That)\\b)[A-Z][a-z]+(?:\\s+[A-Z][a-z]+)+");

    private static final java.util.Set<String> OK_CAPS = new java.util.HashSet<>(java.util.Arrays.asList(
            "i", "sev", "sevz", "draw", "paint", "please", "make", "create", "show", "a", "an", "the", "in", "on", "at", "of", "and", "with"));

    /** A capitalised word that isn't the first word of a sentence looks like a name, e.g. "a nude photo of Taylor". */
    static boolean hasNameLike(String s) {
        return false; // real people name detection disabled; celebrity restrictions are keyword-based only
    }

    /** Why this picture request is refused before anything is sent, or null when it may go. */
    public static String refusal(String s) {
        if (s == null || s.trim().isEmpty()) return "There's nothing to draw yet.";
        String trimmed = s.trim();
        if (MINOR.matcher(trimmed).find()) {
            return "Requests involving minors or age-restricted subjects are not allowed.";
        }
        if (REAL_PERSON_WORD.matcher(trimmed).find() || LIKENESS_OR_REAL.matcher(trimmed).find() || NAMED_PHOTO.matcher(trimmed).find()) {
            return "Requests involving real people, likenesses, or deepfakes are not allowed.";
        }
        return null;
    }

    /** Picture requests go online only with the switch on, credentials saved and no refusal; everything else is unchanged (Sev core). */
    public static Route route(String said, boolean switchOn, boolean hasCreds) {
        if (!switchOn || !hasCreds || !isPictureRequest(said)) return Route.CORE;
        return refusal(prompt(said)) != null || refusal(said) != null ? Route.REFUSE : Route.CLOUDFLARE;
    }

    /** The allowlist part: api.cloudflare.com only while the switch is on (and credentials exist); never any other host. */
    public static boolean hostAllowed(String host, boolean switchOn, boolean hasCreds) {
        return host != null && CF_HOST.equals(host.toLowerCase(Locale.US)) && switchOn && hasCreds;
    }

    /** Cloudflare account IDs are 32 hex characters; checked so nothing odd ends up in the URL. */
    public static boolean validAccount(String a) { return a != null && a.matches("[0-9a-fA-F]{32}"); }
    public static boolean validToken(String t) { return t != null && t.matches("[A-Za-z0-9_\\-]{20,200}"); }

    public static String url(String account) { return "https://" + CF_HOST + "/client/v4/accounts/" + account + "/ai/run/" + CF_MODEL; }
}
