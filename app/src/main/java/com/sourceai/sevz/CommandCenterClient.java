package com.sourceai.sevz;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SEVZ Command Center orchestration. 0.1.27: talks to the REAL SourceBots loopback API
 * (v0.8.9+ BotHttpServer on 127.0.0.1:8097, "Authorization: Bearer <token>"):
 * GET /health, POST /bots, GET /bots, POST /bots/{id}/prompts, GET /bots/{id}/transcript,
 * GET /bots/{id}/status (+ GET /turns/{turnId}), POST /bots/{id}/schedule, and the confirmed-only
 * DELETE /bots/{id}?confirmed=true. Great Source AI has no loopback API, so it is an app-launch
 * target (opened by package) instead of a fake HTTP port. Status lines are plain words; raw
 * internal IDs are hidden unless Kate asks for them.
 */
public final class CommandCenterClient {
    public interface Transport { /** returns body, or throws on failure (non-2xx included) */ String call(String method, String url, String bearer, String body) throws Exception; }
    /** SourceBots BotHttpServer.DEFAULT_PORT (v0.8.9 / v0.8.10 / v0.8.11). */
    public static final int SOURCEBOTS_PORT = 8097;
    public static final String SOURCEBOTS_BASE = "http://127.0.0.1:" + SOURCEBOTS_PORT;
    /** The six SourceBots endpoints (method + path pattern). */
    public static final String[] SOURCEBOTS_ENDPOINTS = {"POST /bots", "GET /bots", "POST /bots/{id}/prompts", "GET /bots/{id}/transcript", "GET /bots/{id}/status", "POST /bots/{id}/schedule"};
    public static final String GREAT_SOURCE_PKG = "com.unfiltered.chat", SOURCEBOTS_PKG = "com.sourcebots.app";

    public static final class Target {
        public final String name, internalId, baseUrl, pkg;
        public Target(String n, String id, String u) { this(n, id, u, null); }
        public Target(String n, String id, String u, String pkg) { name = n; internalId = id; baseUrl = u; this.pkg = pkg; }
        public boolean hasApi() { return baseUrl != null; }
    }
    /** One SourceBots runtime bot as listed by GET /bots. */
    public static final class Bot {
        public final String id, name, description, status; public final long lastActive;
        Bot(String id, String name, String description, String status, long lastActive) { this.id = id; this.name = name; this.description = description; this.status = status; this.lastActive = lastActive; }
        public boolean busy() { return "busy".equalsIgnoreCase(status); }
        /** Plain one-line card text; the internal id only when asked. */
        public String line(boolean showIds) { return name + " - " + (busy() ? "busy" : "idle") + (showIds ? " (id " + id + ")" : ""); }
    }

    private final Transport t; private final String bearer;
    private final Map<String, Target> targets = new LinkedHashMap<>();
    public CommandCenterClient(Transport t, String bearer) {
        this.t = t; this.bearer = bearer == null || bearer.trim().isEmpty() ? null : bearer.trim();
        add(new Target("SourceBots", "sourcebots", SOURCEBOTS_BASE, SOURCEBOTS_PKG));
        add(new Target("Great Source AI", "greatsource", null, GREAT_SOURCE_PKG));
    }
    public void add(Target x) { targets.put(x.name.toLowerCase(Locale.ROOT), x); }
    public Collection<Target> targets() { return targets.values(); }
    Target find(String name) { return name == null ? null : targets.get(name.toLowerCase(Locale.ROOT)); }
    public boolean hasToken() { return bearer != null; }

    // ---------------- SourceBots runtime (real endpoints) ----------------
    public boolean health() { try { String b = t.call("GET", SOURCEBOTS_BASE + "/health", null, null); return b != null && b.replace(" ", "").contains("\"ok\":true"); } catch (Exception e) { return false; } }

    public List<Bot> listBots() throws Exception {
        if (bearer == null) throw new IllegalStateException("Paste the SourceBots runtime token first (SourceBots > Settings > Bot runtime > Copy token).");
        return parseBots(t.call("GET", SOURCEBOTS_BASE + "/bots", bearer, null));
    }
    public Bot findBot(String name) throws Exception {
        if (name == null) return null;
        for (Bot b : listBots()) if (b.name.equalsIgnoreCase(name.trim()) || b.id.equals(name.trim())) return b;
        return null;
    }
    public String botStatus(String botId) throws Exception { return t.call("GET", SOURCEBOTS_BASE + "/bots/" + enc(botId) + "/status", bearer, null); }
    public String transcript(String botId) throws Exception { return t.call("GET", SOURCEBOTS_BASE + "/bots/" + enc(botId) + "/transcript", bearer, null); }
    /** Async prompt; SourceBots answers 202 with a turnId (supersede policy by default). */
    public String prompt(String botId, String text) throws Exception { return t.call("POST", SOURCEBOTS_BASE + "/bots/" + enc(botId) + "/prompts", bearer, "{\"text\":" + json(text) + "}"); }
    public String createBot(String name, String description) throws Exception { return t.call("POST", SOURCEBOTS_BASE + "/bots", bearer, "{\"name\":" + json(name) + ",\"description\":" + json(description == null ? "" : description) + "}"); }

    /** Kate's deletion override: nothing is sent unless she gave her one explicit confirmation. */
    public String deleteBot(Bot b, boolean confirmedByKate) {
        if (b == null) return "I can't find that bot.";
        if (!confirmedByKate) return "CONFIRM: delete " + b.name + " for good (registry, transcript, memory, files, schedules)? Say \"yes, delete it\".";
        if (bearer == null) return "Paste the SourceBots runtime token first.";
        try { t.call("DELETE", SOURCEBOTS_BASE + "/bots/" + enc(b.id) + "?confirmed=true", bearer, null); return b.name + " was deleted. SourceBots logged it in deletions.log."; }
        catch (Exception e) { return "SourceBots refused the delete: " + msg(e) + ". Nothing was removed on my side."; }
    }

    // ---------------- app-level lines (used by voice and the cards) ----------------
    public String status(String name, boolean showIds) {
        Target x = find(name);
        if (x == null) {
            if (bearer == null) return "I don't have a bot called " + name + " connected.";
            try { Bot b = findBot(name); return b == null ? "I don't have a bot called " + name + " connected." : b.name + " is " + (b.busy() ? "busy" : "idle") + (showIds ? " (id " + b.id + ")" : "") + "."; }
            catch (Exception e) { return "SourceBots isn't answering right now (" + msg(e) + ")."; }
        }
        if (!x.hasApi()) return x.name + " has no local API; I can open it for you" + (showIds ? " (id " + x.internalId + ")" : "") + ".";
        if (bearer == null) return x.name + ": not reachable yet - paste the SourceBots runtime token in Command Center once.";
        try {
            List<Bot> bots = parseBots(t.call("GET", x.baseUrl + "/bots", bearer, null));
            int busy = 0; for (Bot b : bots) if (b.busy()) busy++;
            return x.name + " is " + (busy > 0 ? "busy" : "idle") + (showIds ? " (id " + x.internalId + ")" : "") + (bots.isEmpty() ? ", no bots yet." : " - " + bots.size() + " bot" + (bots.size() == 1 ? "" : "s") + ", " + busy + " busy.");
        } catch (Exception e) { return x.name + " isn't answering right now (" + msg(e) + ")."; }
    }
    /** Delegates a prompt. "SourceBots" goes to its first bot; any other name is a SourceBots runtime bot. */
    public String delegate(String name, String prompt) {
        if (prompt == null || prompt.trim().isEmpty()) return "There's nothing to send to " + name + ".";
        Target x = find(name);
        if (x != null && !x.hasApi()) return "OPEN_APP:" + x.pkg;
        if (bearer == null) return (x == null ? name : x.name) + ": paste the SourceBots runtime token in Command Center once first.";
        try {
            List<Bot> bots = listBots(); Bot b = null;
            if (x != null) { if (!bots.isEmpty()) b = bots.get(0); }
            else for (Bot y : bots) if (y.name.equalsIgnoreCase(name.trim())) b = y;
            if (b == null) return x != null ? "SourceBots has no bots yet." : "I don't have a bot called " + name + " connected.";
            prompt(b.id, prompt);
            return "Sent to " + b.name + ".";
        } catch (Exception e) { return "Couldn't reach " + (x == null ? name : x.name) + ": " + msg(e) + "."; }
    }
    public String transcripts(String name) {
        try { Bot b = findBot(name); return b == null ? null : transcript(b.id); } catch (Exception e) { return null; }
    }

    // ---------------- tiny flat-JSON helpers (plain JVM, no org.json) ----------------
    private static final Pattern OBJ = Pattern.compile("\\{[^{}]*\\}");
    static List<Bot> parseBots(String body) {
        List<Bot> out = new ArrayList<>(); if (body == null) return out;
        int i = body.indexOf("\"bots\""); String s = i >= 0 ? body.substring(i) : body;
        Matcher m = OBJ.matcher(s);
        while (m.find()) { String o = m.group(); String id = str(o, "id"); if (id == null) continue;
            out.add(new Bot(id, nz(str(o, "name"), "(unnamed)"), nz(str(o, "description"), ""), nz(str(o, "status"), "idle"), num(o, "lastActive"))); }
        return out;
    }
    static String str(String o, String k) { Matcher m = Pattern.compile("\"" + k + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(o); return m.find() ? m.group(1).replace("\\\"", "\"").replace("\\n", "\n").replace("\\\\", "\\") : null; }
    static long num(String o, String k) { Matcher m = Pattern.compile("\"" + k + "\"\\s*:\\s*(-?\\d+)").matcher(o); return m.find() ? Long.parseLong(m.group(1)) : 0; }
    private static String nz(String s, String d) { return s == null ? d : s; }
    private static String msg(Exception e) { return e.getMessage() == null ? "no reply" : e.getMessage(); }
    static String enc(String s) { try { return java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20"); } catch (Exception e) { return s; } }
    static String json(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) { if (c == '"' || c == '\\') b.append('\\').append(c); else if (c == '\n') b.append("\\n"); else if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
        return b.append('"').toString();
    }
}
