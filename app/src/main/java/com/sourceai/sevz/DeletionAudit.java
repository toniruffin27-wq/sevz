package com.sourceai.sevz;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 0.1.30 Priority 5: Readable Deletion Audit log (pure Java, unit-tested).
 * Records every deletion attempt (bots, memories, files) with timestamp, actor, spoken confirmation
 * status, and outcome, and formats human-readable rows for Command Center & Settings UI.
 */
final class DeletionAudit {
    static final class Entry {
        final long ts;
        final String kind, name, actor, outcome;
        final boolean spokenConfirmed;
        Entry(long ts, String kind, String name, String actor, boolean spokenConfirmed, String outcome) {
            this.ts = ts; this.kind = kind; this.name = name; this.actor = actor;
            this.spokenConfirmed = spokenConfirmed; this.outcome = outcome;
        }
        String formatReadable() {
            String when = new SimpleDateFormat("MMM d, HH:mm", Locale.US).format(new Date(ts));
            String conf = spokenConfirmed ? "spoken \"yes, delete it\"" : "cancelled / not confirmed";
            return when + " · " + kind + " \"" + name + "\" · " + outcome + " (" + conf + " · " + actor + ")";
        }
    }

    private final File file;
    DeletionAudit(File file) { this.file = file; }

    synchronized void record(String kind, String name, String actor, boolean spokenConfirmed, String outcome) {
        if (file == null) return;
        try {
            File p = file.getParentFile();
            if (p != null) p.mkdirs();
            JSONObject o = new JSONObject()
                    .put("ts", System.currentTimeMillis())
                    .put("kind", kind == null ? "item" : kind)
                    .put("name", name == null ? "" : name)
                    .put("actor", actor == null ? "Kate" : actor)
                    .put("spoken", spokenConfirmed)
                    .put("outcome", outcome == null ? "unknown" : outcome);
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write((o.toString() + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {}
    }

    synchronized List<Entry> recent(int limit) {
        List<Entry> out = new ArrayList<>();
        if (file == null || !file.isFile()) return out;
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;
                JSONObject o = new JSONObject(line);
                out.add(new Entry(
                        o.optLong("ts", 0),
                        o.optString("kind", "item"),
                        o.optString("name", ""),
                        o.optString("actor", "Kate"),
                        o.optBoolean("spoken", false),
                        o.optString("outcome", "")
                ));
            }
        } catch (Throwable ignored) {}
        Collections.reverse(out);
        if (limit > 0 && out.size() > limit) return new ArrayList<>(out.subList(0, limit));
        return out;
    }

    synchronized String readableSummary(int limit) {
        List<Entry> rows = recent(limit);
        if (rows.isEmpty()) return "No deletions recorded yet.";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(rows.get(i).formatReadable());
        }
        return sb.toString();
    }
}
