package com.sourceai.sevz;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;

/**
 * Streamline auth broker (0.1.26). One process-lifetime unlock mints scoped trust tokens for
 * SEVZ, Great Source AI and SourceBots. Callers are accepted only when their signing-certificate
 * SHA-256 matches the shared release key (the manifest also declares a signature-level permission,
 * com.sourceai.permission.ECOSYSTEM_AUTH). Tokens die with the session (manual lock / process death).
 * Routine scopes never re-prompt; destructive or external-send scopes need exactly one confirmation.
 */
public final class EcosystemAuthBroker {
    public static final Set<String> PACKAGES = new HashSet<>(Arrays.asList(
            "com.sourceai.sevz", "com.sourceai.greatsource", "com.sourceai.sourcebots",
            // 0.1.27: the installed package names of Great Source AI and SourceBots on the Tab S11
            "com.unfiltered.chat", "com.sourcebots.app"));
    public static final Set<String> ROUTINE = new HashSet<>(Arrays.asList(
            "bots:read", "bots:invoke", "chat:stream", "memory:read", "files:read", "smart_home:read", "status:read", "transcripts:read"));
    public static final Set<String> CONFIRM_ONCE = new HashSet<>(Arrays.asList(
            "bots:create", "bots:delete", "memory:write", "files:write", "smart_home:act", "send:external", "data:delete", "money:act"));

    public static final class Token {
        public final String value, pkg; public final Set<String> scopes; final long gen;
        Token(String v, String p, Set<String> s, long g) { value = v; pkg = p; scopes = Collections.unmodifiableSet(s); gen = g; }
    }
    private final Set<String> trustedCertSha256;
    private final Map<String, Token> tokens = new HashMap<>();
    private final Set<String> confirmed = new HashSet<>();
    private final SecureRandom rnd = new SecureRandom();

    public EcosystemAuthBroker(Set<String> trustedCertSha256Hex) { this.trustedCertSha256 = new HashSet<>(); for (String h : trustedCertSha256Hex) this.trustedCertSha256.add(h.toLowerCase(Locale.ROOT)); }

    public static String sha256Hex(byte[] b) {
        try { byte[] d = MessageDigest.getInstance("SHA-256").digest(b); StringBuilder s = new StringBuilder(); for (byte x : d) s.append(String.format("%02x", x)); return s.toString(); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
    public boolean callerTrusted(String pkg, byte[] signingCert) {
        return pkg != null && signingCert != null && PACKAGES.contains(pkg) && trustedCertSha256.contains(sha256Hex(signingCert));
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

    // 0.1.27: one broker per process, shared by the bound AuthBrokerService and the Lock button.
    private static EcosystemAuthBroker shared;
    public static synchronized EcosystemAuthBroker shared(Set<String> trustedCertSha256Hex) { if (shared == null) shared = new EcosystemAuthBroker(trustedCertSha256Hex); return shared; }
    public static synchronized EcosystemAuthBroker sharedOrNull() { return shared; }
    /** Manual Lock: ends the session and kills every token at once. */
    public static synchronized void lockAndRevoke() { ProcessSession.lockManual(); if (shared != null) shared.revokeAll(); }
}
