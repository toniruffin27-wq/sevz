package com.sourceai.sevz;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * v0.1.12: Sev's long-term memory about Kate. App-private file (files/sev-memory.bin), the whole list encrypted with
 * the Android Keystore AES-256-GCM key (Vault). Never backed up (allowBackup=false), never leaves the tablet; only the
 * few most relevant notes go with a request to Sev core on 127.0.0.1. Secret-looking text is never saved.
 */
final class MemoryStore {
    private MemoryStore() {}
    private static List<MemoryRank.Item> cache;

    private static File file() { return new File(S.app.getFilesDir(), "sev-memory.bin"); }

    static synchronized List<MemoryRank.Item> all() {
        if (cache != null) return new ArrayList<>(cache);
        List<MemoryRank.Item> out = new ArrayList<>();
        try {
            File f = file();
            if (f.exists()) {
                byte[] b = new byte[(int) f.length()];
                try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { int n = 0; while (n < b.length) { int r = in.read(b, n, b.length - n); if (r < 0) break; n += r; } }
                JSONArray a = new JSONArray(Vault.dec(new String(b, "UTF-8")));
                for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); out.add(new MemoryRank.Item(o.getString("id"), o.getString("t"), o.optLong("at"))); }
            }
        } catch (Exception e) { S.t("memory: couldn't read (" + e.getClass().getSimpleName() + ")"); }
        cache = out;
        return new ArrayList<>(out);
    }

    private static void write(List<MemoryRank.Item> items) throws Exception {
        JSONArray a = new JSONArray();
        for (MemoryRank.Item it : items) a.put(new JSONObject().put("id", it.id).put("t", it.text).put("at", it.at));
        File tmp = new File(S.app.getFilesDir(), "sev-memory.tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(Vault.enc(a.toString()).getBytes("UTF-8")); }
        if (!tmp.renameTo(file())) throw new Exception("couldn't save memory");
        cache = new ArrayList<>(items);
    }

    /** Saves a note; returns null when saved, or the reason it wasn't. */
    static synchronized String add(String text) {
        String t = MemoryRank.clean(text);
        if (t == null) return text != null && MemoryRank.looksSecret(text) ? "That looks like a password, PIN, code or card number, so I didn't save it." : "There's nothing to remember.";
        List<MemoryRank.Item> l = all();
        for (MemoryRank.Item it : l) if (it.text.equalsIgnoreCase(t)) return null;
        l.add(new MemoryRank.Item(Long.toString(System.currentTimeMillis(), 36), t, System.currentTimeMillis()));
        try { write(l); return null; } catch (Exception e) { return "I couldn't save it: " + e.getMessage(); }
    }

    static synchronized String edit(String id, String text) {
        String t = MemoryRank.clean(text);
        if (t == null) return text != null && MemoryRank.looksSecret(text) ? "That looks like a password, PIN, code or card number, so I didn't save it." : "A memory can't be empty. Use Delete instead.";
        List<MemoryRank.Item> l = all();
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(id)) l.set(i, new MemoryRank.Item(id, t, System.currentTimeMillis()));
        try { write(l); return null; } catch (Exception e) { return "I couldn't save it: " + e.getMessage(); }
    }

    static synchronized void delete(String id) {
        List<MemoryRank.Item> l = all(), out = new ArrayList<>();
        for (MemoryRank.Item it : l) if (!it.id.equals(id)) out.add(it);
        try { write(out); } catch (Exception ignored) {}
    }

    static synchronized void deleteAll() { file().delete(); cache = new ArrayList<>(); }

    /** The memory block for one request (about 300 tokens at most), or "". */
    static String blockFor(String said) {
        if (S.app == null) return "";
        try { return MemoryRank.block(all(), said, MemoryRank.BUDGET_TOKENS); } catch (Exception e) { return ""; }
    }
}
