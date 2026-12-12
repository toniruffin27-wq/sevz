package com.sourceai.sevz;

import java.util.*;

/**
 * Smart home connector (0.1.26): Google Home via OAuth + Android Google Home APIs (Device &
 * Structure / Automation), never the retired Physical Web. Same keyword discovery as email/calendar.
 * Every command is schema-checked; locks/alarms/garage need one explicit confirmation; results are
 * reported in plain words from the verified post-command state; if nothing is linked we say so.
 */
public final class SmartHomeConnector {
    public static final class Device { public final String name, type; public final Map<String, Object> state = new HashMap<>(); public Device(String n, String t) { name = n; type = t; } }
    /** Platform side. On device this wraps the Google Home APIs; returns post-command state or throws. */
    public interface Platform { boolean linked(); List<Device> devices(); Map<String, Object> execute(Device d, String command, Map<String, Object> args) throws Exception; }

    static final Map<String, Map<String, String[]>> SCHEMA = new HashMap<>();
    static {
        put("light", "on_off", "on:boolean"); put("light", "brightness", "level:int:0:100");
        put("switch", "on_off", "on:boolean");
        put("thermostat", "set_temperature", "degrees:int:45:90");
        put("lock", "lock", ""); put("lock", "unlock", "");
        put("camera", "view", "");
        put("alarm", "arm", ""); put("alarm", "disarm", "");
        put("garage", "open", ""); put("garage", "close", "");
    }
    static void put(String type, String cmd, String spec) { SCHEMA.computeIfAbsent(type, k -> new HashMap<>()).put(cmd, spec.isEmpty() ? new String[0] : spec.split(",")); }
    static final Set<String> SENSITIVE = new HashSet<>(Arrays.asList("lock:unlock", "alarm:disarm", "garage:open"));

    private final Platform p;
    public SmartHomeConnector(Platform p) { this.p = p; }

    public static final String NOT_LINKED = "Google Home isn't linked yet, so I haven't touched any device. To link it: open Sevz > Smart Home & Connectors, paste your Google Cloud OAuth Client ID and Device Access (SDM) Project ID once, then tap Sign in with Google.";

    public List<String> searchTools(String query) {
        List<String> out = new ArrayList<>();
        if (!p.linked()) return out;
        String q = query == null ? "" : query.toLowerCase(Locale.ROOT);
        for (Device d : p.devices()) {
            Map<String, String[]> cmds = SCHEMA.get(d.type); if (cmds == null) continue;
            for (String c : cmds.keySet()) {
                String hay = (d.name + " " + d.type + " " + c + " smart home").toLowerCase(Locale.ROOT);
                boolean hit = q.isEmpty(); for (String w : q.split("\\s+")) if (!w.isEmpty() && hay.contains(w)) hit = true;
                if (hit) out.add("smart_home." + d.type + "." + c + " [" + d.name + "] args=" + String.join(",", cmds.get(c)));
            }
        }
        Collections.sort(out); return out;
    }
    /** Returns null when args are valid, else a plain problem. */
    public static String validate(String type, String command, Map<String, Object> args) {
        Map<String, String[]> cmds = SCHEMA.get(type);
        if (cmds == null || !cmds.containsKey(command)) return "That device can't do '" + command + "'.";
        String[] spec = cmds.get(command); Map<String, Object> a = args == null ? Collections.emptyMap() : args;
        Set<String> known = new HashSet<>();
        for (String f : spec) {
            String[] s = f.split(":"); known.add(s[0]); Object v = a.get(s[0]);
            if (v == null) return "Missing " + s[0] + ".";
            if (s[1].equals("boolean") && !(v instanceof Boolean)) return s[0] + " must be on or off.";
            if (s[1].equals("int")) { if (!(v instanceof Integer)) return s[0] + " must be a whole number."; int n = (Integer) v; if (n < Integer.parseInt(s[2]) || n > Integer.parseInt(s[3])) return s[0] + " must be " + s[2] + "-" + s[3] + "."; }
        }
        for (String k : a.keySet()) if (!known.contains(k)) return "Unexpected setting " + k + ".";
        return null;
    }
    public static boolean needsConfirmation(String type, String command) { return SENSITIVE.contains(type + ":" + command); }

    public String run(String deviceName, String command, Map<String, Object> args, boolean confirmedByKate) {
        if (!p.linked()) return NOT_LINKED;
        Device d = null; for (Device x : p.devices()) if (x.name.equalsIgnoreCase(deviceName)) d = x;
        if (d == null) return "I can't find a device called " + deviceName + " in your Google Home.";
        String bad = validate(d.type, command, args); if (bad != null) return bad;
        if (needsConfirmation(d.type, command) && !confirmedByKate) return "CONFIRM: " + command + " " + d.name + "? This is security-sensitive, so I need your yes first.";
        try { Map<String, Object> st = p.execute(d, command, args); return speak(d, command, st); }
        catch (Exception e) { return "Google Home refused: " + (e.getMessage() == null ? "no reason given" : e.getMessage()) + ". Nothing was changed on my side."; }
    }
    static String speak(Device d, String command, Map<String, Object> st) {
        if (st == null || st.isEmpty()) return "I sent it, but " + d.name + " didn't report its new state, so I can't confirm it changed.";
        if (st.containsKey("on")) return d.name + (Boolean.TRUE.equals(st.get("on")) ? " is on." : " is off.");
        if (st.containsKey("degrees")) return d.name + " is set to " + st.get("degrees") + ".";
        if (st.containsKey("level")) return d.name + " is at " + st.get("level") + "%.";
        if (st.containsKey("locked")) return d.name + (Boolean.TRUE.equals(st.get("locked")) ? " is locked." : " is unlocked.");
        if (st.containsKey("armed")) return d.name + (Boolean.TRUE.equals(st.get("armed")) ? " is armed." : " is disarmed.");
        if (st.containsKey("open")) return d.name + (Boolean.TRUE.equals(st.get("open")) ? " is open." : " is closed.");
        return d.name + " finished " + command + ".";
    }
}
