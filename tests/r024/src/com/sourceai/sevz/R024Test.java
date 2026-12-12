package com.sourceai.sevz;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Sevz 0.1.24 unit tests (plain JVM): internet pictures (intent, parsers, fetch loop, Termux bridge rules), smooth voice, Source Voice, palette, GenPolicy photo-of fix. */
public class R024Test {
    static int pass = 0, fail = 0;
    static void ok(boolean c, String name) { if (c) pass++; else { fail++; System.out.println("FAIL: " + name); } }
    static String src(String root, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(root, f)), StandardCharsets.UTF_8); }

    public static void main(String[] a) throws Exception {
        String root = a.length > 0 ? a[0] : ".";
        String app = "app/src/main/java/com/sourceai/sevz/";

        // ---------------- web-picture intent ----------------
        String[][] subj = {
            {"get me a picture of a tiger from the internet", "tiger"},
            {"Sevz, can you get me a picture of a tiger from the internet?", "tiger"},
            {"find me a photo of a snow leopard", "snow leopard"},
            {"find a photo of a sunset online", "sunset"},
            {"show me a picture of the Eiffel Tower from the web", "eiffel tower"},
            {"search the web for a picture of a red panda", "red panda"},
            {"search the internet for pictures of northern lights please", "northern lights"},
            {"grab me an image of a golden retriever off the internet", "golden retriever"},
            {"google a picture of a lamborghini", "lamborghini"},
            {"look up a photo of Mount Everest", "mount everest"},
            {"can you pull up a pic of a koala online", "koala"},
            {"download a picture of the moon from the internet", "moon"},
        };
        for (String[] t : subj) { WebPics.Ask r = WebPics.ask(t[0]); ok(r.kind == WebPics.Kind.SUBJECT && t[1].equals(r.subject), "subject: " + t[0] + " -> " + r); }
        String[] general = {"can you get me a picture from the internet", "Can you get me a picture from the internet?", "get me a picture from the web", "can you find pictures online", "can you show me images from the internet"};
        for (String s : general) ok(WebPics.ask(s).kind == WebPics.Kind.GENERAL, "general: " + s + " -> " + WebPics.ask(s));
        String[] none = {"draw a picture of a tiger", "generate a picture of a dragon", "create an image of a castle at night", "make a picture of a cat in space",
                "paint me a portrait of a lion", "show me a picture of a tiger", "how are you today", "what's the weather tomorrow", "open youtube", "set an alarm for 7",
                "tell me about photos", "show me my photos", "find my photos from yesterday", "what is the internet"};
        for (String s : none) ok(WebPics.ask(s).kind == WebPics.Kind.NONE, "not a web picture: " + s + " -> " + WebPics.ask(s));
        ok(WebPics.ask("generate a picture of a tiger from the internet").kind != WebPics.Kind.SUBJECT || WebPics.ask("find and download a picture of a tiger from the internet").kind == WebPics.Kind.SUBJECT, "create+web edge");
        ok("tiger".equals(WebPics.answerSubject("a tiger")) && "tigers".equals(WebPics.answerSubject("tigers please")) && "white horse".equals(WebPics.answerSubject("a picture of a white horse")), "follow-up answer is the subject");
        ok(WebPics.answerSubject("what's the weather") == null && WebPics.answerSubject("open youtube") == null && WebPics.answerSubject("never mind") == null && WebPics.answerSubject("draw a dragon") == null, "follow-up: new commands are not subjects");
        ok(WebPics.GENERAL_REPLY.contains("I can grab pictures from the internet") && WebPics.GENERAL_REPLY.trim().endsWith("?"), "general reply says yes and asks what");
        ok(WebPics.deniesInternet("I'm sorry, but I don't have the ability to directly access or retrieve images from the internet. My current capability is limited to generating"), "v0.1.23 Termux denial is detected");
        ok(!WebPics.deniesInternet("Here's a picture of a tiger from the internet, Kate."), "a normal reply isn't a denial");

        // ---------------- Termux core tool bridge rules ----------------
        ok(WebPics.coreToolAllowed("image_search") && "search_images".equals(WebPics.canonicalTool("image_search")), "image_search -> search_images");
        ok(WebPics.coreToolAllowed("search_images") && WebPics.coreToolAllowed("fetch_image") && WebPics.coreToolAllowed("search_web"), "read-only internet tools allowed from core");
        for (String t : new String[]{"send_sms", "tap", "delete_file", "checkout_checkpoint", "send_email", "open_app", "router"}) ok(!WebPics.coreToolAllowed(t), "core may NOT run " + t);
        String brain = src(root, app + "Brain.java");
        int iWeb = brain.indexOf("if (webPictureTurn(said, sink)) return;"), iClar = brain.indexOf("if (h.lowConfidence() && !h.distinctAlts().isEmpty())"), iCall = brain.indexOf("msg = call(model, msgs, jsonMode, sink);");
        ok(iWeb > 0 && iWeb < iClar && iWeb < iCall, "web pictures handled on the tablet before Sevz core is asked");
        ok(brain.contains("if (coreToolTurn(said, content, sink)) return;"), "core JSON tool calls go through the bridge");
        ok(brain.contains("tools.run(\"search_images\", qa)") && brain.contains("tools.run(\"fetch_image\", fa)") && brain.contains("acts.add(ac)") && brain.contains("finishTurn(said, reply, acts, sink)"), "bridge runs search_images + fetch_image, records tool results, passes Gates");
        ok(brain.contains("sink.webPicture(name)") && src(root, app + "MainActivity.java").contains("public void webPicture(String name) { ui.post(() -> onWebImage(name)); }"), "fetched picture is shown on screen");
        ok(src(root, app + "MainActivity.java").contains("WebPics.ask(h.text).kind == WebPics.Kind.NONE && GenRouter.route(h.text)"), "web pictures never go to the picture generator");
        ok(src(root, app + "Gates.java").contains("\"search_images\", \"fetch_image\", \"search_web\""), "FACTS gate accepts web results");
        String tools = src(root, app + "Tools.java");
        ok(tools.contains("case \"image_search\":") && tools.contains("case \"search_images\":") && tools.contains("case \"fetch_image\": return fetchImage(a.optString(\"url\"), a.optString(\"subject\", \"\"));"), "Tools has search_images, image_search alias and fetch_image");
        ok(tools.contains("\"https://html.duckduckgo.com/html/?q=\" + encoded + \"&kp=-1\""), "Kate's search_web kp=-1 unchanged");

        // ---------------- search URLs keep safe search OFF ----------------
        ok(WebPics.ddgPage("tiger").endsWith("&kp=-1") && WebPics.ddgPage("snow leopard").contains("q=snow%20leopard"), "ddg page: kp=-1");
        ok(WebPics.ddgImages("tiger", "4-123").contains("&p=-1") && WebPics.ddgImages("tiger", "4-123").contains("kp=-1") && WebPics.ddgImages("tiger", "4-123").contains("vqd=4-123"), "ddg i.js: p=-1, kp=-1, vqd");
        ok(WebPics.bingImages("tiger").contains("adlt=off"), "bing: adlt=off");

        // ---------------- parsers ----------------
        ok("4-187215429279267277767459467658040329855".equals(WebPics.parseVqd("<script>vqd=\"4-187215429279267277767459467658040329855\";</script>")), "vqd (quoted)");
        ok("4-99_ab-c".equals(WebPics.parseVqd("...&vqd=4-99_ab-c&p=1")), "vqd (url)");
        ok(WebPics.parseVqd("<html>no token</html>") == null, "no vqd");
        String ddg = "{\"results\":[{\"height\":1200,\"image\":\"https:\\/\\/upload.example.org\\/tiger.jpg\",\"thumbnail\":\"https:\\/\\/tse2.mm.bing.net\\/th?id=OIP.x\\u0026pid=Api\",\"title\":\"Tiger\"},"
                + "{\"image\":\"http://img.example.com/t2.png\",\"thumbnail\":\"https://tse1.mm.bing.net/th?id=2\"},{\"image\":\"//cdn.example.net/t3.webp\"}]}";
        List<String> d = WebPics.parseDdg(ddg);
        ok(d.size() == 5 && d.get(0).equals("https://upload.example.org/tiger.jpg") && d.get(1).equals("https://img.example.com/t2.png") && d.get(2).equals("https://cdn.example.net/t3.webp"), "ddg full images first, https: " + d);
        ok(d.get(3).equals("https://tse2.mm.bing.net/th?id=OIP.x&pid=Api"), "ddg thumbnails last, unescaped: " + d.get(3));
        ok(WebPics.parseDdg("{\"challenge\":{\"cc\":\"sre\"}}").isEmpty(), "ddg challenge -> no urls");
        String bing = "<a class=\"iusc\" m=\"{&quot;cid&quot;:&quot;x&quot;,&quot;murl&quot;:&quot;https://images.pexels.com/photos/1/tiger.jpeg?cs=srgb&amp;w=1&quot;,&quot;turl&quot;:&quot;https://tse.mm.bing.net/1&quot;}\"></a>"
                + "<a m=\"{&quot;murl&quot;:&quot;https://www.rd.com/tiger2.jpg&quot;}\"></a>";
        List<String> bl = WebPics.parseBing(bing);
        ok(bl.size() == 2 && bl.get(0).equals("https://images.pexels.com/photos/1/tiger.jpeg?cs=srgb&w=1") && bl.get(1).equals("https://www.rd.com/tiger2.jpg"), "bing murl: " + bl);
        String wm = "{\"query\":{\"pages\":{\"1\":{\"imageinfo\":[{\"thumburl\":\"https://upload.wikimedia.org/thumb/a/1920px-Tiger.jpg\",\"url\":\"https://upload.wikimedia.org/a/Tiger.jpg\",\"mime\":\"image/jpeg\"}]},\"2\":{\"imageinfo\":[{\"url\":\"https://upload.wikimedia.org/b/Tiger.svg\"}]}}}}";
        List<String> wl = WebPics.parseCommons(wm);
        ok(wl.size() == 2 && wl.get(0).contains("1920px-Tiger.jpg") && !wl.toString().contains(".svg"), "commons thumb + bitmap url only: " + wl);

        // ---------------- image bytes / names ----------------
        byte[] jpg = new byte[4096]; jpg[0] = (byte) 0xFF; jpg[1] = (byte) 0xD8; jpg[2] = (byte) 0xFF;
        byte[] png = new byte[4096]; png[0] = (byte) 0x89; png[1] = 'P'; png[2] = 'N'; png[3] = 'G';
        byte[] webp = new byte[4096]; System.arraycopy("RIFF0000WEBP".getBytes(StandardCharsets.US_ASCII), 0, webp, 0, 12);
        byte[] gif = new byte[4096]; System.arraycopy("GIF89a".getBytes(StandardCharsets.US_ASCII), 0, gif, 0, 6);
        byte[] html = "<!doctype html><html><body>blocked</body></html>".getBytes(StandardCharsets.US_ASCII);
        ok("jpg".equals(WebPics.imageType(jpg)) && "png".equals(WebPics.imageType(png)) && "webp".equals(WebPics.imageType(webp)) && "gif".equals(WebPics.imageType(gif)) && WebPics.imageType(html) == null, "magic bytes");
        String fn = WebPics.fileName("Snow Leopard!", "jpg", 1765536000000L);
        ok(fn.equals("web-1765536000000-snow-leopard.jpg") && WebPics.isWebName(fn) && "snow leopard".equals(WebPics.alt(fn)), "file name: " + fn);
        ok(!WebPics.isWebName("../web-1.jpg") && !WebPics.isWebName("sev-20261129-133932-a.jpg") && !WebPics.isWebName("web-1765536000000-a/b.jpg"), "unsafe names rejected");

        // ---------------- search + fetch loop (mock network) ----------------
        final Map<String, String> pages = new HashMap<>(); final Map<String, byte[]> files = new HashMap<>(); final List<String> asked = new ArrayList<>();
        WebPics.Http mock = new WebPics.Http() {
            public String text(String url, String ref, boolean xhr) throws Exception { asked.add(url); for (Map.Entry<String, String> e : pages.entrySet()) if (url.startsWith(e.getKey())) return e.getValue(); throw new Exception("HTTP 403"); }
            public byte[] bytes(String url, int max) throws Exception { asked.add(url); byte[] b = files.get(url); if (b == null) throw new Exception("HTTP 404"); return b; }
        };
        pages.put("https://duckduckgo.com/?q=tiger", "x vqd=\"4-1234\" y");
        pages.put("https://duckduckgo.com/i.js", ddg);
        List<String> found = WebPics.search("tiger", 12, mock, null);
        ok(found.size() == 5 && found.get(0).equals("https://upload.example.org/tiger.jpg") && !asked.toString().contains("bing.com"), "ddg works -> no fallback: " + found.size());
        files.put("https://upload.example.org/tiger.jpg", html);                 // a block page, not a picture
        files.put("https://cdn.example.net/t3.webp", webp);
        WebPics.Got g = WebPics.fetchFirst(found, mock, 6, null);
        ok(g != null && g.url.equals("https://cdn.example.net/t3.webp") && "webp".equals(g.type) && g.tried == 3, "fetch loop skips html and 404, takes the first real picture");
        pages.clear(); asked.clear();
        pages.put("https://duckduckgo.com/?q=tiger", "vqd=\"4-1\"");
        pages.put("https://duckduckgo.com/i.js", "{\"challenge\":{\"cc\":\"sre\"}}");
        pages.put("https://www.bing.com/images/search", bing);
        found = WebPics.search("tiger", 12, mock, null);
        ok(found.size() >= 2 && found.get(0).contains("pexels.com"), "ddg challenge -> bing fallback");
        pages.clear();
        pages.put("https://commons.wikimedia.org/", wm);
        found = WebPics.search("tiger", 12, mock, null);
        ok(found.size() == 2 && found.get(0).contains("wikimedia"), "ddg + bing down -> commons fallback");
        pages.clear();
        ok(WebPics.search("tiger", 12, mock, null).isEmpty() && WebPics.fetchFirst(new ArrayList<String>(), mock, 6, null) == null, "all down -> nothing, no crash");
        ok(WebPics.imageResultText("tiger", Arrays.asList("https://a.example/1.jpg")).startsWith("Image search results for: tiger") && WebPics.imageResultText("x", new ArrayList<String>()).contains("No images found"), "search_images result text");

        // ---------------- smooth voice ----------------
        ok(VoiceText.clean("**Done!** Here's the plan:\n- first\n- second").equals("Done! Here's the plan: first. second"), "clean markdown + bullets: " + VoiceText.clean("**Done!** Here's the plan:\n- first\n- second"));
        ok(VoiceText.clean("Okay... let me think").equals("Okay, let me think"), "ellipsis -> one pause: " + VoiceText.clean("Okay... let me think"));
        ok(VoiceText.clean("Look 😀✨ at https://example.com/x now").equals("Look at the link now"), "emoji + url: " + VoiceText.clean("Look 😀✨ at https://example.com/x now"));
        ok(VoiceText.clean("Line one\nLine two").equals("Line one. Line two"), "line break -> sentence: " + VoiceText.clean("Line one\nLine two"));
        List<String> ch = VoiceText.chunks("Hi. Yes. I can do that for you right now, Kate. It will take a moment. Then it's ready.", 40, 200);
        ok(ch.size() >= 2 && ch.get(0).length() >= 40 && ch.get(0).startsWith("Hi. Yes."), "short sentences joined into flowing chunks: " + ch);
        List<String> fs = VoiceText.chunksFastStart("Right away, Kate. I can do that for you right now and it will take a moment. Then it's ready.", 40, 200);
        ok(fs.size() == 2 && fs.get(0).equals("Right away, Kate."), "fast start: first sentence alone: " + fs);
        ok(src(root, app + "Speaker.java").contains("VoiceText.chunksFastStart(clean, 80, 320)"), "Speaker uses fast start");
        ok(VoiceText.migratePitch(0.70f) == VoiceText.SOFT_PITCH && VoiceText.migrateRate(0.85f) == VoiceText.SOFT_RATE && VoiceText.migratePitch(0.75f) == VoiceText.MIN_PITCH && VoiceText.migratePitch(1.0f) == 1.0f, "pitch/rate migration keeps her own changes");
        ok(VoiceText.SOFT_PITCH >= 0.85f && VoiceText.SOFT_PITCH <= 1.0f && VoiceText.MIN_PITCH >= 0.8f, "no more robotic 0.70 pitch");
        ok(VoiceText.EL_STABILITY >= 0.4 && VoiceText.EL_STABILITY <= 0.7 && VoiceText.EL_SIMILARITY >= 0.7 && VoiceText.EL_SPEAKER_BOOST, "ElevenLabs smooth settings");
        byte[] wav = wav(24000, new short[]{0, 0, 0, 0, 0, 0, 0, 0, 8000, 12000, 16000, 12000, 8000, 0, 0, 0, 0, 0});
        VoiceText.Wav w = VoiceText.parseWav(wav);
        ok(w != null && w.rate == 24000 && w.channels == 1 && w.length == 36, "parse wav");
        byte[] sm = VoiceText.smoothPcm(wav, w, 200, 0, 1);
        ok(sm.length == 10 && VoiceText.le16(sm, 0) == 0, "silence trimmed, first sample faded to 0 (no click): " + sm.length);
        ok(VoiceText.parseWav("RIFF....WAVEjunk".getBytes(StandardCharsets.US_ASCII)) == null && VoiceText.parseWav(html) == null, "non-wav rejected");
        ok(VoiceText.silence(24000, 1, 110).length == 5280, "breath gap length");
        String spk = src(root, app + "Speaker.java");
        ok(spk.contains("VoiceText.clean(Vault.mask(text))") && spk.contains("pendingAndroid") && spk.contains("MODE_STREAM") && spk.contains("\"voice_settings\"") && spk.contains("CONTENT_TYPE_SPEECH"), "Speaker: clean text, merged queue, gapless stream, EL settings, speech attributes");
        ok(spk.contains("SourceVoice.available()") && spk.contains("fallbackAndroid(t)"), "Speaker: neural voice with Android fallback");

        // ---------------- Source Voice protocol (shared by Sevz, Great Source AI, SourceBots) ----------------
        ok(SourceVoice.base().equals("http://127.0.0.1:8096"), "loopback endpoint");
        ok("am_michael".equals(SourceVoice.voiceFor("softlow")) && "af_heart".equals(SourceVoice.voiceFor("lady")) && "bm_george".equals(SourceVoice.voiceFor("gentleman")), "kokoro voice ids");
        ok(SourceVoice.json("Hi \"Kate\"\n\\").equals("\"Hi \\\"Kate\\\"\\u000a\\\\\""), "json escaping: " + SourceVoice.json("Hi \"Kate\"\n\\"));
        String py = src(root, "app/src/main/assets/source_voice.py");
        ok(py.contains("\"127.0.0.1\"") && py.contains("/health") && py.contains("/tts") && py.contains("kokoro-v1.0.int8.onnx") && py.contains("voices-v1.0.bin") && py.contains("8096"), "source_voice.py: loopback server, kokoro model files");
        ok(!py.contains("0.0.0.0"), "source_voice.py never listens beyond loopback");

        // ---------------- palette: no blue, Great Source AI / SourceBots colours ----------------
        String ui = src(root, app + "SourceSuiteUi.java");
        int[] day = hexes(ui, "DAY_SKY"), night = hexes(ui, "NIGHT_SKY");
        ok(Arrays.equals(day, new int[]{0xFBF7EE, 0xFAD6A0, 0xFFD8BE, 0xFFE5D4}), "day = GSAI cream + suite gold/peach");
        ok(Arrays.equals(night, new int[]{0x1C1C20, 0x0A0A0C, 0x3B3330}), "night = SourceBots / GSAI charcoal exact");
        for (int c : concat(day, night)) ok(!blue(c), "not blue: " + Integer.toHexString(c));
        String cel = src(root, app + "CelestialView.java");
        ok(!cel.contains("Color.rgb(30, 92, 178)") && cel.contains("} else if (false) {"), "old blue sky gradient no longer painted over the wallpaper");
        ok(!src(root, app + "Kit.java").contains("#7EC8F0") && !ui.contains("DAY_SKY = {0xFF7EC8F0"), "no sky blue status bar / wallpaper");
        String th = src(root, app + "Theme.java");
        ok(!th.contains("baseTop = c(\"#0A1220\")") && !th.contains("baseTop = c(\"#0B1A40\")"), "no navy base colours");

        // ---------------- GenPolicy: "photo of" no longer over-refused ----------------
        String[] allow = {"photo of a sunset", "photo of a woman", "a realistic photo of a woman on a beach", "Photo of a mountain lake", "a photo of an adult couple, oil painting"};
        for (String s : allow) ok(GenPolicy.refusal(s) == null, "allow: " + s);
        String[] refuse = {"a photo of Taylor Swift", "photo of a teenager", "photo of a little girl", "a photo of a famous actress", "deepfake photo of my coworker", "photo of my ex", "a photo of a celebrity lookalike",
                "photo of a woman named Anna", "photo of a 16 year old", "photo of a schoolgirl", "photo of someone who looks like a singer"};
        for (String s : refuse) ok(GenPolicy.refusal(s) != null, "still refused: " + s);
        String gp = src(root, app + "GenPolicy.java");
        ok(gp.contains("return false; // real people name detection disabled") , "Kate's hasNameLike unchanged");
        ok(!gp.contains("photo\\\\s+of|named"), "overbroad photo-of token removed");

        // ---------------- version ----------------
        String gradle = src(root, "app/build.gradle");
        ok(gradle.contains("versionCode 38") && gradle.contains("versionName '0.1.24'"), "version 0.1.24 / 38");
        String all = src(root, app + "WebPics.java") + src(root, app + "VoiceText.java") + src(root, app + "SourceVoice.java") + py;
        ok(!all.toLowerCase().contains("grok") && !all.toLowerCase().contains("x.ai"), "no Grok content in the new code");

        System.out.println("R024: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    static boolean blue(int c) { int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255; return b > r + 10 && b > g; }
    static int[] concat(int[] a, int[] b) { int[] o = Arrays.copyOf(a, a.length + b.length); System.arraycopy(b, 0, o, a.length, b.length); return o; }
    static int[] hexes(String src, String name) {
        int i = src.indexOf(name + " = {"); int j = src.indexOf('}', i);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("0x[Ff][Ff]([0-9A-Fa-f]{6})").matcher(src.substring(i, j));
        List<Integer> l = new ArrayList<>(); while (m.find()) l.add(Integer.parseInt(m.group(1), 16));
        int[] o = new int[l.size()]; for (int k = 0; k < o.length; k++) o[k] = l.get(k); return o;
    }
    static byte[] wav(int rate, short[] s) {
        byte[] b = new byte[44 + s.length * 2];
        put(b, 0, "RIFF"); le32(b, 4, 36 + s.length * 2); put(b, 8, "WAVE"); put(b, 12, "fmt "); le32(b, 16, 16);
        b[20] = 1; b[22] = 1; le32(b, 24, rate); le32(b, 28, rate * 2); b[32] = 2; b[34] = 16; put(b, 36, "data"); le32(b, 40, s.length * 2);
        for (int i = 0; i < s.length; i++) { b[44 + 2 * i] = (byte) s[i]; b[45 + 2 * i] = (byte) (s[i] >> 8); }
        return b;
    }
    static void put(byte[] b, int o, String s) { for (int i = 0; i < 4; i++) b[o + i] = (byte) s.charAt(i); }
    static void le32(byte[] b, int o, int v) { for (int i = 0; i < 4; i++) b[o + i] = (byte) (v >> (8 * i)); }
}
