package com.sourceai.sevz;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.1.24: picture / photo-edit / video providers Kate can pick in Settings, plus her own saved custom providers.
 * Built in: Cloudflare Workers AI (flux-1-schnell, her existing account + token), Pollinations (free, no key),
 * Hugging Face Inference (free tier with her HF token), Local Termux / OpenAI-compatible endpoint.
 * Custom providers: name, capabilities (picture / photo edit / video), endpoint (https, or http on 127.0.0.1 / localhost),
 * optional API key (encrypted with Vault's Keystore key, never logged), optional model.
 * EVERY request from EVERY provider passes GenPolicy.refusal first (minors, real people, deepfakes): see plan().
 * Pure Java: storage and encryption are injected, so the whole store is unit-tested on the JVM (tests/r024).
 */
final class MediaProviders {
    private MediaProviders() {}

    enum Kind { PICTURE, EDIT, VIDEO }
    enum Type { CLOUDFLARE, POLLINATIONS, HUGGINGFACE, OPENAI, CUSTOM }

    static final String CORE = "core";   // "Sev core on this tablet": nothing goes online
    static final String CF = "cloudflare", POLL = "pollinations", HF = "huggingface", LOCAL = "local";
    static final String HF_DEFAULT_MODEL = "black-forest-labs/FLUX.1-schnell";
    static final String LOCAL_DEFAULT = "http://127.0.0.1:7860";

    /** Where things are kept (SharedPreferences in the app, a map in tests). */
    interface Store { String get(String k, String def); void put(String k, String v); void remove(String k); }
    /** Key encryption (Vault.enc / Vault.dec in the app). */
    interface Crypto { String enc(String plain) throws Exception; String dec(String stored) throws Exception; }

    static final class Provider {
        final String id, name, endpoint, model; final Type type; final boolean picture, edit, video, builtIn;
        Provider(String id, String name, Type type, boolean picture, boolean edit, boolean video, String endpoint, String model, boolean builtIn) {
            this.id = id; this.name = name; this.type = type; this.picture = picture; this.edit = edit; this.video = video;
            this.endpoint = endpoint == null ? "" : endpoint.trim(); this.model = model == null ? "" : model.trim(); this.builtIn = builtIn;
        }
        boolean can(Kind k) { return k == Kind.PICTURE ? picture : k == Kind.EDIT ? edit : video; }
        String caps() { StringBuilder s = new StringBuilder(); if (picture) s.append("picture"); if (edit) s.append(s.length() > 0 ? ", " : "").append("photo edit"); if (video) s.append(s.length() > 0 ? ", " : "").append("video"); return s.toString(); }
    }

    static final String K_LIST = "mpCustom", K_ACTIVE = "mpActive_", K_KEY = "mpKey_", K_HF_MODEL = "mpHfModel", K_LOCAL_URL = "mpLocalUrl", K_LOCAL_MODEL = "mpLocalModel";

    // ---------------- providers ----------------
    static List<Provider> builtIns(Store st) {
        List<Provider> l = new ArrayList<>();
        l.add(new Provider(CF, "Cloudflare Workers AI (Flux Schnell)", Type.CLOUDFLARE, true, false, false, "https://" + GenPolicy.CF_HOST, GenPolicy.CF_MODEL, true));
        l.add(new Provider(POLL, "Pollinations (free, no key)", Type.POLLINATIONS, true, false, false, "https://image.pollinations.ai", "flux", true));
        l.add(new Provider(HF, "Hugging Face Inference (free tier, HF token)", Type.HUGGINGFACE, true, false, false, "https://router.huggingface.co", st.get(K_HF_MODEL, HF_DEFAULT_MODEL), true));
        l.add(new Provider(LOCAL, "Local Termux / OpenAI-compatible", Type.OPENAI, true, true, true, st.get(K_LOCAL_URL, LOCAL_DEFAULT), st.get(K_LOCAL_MODEL, ""), true));
        return l;
    }

    static List<Provider> customs(Store st) {
        List<Provider> l = new ArrayList<>();
        for (String line : st.get(K_LIST, "").split("\n")) {
            if (line.trim().isEmpty()) continue;
            String[] f = line.split("\\|", -1);
            if (f.length < 6) continue;
            try {
                String caps = dec(f[2]);
                l.add(new Provider(dec(f[0]), dec(f[1]), Type.CUSTOM, caps.contains("p"), caps.contains("e"), caps.contains("v"), dec(f[3]), dec(f[4]), false));
            } catch (Exception ignored) {}
        }
        return l;
    }

    static List<Provider> all(Store st) { List<Provider> l = builtIns(st); l.addAll(customs(st)); return l; }

    static Provider find(Store st, String id) { for (Provider p : all(st)) if (p.id.equals(id)) return p; return null; }

    static List<Provider> forKind(Store st, Kind k) { List<Provider> l = new ArrayList<>(); for (Provider p : all(st)) if (p.can(k)) l.add(p); return l; }

    // ---------------- validation ----------------
    static boolean loopbackHost(String h) { return h != null && (h.equals("127.0.0.1") || h.equalsIgnoreCase("localhost")); }

    /** null if the endpoint is fine: https anywhere, or http only on 127.0.0.1 / localhost. */
    static String endpointProblem(String url) {
        if (url == null || url.trim().isEmpty()) return "Enter the endpoint URL.";
        try {
            URI u = new URI(url.trim());
            String s = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.US), h = u.getHost();
            if (h == null || h.isEmpty()) return "That URL has no host.";
            if (u.getUserInfo() != null) return "Don't put a password in the URL; use the API key box.";
            if (s.equals("https")) return null;
            if (s.equals("http") && loopbackHost(h)) return null;
            return s.equals("http") ? "Plain http is only allowed on 127.0.0.1 or localhost (this tablet). Use https." : "The URL must start with https://";
        } catch (Exception e) { return "That isn't a valid URL."; }
    }

    static String host(String url) { try { String h = new URI(url.trim()).getHost(); return h == null ? "" : h.toLowerCase(Locale.US); } catch (Exception e) { return ""; } }

    // ---------------- saving ----------------
    static String enc(String s) { try { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); } catch (Exception e) { return ""; } }
    static String dec(String s) { try { return URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return ""; } }

    /** Adds (id == null) or updates a custom provider. Returns its id. Key: null = keep the saved one, "" = remove it. */
    static String saveCustom(Store st, Crypto cr, String id, String name, boolean picture, boolean edit, boolean video, String endpoint, String apiKey, String model) throws Exception {
        if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException("Give the provider a name.");
        if (!picture && !edit && !video) throw new IllegalArgumentException("Pick at least one: picture, photo edit or video.");
        String why = endpointProblem(endpoint);
        if (why != null) throw new IllegalArgumentException(why);
        String nm = name.trim().replaceAll("[\\r\\n|]", " ");
        if (nm.length() > 60) nm = nm.substring(0, 60);
        List<Provider> l = customs(st);
        if (id == null) { id = "c" + Long.toString(Math.abs((nm + System.nanoTime()).hashCode()), 36) + l.size(); while (find(st, id) != null) id = id + "x"; }
        StringBuilder out = new StringBuilder(); boolean replaced = false;
        String caps = (picture ? "p" : "") + (edit ? "e" : "") + (video ? "v" : "");
        String line = enc(id) + "|" + enc(nm) + "|" + enc(caps) + "|" + enc(endpoint.trim()) + "|" + enc(model == null ? "" : model.trim()) + "|";
        for (Provider p : l) {
            if (p.id.equals(id)) { out.append(line).append('\n'); replaced = true; }
            else out.append(enc(p.id)).append('|').append(enc(p.name)).append('|').append(enc((p.picture ? "p" : "") + (p.edit ? "e" : "") + (p.video ? "v" : ""))).append('|').append(enc(p.endpoint)).append('|').append(enc(p.model)).append("|\n");
        }
        if (!replaced) out.append(line).append('\n');
        st.put(K_LIST, out.toString());
        if (apiKey != null) setKey(st, cr, id, apiKey);
        return id;
    }

    static void deleteCustom(Store st, String id) {
        StringBuilder out = new StringBuilder();
        for (Provider p : customs(st)) if (!p.id.equals(id))
            out.append(enc(p.id)).append('|').append(enc(p.name)).append('|').append(enc((p.picture ? "p" : "") + (p.edit ? "e" : "") + (p.video ? "v" : ""))).append('|').append(enc(p.endpoint)).append('|').append(enc(p.model)).append("|\n");
        st.put(K_LIST, out.toString());
        st.remove(K_KEY + id);
        for (Kind k : Kind.values()) if (id.equals(st.get(K_ACTIVE + k.name(), ""))) st.remove(K_ACTIVE + k.name());
    }

    static void setKey(Store st, Crypto cr, String id, String key) throws Exception {
        if (key == null || key.trim().isEmpty()) st.remove(K_KEY + id); else st.put(K_KEY + id, cr.enc(key.trim()));
    }
    static String key(Store st, Crypto cr, String id) { try { String v = st.get(K_KEY + id, ""); return v.isEmpty() ? "" : cr.dec(v); } catch (Exception e) { return ""; } }
    static boolean hasKey(Store st, String id) { return !st.get(K_KEY + id, "").isEmpty(); }
    static String maskedKey(Store st, Crypto cr, String id) { String k = key(st, cr, id); return k.isEmpty() ? "no key" : k.length() < 4 ? "••••" : "••••" + k.substring(k.length() - 4); }

    // ---------------- active provider per kind ----------------
    static String activeId(Store st, Kind k) {
        String id = st.get(K_ACTIVE + k.name(), "");
        if (!id.isEmpty() && (id.equals(CORE) || find(st, id) != null && find(st, id).can(k))) return id;
        return k == Kind.PICTURE ? CF : CORE;   // pictures: Cloudflare as before (only used when the master switch is on)
    }
    static void setActive(Store st, Kind k, String id) {
        Provider p = find(st, id);
        if (!id.equals(CORE) && (p == null || !p.can(k))) throw new IllegalArgumentException("That provider can't do " + k.name().toLowerCase(Locale.US) + ".");
        st.put(K_ACTIVE + k.name(), id);
    }
    static Provider active(Store st, Kind k) { String id = activeId(st, k); return id.equals(CORE) ? null : find(st, id); }

    /** Does the provider have what it needs (keys / endpoint)? cfReady = her Cloudflare account + token are saved. */
    static boolean ready(Store st, Provider p, boolean cfReady) {
        if (p == null) return false;
        switch (p.type) {
            case CLOUDFLARE: return cfReady;
            case POLLINATIONS: return true;
            case HUGGINGFACE: return hasKey(st, HF);
            default: return endpointProblem(p.endpoint) == null;
        }
    }

    // ---------------- NetPolicy: hosts of providers she saved ----------------
    /** True if this URL's host belongs to a provider she saved (https, or http on loopback). */
    static boolean savedHostAllowed(Store st, String url) {
        String h = host(url);
        if (h.isEmpty() || endpointProblem(url) != null) return false;
        for (Provider p : customs(st)) if (same(url, p.endpoint)) return true;
        Provider local = find(st, LOCAL);
        if (local != null && same(url, local.endpoint)) return true;
        if (h.equals("image.pollinations.ai") || h.equals("router.huggingface.co") || h.equals("api-inference.huggingface.co")) return url.toLowerCase(Locale.US).startsWith("https://");
        return false;
    }

    /** Same host; on loopback also the same port (another app's port on the tablet is not her provider). */
    private static boolean same(String url, String endpoint) {
        String h = host(url);
        if (!h.equals(host(endpoint))) return false;
        if (!loopbackHost(h)) return true;
        try { return port(new URI(url.trim())) == port(new URI(endpoint.trim())); } catch (Exception e) { return false; }
    }
    private static int port(URI u) { return u.getPort() != -1 ? u.getPort() : "https".equalsIgnoreCase(u.getScheme()) ? 443 : 80; }

    // ---------------- what she asked for ----------------
    private static final Pattern EDIT = Pattern.compile("\\b(edit|retouch|touch up|change|modify|fix|enhance|restyle|recolou?r|remove the background|replace the background|add|turn)\\b.{0,40}\\b(this|that|the|my|last)?\\s*(photo|picture|image|pic|selfie)\\b|\\b(photo|picture|image)\\s+edit", Pattern.CASE_INSENSITIVE);
    private static final Pattern VIDEO = Pattern.compile("\\b(make|create|generate|render|animate|produce)\\b(\\s+me)?\\s+(an?\\s+|the\\s+|some\\s+)?(\\w+\\s+)?(video|clip|animation|movie)s?\\b", Pattern.CASE_INSENSITIVE);
    static boolean isEditRequest(String s) { return s != null && EDIT.matcher(s).find(); }
    static boolean isVideoRequest(String s) { return s != null && VIDEO.matcher(s).find(); }
    static Kind kindOf(String said) {
        if (isVideoRequest(said)) return Kind.VIDEO;
        if (isEditRequest(said)) return Kind.EDIT;
        if (GenPolicy.isPictureRequest(said)) return Kind.PICTURE;
        return null;
    }

    private static final Pattern LEAD = Pattern.compile("^\\s*(please\\s+)?(can you\\s+|could you\\s+)?(make|create|generate|render|animate|produce|edit|retouch|change|modify|fix|enhance)(\\s+me)?(\\s+(an?|the|some|this|that|my))?((\\s+\\w+)?(\\s+(video|clip|animation|movie|photo|picture|image|pic)s?))?(\\s+(of|to|so))?\\s*[:,-]?\\s*", Pattern.CASE_INSENSITIVE);
    static String prompt(String said, Kind k) {
        if (k == Kind.PICTURE) return GenPolicy.prompt(said);
        String p = said == null ? "" : said.trim();
        Matcher m = LEAD.matcher(p);
        if (m.find() && m.end() < p.length()) p = p.substring(m.end());
        p = p.trim();
        return p.length() > GenPolicy.MAX_PROMPT ? p.substring(0, GenPolicy.MAX_PROMPT) : p;
    }

    // ---------------- request plan (safety first, for EVERY provider) ----------------
    static final class Plan {
        final String refusal, url, method, contentType, body, prompt; final boolean multipart;
        Plan(String refusal, String url, String method, String contentType, String body, String prompt, boolean multipart) { this.refusal = refusal; this.url = url; this.method = method; this.contentType = contentType; this.body = body; this.prompt = prompt; this.multipart = multipart; }
    }

    static String json(String s) { return SourceVoice.json(s == null ? "" : s); }

    /** OpenAI-compatible path for a base URL ("http://127.0.0.1:7860" -> ".../v1/images/generations"); a full path is used as is. */
    static String openAiUrl(String endpoint, Kind k) {
        String e = endpoint.trim().replaceAll("/+$", "");
        String path; try { path = new URI(e).getPath(); } catch (Exception x) { path = ""; }
        if (path != null && !path.isEmpty() && !path.equals("/v1")) return e;
        String base = path != null && path.equals("/v1") ? e : e + "/v1";
        return base + (k == Kind.PICTURE ? "/images/generations" : k == Kind.EDIT ? "/images/edits" : "/videos");
    }

    /** Builds the request, or refuses. GenPolicy.refusal (minors, real people, deepfakes) runs on her words AND the prompt, always. */
    static Plan plan(Provider p, Kind k, String said, String cfAccount) {
        String pr = prompt(said, k);
        String why = GenPolicy.refusal(pr); if (why == null) why = GenPolicy.refusal(said);
        if (why != null) return new Plan(why, null, null, null, null, pr, false);
        if (pr.isEmpty()) return new Plan("Tell me what to " + (k == Kind.EDIT ? "change in the picture." : "make."), null, null, null, null, pr, false);
        if (p == null || !p.can(k)) return new Plan("That provider can't do " + (k == Kind.EDIT ? "photo edits" : k.name().toLowerCase(Locale.US) + "s") + ". Pick another in Settings.", null, null, null, null, pr, false);
        switch (p.type) {
            case CLOUDFLARE:
                return new Plan(null, GenPolicy.url(cfAccount == null ? "" : cfAccount), "POST", "application/json", "{\"prompt\":" + json(pr) + ",\"steps\":4}", pr, false);
            case POLLINATIONS:
                return new Plan(null, "https://image.pollinations.ai/prompt/" + enc(pr).replace("+", "%20") + "?width=1024&height=1024&nologo=true&model=" + enc(p.model.isEmpty() ? "flux" : p.model), "GET", null, null, pr, false);
            case HUGGINGFACE:
                return new Plan(null, "https://router.huggingface.co/hf-inference/models/" + (p.model.isEmpty() ? HF_DEFAULT_MODEL : p.model), "POST", "application/json", "{\"inputs\":" + json(pr) + "}", pr, false);
            default: {
                String u = openAiUrl(p.endpoint, k);
                if (k == Kind.EDIT) return new Plan(null, u, "POST", "multipart/form-data", null, pr, true);
                String body = "{" + (p.model.isEmpty() ? "" : "\"model\":" + json(p.model) + ",") + "\"prompt\":" + json(pr)
                        + (k == Kind.PICTURE ? ",\"n\":1,\"size\":\"1024x1024\",\"response_format\":\"b64_json\"" : "") + "}";
                return new Plan(null, u, "POST", "application/json", body, pr, false);
            }
        }
    }

    // ---------------- reading the answer ----------------
    private static final Pattern B64 = Pattern.compile("\"(?:b64_json|image|video|b64|data)\"\\s*:\\s*\"([A-Za-z0-9+/=\\r\\n\\\\]{200,})\"");
    private static final Pattern URL = Pattern.compile("\"(?:url|video_url|image_url|output|uri)\"\\s*:\\s*\"(https?:[^\"]+)\"");
    /** Base64 picture/video in a JSON answer (OpenAI b64_json, Cloudflare result.image), or null. */
    static String b64In(String json) { if (json == null) return null; Matcher m = B64.matcher(json); return m.find() ? m.group(1).replace("\\n", "").replace("\\/", "/").replaceAll("\\s", "") : null; }
    /** A result URL in a JSON answer, or null. */
    static String urlIn(String json) { if (json == null) return null; Matcher m = URL.matcher(json); return m.find() ? WebPics.unjson(m.group(1)) : null; }
    /** "mp4" / "webm" from the first bytes, or null. */
    static String videoType(byte[] b) {
        if (b == null || b.length < 12) return null;
        if (b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p') return "mp4";
        if ((b[0] & 0xff) == 0x1A && (b[1] & 0xff) == 0x45 && (b[2] & 0xff) == 0xDF && (b[3] & 0xff) == 0xA3) return "webm";
        return null;
    }
}
