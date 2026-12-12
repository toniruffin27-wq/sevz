package com.sourceai.sevz;

import java.util.*;

/**
 * SEVZ Command Center orchestration (0.1.26): one front door to launch, query and delegate to
 * SourceBots (6-endpoint loopback API at 127.0.0.1 with the broker's bearer token), Great Source AI
 * and worker bots. Status lines are plain words; raw internal IDs are hidden unless asked for.
 */
public final class CommandCenterClient {
    public interface Transport { /** returns body, or throws on failure */ String call(String method, String url, String bearer, String body) throws Exception; }
    public static final int SOURCEBOTS_PORT = 8789;
    public static final String[] SOURCEBOTS_ENDPOINTS = {"/health", "/bots", "/bots/create", "/bots/invoke", "/status", "/transcripts"};
    public static final class Target { public final String name, internalId, baseUrl; public Target(String n, String id, String u) { name = n; internalId = id; baseUrl = u; } }

    private final Transport t; private final String bearer;
    private final Map<String, Target> targets = new LinkedHashMap<>();
    public CommandCenterClient(Transport t, String bearer) {
        this.t = t; this.bearer = bearer;
        add(new Target("SourceBots", "sourcebots", "http://127.0.0.1:" + SOURCEBOTS_PORT));
        add(new Target("Great Source AI", "greatsource", "http://127.0.0.1:" + (SOURCEBOTS_PORT + 1)));
    }
    public void add(Target x) { targets.put(x.name.toLowerCase(Locale.ROOT), x); }
    public Collection<Target> targets() { return targets.values(); }
    Target find(String name) { return name == null ? null : targets.get(name.toLowerCase(Locale.ROOT)); }

    public String status(String name, boolean showIds) {
        Target x = find(name);
        if (x == null) return "I don't have a bot called " + name + " connected.";
        if (bearer == null) return x.name + ": not reachable yet - unlock SEVZ once so the session can talk to it.";
        try {
            String b = t.call("GET", x.baseUrl + "/status", bearer, null);
            String state = b != null && b.contains("\"busy\":true") ? "busy" : "idle";
            return x.name + " is " + state + (showIds ? " (id " + x.internalId + ")" : "") + ".";
        } catch (Exception e) { return x.name + " isn't answering right now (" + (e.getMessage() == null ? "no reply" : e.getMessage()) + ")."; }
    }
    public String delegate(String name, String prompt) {
        Target x = find(name);
        if (x == null) return "I don't have a bot called " + name + " connected.";
        if (prompt == null || prompt.trim().isEmpty()) return "There's nothing to send to " + x.name + ".";
        if (bearer == null) return x.name + ": unlock SEVZ once first.";
        try { t.call("POST", x.baseUrl + "/bots/invoke", bearer, "{\"prompt\":" + json(prompt) + "}"); return "Sent to " + x.name + "."; }
        catch (Exception e) { return "Couldn't reach " + x.name + ": " + (e.getMessage() == null ? "no reply" : e.getMessage()) + "."; }
    }
    public String transcripts(String name) {
        Target x = find(name); if (x == null) return null;
        try { return t.call("GET", x.baseUrl + "/transcripts", bearer, null); } catch (Exception e) { return null; }
    }
    static String json(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) { if (c == '"' || c == '\\') b.append('\\').append(c); else if (c == '\n') b.append("\\n"); else if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
        return b.append('"').toString();
    }
}
