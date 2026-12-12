package com.sourceai.sevz;

import java.util.*;

/**
 * 0.1.29 offline speech (pure Java, unit-tested): bundled Vosk model paths and checksums, spoken
 * "yes, delete it" matching, voice-first command words, and parsing of the engine's JSON lines.
 * Google speech recognition is never used anywhere in Sevz.
 */
final class AsrPhrases {
    private AsrPhrases() {}
    /** Engine: Vosk (Kaldi) for Android, libvosk.so arm64-v8a from Maven Central com.alphacephei:vosk-android:0.3.75. */
    static final String ENGINE = "vosk-android 0.3.75 (Kaldi, offline)";
    /** Model: vosk-model-small-en-us-0.15 (Apache-2.0), fetched by CI and packed into the APK assets. */
    static final String MODEL_ID = "vosk-model-small-en-us-0.15";
    static final String MODEL_ZIP_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip";
    static final String MODEL_ZIP_SHA256 = "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498";
    static final String ASSET_ROOT = "asr";
    static final String ASSET_DIR = ASSET_ROOT + "/" + MODEL_ID;
    /** "sha256  relative/path" per model file, written by CI next to the model. */
    static final String MANIFEST_ASSET = ASSET_ROOT + "/MANIFEST.sha256";
    static final String[] REQUIRED = {
            "am/final.mdl", "conf/mfcc.conf", "conf/model.conf",
            "graph/Gr.fst", "graph/HCLr.fst", "graph/disambig_tid.int", "graph/phones/word_boundary.int",
            "ivector/final.dubm", "ivector/final.ie", "ivector/final.mat", "ivector/global_cmvn.stats", "ivector/online_cmvn.conf", "ivector/splice.conf"};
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

    /** Voice-first commands (zero-tap). Returns STATUS, RECHECK, CANCEL, CONFIRM_DELETE or null. */
    static String command(String heard) {
        String n = normalize(heard);
        if (n.isEmpty()) return null;
        if (DELETE_PHRASE.equals(n)) return "CONFIRM_DELETE";
        if (n.equals("cancel") || n.equals("no") || n.equals("keep it") || n.equals("stop") || n.equals("never mind")) return "CANCEL";
        if (n.equals("check again") || n.equals("re check") || n.equals("recheck") || n.equals("recheck status") || n.equals("re check status")) return "RECHECK";
        if (n.equals("status") || n.equals("device status") || n.equals("read status") || n.equals("system status") || n.equals("whats my status") || n.equals("read back")) return "STATUS";
        return null;
    }

    /** Pulls "text" / "partial" out of one Vosk JSON line, e.g. {"partial" : "yes delete"}. */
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
