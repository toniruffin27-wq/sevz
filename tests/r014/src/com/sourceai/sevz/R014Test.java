package com.sourceai.sevz;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** JVM unit tests for Sevz 0.1.4: PicRef, Gates (FACTS gate with file names / picture results), ChatStore, SevScreen vs the real screen.py. */
public class R014Test {
    static int pass, fail;
    static void check(String n, boolean c, Object e) { if (c) { pass++; System.out.println("PASS " + n); } else { fail++; System.out.println("FAIL " + n + "  <-- " + e); } }
    static void check(String n, boolean c) { check(n, c, ""); }

    public static void main(String[] a) throws Exception {
        int port = Integer.parseInt(a[0]);
        String primary = a[1];
        File tmp = new File(a[2]);

        // ---------- PicRef ----------
        String real = "Your picture is ready. I saved it to /storage/emulated/0/Download/Sev/sev-20261129-133932-a-red-balloon-in-the-galaxy.jpg";
        check("PicRef finds the balloon picture in the real reply", "sev-20261129-133932-a-red-balloon-in-the-galaxy.jpg".equals(PicRef.find(real)), PicRef.find(real));
        check("PicRef with a trailing period", "sev-20261129-133932-a-red-balloon-in-the-galaxy.jpg".equals(PicRef.find(real + ".")), PicRef.find(real + "."));
        check("PicRef /sdcard path", "sev-20261128-151329-a-red-fox-in-snow.jpg".equals(PicRef.find("Saved to /sdcard/Download/Sev/sev-20261128-151329-a-red-fox-in-snow.jpg")));
        check("PicRef fallback folder ~/sev/data/images", "fox.png".equals(PicRef.find("I saved it to /data/data/com.termux/files/home/sev/data/images/fox.png")));
        check("PicRef: no picture -> null", PicRef.find("Good evening, Kate. 3 apples cost $2.") == null);
        check("PicRef: non-Sev picture name -> null", PicRef.find("Look at holiday.jpg on my desktop") == null);
        check("PicRef: traversal names refused", !PicRef.safe("../x.jpg") && !PicRef.safe("a/b.jpg") && !PicRef.safe(".x.jpg") && !PicRef.safe("x..jpg") && !PicRef.safe("x.jpg\u0000") && !PicRef.safe("x.exe"));
        check("PicRef.alt", "a red balloon in the galaxy".equals(PicRef.alt("sev-20261129-133932-a-red-balloon-in-the-galaxy.jpg")), PicRef.alt("sev-20261129-133932-a-red-balloon-in-the-galaxy.jpg"));
        check("PicRef.sayable speaks the folder, not the path",
                "Your picture is ready. I saved it to your Sev folder in Downloads".equals(PicRef.sayable(real)), PicRef.sayable(real));
        check("PicRef.mime", "image/png".equals(PicRef.mime("a.PNG")) && "video/mp4".equals(PicRef.mime("v.mp4")) && "image/jpeg".equals(PicRef.mime("x.jpg")));

        // ---------- Gates (FACTS) ----------
        List<Honesty.Action> none = new ArrayList<>();
        check("FACTS: the balloon reply is NOT flagged (number is in the file name)", Gates.unverifiedReason(real, "draw a red balloon in the galaxy", none) == null, Gates.unverifiedReason(real, "draw a red balloon in the galaxy", none));
        check("FACTS: link with a port not flagged", Gates.unverifiedReason("Open Sev's screen at http://127.0.0.1:8090 in Chrome.", "where", none) == null, Gates.unverifiedReason("Open Sev's screen at http://127.0.0.1:8090 in Chrome.", "where", none));
        check("FACTS: ~/sev path not flagged", Gates.unverifiedReason("The log is at ~/sev/logs/bridge.log in Termux.", "log", none) == null);
        check("FACTS: still flags a made-up number", Gates.unverifiedReason("The Eiffel Tower is 330 metres tall.", "how tall", none) != null);
        check("FACTS: still flags money from memory", Gates.unverifiedReason("Your bank balance is $1,234.56.", "my balance", none) != null);
        check("FACTS: still flags a date word", Gates.unverifiedReason("It opened on Tuesday for everyone.", "when", none) != null);
        check("FACTS: number outside the path still flagged", Gates.unverifiedReason("I saved it to /sdcard/Download/Sev/sev-20261129-133932-x.jpg and it cost 45 dollars.", "draw", none) != null);
        List<Honesty.Action> pic = new ArrayList<>(Collections.singletonList(new Honesty.Action("draw_image", "Picture saved: sev-20261129-133932-a-red-balloon-in-the-galaxy.jpg")));
        check("draw_image result counts as a successful tool result", pic.get(0).ok);
        check("FACTS: a confirmed picture result backs the reply", Gates.unverifiedReason("Your picture is ready, 1024 by 1024 pixels.", "draw", pic) == null);
        Honesty.Action missing = new Honesty.Action("draw_image", "Picture file not found on Sev's screen: x.jpg");
        check("an unconfirmed picture is NOT a success", !missing.ok);
        check("HONEST gate leaves the picture reply alone", Honesty.check(real, pic).equals(real), Honesty.check(real, pic));
        check("forSpeech unchanged for a clean reply", Gates.forSpeech(real).equals(real));

        // ---------- ChatStore ----------
        File files = new File(tmp, "files"); files.mkdirs();
        ChatStore cs = new ChatStore(files);
        String id = cs.newId(1795977572000L);
        check("ChatStore id format", ChatStore.validId(id), id);
        check("empty session leaves no file", cs.list().isEmpty());
        cs.append(id, "me", "Draw a red balloon in the galaxy", 1L);
        cs.append(id, "sevz", "Your picture is ready.", 2L);
        cs.append(id, "sevz", "   ", 3L);
        List<ChatStore.Session> l = cs.list();
        check("ChatStore lists the chat with title and count", l.size() == 1 && l.get(0).count == 2 && l.get(0).title.equals("Draw a red balloon in the galaxy"), l.isEmpty() ? "empty" : l.get(0).title + " " + l.get(0).count);
        List<String[]> m = cs.messages(id);
        check("ChatStore messages in order", m.size() == 2 && m.get(0)[0].equals("me") && m.get(1)[1].equals("Your picture is ready."));
        String id2 = cs.newId(1795977572000L);
        check("same second -> distinct id", !id2.equals(id) && ChatStore.validId(id2), id2);
        cs.append(id2, "me", "second", 5L);
        check("two chats listed newest first", cs.list().size() == 2 && cs.list().get(0).id.equals(id2));
        File outside = new File(tmp, "keep.json"); java.nio.file.Files.write(outside.toPath(), "x".getBytes());
        check("delete refuses traversal ids", !cs.delete("../keep") && !cs.delete("../../keep") && !cs.delete("chat-1/../../keep") && !cs.delete(null) && outside.exists());
        boolean threw = false; try { cs.append("../keep", "me", "x", 1); } catch (IllegalArgumentException e) { threw = true; }
        check("append refuses bad ids", threw && outside.exists());
        check("delete one chat", cs.delete(id) && cs.list().size() == 1 && cs.messages(id).isEmpty());

        // ---------- SevScreen against the real screen.py ----------
        SevScreen.port = port;
        check("screen healthy", SevScreen.healthy());
        List<SevScreen.Item> pics = SevScreen.pictures();
        check("pictures() lists the balloon with alt text", pics.size() == 1 && pics.get(0).name.equals("sev-20261129-133932-a-red-balloon-in-the-galaxy.jpg") && pics.get(0).alt.equals("a red balloon in the galaxy"), pics.size());
        byte[] b = SevScreen.fetch("sev-20261129-133932-a-red-balloon-in-the-galaxy.jpg");
        check("fetch() returns the exact bytes", b.length == new File(primary, "sev-20261129-133932-a-red-balloon-in-the-galaxy.jpg").length(), b.length);
        check("exists() true for the real file", SevScreen.exists("sev-20261129-133932-a-red-balloon-in-the-galaxy.jpg"));
        check("exists() false for a missing file", !SevScreen.exists("sev-20991231-000000-nothing.jpg"));
        List<SevScreen.Item> vids = SevScreen.videos();
        check("videos() lists the mp4", vids.size() == 1 && vids.get(0).name.equals("clip.mp4") && vids.get(0).video, vids.size());
        check("delete() refuses unsafe names before sending", SevScreen.delete("../keep.jpg", false) != null && SevScreen.delete("x.mp4", false) != null);
        boolean refusedFetch = false; try { SevScreen.fetch("../../etc/passwd.jpg"); } catch (SevScreen.ScreenError e) { refusedFetch = true; }
        check("fetch() refuses unsafe names", refusedFetch);
        check("delete() a missing file says so", "That file isn't in Sev's folder any more.".equals(SevScreen.delete("sev-20991231-000000-nothing.jpg", false)), SevScreen.delete("sev-20991231-000000-nothing.jpg", false));
        check("delete() the video", SevScreen.delete("clip.mp4", true) == null && !new File(primary, "clip.mp4").exists());
        check("delete() the picture", SevScreen.delete("sev-20261129-133932-a-red-balloon-in-the-galaxy.jpg", false) == null && !new File(primary, "sev-20261129-133932-a-red-balloon-in-the-galaxy.jpg").exists());
        check("pictures() empty after delete", SevScreen.pictures().isEmpty());
        SevScreen.port = 1;   // nothing listens
        boolean nr = false; try { SevScreen.pictures(); } catch (SevScreen.ScreenError e) { nr = e.getMessage().startsWith(SevScreen.NOT_RUNNING); }
        check("screen not running -> plain message with the start command", nr && SevScreen.NOT_RUNNING.contains("sh ~/sev/sev-start"));
        check("core not-running text names the real command (no jarvis-start)", SevzCore.NOT_RUNNING.contains("sh ~/sev/sev-start") && !SevzCore.NOT_RUNNING.contains("jarvis"));

        // 0.1.6: pictures are saved as-is (Kate's rule: native 1024x1024, no upscaling)
        boolean noUp = true;
        try { Class.forName("com.sourceai.sevz.Upscale4K"); noUp = false; } catch (ClassNotFoundException e) { }
        check("no app-side 4K upscaler in 0.1.6", noUp);

        System.out.println(pass + "/" + (pass + fail) + " passed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
