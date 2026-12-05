package com.sourceai.sevz;

import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * One approval code for everything. Stored only as a salted PBKDF2-HMAC-SHA256 hash. The first time Sevz does a
 * distinct action (type + app/merchant + payee) it needs the code; a correct code adds it to Trusted actions.
 * Payments also store the approved amount as a ceiling: more than 10% above it is a new action. 5 wrong codes lock
 * approvals for 15 minutes. The code itself is never stored, logged, spoken or sent to the model.
 */
public final class Approvals {
    private Approvals() {}
    public static final int MAX_FAILS = 5;
    public static final long LOCK_MS = 15 * 60 * 1000L;
    private static final int ITER = 60000;

    private static SharedPreferences p() { return S.p(); }

    public static boolean hasCode() { return !p().getString("codeHash", "").isEmpty(); }

    private static byte[] hash(char[] code, byte[] salt, int iter) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(code, salt, iter, 256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }

    public static void setCode(String code) throws Exception {
        if (code == null || code.length() < 4) throw new Exception("The approval code needs at least 4 characters.");
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        byte[] h = hash(code.toCharArray(), salt, ITER);
        p().edit().putString("codeHash", Base64.encodeToString(h, Base64.NO_WRAP)).putString("codeSalt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putInt("codeIter", ITER).putInt("codeFails", 0).putLong("codeLockUntil", 0).apply();
    }

    public static long lockedForMs() { return Math.max(0, p().getLong("codeLockUntil", 0) - System.currentTimeMillis()); }
    public static int fails() { return p().getInt("codeFails", 0); }

    /** Returns true for the right code. Counts failures and applies the 15-minute lock. Never logs the code. */
    public static synchronized boolean verify(String code) {
        if (lockedForMs() > 0 || !hasCode() || code == null) return false;
        boolean ok;
        try {
            byte[] salt = Base64.decode(p().getString("codeSalt", ""), Base64.NO_WRAP);
            byte[] want = Base64.decode(p().getString("codeHash", ""), Base64.NO_WRAP);
            ok = MessageDigest.isEqual(want, hash(code.toCharArray(), salt, p().getInt("codeIter", ITER)));
        } catch (Exception e) { ok = false; }
        if (ok) { p().edit().putInt("codeFails", 0).apply(); S.t("approval code: correct"); return true; }
        int f = fails() + 1;
        SharedPreferences.Editor ed = p().edit().putInt("codeFails", f);
        if (f >= MAX_FAILS) { ed.putLong("codeLockUntil", System.currentTimeMillis() + LOCK_MS).putInt("codeFails", 0); S.t("approval code: wrong (" + f + ") -> LOCKED 15 min"); }
        else S.t("approval code: wrong (" + f + "/" + MAX_FAILS + ")");
        ed.apply();
        return false;
    }

    static String norm(String s) { return s == null ? "" : s.toLowerCase(Locale.US).replaceAll("[^a-z0-9@.]+", " ").trim(); }

    public static String identity(String type, String app, String payee) { return norm(type) + "|" + norm(app) + "|" + norm(payee); }

    public static JSONArray trusted() { try { return new JSONArray(p().getString("trusted", "[]")); } catch (Exception e) { return new JSONArray(); } }

    /** null = not trusted (needs the code). Otherwise the trusted entry. amount < 0 means not a payment. */
    public static JSONObject findTrusted(String type, String app, String payee, double amount) {
        String id = identity(type, app, payee);
        JSONArray a = trusted();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || !id.equals(o.optString("id"))) continue;
            if (amount >= 0 && amount > o.optDouble("ceiling", 0) * 1.10 + 1e-9) return null;   // above ceiling + 10%
            return o;
        }
        return null;
    }

    public static synchronized void trust(String type, String app, String payee, double amount, String summary) {
        String id = identity(type, app, payee);
        JSONArray a = trusted(), out = new JSONArray();
        double ceiling = amount;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            if (id.equals(o.optString("id"))) { ceiling = Math.max(ceiling, o.optDouble("ceiling", 0)); continue; }
            out.put(o);
        }
        try {
            JSONObject o = new JSONObject().put("id", id).put("type", type).put("app", app == null ? "" : app).put("payee", payee == null ? "" : payee)
                    .put("summary", summary == null ? "" : summary).put("added", new SimpleDateFormat("MMM d, h:mm a", Locale.US).format(new Date()));
            if (amount >= 0) o.put("ceiling", ceiling);
            out.put(o);
        } catch (Exception ignored) {}
        p().edit().putString("trusted", out.toString()).apply();
        S.t("trusted action added: " + id + (amount >= 0 ? " ceiling=" + ceiling : ""));
    }

    public static synchronized void revoke(String id) {
        JSONArray a = trusted(), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && !id.equals(o.optString("id"))) out.put(o); }
        p().edit().putString("trusted", out.toString()).apply();
        S.t("trusted action revoked: " + id);
    }

    // ---- spending (per local day) ----
    static String today() { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()); }
    public static double spentToday() { return today().equals(p().getString("spentDay", "")) ? p().getFloat("spent", 0f) : 0; }
    public static void addSpent(double amt) { p().edit().putString("spentDay", today()).putFloat("spent", (float) (spentToday() + amt)).apply(); }
    /** True when a trusted payment may use the 5-second cancel window instead of a tap (cap 0 = always ask). */
    public static boolean withinCap(double amt) { double cap = S.dailyCap(); return cap > 0 && spentToday() + amt <= cap + 1e-9; }
}
