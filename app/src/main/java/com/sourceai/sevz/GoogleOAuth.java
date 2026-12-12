package com.sourceai.sevz;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * 0.1.29 real Google OAuth 2.0 (Authorization Code + PKCE S256) for Google Drive and Google Home (SDM).
 * Kate's own OAuth Client ID / SDM Project ID are pasted once in Smart Home & Connectors; nothing is
 * hardcoded. Tokens (and the pending PKCE verifier) are encrypted with an Android Keystore AES-256-GCM key
 * (AES/GCM/NoPadding, 12-byte IV, 128-bit tag) that never leaves the keystore. Access tokens refresh
 * automatically; Disconnect revokes at https://oauth2.googleapis.com/revoke and wipes local copies.
 */
final class GoogleOAuth {
    private GoogleOAuth() {}
    static final String KEY_ALIAS = "sevz_oauth_aes_gcm";
    static final String PREFS = "sevz_oauth";
    static final String CLIENT_ID = "clientId", SDM_PROJECT = "sdmProjectId";

    static SharedPreferences p(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
    static String clientId(Context c) { return p(c).getString(CLIENT_ID, ""); }
    static String sdmProject(Context c) { return p(c).getString(SDM_PROJECT, ""); }
    static void saveSetup(Context c, String clientId, String project) { p(c).edit().putString(CLIENT_ID, clientId == null ? "" : clientId.trim()).putString(SDM_PROJECT, project == null ? "" : project.trim()).apply(); }

    // ---------------- Android Keystore AES/GCM ----------------
    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY_ALIAS, null)).getSecretKey();
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
        return g.generateKey();
    }
    static String seal(String plain) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key());
        byte[] iv = c.getIV(), ct = c.doFinal(plain.getBytes("UTF-8"));
        byte[] out = new byte[iv.length + ct.length]; System.arraycopy(iv, 0, out, 0, iv.length); System.arraycopy(ct, 0, out, iv.length, ct.length);
        return Base64.encodeToString(out, Base64.NO_WRAP);
    }
    static String open(String sealed) throws Exception {
        byte[] all = Base64.decode(sealed, Base64.NO_WRAP);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 0, 12));
        return new String(c.doFinal(all, 12, all.length - 12), "UTF-8");
    }
    private static void putSealed(Context c, String k, String v) { try { p(c).edit().putString(k, v == null ? null : seal(v)).apply(); } catch (Exception e) { p(c).edit().remove(k).apply(); } }
    private static String getSealed(Context c, String k) { String s = p(c).getString(k, null); if (s == null) return null; try { return open(s); } catch (Exception e) { return null; } }

    // ---------------- status ----------------
    static boolean linked(Context c, String provider) { return getSealed(c, "tok_" + provider) != null; }
    /** Honest line for the screen. */
    static String status(Context c, String provider) {
        if (!OAuthPkce.plausibleClientId(clientId(c))) return "Ready for OAuth Client ID";
        if (OAuthPkce.SDM.equals(provider) && !OAuthPkce.plausibleProjectId(sdmProject(c))) return "Ready for SDM Project ID";
        return linked(c, provider) ? "Linked" : "Not linked";
    }
    /** SHA-1 of Sevz's own signing certificate: what Google Cloud asks for when creating the Android OAuth client. */
    @SuppressWarnings("deprecation")
    static String ownSha1(Context c) {
        try {
            android.content.pm.Signature[] s;
            if (Build.VERSION.SDK_INT >= 28) { PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES); android.content.pm.Signature[] h = pi.signingInfo.getSigningCertificateHistory(); s = new android.content.pm.Signature[]{h[h.length - 1]}; }
            else s = c.getPackageManager().getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNATURES).signatures;
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s[0].toByteArray());
            StringBuilder b = new StringBuilder(); for (int i = 0; i < d.length; i++) { if (i > 0) b.append(':'); b.append(String.format("%02X", d[i])); } return b.toString();
        } catch (Exception e) { return "unavailable"; }
    }

    // ---------------- flow ----------------
    /** Opens Google's real sign-in page in the browser. Returns null or a plain problem. */
    static String begin(Activity a, String provider) {
        String id = clientId(a);
        if (!OAuthPkce.plausibleClientId(id)) return "Paste your Google Cloud OAuth Client ID first (it ends in .apps.googleusercontent.com).";
        if (OAuthPkce.SDM.equals(provider) && !OAuthPkce.plausibleProjectId(sdmProject(a))) return "Paste your Device Access (SDM) Project ID first.";
        SecureRandom r = new SecureRandom();
        String verifier = OAuthPkce.newVerifier(r), state = OAuthPkce.newState(r);
        putSealed(a, "pending_verifier", verifier); putSealed(a, "pending_state", state); p(a).edit().putString("pending_provider", provider).apply();
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(OAuthPkce.authorizeUrl(provider, id, sdmProject(a), state, OAuthPkce.challengeS256(verifier))))); return null; }
        catch (Exception e) { return "Couldn't open the browser: " + e.getMessage(); }
    }
    /** Handles com.sourceai.sevz:/oauth2redirect?code=..&state=.. (network: call off the UI thread). Returns a plain result. */
    static String complete(Context c, String redirectUri) {
        java.util.Map<String, String> q = OAuthPkce.parseRedirect(redirectUri);
        String provider = p(c).getString("pending_provider", null), state = getSealed(c, "pending_state"), verifier = getSealed(c, "pending_verifier");
        p(c).edit().remove("pending_state").remove("pending_verifier").remove("pending_provider").apply();   // single use
        if (q.isEmpty()) return "That wasn't a Sevz sign-in redirect.";
        if (q.containsKey("error")) return "Google sign-in was cancelled or refused (" + q.get("error") + "). Nothing was linked.";
        if (provider == null || verifier == null || !OAuthPkce.stateMatches(state, q.get("state"))) return "Sign-in check failed (state didn't match), so I ignored it for your safety. Try Sign in with Google again.";
        String code = q.get("code"); if (code == null || code.isEmpty()) return "Google didn't send a sign-in code.";
        try {
            JSONObject t = new JSONObject(post(OAuthPkce.TOKEN_URL, OAuthPkce.tokenBody(clientId(c), code, verifier)));
            store(c, provider, t, null);
            return (OAuthPkce.SDM.equals(provider) ? "Google Home (Device Access)" : "Google Drive") + " is linked.";
        } catch (Exception e) { return "Google refused the code exchange: " + e.getMessage(); }
    }
    private static void store(Context c, String provider, JSONObject t, String keepRefresh) throws Exception {
        String access = t.getString("access_token"); String refresh = t.optString("refresh_token", keepRefresh == null ? "" : keepRefresh);
        long exp = System.currentTimeMillis() + t.optLong("expires_in", 3600) * 1000L;
        putSealed(c, "tok_" + provider, new JSONObject().put("access", access).put("refresh", refresh).put("exp", exp).put("scope", t.optString("scope")).toString());
    }
    /** A valid access token (refreshing when within 60 s of expiry), or null when not linked. Network: off the UI thread. */
    static String accessToken(Context c, String provider) throws Exception {
        String raw = getSealed(c, "tok_" + provider); if (raw == null) return null;
        JSONObject j = new JSONObject(raw);
        if (!OAuthPkce.needsRefresh(j.optLong("exp"), System.currentTimeMillis())) return j.getString("access");
        String refresh = j.optString("refresh"); if (refresh.isEmpty()) throw new Exception("Google gave no refresh token; sign in again");
        store(c, provider, new JSONObject(post(OAuthPkce.TOKEN_URL, OAuthPkce.refreshBody(clientId(c), refresh))), refresh);
        return new JSONObject(getSealed(c, "tok_" + provider)).getString("access");
    }
    /** Revokes at Google and wipes the local tokens either way. Network: off the UI thread. */
    static String disconnect(Context c, String provider) {
        String raw = getSealed(c, "tok_" + provider); String result = "Disconnected.";
        if (raw != null) try { JSONObject j = new JSONObject(raw); String tok = j.optString("refresh"); if (tok.isEmpty()) tok = j.optString("access"); post(OAuthPkce.REVOKE_URL, OAuthPkce.revokeBody(tok)); result = "Disconnected and revoked at Google."; }
        catch (Exception e) { result = "Removed from this tablet (Google's revoke answered: " + e.getMessage() + ")."; }
        p(c).edit().remove("tok_" + provider).apply();
        return result;
    }

    static String post(String url, String form) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10000); h.setReadTimeout(20000); h.setRequestMethod("POST"); h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream o = h.getOutputStream()) { o.write(form.getBytes("UTF-8")); }
        int code = h.getResponseCode(); InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
        String body = in == null ? "" : new String(HydrationManager.readAll(in), "UTF-8"); h.disconnect();
        if (code < 200 || code >= 300) { String m = body; try { JSONObject e = new JSONObject(body); m = e.optString("error_description", e.optString("error", body)); } catch (Exception ignored) {} throw new Exception("HTTP " + code + " " + m); }
        return body;
    }
}
