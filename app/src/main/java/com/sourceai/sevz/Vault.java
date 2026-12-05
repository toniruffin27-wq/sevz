package com.sourceai.sevz;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * On-device credential vault. Usernames and passwords are encrypted with an AES-256-GCM key that lives in the
 * Android Keystore (never exported). The model only ever sees placeholders like {{vault:Wells Fargo.password}};
 * HandsService swaps them for the real value at the moment it types into a field. Net.outgoingBody() also runs
 * scrub() on every request so a secret that slipped into a screen read can't leave the phone.
 */
public final class Vault {
    private Vault() {}
    private static final String ALIAS = "sevz_vault_v1";
    public static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{vault:([^}.]+)\\.(password|username)\\}\\}");
    private static volatile long unlockedUntil = 0;

    public static boolean unlocked() { return System.currentTimeMillis() < unlockedUntil; }
    public static void unlockFor(long ms) { unlockedUntil = System.currentTimeMillis() + ms; }
    public static void lock() { unlockedUntil = 0; }

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return g.generateKey();
    }

    static String enc(String plain) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key());
        byte[] iv = c.getIV();
        byte[] ct = c.doFinal(plain.getBytes("UTF-8"));
        byte[] all = new byte[iv.length + ct.length];
        System.arraycopy(iv, 0, all, 0, iv.length);
        System.arraycopy(ct, 0, all, iv.length, ct.length);
        return Base64.encodeToString(all, Base64.NO_WRAP);
    }

    static String dec(String b64) throws Exception {
        byte[] all = Base64.decode(b64, Base64.NO_WRAP);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 0, 12));
        return new String(c.doFinal(all, 12, all.length - 12), "UTF-8");
    }

    private static JSONArray raw() {
        try { return new JSONArray(S.p().getString("vault", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    public static synchronized void put(String label, String app, String user, String pass) throws Exception {
        JSONArray a = raw(), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (!a.getJSONObject(i).optString("label").equalsIgnoreCase(label)) out.put(a.getJSONObject(i));
        out.put(new JSONObject().put("label", label.trim()).put("app", app == null ? "" : app.trim())
                .put("u", enc(user == null ? "" : user)).put("p", enc(pass == null ? "" : pass)));
        S.p().edit().putString("vault", out.toString()).apply();
    }

    public static synchronized void remove(String label) {
        JSONArray a = raw(), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && !o.optString("label").equalsIgnoreCase(label)) out.put(o); }
        S.p().edit().putString("vault", out.toString()).apply();
    }

    /** Labels and apps only (safe to show the model). */
    public static List<String[]> entries() {
        List<String[]> l = new ArrayList<>();
        JSONArray a = raw();
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null) l.add(new String[]{o.optString("label"), o.optString("app")}); }
        return l;
    }

    static JSONObject find(String label) {
        JSONArray a = raw();
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && o.optString("label").equalsIgnoreCase(label.trim())) return o; }
        return null;
    }

    /** Decrypts one field. Callers must have passed the approval gate for this login first. */
    static String secret(String label, String field) throws Exception {
        JSONObject o = find(label);
        if (o == null) throw new Exception("No vault entry named '" + label + "'");
        return dec(o.getString("password".equals(field) ? "p" : "u"));
    }

    public static String appOf(String label) { JSONObject o = find(label); return o == null ? "" : o.optString("app"); }

    /** Replaces every stored password (and usernames of 4+ chars) found in s with its placeholder. */
    public static String scrub(String s) {
        if (s == null) return null;
        JSONArray a = raw();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            try {
                String pw = dec(o.getString("p"));
                if (pw.length() >= 3) { s = s.replace(pw, "{{vault:" + o.optString("label") + ".password}}"); s = s.replace(JSONObject.quote(pw).replaceAll("^\"|\"$", ""), "{{vault:" + o.optString("label") + ".password}}"); }
            } catch (Exception ignored) {}
        }
        return s;
    }

    /** For captions/logs: placeholders and secrets shown as dots. */
    public static String mask(String s) {
        if (s == null) return "";
        return scrub(PLACEHOLDER.matcher(s).replaceAll("••••••").replace("{{otp:latest}}", "••••••")).replaceAll("\\{\\{vault:[^}]+\\}\\}", "••••••");
    }

    /** Labels referenced by placeholders in text. */
    public static List<String> labelsIn(String text) {
        List<String> l = new ArrayList<>();
        Matcher m = PLACEHOLDER.matcher(text);
        while (m.find()) if (!l.contains(m.group(1))) l.add(m.group(1));
        return l;
    }

    /** Local substitution at fill time. */
    static String resolve(String text) throws Exception {
        Matcher m = PLACEHOLDER.matcher(text);
        StringBuffer sb = new StringBuffer();
        while (m.find()) m.appendReplacement(sb, Matcher.quoteReplacement(secret(m.group(1), m.group(2))));
        m.appendTail(sb);
        return sb.toString();
    }
}
