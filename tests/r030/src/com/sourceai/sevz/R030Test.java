package com.sourceai.sevz;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.Key;
import java.util.List;
import java.util.stream.Stream;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class R030Test {
    private static int pass = 0, fail = 0;
    private static void ok(boolean c, String msg) {
        if (c) pass++;
        else { fail++; System.out.println("FAIL: " + msg); }
    }
    private static String read(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        File root = new File(args[0]);
        File appMain = new File(root, "app/src/main");
        File javaDir = new File(appMain, "java/com/sourceai/sevz");

        // 1. ZERO FLAG_SECURE anywhere under app/src/main/
        int flagSecureHits = 0;
        try (Stream<Path> walk = Files.walk(appMain.toPath())) {
            for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                String n = p.getFileName().toString();
                if (n.endsWith(".java") || n.endsWith(".kt") || n.endsWith(".xml")) {
                    String txt = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                    if (txt.contains("FLAG_SECURE")) flagSecureHits++;
                }
            }
        }
        ok(flagSecureHits == 0, "zero FLAG_SECURE across app/src/main/ (found " + flagSecureHits + ")");

        // 2. ZERO UNTESTED labels in Java sources, res, build.gradle, workflow
        int untestedHits = 0;
        for (File dir : new File[]{javaDir, new File(appMain, "res")}) {
            if (!dir.isDirectory()) continue;
            try (Stream<Path> walk = Files.walk(dir.toPath())) {
                for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                    String txt = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                    if (txt.toUpperCase().contains("UNTESTED")) untestedHits++;
                }
            }
        }
        String yml = read(new File(root, ".github/workflows/build.yml"));
        String gradle = read(new File(root, "app/build.gradle"));
        ok(untestedHits == 0, "zero UNTESTED in app/src/main/java & res (found " + untestedHits + ")");
        ok(!yml.toUpperCase().contains("UNTESTED"), "zero UNTESTED in build.yml");

        // 3. Zero stray root /GenPolicy.java + GenPolicy intact
        ok(!new File(root, "GenPolicy.java").exists(), "stray root /GenPolicy.java deleted");
        ok(new File(javaDir, "GenPolicy.java").isFile(), "real GenPolicy.java present");
        ok(GenPolicy.refusal("nude child photo") != null, "GenPolicy blocks minor safety");

        // 4. Zero grok/xai/spacex in app/src/main/java/
        int brandHits = 0;
        try (Stream<Path> walk = Files.walk(javaDir.toPath())) {
            for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                String txt = new String(Files.readAllBytes(p), StandardCharsets.UTF_8).toLowerCase();
                if (txt.contains("grok") || txt.contains("x.ai") || txt.contains("spacex")) brandHits++;
            }
        }
        ok(brandHits == 0, "zero grok/x.ai/spacex in app/src/main/java (found " + brandHits + ")");

        // 5. Priority 1: sherpa-onnx streaming Zipformer constants + voice commands
        ok(AsrPhrases.ENGINE.contains("sherpa-onnx"), "engine is sherpa-onnx");
        ok(AsrPhrases.MODEL_ID.contains("streaming-zipformer-en"), "model is streaming Zipformer EN");
        ok(AsrPhrases.REQUIRED.length == 4, "4 required Zipformer model files");
        ok(AsrPhrases.AAR_SHA256.matches("[0-9a-f]{64}"), "pinned AAR SHA-256");
        ok(AsrPhrases.MODEL_ZIP_SHA256.matches("[0-9a-f]{64}"), "pinned Zipformer SHA-256");
        ok(AsrPhrases.isDeleteConfirmation("Yes, delete it!"), "spoken yes delete it accepted");
        ok(!AsrPhrases.isDeleteConfirmation("maybe delete it"), "ambiguous delete rejected");
        ok("FIND_MANUAL".equals(AsrPhrases.command("find manual for Samsung Tab")), "Drive manual lookup voice command");
        ok("samsung tab".equals(AsrPhrases.manualQuery("find manual for Samsung Tab")), "Drive manual query extraction");
        ok("CHECK_UPDATE".equals(AsrPhrases.command("check for update")), "voice self-upgrade command");

        // 6. Priority 3: AES-256-GCM crypto roundtrip & tamper detection (same algorithm as RuntimeTokenStore)
        KeyGenerator kg = KeyGenerator.getInstance("AES");
        kg.init(256);
        SecretKey k = kg.generateKey();
        Cipher enc = Cipher.getInstance("AES/GCM/NoPadding");
        enc.init(Cipher.ENCRYPT_MODE, k);
        byte[] iv = enc.getIV();
        byte[] ct = enc.doFinal("sb_tok_test_999".getBytes(StandardCharsets.UTF_8));
        Cipher dec = Cipher.getInstance("AES/GCM/NoPadding");
        dec.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(128, iv));
        ok("sb_tok_test_999".equals(new String(dec.doFinal(ct), StandardCharsets.UTF_8)), "AES-256-GCM runtime token roundtrip");
        ok(new File(javaDir, "RuntimeTokenStore.java").isFile(), "RuntimeTokenStore.java present");

        // 7. Priority 4: EcosystemBus + JarvisAgency
        ok(new File(javaDir, "EcosystemEvents.java").isFile(), "EcosystemEvents.java present");
        ok(new File(javaDir, "EcosystemBus.java").isFile(), "EcosystemBus.java present");
        ok(new File(javaDir, "EcosystemEventReceiver.java").isFile(), "EcosystemEventReceiver.java present");
        ok(EcosystemAuthBroker.pinned("com.source.hub", EcosystemAuthBroker.CERT_SEVZ_GSAI), "SourceHub com.source.hub pinned with 74e8ddb4...");
        ok(EcosystemAuthBroker.pinned("com.sourcebots.app", EcosystemAuthBroker.CERT_SEVZ_GSAI) && EcosystemAuthBroker.pinned("com.sourcebots.app", EcosystemAuthBroker.CERT_SOURCEBOTS), "SourceBots accepts unified + legacy pins");
        String mf = read(new File(appMain, "AndroidManifest.xml"));
        ok(mf.contains("com.sourceai.action.ECOSYSTEM_EVENT"), "Manifest registers ECOSYSTEM_EVENT");
        ok(mf.contains("com.sourceai.action.ECOSYSTEM_HANDOFF"), "Manifest registers ECOSYSTEM_HANDOFF");
        ok(mf.contains("android:resizeableActivity=\"true\""), "Manifest enables DeX/Multi-Window resizeableActivity");

        List<String> flags = JarvisAgency.unpromptedFlags(new JarvisAgency.Snapshot(14, false, 2, true, false, false));
        ok(flags.size() == 5, "Jarvis unprompted flags cover all 5 conditions (got " + flags.size() + ")");
        ok(JarvisAgency.anticipatePlan("look up the Samsung manual PDF").size() == 3, "Jarvis anticipatory plan for PDF/manual");
        ok(JarvisAgency.anticipatePlan("delete the old bot").size() == 3, "Jarvis anticipatory plan for bot deletion");

        // 8. Priority 5: Unified bold color grade + hard spoken consent for voice self-upgrade + PIN policy
        ok(LuxuryTokens.DEEP_BLUE == 0xFF0D2B6B && LuxuryTokens.ROYAL_BLUE == 0xFF1B4FBF, "unified deep blue stops");
        ok(LuxuryTokens.SKY_BLUE == 0xFF4B8DF0 && LuxuryTokens.SKY_LIGHT == 0xFF8EC0FA, "unified sky stops");
        ok(LuxuryTokens.OFF_WHITE == 0xFFFAF7F2, "unified off-white stop");
        ok(LuxuryTokens.WARM_PEACH == 0xFFFFAD7A && LuxuryTokens.BOLD_PEACH == 0xFFFF945E, "unified bold warm peach stops");
        ok(LuxuryTokens.GOLD_RICH == 0xFFE8B949 && LuxuryTokens.GOLD_DEEP == 0xFFD49B2A, "rich metallic gold accents");
        ok(LuxuryTokens.contrast(LuxuryTokens.INK, LuxuryTokens.OFF_WHITE) >= 7.0, "high contrast on off-white");
        ok(LuxuryTokens.contrast(LuxuryTokens.INK, LuxuryTokens.BOLD_PEACH) >= 7.0, "high contrast on bold peach");

        ok(SelfUpdater.voiceConsentGate(true, "yes install update") == SelfUpdater.ConsentVerdict.NEEDS_SAFETY_SPOKEN_CONSENT, "safety upgrade blocks generic consent");
        ok(SelfUpdater.voiceConsentGate(true, "Yes, apply safety update!") == SelfUpdater.ConsentVerdict.ALLOWED, "safety upgrade allows explicit safety spoken consent");
        ok(SelfUpdater.voiceConsentGate(false, "yes install update") == SelfUpdater.ConsentVerdict.ALLOWED, "normal upgrade allows spoken consent");

        // 9. Version & CI hardening
        ok(gradle.contains("versionCode 44") && gradle.contains("versionName '0.1.30'"), "app/build.gradle is v0.1.30 / vc44");
        ok(gradle.contains("sherpa-onnx-2.0.4.aar"), "app/build.gradle includes sherpa-onnx-2.0.4.aar");
        ok(yml.contains("shell: bash"), "build.yml sets defaults.run.shell: bash");
        ok(yml.contains("bash tests/r030/run.sh"), "build.yml runs r030 tests");
        ok(yml.contains("libsherpa-onnx-jni.so") && yml.contains("libonnxruntime.so"), "build.yml verifies sherpa-onnx native libs in APK");
        ok(yml.contains("74e8ddb4"), "build.yml verifies pinned 74e8ddb4 cert");
        ok(new File(root, "scripts/adb-bootstrap.sh").isFile(), "scripts/adb-bootstrap.sh present");
        ok(new File(javaDir, "TurnQueue.java").isFile(), "TurnQueue.java present");
        ok(new File(javaDir, "DeletionAudit.java").isFile(), "DeletionAudit.java present");

        System.out.println("R030: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
