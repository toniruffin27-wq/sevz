package com.sourceai.sevz;

import java.util.Locale;

/**
 * v0.1.33: zero-paste Source Cloud AI Bridge. Kate's OpenRouter access lives only as an encrypted Cloudflare Workers
 * secret on the bridge; SEVZ sends the same app-scoped bridge client header Great Source AI v1.0.19+ and SourceHub
 * v2.1.1 use. No personal API key is stored in this app, and nothing has to be pasted or switched on.
 */
final class SourceCloudBridge {
    private SourceCloudBridge() {}

    static final String BRIDGE_URL = "https://sourcehub-bridge.sourcehub-kate.workers.dev";
    static final String BRIDGE_HOST = "sourcehub-bridge.sourcehub-kate.workers.dev";
    static final String CHAT_URL = BRIDGE_URL + "/ai/chat";
    static final String CLIENT_HEADER = "X-SourceHub-Client";
    static final String CLIENT_VALUE = "shb_c54c5d6f17cd78983d25ba82678f6a8256f99bec02e2dd24";

    static final String PREF = "brainModel";
    static final String CORE = "termux/sevz-core";

    /** Frontier default: Grok 4.7 through the bridge (live-verified HTTP 200 streaming on Dec 19, 2026). */
    static final String DEFAULT = "x-ai/grok-4.7";

    /** Cloud choices, all served by the bridge with zero setup, plus the on-tablet fallback. */
    static final String[] IDS = {
            "x-ai/grok-4.7",
            "x-ai/grok-4.6",
            "anthropic/claude-haiku-4.5",
            "openai/gpt-4o-mini",
            "google/gemini-2.5-flash-lite",
            "deepseek/deepseek-chat",
            "meta-llama/llama-3.3-70b-instruct",
            "qwen/qwen-2.5-72b-instruct",
            "cognitivecomputations/dolphin-mistral-24b-venice-edition",
            CORE};
    static final String[] LABELS = {
            "Frontier: Grok 4.7 (Source Cloud, default)",
            "Frontier: Grok 4.6 (Source Cloud)",
            "Source Cloud: Claude Haiku 4.5",
            "Source Cloud: GPT-4o Mini",
            "Source Cloud: Gemini 2.5 Flash Lite",
            "Source Cloud: DeepSeek Chat",
            "Source Cloud: Llama 3.3 70B",
            "Source Cloud: Qwen 2.5 72B",
            "Source Cloud: Dolphin Mistral 24B Venice",
            "Sevz core (Termux, this tablet, works offline)"};

    static boolean isBridgeUrl(String url) {
        return url != null && url.toLowerCase(Locale.US).startsWith("https://" + BRIDGE_HOST);
    }

    static boolean known(String id) {
        if (id == null) return false;
        for (String s : IDS) if (s.equals(id)) return true;
        return false;
    }

    static boolean isCloud(String id) { return known(id) && !CORE.equals(id); }

    static boolean isFrontierModel(String id) { return id != null && id.startsWith("x-ai/grok"); }

    static String label(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return LABELS[i];
        return id == null ? "" : id;
    }

    /** Saved brain; unknown or empty falls back to the frontier default. */
    static String selected() {
        String s = S.p().getString(PREF, DEFAULT);
        return known(s) ? s : DEFAULT;
    }

    static void select(String id) {
        if (known(id)) { S.p().edit().putString(PREF, id).apply(); S.t("brain: set to " + id); }
    }

    /** Output cap: keeps reasoning models from reserving their full output window. */
    static final int MAX_TOKENS = 4000;
}
