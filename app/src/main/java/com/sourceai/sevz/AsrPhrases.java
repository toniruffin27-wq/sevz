package com.sourceai.sevz;

import java.util.*;

/**
 * 0.1.30 offline speech (pure Java, unit-tested): bundled sherpa-onnx streaming Zipformer model paths and
 * pinned SHA-256 checksums, spoken "yes, delete it" matching, voice-first command words (status, Drive
 * manual lookup, voice self-upgrade consent), and streaming text normalization.
 * Google speech recognition is never used anywhere in Sevz.
 */
final class AsrPhrases {
    private AsrPhrases() {}
    /** Engine: sherpa-onnx 2.0.4 (streaming Zipformer, ONNX Runtime, arm64-v8a offline). */
    static final String ENGINE = "sherpa-onnx 2.0.4 (streaming Zipformer, offline)";
    static final String AAR_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar";
    static final String AAR_SHA256 = "1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc";
    /** Model: sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06 (~70 MB, Apache-2.0), fetched by CI and packed into APK assets. */
    static final String MODEL_ID = "sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06";
    static final String MODEL_ZIP_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06.tar.bz2";
    static final String MODEL_ZIP_SHA256 = "c8676e5ff9ac2a85296e53ee0fd4d5fb1db6770e7a7647166eeafe349ade6834";
    static final String ASSET_ROOT = "asr";
    static final String ASSET_DIR = ASSET_ROOT + "/" + MODEL_ID;
    /** "sha256  relative/path" per model file, written by CI next to the model. */
    static final String MANIFEST_ASSET = ASSET_ROOT + "/MANIFEST.sha256";
    static final String[] REQUIRED = {
            "encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt"
    };
    static final int SAMPLE_RATE = 16000;

    /** Lower case, punctuation to spaces, single spaces. */
    static String normalize(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) b.append(Character.isLetterOrDigit(c) || c == '\'' ? c : ' ');
        return b.toString().replace("'", "").trim().replaceAll("\\s+", " ");
    }
    /** The one spoken confirmation that deletes a bot: exactly "yes, delete it" (case and punctuation ignored). */
    static final String DELETE_PHRASE = "yes delete it";
    static boolean isDeleteConfirmation(String heard) { return DELETE_PHRASE.equals(normalize(heard)); }

    /** Hard spoken consent for self-upgrades touching safety rules or PIN policy. */
    static final String UPGRADE_PHRASE = "yes install update";
    static final String SAFETY_UPGRADE_PHRASE = "yes apply safety update";
    static boolean isUpgradeConfirmation(String heard) {
        String n = normalize(heard);
        return UPGRADE_PHRASE.equals(n) || SAFETY_UPGRADE_PHRASE.equals(n);
    }
    static boolean isSafetyUpgradeConfirmation(String heard) {
        return SAFETY_UPGRADE_PHRASE.equals(normalize(heard));
    }

    /** Voice-first commands (zero-tap). Returns STATUS, RECHECK, CANCEL, CONFIRM_DELETE, FIND_MANUAL, CHECK_UPDATE, or null. */
    static String command(String heard) {
        String n = normalize(heard);
        if (n.isEmpty()) return null;
        if (DELETE_PHRASE.equals(n)) return "CONFIRM_DELETE";
        if (n.equals("cancel") || n.equals("no") || n.equals("keep it") || n.equals("stop") || n.equals("never mind")) return "CANCEL";
        if (n.equals("check again") || n.equals("re check") || n.equals("recheck") || n.equals("recheck status") || n.equals("re check status")) return "RECHECK";
        if (n.equals("status") || n.equals("device status") || n.equals("read status") || n.equals("system status") || n.equals("whats my status") || n.equals("read back")) return "STATUS";
        if (n.startsWith("find manual") || n.startsWith("look up manual") || n.startsWith("lookup manual") || n.startsWith("search drive for") || n.startsWith("find in drive")) return "FIND_MANUAL";
        if (n.equals("check for update") || n.equals("check for updates") || n.equals("upgrade sevz") || n.equals("update sevz")) return "CHECK_UPDATE";
        return null;
    }

    /** Extracts the query after a Drive manual lookup voice command. */
    static String manualQuery(String heard) {
        String n = normalize(heard);
        for (String p : new String[]{"find manual for ", "find manual ", "look up manual for ", "look up manual ", "lookup manual for ", "lookup manual ", "search drive for ", "find in drive "}) {
            if (n.startsWith(p)) return n.substring(p.length()).trim();
        }
        return "";
    }

    /** Pulls a string field out of a JSON line (preserved for backwards-compatible callers/tests). */
    static String field(String json, String key) {
        if (json == null) return null;
        int k = json.indexOf("\"" + key + "\""); if (k < 0) return null;
        int colon = json.indexOf(':', k); if (colon < 0) return null;
        int q1 = json.indexOf('"', colon + 1); if (q1 < 0) return null;
        StringBuilder b = new StringBuilder();
        for (int i = q1 + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) { b.append(json.charAt(++i)); continue; }
            if (c == '"') return b.toString().trim();
            b.append(c);
        }
        return null;
    }

    /** Asset-relative paths may only stay inside the model folder. */
    static boolean safeRelPath(String rel) {
        if (rel == null || rel.isEmpty() || rel.startsWith("/") || rel.contains("..") || rel.contains("\\")) return false;
        for (char c : rel.toCharArray()) if (!(Character.isLetterOrDigit(c) || c == '/' || c == '_' || c == '-' || c == '.')) return false;
        return true;
    }
    /** Parses the CI manifest. Bad lines or unsafe paths are dropped (never trusted). */
    static Map<String, String> parseManifest(String text) {
        Map<String, String> m = new LinkedHashMap<>();
        if (text == null) return m;
        for (String line : text.split("\n")) {
            String t = line.trim(); if (t.isEmpty() || t.startsWith("#")) continue;
            String[] p = t.split("\\s+", 2); if (p.length != 2) continue;
            String hex = p[0].toLowerCase(Locale.ROOT), rel = p[1].startsWith("*") ? p[1].substring(1) : p[1];
            if (rel.startsWith("./")) rel = rel.substring(2);
            if (hex.matches("[0-9a-f]{64}") && safeRelPath(rel)) m.put(rel, hex);
        }
        return m;
    }
    /** Every file the engine needs is listed in the manifest. */
    static List<String> missingFromManifest(Map<String, String> manifest) {
        List<String> miss = new ArrayList<>();
        for (String r : REQUIRED) if (!manifest.containsKey(r)) miss.add(r);
        return miss;
    }
}
