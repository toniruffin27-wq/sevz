package com.sourceai.sevz;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * v0.1.4: talks to Sev's screen (screen.py in Termux, loopback only: http://127.0.0.1:8090) for the Library:
 * list pictures (/gallery) and videos (/videos), fetch a file (/img/, /vid/), check a file exists, delete one (POST /delete).
 * The host is fixed to 127.0.0.1 and can't be changed. Pure Java (unit-tested on the JVM against the real screen.py).
 */
final class SevScreen {
    private SevScreen() {}

    static final String HOST = "127.0.0.1";
    static volatile int port = 8090;          // tests point this at a test port; always loopback
    static final int CONNECT_MS = 2500, READ_MS = 20000;
    static final int MAX_BYTES = 64 * 1024 * 1024;
    static final String NOT_RUNNING = "Sev's screen isn't running in Termux. Start Sev with: sh ~/sev/sev-start";

    static final class Item {
        final String name, alt; final long mtime, size; final boolean video;
        Item(String name, String alt, long mtime, long size, boolean video) { this.name = name; this.alt = alt; this.mtime = mtime; this.size = size; this.video = video; }
    }

    static final class ScreenError extends Exception { ScreenError(String m) { super(m); } }

    static String base() { return "http://" + HOST + ":" + port; }
    static String imgUrl(String name) { return base() + "/img/" + enc(name); }
    static String vidUrl(String name) { return base() + "/vid/" + enc(name); }

    static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8").replace("+", "%20"); } catch (Exception e) { return s; }
    }

    private static HttpURLConnection open(String path, String method) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(base() + path).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(CONNECT_MS);
        c.setReadTimeout(READ_MS);
        c.setUseCaches(false);
        c.setInstanceFollowRedirects(false);
        return c;
    }

    static List<Item> pictures() throws ScreenError { return list("/gallery", false); }
    static List<Item> videos() throws ScreenError { return list("/videos", true); }

    private static List<Item> list(String path, boolean video) throws ScreenError {
        List<Item> out = new ArrayList<>();
        HttpURLConnection c = null;
        try {
            c = open(path, "GET");
            int code = c.getResponseCode();
            if (code == 404 && video) return out;   // an older screen.py (core v3) has no /videos: no videos to show
            if (code != 200) throw new ScreenError("Sev's screen answered " + code + ".");
            JSONObject o = new JSONObject(new String(readAll(c.getInputStream(), 2 * 1024 * 1024), StandardCharsets.UTF_8));
            JSONArray a = o.optJSONArray("items");
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject it = a.getJSONObject(i);
                String n = it.optString("name");
                if (video ? !PicRef.safeVideo(n) : !PicRef.safe(n)) continue;
                out.add(new Item(n, it.optString("alt", PicRef.alt(n)), it.optLong("mtime"), it.optLong("size", -1), video));
            }
            return out;
        } catch (ScreenError e) { throw e; }
        catch (java.net.ConnectException | java.net.SocketTimeoutException e) { throw new ScreenError(NOT_RUNNING); }
        catch (Exception e) { throw new ScreenError(NOT_RUNNING + " (" + e.getClass().getSimpleName() + ")"); }
        finally { if (c != null) c.disconnect(); }
    }

    /** The picture's bytes from /img/&lt;name&gt; (videos are streamed, not fetched whole). */
    static byte[] fetch(String name) throws ScreenError {
        if (!PicRef.safe(name)) throw new ScreenError("That isn't a picture name I can open.");
        return fetchPath("/img/" + enc(name));
    }

    static byte[] fetchVideo(String name) throws ScreenError {
        if (!PicRef.safeVideo(name)) throw new ScreenError("That isn't a video name I can open.");
        return fetchPath("/vid/" + enc(name));
    }

    private static byte[] fetchPath(String path) throws ScreenError {
        HttpURLConnection c = null;
        try {
            c = open(path, "GET");
            int code = c.getResponseCode();
            if (code == 404) throw new ScreenError("That file isn't in Sev's folder any more.");
            if (code != 200) throw new ScreenError("Sev's screen answered " + code + ".");
            return readAll(c.getInputStream(), MAX_BYTES);
        } catch (ScreenError e) { throw e; }
        catch (java.net.ConnectException | java.net.SocketTimeoutException e) { throw new ScreenError(NOT_RUNNING); }
        catch (Exception e) { throw new ScreenError(NOT_RUNNING + " (" + e.getClass().getSimpleName() + ")"); }
        finally { if (c != null) c.disconnect(); }
    }

    /** true only if Sev's screen confirms the picture file is there (HEAD /img/&lt;name&gt; = 200). */
    static boolean exists(String name) {
        if (!PicRef.safe(name)) return false;
        HttpURLConnection c = null;
        try {
            c = open("/img/" + enc(name), "HEAD");
            c.setConnectTimeout(1500); c.setReadTimeout(3000);
            return c.getResponseCode() == 200;
        } catch (Exception e) { return false; }
        finally { if (c != null) c.disconnect(); }
    }

    /** v0.1.7: true only if Sev's screen confirms the clip file is there (HEAD /vid/&lt;name&gt; = 200 or 206). */
    static boolean existsVideo(String name) {
        if (!PicRef.safeVideo(name)) return false;
        HttpURLConnection c = null;
        try {
            c = open("/vid/" + enc(name), "HEAD");
            c.setConnectTimeout(1500); c.setReadTimeout(3000);
            int code = c.getResponseCode();
            return code == 200 || code == 206;
        } catch (Exception e) { return false; }
        finally { if (c != null) c.disconnect(); }
    }

    /** v0.1.7: copies a clip from Sev's folder into the app's cache (played from the file: no streaming, works with Share). */
    static java.io.File cacheVideo(android.content.Context ctx, String name) throws ScreenError {
        if (!PicRef.safeVideo(name)) throw new ScreenError("That isn't a clip name I can open.");
        java.io.File dir = new java.io.File(ctx.getCacheDir(), "share");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new ScreenError("Couldn't make a cache folder.");
        java.io.File f = new java.io.File(dir, name);
        if (f.isFile() && f.length() > 0) return f;
        byte[] b = fetchVideo(name);
        java.io.File tmp = new java.io.File(dir, name + ".part");
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) { o.write(b); }
        catch (Exception e) { tmp.delete(); throw new ScreenError("Couldn't keep a copy of the clip: " + e.getMessage()); }
        if (!tmp.renameTo(f)) { tmp.delete(); throw new ScreenError("Couldn't keep a copy of the clip."); }
        return f;
    }

    /** Deletes one picture/video in the Sev folders through screen.py. Returns null when deleted, else a plain reason. */
    static String delete(String name, boolean video) {
        if (video ? !PicRef.safeVideo(name) : !PicRef.safe(name)) return "That isn't a file name I can delete.";
        HttpURLConnection c = null;
        try {
            c = open("/delete", "POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("X-Sev-Delete", "1");
            byte[] body = new JSONObject().put("name", name).put("kind", video ? "video" : "image").toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(body.length);
            try (OutputStream o = c.getOutputStream()) { o.write(body); }
            int code = c.getResponseCode();
            if (code == 200) return null;
            if (code == 404) {
                InputStream es = c.getErrorStream();
                String t = es == null ? "" : new String(readAll(es, 4096), StandardCharsets.UTF_8);
                return t.contains("\"message\"") ? "That file isn't in Sev's folder any more." : "Sev's screen is older and can't delete yet. Install the Sev core v4 update, then try again.";
            }
            return "Sev's screen refused (" + code + ").";
        } catch (java.net.ConnectException | java.net.SocketTimeoutException e) { return NOT_RUNNING; }
        catch (Exception e) { return NOT_RUNNING + " (" + e.getClass().getSimpleName() + ")"; }
        finally { if (c != null) c.disconnect(); }
    }

    static boolean healthy() {
        HttpURLConnection c = null;
        try { c = open("/health", "GET"); c.setConnectTimeout(1500); c.setReadTimeout(3000); return c.getResponseCode() == 200; }
        catch (Exception e) { return false; }
        finally { if (c != null) c.disconnect(); }
    }

    static byte[] readAll(InputStream in, int max) throws Exception {
        try (InputStream i = in) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[65536]; int n;
            while ((n = i.read(buf)) > 0) { b.write(buf, 0, n); if (b.size() > max) throw new Exception("too large"); }
            return b.toByteArray();
        }
    }
}
