package com.sourceai.sevz;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;

/**
 * Streamline auth broker (0.1.26; 0.1.29/0.1.30 cryptographic pinning). One process-lifetime unlock mints scoped
 * trust tokens for SEVZ, Great Source AI, SourceBots, and SourceHub. Every caller is checked against an exact
 * package -> signing-certificate SHA-256 pin list (no other package or certificate is ever accepted):
 *   com.sourceai.sevz / com.unfiltered.chat / com.source.hub -> 74e8ddb4...0683 (shared suite key)
 *   com.sourcebots.app                                       -> 74e8ddb4...0683 (unified) or f449f737...cc18 (legacy)
 * Tokens die with the session (manual lock / process death). Routine scopes never re-prompt;
 * destructive or external-send scopes need exactly one confirmation.
 */
public final class EcosystemAuthBroker {
    public static final String PERMISSION = "com.sourceai.permission.ECOSYSTEM_AUTH";
    public static final String PKG_SEVZ = "com.sourceai.sevz";
    public static final String PKG_GSAI = "com.unfiltered.chat";
    public static final String PKG_SOURCEBOTS = "com.sourcebots.app";
    public static final String PKG_SOURCEHUB = "com.source.hub";

    /** Exact signing-certificate pins (SHA-256 of the DER certificate). */
    public static final String CERT_SEVZ_GSAI = "74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683";
    public static final String CERT_SOURCEBOTS = "f449f737e0f64ec420e78c5b722640538e6855b3f8656b5958669f987cefcc18";
    public static final Map<String, String> PINNED;
    static {
        Map<String, String> m = new HashMap<>();
        m.put(PKG_SEVZ, CERT_SEVZ_GSAI);          // SEVZ itself
        m.put(PKG_GSAI, CERT_SEVZ_GSAI);          // Great Source AI
        m.put(PKG_SOURCEHUB, CERT_SEVZ_GSAI);     // SourceHub (unified ecosystem peer)
        m.put(PKG_SOURCEBOTS, CERT_SOURCEBOTS);   // SourceBots legacy pin (pinned() also accepts CERT_SEVZ_GSAI)
        PINNED = Collections.unmodifiableMap(m);
    }
    /** Packages that may call the broker at all (exactly the pinned ecosystem peers). */
    public static final Set<String> PACKAGES = Collections.unmodifiableSet(new HashSet<>(PINNED.keySet()));

    /** True only for an exact pinned package + certificate pair (SourceBots accepts both unified 74e8ddb4 and legacy f449f737). */
    public static boolean pinned(String pkg, String certSha256Hex) {
        if (pkg == null || certSha256Hex == null) return false;
        String got = certSha256Hex.toLowerCase(Locale.ROOT);
        String want = PINNED.get(pkg);
        if (want == null) return false;
        if (want.equals(got)) return true;
        return PKG_SOURCEBOTS.equals(pkg) && CERT_SEVZ_GSAI.equals(got);
    }

    /** True when a peer package presents a non-empty signer list containing its pinned SHA-256 cert. */
    public static boolean callerCertsTrusted(String pkg, List<String> certSha256HexList) {
        if (pkg == null || certSha256HexList == null || certSha256HexList.isEmpty()) return false;
        for (String c : certSha256HexList) if (pinned(pkg, c)) return true;
        return false;
    }

    public static final Set<String> ROUTINE = new HashSet<>(Arrays.asList(
            "bots:read", "bots:invoke", "chat:stream", "memory:read", "memory:append", "files:read", "smart_home:read", "status:read", "transcripts:read"));
    public static final Set<String> CONFIRM_ONCE = new HashSet<>(Arrays.asList(
            "bots:create", "bots:delete", "memory:write", "files:write", "smart_home:act", "send:external", "data:delete", "money:act"));

    public static final class Token {
        public final String value, pkg; public final Set<String> scopes; final long gen;
        Token(String v, String p, Set<String> s, long g) { value = v; pkg = p; scopes = Collections.unmodifiableSet(s); gen = g; }
    }

    private final Map<String, Token> tokens = new HashMap<>();
    private final Set<String> confirmed = new HashSet<>();
    private final SecureRandom rnd = new SecureRandom();

    /** 0.1.29+: the argument is ignored for trust decisions (kept for source compatibility); only {@link #PINNED} counts. */
    public EcosystemAuthBroker(Set<String> ignoredOwnCerts) {}

    public static String sha256Hex(byte[] b) {
        try { byte[] d = MessageDigest.getInstance("SHA-256").digest(b); StringBuilder s = new StringBuilder(); for (byte x : d) s.append(String.format("%02x", x)); return s.toString(); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
    public boolean callerTrusted(String pkg, byte[] signingCert) {
        return signingCert != null && pinned(pkg, sha256Hex(signingCert));
    }
    /** Returns null when locked, untrusted, or a scope is unknown. */
    public synchronized Token issue(String pkg, byte[] signingCert, Collection<String> scopes) {
        if (!ProcessSession.isUnlocked() || !callerTrusted(pkg, signingCert) || scopes == null || scopes.isEmpty()) return null;
        for (String s : scopes) if (!ROUTINE.contains(s) && !CONFIRM_ONCE.contains(s)) return null;
        byte[] b = new byte[32]; rnd.nextBytes(b);
        StringBuilder v = new StringBuilder(); for (byte x : b) v.append(String.format("%02x", x));
        Token t = new Token(v.toString(), pkg, new HashSet<>(scopes), ProcessSession.generation());
        tokens.put(t.value, t); return t;
    }
    public enum Decision { ALLOW, NEEDS_ONE_CONFIRMATION, DENY }
    /** actionId identifies one concrete action so its single confirmation is not asked twice. */
    public synchronized Decision check(String bearer, String scope, String actionId) {
        Token t = bearer == null ? null : tokens.get(bearer);
        if (t == null || t.gen != ProcessSession.generation() || !ProcessSession.isUnlocked()) { if (t != null) tokens.remove(bearer); return Decision.DENY; }
        if (!t.scopes.contains(scope)) return Decision.DENY;
        if (ROUTINE.contains(scope)) return Decision.ALLOW;
        return confirmed.contains(scope + "|" + actionId) ? Decision.ALLOW : Decision.NEEDS_ONE_CONFIRMATION;
    }
    public synchronized void confirm(String scope, String actionId) { confirmed.add(scope + "|" + actionId); }
    public synchronized void revokeAll() { tokens.clear(); confirmed.clear(); }
    public synchronized int liveTokens() { return tokens.size(); }

    private static EcosystemAuthBroker shared;
    public static synchronized EcosystemAuthBroker shared(Set<String> trustedCertSha256Hex) { if (shared == null) shared = new EcosystemAuthBroker(trustedCertSha256Hex); return shared; }
    public static EcosystemAuthBroker shared() { return shared(Collections.<String>emptySet()); }
    public static synchronized EcosystemAuthBroker sharedOrNull() { return shared; }
    /** Manual Lock: ends the session and kills every token at once. */
    public static synchronized void lockAndRevoke() { ProcessSession.lockManual(); if (shared != null) shared.revokeAll(); }
}
