package com.sourceai.sevz;

import android.content.Context;
import android.graphics.BitmapFactory;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * v0.1.12: every picture request from the chat goes through here. v0.1.24: pictures, photo edits and videos go to the
 * provider Kate picked in Settings (MediaProviders: Cloudflare, Pollinations, Hugging Face, Local / OpenAI-compatible, or
 * her own saved providers), ONLY while "Online pictures, edits and video" is ON; otherwise everything goes to Sev core
 * exactly as before. GenPolicy.refusal (minors, real people, deepfakes) runs first for EVERY provider. Keys and the
 * Cloudflare account are encrypted (Vault's Keystore key), never logged, never sent to Sev core or any model.
 */
final class GenRouter {
    private GenRouter() {}
    static final String PREF_ON = "adultPics", PREF_WARNED = "adultPicsWarned", PREF_ACCT = "cfAcct", PREF_TOKEN = "cfToken";

    /** Settings storage and key encryption for MediaProviders. */
    static final MediaProviders.Store ST = new MediaProviders.Store() {
        public String get(String k, String def) { return S.app == null ? def : S.p().getString(k, def); }
        public void put(String k, String v) { S.p().edit().putString(k, v).apply(); }
        public void remove(String k) { S.p().edit().remove(k).apply(); }
    };
    static final MediaProviders.Crypto CR = new MediaProviders.Crypto() {
        public String enc(String p) throws Exception { return Vault.enc(p); }
        public String dec(String s) throws Exception { return Vault.dec(s); }
    };

    static boolean switchOn() { return S.app != null && S.p().getBoolean(PREF_ON, false); }
    static boolean hasCreds() { return S.app != null && !S.p().getString(PREF_ACCT, "").isEmpty() && !S.p().getString(PREF_TOKEN, "").isEmpty(); }

    static GenPolicy.Route route(String said) {
        MediaProviders.Kind k = MediaProviders.kindOf(said);
        if (k == null || !switchOn()) return GenPolicy.Route.CORE;
        MediaProviders.Provider p = MediaProviders.active(ST, k);
        if (!MediaProviders.ready(ST, p, hasCreds())) return GenPolicy.Route.CORE;
        String pr = MediaProviders.prompt(said, k);
        return GenPolicy.refusal(pr) != null || GenPolicy.refusal(said) != null ? GenPolicy.Route.REFUSE : GenPolicy.Route.CLOUDFLARE;   // CLOUDFLARE = "the chosen online provider"
    }

    static void saveCreds(String account, String token) throws Exception {
        S.p().edit().putString(PREF_ACCT, Vault.enc(account.trim())).putString(PREF_TOKEN, Vault.enc(token.trim())).apply();
    }
    static void clearCreds() { S.p().edit().remove(PREF_ACCT).remove(PREF_TOKEN).apply(); }

    /** "Saved: ••••1a2b" (last 4 only), or "" when nothing is saved. */
    static String masked(String pref) {
        try { String v = Vault.dec(S.p().getString(pref, "")); return v.length() < 4 ? "••••" : "••••" + v.substring(v.length() - 4); } catch (Exception e) { return ""; }
    }

    /** v0.1.24: the picture to edit = the one on Sev's screen right now (set by MainActivity). */
    static volatile String lastPicture;

    /** Refuses or generates; always ends with sink.reply. Runs on a background thread. */
    static void run(Context c, String said, Brain.Sink sink) {
        MediaProviders.Kind k = MediaProviders.kindOf(said);
        if (k == null) k = MediaProviders.Kind.PICTURE;
        MediaProviders.Provider p = MediaProviders.active(ST, k);
        String acct = "", token = "";
        try { acct = Vault.dec(S.p().getString(PREF_ACCT, "")); token = Vault.dec(S.p().getString(PREF_TOKEN, "")); } catch (Exception ignored) {}
        MediaProviders.Plan plan = MediaProviders.plan(p, k, said, acct);
        if (plan.refusal != null) { sink.reply(plan.refusal); return; }   // minors / real people / deepfakes: nothing leaves the tablet
        String pname = p == null ? "the provider" : p.name;
        try {
            if (p.type == MediaProviders.Type.CLOUDFLARE && (!GenPolicy.validAccount(acct) || token.isEmpty())) { sink.reply("Your Cloudflare Account ID or API token isn't valid. Paste them again in Settings → Online pictures."); return; }
            byte[] src = null;
            if (k == MediaProviders.Kind.EDIT) {
                String lp = lastPicture;
                if (lp == null) { sink.reply("Show me the picture first (it has to be on Sev's screen), then tell me what to change."); return; }
                src = PhotoViewer.fetchAny(lp);
            }
            sink.step("Making the " + (k == MediaProviders.Kind.VIDEO ? "video" : k == MediaProviders.Kind.EDIT ? "photo edit" : "picture") + " with " + pname + " (online, only for this request)…");
            S.t("media provider " + p.id + " " + k + " -> " + MediaProviders.host(plan.url));   // host only: never the key or the account
            String key = p.type == MediaProviders.Type.CLOUDFLARE ? token : MediaProviders.key(ST, CR, p.id);
            byte[] out = p.type == MediaProviders.Type.CLOUDFLARE ? cloudflare(plan, token) : call(plan, key, src, k);
            if (k == MediaProviders.Kind.VIDEO) {
                String vt = MediaProviders.videoType(out);
                if (vt == null) { sink.reply(pname + " didn't send back a video I could open."); return; }
                String name = "sev-gen-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(new java.util.Date()) + "." + vt;
                MediaSaver.save(c, out, name, true);
                sink.reply("Done. " + pname + " made the video; I saved it to your Gallery in Movies/Sev as " + name + ".");
                return;
            }
            String type = WebPics.imageType(out);
            BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(out, 0, out.length, o);
            if (type == null || o.outWidth <= 0) { sink.reply(pname + " didn't send back a picture I could open."); return; }
            String name = WebPics.fileName((k == MediaProviders.Kind.EDIT ? "edit " : "gen ") + plan.prompt, type, System.currentTimeMillis());
            java.io.File dir = new java.io.File(c.getFilesDir(), "sevz_pics"); if (!dir.exists()) dir.mkdirs();
            try (java.io.FileOutputStream fo = new java.io.FileOutputStream(new java.io.File(dir, name))) { fo.write(out); }
            MediaSaver.save(c, out, name, false);   // as received, never upscaled or resized
            sink.webPicture(name);
            sink.reply("Done. " + pname + " made it (" + o.outWidth + "x" + o.outHeight + "). It's on the screen and saved in your Gallery, Pictures/Sev.");
        } catch (NetPolicy.Blocked b) {
            sink.reply("Blocked: " + b.host + " isn't allowed right now (" + (S.privateMode() ? "Private mode is on" : "not a saved provider") + ").");
        } catch (Net.HttpError e) {
            sink.reply(e.code == 401 || e.code == 403 ? pname + " refused the key or token. Check it in Settings → Online pictures."
                    : pname + " couldn't make that (HTTP " + e.code + "). Its own filters may have refused it.");
        } catch (Exception e) {
            sink.reply("I couldn't make it with " + pname + ": " + Brain.shortErr(e.getMessage()));
        }
    }

    private static byte[] cloudflare(MediaProviders.Plan plan, String token) throws Exception {
        HttpURLConnection h = Net.open("POST", plan.url, token, 120000);
        h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "application/json");
        try (OutputStream os = h.getOutputStream()) { os.write(plan.body.getBytes("UTF-8")); }
        int code = h.getResponseCode();
        if (code < 200 || code >= 300) { cfError(Net.readAll(h.getErrorStream())); throw new Net.HttpError(code, "Cloudflare error"); }
        JSONObject j = new JSONObject(Net.readAll(h.getInputStream()));
        JSONObject r = j.optJSONObject("result");
        String b64 = r == null ? "" : r.optString("image", "");
        if (b64.isEmpty()) throw new Exception("no image in Cloudflare's reply");
        return Base64.decode(b64, Base64.DEFAULT);
    }

    private static HttpURLConnection open(String method, String url, String key, int readMs) throws Exception {
        NetPolicy.check(url);
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setInstanceFollowRedirects(false);
        h.setRequestMethod(method);
        h.setConnectTimeout(20000); h.setReadTimeout(readMs);
        h.setRequestProperty("User-Agent", "SourceAISevz/" + BuildConfig.VERSION_NAME + " (Android; personal)");
        if (key != null && !key.isEmpty()) h.setRequestProperty("Authorization", "Bearer " + key);
        return h;
    }

    private static byte[] readAll(InputStream in, int max) throws Exception {
        try (InputStream i = in) { ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[16384]; int n; while ((n = i.read(buf)) > 0) { b.write(buf, 0, n); if (b.size() > max) throw new Exception("too big"); } return b.toByteArray(); }
    }

    /** Pollinations / Hugging Face / OpenAI-compatible / custom: picture or video bytes, base64 JSON, a result URL, or an async video job. */
    private static byte[] call(MediaProviders.Plan plan, String key, byte[] src, MediaProviders.Kind k) throws Exception {
        String url = plan.url;
        for (int hop = 0; hop < 4; hop++) {
            HttpURLConnection h = open(plan.method, url, key, k == MediaProviders.Kind.VIDEO ? 600000 : 180000);
            if ("POST".equals(plan.method)) {
                h.setDoOutput(true);
                if (plan.multipart) {
                    String bd = "----sevz" + System.nanoTime();
                    h.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + bd);
                    try (OutputStream os = h.getOutputStream()) {
                        String type = WebPics.imageType(src);
                        os.write(("--" + bd + "\r\nContent-Disposition: form-data; name=\"image\"; filename=\"image." + (type == null ? "png" : type) + "\"\r\nContent-Type: image/" + ("jpg".equals(type) ? "jpeg" : type == null ? "png" : type) + "\r\n\r\n").getBytes("UTF-8"));
                        os.write(src);
                        os.write(("\r\n--" + bd + "\r\nContent-Disposition: form-data; name=\"prompt\"\r\n\r\n" + plan.prompt + "\r\n").getBytes("UTF-8"));
                        os.write(("--" + bd + "\r\nContent-Disposition: form-data; name=\"response_format\"\r\n\r\nb64_json\r\n--" + bd + "--\r\n").getBytes("UTF-8"));
                    }
                } else {
                    h.setRequestProperty("Content-Type", plan.contentType);
                    try (OutputStream os = h.getOutputStream()) { os.write(plan.body.getBytes("UTF-8")); }
                }
            }
            int code = h.getResponseCode();
            if (code >= 300 && code < 400 && h.getHeaderField("Location") != null) { url = new URL(new URL(url), h.getHeaderField("Location")).toString(); if (!"GET".equals(plan.method)) break; continue; }
            if (code < 200 || code >= 300) throw new Net.HttpError(code, "provider error");
            String ct = h.getContentType() == null ? "" : h.getContentType().toLowerCase(java.util.Locale.US);
            byte[] body = readAll(h.getInputStream(), 64 * 1024 * 1024);
            if (ct.startsWith("image/") || ct.startsWith("video/") || WebPics.imageType(body) != null || MediaProviders.videoType(body) != null) return body;
            String js = new String(body, "UTF-8");
            String b64 = MediaProviders.b64In(js);
            if (b64 != null) return Base64.decode(b64, Base64.DEFAULT);
            String u = MediaProviders.urlIn(js);
            if (u != null) return Tools.WEB.bytes(u, 64 * 1024 * 1024);
            if (k == MediaProviders.Kind.VIDEO) { JSONObject o = new JSONObject(js); if (o.has("id")) return pollVideo(plan.url, o.getString("id"), key); }
            throw new Exception("the answer had no picture or video in it");
        }
        throw new Exception("too many redirects");
    }

    /** OpenAI-style async video job: GET {url}/{id} until completed, then GET {url}/{id}/content (up to ~6 minutes). */
    private static byte[] pollVideo(String base, String id, String key) throws Exception {
        String safe = id.replaceAll("[^A-Za-z0-9_.-]", "");
        for (int i = 0; i < 72; i++) {
            Thread.sleep(5000);
            HttpURLConnection h = open("GET", base + "/" + safe, key, 30000);
            if (h.getResponseCode() != 200) continue;
            JSONObject o = new JSONObject(new String(readAll(h.getInputStream(), 1 << 20), "UTF-8"));
            String st = o.optString("status");
            if (st.equals("failed") || st.equals("cancelled")) throw new Exception("the video job " + st);
            if (st.equals("completed") || st.equals("succeeded")) {
                HttpURLConnection c = open("GET", base + "/" + safe + "/content", key, 600000);
                if (c.getResponseCode() != 200) throw new Net.HttpError(c.getResponseCode(), "video download");
                return readAll(c.getInputStream(), 256 * 1024 * 1024);
            }
        }
        throw new Exception("the video took too long");
    }

    /** Test builds log Cloudflare's error text (never the token or account). */
    private static void cfError(String resp) {
        try { JSONArray e = new JSONObject(resp).optJSONArray("errors"); if (e != null && e.length() > 0) S.t("cloudflare error: " + e.getJSONObject(0).optString("message")); } catch (Exception ignored) {}
    }
}
