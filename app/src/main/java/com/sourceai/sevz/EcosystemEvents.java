package com.sourceai.sevz;

import org.json.JSONObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * 0.1.30 Priority 4: Real-time single-ecosystem event & zero-reauth handoff protocol shared across
 * SEVZ, SourceBots, and Great Source AI. Pure Java (unit-tested); Android transport lives in {@link EcosystemBus}.
 */
final class EcosystemEvents {
    private EcosystemEvents() {}
    static final int VERSION = 1;
    static final String ACTION_EVENT = "com.sourceai.action.ECOSYSTEM_EVENT";
    static final String ACTION_HANDOFF = "com.sourceai.action.ECOSYSTEM_HANDOFF";
    static final String EXTRA_EVENT = "ecosystem_event_json";
    static final String EXTRA_HANDOFF = "ecosystem_handoff_json";
    static final String EXTRA_FROM = "ecosystem_from_pkg";

    static final String MEMORY_FACT = "memory_fact";
    static final String ITEM_DELETED = "item_deleted";
    static final String STATUS = "status";
    static final String HANDOFF = "handoff";
    static final String BOT_CHANGED = "bot_changed";
    static final String CI_HEALED = "ci_healed";

    static final long MAX_AGE_MS = 5 * 60_000L;
    static final long MAX_SKEW_MS = 60_000L;
    static final int MAX_BYTES = 16_384;

    static final Set<String> APPS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            EcosystemAuthBroker.PKG_SEVZ,
            EcosystemAuthBroker.PKG_GSAI,
            EcosystemAuthBroker.PKG_SOURCEBOTS,
            EcosystemAuthBroker.PKG_SOURCEHUB
    )));

    static final class Event {
        final String from, kind;
        final JSONObject data;
        final long ts;
        Event(String from, String kind, JSONObject data, long ts) {
            this.from = from; this.kind = kind;
            this.data = data == null ? new JSONObject() : data;
            this.ts = ts;
        }
        String encode() {
            try {
                return new JSONObject()
                        .put("v", VERSION)
                        .put("from", from)
                        .put("kind", kind)
                        .put("data", data)
                        .put("ts", ts)
                        .toString();
            } catch (Exception e) { return "{}"; }
        }
    }

    static Event decodeEvent(String json, String verifiedSender, long now) {
        if (json == null || verifiedSender == null || json.length() > MAX_BYTES) return null;
        if (!APPS.contains(verifiedSender)) return null;
        try {
            JSONObject o = new JSONObject(json);
            if (o.optInt("v") != VERSION) return null;
            if (!verifiedSender.equals(o.optString("from"))) return null;
            String kind = o.optString("kind", "");
            if (kind.isEmpty()) return null;
            long ts = o.optLong("ts", 0);
            if (ts <= 0 || now - ts > MAX_AGE_MS || ts - now > MAX_SKEW_MS) return null;
            return new Event(verifiedSender, kind, o.optJSONObject("data"), ts);
        } catch (Exception e) { return null; }
    }

    static final class Handoff {
        final String from, chatId, title, summary;
        final long memoryCursor, ts;
        Handoff(String from, String chatId, String title, String summary, long cursor, long ts) {
            this.from = from; this.chatId = chatId; this.title = title; this.summary = summary;
            this.memoryCursor = cursor; this.ts = ts;
        }
        String encode() {
            try {
                return new JSONObject()
                        .put("v", VERSION)
                        .put("from", from)
                        .put("chatId", chatId)
                        .put("title", title)
                        .put("summary", summary)
                        .put("memoryCursor", memoryCursor)
                        .put("ts", ts)
                        .toString();
            } catch (Exception e) { return "{}"; }
        }
    }

    static Handoff decodeHandoff(String json, String verifiedSender, long now) {
        if (json == null || verifiedSender == null || json.length() > MAX_BYTES) return null;
        if (!APPS.contains(verifiedSender)) return null;
        try {
            JSONObject o = new JSONObject(json);
            if (o.optInt("v") != VERSION || !verifiedSender.equals(o.optString("from"))) return null;
            long ts = o.optLong("ts", 0);
            if (ts <= 0 || now - ts > MAX_AGE_MS || ts - now > MAX_SKEW_MS) return null;
            return new Handoff(verifiedSender, o.optString("chatId"), o.optString("title"), o.optString("summary"), o.optLong("memoryCursor"), ts);
        } catch (Exception e) { return null; }
    }

    static String appLabel(String pkg) {
        if (EcosystemAuthBroker.PKG_SEVZ.equals(pkg)) return "SEVZ";
        if (EcosystemAuthBroker.PKG_SOURCEBOTS.equals(pkg)) return "SourceBots";
        if (EcosystemAuthBroker.PKG_GSAI.equals(pkg)) return "Great Source AI";
        if (EcosystemAuthBroker.PKG_SOURCEHUB.equals(pkg)) return "SourceHub";
        return "Source";
    }

    static String summarize(Event e) {
        if (e == null) return "";
        String app = appLabel(e.from);
        switch (e.kind) {
            case MEMORY_FACT: return app + " saved memory: " + clip(e.data.optString("text", ""), 120);
            case ITEM_DELETED: return app + " deleted " + e.data.optString("kind", "item") + ": " + clip(e.data.optString("name", ""), 80);
            case BOT_CHANGED: return app + " updated bot: " + clip(e.data.optString("name", ""), 80);
            case CI_HEALED: return app + " self-healed CI: " + clip(e.data.optString("summary", ""), 100);
            case STATUS: return app + ": " + clip(e.data.optString("text", "status changed"), 120);
            case HANDOFF: return app + " handed this conversation over";
            default: return app + " update";
        }
    }

    static String clip(String s, int n) {
        s = s == null ? "" : s.replaceAll("\\s+", " ").trim();
        return s.length() > n ? s.substring(0, n - 1) + "\u2026" : s;
    }
}
