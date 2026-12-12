package com.sourceai.sevz;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.regex.*;

/** Sevz 0.1.29 unit tests (plain JVM). */
public class R029Test {
    static int pass = 0, fail = 0;
    static void ok(boolean c, String m) { if (c) pass++; else { fail++; System.out.println("FAIL: " + m); } }
    static String root;
    static String src(String rel) throws Exception { return new String(Files.readAllBytes(Paths.get(root, rel)), "UTF-8"); }
    static String app(String f) throws Exception { return src("app/src/main/java/com/sourceai/sevz/" + f); }
    static byte[] fx(String f) throws Exception { return Files.readAllBytes(Paths.get(root, "tests/r029/fixtures/" + f)); }
    static String sha(byte[] b) throws Exception { StringBuilder s = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) s.append(String.format("%02x", x)); return s.toString(); }
    static boolean throwsIAE(Runnable r) { try { r.run(); return false; } catch (IllegalArgumentException e) { return true; } }

    public static void main(String[] a) throws Exception {
        root = a[0];
        asr(); oauth(); pinning(); memory(); hydration(); updater(); adb(); zeroBlue(); wiring();
        System.out.println("r029: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    // ---------------- 1. offline ASR ----------------
    static void asr() throws Exception {
        for (String s : new String[]{"yes delete it", "Yes, delete it", "YES, DELETE IT!", "  yes   delete  it.  ", "yes, delete it?", "Yes - delete it"})
            ok(AsrPhrases.isDeleteConfirmation(s), "accepts confirmation: '" + s + "'");
        for (String s : new String[]{null, "", "yes", "delete it", "yes delete", "yes delete it now", "no don't delete it", "yes delete itself", "please yes delete it", "yes keep it", "delete it yes", "yes, delete them"})
            ok(!AsrPhrases.isDeleteConfirmation(s), "rejects: '" + s + "'");
        ok("CONFIRM_DELETE".equals(AsrPhrases.command("Yes, delete it.")), "command: confirm delete");
        ok("STATUS".equals(AsrPhrases.command("Status")) && "STATUS".equals(AsrPhrases.command("device status")) && "STATUS".equals(AsrPhrases.command("What's my status?")), "command: status");
        ok("RECHECK".equals(AsrPhrases.command("check again")) && "CANCEL".equals(AsrPhrases.command("Cancel")) && "CANCEL".equals(AsrPhrases.command("keep it")), "command: recheck / cancel");
        ok(AsrPhrases.command("what's the weather") == null && AsrPhrases.command("") == null && AsrPhrases.command(null) == null, "command: unrelated -> null");
        ok("yes delete".equals(AsrPhrases.field("{\n  \"partial\" : \"yes delete\"\n}", "partial")), "Vosk partial JSON");
        ok("yes delete it".equals(AsrPhrases.field("{\"text\" : \"yes delete it\"}", "text")) && AsrPhrases.field("{}", "text") == null && "".equals(AsrPhrases.field("{\"text\" : \"\"}", "text")), "Vosk text JSON");
        ok(AsrPhrases.ASSET_DIR.equals("asr/vosk-model-small-en-us-0.15") && AsrPhrases.MANIFEST_ASSET.equals("asr/MANIFEST.sha256") && AsrPhrases.SAMPLE_RATE == 16000, "model asset paths");
        ok(AsrPhrases.safeRelPath("am/final.mdl") && !AsrPhrases.safeRelPath("../x") && !AsrPhrases.safeRelPath("/etc/passwd") && !AsrPhrases.safeRelPath("a\\b") && !AsrPhrases.safeRelPath("a b"), "safe model paths only");
        String good = "75370a0137f9daf8f469dedd7daa4513ae7a621f03240c6e512e2b50b656a7b6  am/final.mdl\n";
        Map<String, String> m = AsrPhrases.parseManifest(good + "deadbeef  conf/x\n" + "75370a0137f9daf8f469dedd7daa4513ae7a621f03240c6e512e2b50b656a7b6  ../evil\n# c\n");
        ok(m.size() == 1 && m.containsKey("am/final.mdl"), "manifest parser drops bad hex and unsafe paths");
        Map<String, String> real = AsrPhrases.parseManifest(new String(fx("MANIFEST.sha256"), "UTF-8"));
        ok(real.size() == 13 && AsrPhrases.missingFromManifest(real).isEmpty(), "fixture manifest lists all 13 required model files");
        ok("75370a0137f9daf8f469dedd7daa4513ae7a621f03240c6e512e2b50b656a7b6".equals(real.get("am/final.mdl")), "final.mdl checksum pinned");
        File live = Paths.get(root, "app/src/main/assets/asr/MANIFEST.sha256").toFile();
        if (live.isFile()) ok(AsrPhrases.parseManifest(new String(Files.readAllBytes(live.toPath()), "UTF-8")).equals(real), "assets manifest == fixture (same model)");
        String fetch = src("scripts/fetch-asr-model.sh");
        ok(fetch.contains(AsrPhrases.MODEL_ZIP_SHA256) && fetch.contains(AsrPhrases.MODEL_ZIP_URL) && fetch.contains("MANIFEST.sha256"), "CI fetch script pins the model zip SHA-256 + writes the manifest");
        ok(src(".gitignore").contains("app/src/main/assets/asr/"), "model is gitignored (no binaries in git)");
        String gr = src("app/build.gradle");
        ok(gr.contains("com.alphacephei:vosk-android:0.3.75@aar") && gr.contains("net.java.dev.jna:jna:5.18.1@aar"), "Vosk + JNA dependencies");
        ok(src("app/proguard-rules.pro").contains("-keep class org.vosk.**") && src("app/proguard-rules.pro").contains("-keep class com.sun.jna.**"), "R8 keeps Vosk/JNA");
        String wf = src(".github/workflows/build.yml");
        ok(wf.indexOf("sh scripts/fetch-asr-model.sh") > 0 && wf.indexOf("sh scripts/fetch-asr-model.sh") < wf.indexOf("assembleRelease"), "CI fetches the model before assembleRelease");
        ok(wf.contains("lib/arm64-v8a/libvosk.so") && wf.contains("assets/asr/MANIFEST.sha256"), "CI fails if engine/model missing from the APK");
        String oa = app("OfflineAsr.java");
        ok(oa.contains("new org.vosk.Model(") && oa.contains("new org.vosk.Recognizer(model, AsrPhrases.SAMPLE_RATE)") && oa.contains("acceptWaveForm(pcm, pcm.length)") && oa.contains("getPartialResult()") && oa.contains("getFinalResult()"), "OfflineAsr drives the real recognizer");
        String sc = app("SpokenConfirm.java");
        ok(sc.contains("AsrPhrases.isDeleteConfirmation(words)") && sc.contains("timeoutMs"), "spoken confirm listens for the exact phrase with a timeout");
    }

    // ---------------- 2. OAuth PKCE ----------------
    static void oauth() throws Exception {
        ok(OAuthPkce.challengeS256("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk").equals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"), "RFC 7636 Appendix B S256 vector");
        SecureRandom r = new SecureRandom();
        String v = OAuthPkce.newVerifier(r), v2 = OAuthPkce.newVerifier(r);
        ok(OAuthPkce.validVerifier(v) && v.length() == 64 && !v.equals(v2), "verifier: 64 unreserved chars, random");
        ok(!OAuthPkce.validVerifier("short") && !OAuthPkce.validVerifier(v + "!"), "verifier validation");
        String st = OAuthPkce.newState(r);
        ok(st.length() == 43 && !st.contains("=") && !st.equals(OAuthPkce.newState(r)), "state: 32 random bytes base64url");
        ok(OAuthPkce.challengeS256(v).length() == 43 && !OAuthPkce.challengeS256(v).contains("="), "challenge base64url no padding");
        String cid = "1234567890-abcDEF123.apps.googleusercontent.com", proj = "32c4c2bc-fa1e-4ba1-a6bb-5f6a1d8e33a1";
        ok(OAuthPkce.plausibleClientId(cid) && !OAuthPkce.plausibleClientId("") && !OAuthPkce.plausibleClientId("abc"), "client id format");
        String d = OAuthPkce.authorizeUrl(OAuthPkce.DRIVE, cid, null, "S1", "C1");
        ok(d.startsWith("https://accounts.google.com/o/oauth2/v2/auth?client_id=" + cid), "drive authorize base + client id");
        ok(d.contains("redirect_uri=com.sourceai.sevz%3A%2Foauth2redirect") && d.contains("response_type=code") && d.contains("code_challenge=C1") && d.contains("code_challenge_method=S256") && d.contains("state=S1"), "drive authorize params");
        ok(d.contains("scope=https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fdrive.file%20https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fdrive.appdata") && d.contains("access_type=offline"), "drive scopes drive.file + drive.appdata, offline");
        ok(!d.contains("client_secret"), "no client secret");
        String s = OAuthPkce.authorizeUrl(OAuthPkce.SDM, cid, proj, "S2", "C2");
        ok(s.startsWith("https://nestservices.google.com/partnerconnections/" + proj + "/auth?") && s.contains("scope=https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fsdm.service") && s.contains("code_challenge_method=S256"), "SDM authorize via Partner Connections + sdm.service");
        ok(throwsIAE(() -> OAuthPkce.authorizeUrl(OAuthPkce.DRIVE, "", null, "s", "c")) && throwsIAE(() -> OAuthPkce.authorizeUrl(OAuthPkce.SDM, cid, "", "s", "c")), "refuses without Client ID / SDM project");
        Map<String, String> q = OAuthPkce.parseRedirect("com.sourceai.sevz:/oauth2redirect?state=abc&code=4%2F0AXy&scope=x");
        ok("4/0AXy".equals(q.get("code")) && "abc".equals(q.get("state")), "redirect parse + decode");
        ok(OAuthPkce.parseRedirect("com.sourceai.sevz:///oauth2redirect?code=z").get("code").equals("z"), "redirect with triple slash");
        ok(OAuthPkce.parseRedirect("https://evil.example/oauth2redirect?code=x").isEmpty() && OAuthPkce.parseRedirect("com.sourceai.sevz:/other?code=x").isEmpty() && OAuthPkce.parseRedirect(null).isEmpty(), "foreign redirect ignored");
        ok("access_denied".equals(OAuthPkce.parseRedirect("com.sourceai.sevz:/oauth2redirect?error=access_denied&state=a").get("error")), "error redirect parsed");
        ok(OAuthPkce.stateMatches("abc", "abc") && !OAuthPkce.stateMatches("abc", "abd") && !OAuthPkce.stateMatches("abc", null) && !OAuthPkce.stateMatches(null, "abc") && !OAuthPkce.stateMatches("", ""), "state check (CSRF)");
        ok(OAuthPkce.enc("a~b c+d").equals("a~b%20c%2Bd"), "form/query encoding keeps unreserved '~', spaces as %20");
        for (int i = 0; i < 200; i++) { String vv = OAuthPkce.newVerifier(r); ok(OAuthPkce.tokenBody(cid, "c", vv).contains("code_verifier=" + vv), "verifier sent verbatim (unreserved chars) #" + i); }
        String tb = OAuthPkce.tokenBody(cid, "4/0AX", v);
        ok(tb.contains("code_verifier=" + v) && tb.contains("grant_type=authorization_code") && tb.contains("code=4%2F0AX") && tb.contains("redirect_uri=com.sourceai.sevz%3A%2Foauth2redirect"), "token exchange body");
        ok(OAuthPkce.refreshBody(cid, "1//r").contains("grant_type=refresh_token") && OAuthPkce.revokeBody("t").equals("token=t"), "refresh + revoke bodies");
        ok(OAuthPkce.needsRefresh(1000, 950000) && !OAuthPkce.needsRefresh(1000000, 900000) && OAuthPkce.needsRefresh(0, 1), "refresh 60 s before expiry");
        ok(OAuthPkce.TOKEN_URL.equals("https://oauth2.googleapis.com/token") && OAuthPkce.REVOKE_URL.equals("https://oauth2.googleapis.com/revoke"), "Google endpoints");
        String go = app("GoogleOAuth.java");
        ok(go.contains("AES/GCM/NoPadding") && go.contains("\"AndroidKeyStore\"") && go.contains("GCMParameterSpec(128"), "tokens sealed with Android Keystore AES-GCM");
        ok(go.contains("OAuthPkce.stateMatches(") && go.contains("Ready for OAuth Client ID") && go.contains("Not linked"), "state verified; honest statuses");
        String ga = app("GoogleApis.java");
        ok(ga.contains("https://smartdevicemanagement.googleapis.com/v1/enterprises/") && ga.contains("https://www.googleapis.com/drive/v3/files") && ga.contains(":executeCommand"), "real Drive v3 + SDM endpoints");
        String con = app("ConnectorsActivity.java");
        ok(con.contains("Sign in with Google") && con.contains("GoogleOAuth.saveSetup(") && con.contains("CONFIRM:"), "connectors: setup, sign-in, one-confirmation gating");
        ok(!con.contains("new SmartHomeConnector.Device(\""), "no fake devices in the UI");
    }

    // ---------------- 3. pinned certificates ----------------
    static void pinning() throws Exception {
        byte[] sevz = fx("sevz-gsai-cert.der"), sb = fx("sourcebots-cert.der");
        ok(sha(sevz).equals(EcosystemAuthBroker.CERT_SEVZ_GSAI) && sha(sevz).equals("74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683"), "Sevz/GSAI pin = real cert SHA-256");
        ok(sha(sb).equals(EcosystemAuthBroker.CERT_SOURCEBOTS) && sha(sb).equals("f449f737e0f64ec420e78c5b722640538e6855b3f8656b5958669f987cefcc18"), "SourceBots pin = real cert SHA-256");
        EcosystemAuthBroker b = new EcosystemAuthBroker(Collections.<String>emptySet());
        ok(b.callerTrusted("com.sourceai.sevz", sevz) && b.callerTrusted("com.unfiltered.chat", sevz) && b.callerTrusted("com.sourcebots.app", sb), "accepts exact pinned pairs");
        ok(!b.callerTrusted("com.sourcebots.app", sevz) && !b.callerTrusted("com.unfiltered.chat", sb) && !b.callerTrusted("com.sourceai.sevz", sb), "rejects cross-wired cert/package");
        byte[] other = new byte[sevz.length]; new SecureRandom().nextBytes(other);
        ok(!b.callerTrusted("com.sourcebots.app", other) && !b.callerTrusted("com.evil.app", sevz) && !b.callerTrusted("com.sourceai.sourcebots", sb) && !b.callerTrusted(null, sevz) && !b.callerTrusted("com.sourcebots.app", null), "rejects unknown certs / packages");
        EcosystemAuthBroker b2 = new EcosystemAuthBroker(Collections.singleton(sha(other)));
        ok(!b2.callerTrusted("com.sourcebots.app", other), "constructor argument cannot widen the pin list");
        ok(EcosystemAuthBroker.PACKAGES.equals(new HashSet<>(Arrays.asList("com.sourceai.sevz", "com.unfiltered.chat", "com.sourcebots.app"))), "exactly three pinned packages");
        ok(EcosystemAuthBroker.pinned("com.sourcebots.app", EcosystemAuthBroker.CERT_SOURCEBOTS.toUpperCase(Locale.ROOT)) && !EcosystemAuthBroker.pinned("com.sourcebots.app", EcosystemAuthBroker.CERT_SOURCEBOTS.substring(1)), "pin compare exact (case-insensitive hex only)");
        ProcessSession.simulateProcessDeath();
        ok(b.issue("com.sourcebots.app", sb, Arrays.asList("bots:read")) == null, "locked: no token even for a pinned app");
        ProcessSession.unlockWithCode("0110");
        EcosystemAuthBroker.Token t = b.issue("com.sourcebots.app", sb, Arrays.asList("memory:append", "memory:read"));
        ok(t != null && b.check(t.value, "memory:append", "append") == EcosystemAuthBroker.Decision.ALLOW && b.check(t.value, "memory:read", "search") == EcosystemAuthBroker.Decision.ALLOW, "SourceBots gets shared-memory scopes");
        ok(b.issue("com.sourcebots.app", sevz, Arrays.asList("bots:read")) == null, "SourceBots package with the wrong cert gets nothing");
        ProcessSession.simulateProcessDeath();
        String svc = app("AuthBrokerService.java");
        ok(svc.contains("Binder.getCallingUid()") && svc.contains("verifiedCaller(") && svc.contains("GET_SIGNING_CERTIFICATES") && svc.contains("cs.size() == 1"), "service verifies UID -> package -> single signer cert on every call");
        ok(svc.indexOf("verifiedCaller(pm, Binder.getCallingUid())") < svc.indexOf("switch (code)"), "verification happens before any transaction is served");
        ok(svc.contains("MEM_APPEND") && svc.contains("UniversalMemoryStore.get(") && svc.contains("append(caller,"), "memory rows attributed to the verified caller");
        String man = src("app/src/main/AndroidManifest.xml");
        ok(man.contains("<service android:name=\".AuthBrokerService\" android:exported=\"true\" tools:ignore=\"ExportedService\">") && !man.matches("(?s).*AuthBrokerService\"[^>]*android:permission=.*"), "service reachable by SourceBots (pinning in code, no OS signature gate)");
        ok(man.contains("com.sourceai.permission.ECOSYSTEM_AUTH") && man.contains("android:protectionLevel=\"signature\""), "signature permission still declared for same-key apps");
    }

    // ---------------- 4. universal memory scoring ----------------
    static double norm(float[] v) { double s = 0; for (float x : v) s += x * x; return Math.sqrt(s); }
    static void memory() throws Exception {
        float[] a = MemoryVectors.embed("Kate wants the kitchen lights dimmed at sunset", null, 0);
        float[] b = MemoryVectors.embed("dim the kitchen lights when the sun sets", null, 0);
        float[] c = MemoryVectors.embed("upload the TikTok video with hashtags tomorrow", null, 0);
        ok(a.length == MemoryVectors.DIM && Math.abs(norm(a) - 1) < 1e-4, "embedding is 256-d and L2-normalised");
        ok(Math.abs(MemoryVectors.cosine(a, a) - 1) < 1e-6, "cosine(self) = 1");
        ok(MemoryVectors.cosine(a, b) > MemoryVectors.cosine(a, c) + 0.1, "related memory scores higher than unrelated");
        ok(MemoryVectors.cosine(new float[MemoryVectors.DIM], a) == 0, "empty vector -> 0");
        Map<String, Integer> df = new HashMap<>(); df.put("kate", 100); df.put("garage", 1);
        ok(MemoryVectors.idf("garage", df, 100) > MemoryVectors.idf("kate", df, 100), "IDF: rare term weighs more");
        float[] q = MemoryVectors.embed("kate garage", df, 100), g = MemoryVectors.embed("garage door code", df, 100), k = MemoryVectors.embed("kate said hello", df, 100);
        ok(MemoryVectors.cosine(q, g) > MemoryVectors.cosine(q, k), "TF-IDF: rare-term match ranks first");
        ok(MemoryVectors.hybrid(0.5, 0) > MemoryVectors.hybrid(0.5, 3) && MemoryVectors.hybrid(0.5, 3) > MemoryVectors.hybrid(0.5, -1) && MemoryVectors.hybrid(0, -1) == 0, "hybrid: FTS rank credit");
        ok(Math.abs(MemoryVectors.hybrid(1, 0) - 1.0) < 1e-9, "hybrid weights sum to 1");
        float[] back = MemoryVectors.fromBytes(MemoryVectors.toBytes(a)); ok(Arrays.equals(a, back), "vector BLOB round trip");
        String fq = MemoryVectors.ftsQuery("lights\" OR 1=1 NEAR( kitchen*");
        ok(fq.equals("\"lights\" OR \"1\" OR \"1\" OR \"near\" OR \"kitchen\"") , "FTS query: every word quoted, no user operators (" + fq + ")");
        ok(MemoryVectors.ftsQuery("the a of") == null && MemoryVectors.ftsQuery(null) == null, "FTS query empty -> null");
        ok(MemoryVectors.validSource("com.sourceai.sevz") && MemoryVectors.validSource("com.unfiltered.chat") && MemoryVectors.validSource("com.sourcebots.app") && MemoryVectors.validSource("bot:Avil"), "valid sources");
        ok(!MemoryVectors.validSource("com.evil.app") && !MemoryVectors.validSource(null) && !MemoryVectors.validSource("bot:"), "unknown sources rejected");
        String st = app("UniversalMemoryStore.java");
        ok(st.contains("USING fts5(") && st.contains("USING fts4(") && st.contains("bm25(mem_fts)") && st.contains("MemoryVectors.hybrid("), "store: FTS5 (FTS4 fallback) + vector hybrid");
        ok(st.contains("app TEXT NOT NULL") && st.contains("ts INTEGER NOT NULL"), "rows keep source app + timestamp");
    }

    // ---------------- 5. hydration ----------------
    static Map<String, byte[]> assets(boolean tamper) throws Exception {
        Map<String, byte[]> m = new HashMap<>(); StringBuilder man = new StringBuilder();
        for (String r : AsrPhrases.REQUIRED) { byte[] b = ("model " + r).getBytes("UTF-8"); man.append(sha(b)).append("  ").append(r).append('\n'); m.put(AsrPhrases.ASSET_DIR + "/" + r, tamper && r.equals("am/final.mdl") ? "evil".getBytes("UTF-8") : b); }
        m.put(AsrPhrases.MANIFEST_ASSET, man.toString().getBytes("UTF-8"));
        return m;
    }
    static final class FakeEnv implements HydrationManager.Env {
        final Map<String, byte[]> as; final File dir; boolean broker = true; final List<String> said = new ArrayList<>();
        FakeEnv(Map<String, byte[]> a, File d) { as = a; dir = d; }
        public InputStream openAsset(String p) throws IOException { byte[] b = as.get(p); if (b == null) throw new FileNotFoundException(p); return new ByteArrayInputStream(b); }
        public File filesDir() { return dir; }
        public boolean initBroker() { return broker; }
        public boolean registerControlPlane() { return true; }
        public void say(String s) { said.add(s); }
        public void progress(HydrationManager.State s, String d) {}
    }
    static void hydration() throws Exception {
        File dir = Files.createTempDirectory("r029h").toFile();
        HydrationManager h = new HydrationManager();
        ok(!h.to(HydrationManager.State.READY) && h.state() == HydrationManager.State.IDLE, "illegal transition IDLE -> READY refused");
        FakeEnv env = new FakeEnv(assets(false), dir);
        ok(h.run(env) == HydrationManager.State.READY, "hydration reaches READY");
        ok(h.history().equals(Arrays.asList(HydrationManager.State.BROKER, HydrationManager.State.REGISTER, HydrationManager.State.EXTRACT, HydrationManager.State.VERIFY, HydrationManager.State.READY)), "state order broker > register > extract > verify > ready");
        boolean all = true; for (String r : AsrPhrases.REQUIRED) all &= HydrationManager.verify(new File(HydrationManager.modelDir(dir), r), sha(("model " + r).getBytes("UTF-8")));
        ok(all && HydrationManager.stamp(dir).isFile(), "every file extracted + SHA-256 verified, stamp written");
        ok(env.said.size() == 2 && env.said.get(1).contains("ready"), "spoken progress (start + ready)");
        FakeEnv env2 = new FakeEnv(assets(false), dir); HydrationManager h2 = new HydrationManager();
        ok(h2.run(env2) == HydrationManager.State.READY && env2.said.isEmpty(), "second launch: stamp matches, no re-extract, silent");
        File dir3 = Files.createTempDirectory("r029t").toFile(); FakeEnv bad = new FakeEnv(assets(true), dir3); HydrationManager h3 = new HydrationManager();
        ok(h3.run(bad) == HydrationManager.State.FAILED && !new File(HydrationManager.modelDir(dir3), "am/final.mdl").exists() && !new File(HydrationManager.modelDir(dir3), "am/final.mdl.part").exists(), "tampered file: FAILED and nothing half-trusted kept");
        ok(h3.lastError != null && h3.lastError.contains("Checksum mismatch"), "failure reason is plain");
        ok(h3.to(HydrationManager.State.BROKER), "FAILED can retry from the top");
        Map<String, byte[]> noMan = assets(false); noMan.remove(AsrPhrases.MANIFEST_ASSET);
        ok(new HydrationManager().run(new FakeEnv(noMan, Files.createTempDirectory("r029n").toFile())) == HydrationManager.State.FAILED, "no manifest -> FAILED (never trusts unlisted files)");
        FakeEnv nb = new FakeEnv(assets(false), Files.createTempDirectory("r029b").toFile()); nb.broker = false;
        HydrationManager h4 = new HydrationManager(); ok(h4.run(nb) == HydrationManager.State.FAILED && h4.history().size() == 2, "broker failure stops hydration");
        File f = new File(dir, "dl/x.bin");
        ok(HydrationManager.copyVerified(new ByteArrayInputStream("abc".getBytes("UTF-8")), f, sha("abc".getBytes("UTF-8"))) && f.isFile(), "verified download kept on exact SHA-256");
        ok(!HydrationManager.copyVerified(new ByteArrayInputStream("abd".getBytes("UTF-8")), new File(dir, "dl/y.bin"), sha("abc".getBytes("UTF-8"))) && !new File(dir, "dl/y.bin").exists(), "mismatched download deleted");
        for (HydrationManager.VoiceModel vm : HydrationManager.OPTIONAL) ok(vm.sha256.matches("[0-9a-f]{64}") && vm.url.startsWith("https://") && AsrPhrases.safeRelPath(vm.file), "optional model pinned: " + vm.id);
    }

    // ---------------- 6. self-update ----------------
    static void updater() throws Exception {
        ok("0.1.29".equals(SelfUpdater.versionFromTag("v0.1.29-37")) && "1.2".equals(SelfUpdater.versionFromTag("1.2")) && SelfUpdater.versionFromTag("latest") == null, "version from tag");
        ok(SelfUpdater.compareVersions("0.1.30", "0.1.29") > 0 && SelfUpdater.compareVersions("0.1.29", "0.1.29") == 0 && SelfUpdater.compareVersions("0.1.9", "0.1.29") < 0 && SelfUpdater.compareVersions("0.2", "0.1.99") > 0, "semantic compare");
        String h = "ab" + new String(new char[62]).replace('\0', 'c');
        ok(h.equals(SelfUpdater.digestHex("sha256:" + h)) && SelfUpdater.digestHex("md5:abc") == null && SelfUpdater.digestHex(null) == null, "GitHub digest parse");
        String base = "https://github.com/toniruffin27-wq/sevz/releases/download/v0.1.30-40/";
        SelfUpdater.Asset ci = new SelfUpdater.Asset("Sevz-v0.1.30-40.apk", base + "Sevz-v0.1.30-40.apk", "sha256:" + h, 1000);
        SelfUpdater.Asset un = new SelfUpdater.Asset("Sevz-v0.1.30-UNTESTED.apk", base + "Sevz-v0.1.30-UNTESTED.apk", "sha256:" + h, 1000);
        SelfUpdater.Asset evil = new SelfUpdater.Asset("Sevz-v0.1.30-UNTESTED.apk", "https://evil.example/x.apk", "sha256:" + h, 1000);
        ok(SelfUpdater.pickApk(Arrays.asList(ci, un)) == un && SelfUpdater.pickApk(Arrays.asList(ci)) == ci && SelfUpdater.pickApk(Arrays.asList(evil)) == null, "APK pick: -UNTESTED first, GitHub repo URLs only");
        List<String> pin = Collections.singletonList(EcosystemAuthBroker.CERT_SEVZ_GSAI);
        ok(SelfUpdater.gate("v0.1.30-40", "0.1.29", 43, un, h, "com.sourceai.sevz", 44, pin) == SelfUpdater.Verdict.OK, "all gates pass -> OK");
        ok(SelfUpdater.gate("v0.1.29-37", "0.1.29", 43, un, h, "com.sourceai.sevz", 44, pin) == SelfUpdater.Verdict.NOT_NEWER, "same version -> NOT_NEWER");
        ok(SelfUpdater.gate("v0.1.30-40", "0.1.29", 43, new SelfUpdater.Asset("a.apk", base + "a.apk", null, 10), h, "com.sourceai.sevz", 44, pin) == SelfUpdater.Verdict.NO_CHECKSUM, "no digest -> refuse");
        ok(SelfUpdater.gate("v0.1.30-40", "0.1.29", 43, un, h.replace('c', 'd'), "com.sourceai.sevz", 44, pin) == SelfUpdater.Verdict.BAD_CHECKSUM, "checksum mismatch -> refuse");
        ok(SelfUpdater.gate("v0.1.30-40", "0.1.29", 43, un, h, "com.evil", 44, pin) == SelfUpdater.Verdict.WRONG_PACKAGE, "wrong package -> refuse");
        ok(SelfUpdater.gate("v0.1.30-40", "0.1.29", 43, un, h, "com.sourceai.sevz", 43, pin) == SelfUpdater.Verdict.NOT_HIGHER_VERSION_CODE, "versionCode not higher -> refuse");
        ok(SelfUpdater.gate("v0.1.30-40", "0.1.29", 43, un, h, "com.sourceai.sevz", 44, Collections.singletonList(EcosystemAuthBroker.CERT_SOURCEBOTS)) == SelfUpdater.Verdict.BAD_CERT, "other signing key -> refuse");
        ok(SelfUpdater.gate("v0.1.30-40", "0.1.29", 43, un, h, "com.sourceai.sevz", 44, Arrays.asList(EcosystemAuthBroker.CERT_SEVZ_GSAI, EcosystemAuthBroker.CERT_SOURCEBOTS)) == SelfUpdater.Verdict.BAD_CERT, "multiple signers -> refuse");
        ok(SelfUpdater.gate("v0.1.30-40", "0.1.29", 43, new SelfUpdater.Asset("b.apk", base + "b.apk", "sha256:" + h, 0), h, "com.sourceai.sevz", 44, pin) == SelfUpdater.Verdict.TOO_BIG, "zero/oversize asset -> refuse");
        ok(SelfUpdater.explain(SelfUpdater.Verdict.OK).contains("Android will now ask you to confirm"), "honest about the OS install confirmation");
        String ru = app("SelfUpdateRunner.java");
        ok(ru.contains("canRequestPackageInstalls()") && ru.contains("ACTION_MANAGE_UNKNOWN_APP_SOURCES") && ru.contains("UpdateProvider.URI") && ru.contains("FLAG_GRANT_READ_URI_PERMISSION") && ru.contains("getPackageArchiveInfo("), "installer handoff via provider after archive checks");
    }

    // ---------------- 7. ADB one-shot ----------------
    static void adb() throws Exception {
        List<String> want = Arrays.asList(
                "adb shell pm grant com.sourceai.sevz android.permission.WRITE_SECURE_SETTINGS",
                "adb shell dumpsys deviceidle whitelist +com.sourceai.sevz",
                "adb shell dumpsys deviceidle whitelist +com.unfiltered.chat",
                "adb shell dumpsys deviceidle whitelist +com.sourcebots.app",
                "adb shell cmd appops set com.sourceai.sevz RUN_ANY_IN_BACKGROUND allow",
                "adb shell cmd appops set com.unfiltered.chat RUN_ANY_IN_BACKGROUND allow",
                "adb shell cmd appops set com.sourcebots.app RUN_ANY_IN_BACKGROUND allow",
                "adb shell dumpsys package com.sourceai.sevz | grep WRITE_SECURE_SETTINGS");
        ok(AdbBootstrap.commands().equals(want), "one-shot block: exact 8 lines for all three apps");
        ok(AdbBootstrap.block().equals(String.join("\n", want)), "Copy all = the 8 lines joined by newlines");
        ok(AdbBootstrap.label(want.get(0)).equals("Grant Sevz secure settings") && AdbBootstrap.label(want.get(3)).equals("Never pause SourceBots") && AdbBootstrap.label(want.get(5)).equals("Let Great Source AI run in background") && AdbBootstrap.label(want.get(7)).equals("Confirm the grant"), "per-line labels");
        ok(AdbBootstrap.statusSummary(true, true, true).equals("All 3 ready."), "summary all ready");
        ok(AdbBootstrap.statusSummary(false, true, false).startsWith("1 of 3 ready.") && AdbBootstrap.statusSummary(false, true, false).contains("run the one-time ADB lines") && AdbBootstrap.statusSummary(false, true, false).contains("hands"), "summary partial");
        ok(AdbBootstrap.statusSummary(false, false, false).startsWith("0 of 3 ready."), "summary none");
        String locked = String.join(" ", AdbBootstrap.ONE_UI_LOCKED).toLowerCase(Locale.ROOT);
        for (String w : new String[]{"mobile data", "airplane", "wi-fi", "bluetooth", "auto blocker", "play protect", "pin", "install confirmation"}) ok(locked.contains(w), "One UI locked list mentions " + w);
        ok(AdbBootstrap.usbSteps().size() >= 5 && AdbBootstrap.wirelessSteps().size() >= 5 && String.join(" ", AdbBootstrap.wirelessSteps()).contains("adb pair"), "USB + Termux wireless steps");
        ok(!AdbBootstrap.REFUSAL.isEmpty() && AdbBootstrap.REFUSAL.contains("USB"), "refusal has plug-in guidance");
        ok(AdbBootstrap.PILL_GREEN_FILL != AdbBootstrap.PILL_AMBER_FILL && !LuxuryTokens.blue(AdbBootstrap.PILL_AMBER_INK) && !LuxuryTokens.blue(AdbBootstrap.PILL_GREEN_INK), "green/amber pills, no blue");
        // every Settings.Secure/Global write goes through the gate
        File[] all = Paths.get(root, "app/src/main/java/com/sourceai/sevz").toFile().listFiles();
        for (File f : all) { String s = new String(Files.readAllBytes(f.toPath()), "UTF-8"); if (f.getName().equals("SecureSettingsGate.java")) continue;
            ok(!s.contains("Settings.Secure.put") && !s.contains("Settings.Global.put"), f.getName() + " writes secure/global settings only through SecureSettingsGate"); }
        String g = app("SecureSettingsGate.java");
        ok(g.indexOf("checkWriteSecureSettings(c)") < g.indexOf("Settings.Secure.putString") && g.lastIndexOf("checkWriteSecureSettings(c)") < g.indexOf("Settings.Global.putString") && g.contains("catch (Throwable"), "gate checks the grant before every write and never throws");
        String da = app("DeviceAccessActivity.java");
        ok(da.contains("Re-check status") && da.contains("\"Copy all \"") && da.contains("\"Copy\"") && da.contains("AdbBootstrap.usbSteps()") && da.contains("AdbBootstrap.wirelessSteps()") && da.contains("AdbBootstrap.ONE_UI_LOCKED") && da.contains("isIgnoringBatteryOptimizations") && da.contains("tts.speak("), "wizard: pills, copy buttons, re-check with speech, steps, locked list");
    }

    // ---------------- 8. zero navy / zero blue ----------------
    static boolean blueFamily(int c) { int r = (c >> 16) & 255, g = (c >> 8) & 255; return LuxuryTokens.blue(c) && r <= g + 10; }
    static void zeroBlue() throws Exception {
        Pattern p = Pattern.compile("#([0-9A-Fa-f]{8}|[0-9A-Fa-f]{6})\\b|0x([0-9A-Fa-f]{8})\\b");
        List<File> files = new ArrayList<>();
        for (File f : Paths.get(root, "app/src/main/java/com/sourceai/sevz").toFile().listFiles()) if (!f.getName().equals("MemoryVectors.java")) files.add(f);   // FNV hash constants aren't colours
        for (String d : new String[]{"drawable", "values", "layout"}) { File[] fs = Paths.get(root, "app/src/main/res/" + d).toFile().listFiles(); if (fs != null) files.addAll(Arrays.asList(fs)); }
        int scanned = 0;
        for (File f : files) {
            if (!f.getName().endsWith(".java") && !f.getName().endsWith(".xml")) continue;
            String s = new String(Files.readAllBytes(f.toPath()), "UTF-8"); scanned++;
            ok(!s.toLowerCase(Locale.ROOT).contains("0a0f24"), f.getName() + " has no navy #0A0F24");
            Matcher m = p.matcher(s);
            while (m.find()) { String h = m.group(1) != null ? m.group(1) : m.group(2); int c = (int) Long.parseLong(h.substring(h.length() - 6), 16); if (blueFamily(c)) ok(false, f.getName() + " blue/navy colour " + m.group()); }
        }
        ok(scanned > 100, "scanned all sources + resources (" + scanned + ")");
        ok(blueFamily(0xFF0A0F24) && blueFamily(0xFF3FE0FF) && blueFamily(0xFF7EC8F0) && !blueFamily(0xFFA66BFF) && !blueFamily(0xFF151112), "detector sanity (navy/cyan/sky flagged; violet/obsidian not)");
        // LockOverlay 0.1.28 intact
        ok(LuxuryTokens.lockCardWidthDp(1280f) == 360f && LuxuryTokens.lockKeySizeDp(360f) == 76f, "lock card 360dp / 76dp keys intact");
        ok(LuxuryTokens.NIGHT_LOCK[3] == 0xFFF5C6AA && LuxuryTokens.PEACH_SKY[3] == 0xFFFFD8BE && LuxuryTokens.GLASS_DARK == 0xEB151112 && LuxuryTokens.GLASS_KEY == 0xF01E1816, "peach bottoms + obsidian card/keys intact");
        String lo = app("LockOverlay.java"); ok(lo.contains("setFillViewport(true)") && lo.contains("new ScrollView(a)"), "lock ScrollView intact");
        ok(app("Theme.java").contains("#CC151112") && app("Kit.java").contains("#CC151112") && app("MainActivity.java").contains("0xCC151112"), "navy surfaces now warm obsidian #CC151112");
    }

    // ---------------- 9. wiring + hard rules ----------------
    static void wiring() throws Exception {
        String man = src("app/src/main/AndroidManifest.xml");
        ok(man.contains("android:name=\".OAuthRedirectActivity\"") && man.contains("<data android:scheme=\"com.sourceai.sevz\" android:path=\"/oauth2redirect\" />") && man.contains("android.intent.category.BROWSABLE"), "OAuth redirect intent-filter");
        ok(man.contains("android:name=\".UpdateProvider\" android:authorities=\"com.sourceai.sevz.update\" android:exported=\"false\" android:grantUriPermissions=\"true\""), "update provider private + per-file grant");
        ok(man.contains("android.permission.REQUEST_INSTALL_PACKAGES") && man.contains("android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"), "install + battery permissions declared");
        ok(app("MainActivity.java").contains("HydrationRunner.start(this, null)") && app("MainActivity.java").indexOf("HydrationRunner.start(this, null)") > app("MainActivity.java").indexOf("private void afterUnlock()"), "hydration runs after unlock");
        ok(app("SettingsActivity.java").contains("SelfUpdateRunner.checkAndInstall(this)") && app("SettingsActivity.java").contains("HydrationRunner.start("), "Settings: update + hydration entries");
        String hub = app("BotsHubActivity.java");
        ok(hub.contains("spoken.start(") && hub.contains("dlg.getButton(AlertDialog.BUTTON_POSITIVE).performClick()") && hub.indexOf("client().deleteBot(b, true)") > hub.indexOf("setPositiveButton(\"Yes, delete it\""), "spoken yes presses the same confirmed-delete button");
        String lv = app("LiveVoiceActivity.java");
        ok(lv.contains("OfflineAsr.load(") && lv.contains("AsrPhrases.command(") && lv.contains("DeviceAccessActivity.spokenStatus(") && lv.contains("UniversalMemoryStore.get("), "live voice: real engine, voice commands, shared memory");
        String gr = src("app/build.gradle");
        ok(gr.contains("versionCode 43") && gr.contains("versionName '0.1.29'"), "version 0.1.29 / 43");
        ok(src(".github/workflows/build.yml").contains("sh tests/r029/run.sh"), "r029 wired into CI");
        String[] mine = {"AsrPhrases", "OAuthPkce", "MemoryVectors", "HydrationManager", "HydrationRunner", "SelfUpdater", "SelfUpdateRunner", "UpdateProvider", "GoogleOAuth", "GoogleApis", "OAuthRedirectActivity", "UniversalMemoryStore", "SecureSettingsGate", "SpokenConfirm", "OfflineAsr", "AuthBrokerService", "EcosystemAuthBroker", "AdbBootstrap", "DeviceAccessActivity", "ConnectorsActivity", "BotsHubActivity", "LiveVoiceActivity"};
        for (String f : mine) { String s = app(f + ".java").toLowerCase(Locale.ROOT);
            ok(!s.contains("gr" + "ok") && !s.contains("x" + "ai"), f + " has no forbidden strings");
            ok(!s.contains("android.speech.speechrecognizer") && !s.contains("recognizerintent"), f + " never uses Google speech recognition"); }
        ok(sha(Files.readAllBytes(Paths.get(root, "app/src/main/java/com/sourceai/sevz/GenPolicy.java"))).equals("74f93a607a7ece4676a040b3bd8d3b1993cbf312d45cf8183d917e92c5bdb3b8"), "GenPolicy byte-identical");
    }
}
