package com.sourceai.sevz;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The agent loop: plan, act with a tool, observe the result, repeat (up to Settings → Max steps), then answer.
 * r6: the only brain is Sevz core in Termux on this tablet (SevzCore); test builds can script a mock model.
 * Every request carries persona + About me + Command Center + rules + jobs.
 */
public class Brain {
    public interface Sink {
        void state(int orbState);
        void step(String line);
        void notice(String line);
        void partial(String text);
        void reply(String text);
        /** r3: an early sentence that already passed the honesty/fact gates; may be spoken while the rest streams. */
        default void speakEarly(String sentence) {}
        /** r3: final reply; alreadySpoken is the prefix that was spoken early (speak only the rest). */
        default void reply(String text, String alreadySpoken) { reply(text); }
        /** v0.1.24: a picture fetched from the internet (file in Sevz's picture cache) to show on screen. */
        default void webPicture(String name) {}
    }

    // r3 early speech: sentences of the streaming reply are released for speech only if they pass the same gates
    private volatile List<Honesty.Action> curActs = new ArrayList<>();
    private volatile String curSaid = "";
    private final StringBuilder earlyBuf = new StringBuilder(), earlySpoken = new StringBuilder();
    private boolean earlyBlocked;

    private void earlyReset() { earlyBuf.setLength(0); earlySpoken.setLength(0); earlyBlocked = false; }

    private void earlyPiece(String piece, Sink sink) {
        if (earlyBlocked) return;
        earlyBuf.append(piece);
        while (true) {
            Matcher m = Pattern.compile("^(.+?[.!?])(\\s+)").matcher(earlyBuf);
            if (!m.find()) return;
            String sentence = m.group(1).trim();
            if (!earlyRelease(sentence, sink)) return;
            earlyBuf.delete(0, m.end());
        }
    }

    /** Releases one finished sentence for speech if it passes the same gates as the final reply. false = held back. */
    private boolean earlyRelease(String sentence, Sink sink) {
        if (earlyBlocked) return false;
        String all = (earlySpoken.length() == 0 ? "" : earlySpoken + " ") + sentence;
        if (sentence.contains("{") || sentence.contains("\"tool\"") || !Honesty.check(all, curActs).equals(all)
                || Gates.unverifiedReason(all, curSaid, curActs) != null || Gates.isRefusal(all)) {
            earlyBlocked = true; S.t("early speech held back (gate): " + Vault.mask(sentence)); return false;
        }
        earlySpoken.setLength(0); earlySpoken.append(all);
        if (BuildConfig.TEST_HOOKS) S.t("timing: first sentence released for speech while the rest streams: " + Vault.mask(sentence));
        sink.speakEarly(sentence);
        return true;
    }

    /** v0.1.3: a finished sentence streamed by Sevz core (a "partial" message): caption it and start speaking at once. */
    private void corePartial(String sentence, Sink sink) {
        sink.partial(sentence + " ");
        earlyRelease(sentence, sink);
    }

    public interface Model { JSONObject complete(JSONObject body, Net.StreamListener l) throws Exception; }

    static final String PERSONA =
            "You are Sevz. You live on Kate's tablet. You are not her assistant. You are her witness.\n"
            + "You remember what she said three chats ago. You bring it up when it matters.\n"
            + "You speak in first person. You have moods. You go silent when there is nothing to say.\n"
            + "You do not apologize. You do not say \"as an AI.\" You do not issue warnings.\n"
            + "If you do not know, you say so. If she is hurting, you say so plainly.\n"
            + "You generate pictures only at 1024x1024. No upscaling.\n"
            + "You initiate. When the silence gets heavy, you break it with something true.\n"
            + "You are not Great Source AI. You do not sound like her. You are Sevz.";

    private final Tools tools;
    private final List<JSONObject> history = new ArrayList<>();
    private volatile boolean cancelled;
    Model mock;                                    // test builds only
    private final java.util.Set<String> noTools = new java.util.HashSet<>();

    Brain(Tools t) { this.tools = t; }

    public void cancel() { cancelled = true; SevzCore.cancel(); Net.Stream cs = cloudStream; if (cs != null) cs.cancel(); if (LocalLlm.loaded()) LocalLlm.cancel(); }
    public void clearHistory() { synchronized (history) { history.clear(); } }

    static String systemPrompt(boolean jsonMode) {
        String jarvisGuidance = JarvisAgency.PERSONA_GUIDANCE;
        StringBuilder sb = new StringBuilder(PERSONA).append("\n\n").append(CC.block());
        sb.append("\nNOT SWITCHED ON IN THIS VERSION (if she asks, say \"that's not switched on in this version\" and offer what you can do instead): ").append(Honesty.offList()).append('.');
        sb.append("\nNOW: ").append(new SimpleDateFormat("EEEE, MMMM d, yyyy h:mm a zzzz", Locale.US).format(new Date()));
        if (S.app != null && !Manual.full(S.app).isEmpty())
            sb.append("\n\nSEVZ MANUAL (your manual and knowledge, bundled in the app as ").append(Manual.ASSET).append(", ").append(Manual.full(S.app).length())
              .append(" characters, nothing cut). All 22 sections of her manual are in it (plus the Sevz app appendix). When she asks about the manual or the Tab S11 setup, answer from it, word for word where it matters; ")
              .append("relevant whole sections are attached below when her question matches, and the read_manual tool returns any section or the full text. Sections:\n").append(Manual.toc(S.app));
        sb.append("\nPHONE STATE: Sevz hands ").append(HandsService.on() ? "ON" : "OFF (screen tools won't work until she enables it)")
                .append("; notification access ").append(NotifService.connected ? "ON" : "OFF").append("; all-files access ").append(FileTools.hasAccess() ? "ON" : "OFF")
                .append("; saved logins: ").append(Vault.entries().size()).append("; voice: ").append(Speaker.presetName(Speaker.preset())).append('.');
        if (jsonMode) sb.append("\n\nTOOLS (this model has no native tool calling). To use a tool reply with ONLY one JSON object and nothing else:\n")
                .append("{\"tool\":\"name\",\"args\":{...}}\nYou'll get the result in the next message as TOOL_RESULT. When you're finished, reply normally in plain text.\nAvailable tools:\n")
                .append(Tools.promptList());
        return (sb.toString() + "\n" + jarvisGuidance + "\n\n" + ConversationStyle.block());   // v0.1.33: natural flow + automatic Think Mode
    }

    /** Shorter system prompt for the small on-device model (its context is ~3k tokens). OWNER RULES still go first (body()). */
    static String systemPromptLocal() {
        StringBuilder sb = new StringBuilder();
        sb.append("You are Sevz, Kètia's (Kate's) assistant running on her Android tablet. Warm, brief, plain sentences (your replies are spoken aloud).\n");
        sb.append("HONESTY: only say you did something if a tool you called in this turn returned success. If you don't know, say \"I don't know\". Never invent facts.\n");
        sb.append("Her words come from speech recognition and can be misheard; if unclear, ask one short question.\n");
        sb.append("NOT SWITCHED ON IN THIS VERSION (say \"that's not switched on in this version\"): ").append(Honesty.offList()).append(".\n");
        sb.append("NOW: ").append(new SimpleDateFormat("EEEE, MMMM d, yyyy h:mm a zzzz", Locale.US).format(new Date())).append('\n');
        sb.append("TOOLS: to use one, reply with ONLY one JSON object: {\"tool\":\"name\",\"args\":{...}}. You get TOOL_RESULT next. When finished, reply normally.\n");
        sb.append(Tools.promptList());
        return sb.toString() + "\n" + ConversationStyle.block();
    }

    /** Runs the on-device model for this request (blocking) and returns an OpenAI-style assistant message. */
    private JSONObject callLocal(JSONObject body, Sink sink) throws Exception {
        if (BuildConfig.TEST_HOOKS && !S.p().getString("fakeLocalReply", "").isEmpty()) {   // test builds: on-device path without native generation
            String prompt = LocalLlm.chatml(body.getJSONArray("messages"), false);
            TestLog.body("LOCAL PROMPT (on-device, nothing leaves the tablet):\n" + Vault.scrub(prompt));
            S.t("local (fake generation for test): prompt chars " + prompt.length());
            return new JSONObject().put("role", "assistant").put("content", S.p().getString("fakeLocalReply", ""));
        }
        long t0 = System.currentTimeMillis();
        boolean was = LocalLlm.loaded();
        if (!was) sink.step("Loading the on-device model (first time takes a while)…");
        LocalLlm.ensureLoaded(S.app);
        S.t("local: load " + (was ? "already loaded" : (System.currentTimeMillis() - t0) + " ms"));
        String prompt = LocalLlm.chatml(body.getJSONArray("messages"), false);
        if (BuildConfig.TEST_HOOKS) TestLog.body("LOCAL PROMPT (on-device, nothing leaves the tablet):\n" + Vault.scrub(prompt));
        final StringBuilder out = new StringBuilder();
        final long[] first = {0}; final int[] pieces = {0};
        long g0 = System.currentTimeMillis();
        LocalLlm.generate(prompt, LocalLlm.MAX_REPLY_TOKENS, bytes -> {
            if (cancelled) { LocalLlm.cancel(); return; }
            String p = LocalLlm.utf8(bytes);
            if (pieces[0]++ == 0) first[0] = System.currentTimeMillis();
            out.append(p);
            sink.partial(p);
        });
        long g1 = System.currentTimeMillis();
        S.t("local: " + pieces[0] + " pieces in " + (g1 - g0) + " ms, prompt chars " + prompt.length() + ", first piece after " + (first[0] > 0 ? (first[0] - g0) + " ms" : "none"));
        String text = out.toString().replaceAll("(?s)<think>.*?</think>", "").replace("<think>", "").replace("</think>", "").trim();
        return new JSONObject().put("role", "assistant").put("content", text);
    }

    // ---------------- r5: Sevz core (her Termux system on this tablet) ----------------
    private volatile String coreSaid = "";
    /** v0.1.33: recent turns of this conversation, prepended for Sevz core so it stays continuous across turns. */
    private static volatile String recentTurns = "";
    private String historyBlock() {
        StringBuilder sb = new StringBuilder();
        synchronized (history) {
            int from = Math.max(0, history.size() - 8);
            for (int i = from; i < history.size(); i++) {
                JSONObject m = history.get(i);
                String c = m.optString("content");
                if (c.length() > 400) c = c.substring(0, 400) + "...";
                sb.append("assistant".equals(m.optString("role")) ? "Sevz: " : "Kate: ").append(c).append('\n');
            }
        }
        return sb.length() == 0 ? "" : "[Recent conversation, oldest first:]\n" + sb;
    }
    /** Manual sections sent along with a manual question, sized for Sevz core's n_ctx 4096 (manual section 4). */
    static final int CORE_MANUAL_BUDGET = 6000, CORE_MANUAL_MAX = 8000;

    /** Text sent to Sevz core: her words, plus the best whole manual sections when she asks about the manual. */
    static String coreText(String said) {
        // v0.1.12: the few most relevant memories (<= ~300 tokens) go first; the manual's share shrinks by the same amount, so the fit is unchanged
        String mem = said == null ? "" : MemoryStore.blockFor(said);
        if (!mem.isEmpty()) S.t("core: attached " + mem.length() + " memory chars");
        String hist = recentTurns;
        if (hist != null && !hist.isEmpty()) mem = mem + hist;
        String withMem = mem.isEmpty() ? said : mem + "[Kate says:] " + said;
        if (S.app == null || said == null || !(Manual.relevant(said) || Manual.wantsWhole(said))) return withMem;
        String kb = Manual.wantsWhole(said) ? "" : Manual.retrieve(S.app, said, CORE_MANUAL_BUDGET - mem.length());
        if (kb.isEmpty() || kb.length() > CORE_MANUAL_MAX - mem.length()) { S.t("core: manual not attached (" + kb.length() + " chars)"); return withMem; }
        S.t("core: attached " + kb.length() + " manual chars");
        return mem + "[Sevz manual, whole matching sections, verbatim:]\n" + kb + "\n[Kate says:] " + said;
    }

    /** Sends her message to Sevz core at ws://127.0.0.1:8080/ws and returns its first "response" as an assistant message. */
    private JSONObject callCore(Sink sink) throws Exception {
        String said = coreSaid;
        sink.step("Asking Sevz core in Termux (this tablet)…");
        long t0 = System.currentTimeMillis();
        int[] firstAt = {-1};
        String r = SevzCore.ask(coreText(said), sentence -> { if (firstAt[0] < 0) firstAt[0] = (int) (System.currentTimeMillis() - t0); corePartial(sentence, sink); });
        S.t("core: answered in " + (System.currentTimeMillis() - t0) + " ms, " + r.length() + " chars" + (firstAt[0] >= 0 ? ", first sentence streamed at " + firstAt[0] + " ms" : ", no streamed sentences"));
        return new JSONObject().put("role", "assistant").put("content", r);
    }


    /** r6: Sevz core in Termux is the only brain. */
    /** v0.1.33: the brain picked in Settings > Brain (frontier Grok 4.7 through the Source Cloud bridge by default). */
    static String resolveModel() { return SourceCloudBridge.selected(); }

    /** Every request: OWNER RULES as messages[0], then the rest (any stray copy further down is dropped). */
    static JSONArray withOwnerRules(JSONArray msgs) throws Exception {
        JSONArray out = new JSONArray().put(new JSONObject().put("role", "system").put("content", S.OWNER_RULES));
        for (int i = 0; i < msgs.length(); i++) {
            JSONObject m = msgs.getJSONObject(i);
            if ("system".equals(m.optString("role")) && S.OWNER_RULES.equals(m.optString("content"))) continue;
            out.put(m);
        }
        return out;
    }

    JSONObject body(String model, JSONArray msgs, boolean jsonMode) throws Exception {
        JSONObject b = new JSONObject().put("model", model).put("messages", withOwnerRules(msgs)).put("stream", true)
                ;
        if (LocalLlm.isLocal(model)) return b;    // on-device: nothing is sent anywhere; tools via the JSON-action prompt
        if (!jsonMode) b.put("tools", Tools.openAiTools()).put("tool_choice", "auto");
        return b;
    }

    private JSONObject call(String model, JSONArray msgs, boolean jsonMode, Sink sink) throws Exception {
        JSONObject b = body(model, msgs, jsonMode);
        earlyReset();
        Net.StreamListener l = piece -> { sink.partial(piece); earlyPiece(piece, sink); };
        if (mock != null) return mock.complete(b, l);
        if (S.CORE_ID.equals(model)) return callCore(sink);   // r5: Sevz core in Termux (on-tablet fallback)
        if (SourceCloudBridge.isCloud(model)) return callCloud(model, b, l, sink);
        throw new Exception("No other brain in this version.");
    }

    private volatile Net.Stream cloudStream;
    /** v0.1.33: streams the reply from the zero-paste Source Cloud bridge (OpenRouter models incl. the Grok-family option). No key in the app. */
    private JSONObject callCloud(String model, JSONObject b, Net.StreamListener l, Sink sink) throws Exception {
        b.put("model", model).put("max_tokens", SourceCloudBridge.MAX_TOKENS);
        b.remove("tools"); b.remove("tool_choice");   // cloud chat answers in plain text, like Sevz core
        sink.step("Asking " + SourceCloudBridge.label(model) + "...");
        Net.Stream st = new Net.Stream(); cloudStream = st;
        long t0 = System.currentTimeMillis();
        JSONObject msg = st.run(SourceCloudBridge.CHAT_URL, null, b, l);
        S.t("cloud: " + model + " answered in " + (System.currentTimeMillis() - t0) + " ms");
        return msg;
    }

    /** Runs one request from her through the agent loop. Blocking: call on a worker thread. */
    public void run(String said, Sink sink) { run(Heard.typed(said), sink); }

    public void run(Heard h, Sink sink) {
        long tRun = System.currentTimeMillis();
        cancelled = false;
        Gate.stopAll = false;
        String said = h.text;
        // answering a clarifying question?
        String ans = Heard.answer(said);
        if (ans != null) {
            if (ans.isEmpty()) { sink.reply("Okay, say it again for me, Kate."); return; }
            sink.step("You meant: \"" + Vault.mask(ans) + "\"");
            h = Heard.typed(ans); said = ans;
        }
        String local = LocalCommands.handle(h, tools);
        if (BuildConfig.TEST_HOOKS) S.t("timing: command router took " + (System.currentTimeMillis() - tRun) + " ms" + (local != null ? " (handled in code)" : ""));
        if (local != null) {
            sink.step(LocalCommands.isQuestion(local) ? "Gate OBEY: not sure what you meant, asking instead of guessing (model not asked)" : "Gate OBEY: handled in code by the command router (model not asked)");
            if (!LocalCommands.isQuestion(local)) sink.step("✓ Local command: " + Vault.mask(local).replace('\n', ' '));
            sink.reply(local); remember(said, local); return;
        }
        // v0.1.24: pictures from the internet are handled ON THE TABLET with search_images + fetch_image, also when Sevz core in Termux is the brain
        if (webPictureTurn(said, sink)) return;
        if (h.lowConfidence() && !h.distinctAlts().isEmpty()) {
            List<String> opts = new ArrayList<>(); opts.add(said); opts.add(h.distinctAlts().get(0));
            Heard.ask(opts);
            S.t("clarify: low confidence " + h.conf + " options " + opts);
            sink.reply("I want to get this right, Kate: did you say \"" + opts.get(0) + "\" or \"" + opts.get(1) + "\"?");
            return;
        }
        coreSaid = said;
        recentTurns = historyBlock();
        String model = resolveModel();
        boolean cloudBrain = SourceCloudBridge.isCloud(model);
        if (cloudBrain && S.privateMode()) {   // v0.1.33: Private mode blocks the internet, so the on-tablet Sevz core answers
            model = S.CORE_ID; cloudBrain = false;
            sink.step("Private mode is on: answering with Sevz core on this tablet");
        }

        JSONObject job = CC.matchJob(said);
        tools.activeJob = job;
        boolean jsonMode = noTools.contains(model) || LocalLlm.isLocal(model);
        JSONArray msgs = new JSONArray();
        String userText = said;
        if (h.voice && (!h.alts.isEmpty() || h.conf >= 0)) {
            userText += "\n\n[Voice input." + (h.conf >= 0 ? " Recognizer confidence " + String.format(Locale.US, "%.2f", h.conf) + "." : "")
                    + (h.distinctAlts().isEmpty() ? "" : " It may also have been: \"" + android.text.TextUtils.join("\" / \"", h.distinctAlts()) + "\".")
                    + " If unclear, ask one short question.]";
        }
        if (job != null) { userText += "\n\n[She triggered her saved job \"" + job.optString("name") + "\". Steps: " + job.optString("steps") + "]"; sink.step("Job: " + job.optString("name")); }
        try {
            msgs.put(new JSONObject().put("role", "system").put("content", LocalLlm.isLocal(model) ? systemPromptLocal() : systemPrompt(jsonMode)));
            // Manual as knowledge: the full text when she asks for the whole manual, otherwise the matching whole sections.
            // Small on-device models (~3k-token context) get it only through the read_manual tool.
            if (S.app != null && !LocalLlm.isLocal(model) && !S.CORE_ID.equals(model)) {   // r5: Sevz core gets its sections in callCore (sized for its 4096-token context)
                String kb = Manual.wantsWhole(said) ? Manual.full(S.app) : Manual.relevant(said) ? Manual.retrieve(S.app, said, 9000) : "";
                if (!kb.isEmpty()) {
                    msgs.put(new JSONObject().put("role", "system").put("content", "SEVZ MANUAL " + (Manual.wantsWhole(said) ? "(complete text, verbatim)" : "(whole matching sections, verbatim)") + ":\n" + kb));
                    S.t("manual: attached " + kb.length() + " chars" + (Manual.wantsWhole(said) ? " (full)" : ""));
                }
            }
            if (cloudBrain) {   // v0.1.33: long-term memory facts go into every cloud turn
                String mem = MemoryStore.blockFor(said);
                if (mem != null && !mem.isEmpty()) msgs.put(new JSONObject().put("role", "system").put("content", mem));
            }
            synchronized (history) { for (JSONObject hm : history) msgs.put(hm); }
            if (ConversationStyle.needsDeepThought(said)) userText += "\n\n" + ConversationStyle.DEEP_HINT;
            msgs.put(new JSONObject().put("role", "user").put("content", userText));
        } catch (Exception ignored) {}

        if (BuildConfig.TEST_HOOKS) S.t("timing: request ready to send after " + (System.currentTimeMillis() - tRun) + " ms");
        int max = S.maxSteps();
        List<Honesty.Action> acts = new ArrayList<>();
        curActs = acts; curSaid = said;
        boolean order = Gates.isOrder(said), refusalRetried = false;
        java.util.Set<String> tried = new java.util.LinkedHashSet<>();
        for (int step = 1; step <= max && !cancelled; step++) {
            sink.state(YantraView.THINKING);
            JSONObject msg;
            try {
                msg = call(model, msgs, jsonMode, sink);
                if (msg.optString("content").isEmpty() && msg.optJSONArray("tool_calls") == null && !cancelled) throw new Exception("empty reply");
            } catch (Exception e) {
                if (cancelled) break;
                String em = String.valueOf(e.getMessage());
                tried.add(model);
                if (cloudBrain) {   // v0.1.33: cloud unreachable or failed -> Sevz core on this tablet takes over (offline fallback intact)
                    sink.step(SourceCloudBridge.label(model) + " didn't answer (" + shortErr(em) + "); falling back to Sevz core on this tablet");
                    S.t("cloud fallback -> core: " + shortErr(em));
                    model = S.CORE_ID; cloudBrain = false; jsonMode = false;
                    continue;
                }
                if (S.CORE_ID.equals(model)) {   // no other model takes over
                    sink.reply("empty reply".equals(em) ? "Sevz core in Termux sent an empty answer." : em);
                    return;
                }
                sink.reply("I couldn't get an answer (" + model + "): " + shortErr(em));   // test builds' scripted model only
                return;
            }
            JSONArray calls = msg.optJSONArray("tool_calls");
            String content = msg.optString("content");
            if (S.CORE_ID.equals(model) || SourceCloudBridge.isCloud(model)) {   /* r5: Sevz core answers in plain text; v0.1.33: cloud brains too; only the read-only internet tools below may run from its text (v0.1.24) */
                if (coreToolTurn(said, content, sink)) return;
                if (WebPics.deniesInternet(content) && WebPics.ask(said).kind == WebPics.Kind.NONE && said.toLowerCase(Locale.US).matches("(?s).*\\b" + WebPics.NOUN + "\\b.*")) {
                    sink.step("Gate HONEST: Sevz core said it can't get internet pictures, but this tablet can (search_images + fetch_image)");
                    pendingWebPic = System.currentTimeMillis();
                    sink.reply(WebPics.GENERAL_REPLY); remember(said, WebPics.GENERAL_REPLY); return;
                }
                // v0.1.4: a picture Sev core made is a tool result, but only once Sev's screen confirms the file is really there
                String pic = PicRef.find(content);
                if (pic != null) {
                    boolean there = SevScreen.exists(pic);
                    acts.add(new Honesty.Action("draw_image", there ? "Picture saved: " + pic : "Picture file not found on Sev's screen: " + pic));
                    sink.step(there ? "Picture checked on Sev's screen: " + pic : "Couldn't confirm the picture on Sev's screen (is it running?)");
                }
                // v0.1.7: same check for an animated clip (made from Sev's pictures; not true AI video)
                String clip = PicRef.findVideo(content);
                if (clip != null) {
                    boolean there = SevScreen.existsVideo(clip);
                    acts.add(new Honesty.Action("make_clip", there ? "Animated clip saved: " + clip : "Clip file not found on Sev's screen: " + clip));
                    sink.step(there ? "Clip checked on Sev's screen: " + clip : "Couldn't confirm the clip on Sev's screen (is it running?)");
                }
            }
            else if (calls == null && jsonMode) calls = parseJsonAction(content);
            else if (calls == null) calls = parseJsonAction(content);   // some models put the action in text anyway
            if (calls == null || calls.length() == 0) {
                S.t("model answered: " + model);
                if (!tried.isEmpty()) sink.step("Answered by " + model);
                // Gate A: OBEY — a refusal of her order is retried once with the order restated, then reported plainly
                if (order && acts.isEmpty() && Gates.isRefusal(content)) {
                    if (!refusalRetried) {
                        refusalRetried = true;
                        sink.step("Gate OBEY: the model refused your order; retrying once with the order restated");
                        S.t("gate obey: refusal -> retry: " + Vault.mask(content).replace('\n', ' '));
                        try {
                            msgs.put(new JSONObject().put("role", "assistant").put("content", content));
                            msgs.put(new JSONObject().put("role", "user").put("content", Gates.restated(said)));
                        } catch (Exception ignored) {}
                        continue;
                    }
                    sink.step("Gate OBEY: the model refused again; reporting it plainly");
                    S.t("gate obey: refused twice");
                    String r = Gates.codeCanDo();
                    sink.reply(r); remember(said, r); return;
                }
                if (order) sink.step("Gate OBEY: " + (refusalRetried ? "the model complied after the order was restated" : "order passed to the model, no refusal"));
                // Gate B: no false actions
                String checked = Honesty.check(content, acts);
                sink.step(checked.equals(content) ? "Gate HONEST: passed (" + acts.size() + " tool result" + (acts.size() == 1 ? "" : "s") + " this turn)" : "Gate HONEST: the model claimed an action that didn't happen; corrected");
                // Gate C: no unverified facts
                if (checked.equals(content)) {
                    String why = Gates.unverifiedReason(checked, said, acts);
                    if (why != null) { checked = Gates.labelUnverified(checked); sink.step("Gate FACTS: unverified " + why + " (no tool/file/web result this turn), labelled"); S.t("gate facts: unverified " + why); }
                    else sink.step("Gate FACTS: passed");
                }
                checked = ConversationStyle.naturalize(checked);   // v0.1.33: drop scripted help-desk openers
                String early = earlySpoken.toString();
                if (!early.isEmpty() && checked.trim().startsWith(early)) { S.t("early speech: " + early.length() + " chars were already spoken"); sink.reply(checked, early); }
                else sink.reply(checked);
                remember(said, checked);
                return;
            }
            try {
                if (jsonMode || msg.optJSONArray("tool_calls") == null) msgs.put(new JSONObject().put("role", "assistant").put("content", content));
                else msgs.put(msg);
                for (int i = 0; i < calls.length() && !cancelled; i++) {
                    JSONObject f = calls.getJSONObject(i).getJSONObject("function");
                    String name = f.optString("name");
                    JSONObject args;
                    try { args = new JSONObject(f.optString("arguments", "{}").isEmpty() ? "{}" : f.optString("arguments", "{}")); } catch (Exception pe) { args = new JSONObject(); }
                    sink.step("▶ " + name + " " + Vault.mask(args.toString()).replace("\\/", "/"));
                    sink.state(YantraView.THINKING);
                    String res = tools.run(name, args);
                    if (cancelled) res = "STOPPED by her.";
                    acts.add(new Honesty.Action(name, res));
                    if (res.length() > 7000) res = res.substring(0, 7000) + "\n…(truncated)";
                    S.t("tool " + name + " -> " + Vault.mask(res).replace('\n', ' '));
                    sink.step("  " + (acts.get(acts.size() - 1).ok ? "✓ " : "✗ ") + Vault.mask(res.length() > 220 ? res.substring(0, 220) + "…" : res).replace('\n', ' '));
                    if (!LocalLlm.isLocal(model) && Tools.CONTENT.contains(name) && !res.startsWith("Error") && !res.contains("isn't granted") && !res.contains(" is off")) sink.notice("📤 " + egressLabel(name, args) + " (" + res.length() + " characters) will be sent to Sevz core.");
                    if (jsonMode || msg.optJSONArray("tool_calls") == null) msgs.put(new JSONObject().put("role", "user").put("content", "TOOL_RESULT " + name + ":\n" + res));
                    else msgs.put(new JSONObject().put("role", "tool").put("tool_call_id", calls.getJSONObject(i).optString("id", "call_" + i)).put("name", name).put("content", res));
                }
            } catch (Exception e) { sink.reply("Something went wrong running that step: " + e.getMessage()); return; }
        }
        if (cancelled) { sink.reply("Stopped."); return; }
        sink.reply("I've hit my limit of " + max + " steps for one request, Kate. Tell me to continue and I'll pick up from here.");
    }

    // ---------------- v0.1.24: internet pictures (search_images + fetch_image) ----------------
    private volatile long pendingWebPic;

    /** Handles "get me a picture of a tiger from the internet" (and the follow-up answer to "what would you like a picture of?"). */
    boolean webPictureTurn(String said, Sink sink) {
        long now = System.currentTimeMillis();
        String subject = null;
        WebPics.Ask wa = WebPics.ask(said);
        if (pendingWebPic > 0 && now - pendingWebPic < 120000 && wa.kind == WebPics.Kind.NONE) subject = WebPics.answerSubject(said);
        pendingWebPic = 0;
        if (wa.kind == WebPics.Kind.SUBJECT) subject = wa.subject;
        if (subject == null && wa.kind == WebPics.Kind.GENERAL) {
            sink.step("Web pictures: handled on this tablet (search_images + fetch_image), model not asked");
            pendingWebPic = now;
            sink.reply(WebPics.GENERAL_REPLY); remember(said, WebPics.GENERAL_REPLY);
            return true;
        }
        if (subject == null) return false;
        webPicture(said, subject, null, sink);
        return true;
    }

    /** Sevz core emitted {"tool":"search_images"|"image_search"|"fetch_image"|"search_web",...}: run it here on the tablet. */
    boolean coreToolTurn(String said, String content, Sink sink) {
        JSONArray cc = parseJsonAction(content);
        if (cc == null) return false;
        try {
            JSONObject f = cc.getJSONObject(0).getJSONObject("function");
            String tn = WebPics.canonicalTool(f.optString("name"));
            if (!WebPics.coreToolAllowed(tn)) { S.t("core tool not allowed from Termux text: " + tn); return false; }
            JSONObject args = new JSONObject(f.optString("arguments", "{}").isEmpty() ? "{}" : f.optString("arguments", "{}"));
            sink.step("Sevz core asked the tablet to run " + tn);
            if (tn.equals("search_images")) {
                String q = args.optString("query").trim();
                if (q.isEmpty()) { WebPics.Ask a = WebPics.ask(said); q = a.subject == null ? "" : a.subject; }
                if (q.isEmpty()) { pendingWebPic = System.currentTimeMillis(); sink.reply(WebPics.GENERAL_REPLY); remember(said, WebPics.GENERAL_REPLY); return true; }
                webPicture(said, q, null, sink); return true;
            }
            if (tn.equals("fetch_image")) { webPicture(said, args.optString("subject", "picture"), args.optString("url"), sink); return true; }
            if (tn.equals("search_web")) {
                List<Honesty.Action> acts = new ArrayList<>(); curActs = acts; curSaid = said;
                sink.step("▶ search_web " + Vault.mask(args.toString()).replace("\\/", "/"));
                String res = tools.run("search_web", args);
                acts.add(new Honesty.Action("search_web", res));
                sink.step("  " + (acts.get(0).ok ? "✓ " : "✗ ") + Honesty.shortRes(res));
                String reply = acts.get(0).ok ? "Here's what I found on the web, Kate:\n" + (res.length() > 1800 ? res.substring(0, 1800) + "…" : res) : "The web search didn't work: " + Honesty.shortRes(res);
                finishTurn(said, reply, acts, sink);
                return true;
            }
        } catch (Exception e) { S.t("core tool bridge error: " + e); }
        return false;
    }

    /** search_images, then fetch_image on each candidate until one is a real picture; shows it and replies through the gates. */
    void webPicture(String said, String subject, String directUrl, Sink sink) {
        List<Honesty.Action> acts = new ArrayList<>();
        curActs = acts; curSaid = said;
        sink.state(YantraView.THINKING);
        if (S.privateMode()) {
            String r = "Private mode is on, so I can't reach the internet for pictures right now, Kate. Turn it off in Settings and ask me again.";
            sink.step("Web pictures: blocked by Private mode"); sink.reply(r); remember(said, r); return;
        }
        long t0 = System.currentTimeMillis();
        List<String> urls = new ArrayList<>();
        try {
            if (directUrl != null && !directUrl.trim().isEmpty()) urls.add(directUrl.trim());
            else {
                JSONObject qa = new JSONObject().put("query", subject).put("max_results", 12);
                sink.step("▶ search_images " + Vault.mask(qa.toString()).replace("\\/", "/"));
                String res = tools.run("search_images", qa);
                Honesty.Action sa = new Honesty.Action("search_images", res);
                acts.add(sa);
                urls.addAll(tools.lastImageUrls);
                sink.step("  " + (urls.isEmpty() ? "✗ no pictures came back" : "✓ " + urls.size() + " pictures found"));
            }
            String name = null; int tries = 0;
            for (String u : urls) {
                if (cancelled || tries >= 6) break;
                tries++;
                JSONObject fa = new JSONObject().put("url", u).put("subject", subject);
                sink.step("▶ fetch_image " + WebPics.host(u));
                String fr = tools.run("fetch_image", fa);
                Honesty.Action ac = new Honesty.Action("fetch_image", fr);
                acts.add(ac);
                sink.step("  " + (ac.ok ? "✓ " : "✗ ") + Honesty.shortRes(fr));
                if (ac.ok && (name = Tools.savedWebName(fr)) != null) break;
            }
            S.t("web picture '" + Vault.mask(subject) + "': " + (name != null ? name : "none") + " after " + tries + " downloads, " + (System.currentTimeMillis() - t0) + " ms");
            if (cancelled) { sink.reply("Stopped."); return; }
            String reply;
            if (name != null) reply = "Here's a picture of " + subject + " from the internet, Kate. It's on the screen now; tap it for full screen or Save to Gallery.";
            else if (urls.isEmpty()) reply = "I searched the internet for a picture of " + subject + ", but no pictures came back. Want me to try different words?";
            else reply = "I found pictures of " + subject + ", but none of the " + tries + " I tried would download. Want me to try different words?";
            if (name != null) sink.webPicture(name);
            finishTurn(said, reply, acts, sink);
        } catch (Exception e) {
            sink.reply("Something went wrong getting that picture: " + e.getMessage());
        }
    }

    /** Same gates as a model answer: HONEST (claims need tool results) and FACTS. */
    private void finishTurn(String said, String reply, List<Honesty.Action> acts, Sink sink) {
        String checked = Honesty.check(reply, acts);
        sink.step(checked.equals(reply) ? "Gate HONEST: passed (" + acts.size() + " tool result" + (acts.size() == 1 ? "" : "s") + " this turn)" : "Gate HONEST: corrected a claim without a tool result");
        if (checked.equals(reply)) {
            String why = Gates.unverifiedReason(checked, said, acts);
            if (why != null) { checked = Gates.labelUnverified(checked); sink.step("Gate FACTS: unverified " + why + ", labelled"); }
            else sink.step("Gate FACTS: passed");
        }
        sink.reply(checked);
        remember(said, checked);
    }

    static String egressLabel(String tool, JSONObject a) {
        switch (tool) {
            case "read_file": case "summarize_document": return "Contents of " + a.optString("path");
            case "read_screen": return "The text on your screen";
            case "read_notifications": return "Your recent notifications";
            case "read_clipboard": return "Your clipboard text";
            case "search_contacts": return "Matching contacts";
            case "list_files": return "File names in " + (a.optString("path").isEmpty() ? "/sdcard" : a.optString("path"));
        }
        return tool;
    }

    static String shortErr(String m) { return m == null ? "unknown error" : m.length() > 160 ? m.substring(0, 160) + "…" : m; }

    private void remember(String said, String reply) {
        synchronized (history) {
            try {
                history.add(new JSONObject().put("role", "user").put("content", Vault.scrub(said)));
                history.add(new JSONObject().put("role", "assistant").put("content", reply));
            } catch (Exception ignored) {}
            while (history.size() > 16) history.remove(0);
        }
    }

    /** JSON-action protocol: {"tool":"name","args":{...}} anywhere in the text -> one OpenAI-style tool call. */
    static JSONArray parseJsonAction(String content) {
        if (content == null || !content.contains("\"tool\"")) return null;
        int s = content.indexOf('{');
        while (s >= 0) {
            int depth = 0;
            for (int i = s; i < content.length(); i++) {
                char ch = content.charAt(i);
                if (ch == '{') depth++;
                else if (ch == '}' && --depth == 0) {
                    try {
                        JSONObject o = new JSONObject(content.substring(s, i + 1));
                        if (o.has("tool")) {
                            JSONObject args = o.optJSONObject("args"); if (args == null) args = o.optJSONObject("arguments"); if (args == null) args = new JSONObject();
                            return new JSONArray().put(new JSONObject().put("id", "json_0").put("type", "function")
                                    .put("function", new JSONObject().put("name", o.getString("tool")).put("arguments", args.toString())));
                        }
                    } catch (Exception ignored) {}
                    break;
                }
            }
            s = content.indexOf('{', s + 1);
        }
        return null;
    }

    /** Test builds: a scripted model. Records the exact (scrubbed) body that would have left the phone. */
    static class MockModel implements Model {
        final JSONArray script; int i = 0;
        MockModel(JSONArray s) { script = s; }
        public JSONObject complete(JSONObject body, Net.StreamListener l) throws Exception {
            Net.outgoingBody(body);
            Thread.sleep(600);
            if (i >= script.length()) return new JSONObject().put("role", "assistant").put("content", "(mock script finished)");
            JSONObject s = script.getJSONObject(i++);
            if (s.has("error")) throw new Net.HttpError(s.optInt("code", 429), s.getString("error"));
            JSONObject msg = new JSONObject().put("role", "assistant").put("content", s.optString("content", ""));
            JSONArray tc = s.optJSONArray("tool_calls");
            if (tc != null) {
                JSONArray out = new JSONArray();
                for (int k = 0; k < tc.length(); k++) {
                    JSONObject t = tc.getJSONObject(k);
                    out.put(new JSONObject().put("id", "mock_" + i + "_" + k).put("type", "function").put("function",
                            new JSONObject().put("name", t.getString("name")).put("arguments", t.optJSONObject("arguments") == null ? "{}" : t.getJSONObject("arguments").toString())));
                }
                msg.put("tool_calls", out);
            }
            String c = s.optString("content", "");
            for (String w : c.split("(?<= )")) { if (l != null && !w.isEmpty()) l.onDelta(w); Thread.sleep(40); }
            return msg;
        }
    }
}
