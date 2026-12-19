package com.sourceai.sevz;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.1.30 Priority 5: Persistent FIFO queue for voice/text turns submitted while Sevz core is busy or
 * reconnecting. Survives process restarts and drains strictly in order. Pure Java (unit-tested).
 */
final class TurnQueue {
    static final int MAX_ITEMS = 64;

    static final class Item {
        final String id, text, source;
        final long queuedAt;
        Item(String id, String text, String source, long queuedAt) {
            this.id = id; this.text = text; this.source = source; this.queuedAt = queuedAt;
        }
    }

    private final File file;
    TurnQueue(File file) { this.file = file; }

    synchronized Item enqueue(String text, String source) {
        if (text == null || text.trim().isEmpty()) return null;
        List<Item> all = load();
        long now = System.currentTimeMillis();
        Item it = new Item("q_" + now + "_" + all.size(), text.trim(), source == null ? "voice" : source, now);
        all.add(it);
        while (all.size() > MAX_ITEMS) all.remove(0);
        save(all);
        return it;
    }

    synchronized Item poll() {
        List<Item> all = load();
        if (all.isEmpty()) return null;
        Item first = all.remove(0);
        save(all);
        return first;
    }

    synchronized List<Item> snapshot() { return load(); }
    synchronized int size() { return load().size(); }
    synchronized void clear() { save(new ArrayList<>()); }

    private List<Item> load() {
        List<Item> out = new ArrayList<>();
        if (file == null || !file.isFile()) return out;
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[(int) Math.min(file.length(), 1024 * 1024)];
            int n = in.read(buf);
            if (n <= 0) return out;
            JSONArray a = new JSONArray(new String(buf, 0, n, StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String txt = o.optString("text", "").trim();
                if (!txt.isEmpty()) {
                    out.add(new Item(o.optString("id", ""), txt, o.optString("source", "voice"), o.optLong("ts", 0)));
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private void save(List<Item> items) {
        if (file == null) return;
        try {
            File p = file.getParentFile();
            if (p != null) p.mkdirs();
            JSONArray a = new JSONArray();
            for (Item it : items) {
                a.put(new JSONObject().put("id", it.id).put("text", it.text).put("source", it.source).put("ts", it.queuedAt));
            }
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(a.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {}
    }
}
