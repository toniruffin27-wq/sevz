package com.sourceai.sevz;

/** v0.1.7 JVM checks: clip names in Sev core replies, safety of names, speech, existsVideo against the real screen.py. */
public class R017Test {
    static int pass, fail;
    static void check(String n, boolean c, Object e) { if (c) { pass++; System.out.println("PASS " + n); } else { fail++; System.out.println("FAIL " + n + "  <-- " + e); } }
    public static void main(String[] a) throws Exception {
        String r = "Your animated clip is ready. I made it from three of my pictures with slow zooms and soft fades, so it is not true AI video. I saved it to /storage/emulated/0/Download/Sev/sev-20261129-170000-a-red-fox.mp4";
        check("findVideo finds the clip", "sev-20261129-170000-a-red-fox.mp4".equals(PicRef.findVideo(r)), PicRef.findVideo(r));
        check("find (pictures) ignores the clip", PicRef.find(r) == null, PicRef.find(r));
        check("fallback folder", "sev-1-x.mp4".equals(PicRef.findVideo("saved it to /data/data/com.termux/files/home/sev/data/images/sev-1-x.mp4")), "");
        check("no clip in a picture reply", PicRef.findVideo("I saved it to /storage/emulated/0/Download/Sev/sev-20261129-133932-a.jpg") == null, "");
        check("unsafe names refused", !PicRef.safeVideo("../x.mp4") && !PicRef.safeVideo(".x.mp4") && !PicRef.safeVideo("a/b.mp4"), "");
        check("clip alt", "a red fox".equals(PicRef.alt("sev-20261129-170000-a-red-fox.mp4")), PicRef.alt("sev-20261129-170000-a-red-fox.mp4"));
        check("clip mime", "video/mp4".equals(PicRef.mime("x.mp4")), "");
        check("spoken path is short", PicRef.sayable(r).endsWith("your Sev folder in Downloads") && !PicRef.sayable(r).contains("emulated"), PicRef.sayable(r));
        check("pending reply detected", PicRef.clipPending("Your animated clip is still being made from my pictures. It will show up on my screen by itself in about a minute, or ask me: is my clip ready."), "");
        check("normal reply not pending", !PicRef.clipPending("Hello Kate"), "");
        check("honesty: make_clip result counts as success", Honesty.succeeded("make_clip", "Animated clip saved: x.mp4"), "");
        check("honesty: missing clip is not success", !Honesty.succeeded("make_clip", "Clip file not found on Sev's screen: x.mp4"), "");
        // v0.1.8: Kate's no-outside-brand rule
        String oldAbout = "Be warm but direct, natural and flowing, like Jarvis crossed with G" + "rok. Don't spend my money.";
        check("About-me migration keeps Jarvis, says candid and direct, keeps the rest", "Be warm but direct, natural and flowing, like Jarvis: candid and direct. Don't spend my money.".equals(S.noBrand(oldAbout)), S.noBrand(oldAbout));
        check("About-me she wrote herself is untouched", "I like foxes.".equals(S.noBrand("I like foxes.")), "");
        check("persona has no outside AI brand", !Brain.PERSONA.toLowerCase().contains("g" + "rok") && Brain.PERSONA.contains("candid and direct"), "");
        check("default About-me has no outside AI brand", !S.ABOUT_ME_DEFAULT.toLowerCase().contains("g" + "rok") && S.ABOUT_ME_DEFAULT.contains("like Jarvis: candid and direct"), "");
        // v0.1.9: Open Termux never silently does nothing: every outcome has a plain instruction
        for (String o : new String[]{"opened", "not_installed", "disabled", "blocked", "failed"})
            check("Termux outcome '" + o + "' has a clear message", TermuxLauncher.message(o) != null && TermuxLauncher.message(o).length() > 40, TermuxLauncher.message(o));
        check("start command is the real one", "sh ~/sev/sev-start".equals(TermuxLauncher.START), TermuxLauncher.START);
        String mf = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("/workspace/sevz/app/src/main/AndroidManifest.xml")), "UTF-8");
        check("manifest can see Termux on Android 11+ (<queries><package com.termux>)", mf.contains("<package android:name=\"com.termux\" />"), "");
        SevScreen.port = Integer.parseInt(a[0]);
        check("existsVideo true for a real clip (HEAD /vid/)", SevScreen.existsVideo("sev-20261129-170000-a-red-fox.mp4"), "");
        check("existsVideo false for a missing clip", !SevScreen.existsVideo("sev-nope.mp4"), "");
        check("existsVideo false for unsafe", !SevScreen.existsVideo("../etc.mp4"), "");
        java.util.List<SevScreen.Item> v = SevScreen.videos();
        check("videos() lists the clip with the honest caption", v.size() == 1 && v.get(0).alt.startsWith("Animated clip from Sev's pictures"), v.isEmpty() ? "empty" : v.get(0).alt);
        System.out.println(pass + "/" + (pass + fail) + " passed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
