package com.sourceai.sevz;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.1.24: pictures from the internet, handled ON THE TABLET (works the same when Sevz core in Termux is the brain).
 *  - ask(): does Kate want a picture from the internet (with or without a subject)? "draw / generate / make a picture"
 *    is NOT a web picture unless she also says internet/web/online.
 *  - DuckDuckGo images (vqd token + i.js JSON, safe search off: kp=-1 / p=-1), then Bing images (adlt=off), then
 *    Wikimedia Commons as the last free fallback. Every candidate is downloaded until one is a real image (magic bytes).
 * Pure Java (no Android), so the parsers, intent rules and the fetch loop are unit-tested on the JVM (tests/r024).
 */
final class WebPics {
    private WebPics() {}

    // ---------------- intent ----------------
    enum Kind { NONE, GENERAL, SUBJECT }

    static final class Ask {
        final Kind kind; final String subject;
        Ask(Kind k, String s) { kind = k; subject = s; }
        public String toString() { return kind + (subject == null ? "" : ":" + subject); }
    }

    static final String NOUN = "(?:pictures?|pics?|photos?|photographs?|images?|snapshots?|wallpapers?|shots?)";
    private static final Pattern NOUN_P = Pattern.compile("\\b" + NOUN + "\\b");
    private static final Pattern WEB = Pattern.compile("\\b(?:(?:from|on|off|of|through|using|in) (?:the )?(?:internet|web|world wide web|net|google|duckduckgo|bing)|online|on line|internet|the web|web search|google it|googled?)\\b");
    private static final Pattern SEARCH_VERB = Pattern.compile("^(?:(?:can|could|would|will) you |please |i want you to |i need you to |go ahead and )*(?:find|search(?: for)?|fetch|grab|look up|look for|download|google|hunt down|dig up)\\b");
    private static final Pattern GET_VERB = Pattern.compile("\\b(?:get|find|search|fetch|grab|pull up|show|look up|look for|download|bring|give|google|send|need|want|see)\\b");
    private static final Pattern CREATE = Pattern.compile("\\b(?:draw|drawing|generate|create|make|paint|render|imagine|design|sketch|illustrate|edit|modify|animate)\\b");
    private static final Pattern OF = Pattern.compile("\\b" + NOUN + " (?:of|showing|with|for) (.+)$");
    private static final Pattern FOR_NOUN = Pattern.compile("\\b(?:search(?: the web| the internet| online| google)? for|look up|google|find) (?:an? |some |the )?(.+?) " + NOUN + "\\b");

    static String norm(String said) {
        String s = said == null ? "" : said.toLowerCase(Locale.US).replace('’', '\'').replaceAll("[\"“”]", "").trim();
        s = s.replaceAll("[\\s.!?,]+$", "");
        String prev;
        do {
            prev = s;
            s = s.replaceFirst("^(hey|hi|ok|okay|yo)[\\s,]+", "").replaceFirst("^(sevz|sevs|sev's|seves|sevez|sev)\\b[\\s,]*", "")
                 .replaceFirst("^(please|kindly)\\b[\\s,]*", "").trim();
        } while (!s.equals(prev));
        return s.replaceAll("\\s+", " ");
    }

    /** Strips the web words, fillers and articles off a subject: "a tiger from the internet please" -> "tiger". */
    static String cleanSubject(String s) {
        if (s == null) return "";
        String t = " " + s + " ";
        t = WEB.matcher(t).replaceAll(" ");
        t = t.replaceAll("\\b(?:for me|please|right now|now|real quick|thanks|thank you|if you can|if you could|a real one|real|actual)\\b", " ");
        t = t.replaceAll("\\b(?:and (?:show|display|put) (?:it|that)(?: on (?:the |my )?screen)?|on (?:the |my )?screen|and show me|to me)\\b", " ");
        t = t.replaceAll("\\s+", " ").trim();
        t = t.replaceFirst("^(?:an?|the|some|any)\\s+", "").replaceAll("[\\s,.;:!?-]+$", "").trim();
        if (t.matches("(?:it|this|that|something|anything|one|them|those|these|a picture|picture|stuff)?")) return "";
        return t.length() > 120 ? t.substring(0, 120).trim() : t;
    }

    /** Does she want a picture from the internet? */
    static Ask ask(String said) {
        String s = norm(said);
        if (s.isEmpty() || !NOUN_P.matcher(s).find()) return new Ask(Kind.NONE, null);
        boolean web = WEB.matcher(s).find();
        boolean search = SEARCH_VERB.matcher(s).find() || s.matches(".*\\b(?:search|look up|google)\\b.*");
        boolean get = GET_VERB.matcher(s).find();
        boolean create = CREATE.matcher(s).find();
        if (create && !web) return new Ask(Kind.NONE, null);                 // "draw / generate a picture of ..." stays with Sev core
        if (create && !search && !s.matches(".*\\b(?:get|find|fetch|grab|pull|download)\\b.*")) return new Ask(Kind.NONE, null);
        if (!get && !search) return new Ask(Kind.NONE, null);
        if (!web && !search) return new Ask(Kind.NONE, null);                // "show me a picture of ..." without internet words: not ours
        String subj = null;
        Matcher m = OF.matcher(s);
        if (m.find()) subj = cleanSubject(m.group(1));
        if (subj == null || subj.isEmpty()) { Matcher f = FOR_NOUN.matcher(s); if (f.find()) subj = cleanSubject(f.group(1)); }
        if (subj != null && subj.matches("(?:my|our|your|her|his)(?: .*)?") && !web) return new Ask(Kind.NONE, null);   // her own photos: the Library, not the web
        if (subj == null || subj.isEmpty()) return web ? new Ask(Kind.GENERAL, null) : new Ask(Kind.NONE, null);
        return new Ask(Kind.SUBJECT, subj);
    }

    /** After "what would you like a picture of?": her short answer ("a tiger", "tigers please") is the subject. */
    static String answerSubject(String said) {
        String s = norm(said);
        if (s.isEmpty() || s.split(" ").length > 8) return null;
        if (s.matches("(?:no|nope|never ?mind|nothing|cancel|stop|forget it)\\b.*")) return null;
        // a new question or command is not an answer ("what's the weather", "open youtube", "set an alarm")
        if (s.matches("(?:what|what's|whats|how|why|when|who|where|which|is|are|do|does|did|can|could|would|will|should|open|launch|set|turn|call|text|send|remind|play|tell|read|delete|draw|generate|create|make|paint)\\b.*")) return null;
        s = s.replaceFirst("^(?:(?:get|find|show|give|grab|fetch)(?: me)? |(?:i want|i'd like|i would like|how about|maybe|let's do|let's see)(?: to see)? )", "");
        s = s.replaceFirst("^(?:an? |some |the )?" + NOUN + " (?:of|showing) ", "");
        String c = cleanSubject(s);
        return c.isEmpty() ? null : c;
    }

    static final String GENERAL_REPLY = "Yes, Kate, I can grab pictures from the internet and show them right here. What would you like a picture of?";

    /** A reply that wrongly says Sevz can't get internet pictures. */
    static boolean deniesInternet(String reply) {
        if (reply == null) return false;
        String l = reply.toLowerCase(Locale.US).replace('’', '\'');
        return l.matches("(?s).*\\b(?:don't|do not|can't|cannot|can not|unable to|not able to|no way to)\\b.{0,60}\\b(?:access|browse|retrieve|search|reach|get|fetch|download|pull)\\b.{0,60}\\b(?:internet|web|online|images?|pictures?|photos?)\\b.*")
                || l.contains("don't have internet") || l.contains("no internet access") || l.contains("not connected to the internet");
    }

    // ---------------- tool bridge (Sevz core emits a JSON action) ----------------
    /** Tools Sevz core in Termux may ask the tablet to run (read-only internet lookups and picture download only). */
    static final Set<String> CORE_TOOLS = new LinkedHashSet<>(java.util.Arrays.asList("search_images", "image_search", "fetch_image", "search_web"));
    static String canonicalTool(String name) {
        String n = name == null ? "" : name.trim().toLowerCase(Locale.US);
        if (n.equals("image_search") || n.equals("images_search") || n.equals("search_image") || n.equals("web_image_search")) return "search_images";
        if (n.equals("get_image") || n.equals("download_image")) return "fetch_image";
        return n;
    }
    static boolean coreToolAllowed(String name) { String c = canonicalTool(name); return CORE_TOOLS.contains(c) && !c.equals("image_search"); }

    // ---------------- search URLs (Kate's setting: safe search OFF) ----------------
    static String enc(String q) { try { return URLEncoder.encode(q, "UTF-8").replace("+", "%20"); } catch (Exception e) { return q; } }
    static String ddgPage(String q) { return "https://duckduckgo.com/?q=" + enc(q) + "&iax=images&ia=images&kp=-1"; }
    static String ddgImages(String q, String vqd) { return "https://duckduckgo.com/i.js?l=us-en&o=json&q=" + enc(q) + "&vqd=" + enc(vqd) + "&f=,,,,,&p=-1&kp=-1"; }
    static String bingImages(String q) { return "https://www.bing.com/images/search?q=" + enc(q) + "&adlt=off&form=HDRSC2"; }
    static String commons(String q) {
        return "https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6&gsrlimit=12&gsrsearch="
                + enc(q + " filetype:bitmap") + "&prop=imageinfo&iiprop=url%7Cmime&iiurlwidth=1920";
    }

    // ---------------- parsers ----------------
    private static final Pattern VQD = Pattern.compile("vqd=[\"']?([0-9]+-[0-9A-Za-z_-]+)");
    static String parseVqd(String html) {
        if (html == null) return null;
        Matcher m = VQD.matcher(html);
        return m.find() ? m.group(1) : null;
    }

    static String unjson(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'u' && i + 4 < s.length()) { try { sb.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; } catch (Exception e) { sb.append(n); } }
                else if (n == '/') sb.append('/'); else if (n == '"') sb.append('"'); else if (n == '\\') sb.append('\\'); else sb.append(n);
            } else sb.append(c);
        }
        return sb.toString();
    }
    static String unhtml(String s) { return s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">"); }

    private static final Pattern DDG_IMG = Pattern.compile("\"image\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)+)\"");
    private static final Pattern DDG_THUMB = Pattern.compile("\"thumbnail\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)+)\"");
    /** Full-size image URLs from DuckDuckGo's i.js JSON (thumbnails as a last resort; they're always served by DuckDuckGo). */
    static List<String> parseDdg(String json) {
        List<String> out = new ArrayList<>();
        if (json == null) return out;
        Matcher m = DDG_IMG.matcher(json);
        while (m.find()) addUrl(out, unjson(m.group(1)));
        Matcher t = DDG_THUMB.matcher(json);
        while (t.find()) addUrl(out, unjson(t.group(1)));
        return out;
    }

    private static final Pattern BING_MURL = Pattern.compile("murl&quot;:&quot;(.*?)&quot;");
    private static final Pattern BING_MURL2 = Pattern.compile("\"murl\":\"(.*?)\"");
    static List<String> parseBing(String html) {
        List<String> out = new ArrayList<>();
        if (html == null) return out;
        Matcher m = BING_MURL.matcher(html);
        while (m.find()) addUrl(out, unjson(unhtml(m.group(1))));
        m = BING_MURL2.matcher(html);
        while (m.find()) addUrl(out, unjson(m.group(1)));
        return out;
    }

    private static final Pattern WM_THUMB = Pattern.compile("\"thumburl\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)+)\"");
    private static final Pattern WM_URL = Pattern.compile("\"url\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)+)\"");
    static List<String> parseCommons(String json) {
        List<String> out = new ArrayList<>();
        if (json == null) return out;
        Matcher m = WM_THUMB.matcher(json);
        while (m.find()) addUrl(out, unjson(m.group(1)));
        m = WM_URL.matcher(json);
        while (m.find()) { String u = unjson(m.group(1)); if (u.matches("(?i).*\\.(?:jpe?g|png|webp|gif)(?:\\?.*)?$")) addUrl(out, u); }
        return out;
    }

    static void addUrl(List<String> out, String u) {
        if (u == null) return;
        u = u.trim();
        if (u.startsWith("//")) u = "https:" + u;
        if (u.startsWith("http://")) u = "https://" + u.substring(7);   // https only (NetPolicy); most image hosts serve both
        if (!u.startsWith("https://") || u.length() > 2000 || out.contains(u)) return;
        out.add(u);
    }

    // ---------------- image bytes ----------------
    /** "jpg" / "png" / "gif" / "webp" from the file's first bytes, or null if it isn't a picture. */
    static String imageType(byte[] b) {
        if (b == null || b.length < 12) return null;
        if ((b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xD8 && (b[2] & 0xff) == 0xFF) return "jpg";
        if ((b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "png";
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') return "gif";
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "webp";
        return null;
    }

    static final int MIN_BYTES = 2048, MAX_BYTES = 25 * 1024 * 1024;

    /** Safe file name for a web picture: web-&lt;time&gt;-&lt;subject&gt;.&lt;ext&gt; (PicRef.SAFE rules). */
    static String fileName(String subject, String ext, long now) {
        String slug = subject == null ? "" : subject.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (slug.length() > 48) slug = slug.substring(0, 48).replaceAll("-+$", "");
        return "web-" + now + (slug.isEmpty() ? "" : "-" + slug) + "." + (ext == null ? "jpg" : ext);
    }
    private static final Pattern WEB_NAME = Pattern.compile("^web-\\d{10,16}(?:-[a-z0-9-]{1,60})?\\.(?:jpg|png|gif|webp)$");
    static boolean isWebName(String n) { return n != null && WEB_NAME.matcher(n).matches(); }
    /** "web-1765536000000-snow-leopard.jpg" -> "snow leopard". */
    static String alt(String n) {
        if (n == null) return "web picture";
        Matcher m = Pattern.compile("^web-\\d+-?(.*)\\.[a-z]+$").matcher(n);
        String s = m.matches() ? m.group(1).replace('-', ' ').trim() : "";
        return s.isEmpty() ? "web picture" : s;
    }

    // ---------------- network (injectable for tests) ----------------
    interface Http {
        /** GET text; null on failure. */
        String text(String url, String referer, boolean xhr) throws Exception;
        /** GET bytes (max bytes); throws on failure. */
        byte[] bytes(String url, int max) throws Exception;
    }

    static final String UA = "Mozilla/5.0 (Linux; Android 14; SM-X930) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";

    /** Plain HttpURLConnection client (the app checks NetPolicy before each call through the guard). */
    static final class UrlHttp implements Http {
        interface Guard { void check(String url) throws Exception; }
        final Guard guard;
        UrlHttp(Guard g) { guard = g; }
        HttpURLConnection open(String url, int readMs) throws Exception {
            if (guard != null) guard.check(url);
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(8000); c.setReadTimeout(readMs);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            return c;
        }
        /** Follows up to 4 redirects by hand so every hop goes through the guard (https, Private mode, no local addresses). */
        HttpURLConnection follow(String url, int readMs, String referer, boolean xhr, String accept) throws Exception {
            String u = url;
            for (int hop = 0; hop < 5; hop++) {
                HttpURLConnection c = open(u, readMs);
                if (referer != null) c.setRequestProperty("Referer", referer);
                if (xhr) c.setRequestProperty("X-Requested-With", "XMLHttpRequest");
                if (accept != null) c.setRequestProperty("Accept", accept);
                int code = c.getResponseCode();
                if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) { u = new URL(new URL(u), c.getHeaderField("Location")).toString(); c.disconnect(); continue; }
                if (code < 200 || code >= 300) { c.disconnect(); throw new Exception("HTTP " + code); }
                return c;
            }
            throw new Exception("too many redirects");
        }
        public String text(String url, String referer, boolean xhr) throws Exception {
            HttpURLConnection c = follow(url, 12000, referer, xhr, xhr ? "application/json, text/javascript, */*; q=0.01" : "text/html,application/xhtml+xml,*/*;q=0.8");
            try (InputStream in = c.getInputStream()) { return new String(read(in, 4 * 1024 * 1024), "UTF-8"); } finally { c.disconnect(); }
        }
        public byte[] bytes(String url, int max) throws Exception {
            HttpURLConnection c = follow(url, 15000, null, false, "image/avif,image/webp,image/apng,image/*,*/*;q=0.8");
            try (InputStream in = c.getInputStream()) { return read(in, max); } finally { c.disconnect(); }
        }
        static byte[] read(InputStream in, int max) throws Exception {
            ByteArrayOutputStream bo = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n;
            while ((n = in.read(b)) > 0) { bo.write(b, 0, n); if (bo.size() > max) throw new Exception("too big"); }
            return bo.toByteArray();
        }
    }

    interface Log { void log(String line); }

    /** Candidate image URLs for a query: DuckDuckGo first, then Bing, then Wikimedia Commons. */
    static List<String> search(String q, int max, Http http, Log log) {
        List<String> out = new ArrayList<>();
        try {
            String page = http.text(ddgPage(q), null, false);
            String vqd = parseVqd(page);
            if (vqd != null) {
                String js = http.text(ddgImages(q, vqd), "https://duckduckgo.com/", true);
                List<String> d = parseDdg(js);
                if (log != null) log.log("duckduckgo images: " + d.size() + (js != null && js.contains("\"challenge\"") ? " (challenge page)" : ""));
                for (String u : d) addUrl(out, u);
            } else if (log != null) log.log("duckduckgo: no vqd token");
        } catch (Exception e) { if (log != null) log.log("duckduckgo failed: " + e.getMessage()); }
        if (out.size() < 3) try {
            List<String> b = parseBing(http.text(bingImages(q), null, false));
            if (log != null) log.log("bing images: " + b.size());
            for (String u : b) addUrl(out, u);
        } catch (Exception e) { if (log != null) log.log("bing failed: " + e.getMessage()); }
        if (out.size() < 3) try {
            List<String> w = parseCommons(http.text(commons(q), null, false));
            if (log != null) log.log("wikimedia commons: " + w.size());
            for (String u : w) addUrl(out, u);
        } catch (Exception e) { if (log != null) log.log("commons failed: " + e.getMessage()); }
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    static final class Got { final String url, type; final byte[] data; final int tried; Got(String u, String t, byte[] d, int n) { url = u; type = t; data = d; tried = n; } }

    /** Downloads candidates in order until one is a real picture (magic bytes, at least 2 KB). null if none worked. */
    static Got fetchFirst(List<String> urls, Http http, int maxTries, Log log) {
        int n = 0;
        for (String u : urls) {
            if (n >= maxTries) break;
            n++;
            try {
                byte[] b = http.bytes(u, MAX_BYTES);
                String t = imageType(b);
                if (t != null && b.length >= MIN_BYTES) return new Got(u, t, b, n);
                if (log != null) log.log("not a picture (" + (b == null ? 0 : b.length) + " bytes): " + host(u));
            } catch (Exception e) { if (log != null) log.log("download failed (" + e.getMessage() + "): " + host(u)); }
        }
        return null;
    }

    static String host(String u) { try { return new URL(u).getHost(); } catch (Exception e) { return "?"; } }

    static String imageResultText(String q, List<String> urls) {
        StringBuilder sb = new StringBuilder("Image search results for: " + q + "\n\n");
        for (int i = 0; i < urls.size(); i++) sb.append(i + 1).append(". ").append(host(urls.get(i))).append("\n   ").append(urls.get(i)).append("\n\n");
        if (urls.isEmpty()) sb.append("No images found.");
        return sb.toString();
    }
}
