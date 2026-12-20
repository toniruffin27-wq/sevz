package com.sourceai.sevz;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** 0.1.33 (vc47): frontier Grok-family cloud option via zero-paste bridge, natural flow + Think Mode, interactive settings sub-pages, gold rim. */
public final class R033Test {
    private static int pass = 0, fail = 0;
    private static void ok(boolean c, String m) { if (c) pass++; else { fail++; System.out.println("FAIL: " + m); } }
    private static String read(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    public static void main(String[] a) throws Exception {
        File root = new File(a[0]);
        File J = new File(root, "app/src/main/java/com/sourceai/sevz");
        String bridge = read(new File(J, "SourceCloudBridge.java")), brain = read(new File(J, "Brain.java"));
        String set = read(new File(J, "SettingsActivity.java")), nav = read(new File(J, "SettingsNavigator.java"));
        String net = read(new File(J, "Net.java")), fig = read(new File(J, "SiriYundaFigure.java")), gradle = read(new File(root, "app/build.gradle"));

        ok(gradle.contains("versionCode 47") && gradle.contains("versionName '0.1.33'"), "v0.1.33 / vc47");

        // 1. frontier cloud option, zero setup
        ok(bridge.contains("https://sourcehub-bridge.sourcehub-kate.workers.dev") && bridge.contains("/ai/chat"), "bridge URL /ai/chat");
        ok(bridge.contains("X-SourceHub-Client"), "bridge client header");
        ok(bridge.contains("\"x-ai/grok-4.7\"") && bridge.contains("DEFAULT = \"x-ai/grok-4.7\""), "Grok-family option, default frontier");
        for (String m : new String[]{"openai/gpt-4o-mini", "anthropic/claude-haiku-4.5", "google/gemini-2.5-flash-lite", "deepseek/deepseek-chat", "meta-llama/llama-3.3-70b-instruct"})
            ok(bridge.contains("\"" + m + "\""), "existing OpenRouter model kept: " + m);
        ok(bridge.contains("CORE = \"termux/sevz-core\""), "Sevz core kept as on-tablet option");
        ok(net.contains("SourceCloudBridge.CLIENT_HEADER, SourceCloudBridge.CLIENT_VALUE"), "Net sends bridge header (no key pasting)");
        ok(!bridge.matches("(?s).*sk-or-[A-Za-z0-9].*"), "no raw OpenRouter API key committed");
        ok(brain.contains("SourceCloudBridge.selected()") && brain.contains("callCloud("), "Brain routes to the selected brain / cloud");
        ok(brain.contains("falling back to Sevz core on this tablet"), "cloud failure falls back to Sevz core");
        ok(brain.contains("Private mode is on: answering with Sevz core"), "Private mode stays on-tablet");
        ok(brain.contains("return callCore(sink);"), "Sevz core path intact");
        ok(set.contains("kit.section(\"Brain\""), "Settings > Brain section");

        // 2. natural flow, memory, Think Mode
        ok(ConversationStyle.FLOW.contains("natural contractions") && ConversationStyle.FLOW.contains("Certainly!") && ConversationStyle.FLOW.contains("Match Kate's length"), "flow prompt content");
        ok(ConversationStyle.THINK.contains("step by step"), "Think Mode prompt");
        ok(brain.contains("ConversationStyle.block()"), "prompt includes flow + Think Mode");
        ok(brain.split("ConversationStyle.block\\(\\)", -1).length >= 3, "flow added to both full and local prompts");
        ok("Hi Kate.".equals(ConversationStyle.naturalize("Certainly! Hi Kate.")), "strips Certainly!");
        ok("Done.".equals(ConversationStyle.naturalize("Sure! Done.")), "strips Sure!");
        ok(!ConversationStyle.naturalize("How can I assist you today? Your files are ready.").toLowerCase().contains("assist you"), "strips help-desk opener");
        ok(!ConversationStyle.naturalize("As an AI language model, I can help.").toLowerCase().startsWith("as an ai"), "strips As an AI");
        ok(!ConversationStyle.naturalize("Of course! Here it is.").toLowerCase().startsWith("of course"), "strips Of course!");
        ok("Certainly".equals(ConversationStyle.naturalize("Certainly")), "never empties a reply");
        ok("Plain answer.".equals(ConversationStyle.naturalize("Plain answer.")), "plain reply unchanged");
        ok(ConversationStyle.needsDeepThought("Should I compare the two plans and decide which is better?"), "deep thought on decisions");
        ok(ConversationStyle.needsDeepThought("why does the sky look orange at sunset"), "deep thought on why");
        ok(!ConversationStyle.needsDeepThought("hey what's up"), "light chat stays light");
        ok(!ConversationStyle.needsDeepThought(null), "null safe");
        ok(brain.contains("ConversationStyle.needsDeepThought(said)"), "Think Mode applied automatically per turn");
        ok(brain.contains("ConversationStyle.naturalize(checked)"), "reply handling naturalizes");
        ok(brain.contains("historyBlock()") && brain.contains("[Recent conversation, oldest first:]"), "multi-turn history injected for Sevz core");
        ok(brain.contains("MemoryStore.blockFor(said)") && brain.contains("long-term memory facts go into every cloud turn"), "long-term memory injected into cloud turns");
        String vt = read(new File(J, "VoiceText.java"));
        ok(vt.contains("https?://") && vt.contains("code blocks are not read aloud"), "spoken output cleaned of markdown/URLs");

        // 3. interactive settings sub-pages with Back
        ok(set.contains("applyPages()"), "settings directory/sub-pages applied");
        ok(set.contains("Back to Settings") && set.contains("settingsPage = it.key"), "each item opens its own page; Back returns");
        ok(set.contains("public void onBackPressed()") && set.contains("if (settingsPage != null) { settingsPage = null; build(); return; }"), "system Back returns to the list");
        ok(nav.contains("static List<Item> collect"), "every settings row collected");
        for (String s : new String[]{"Voice", "Microphone", "Appearance", "Library and pictures", "Core connection", "Suite & device", "Permissions", "Advanced", "About"})
            ok(set.contains("kit.section(\"" + s + "\""), "section kept: " + s);

        // 4. gold rim + standing rules
        ok(fig.contains("drawGoldRim(") && fig.contains("0xFF7D5512") && fig.contains("0xFFA47620") && fig.contains("0xFFE2BE62") && fig.contains("0xFFD6B874"), "gold rim circle in engraved gold");
        String manifest = read(new File(root, "app/src/main/AndroidManifest.xml"));
        ok(!manifest.contains("FLAG_SECURE"), "manifest ok");
        try (java.util.stream.Stream<java.nio.file.Path> w = Files.walk(root.toPath().resolve("app/src/main"))) {
            int fs = 0, un = 0;
            for (java.nio.file.Path p : (Iterable<java.nio.file.Path>) w.filter(Files::isRegularFile)::iterator) {
                String n = p.toString(); if (n.contains("/cpp/") || !(n.endsWith(".java") || n.endsWith(".xml"))) continue;
                String s = read(p.toFile());
                if (s.contains("FLAG_SECURE")) fs++;
                if (s.toUpperCase().contains("UNTESTED")) un++;
            }
            ok(fs == 0, "zero FLAG_SECURE"); ok(un == 0, "zero UNTESTED");
        }
        ok(read(new File(J, "LuxuryTokens.java")).contains("0xFFD6B874") , "v7 palette intact");

        System.out.println("R033: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
