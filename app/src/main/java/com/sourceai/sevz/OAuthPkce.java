package com.sourceai.sevz;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;

/**
 * 0.1.29 Google OAuth 2.0 Authorization Code + PKCE (S256) for an installed app (pure Java, unit-tested).
 * Redirect: com.sourceai.sevz:/oauth2redirect (custom scheme = package name; Google "Android" client type
 * with the custom URI scheme enabled). No client secret exists or is stored. Nothing here is hardcoded:
 * Kate pastes her own Google Cloud OAuth Client ID (and SDM Project ID for Google Home).
 */
final class OAuthPkce {
    private OAuthPkce() {}
    static final String REDIRECT_URI = "com.sourceai.sevz:/oauth2redirect";
    static final String REDIRECT_SCHEME = "com.sourceai.sevz", REDIRECT_PATH = "/oauth2redirect";
    static final String AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    /** Smart Device Management sign-in goes through Google's Partner Connections Manager for the SDM project. */
    static final String SDM_AUTH_BASE = "https://nestservices.google.com/partnerconnections/";
    static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    static final String REVOKE_URL = "https://oauth2.googleapis.com/revoke";
    static final String SCOPE_DRIVE = "https://www.googleapis.com/auth/drive.file https://www.googleapis.com/auth/drive.appdata";
    static final String SCOPE_SDM = "https://www.googleapis.com/auth/sdm.service";
    static final String DRIVE = "drive", SDM = "sdm";
    private static final String UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~";

    /** RFC 7636 code_verifier: 64 unreserved characters (43..128 allowed). */
    static String newVerifier(SecureRandom r) { StringBuilder b = new StringBuilder(64); for (int i = 0; i < 64; i++) b.append(UNRESERVED.charAt(r.nextInt(UNRESERVED.length()))); return b.toString(); }
    /** CSRF state: 32 random bytes, base64url. */
    static String newState(SecureRandom r) { byte[] b = new byte[32]; r.nextBytes(b); return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }
    static boolean validVerifier(String v) {
        if (v == null || v.length() < 43 || v.length() > 128) return false;
        for (char c : v.toCharArray()) if (UNRESERVED.indexOf(c) < 0) return false;
        return true;
    }
    /** S256: BASE64URL-NOPAD(SHA-256(ASCII(verifier))). */
    static String challengeS256(String verifier) {
        try { return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes("US-ASCII"))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
    static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("%7E", "~"); /* RFC 3986: '~' is unreserved */ } catch (Exception e) { throw new IllegalStateException(e); } }
    static String scopeFor(String provider) { return SDM.equals(provider) ? SCOPE_SDM : SCOPE_DRIVE; }
    /** Client IDs look like 1234-abc.apps.googleusercontent.com. */
    static boolean plausibleClientId(String id) { return id != null && id.trim().matches("[0-9]+-[0-9a-zA-Z_]+\\.apps\\.googleusercontent\\.com"); }
    static boolean plausibleProjectId(String id) { return id != null && id.trim().matches("[0-9a-fA-F-]{8,64}"); }

    /** Authorize URL for Drive (Google OAuth) or SDM (Partner Connections Manager for the project). */
    static String authorizeUrl(String provider, String clientId, String sdmProjectId, String state, String challenge) {
        if (!plausibleClientId(clientId)) throw new IllegalArgumentException("OAuth Client ID missing or malformed");
        String base = AUTH_URL;
        if (SDM.equals(provider)) { if (!plausibleProjectId(sdmProjectId)) throw new IllegalArgumentException("SDM Project ID missing or malformed"); base = SDM_AUTH_BASE + enc(sdmProjectId.trim()) + "/auth"; }
        return base + "?client_id=" + enc(clientId.trim()) + "&redirect_uri=" + enc(REDIRECT_URI) + "&response_type=code"
                + "&scope=" + enc(scopeFor(provider)) + "&state=" + enc(state) + "&code_challenge=" + enc(challenge)
                + "&code_challenge_method=S256&access_type=offline&prompt=consent";
    }
    /** Query parameters of the redirect (code / state / error). Empty map when it isn't our redirect. */
    static Map<String, String> parseRedirect(String uri) {
        Map<String, String> m = new HashMap<>();
        if (uri == null || !uri.startsWith(REDIRECT_SCHEME + ":")) return m;
        String rest = uri.substring(REDIRECT_SCHEME.length() + 1);
        int q = rest.indexOf('?'); String path = q < 0 ? rest : rest.substring(0, q);
        while (path.startsWith("//")) path = path.substring(1);
        if (!REDIRECT_PATH.equals(path)) return m;
        if (q < 0) return m;
        String qs = rest.substring(q + 1); int h = qs.indexOf('#'); if (h >= 0) qs = qs.substring(0, h);
        for (String kv : qs.split("&")) {
            if (kv.isEmpty()) continue; int e = kv.indexOf('=');
            try { m.put(URLDecoder.decode(e < 0 ? kv : kv.substring(0, e), "UTF-8"), e < 0 ? "" : URLDecoder.decode(kv.substring(e + 1), "UTF-8")); } catch (Exception ignored) {}
        }
        return m;
    }
    /** Constant-time state comparison; a missing or different state is a CSRF failure. */
    static boolean stateMatches(String expected, String got) {
        if (expected == null || got == null || expected.isEmpty()) return false;
        try { return MessageDigest.isEqual(expected.getBytes("UTF-8"), got.getBytes("UTF-8")); } catch (Exception e) { return false; }
    }
    static String tokenBody(String clientId, String code, String verifier) {
        return "client_id=" + enc(clientId.trim()) + "&code=" + enc(code) + "&code_verifier=" + enc(verifier) + "&grant_type=authorization_code&redirect_uri=" + enc(REDIRECT_URI);
    }
    static String refreshBody(String clientId, String refreshToken) { return "client_id=" + enc(clientId.trim()) + "&refresh_token=" + enc(refreshToken) + "&grant_type=refresh_token"; }
    static String revokeBody(String token) { return "token=" + enc(token); }
    /** Refresh 60 s before expiry. */
    static boolean needsRefresh(long expiresAtMs, long nowMs) { return expiresAtMs <= 0 || nowMs >= expiresAtMs - 60000L; }
}
