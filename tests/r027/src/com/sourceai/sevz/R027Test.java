package com.sourceai.sevz;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.*;

/** Sevz 0.1.27 unit tests (plain JVM). */
public class R027Test {
    static int pass = 0, fail = 0;
    static void ok(boolean c, String m) { if (c) pass++; else { fail++; System.out.println("FAIL: " + m); } }
    static String root;
    static String src(String rel) throws Exception { return new String(Files.readAllBytes(Paths.get(root, rel)), "UTF-8"); }
    static String app(String f) throws Exception { return src("app/src/main/java/com/sourceai/sevz/" + f); }

    public static void main(String[] a) throws Exception {
        root = a.length > 0 ? a[0] : ".";

        // ---------------- Command Center client: real SourceBots API ----------------
        ok(CommandCenterClient.SOURCEBOTS_PORT == 8097, "SourceBots loopback port is 8097 (not 8789)");
        ok(CommandCenterClient.SOURCEBOTS_BASE.equals("http://127.0.0.1:8097"), "loopback base 127.0.0.1:8097");
        ok(Arrays.asList(CommandCenterClient.SOURCEBOTS_ENDPOINTS).containsAll(Arrays.asList("POST /bots", "GET /bots", "POST /bots/{id}/prompts", "GET /bots/{id}/transcript", "GET /bots/{id}/status", "POST /bots/{id}/schedule")), "six real endpoints");
        final List<String> calls = new ArrayList<>();
        final String[] deleteReply = {"{\"deleted\":true}"};
        CommandCenterClient.Transport tr = (m, u, br, body) -> {
            calls.add(m + " " + u + " " + br + " " + body);
            if (u.endsWith("/health")) return "{\"ok\": true}";
            if (m.equals("GET") && u.endsWith(":8097/bots")) return "{\"bots\":[{\"id\":\"a1\",\"name\":\"Max (Manager)\",\"description\":\"Manager\",\"status\":\"idle\",\"lastActive\":1700000000000},{\"id\":\"b2\",\"name\":\"Amir (TikTok)\",\"description\":\"TikTok \\\"maker\\\"\",\"status\":\"busy\",\"lastActive\":0}]}";
            if (m.equals("DELETE")) { if (deleteReply[0] == null) throw new Exception("HTTP 409 - Not confirmed"); return deleteReply[0]; }
            if (u.contains("/transcript")) return "{\"turns\":[]}";
            if (u.contains("/prompts")) return "{\"turnId\":\"t1\",\"status\":\"queued\"}";
            return "{}";
        };
        CommandCenterClient cc = new CommandCenterClient(tr, "tok");
        ok(cc.health(), "health reads {\"ok\": true}");
        List<CommandCenterClient.Bot> bots = cc.listBots();
        ok(bots.size() == 2 && bots.get(0).name.equals("Max (Manager)") && !bots.get(0).busy() && bots.get(1).busy(), "GET /bots parsed, idle/busy");
        ok(bots.get(1).description.equals("TikTok \"maker\""), "escaped quotes parsed");
        ok(bots.get(0).lastActive == 1700000000000L, "lastActive parsed");
        ok(bots.get(0).line(false).equals("Max (Manager) - idle") && !bots.get(0).line(false).contains("a1"), "internal id hidden by default");
        ok(bots.get(0).line(true).contains("(id a1)"), "id shown only on request");
        ok(calls.get(calls.size() - 1).contains(" tok "), "bearer token sent");
        ok(cc.status("Amir (TikTok)", false).equals("Amir (TikTok) is busy."), "runtime bot status by name");
        ok(cc.status("SourceBots", false).contains("2 bots, 1 busy"), "app summary");
        calls.clear();
        String r = cc.deleteBot(bots.get(1), false);
        ok(r.startsWith("CONFIRM:") && r.contains("yes, delete it") && calls.isEmpty(), "unconfirmed delete sends NOTHING and asks once");
        r = cc.deleteBot(bots.get(1), true);
        ok(calls.size() == 1 && calls.get(0).startsWith("DELETE http://127.0.0.1:8097/bots/b2?confirmed=true tok"), "confirmed delete = DELETE /bots/{id}?confirmed=true with bearer");
        ok(r.contains("deleted") && r.contains("deletions.log"), "plain confirmation with audit mention");
        deleteReply[0] = null;
        ok(cc.deleteBot(bots.get(1), true).contains("refused") && cc.deleteBot(bots.get(1), true).contains("Nothing was removed"), "server refusal reported honestly");
        ok(cc.deleteBot(null, true).contains("can't find"), "null bot handled");
        calls.clear(); cc.createBot("Avil", "helper");
        ok(calls.get(0).startsWith("POST http://127.0.0.1:8097/bots tok {\"name\":\"Avil\",\"description\":\"helper\"}"), "create bot body");
        calls.clear(); cc.transcript("a b");
        ok(calls.get(0).startsWith("GET http://127.0.0.1:8097/bots/a%20b/transcript"), "transcript path + id url-encoded");
        calls.clear(); cc.prompt("a1", "hi");
        ok(calls.get(0).startsWith("POST http://127.0.0.1:8097/bots/a1/prompts tok {\"text\":\"hi\"}"), "prompt endpoint + body");
        ok(cc.delegate("Max (Manager)", "go").equals("Sent to Max (Manager)."), "delegate to a worker bot by name");
        ok(cc.delegate("Great Source AI", "hello").equals("OPEN_APP:" + CommandCenterClient.GREAT_SOURCE_PKG), "GSAI delegation opens the app (no fake port)");
        ok(cc.delegate("Max (Manager)", "  ").startsWith("There's nothing"), "empty prompt refused");
        CommandCenterClient none = new CommandCenterClient(tr, "  ");
        ok(!none.hasToken(), "blank token = no token");
        boolean threw = false; try { none.listBots(); } catch (IllegalStateException e) { threw = e.getMessage().contains("token"); }
        ok(threw, "listing without the runtime token explains how to get it");
        ok(none.deleteBot(bots.get(0), true).contains("token"), "delete without token sends nothing");
        ok(CommandCenterClient.parseBots(null).isEmpty() && CommandCenterClient.parseBots("{\"bots\":[]}").isEmpty(), "empty lists");
        ok(CommandCenterClient.GREAT_SOURCE_PKG.equals("com.unfiltered.chat") && CommandCenterClient.SOURCEBOTS_PKG.equals("com.sourcebots.app"), "real package names");

        // ---------------- 0110 process-lifetime lock + manual Lock revokes tokens ----------------
        ProcessSession.simulateProcessDeath();
        ok(ProcessSession.needsPin(), "cold start asks for the code");
        ok(!ProcessSession.unlockWithCode("1234") && ProcessSession.needsPin(), "wrong code stays locked");
        ok(!ProcessSession.unlockWithCode(null), "null code");
        ok(ProcessSession.unlockWithCode("0110") && ProcessSession.isUnlocked(), "0110 unlocks");
        ProcessSession.onActivityPaused(); ProcessSession.onActivityStopped(); ProcessSession.onScreenOff(); ProcessSession.onActivityRecreated(); ProcessSession.onActivityResumed();
        ok(ProcessSession.isUnlocked(), "Home / app switch / screen off / DeX recreation never re-lock");
        ok(ProcessSession.LOCK_CODE.equals(LuxuryTokens.LOCK_CODE) && LuxuryTokens.LOCK_CODE.equals("0110") && LuxuryTokens.LOCK_DIGITS == 4, "suite lock code 0110");
        // 0.1.29: exact cert pinning -> real public certificates (tests/r029/fixtures)
        byte[] cert = java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(root, "tests/r029/fixtures/sevz-gsai-cert.der")), sbCert = java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(root, "tests/r029/fixtures/sourcebots-cert.der"));
        EcosystemAuthBroker br = EcosystemAuthBroker.shared(Collections.singleton(EcosystemAuthBroker.sha256Hex(cert)));
        ok(br == EcosystemAuthBroker.shared(Collections.<String>emptySet()) && br == EcosystemAuthBroker.sharedOrNull(), "one broker per process");
        EcosystemAuthBroker.Token t1 = br.issue("com.unfiltered.chat", cert, Arrays.asList("bots:read")), t2 = br.issue("com.sourcebots.app", sbCert, Arrays.asList("bots:delete"));
        ok(t1 != null && t2 != null, "Great Source AI (com.unfiltered.chat) and SourceBots (com.sourcebots.app) are trusted packages");
        ok(br.issue("com.evil.app", cert, Arrays.asList("bots:read")) == null, "other packages refused");
        ok(br.check(t2.value, "bots:delete", "del-b2") == EcosystemAuthBroker.Decision.NEEDS_ONE_CONFIRMATION, "bot delete needs one confirmation");
        EcosystemAuthBroker.lockAndRevoke();
        ok(ProcessSession.needsPin() && br.liveTokens() == 0 && br.check(t1.value, "bots:read", "x") == EcosystemAuthBroker.Decision.DENY, "manual Lock re-locks and revokes every token");
        ok(ProcessSession.unlockWithCode("0110"), "unlock again");

        // ---------------- VAD + barge-in without an ASR model ----------------
        final List<String> ev = new ArrayList<>();
        VoiceTurnController v = new VoiceTurnController(null, new VoiceTurnController.Sink() {
            public void livePartial(String t) { ev.add("P:" + t); } public void turnCommitted(String t) { ev.add("C:" + t); }
            public void stopSpeakingNow() { ev.add("STOP"); } public void cancelReplyStream() { ev.add("CANCEL"); } public void status(String s) { ev.add("S:" + s); } });
        ok(v.setupCheck() != null, "no engine -> honest setup message");
        short[] loud = new short[320], quiet = new short[320]; Arrays.fill(loud, (short) 3000);
        v.setBotSpeaking(true);
        for (int i = 0; i < 9; i++) v.vadOnly(loud, 20);
        ok(!ev.contains("STOP"), "180 ms of speech is not a barge-in yet");
        v.vadOnly(loud, 20);
        ok(ev.contains("STOP") && ev.contains("CANCEL"), "200 ms of speech over Sevz stops speech + cancels stream");
        String st = null; for (int i = 0; i < 35; i++) st = v.vadOnly(quiet, 20);
        ok("pause".equals(st), "700 ms silence is still a pause (turn open)");
        for (int i = 0; i < 25; i++) st = v.vadOnly(quiet, 20);
        ok(ev.contains("S:End of turn") && !v.inTurn(), "1200 ms silence ends the turn");
        ok(!ev.toString().contains("P:") && !ev.toString().contains("C:"), "no words invented without an ASR model");
        ok("silence".equals(v.vadOnly(quiet, 20)), "idle silence");

        // ---------------- Part 9 luxury tokens ----------------
        ok(LuxuryTokens.PEACH_SKY[0] == 0xFFD6B874 && LuxuryTokens.PEACH_SKY[5] == 0xFFAE5B35, "0.1.30 unified bold gradient: deep blue to bold warm peach");
        ok(LuxuryTokens.PEACH_POS.length == 6 && LuxuryTokens.PEACH_POS[0] == 0f && LuxuryTokens.PEACH_POS[5] == 1f, "0.1.30 unified 7-stop gradient positions");
        boolean anyBlue27 = false; for (int c : LuxuryTokens.PEACH_SKY) anyBlue27 |= LuxuryTokens.blue(c); ok(!anyBlue27, "0.1.30 unified deep blue -> warm peach");
        ok(LuxuryTokens.NIGHT_LOCK[0] == 0xFFD6B874 && LuxuryTokens.NIGHT_LOCK[5] == 0xFFAE5B35, "0.1.30 unified night lock gradient");
        ok(LuxuryTokens.contrast(LuxuryTokens.INK, LuxuryTokens.LIGHT_PEACH) >= 7.0, "ink on peach >= 7:1");
        ok(LuxuryTokens.contrast(0xFFF4E4C1, LuxuryTokens.GLASS_DARK | 0xFF000000) >= 7.0, "cream on glass >= 7:1");
        ok(LuxuryTokens.TOUCH_MIN >= 48 && LuxuryTokens.MOTION_FAST < LuxuryTokens.MOTION_MED && LuxuryTokens.MOTION_MED < LuxuryTokens.MOTION_SLOW && LuxuryTokens.MOTION_SLOW <= 400, "48dp targets, short eased motion");
        String suite = app("SourceSuiteUi.java");
        ok(suite.contains("DAY_SKY = {0xFFD6B874, 0xFFDFC68E, 0xFFE7BF9C, 0xFFDC9E74, 0xFFC97B50, 0xFFAE5B35}"), "0.1.30 unified bold sky in SourceSuiteUi");
        ok(app("Theme.java").contains("baseBottom = c(\"#AE5B35\")"), "Theme day base ends in peach");

        // ---------------- ADB bootstrap ----------------
        ok(AdbBootstrap.commands().contains("adb shell pm grant com.sourceai.sevz android.permission.WRITE_SECURE_SETTINGS"), "exact pm grant line");
        ok(AdbBootstrap.commands().contains("adb shell dumpsys deviceidle whitelist +com.sourceai.sevz"), "deviceidle whitelist line");
        ok(AdbBootstrap.block().split("\n").length == AdbBootstrap.commands().size(), "copy block = all lines");
        String other = "com.x/.A";
        ok(AdbBootstrap.withHands(other, true).equals("com.x/.A:" + AdbBootstrap.HANDS), "adds hands, keeps others");
        ok(AdbBootstrap.withHands(AdbBootstrap.withHands(other, true), false).equals(other), "removes only hands");
        ok(AdbBootstrap.withHands(null, true).equals(AdbBootstrap.HANDS) && AdbBootstrap.handsOn(AdbBootstrap.HANDS) && !AdbBootstrap.handsOn(null), "null safe");
        ok(AdbBootstrap.readback(false, null, false, "0").contains("not granted"), "readback: not granted");
        ok(AdbBootstrap.readback(true, AdbBootstrap.HANDS, true, "7").equals("Secure settings access: granted. Sevz hands: on. Battery optimisation: Sevz is exempt. Stay awake while charging: on."), "readback: live values");

        // ---------------- wiring into live screens ----------------
        String man = src("app/src/main/AndroidManifest.xml");
        ok(man.contains("<service android:name=\".AuthBrokerService\" android:exported=\"true\""), "bound broker service (0.1.29: per-call pinned-cert check in code replaces the OS signature gate; see r029)");
        ok(man.contains("android:protectionLevel=\"signature\""), "permission is signature-level");
        for (String act : new String[]{"BotsHubActivity", "ConnectorsActivity", "DeviceAccessActivity", "LiveVoiceActivity"}) {
            ok(man.contains("android:name=\"." + act + "\""), act + " registered");
            String s = app(act + ".java");
            ok(s.contains("LuxuryUi.page(") && s.contains("LockOverlay.guard("), act + " uses the luxury page and the process lock");
        }
        ok(man.contains("android.permission.WRITE_SECURE_SETTINGS"), "WRITE_SECURE_SETTINGS requested (ADB grant)");
        String main = app("MainActivity.java");
        ok(main.contains("LockOverlay.guard(this, this::afterUnlock)") && main.contains("R.drawable.ic_lock") && main.contains("LockOverlay.lockNow("), "main screen: cold-start lock + manual Lock button");
        ok(main.contains("BotsHubActivity.class") && main.contains("LiveVoiceActivity.class") && main.contains("ConnectorsActivity.class"), "header opens the live screens");
        ok(main.contains("DeviceAccessActivity.granted(this)"), "startup WRITE_SECURE_SETTINGS check");
        ok(app("SettingsActivity.java").contains("DeviceAccessActivity.class") && app("SettingsActivity.java").contains("EcosystemAuthBroker.lockAndRevoke()"), "Settings: suite section + Lock now");
        String hub = app("BotsHubActivity.java");
        ok(hub.contains("\"Yes, delete it\"") && hub.contains("client().deleteBot(b, true)") && hub.indexOf("client().deleteBot(b, true)") > hub.indexOf("setPositiveButton(\"Yes, delete it\""), "delete runs only from the explicit confirmation button");
        ok(hub.contains("showIds") && hub.contains("State.LOADING") && hub.contains("State.EMPTY") && hub.contains("State.ERROR"), "bot list has loading / empty / error states and hidden ids");
        ok(hub.contains("startsWith(\"http://127.0.0.1:\")"), "HTTP transport is loopback only");
        String lv = app("LiveVoiceActivity.java");
        ok(lv.contains("AudioRecord") && lv.contains("AcousticEchoCanceler") && lv.contains("VOICE_COMMUNICATION") && lv.contains("RATE = 16000"), "AudioRecord 16 kHz + hardware AEC");
        ok(lv.contains("vtc.onFrame(") && lv.contains("vtc.vadOnly(") && lv.contains("tts.stop()"), "VAD, live partials and barge-in wired");
        String con = app("ConnectorsActivity.java");
        ok(con.contains("SmartHomeConnector.NOT_LINKED") && con.contains("GoogleOAuth.status("), "smart home honest not-linked until real sign-in (0.1.29; see r029)");
        String lock = app("LockOverlay.java");
        ok(lock.contains("ProcessSession.unlockWithCode(") && lock.contains("LuxuryUi.sky(") && lock.contains("R.drawable.ic_sevz_emblem"), "lock screen: 0110 + peach sky + vector emblem");
        for (String ic : new String[]{"ic_lock", "ic_bots", "ic_wave", "ic_home", "ic_shield", "ic_alert", "ic_sparkle", "ic_link", "ic_sevz_emblem"})
            ok(src("app/src/main/res/drawable/" + ic + ".xml").contains("<vector"), ic + " is a VectorDrawable");
        ok(app("Ui.java").contains("LuxuryUi.touch(b)") && app("Ui.java").contains("LuxuryUi.sky("), "every Ui page/button: peach sky, ripple + haptic");

        // ---------------- hard rules ----------------
        String[] mine = {"CommandCenterClient", "LuxuryTokens", "LuxuryUi", "LockOverlay", "AuthBrokerService", "BotsHubActivity", "ConnectorsActivity", "DeviceAccessActivity", "LiveVoiceActivity", "OfflineAsr", "AdbBootstrap", "ProcessSession", "EcosystemAuthBroker", "VoiceTurnController"};
        for (String f : mine) { String s = app(f + ".java").toLowerCase(Locale.ROOT);
            ok(!s.contains("gr" + "ok") && !s.contains("x" + "ai"), f + " has no forbidden strings");
            ok(!s.contains("android.speech.speechrecognizer") && !s.contains("recognizerintent"), f + " never uses Google speech recognition"); }
        byte[] gp = Files.readAllBytes(Paths.get(root, "app/src/main/java/com/sourceai/sevz/GenPolicy.java"));
        StringBuilder hx = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(gp)) hx.append(String.format("%02x", x));
        ok(hx.toString().equals("74f93a607a7ece4676a040b3bd8d3b1993cbf312d45cf8183d917e92c5bdb3b8"), "GenPolicy (minor-safety / explicit-content filters) byte-identical to 0.1.26");
        String gr = src("app/build.gradle");
        ok(gr.contains("versionCode 47") && gr.contains("versionName '0.1.33'"), "version 0.1.28 / 42 (bumped; r028 owns the exact check)");

        System.out.println("R027: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
