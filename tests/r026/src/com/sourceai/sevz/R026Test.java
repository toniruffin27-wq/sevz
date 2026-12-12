package com.sourceai.sevz;

import java.nio.file.*;
import java.util.*;

public class R026Test {
    static int pass = 0, fail = 0;
    static void ok(boolean c, String n) { if (c) pass++; else { fail++; System.out.println("FAIL: " + n); } }

    public static void main(String[] a) throws Exception {
        String root = a.length > 0 ? a[0] : ".";
        // ---- process-lifetime PIN session
        ProcessSession.simulateProcessDeath();
        ok(ProcessSession.needsPin(), "cold start needs PIN");
        ok(!ProcessSession.unlock(false), "wrong code does not unlock");
        ok(ProcessSession.unlock(true), "right code unlocks");
        ProcessSession.onActivityPaused(); ProcessSession.onActivityStopped(); ProcessSession.onScreenOff(); ProcessSession.onActivityRecreated(); ProcessSession.onActivityResumed();
        ok(ProcessSession.isUnlocked(), "background/home/screen-off/DeX recreate never re-lock");
        long[] now = {1000}; ProcessSession.clock = () -> now[0];
        now[0] += 24L * 3600 * 1000; ok(ProcessSession.isUnlocked(), "no idle timer re-lock after 24h");
        ProcessSession.setUserExpiryMinutes(10); now[0] += 11 * 60000; ok(!ProcessSession.isUnlocked(), "Kate-configured expiry locks");
        ProcessSession.unlock(true); ProcessSession.lockManual(); ok(ProcessSession.needsPin(), "manual lock locks");
        ProcessSession.unlock(true); ProcessSession.simulateProcessDeath(); ok(ProcessSession.needsPin(), "process kill needs PIN");
        ProcessSession.clock = System::currentTimeMillis;

        // ---- auth broker
        // 0.1.29: exact cert pinning -> use the real public certificates (tests/r029/fixtures) instead of made-up bytes
        byte[] cert = java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(root, "tests/r029/fixtures/sourcebots-cert.der")), gsaiCert = java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(root, "tests/r029/fixtures/sevz-gsai-cert.der")), evil = "other".getBytes("UTF-8");
        EcosystemAuthBroker b = new EcosystemAuthBroker(Collections.singleton(EcosystemAuthBroker.sha256Hex(cert)));
        ok(b.issue("com.sourcebots.app", cert, Arrays.asList("bots:read")) == null, "locked session issues no token");
        ProcessSession.unlock(true);
        ok(b.issue("com.evil.app", cert, Arrays.asList("bots:read")) == null, "unknown package refused");
        ok(b.issue("com.sourcebots.app", evil, Arrays.asList("bots:read")) == null, "wrong signing cert refused");
        ok(b.issue("com.sourcebots.app", cert, Arrays.asList("root:all")) == null, "unknown scope refused");
        EcosystemAuthBroker.Token t = b.issue("com.sourcebots.app", cert, Arrays.asList("bots:read", "bots:invoke", "send:external"));
        ok(t != null && t.value.length() == 64, "trusted caller gets token");
        for (int i = 0; i < 10; i++) ok(b.check(t.value, "bots:read", "x") == EcosystemAuthBroker.Decision.ALLOW, "routine call #" + i + " no prompt");
        ok(b.check(t.value, "memory:write", "m") == EcosystemAuthBroker.Decision.DENY, "scope not granted denied");
        ok(b.check(t.value, "send:external", "mail1") == EcosystemAuthBroker.Decision.NEEDS_ONE_CONFIRMATION, "external send needs one confirm");
        b.confirm("send:external", "mail1");
        ok(b.check(t.value, "send:external", "mail1") == EcosystemAuthBroker.Decision.ALLOW, "confirmed once -> not asked again");
        ok(b.check(t.value, "send:external", "mail2") == EcosystemAuthBroker.Decision.NEEDS_ONE_CONFIRMATION, "different action asks again");
        ok(b.check("nope", "bots:read", "x") == EcosystemAuthBroker.Decision.DENY, "bad bearer denied");
        ProcessSession.lockManual();
        ok(b.check(t.value, "bots:read", "x") == EcosystemAuthBroker.Decision.DENY, "manual lock kills tokens");
        ProcessSession.unlock(true);
        EcosystemAuthBroker.Token t2 = b.issue("com.unfiltered.chat", gsaiCert, Arrays.asList("chat:stream"));
        ok(t2 != null && b.check(t2.value, "chat:stream", "s") == EcosystemAuthBroker.Decision.ALLOW, "Great Source AI token works");
        b.revokeAll(); ok(b.liveTokens() == 0, "revokeAll clears");

        // ---- command center client
        final List<String> calls = new ArrayList<>();
        // 0.1.27: SourceBots' real loopback port (8097) and real endpoints; Great Source AI is an app-launch target (no fake port)
        CommandCenterClient cc = new CommandCenterClient((m, u, br, body) -> {
            calls.add(m + " " + u + " " + br + " " + body);
            if (u.endsWith(":8097/bots") && m.equals("GET")) return "{\"bots\":[{\"id\":\"b1\",\"name\":\"Avil\",\"description\":\"\",\"status\":\"busy\",\"lastActive\":5}]}";
            return "{}"; }, "tok");
        ok(cc.status("SourceBots", false).startsWith("SourceBots is busy"), "busy status, no id");
        ok(cc.status("Great Source AI", true).contains("no local API") && cc.status("Great Source AI", true).contains("(id greatsource)"), "GSAI honest app target, id on request");
        ok(cc.status("Nobody", false).contains("don't have"), "unknown bot plain");
        ok(cc.delegate("sourcebots", "Say \"hi\"\n").equals("Sent to Avil."), "delegate ok");
        ok(calls.get(calls.size() - 1).contains("/bots/b1/prompts") && calls.get(calls.size() - 1).contains("\\\"hi\\\"\\n") && calls.get(calls.size() - 1).contains(" tok "), "prompt json-escaped + bearer sent");
        ok(cc.delegate("Great Source AI", "x").equals("OPEN_APP:com.unfiltered.chat"), "GSAI delegation opens the app");
        ok(new CommandCenterClient((m, u, br, body) -> "{}", null).status("SourceBots", false).contains("token"), "no token -> token hint");
        cc.add(new CommandCenterClient.Target("Amir (TikTok)", "w1", "http://127.0.0.1:8791"));
        ok(cc.targets().size() == 3, "worker bot registered");
        ok(CommandCenterClient.SOURCEBOTS_ENDPOINTS.length == 6, "6 loopback endpoints");

        // ---- smart home
        final boolean[] linked = {false};
        final List<SmartHomeConnector.Device> devs = new ArrayList<>();
        devs.add(new SmartHomeConnector.Device("Kitchen lights", "light"));
        devs.add(new SmartHomeConnector.Device("Front door", "lock"));
        devs.add(new SmartHomeConnector.Device("Hall thermostat", "thermostat"));
        devs.add(new SmartHomeConnector.Device("Porch camera", "camera"));
        final int[] executed = {0};
        SmartHomeConnector sh = new SmartHomeConnector(new SmartHomeConnector.Platform() {
            public boolean linked() { return linked[0]; }
            public List<SmartHomeConnector.Device> devices() { return devs; }
            public Map<String, Object> execute(SmartHomeConnector.Device d, String c, Map<String, Object> args) throws Exception {
                executed[0]++; Map<String, Object> s = new HashMap<>();
                if (c.equals("on_off")) s.put("on", args.get("on"));
                if (c.equals("set_temperature")) s.put("degrees", args.get("degrees"));
                if (c.equals("unlock")) throw new Exception("vendor PIN required");
                return s; } });
        Map<String, Object> off = new HashMap<>(); off.put("on", false);
        ok(sh.run("Kitchen lights", "on_off", off, false).equals(SmartHomeConnector.NOT_LINKED) && executed[0] == 0, "not linked -> honest, nothing executed");
        ok(sh.searchTools("lights").isEmpty(), "no tools when not linked");
        linked[0] = true;
        ok(sh.searchTools("kitchen").size() == 2, "discovery by keyword");
        ok(sh.searchTools("door").get(0).startsWith("smart_home.lock."), "lock discovered");
        ok(sh.run("Kitchen lights", "on_off", off, false).equals("Kitchen lights is off."), "natural state report");
        Map<String, Object> t70 = new HashMap<>(); t70.put("degrees", 70);
        ok(sh.run("Hall thermostat", "set_temperature", t70, false).equals("Hall thermostat is set to 70."), "thermostat report");
        Map<String, Object> t200 = new HashMap<>(); t200.put("degrees", 200);
        ok(sh.run("Hall thermostat", "set_temperature", t200, false).contains("45-90"), "range validated");
        Map<String, Object> strOn = new HashMap<>(); strOn.put("on", "yes");
        ok(SmartHomeConnector.validate("light", "on_off", strOn) != null, "type validated");
        Map<String, Object> extra = new HashMap<>(off); extra.put("hack", 1);
        ok(SmartHomeConnector.validate("light", "on_off", extra) != null, "unknown arg rejected");
        ok(SmartHomeConnector.validate("camera", "unlock", null) != null, "unknown command rejected");
        int before = executed[0];
        ok(sh.run("Front door", "unlock", null, false).startsWith("CONFIRM:") && executed[0] == before, "unlock gated, not executed");
        ok(SmartHomeConnector.needsConfirmation("alarm", "disarm") && SmartHomeConnector.needsConfirmation("garage", "open"), "disarm/garage gated");
        ok(sh.run("Front door", "unlock", null, true).startsWith("Google Home refused: vendor PIN required"), "vendor rejection surfaced honestly");
        ok(sh.run("Garage", "open", null, true).contains("can't find"), "missing device honest");
        ok(!sh.run("Kitchen lights", "on_off", off, false).contains("{"), "never raw JSON");

        // ---- voice
        final List<String> ev = new ArrayList<>();
        final String[] words = {"hey", "hey sevz", "hey sevz turn", "hey sevz turn off the lights"}; final int[] wi = {0};
        final boolean[] model = {false};
        VoiceTurnController.Asr asr = new VoiceTurnController.Asr() {
            public String id() { return "sherpa-onnx-streaming-zipformer-en"; }
            public boolean modelInstalled() { return model[0]; }
            public String partial(short[] pcm) { return VoiceTurnController.rms(pcm) > 0 ? words[Math.min(wi[0]++, words.length - 1)] : null; }
            public String finish() { return words[words.length - 1]; }
            public void reset() { wi[0] = 0; } };
        VoiceTurnController.Sink sink = new VoiceTurnController.Sink() {
            public void livePartial(String t) { ev.add("P:" + t); } public void turnCommitted(String t) { ev.add("C:" + t); }
            public void stopSpeakingNow() { ev.add("STOP"); } public void cancelReplyStream() { ev.add("CANCEL"); } public void status(String s) { ev.add("S:" + s); } };
        VoiceTurnController v = new VoiceTurnController(asr, sink);
        boolean threw = false;
        try { new VoiceTurnController(new VoiceTurnController.Asr() { public String id() { return "google-speech"; } public boolean modelInstalled() { return true; } public String partial(short[] p) { return null; } public String finish() { return null; } public void reset() {} }, sink); } catch (IllegalArgumentException e) { threw = true; }
        ok(threw, "Google speech engine refused");
        ok(v.setupCheck() != null && v.setupCheck().contains("isn't downloaded"), "honest model setup check");
        short[] loud = new short[320]; Arrays.fill(loud, (short) 3000); short[] quiet = new short[320];
        v.onFrame(loud, 20); ok(ev.isEmpty(), "no processing without model");
        model[0] = true;
        for (int i = 0; i < 4; i++) v.onFrame(loud, 20);
        ok(ev.contains("P:hey") && ev.contains("P:hey sevz turn off the lights"), "live partials word by word");
        for (int i = 0; i < 35; i++) v.onFrame(quiet, 20); // 700 ms pause
        ok(v.inTurn() && v.inPause() && !String.join("|", ev).contains("C:"), "700ms mid-sentence pause keeps turn open");
        v.onFrame(loud, 20); ok(!v.inPause(), "speech resumes after pause");
        for (int i = 0; i < 59; i++) v.onFrame(quiet, 20);
        ok(!String.join("|", ev).contains("C:"), "1180ms not yet committed");
        v.onFrame(quiet, 20);
        ok(ev.contains("C:hey sevz turn off the lights") && !v.inTurn(), "1200ms commits turn");
        ev.clear(); v.setBotSpeaking(true);
        for (int i = 0; i < 9; i++) v.onFrame(loud, 20);
        ok(!ev.contains("STOP"), "180ms not a barge-in");
        v.onFrame(loud, 20);
        ok(ev.contains("STOP") && ev.contains("CANCEL") && ev.indexOf("STOP") < ev.indexOf("CANCEL"), "200ms barge-in stops TTS + cancels stream");
        VoiceTurnController.SentenceChunker ch = new VoiceTurnController.SentenceChunker();
        ok(ch.push("Kitchen lights are").isEmpty(), "partial sentence held");
        List<String> s1 = ch.push(" off. Anything else? Sure");
        ok(s1.size() == 2 && s1.get(0).equals("Kitchen lights are off.") && s1.get(1).equals("Anything else?"), "sentence chunks for TTS");
        ok(ch.flush().equals("Sure"), "flush tail");

        // ---- source rules: safety filters intact, no forbidden strings in new code
        String[] newf = {"ProcessSession", "EcosystemAuthBroker", "CommandCenterClient", "SmartHomeConnector", "VoiceTurnController"};
        for (String f : newf) { String s = new String(Files.readAllBytes(Paths.get(root, "app/src/main/java/com/sourceai/sevz/" + f + ".java")), "UTF-8").toLowerCase();
            ok(!s.contains("gr" + "ok") && !s.contains("x" + "ai"), f + " has no forbidden strings");
            ok(!s.contains("android.speech.speechrecognizer"), f + " does not use Google SpeechRecognizer"); }
        String gp = new String(Files.readAllBytes(Paths.get(root, "app/src/main/java/com/sourceai/sevz/GenPolicy.java")), "UTF-8");
        ok(gp.length() > 500, "GenPolicy (minor-safety / explicit filters) still present");
        String man = new String(Files.readAllBytes(Paths.get(root, "app/src/main/AndroidManifest.xml")), "UTF-8");
        ok(man.contains("com.sourceai.permission.ECOSYSTEM_AUTH") && man.contains("android:protectionLevel=\"signature\""), "signature-level permission declared");
        String gr = new String(Files.readAllBytes(Paths.get(root, "app/build.gradle")), "UTF-8");
        ok(gr.contains("versionCode 43") && gr.contains("versionName '0.1.29'"), "version bumped");

        System.out.println("R026: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
