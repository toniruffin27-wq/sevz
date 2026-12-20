package com.sourceai.sevz;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** HTTP for Sevz: allowlisted, https only, no redirects, request bodies scrubbed of vault secrets before sending. */
public final class Net {
    private Net() {}

    public static class HttpError extends Exception {
        public final int code;
        public HttpError(int code, String msg) { super("HTTP " + code + ": " + msg); this.code = code; }
    }

    static HttpURLConnection open(String method, String url, String key, int readTimeoutMs) throws Exception {
        NetPolicy.check(url);
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setRequestMethod(method);
        c.setConnectTimeout(20000);
        c.setReadTimeout(readTimeoutMs);
        c.setRequestProperty("User-Agent", "SourceAISevz/" + BuildConfig.VERSION_NAME + " (Android; personal)");
        c.setRequestProperty("X-Title", "Source AI Sevz");
        if (key != null && !key.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + key);
        if (SourceCloudBridge.isBridgeUrl(url)) c.setRequestProperty(SourceCloudBridge.CLIENT_HEADER, SourceCloudBridge.CLIENT_VALUE);   // v0.1.33: zero-paste bridge
        return c;
    }

    static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
            char[] buf = new char[8192]; int n;
            while ((n = br.read(buf)) > 0) sb.append(buf, 0, n);
        }
        return sb.toString();
    }

    static String errorMessage(String resp) {
        String msg = resp;
        try {
            JSONObject j = new JSONObject(resp);
            Object err = j.opt("error");
            if (err instanceof JSONObject) msg = ((JSONObject) err).optString("message", resp);
            else if (err != null) msg = err.toString();
        } catch (Exception ignored) {}
        msg = msg == null ? "" : msg.trim();
        return msg.length() > 400 ? msg.substring(0, 400) + "…" : msg;
    }

    public static JSONObject getJson(String url, String key) throws Exception {
        HttpURLConnection c = open("GET", url, key, 60000);
        int code = c.getResponseCode();
        if (code < 200 || code >= 300) throw new HttpError(code, errorMessage(readAll(c.getErrorStream())));
        return new JSONObject(readAll(c.getInputStream()));
    }

    /** Fetch raw bytes (for images). Uses image fetch policy which allows any HTTPS host but blocks local addresses. */
    public static byte[] getBytes(String url) throws Exception {
        NetPolicy.checkImageFetch(url);
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setRequestMethod("GET");
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setRequestProperty("User-Agent", "SourceAISevz/" + BuildConfig.VERSION_NAME + " (Android; personal)");
        int code = c.getResponseCode();
        if (code < 200 || code >= 300) throw new HttpError(code, errorMessage(readAll(c.getErrorStream())));
        String ct = c.getContentType();
        if (ct == null || !ct.startsWith("image/")) throw new HttpError(code, "Not an image: " + ct);
        try (InputStream is = c.getInputStream()) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        }
    }

    /** The exact bytes that would leave the phone for a chat request: vault secrets replaced by their placeholders. */
    public static String outgoingBody(JSONObject body) {
        String s = Vault.scrub(body.toString());
        if (BuildConfig.TEST_HOOKS) TestLog.body(s);
        return s;
    }

    public interface StreamListener { void onDelta(String text); }

    /** Streaming chat completion (SSE) that also accumulates OpenAI-format tool_calls deltas. */
    public static class Stream {
        private volatile HttpURLConnection conn;
        private volatile boolean cancelled;
        public void cancel() { cancelled = true; HttpURLConnection c = conn; if (c != null) new Thread(c::disconnect).start(); }
        public boolean isCancelled() { return cancelled; }

        /** Returns the assistant message {content, tool_calls?}. */
        public JSONObject run(String endpoint, String key, JSONObject body, StreamListener l) throws Exception {
            StringBuilder out = new StringBuilder();
            JSONArray calls = new JSONArray();
            boolean inThink = false;
            HttpURLConnection c = open("POST", endpoint, key, 180000);
            conn = c;
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Accept", "text/event-stream");
            try {
                try (OutputStream os = c.getOutputStream()) { os.write(outgoingBody(body).getBytes("UTF-8")); }
                int code = c.getResponseCode();
                if (code < 200 || code >= 300) throw new HttpError(code, errorMessage(readAll(c.getErrorStream())));
                BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                String line;
                while (!cancelled && (line = br.readLine()) != null) {
                    if (line.isEmpty() || line.startsWith(":") || !line.startsWith("data:")) continue;
                    String data = line.substring(5).trim();
                    if (data.equals("[DONE]")) break;
                    JSONObject j;
                    try { j = new JSONObject(data); } catch (Exception e) { continue; }
                    if (j.has("error")) {
                        JSONObject e = j.optJSONObject("error");
                        throw new HttpError(e != null ? e.optInt("code", 500) : 500, e != null ? e.optString("message", "stream error") : "stream error");
                    }
                    JSONArray ch = j.optJSONArray("choices");
                    if (ch == null || ch.length() == 0) continue;
                    JSONObject delta = ch.getJSONObject(0).optJSONObject("delta");
                    if (delta == null) continue;
                    String reasoning = delta.optString("reasoning", "");
                    if (!reasoning.isEmpty() && !"null".equals(reasoning)) inThink = true;   // reasoning is not shown
                    String piece = delta.optString("content", "");
                    if (!piece.isEmpty() && !"null".equals(piece)) { out.append(piece); if (l != null) l.onDelta(piece); }
                    JSONArray tc = delta.optJSONArray("tool_calls");
                    if (tc != null) for (int i = 0; i < tc.length(); i++) {
                        JSONObject d = tc.getJSONObject(i);
                        int idx = d.optInt("index", i);
                        while (calls.length() <= idx) calls.put(new JSONObject().put("type", "function")
                                .put("function", new JSONObject().put("name", "").put("arguments", "")));
                        JSONObject acc = calls.getJSONObject(idx);
                        if (d.has("id") && !d.isNull("id")) acc.put("id", d.getString("id"));
                        JSONObject f = d.optJSONObject("function");
                        if (f != null) {
                            JSONObject af = acc.getJSONObject("function");
                            if (f.has("name") && !f.isNull("name")) af.put("name", af.getString("name") + f.getString("name"));
                            if (f.has("arguments") && !f.isNull("arguments")) af.put("arguments", af.getString("arguments") + f.getString("arguments"));
                        }
                    }
                }
                br.close();
            } catch (Exception e) {
                if (!cancelled) throw e;
            } finally { conn = null; }
            String text = out.toString().replaceAll("(?s)<think>.*?</think>", "").trim();
            JSONObject msg = new JSONObject().put("role", "assistant").put("content", text);
            if (calls.length() > 0) {
                for (int i = 0; i < calls.length(); i++) if (!calls.getJSONObject(i).has("id")) calls.getJSONObject(i).put("id", "call_" + i);
                msg.put("tool_calls", calls);
            }
            return msg;
        }
    }
}
