package com.sourceai.sevz;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Command Center data: how to respond, rules, jobs (saved recipes), and the 'Sent by Sevz' log. */
public final class CC {
    private CC() {}

    public static String howToRespond() { return S.p().getString("howToRespond", ""); }
    public static String aboutMe() { return S.noBrand(S.p().getString("aboutMe", S.ABOUT_ME_DEFAULT)); }
    public static String rulesAlways() { return S.p().getString("rulesAlways", ""); }
    public static String rulesNever() { return S.p().getString("rulesNever", ""); }

    public static JSONArray jobs() { try { return new JSONArray(S.p().getString("jobs", "[]")); } catch (Exception e) { return new JSONArray(); } }
    public static void saveJobs(JSONArray a) { S.p().edit().putString("jobs", a.toString()).apply(); }

    /** The job whose trigger phrase appears in what she said, or null. */
    public static JSONObject matchJob(String said) {
        if (said == null) return null;
        String s = said.toLowerCase(Locale.US);
        JSONArray a = jobs();
        JSONObject best = null; int bestLen = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject j = a.optJSONObject(i);
            if (j == null) continue;
            String t = j.optString("trigger").toLowerCase(Locale.US).trim();
            if (t.length() >= 3 && s.contains(t) && t.length() > bestLen) { best = j; bestLen = t.length(); }
            String n = j.optString("name").toLowerCase(Locale.US).trim();
            if (best == null && n.length() >= 3 && (s.contains("run " + n) || s.contains("do " + n))) best = j;
        }
        return best;
    }

    /** The Command Center block injected into every request. */
    public static String block() {
        StringBuilder sb = new StringBuilder();
        sb.append("ABOUT ME (written by Kètia):\n").append(aboutMe()).append("\n\n");
        if (!howToRespond().trim().isEmpty()) sb.append("HOW TO RESPOND (her instructions, follow them):\n").append(howToRespond().trim()).append("\n\n");
        if (!rulesAlways().trim().isEmpty()) sb.append("ALWAYS:\n").append(rulesAlways().trim()).append("\n\n");
        if (!rulesNever().trim().isEmpty()) sb.append("NEVER:\n").append(rulesNever().trim()).append("\n\n");
        JSONArray a = jobs();
        if (a.length() > 0) {
            sb.append("HER SAVED JOBS (when she says a trigger phrase, run that job's steps in order with tools):\n");
            for (int i = 0; i < a.length(); i++) {
                JSONObject j = a.optJSONObject(i);
                if (j != null) sb.append("- ").append(j.optString("name")).append(" (trigger: \"").append(j.optString("trigger")).append("\"): ").append(j.optString("steps").replace('\n', ' ')).append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * A send is pre-trusted (no code) when an ALWAYS rule names the recipient, or the job being run names the
     * recipient or says "auto-send".
     */
    public static boolean ruleTrustsSend(String recipient, JSONObject activeJob) {
        String r = recipient == null ? "" : recipient.toLowerCase(Locale.US).trim();
        if (r.length() < 3) return false;
        for (String line : rulesAlways().split("\n")) {
            String l = line.toLowerCase(Locale.US);
            if (l.contains(r) && (l.contains("send") || l.contains("text") || l.contains("email") || l.contains("message"))) return true;
        }
        if (activeJob != null) {
            String st = activeJob.optString("steps").toLowerCase(Locale.US);
            if (st.contains(r) || st.contains("auto-send") || st.contains("auto send")) return true;
        }
        return false;
    }

    // ---- Sent by Sevz log ----
    public static JSONArray sentLog() { try { return new JSONArray(S.p().getString("sentLog", "[]")); } catch (Exception e) { return new JSONArray(); } }
    public static synchronized void logSent(String channel, String to, String text, String how) {
        JSONArray a = sentLog();
        try {
            a.put(new JSONObject().put("channel", channel).put("to", to).put("text", Vault.mask(text)).put("how", how)
                    .put("time", new SimpleDateFormat("MMM d, yyyy h:mm a", Locale.US).format(new Date())));
            JSONArray out = new JSONArray();
            for (int i = Math.max(0, a.length() - 200); i < a.length(); i++) out.put(a.get(i));
            S.p().edit().putString("sentLog", out.toString()).apply();
        } catch (Exception ignored) {}
        S.t("sent log: " + channel + " -> " + to + " (" + how + ")");
    }

    public static boolean autoSend() { return S.p().getBoolean("autoSend", true); }
}
