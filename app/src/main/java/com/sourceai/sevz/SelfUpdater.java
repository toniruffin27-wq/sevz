package com.sourceai.sevz;

import java.util.*;

/**
 * 0.1.29 Part 8 self-upgrade gate (pure Java, unit-tested; Android side is {@link SelfUpdateRunner}).
 * Reads the latest GitHub release of toniruffin27-wq/sevz, picks its APK, and only hands it to Android's
 * installer when ALL hold: newer version, exact SHA-256 from GitHub's asset digest, package
 * com.sourceai.sevz, higher versionCode, and the pinned Sevz signing certificate. Android / One UI still
 * shows its own install confirmation (and the one-time "Install unknown apps" switch) on a tablet that
 * isn't Device-Owner managed; Sevz never claims to skip it.
 */
final class SelfUpdater {
    private SelfUpdater() {}
    static final String REPO = "toniruffin27-wq/sevz";
    static final String LATEST_API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    static final String PKG = "com.sourceai.sevz";
    static final String PINNED_CERT = EcosystemAuthBroker.CERT_SEVZ_GSAI;
    static final long MAX_APK_BYTES = 300L * 1024 * 1024;

    static final class Asset { final String name, url, sha256; final long size; Asset(String n, String u, String digest, long s) { name = n; url = u; sha256 = digestHex(digest); size = s; } }
    /** GitHub asset digest "sha256:<hex>" to hex (null when absent or not sha256). */
    static String digestHex(String digest) { if (digest == null) return null; String d = digest.trim().toLowerCase(Locale.ROOT); if (d.startsWith("sha256:")) d = d.substring(7); return d.matches("[0-9a-f]{64}") ? d : null; }
    /** "v0.1.29-37" -> "0.1.29". */
    static String versionFromTag(String tag) { if (tag == null) return null; String t = tag.trim(); if (t.startsWith("v")) t = t.substring(1); int d = t.indexOf('-'); if (d > 0) t = t.substring(0, d); return t.matches("\\d+(\\.\\d+)*") ? t : null; }
    static int compareVersions(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) { int p = i < x.length ? Integer.parseInt(x[i]) : 0, q = i < y.length ? Integer.parseInt(y[i]) : 0; if (p != q) return p < q ? -1 : 1; }
        return 0;
    }
    static boolean newer(String tag, String currentVersionName) { String v = versionFromTag(tag); return v != null && currentVersionName != null && compareVersions(v, currentVersionName) > 0; }
    /** Prefers the hand-checked "Sevz-v<version>.apk" (no run number), else the first .apk; only https GitHub download URLs. */
    static Asset pickApk(List<Asset> assets) {
        Asset first = null;
        for (Asset a : assets) {
            if (a.name == null || !a.name.endsWith(".apk") || a.url == null || !a.url.startsWith("https://github.com/" + REPO + "/releases/download/")) continue;
            if (a.name.matches("Sevz-v\\d+(\\.\\d+)*\\.apk")) return a;
            if (first == null) first = a;
        }
        return first;
    }
    enum Verdict { OK, NOT_NEWER, NO_CHECKSUM, BAD_CHECKSUM, WRONG_PACKAGE, NOT_HIGHER_VERSION_CODE, BAD_CERT, TOO_BIG }
    static Verdict gate(String tag, String currentVersionName, int currentVc, Asset a, String downloadedSha, String apkPkg, int apkVc, List<String> apkCertSha256) {
        if (!newer(tag, currentVersionName)) return Verdict.NOT_NEWER;
        if (a == null || a.sha256 == null) return Verdict.NO_CHECKSUM;
        if (a.size <= 0 || a.size > MAX_APK_BYTES) return Verdict.TOO_BIG;
        if (downloadedSha == null || !a.sha256.equalsIgnoreCase(downloadedSha)) return Verdict.BAD_CHECKSUM;
        if (!PKG.equals(apkPkg)) return Verdict.WRONG_PACKAGE;
        if (apkVc <= currentVc) return Verdict.NOT_HIGHER_VERSION_CODE;
        if (apkCertSha256 == null || apkCertSha256.size() != 1 || !PINNED_CERT.equalsIgnoreCase(apkCertSha256.get(0))) return Verdict.BAD_CERT;
        return Verdict.OK;
    }
    static String explain(Verdict v) {
        switch (v) {
            case OK: return "Verified: newer version, exact SHA-256, Sevz package and the pinned Sevz signing certificate. Android will now ask you to confirm the install.";
            case NOT_NEWER: return "You already have the latest Sevz.";
            case NO_CHECKSUM: return "GitHub didn't publish a SHA-256 for that APK, so I won't install it.";
            case BAD_CHECKSUM: return "The download's SHA-256 didn't match GitHub's, so I deleted it.";
            case WRONG_PACKAGE: return "That file isn't Sevz, so I deleted it.";
            case NOT_HIGHER_VERSION_CODE: return "That APK isn't a higher version than this one, so I skipped it.";
            case BAD_CERT: return "That APK isn't signed with the Sevz key, so I deleted it.";
            default: return "That download is an unexpected size, so I skipped it.";
        }
    }
    /** 0.1.30 Priority 5: Hard spoken-consent gate for voice-driven self-upgrades touching safety rules or PIN policy. */
    enum ConsentVerdict { ALLOWED, NEEDS_SPOKEN_CONSENT, NEEDS_SAFETY_SPOKEN_CONSENT }
    static ConsentVerdict voiceConsentGate(boolean touchesSafetyOrPin, String spokenPhrase) {
        if (touchesSafetyOrPin) {
            return AsrPhrases.isSafetyUpgradeConfirmation(spokenPhrase)
                    ? ConsentVerdict.ALLOWED
                    : ConsentVerdict.NEEDS_SAFETY_SPOKEN_CONSENT;
        }
        return AsrPhrases.isUpgradeConfirmation(spokenPhrase)
                ? ConsentVerdict.ALLOWED
                : ConsentVerdict.NEEDS_SPOKEN_CONSENT;
    }
}
