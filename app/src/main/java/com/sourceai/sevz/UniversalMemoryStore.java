package com.sourceai.sevz;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.*;

/**
 * 0.1.29 Part 6 universal cross-app memory: one SQLite store on this tablet shared by Sevz, Great Source AI,
 * SourceBots and worker bots through the pinned-certificate {@link AuthBrokerService}. Every row keeps its
 * source app (the verified caller) and timestamp. Search = SQLite full-text (FTS5 when the platform SQLite
 * has it, FTS4 otherwise; {@link #ftsVersion()} reports which) + local hashed TF-IDF vectors stored as BLOBs,
 * ranked by {@link MemoryVectors#hybrid}. Nothing is sent anywhere.
 */
final class UniversalMemoryStore extends SQLiteOpenHelper {
    static final String DB = "universal_memory.db";
    static final int MAX_TEXT = 8000, SCAN = 600;
    private static UniversalMemoryStore inst;
    private String fts = "none";
    static synchronized UniversalMemoryStore get(Context c) { if (inst == null) inst = new UniversalMemoryStore(c.getApplicationContext()); return inst; }
    private UniversalMemoryStore(Context c) { super(c, DB, null, 1); }

    static final class Hit { final long id, ts; final String app, role, text; final double score; Hit(long i, String a, String r, String t, long s, double sc) { id = i; app = a; role = r; text = t; ts = s; score = sc; } }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE mem(id INTEGER PRIMARY KEY AUTOINCREMENT, app TEXT NOT NULL, role TEXT NOT NULL, text TEXT NOT NULL, ts INTEGER NOT NULL, vec BLOB)");
        db.execSQL("CREATE INDEX mem_ts ON mem(ts)");
        db.execSQL("CREATE TABLE df(term TEXT PRIMARY KEY, n INTEGER NOT NULL)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int o, int n) {}
    @Override public void onOpen(SQLiteDatabase db) {
        super.onOpen(db);
        if (!db.isReadOnly()) {
            try { db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS mem_fts USING fts5(text, content='mem', content_rowid='id')"); fts = "fts5"; }
            catch (Exception e5) {
                try { db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS mem_fts4 USING fts4(text)"); fts = "fts4"; } catch (Exception e4) { fts = "none"; }
            }
        }
    }
    String ftsVersion() { getWritableDatabase(); return fts; }

    private Map<String, Integer> dfFor(SQLiteDatabase db, Collection<String> terms) {
        Map<String, Integer> m = new HashMap<>();
        for (String t : terms) try (Cursor c = db.rawQuery("SELECT n FROM df WHERE term=?", new String[]{t})) { if (c.moveToFirst()) m.put(t, c.getInt(0)); }
        return m;
    }
    private int docs(SQLiteDatabase db) { try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM mem", null)) { return c.moveToFirst() ? c.getInt(0) : 0; } }

    /** Appends one memory row attributed to a verified source app. Returns the row id or -1. */
    synchronized long append(String app, String role, String text) {
        if (!MemoryVectors.validSource(app) || text == null || text.trim().isEmpty()) return -1;
        String t = text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text;
        String r = role == null || role.isEmpty() ? "note" : role.length() > 24 ? role.substring(0, 24) : role;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            Set<String> terms = new HashSet<>(MemoryVectors.tokens(t));
            for (String term : terms) { db.execSQL("INSERT OR IGNORE INTO df(term,n) VALUES(?,0)", new Object[]{term}); db.execSQL("UPDATE df SET n=n+1 WHERE term=?", new Object[]{term}); }
            float[] v = MemoryVectors.embed(t, dfFor(db, terms), docs(db) + 1);
            ContentValues cv = new ContentValues(); cv.put("app", app); cv.put("role", r); cv.put("text", t); cv.put("ts", System.currentTimeMillis()); cv.put("vec", MemoryVectors.toBytes(v));
            long id = db.insert("mem", null, cv);
            if (id >= 0) {
                if ("fts5".equals(fts)) db.execSQL("INSERT INTO mem_fts(rowid, text) VALUES(?, ?)", new Object[]{id, t});
                else if ("fts4".equals(fts)) db.execSQL("INSERT INTO mem_fts4(docid, text) VALUES(?, ?)", new Object[]{id, t});
            }
            db.setTransactionSuccessful(); return id;
        } catch (Exception e) { return -1; }
        finally { db.endTransaction(); }
    }

    /** Hybrid full-text + vector search over the shared memory. */
    synchronized List<Hit> search(String query, int limit) {
        int lim = Math.max(1, Math.min(50, limit));
        SQLiteDatabase db = getReadableDatabase();
        Map<Long, Integer> ftsRank = new HashMap<>();
        String m = MemoryVectors.ftsQuery(query);
        if (m != null) {
            String sql = "fts5".equals(fts) ? "SELECT rowid FROM mem_fts WHERE mem_fts MATCH ? ORDER BY bm25(mem_fts) LIMIT 50"
                    : "fts4".equals(fts) ? "SELECT docid FROM mem_fts4 WHERE mem_fts4 MATCH ? LIMIT 50" : null;
            if (sql != null) try (Cursor c = db.rawQuery(sql, new String[]{m})) { int i = 0; while (c.moveToNext()) ftsRank.put(c.getLong(0), i++); } catch (Exception ignored) {}
        }
        List<String> qt = MemoryVectors.tokens(query);
        float[] qv = MemoryVectors.embed(query, dfFor(db, qt), docs(db));
        List<Hit> out = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        try (Cursor c = db.rawQuery("SELECT id, app, role, text, ts, vec FROM mem ORDER BY ts DESC LIMIT " + SCAN, null)) {
            while (c.moveToNext()) { long id = c.getLong(0); seen.add(id); Integer fr = ftsRank.get(id); double s = MemoryVectors.hybrid(MemoryVectors.cosine(qv, MemoryVectors.fromBytes(c.getBlob(5))), fr == null ? -1 : fr); if (s > 0.05) out.add(new Hit(id, c.getString(1), c.getString(2), c.getString(3), c.getLong(4), s)); }
        }
        for (Map.Entry<Long, Integer> e : ftsRank.entrySet()) if (!seen.contains(e.getKey()))   // older FTS hits beyond the vector scan window
            try (Cursor c = db.rawQuery("SELECT id, app, role, text, ts, vec FROM mem WHERE id=?", new String[]{String.valueOf(e.getKey())})) { if (c.moveToFirst()) out.add(new Hit(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4), MemoryVectors.hybrid(MemoryVectors.cosine(qv, MemoryVectors.fromBytes(c.getBlob(5))), e.getValue()))); }
        Collections.sort(out, (a, b) -> Double.compare(b.score, a.score));
        return out.size() > lim ? new ArrayList<>(out.subList(0, lim)) : out;
    }
    synchronized List<Hit> recent(int limit) {
        int lim = Math.max(1, Math.min(200, limit)); List<Hit> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id, app, role, text, ts FROM mem ORDER BY ts DESC LIMIT " + lim, null)) { while (c.moveToNext()) out.add(new Hit(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4), 0)); }
        return out;
    }
    synchronized int count() { return docs(getReadableDatabase()); }

    /** 0.1.30 Priority 4: On-demand query to SourceBots' cert-pinned ContentProvider for multi-year transcripts & shared memory. */
    static List<Hit> querySourceBots(Context c, String query, int limit) {
        List<Hit> out = new ArrayList<>();
        if (c == null || !EcosystemBus.peerPinned(c, EcosystemAuthBroker.PKG_SOURCEBOTS)) return out;
        int lim = Math.max(1, Math.min(50, limit));
        String[] uris = {
                "content://com.sourceai.sourcebots.memory/entries",
                "content://com.sourceai.sourcebots.memory/transcripts"
        };
        for (String u : uris) {
            try (Cursor cur = c.getContentResolver().query(
                    android.net.Uri.parse(u),
                    null,
                    query == null || query.trim().isEmpty() ? null : query.trim(),
                    new String[]{String.valueOf(lim)},
                    null)) {
                if (cur == null) continue;
                int iText = cur.getColumnIndex("text");
                int iRole = cur.getColumnIndex("role");
                int iTs = cur.getColumnIndex("ts");
                int iId = cur.getColumnIndex("id");
                while (cur.moveToNext() && out.size() < lim) {
                    String txt = iText >= 0 ? cur.getString(iText) : "";
                    if (txt == null || txt.trim().isEmpty()) continue;
                    long id = iId >= 0 ? cur.getLong(iId) : 0;
                    String role = iRole >= 0 ? cur.getString(iRole) : "sourcebots";
                    long ts = iTs >= 0 ? cur.getLong(iTs) : 0;
                    out.add(new Hit(id, EcosystemAuthBroker.PKG_SOURCEBOTS, role, txt, ts, 0.85));
                }
            } catch (Throwable ignored) {}
        }
        return out;
    }

    /** Unified search across SEVZ's local FTS+vector store AND SourceBots' cert-pinned transcript/memory provider. */
    synchronized List<Hit> searchEcosystem(Context c, String query, int limit) {
        List<Hit> merged = new ArrayList<>(search(query, limit));
        merged.addAll(querySourceBots(c, query, Math.max(4, limit / 2)));
        Collections.sort(merged, (a, b) -> Double.compare(b.score, a.score));
        return merged.size() > limit ? new ArrayList<>(merged.subList(0, limit)) : merged;
    }

    static String toJson(List<Hit> hits) {
        JSONArray a = new JSONArray();
        try { for (Hit h : hits) a.put(new JSONObject().put("id", h.id).put("app", h.app).put("role", h.role).put("text", h.text).put("ts", h.ts).put("score", Math.round(h.score * 1000) / 1000.0)); } catch (Exception ignored) {}
        return a.toString();
    }
}
