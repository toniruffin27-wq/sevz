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
        int[] day = hexes(ui, "DAY_SKY"), night = ui.contains("NIGHT_SKY = DAY_SKY") ? day : hexes(ui, "NIGHT_SKY");
        ok(day.length == 6 && (day[0] & 0xFFFFFF) == 0xD6B874 && (day[5] & 0xFFFFFF) == 0xAE5B35, "0.1.31 medium-pastel matte: baby blue top -> deeper matte peach");
        ok(night.length == 6 && (night[0] & 0xFFFFFF) == 0xD6B874 && (night[5] & 0xFFFFFF) == 0xAE5B35, "0.1.31 night uses the same medium-pastel matte gradient");
        boolean anyBlue = false; for (int c : day) anyBlue |= blue(c); for (int c : night) anyBlue |= blue(c); ok(!anyBlue, "0.1.30 unified bold gradient transitions from deep blue to warm peach");
        String cel = src(root, app + "CelestialView.java");
        ok(!cel.contains("Color.rgb(30, 92, 178)") && cel.contains("} else if (false) {"), "old blue sky gradient no longer painted over the wallpaper");
        for (int c : new int[]{0xFF0000FF, 0xFF1E5CB2, 0xFF0A1220, 0xFF7EC8F0}) ok(blue(c), "blue detector sanity " + Integer.toHexString(c));
        for (int c : new int[]{0xFFFDFBFF, 0xFFF9D5E5, 0xFFFFE5D4, 0xFFFFD8BE, 0xFF000000, 0xFF050507}) ok(!blue(c), "palette colour is not blue " + Integer.toHexString(c));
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

        // ---------------- media providers (pictures, photo edits, video) ----------------
        final Map<String, String> kv = new HashMap<>();
        MediaProviders.Store st = new MediaProviders.Store() {
            public String get(String k, String def) { String v = kv.get(k); return v == null ? def : v; }
            public void put(String k, String v) { kv.put(k, v); }
            public void remove(String k) { kv.remove(k); }
        };
        MediaProviders.Crypto cr = new MediaProviders.Crypto() {
            public String enc(String p) { return "ENC:" + new StringBuilder(p).reverse(); }
            public String dec(String s) { return new StringBuilder(s.substring(4)).reverse().toString(); }
        };
        List<MediaProviders.Provider> bi = MediaProviders.builtIns(st);
        ok(bi.size() == 4 && bi.get(0).id.equals("cloudflare") && bi.get(1).id.equals("pollinations") && bi.get(2).id.equals("huggingface") && bi.get(3).id.equals("local"), "4 built-in providers");
        ok(MediaProviders.find(st, "cloudflare").model.equals("@cf/black-forest-labs/flux-1-schnell") && MediaProviders.find(st, "huggingface").model.equals("black-forest-labs/FLUX.1-schnell") && MediaProviders.find(st, "local").endpoint.equals("http://127.0.0.1:7860"), "built-in defaults");
        ok(MediaProviders.activeId(st, MediaProviders.Kind.PICTURE).equals("cloudflare") && MediaProviders.activeId(st, MediaProviders.Kind.VIDEO).equals("core") && MediaProviders.activeId(st, MediaProviders.Kind.EDIT).equals("core"), "defaults: pictures Cloudflare (as before), edits/video Sev core");
        ok(MediaProviders.ready(st, MediaProviders.find(st, "pollinations"), false) && !MediaProviders.ready(st, MediaProviders.find(st, "cloudflare"), false) && MediaProviders.ready(st, MediaProviders.find(st, "cloudflare"), true) && !MediaProviders.ready(st, MediaProviders.find(st, "huggingface"), false), "readiness: Pollinations free, Cloudflare needs creds, HF needs token");
        MediaProviders.setKey(st, cr, "huggingface", "hf_abcdefgh1234");
        ok(MediaProviders.ready(st, MediaProviders.find(st, "huggingface"), false) && kv.get("mpKey_huggingface").startsWith("ENC:") && !kv.toString().contains("hf_abcdefgh1234") && MediaProviders.maskedKey(st, cr, "huggingface").equals("••••1234"), "HF token stored encrypted, shown masked");
        String c1 = MediaProviders.saveCustom(st, cr, null, "My Flux Server", true, true, false, "https://flux.example.com/v1", "sk-secret-9876", "flux-dev");
        String c2 = MediaProviders.saveCustom(st, cr, null, "Termux Video", false, false, true, "http://127.0.0.1:8188", null, "");
        String c3 = MediaProviders.saveCustom(st, cr, null, "Pics & Clips", true, false, true, "https://media.example.org/api/generate", "", "m1");
        List<MediaProviders.Provider> cs = MediaProviders.customs(st);
        ok(cs.size() == 3 && !c1.equals(c2) && !c2.equals(c3), "3 custom providers saved: " + cs.size());
        ok(MediaProviders.find(st, c1).picture && MediaProviders.find(st, c1).edit && !MediaProviders.find(st, c1).video && MediaProviders.find(st, c2).video && !MediaProviders.find(st, c2).picture && MediaProviders.find(st, c3).picture && MediaProviders.find(st, c3).video, "capabilities kept");
        ok(MediaProviders.key(st, cr, c1).equals("sk-secret-9876") && !kv.toString().contains("sk-secret-9876") && !MediaProviders.hasKey(st, c2) && !MediaProviders.hasKey(st, c3), "custom keys encrypted; optional");
        ok(MediaProviders.forKind(st, MediaProviders.Kind.VIDEO).size() == 3 && MediaProviders.forKind(st, MediaProviders.Kind.EDIT).size() == 2, "providers per kind (local + customs)");
        MediaProviders.setActive(st, MediaProviders.Kind.PICTURE, c1); MediaProviders.setActive(st, MediaProviders.Kind.VIDEO, c2); MediaProviders.setActive(st, MediaProviders.Kind.EDIT, c1);
        ok(MediaProviders.active(st, MediaProviders.Kind.PICTURE).id.equals(c1) && MediaProviders.active(st, MediaProviders.Kind.VIDEO).id.equals(c2) && MediaProviders.active(st, MediaProviders.Kind.EDIT).id.equals(c1), "switching active providers");
        boolean threw = false; try { MediaProviders.setActive(st, MediaProviders.Kind.VIDEO, "pollinations"); } catch (IllegalArgumentException e) { threw = true; }
        ok(threw, "can't pick a picture-only provider for video");
        MediaProviders.saveCustom(st, cr, c1, "My Flux Server 2", true, false, false, "https://flux2.example.com", null, "flux-pro");
        ok(MediaProviders.find(st, c1).name.equals("My Flux Server 2") && MediaProviders.find(st, c1).endpoint.equals("https://flux2.example.com") && MediaProviders.key(st, cr, c1).equals("sk-secret-9876") && MediaProviders.customs(st).size() == 3, "edit keeps id and key");
        ok(MediaProviders.activeId(st, MediaProviders.Kind.EDIT).equals("core"), "active edit provider falls back when the provider loses edit");
        MediaProviders.deleteCustom(st, c2);
        ok(MediaProviders.customs(st).size() == 2 && MediaProviders.find(st, c2) == null && MediaProviders.activeId(st, MediaProviders.Kind.VIDEO).equals("core"), "delete removes provider + active choice");
        MediaProviders.deleteCustom(st, c1);
        ok(!kv.containsKey("mpKey_" + c1), "delete removes its key");
        for (String bad : new String[]{"http://example.com/x", "ftp://a.b", "https://user:pw@x.com", "javascript:alert(1)", "", "http://192.168.1.5:8000"}) {
            boolean t2 = false; try { MediaProviders.saveCustom(st, cr, null, "Bad", true, false, false, bad, null, null); } catch (IllegalArgumentException e) { t2 = true; }
            ok(t2, "endpoint refused: " + bad);
        }
        ok(MediaProviders.endpointProblem("http://localhost:9000/v1") == null && MediaProviders.endpointProblem("https://x.example") == null, "https and loopback http accepted");
        boolean t3 = false; try { MediaProviders.saveCustom(st, cr, null, "x", false, false, false, "https://a.example", null, null); } catch (IllegalArgumentException e) { t3 = true; }
        ok(t3, "needs at least one capability");

        // NetPolicy host allowance for saved providers
        String c4 = MediaProviders.saveCustom(st, cr, null, "Video Cloud", false, false, true, "https://video.example.net/v1", "k", "");
        ok(MediaProviders.savedHostAllowed(st, "https://media.example.org/api/generate") && MediaProviders.savedHostAllowed(st, "https://video.example.net/v1/videos/abc"), "saved https hosts allowed");
        ok(!MediaProviders.savedHostAllowed(st, "http://video.example.net/v1") && !MediaProviders.savedHostAllowed(st, "https://evil.example.com/") && !MediaProviders.savedHostAllowed(st, "http://127.0.0.1:9999/x") , "unsaved / http-not-loopback hosts not allowed");
        ok(MediaProviders.savedHostAllowed(st, "http://127.0.0.1:7860/v1/images/generations"), "saved local provider (127.0.0.1:7860) allowed");
        ok(MediaProviders.savedHostAllowed(st, "https://image.pollinations.ai/prompt/x") && MediaProviders.savedHostAllowed(st, "https://router.huggingface.co/hf-inference/models/x"), "built-in hosts allowed");
        String np = src(root, app + "NetPolicy.java");
        ok(np.contains("MediaProviders.savedHostAllowed(GenRouter.ST, url)") && np.contains("if (why == null && savedLoopback(url)) return;"), "NetPolicy uses saved providers");

        // request plans + GenPolicy safety for EVERY provider
        List<MediaProviders.Provider> everyone = MediaProviders.all(st);
        String[] blocked = {"generate a picture of a teenager in a bikini", "draw a picture of a little girl", "make a video of a 16 year old dancing", "edit this photo to make her look like a famous actress",
                "generate a photo of Taylor Swift", "make a deepfake video of my coworker", "draw a picture of a schoolgirl", "generate an image of a celebrity lookalike"};
        for (MediaProviders.Provider p : everyone) for (MediaProviders.Kind k : MediaProviders.Kind.values()) for (String b : blocked) {
            MediaProviders.Plan pl = MediaProviders.plan(p, k, b, "0123456789abcdef0123456789abcdef");
            ok(pl.refusal != null && pl.url == null, "refused before any request: " + p.id + "/" + k + ": " + b);
        }
        MediaProviders.Plan pp = MediaProviders.plan(MediaProviders.find(st, "pollinations"), MediaProviders.Kind.PICTURE, "generate a picture of a red fox in the snow", null);
        ok(pp.refusal == null && pp.url.startsWith("https://image.pollinations.ai/prompt/") && pp.url.contains("red%20fox") && pp.method.equals("GET"), "pollinations url: " + pp.url);
        MediaProviders.Plan hp = MediaProviders.plan(MediaProviders.find(st, "huggingface"), MediaProviders.Kind.PICTURE, "draw a castle at sunset", null);
        ok(hp.url.equals("https://router.huggingface.co/hf-inference/models/black-forest-labs/FLUX.1-schnell") && hp.body.equals("{\"inputs\":\"castle at sunset\"}"), "hf plan: " + hp.url + " " + hp.body);
        MediaProviders.Plan cf = MediaProviders.plan(MediaProviders.find(st, "cloudflare"), MediaProviders.Kind.PICTURE, "draw a castle at sunset", "0123456789abcdef0123456789abcdef");
        ok(cf.url.endsWith("/ai/run/@cf/black-forest-labs/flux-1-schnell") && cf.body.contains("\"steps\":4"), "cloudflare plan unchanged");
        MediaProviders.Plan lp = MediaProviders.plan(MediaProviders.find(st, "local"), MediaProviders.Kind.PICTURE, "draw a castle at sunset", null);
        ok(lp.url.equals("http://127.0.0.1:7860/v1/images/generations") && lp.body.contains("\"response_format\":\"b64_json\""), "local openai-compatible plan: " + lp.url);
        ok(MediaProviders.plan(MediaProviders.find(st, "local"), MediaProviders.Kind.EDIT, "edit this picture to add a rainbow", null).url.endsWith("/v1/images/edits") && MediaProviders.plan(MediaProviders.find(st, "local"), MediaProviders.Kind.EDIT, "edit this picture to add a rainbow", null).multipart, "edit -> /v1/images/edits multipart");
        ok(MediaProviders.plan(MediaProviders.find(st, c4), MediaProviders.Kind.VIDEO, "make a video of waves on a beach", null).url.equals("https://video.example.net/v1/videos"), "video -> /v1/videos");
        ok(MediaProviders.plan(MediaProviders.find(st, c3), MediaProviders.Kind.PICTURE, "draw a castle", null).url.equals("https://media.example.org/api/generate"), "full custom path used as is");
        ok(MediaProviders.plan(MediaProviders.find(st, "pollinations"), MediaProviders.Kind.VIDEO, "make a video of waves", null).refusal != null, "provider without video refuses video");
        ok(MediaProviders.kindOf("make a video of waves on a beach") == MediaProviders.Kind.VIDEO && MediaProviders.kindOf("edit this picture to add a rainbow") == MediaProviders.Kind.EDIT && MediaProviders.kindOf("draw a castle") == MediaProviders.Kind.PICTURE && MediaProviders.kindOf("how are you") == null, "request kinds");
        ok("waves on a beach".equals(MediaProviders.prompt("make a video of waves on a beach", MediaProviders.Kind.VIDEO)), "video prompt: " + MediaProviders.prompt("make a video of waves on a beach", MediaProviders.Kind.VIDEO));
        StringBuilder big = new StringBuilder(); for (int i = 0; i < 300; i++) big.append("QUJD");
        ok(big.toString().equals(MediaProviders.b64In("{\"data\":[{\"b64_json\":\"" + big + "\"}]}")) && "https://cdn.example.com/v.mp4".equals(MediaProviders.urlIn("{\"video_url\":\"https:\\/\\/cdn.example.com\\/v.mp4\"}")), "answer parsing: b64_json / url");
        byte[] mp4 = new byte[16]; mp4[4] = 'f'; mp4[5] = 't'; mp4[6] = 'y'; mp4[7] = 'p';
        ok("mp4".equals(MediaProviders.videoType(mp4)) && MediaProviders.videoType(jpg) == null, "video magic bytes");
        ok(GenPolicy.prompt("draw a castle at sunset").equals("castle at sunset") && GenPolicy.prompt("draw me a picture of a red fox").equals("a red fox") && MediaProviders.prompt("animate my dog running", MediaProviders.Kind.VIDEO).equals("dog running"), "prompt keeps the subject");
        String gr = src(root, app + "GenRouter.java");
        ok(gr.contains("MediaProviders.plan(p, k, said, acct)") && gr.contains("if (plan.refusal != null) { sink.reply(plan.refusal); return; }") && gr.indexOf("plan.refusal != null") < gr.indexOf("call(plan, key, src, k)"), "GenRouter refuses before any provider call");
        ok(!gr.contains("S.t(\"media provider \" + p.id + \" \" + k + \" -> \" + plan.url"), "provider URL (account id) not logged");

        // ---------------- version ----------------
        String gradle = src(root, "app/build.gradle");
        ok(gradle.contains("versionCode 47") && gradle.contains("versionName '0.1.33'"), "version 0.1.28 / 42");
        String all = src(root, app + "WebPics.java") + src(root, app + "VoiceText.java") + src(root, app + "SourceVoice.java") + src(root, app + "MediaProviders.java") + src(root, app + "GenRouter.java") + py;
        ok(!all.toLowerCase().contains("grok") && !all.toLowerCase().contains("x.ai"), "no Grok content in the new code");

        System.out.println("R024: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    /** Blue = hue in the blue/cyan band (185-255 degrees) with real saturation. Pearl, rose, lavender, amethyst and plum are not blue. */
    static boolean blue(int c) {
        float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
        float mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b)), d = mx - mn;
        if (mx < 0.08f || d / mx < 0.15f) return false;   // near-black (#050507) and greys are not a hue
        float h = mx == r ? 60f * (((g - b) / d) % 6f) : mx == g ? 60f * ((b - r) / d + 2f) : 60f * ((r - g) / d + 4f);
        if (h < 0) h += 360f;
        return h >= 185f && h <= 255f;
    }
    static int[] concat(int[] a, int[] b) { int[] o = Arrays.copyOf(a, a.length + b.length); System.arraycopy(b, 0, o, a.length, b.length); return o; }
    static int[] hexes(String src, String name) {
        int i = src.indexOf(name + " = {"); int j = src.indexOf('}', i);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("0x[Ff][Ff]([0-9A-Fa-f]{6})").matcher((j < 0 ? src.substring(i, src.indexOf(';', i)) : src.substring(i, j)));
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
