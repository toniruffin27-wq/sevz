package com.sourceai.sevz;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * v0.1.4: saved chats for the Library. One JSON file per app session in the app's private files (files/chats/),
 * never sent anywhere. Masked text only (callers pass Vault.mask'd text). Pure Java + org.json (unit-tested on the JVM).
 */
final class ChatStore {
    static final Pattern ID = Pattern.compile("^chat-\\d{8}-\\d{6}(?:-\\d{1,3})?$");
    static final int MAX_MESSAGES = 2000;

    final File dir;
    ChatStore(File filesDir) { dir = new File(filesDir, "chats"); }

    static final class Session {
        final String id, title; final long started; final int count;
        Session(String id, String title, long started, int count) { this.id = id; this.title = title; this.started = started; this.count = count; }
    }

    /** A fresh id for a new session (not yet written: an empty session leaves no file). */
    String newId(long now) {
        String base = "chat-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date(now));
        String id = base; int k = 1;
        while (new File(dir, id + ".json").exists() && k < 999) id = base + "-" + (k++);
        return id;
    }

    static boolean validId(String id) { return id != null && ID.matcher(id).matches(); }

    private File file(String id) {
        if (!validId(id)) throw new IllegalArgumentException("bad chat id");
        return new File(dir, id + ".json");
    }

    synchronized void append(String id, String who, String text, long time) throws Exception {
        if (text == null || text.trim().isEmpty()) return;
        JSONObject o = readObj(id);
        if (o == null) o = new JSONObject().put("id", id).put("started", time).put("messages", new JSONArray());
        JSONArray m = o.getJSONArray("messages");
        if (m.length() >= MAX_MESSAGES) return;
        m.put(new JSONObject().put("who", "me".equals(who) ? "me" : "sevz").put("text", text).put("time", time));
        if (!o.has("title") && "me".equals(who)) o.put("title", text.length() > 60 ? text.substring(0, 60).trim() + "…" : text.trim());
        write(id, o);
    }

    private void write(String id, JSONObject o) throws Exception {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new Exception("can't create chats folder");
        File f = file(id), tmp = new File(dir, id + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(o.toString().getBytes(StandardCharsets.UTF_8)); }
        if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw new Exception("can't save chat"); }
    }

    synchronized JSONObject readObj(String id) {
        try {
            File f = file(id);
            if (!f.isFile()) return null;
            return new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        } catch (Exception e) { return null; }
    }

    /** [who, text, time] rows of one saved chat, oldest first. */
    List<String[]> messages(String id) {
        List<String[]> out = new ArrayList<>();
        JSONObject o = readObj(id);
        if (o == null) return out;
        JSONArray m = o.optJSONArray("messages");
        if (m != null) for (int i = 0; i < m.length(); i++) {
            JSONObject x = m.optJSONObject(i); if (x == null) continue;
            out.add(new String[]{x.optString("who"), x.optString("text"), String.valueOf(x.optLong("time"))});
        }
        return out;
    }

    /** Saved chats, newest first. */
    List<Session> list() {
        List<Session> out = new ArrayList<>();
        File[] fs = dir.listFiles();
        if (fs == null) return out;
        Arrays.sort(fs, (a, b) -> stem(b).compareTo(stem(a)));   // by id: "chat-…-1" (later the same second) before "chat-…"
        for (File f : fs) {
            String n = f.getName();
            if (!n.endsWith(".json")) continue;
            String id = n.substring(0, n.length() - 5);
            if (!validId(id)) continue;
            JSONObject o = readObj(id);
            if (o == null) continue;
            JSONArray m = o.optJSONArray("messages");
            out.add(new Session(id, o.optString("title", "Chat"), o.optLong("started"), m == null ? 0 : m.length()));
        }
        return out;
    }

    private static String stem(File f) { String n = f.getName(); int i = n.lastIndexOf('.'); return i > 0 ? n.substring(0, i) : n; }

    /** Deletes one saved chat. Only ids that match the chat file pattern, only inside files/chats. */
    synchronized boolean delete(String id) {
        if (!validId(id)) return false;
        File f = file(id);
        return f.isFile() && f.delete();
    }
}
