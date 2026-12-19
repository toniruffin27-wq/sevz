package com.sourceai.sevz;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;

import java.io.File;
import java.io.FileInputStream;
import java.util.Locale;

/** The Jarvis HUD: Sri Yundura orb, live captions, step log, big STOP, hands-free voice, and the text-chat fallback. */
public class MainActivity extends Activity {
    static volatile MainActivity inst;
    static volatile boolean resumed;
    static volatile String pendingSay;
    private TurnQueue turnQueue;
    private static final Handler ui = new Handler(Looper.getMainLooper());

    static final int GOLD = 0xFFD4AF37, CYAN = 0xFFF5C6AA /* 0.1.29: warm peach (name kept; zero blue) */, PINK = 0xFFFF8AC8, PURPLE = 0xFFA66BFF, CREAM = 0xFFF5EBD0;

    YantraView orb;
    SiriYundaFigure figure;
    private LinearLayout stage;
    Theme th;
    private Typeface logoFace, titleFace;
    private TextView caption, heard, notice, status, steps, setupBanner;
    private ScrollView stepScroll, chatScroll;
    private LinearLayout chat;
    private Button stopBtn, micBtn, modeBtn, rearm, muteBtn, photoBtn;
    private TextView brainPill;
    // v0.1.4
    CelestialView sky;
    private FrameLayout centre;
    private LinearLayout picPanel;
    private ImageView picView;
    private TextView picCaption;
    private String picName;
    private final java.util.Set<String> shownPics = new java.util.HashSet<>();   // v0.1.7b: pictures already shown this session
    private boolean picIsClip;            // v0.1.7: the panel is showing an animated clip, not a picture
    private android.widget.VideoView clipView;
    private volatile boolean micMuted;
    private ChatStore chats;
    private String chatId;
    private EditText input;
    private Brain brain;
    private Tools tools;
    private Speaker speaker;
    private Listener listener;
    private volatile boolean busy;
    private boolean handsFree, chatMode;
    private String spokenNow;
    private final StringBuilder streamBuf = new StringBuilder();

    float dp(float v) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        S.init(this);
        S.defaults();
        inst = this;
        applyWindowTheme();
        loadFonts();
        LocalCommands.warmApps();
        tools = new Tools(this);
        brain = new Brain(tools);
        speaker = new Speaker(this, new Speaker.Events() {
            public void onStart() { setFigureState(YantraView.RESPONDING); }
            public void onRange(float p) { if (figure != null) figure.pulse(); else if (orb != null) orb.pulse(); }
            public void onDone() { spokenNow = null; afterSpeech(); }
        });
        Listener.restoreLeftover(this, S.p());
        listener = new Listener(this, ui, S.p(), listenCb);
        micMuted = S.p().getBoolean("micMuted", false);
        chats = new ChatStore(getFilesDir());
        chatId = chats.newId(System.currentTimeMillis());
        buildUi();
        handleTalk(getIntent());
        handleShare(getIntent());
        handleIntent(getIntent());
        handleJob(getIntent());
        LuxuryUi.enableHighRefresh(this);
        turnQueue = new TurnQueue(new java.io.File(getFilesDir(), "turn_queue.json"));
        EcosystemBus.get(this);
        if (getIntent() != null && EcosystemEvents.ACTION_HANDOFF.equals(getIntent().getAction())) {
            String from = getIntent().getStringExtra(EcosystemEvents.EXTRA_FROM);
            if (EcosystemBus.peerPinned(this, from)) {
                ProcessSession.unlock(true);
                EcosystemEvents.Handoff h = EcosystemEvents.decodeHandoff(getIntent().getStringExtra(EcosystemEvents.EXTRA_HANDOFF), from, System.currentTimeMillis());
                if (h != null && h.summary != null && !h.summary.isEmpty()) pendingSay = h.summary;
            }
        }
        LockOverlay.guard(this, this::afterUnlock);   // v0.1.27: 0110 only on a cold start (process-lifetime session)
    }

    /** v0.1.27 Part 7 startup check: once per process, after unlock, say if the one-time ADB grant is missing. */
    private boolean adbChecked;
    private void afterUnlock() {
        HydrationRunner.start(this, null);   // 0.1.29 Part 8: first-run hydration (broker, control plane, offline speech model check)
        if (adbChecked || notice == null) return;
        adbChecked = true;
        if (!DeviceAccessActivity.granted(this)) notice.setText("Device control needs a one-time ADB grant (WRITE_SECURE_SETTINGS). Settings > Device control shows the exact lines.");
    }

    // ---------------- UI ----------------
    private int dpI(float v) { return (int) (dp(v) + 0.5f); }

    private void loadFonts() {
        // v0.1.25: Apple-style sans everywhere (the script and serif small-caps faces are gone)
        if (logoFace == null) logoFace = AppleStyle.light();
        if (titleFace == null) titleFace = AppleStyle.medium();
    }

    private void applyWindowTheme() {
        th = Theme.get("night".equals(S.p().getString("theme", "light")));
        getWindow().setStatusBarColor(th.statusBar);
        getWindow().setNavigationBarColor(th.night ? Color.BLACK : Color.parseColor("#020305"));
        int flags = 0; // r11b: dark status/nav bars -> light system icons
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    private void toggleTheme() {
        S.p().edit().putString("theme", th.night ? "light" : "night").apply();
        recreate();
    }

    private void setFigureState(int s) {
        if (figure != null) figure.setState(s);
        else if (orb != null) setFigureState(s);
    }

    private TextView goldText(String s, Typeface tf, float sizeSp) {
        final TextView t = new TextView(this);
        t.setText(s);
        t.setTypeface(tf);
        t.setLetterSpacing(AppleTokens.TITLE_SPACING);
        t.setTag(R.id.sevz_apple, Boolean.TRUE);
        t.setTextSize(sizeSp);
        t.setTextColor(GOLD);
        t.setSingleLine(true);
        t.setShadowLayer(th.night ? 12f : 8f, 0f, 0f, th.night ? Color.argb(190, 212, 175, 55) : Color.argb(150, 230, 196, 106));
        t.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            int h = b - tp;
            if (h <= 0) return;
            t.getPaint().setShader(new LinearGradient(0, t.getPaddingTop(), 0, h - t.getPaddingBottom(),
                    th.logo, new float[]{0f, 0.3f, 0.65f, 1f}, Shader.TileMode.CLAMP));
            t.invalidate();
        });
        return t;
    }

    private LinearLayout logoView(float sizeSp) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        TextView a = goldText("Sevz", logoFace, sizeSp);
        a.setPadding(dpI(4), 0, dpI(3), 0);
        a.setContentDescription("Sevz AI");
        TextView b = goldText("AI", titleFace, sizeSp * 0.6f);
        b.setLetterSpacing(0.06f);
        b.setPadding(dpI(1), dpI(3), dpI(4), 0);
        b.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        l.addView(a);
        l.addView(b);
        return l;
    }

    private View hexagramView() {
        View v = new View(this);
        v.setBackground(new Sacred.Art(Sacred.Kind.HEXAGRAM, 0.95f, Sacred.Place.CENTER, 0.9f, getResources().getDisplayMetrics().density, 1.2f, 0xD4AF37));
        v.setLayoutParams(new LinearLayout.LayoutParams(dpI(13), dpI(13)));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    private ImageButton barButton(int icon, String desc, View.OnClickListener l) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(icon);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setColorFilter(th.icon);
        b.setContentDescription(desc);
        b.setOnClickListener(LuxuryUi.tap(l));   // v0.1.27: haptic tick + gold ripple on every header control
        LuxuryUi.touch(b);
        b.setLayoutParams(new LinearLayout.LayoutParams(dpI(44), dpI(48)));
        return b;
    }

    private Button goldButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.BLACK);
        AppleStyle.label(b);
        b.setMinWidth(dpI(64));
        b.setMinimumWidth(dpI(64));
        b.setPadding(dpI(10), 0, dpI(10), 0);
        AppleStyle.bg(b, AppleStyle.Kind.BUTTON_GOLD);
        b.setMinHeight(dpI(48));
        b.setMinimumHeight(dpI(48));
        b.setAllCaps(false);
        return b;
    }

    private Button pill(String text, int color) {
        Button bt = goldButton(text);
        if (color == GOLD) return bt;
        // outlined pill for secondary actions (Talk / Chat) — shared plasma chrome
        AppleStyle.bg(bt, AppleStyle.Kind.BUTTON);
        bt.setTextColor(th.fieldText);
        AppleStyle.label(bt);
        bt.setTextSize(14);
        return bt;
    }

    private void buildUi() {
        if (th == null) applyWindowTheme();
        float dens = getResources().getDisplayMetrics().density;

        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(Color.parseColor("#040608"));
        AppleStyle.bg(screen, AppleStyle.Kind.SCREEN);
        int screenPad = dpI(6);
        screen.setPadding(screenPad, screenPad, screenPad, screenPad);
        screen.setForeground(SourceSuiteUi.appBorder(getResources().getDisplayMetrics().density));   // v0.1.22 detailed suite border

        // v0.1.4: animated sky behind everything (light: pulsing sun; dark: shimmering moon and twinkling stars) + sacred geometry
        sky = new CelestialView(this, th.night, 0.36f, 0.27f);   // sun / moon between Sev's head and the picture panel, below the header
        screen.addView(sky, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // Header — GSA structure
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        AppleStyle.bg(bar, AppleStyle.Kind.HEADER);
        bar.setPadding(dpI(10), dpI(6), dpI(6), dpI(6));
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout logo = new LinearLayout(this);
        logo.setOrientation(LinearLayout.HORIZONTAL);
        logo.setGravity(Gravity.CENTER_VERTICAL);
        logo.addView(hexagramView());
        logo.addView(logoView(28));
        logo.addView(hexagramView());
        left.addView(logo);
        status = new TextView(this);
        status.setTextColor(th.meta);
        status.setTextSize(11);
        status.setPadding(dpI(8), 0, dpI(4), dpI(2));
        left.addView(status);
        bar.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(barButton(th.night ? R.drawable.ic_sun : R.drawable.ic_moon,
                th.night ? "Switch to day mode" : "Switch to night mode", v -> toggleTheme()));
        bar.addView(barButton(R.drawable.ic_gallery, "Library: saved and recent photos, videos and chats", v -> Fx.start(this, new Intent(this, LibraryActivity.class))));
        // v0.1.27: live suite screens + manual Lock (vector icons)
        bar.addView(barButton(R.drawable.ic_bots, "Command Center: SourceBots, Great Source AI and worker bots", v -> Fx.start(this, new Intent(this, BotsHubActivity.class))));
        bar.addView(barButton(R.drawable.ic_wave, "Live voice transcript", v -> Fx.start(this, new Intent(this, LiveVoiceActivity.class))));
        bar.addView(barButton(R.drawable.ic_home, "Smart home and connectors", v -> Fx.start(this, new Intent(this, ConnectorsActivity.class))));
        bar.addView(barButton(R.drawable.ic_gear, "Settings", v -> Fx.start(this, new Intent(this, SettingsActivity.class))));
        bar.addView(barButton(R.drawable.ic_lock, "Lock now", v -> LockOverlay.lockNow(this, this::afterUnlock)));
        col.addView(bar);

        View line = new View(this);
        line.setBackground(new Sacred.Art(Sacred.Kind.DIVIDER, 1f, Sacred.Place.CENTER, 1f, dens, 1f, th.divider));
        line.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        col.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpI(9)));

        // v0.1.11: always-visible Sev brain status; one tap = Open Termux (copies the start command)
        brainPill = new TextView(this);
        brainPill.setTextSize(13); AppleStyle.label(brainPill); brainPill.setGravity(Gravity.CENTER);
        brainPill.setPadding(dpI(14), dpI(6), dpI(14), dpI(6));
        brainPill.setMinHeight(dpI(36));
        brainPill.setClickable(true);
        brainPill.setOnClickListener(v -> { if (brainUp) { brainCheckNow(); Kit.announce(caption, "Sev's brain is connected."); } else { String o = TermuxLauncher.open(this, v); notice.setText(TermuxLauncher.message(o)); } });
        LinearLayout.LayoutParams bplp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bplp.gravity = Gravity.CENTER_HORIZONTAL; bplp.topMargin = dpI(2); bplp.bottomMargin = dpI(2);
        col.addView(brainPill, bplp);
        styleBrainPill(false, false);

        setupBanner = new TextView(this);
        setupBanner.setTextColor(Color.parseColor("#2A1A04"));
        setupBanner.setTextSize(13);
        setupBanner.setPadding(dpI(16), dpI(8), dpI(16), dpI(8));
        setupBanner.setBackgroundColor(GOLD);
        setupBanner.setContentDescription("Setup needed. Opens Settings.");
        setupBanner.setOnClickListener(v -> Fx.start(this, new Intent(this, SettingsActivity.class)));
        col.addView(setupBanner);

        // Chat area: mecha bust is drawn large in the bottom-left of this frame;
        // chat bubbles sit in their own scroll layer so they stay readable.
        centre = new FrameLayout(this);
        AppleStyle.bg(centre, AppleStyle.Kind.AVATAR_FRAME);
        centre.setPadding(dpI(6), dpI(6), dpI(6), dpI(6));
        figure = new SiriYundaFigure(this, titleFace, th.night);
        orb = figure.orb;
        centre.addView(figure, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        chatScroll = new ScrollView(this);
        chat = new LinearLayout(this);
        chat.setOrientation(LinearLayout.VERTICAL);
        chat.setPadding(dpI(10), dpI(8), dpI(10), dpI(16));
        chatScroll.addView(chat);
        chatScroll.setVisibility(View.GONE);
        chatScroll.setFillViewport(true);
        centre.addView(chatScroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        buildPicPanel();
        col.addView(centre, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        heard = new TextView(this);
        heard.setTextColor(th.heardText);
        heard.setShadowLayer(6f, 0, 0, th.captionShadow);
        heard.setTextSize(16);
        heard.setGravity(Gravity.CENTER);
        heard.setPadding(dpI(20), 0, dpI(20), 0);
        col.addView(heard);
        caption = new TextView(this);
        caption.setTextColor(th.captionText);
        caption.setShadowLayer(8f, 0, 0, th.captionShadow);
        caption.setTextSize(18);
        caption.setGravity(Gravity.CENTER);
        caption.setPadding(dpI(20), dpI(4), dpI(20), dpI(4));
        caption.setMaxLines(6);
        caption.setText("Good " + partOfDay() + ", Kate. I'm here.");
        col.addView(caption);
        notice = new TextView(this);
        notice.setTextColor(th.noticeText);
        notice.setTextSize(12);
        notice.setGravity(Gravity.CENTER);
        notice.setPadding(dpI(16), 0, dpI(16), 0);
        col.addView(notice);

        stepScroll = new ScrollView(this);
        steps = new TextView(this);
        steps.setTextColor(th.meta);
        steps.setTextSize(11);
        AppleStyle.body(steps);
        steps.setPadding(dpI(14), dpI(4), dpI(14), dpI(4));
        stepScroll.addView(steps);
        AppleStyle.bg(stepScroll, AppleStyle.Kind.CARD);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpI(92));
        slp.setMargins(dpI(12), dpI(4), dpI(12), dpI(4));
        stepScroll.setVisibility(View.GONE);
        // v0.1.25 (Kate): the thinking / step log box is no longer on the main screen. stepScroll stays detached so the step log keeps
        // collecting silently (sink.step still records lines and S.t logs them); nothing is displayed.

        stopBtn = new Button(this);
        stopBtn.setText("STOP");
        stopBtn.setTextColor(Color.WHITE);
        stopBtn.setTextSize(22);
        AppleStyle.label(stopBtn);
        AppleStyle.bg(stopBtn, AppleStyle.Kind.BUTTON_STOP);
        stopBtn.setContentDescription("Stop everything");
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpI(64));
        stlp.setMargins(dpI(12), dpI(4), dpI(12), dpI(4));
        stopBtn.setOnClickListener(v -> stopEverything());
        stopBtn.setVisibility(View.GONE);
        col.addView(stopBtn, stlp);
        rearm = pill("Hands are stopped. Tap to re-arm Sevz hands", GOLD);
        rearm.setContentDescription("Hands are stopped. Tap to re-arm Sevz hands");
        rearm.setOnClickListener(v -> { HandsService.stopped = false; refreshStatus(); });
        rearm.setVisibility(View.GONE);
        col.addView(rearm);

        // Input bar — GSA structure, Sevz controls only (Talk, Chat, field, SEND)
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        AppleStyle.bg(row, AppleStyle.Kind.INPUT_BAR);
        row.setPadding(dpI(10), dpI(8), dpI(10), dpI(10));
        micBtn = pill("Talk", CYAN);
        micBtn.setContentDescription("Talk");
        micBtn.setOnClickListener(v -> toggleHandsFree());
        row.addView(micBtn);
        muteBtn = pill("Mute", CYAN);
        muteBtn.setOnClickListener(v -> setMicMuted(this, !micMuted));
        LinearLayout.LayoutParams mulp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mulp.leftMargin = dpI(6);
        row.addView(muteBtn, mulp);
        styleMute(false);
        modeBtn = pill("Chat", GOLD);
        modeBtn.setContentDescription("Switch to text chat");
        modeBtn.setOnClickListener(v -> setChatMode(!chatMode));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.setMargins(dpI(6), 0, dpI(6), 0);
        row.addView(modeBtn, mlp);
        photoBtn = pill("Photo", CYAN);
        photoBtn.setContentDescription("Add a screenshot or picture for Sev to read");
        photoBtn.setOnClickListener(v -> showPhotoMenu(v));
        LinearLayout.LayoutParams phlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        phlp.setMargins(0, 0, dpI(6), 0);
        row.addView(photoBtn, phlp);
        input = new EditText(this);
        input.setHint("Ask Sevz…");
        input.setHintTextColor(th.hint);
        input.setTextColor(th.fieldText);
        input.setTextSize(15);
        input.setMaxLines(5);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        AppleStyle.bg(input, AppleStyle.Kind.FIELD);
        input.setPadding(dpI(12), dpI(10), dpI(12), dpI(10));
        input.setMinHeight(dpI(48));
        input.setOnEditorActionListener((v, id, ev) -> { if (id == EditorInfo.IME_ACTION_SEND) { sendTyped(); return true; } return false; });
        input.setContentDescription("Ask Sevz");
        row.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button send = goldButton("SEND");
        send.setContentDescription("Send");
        send.setOnClickListener(v -> sendTyped());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpI(48));
        sp.leftMargin = dpI(6);
        row.addView(send, sp);
        col.addView(row);

        screen.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(screen);
        Fx.attach(getWindow(), th.night);   // v0.1.11
    }

    static String partOfDay() { int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY); return h < 12 ? "morning" : h < 17 ? "afternoon" : "evening"; }

    void refreshStatus() {
        String m = Brain.resolveModel();
        m = S.CORE_ID.equals(m) ? "Sevz core (Termux)" : m.contains("/") ? m.substring(m.indexOf('/') + 1).replace(":free", "") : m;
        status.setText((S.privateMode() ? "🔒 PRIVATE MODE · internet blocked · ● " + m : "● " + m) + " · hands " + (HandsService.on() ? (HandsService.stopped ? "STOPPED" : "on") : "off")
                + " · " + Speaker.presetName(Speaker.preset()) + (micMuted ? " · 🔇 mic muted" : ""));
        int missing = SettingsActivity.missingSetup(this);
        setupBanner.setVisibility(missing > 0 || S.privateMode() ? View.VISIBLE : View.GONE);
        setupBanner.setText(S.privateMode() ? "🔒 Private mode is ON: no internet. Sevz core in Termux (this tablet) still answers (tap to change)"
                : "Finish setup: " + missing + " permission" + (missing == 1 ? "" : "s") + " to grant (tap)");
        stopBtn.setVisibility(busy || (HandsService.on() && !HandsService.stopped && busy) || speaker.isSpeaking() ? View.VISIBLE : View.GONE);
        rearm.setVisibility(HandsService.on() && HandsService.stopped ? View.VISIBLE : View.GONE);
    }

    private void setChatMode(boolean on) {
        chatMode = on;
        chatScroll.setVisibility(on ? View.VISIBLE : View.GONE);
        if (figure != null) {
            // Shrink + fade in the corner; opaque bubbles stay readable on top.
            figure.setChatMode(on);
            figure.setAlpha(1f); // fade is applied inside the figure so the orb stays visible
        }
        modeBtn.setText(on ? "Voice" : "Chat");
        modeBtn.setContentDescription(on ? "Switch to voice" : "Switch to text chat");
        caption.setVisibility(on ? View.GONE : View.VISIBLE);
        heard.setVisibility(on ? View.GONE : View.VISIBLE);
        if (picPanel != null) picPanel.setVisibility(!on && picName != null ? View.VISIBLE : View.GONE);
    }

    private void addChat(String who, String text) {
        TextView t = new TextView(this);
        boolean me = "me".equals(who);
        t.setText(Vault.mask(text)); t.setTextSize(15); t.setTextColor(me ? th.userText : th.asstText);
        t.setPadding(dpI(13), dpI(9), dpI(13), dpI(9));
        t.setBackground(AppleStyle.bubble(getResources().getDisplayMetrics().density, me ? th.userA : th.asstA, me ? th.userB : th.asstB));   // v0.1.25: gold-trimmed bubble
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.gravity = me ? Gravity.END : Gravity.START;
        lp.topMargin = dpI(8);
        lp.leftMargin = me ? dpI(48) : 0;
        lp.rightMargin = me ? 0 : dpI(24);
        chat.addView(t, lp);
        final String said0 = text;
        t.setOnLongClickListener(v -> { rememberMenu(said0); return true; });   // v0.1.12: Remember this
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
        saveChat(who, text);
    }

    // ---------------- v0.1.4: pictures on Sev's screen ----------------
    private void buildPicPanel() {
        picPanel = new LinearLayout(this);
        picPanel.setOrientation(LinearLayout.VERTICAL);
        AppleStyle.bg(picPanel, AppleStyle.Kind.CARD);
        picPanel.setPadding(dpI(12), dpI(12), dpI(12), dpI(10));
        picPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        picView = new ImageView(this);
        picView.setAdjustViewBounds(true);
        picView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        picView.setOnClickListener(v -> openFull());
        // v0.1.7: the same glowing box plays Sev's animated clips inline (looping, silent: the clips have no sound)
        FrameLayout picFrame = new FrameLayout(this);
        picFrame.addView(picView, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        clipView = new android.widget.VideoView(this);
        clipView.setVisibility(View.GONE);
        clipView.setOnClickListener(v -> openFull());
        clipView.setOnTouchListener((v, e) -> { if (e.getAction() == android.view.MotionEvent.ACTION_UP) v.performClick(); return true; });
        clipView.setOnPreparedListener(mp -> { mp.setLooping(true); mp.setVolume(0f, 0f); clipView.start(); });
        clipView.setOnErrorListener((mp, w, x) -> { picCaption.setText("This clip can't play here. Tap Full screen or open it in the Library."); return true; });
        picFrame.addView(clipView, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        picPanel.addView(picFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        picCaption = new TextView(this);
        picCaption.setTextColor(Color.parseColor("#F4E4C1"));
        picCaption.setTextSize(14);
        picCaption.setGravity(Gravity.CENTER);
        picCaption.setPadding(0, dpI(6), 0, dpI(4));
        picCaption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        picPanel.addView(picCaption);
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER);
        Button save = goldButton("Save to Gallery");
        save.setOnClickListener(v -> { if (picName == null) return; if (picIsClip) ClipViewer.saveFromSev(this, picName, v); else PhotoViewer.saveFromSev(this, picName, v, null); });
        Button full = pill("Full screen", CYAN);
        full.setOnClickListener(v -> openFull());
        Button share = pill("Share", CYAN);
        share.setOnClickListener(v -> { if (picName != null) Share.send(this, picName, picIsClip, null, v); });
        Button lib = pill("Library", CYAN);
        lib.setContentDescription("Open Library");
        lib.setOnClickListener(v -> Fx.start(this, new Intent(this, LibraryActivity.class).putExtra("tab", picIsClip ? LibraryActivity.VIDEOS : LibraryActivity.RECENT)));
        Button close = pill("✕", CYAN);
        close.setContentDescription("Hide picture");
        close.setOnClickListener(v -> { stopClip(); picPanel.setVisibility(View.GONE); picName = null; });
        for (Button b : new Button[]{save, full, share, lib, close}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dpI(3), 0, dpI(3), 0);
            btns.addView(b, lp);
        }
        picPanel.addView(btns);
        picPanel.setVisibility(View.GONE);
        // right-hand side of Sev's screen, so the avatar (bottom left) stays visible
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END | Gravity.CENTER_VERTICAL);
        centre.addView(picPanel, plp);
        centre.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int w = r - l, h = b - t; if (w <= 0) return;
            FrameLayout.LayoutParams cur = (FrameLayout.LayoutParams) picPanel.getLayoutParams();
            int want = w > h ? (int) (w * 0.55f) : (int) (w * 0.92f);
            int wantH = w > h ? (int) (h * 0.94f) : (int) (h * 0.72f);
            if (cur.width != want || cur.height != wantH) { cur.width = want; cur.height = wantH; cur.gravity = w > h ? Gravity.END | Gravity.CENTER_VERTICAL : Gravity.TOP | Gravity.CENTER_HORIZONTAL; picPanel.post(() -> picPanel.setLayoutParams(cur)); }
        });
    }

    private void openFull() {
        if (picName == null) return;
        if (picIsClip) ClipViewer.showSev(this, picName, null); else PhotoViewer.showSev(this, picName, null);
    }

    private void stopClip() {
        if (clipView != null) { clipView.stopPlayback(); clipView.setVisibility(View.GONE); }
        if (picView != null) picView.setVisibility(View.VISIBLE);
        picIsClip = false;
    }

    /** v0.1.7: Sev core made an animated clip from his pictures: play it in the same glowing box (and show it in the chat). */
    void onVideo(String name) {
        if (!PicRef.safeVideo(name)) return;
        S.t("clip in reply: " + name);
        clipWatchUntil = 0;
        boolean inline = S.p().getBoolean("picInline", true);
        final String alt = PicRef.alt(name);
        if (inline) {
            picName = name; picIsClip = true;
            picView.setImageDrawable(null); picView.setVisibility(View.GONE);
            clipView.setVisibility(View.VISIBLE);
            clipView.setContentDescription("Animated clip from Sev's pictures: " + alt + ". Double tap for full screen.");
            picCaption.setText("Loading the clip “" + alt + "”…");
            picPanel.setVisibility(chatMode ? View.GONE : View.VISIBLE);
        }
        final ImageView bubble = inline ? addClipBubble(name, alt) : null;
        PhotoViewer.IO.execute(() -> {
            java.io.File f = null; String err = null; android.graphics.Bitmap thumb = null;
            try { f = SevScreen.cacheVideo(this, name); } catch (SevScreen.ScreenError e) { err = e.getMessage(); }
            if (f != null && bubble != null) {
                android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
                try { r.setDataSource(f.getAbsolutePath()); thumb = r.getFrameAtTime(1_000_000L); } catch (Exception ignored) {}
                finally { try { r.release(); } catch (Exception ignored) {} }
            }
            final java.io.File ff = f; final String fe = err; final android.graphics.Bitmap ft = thumb;
            ui.post(() -> {
                if (inline && name.equals(picName) && picIsClip) {
                    if (ff != null) { clipView.setVideoPath(ff.getAbsolutePath()); picCaption.setText("“" + alt + "”  ·  animated clip from Sev's pictures  ·  tap for full screen"); }
                    else picCaption.setText(fe == null ? "Couldn't show the clip." : fe);
                }
                if (bubble != null && ft != null) bubble.setImageBitmap(ft);
                Kit.announce(caption, ff != null ? "Animated clip ready: " + alt + ". It's made from Sev's pictures. Save to Gallery button is below it." : "The clip was made, but I couldn't show it. " + (fe == null ? "" : fe));
            });
        });
        if (S.p().getBoolean("picAutoSave", false)) ClipViewer.saveFromSev(this, name, null);
    }

    private ImageView addClipBubble(String name, String alt) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        AppleStyle.bg(box, AppleStyle.Kind.CARD);
        box.setPadding(dpI(8), dpI(8), dpI(8), dpI(8));
        FrameLayout fr = new FrameLayout(this);
        ImageView iv = new ImageView(this);
        iv.setAdjustViewBounds(true);
        iv.setMaxHeight(dpI(320));
        iv.setMinimumHeight(dpI(160));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setContentDescription("Animated clip from Sev's pictures: " + alt + ". Double tap to play full screen.");
        iv.setOnClickListener(v -> ClipViewer.showSev(this, name, null));
        fr.addView(iv, new FrameLayout.LayoutParams(-1, -2));
        TextView play = new TextView(this);
        play.setText("▶"); play.setTextSize(40); play.setTextColor(Color.WHITE); play.setShadowLayer(12f, 0, 0, Color.BLACK);
        play.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        fr.addView(play, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        box.addView(fr, new LinearLayout.LayoutParams(dpI(300), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView lab = new TextView(this);
        lab.setText("Animated clip from Sev's pictures"); lab.setTextColor(Color.parseColor("#F4E4C1")); lab.setTextSize(12);
        lab.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        box.addView(lab);
        LinearLayout row = new LinearLayout(this);
        Button save = goldButton("Save to Gallery");
        save.setContentDescription("Save clip " + alt + " to Gallery");
        save.setOnClickListener(v -> ClipViewer.saveFromSev(this, name, v));
        row.addView(save);
        Button full = pill("Full screen", CYAN);
        full.setContentDescription("Play clip " + alt + " full screen");
        full.setOnClickListener(v -> ClipViewer.showSev(this, name, null));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.leftMargin = dpI(6);
        row.addView(full, flp);
        box.addView(row);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dpI(8);
        lp.gravity = Gravity.START;
        chat.addView(box, lp);
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
        return iv;
    }

    /** v0.1.9: Sev core isn't running: a big Open Termux button right under the message (TalkBack: one double tap). */
    private void addTermuxButton() {
        Button b = goldButton("Open Termux");
        b.setContentDescription("Open Termux. Copies the start command first, so you can paste it and press Enter.");
        b.setOnClickListener(v -> TermuxLauncher.open(this, v));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dpI(6); lp.gravity = Gravity.START;
        chat.addView(b, lp);
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    // v0.1.7: "your animated clip is still being made": watch Sev's folder and show the clip by itself when it appears
    private long clipWatchUntil;
    private void watchForClip() {
        final long since = System.currentTimeMillis() / 1000L - 10;
        clipWatchUntil = System.currentTimeMillis() + 4 * 60_000L;
        pollClip(since);
    }
    private void pollClip(final long since) {
        if (System.currentTimeMillis() > clipWatchUntil) return;
        ui.postDelayed(() -> PhotoViewer.IO.execute(() -> {
            String found = null;
            try { for (SevScreen.Item it : SevScreen.videos()) if (it.mtime >= since && it.name.startsWith("sev-")) { found = it.name; break; } }
            catch (SevScreen.ScreenError ignored) {}
            final String f = found;
            ui.post(() -> { if (System.currentTimeMillis() > clipWatchUntil) return; if (f != null) { addChat("sevz", "Your animated clip is ready: " + PicRef.alt(f) + "."); onVideo(f); } else pollClip(since); });
        }), 5000);
    }

    /** Sev core made a picture: show it on Sev's screen (and in the chat), save it if she turned that on. */
    void onPicture(String name) {
        if (!PicRef.safe(name)) return;
        S.t("picture in reply: " + name);
        boolean inline = S.p().getBoolean("picInline", true);
        final String alt = PicRef.alt(name);
        shownPics.add(name);
        GenRouter.lastPicture = name;   // v0.1.24: "edit this picture" uses the one on screen
        if (inline) {
            stopClip();
            picName = name;
            picView.setImageDrawable(null);
            picView.setContentDescription("Picture from Sev: " + alt + ". Double tap for full screen.");
            picCaption.setText("Loading “" + alt + "”…");
            picPanel.setVisibility(chatMode ? View.GONE : View.VISIBLE);
        }
        final ImageView bubble = inline ? addPicBubble(name, alt) : null;
        PhotoViewer.IO.execute(() -> {
            android.graphics.Bitmap bm = null; String err = null;
            try { bm = PhotoViewer.decode(SevScreen.fetch(name), SourceSuiteUi.MAX_4K_PX); }
            catch (SevScreen.ScreenError e) { err = e.getMessage(); }
            catch (OutOfMemoryError e) { err = "The picture is too big to show here; open it in the Library."; }
            final android.graphics.Bitmap fb = bm; final String fe = err;
            ui.post(() -> {
                if (inline && name.equals(picName)) {
                    if (fb != null) { picView.setImageBitmap(fb); picCaption.setText("“" + alt + "”  ·  tap the picture for full screen"); }
                    else picCaption.setText(fe == null ? "Couldn't show the picture." : fe);
                }
                if (bubble != null && fb != null) bubble.setImageBitmap(fb);
                Kit.announce(caption, fb != null ? "Picture ready: " + alt + ". Save to Gallery button is below it." : "The picture was made, but I couldn't show it. " + (fe == null ? "" : fe));
            });
        });
        if (S.p().getBoolean("picAutoSave", false)) PhotoViewer.saveFromSev(this, name, null, null);
    }

    /** Show a web-fetched image by file name in the Sevz picture cache. */
    void onWebImage(String name) {
        if (!WebPics.isWebName(name)) return;
        java.io.File f = new java.io.File(new java.io.File(getFilesDir(), "sevz_pics"), name);
        if (!f.exists()) { caption.setText("Image not found: " + name); return; }
        S.t("web picture shown: " + name);
        GenRouter.lastPicture = name;
        boolean inline = S.p().getBoolean("picInline", true);
        final String alt = WebPics.alt(name);
        shownPics.add(name);
        if (inline) {
            stopClip();
            picName = name;
            picView.setImageDrawable(null);
            picView.setContentDescription("Web image: " + alt + ". Double tap for full screen.");
            picCaption.setText("Loading “" + alt + "”…");
            picPanel.setVisibility(chatMode ? View.GONE : View.VISIBLE);
        }
        final ImageView bubble = inline ? addPicBubble(name, alt) : null;
        PhotoViewer.IO.execute(() -> {
            android.graphics.Bitmap bm = null; String err = null;
            try { bm = PhotoViewer.decode(java.nio.file.Files.readAllBytes(f.toPath()), SourceSuiteUi.MAX_4K_PX); }
            catch (Exception e) { err = e.getMessage(); }
            catch (OutOfMemoryError e) { err = "The picture is too big to show here; open it in the Library."; }
            final android.graphics.Bitmap fb = bm; final String fe = err;
            ui.post(() -> {
                if (inline && name.equals(picName)) {
                    if (fb != null) { picView.setImageBitmap(fb); picCaption.setText("“" + alt + "”  ·  tap the picture for full screen"); }
                    else picCaption.setText(fe == null ? "Couldn't show the picture." : fe);
                }
                if (bubble != null && fb != null) bubble.setImageBitmap(fb);
                Kit.announce(caption, fb != null ? "Picture ready: " + alt + ". Save to Gallery button is below it." : "The picture was made, but I couldn't show it. " + (fe == null ? "" : fe));
            });
        });
        if (S.p().getBoolean("picAutoSave", false)) PhotoViewer.saveFromSev(this, name, null, null);
    }

    private ImageView addPicBubble(String name, String alt) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        AppleStyle.bg(box, AppleStyle.Kind.CARD);
        box.setPadding(dpI(8), dpI(8), dpI(8), dpI(8));
        ImageView iv = new ImageView(this);
        iv.setAdjustViewBounds(true);
        iv.setMaxHeight(dpI(320));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setContentDescription("Picture from Sev: " + alt + ". Double tap for full screen.");
        iv.setOnClickListener(v -> PhotoViewer.showSev(this, name, null));
        box.addView(iv, new LinearLayout.LayoutParams(dpI(300), ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout row = new LinearLayout(this);
        Button save = goldButton("Save to Gallery");
        save.setContentDescription("Save " + alt + " to Gallery");
        save.setOnClickListener(v -> PhotoViewer.saveFromSev(this, name, v, null));
        row.addView(save);
        Button full = pill("Full screen", CYAN);
        full.setContentDescription("Open " + alt + " full screen");
        full.setOnClickListener(v -> PhotoViewer.showSev(this, name, null));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.leftMargin = dpI(6);
        row.addView(full, flp);
        box.addView(row);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dpI(8);
        lp.gravity = Gravity.START;
        chat.addView(box, lp);
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
        return iv;
    }

    private void saveChat(String who, String text) {
        if (!S.p().getBoolean("saveChats", true) || chats == null) return;
        final String masked = Vault.mask(text);
        final long now = System.currentTimeMillis();
        PhotoViewer.IO.execute(() -> { try { chats.append(chatId, who, masked, now); } catch (Exception e) { S.t("chat save failed " + e); } });
    }

    // ---------------- v0.1.4: mute my microphone ----------------
    /** Mute or unmute Kate's mic everywhere: the app's hands-off listening and the background listening service. */
    static void setMicMuted(android.content.Context c, boolean on) {
        S.p().edit().putBoolean("micMuted", on).apply();
        ListenService svc = ListenService.inst;
        if (svc != null && ListenService.muted != on) svc.toggleMute();
        MainActivity a = inst;
        if (a != null) ui.post(() -> { if (a.micMuted != on) a.applyMute(on, true); else a.styleMute(false); });
    }

    private void applyMute(boolean on, boolean announce) {
        micMuted = on;
        if (on) {
            if (listener.isActive()) listener.stop();
            heard.setText("");
            if (!busy && !speaker.isSpeaking()) setFigureState(YantraView.IDLE);
            caption.setText("Your microphone is muted. Tap Unmute when you want me to listen.");
        } else {
            if (handsFree) { listener.setSilenceMs(S.pauseMs()); listener.start(); setFigureState(YantraView.LISTENING); caption.setText("Unmuted. I'm listening, Kate."); }
            else caption.setText("Unmuted. Tap Talk when you want to talk.");
        }
        styleMute(announce);
        refreshStatus();
    }

    private void styleMute(boolean announce) {
        if (muteBtn == null) return;
        muteBtn.setText(micMuted ? "🔇 Unmute" : "Mute");
        muteBtn.setContentDescription(micMuted ? "Microphone muted. Double tap to unmute." : "Mute my microphone");
        AppleStyle.bg(muteBtn, micMuted ? AppleStyle.Kind.BUTTON_STOP : AppleStyle.Kind.BUTTON);
        muteBtn.setTextColor(micMuted ? Color.WHITE : th.fieldText);
        if (announce) muteBtn.announceForAccessibility(micMuted ? "Microphone muted" : "Microphone on");
    }

    /** Called when the listening notification / widget changed mute. */
    void syncMuteFromPrefs() { boolean m = S.p().getBoolean("micMuted", false); if (m != micMuted) applyMute(m, true); }

    /** Every place that turns listening back on goes through here, so a muted mic stays off. */
    private void micResume() { if (!micMuted) listener.resume(); }

    // ---------------- talking to Sevz ----------------
    private void sendTyped() {
        String s = input.getText().toString().trim();
        if (s.isEmpty()) return;
        input.setText("");
        handle(s);
    }

    void handle(String said) { handle(Heard.typed(said)); }

    void handle(Heard heard0) {
        String said = heard0.text;
        String[] tell = Bridge.parse(said);
        if (tell != null) { String st = Bridge.send(this, tell[0], tell[1]); notice.setText(st); Kit.announce(caption, st); S.t("bridge: " + st); return; }
        // v0.1.3: "Sevz, please draw a picture of a fox" typed or said in the app reaches the brain without the name (like ListenService)
        Heard noWake = Wake.without(heard0);
        if (noWake != null && noWake.text.isEmpty() && !busy) {
            final String yes = "Yes, Kate?";
            addChat("me", said); addChat("sevz", yes); caption.setText(yes);
            if (handsFree || S.p().getBoolean("speakReplies", true)) { spokenNow = yes; echoRef = yes; echoUntil = System.currentTimeMillis() + 5000; speaker.speak(yes); }
            return;
        }
        final Heard h = noWake != null && !noWake.text.isEmpty() ? noWake : heard0;
        if (busy) {
            if (said.toLowerCase(Locale.US).matches(".*\\b(stop|cancel|abort)\\b.*")) stopEverything();
            return;
        }
        busy = true;
        earlyOk = false; spokenNow = null;
        Gate.stopAll = false;
        streamBuf.setLength(0);
        heard.setText("“" + Vault.mask(said) + "”");
        addChat("me", said);
        steps.setText("");
        stepScroll.setVisibility(View.VISIBLE);
        notice.setText("");
        setFigureState(YantraView.THINKING);
        caption.setText("…");
        refreshStatus();
        if (listener.isActive()) listener.pause();
        S.t("utterance final: '" + Vault.mask(said) + "' alts=" + h.alts + " conf=" + h.conf);
        if (WebPics.ask(h.text).kind == WebPics.Kind.NONE && GenRouter.route(h.text) != GenPolicy.Route.CORE) { new Thread(() -> GenRouter.run(getApplicationContext(), h.text, sink), "sevz-pictures").start(); return; }   // v0.1.12: only with the Adult pictures switch ON; v0.1.24: internet pictures always go to the brain's web-picture path
        new Thread(() -> brain.run(h, sink), "sevz-agent").start();
    }

    private final Brain.Sink sink = new Brain.Sink() {
        public void state(int s) { ui.post(() -> { if (!speaker.isSpeaking()) setFigureState(s); }); }
        public void step(String line) { S.t("step: " + line); ui.post(() -> { steps.append(line + "\n"); stepScroll.post(() -> stepScroll.fullScroll(View.FOCUS_DOWN)); }); }
        public void notice(String line) { ui.post(() -> notice.setText(line)); }
        public void partial(String text) {
            if (BuildConfig.TEST_HOOKS && streamBuf.length() == 0) S.t("timing: first text piece shown");
            ui.post(() -> {
                streamBuf.append(text);
                setFigureState(YantraView.RESPONDING); if (figure != null) figure.pulse(); else if (orb != null) orb.pulse();
                caption.setText(Vault.mask(tail(streamBuf.toString())));
            });
        }
        public void speakEarly(String sentence) {
            ui.post(() -> {
                if (!(handsFree || S.p().getBoolean("speakReplies", true))) return;
                if (!speaker.speakAdd(PicRef.sayable(sentence))) return;
                earlyOk = true;
                spokenNow = spokenNow == null ? sentence : spokenNow + " " + sentence;
                echoRef = spokenNow; echoUntil = System.currentTimeMillis() + spokenNow.length() * 90L + 5000;
                setFigureState(YantraView.RESPONDING);
            });
        }
        public void webPicture(String name) { ui.post(() -> onWebImage(name)); }   // v0.1.24
        public void reply(String text) { reply(text, null); }
        public void reply(String text, String already) {
            ui.post(() -> {
                busy = false;
                boolean early = earlyOk && already != null; earlyOk = false;
                String t = text == null || text.trim().isEmpty() ? "(no reply)" : text.trim();
                caption.setText(Vault.mask(tail(t)));
                addChat("sevz", t);
                String vid = PicRef.findVideo(t);
                String pic = vid == null ? PicRef.find(t) : null;
                if (vid != null) onVideo(vid);
                else if (pic != null && shownPics.contains(pic)) {
                    // v0.1.7b: an older Sev core could repeat a picture it made earlier; that isn't a new picture, so say so plainly
                    S.t("old picture name repeated, not shown as new: " + pic);
                    addChat("sevz", "That's the picture from before; no new picture was made. Say \"draw\" and what you'd like, and I'll make a new one.");
                }
                else if (pic != null) onPicture(pic);
                else if (PicRef.clipPending(t)) watchForClip();
                if (t.contains("isn't running in Termux")) addTermuxButton();   // v0.1.9
                S.t("reply: " + Vault.mask(t).replace('\n', ' '));
                S.p().edit().putString("lastReply", ListenService.snippet(t)).apply(); SevzWidget.refresh(MainActivity.this);
                if (handsFree || S.p().getBoolean("speakReplies", true)) { spokenNow = t; echoRef = t; echoUntil = System.currentTimeMillis() + t.length() * 90L + 5000; if (early) { String rest = t.substring(Math.min(t.length(), already.length())).trim(); if (!rest.isEmpty()) speaker.speakAdd(PicRef.sayable(rest)); } else speaker.speak(PicRef.sayable(Gates.forSpeech(t))); setFigureState(YantraView.RESPONDING); if (handsFree) ui.postDelayed(() -> { if (spokenNow != null && handsFree) micResume(); }, 700); }
                else { setFigureState(YantraView.IDLE); afterSpeech(); }
                refreshStatus();
            });
        }
    };



    static String tail(String s) { return s.length() > 420 ? "…" + s.substring(s.length() - 420) : s; }

    private void afterSpeech() {
        if (busy) return;
        setFigureState(handsFree ? YantraView.LISTENING : YantraView.IDLE);
        if (handsFree) { listener.setSilenceMs(S.pauseMs()); micResume(); }
        refreshStatus();
    }

    void stopEverything() {
        S.t("STOP pressed");
        brain.cancel();
        Gate.stopAll = true;
        Gate.cancelAll();
        speaker.stop();
        spokenNow = null;
        if (HandsService.on()) HandsService.stopped = true;
        HandsService.payAllowanceUntil = 0; HandsService.sendAllowanceUntil = 0;
        busy = false;
        caption.setText("Stopped. Everything's halted, Kate.");
        setFigureState(YantraView.IDLE);
        refreshStatus();
    }

    // ---------------- hands-free voice ----------------
    private void toggleHandsFree() {
        if (!handsFree && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 7); return;
        }
        if (!handsFree && micMuted) { caption.setText("Your microphone is muted, Kate. Tap Unmute when you want me to listen."); Kit.announce(caption, "Microphone is muted. Tap Unmute first."); return; }
        if (!handsFree && ListenService.running()) { caption.setText("I'm already listening in the background, Kate. Just say \"Sevz\" and what you need."); return; }
        handsFree = !handsFree;
        micBtn.setText(handsFree ? "Listening" : "Talk"); micBtn.setContentDescription(handsFree ? "Stop listening" : "Talk");
        if (handsFree) { listener.setSilenceMs(S.pauseMs()); listener.start(); setFigureState(YantraView.LISTENING); caption.setText("I'm listening, Kate."); }
        else { listener.stop(); setFigureState(YantraView.IDLE); heard.setText(""); }
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) {
        if (rc == 7 && r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) toggleHandsFree();
    }

    private final Listener.Callback listenCb = new Listener.Callback() {
        public void onListenState(int st, String detail) {
            if (st == Listener.UNAVAILABLE || st == Listener.NO_PERMISSION) { caption.setText(detail); handsFree = false; micBtn.setText("Talk"); micBtn.setContentDescription("Talk"); setFigureState(YantraView.IDLE); }
            else if (st == Listener.LISTENING && !busy && !speaker.isSpeaking()) setFigureState(YantraView.LISTENING);
        }
        public void onLevel(float db) { if (figure != null) figure.setLevel(db); else if (orb != null) orb.setLevel(db); }
        public void onHeard(String soFar) {
            if (Gate.showing != null && soFar.toLowerCase(Locale.US).matches(".*\\b(cancel|stop|don't)\\b.*")) { Gate.cancelAll(); return; }
            if (spokenNow != null && speaker.isSpeaking()) {
                if (wordCount(soFar) < 2 || isEcho(soFar, spokenNow)) return;
                bargeIn();
            }
            heard.setText("“" + Vault.mask(soFar) + "”");
            if (BuildConfig.TEST_HOOKS) S.t("heard so far: " + Vault.mask(soFar));
        }
        public void onUtterance(String text) { onUtterance(text, null, -1); }
        public void onUtterance(String text, java.util.List<String> alts, float conf) {
            if (micMuted) { S.t("muted: utterance dropped"); listener.stop(); return; }
            if ((spokenNow != null && isEcho(text, spokenNow)) || (System.currentTimeMillis() < echoUntil && isEcho(text, echoRef))) { S.t("echo of own speech ignored"); micResume(); return; }
            if (spokenNow != null) bargeIn();
            if (Gate.showing != null) { if (text.toLowerCase(Locale.US).matches(".*\\b(cancel|stop|don't)\\b.*")) Gate.cancelAll(); micResume(); return; }
            handle(new Heard(text, alts, conf, true));
        }
    };

    private void bargeIn() { spokenNow = null; speaker.stop(); setFigureState(YantraView.LISTENING); caption.setText("Go ahead, I stopped."); S.t("barge-in: speech stopped"); }

    private String echoRef; private long echoUntil;
    private boolean earlyOk;   // r3: the start of this reply was already spoken while it streamed

    static int wordCount(String s) { return s == null || s.trim().isEmpty() ? 0 : s.trim().split("\\s+").length; }

    static boolean isEcho(String heard, String spoken) {
        if (heard == null || spoken == null) return false;
        String[] hw = heard.toLowerCase(Locale.US).replaceAll("[^a-z0-9' ]", " ").trim().split("\\s+");
        java.util.HashSet<String> sw = new java.util.HashSet<>(java.util.Arrays.asList(spoken.toLowerCase(Locale.US).replaceAll("[^a-z0-9' ]", " ").trim().split("\\s+")));
        int in = 0; for (String w : hw) if (sw.contains(w)) in++;
        return hw.length > 0 && in >= Math.ceil(hw.length * 0.7);
    }

    // ---------------- static hooks used by Gate / Tools ----------------
    /** Brings Sevz to the front (for a confirmation) and returns the live activity. */
    static Activity bringToFront() {
        MainActivity a = inst;
        if (a != null && resumed) return a;
        Intent i = new Intent(S.app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        S.app.startActivity(i);
        for (int k = 0; k < 40 && !(inst != null && resumed); k++) try { Thread.sleep(100); } catch (InterruptedException ignored) {}
        return inst;
    }

    static void pauseListening() { MainActivity a = inst; if (a != null && a.listener.isActive()) a.listener.pause(); }

    static void speakNotice(String text) {
        ui.post(() -> { MainActivity a = inst; if (a != null) { a.caption.setText(text); a.speaker.speak(text); } });
    }

    static void setVoicePreset(String p) { ui.post(() -> { MainActivity a = inst; if (a != null) { a.speaker.setPreset(p); a.refreshStatus(); } else S.p().edit().putString("voicePreset", p).apply(); }); }

    Speaker speaker() { return speaker; }

    // ---------------- lifecycle ----------------
    @Override protected void onResume() { super.onResume(); if (!LockOverlay.guard(this, this::afterUnlock)) afterUnlock(); resumed = true; inst = this; ui.removeCallbacks(brainPoll); ui.post(brainPoll); if (picIsClip && clipView != null && clipView.getVisibility() == View.VISIBLE) clipView.start(); if (figure != null) figure.setAnimating(true); else if (orb != null) orb.setAnimating(true); if (sky != null) sky.setAnimating(true);
        boolean m = S.p().getBoolean("micMuted", false); if (m != micMuted) applyMute(m, false); else styleMute(false);
        refreshStatus(); SevzWidget.refresh(this); if (ListenService.wanted() && !ListenService.running()) try { ListenService.startFromUi(this); } catch (Exception e) { S.t("service start failed " + e); }
        String ps = pendingSay; pendingSay = null; if (ps != null) ui.postDelayed(() -> handle(ps), 300); }
    @Override protected void onPause() { super.onPause(); resumed = false; ui.removeCallbacks(brainPoll); if (figure != null) figure.setAnimating(false); else if (orb != null) orb.setAnimating(false); if (sky != null) sky.setAnimating(false); if (clipView != null && clipView.isPlaying()) clipView.pause(); }
    @Override protected void onDestroy() { if (inst == this) inst = null; listener.release(); speaker.shutdown(); super.onDestroy(); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); handleTalk(i); handleShare(i); handleIntent(i); handleJob(i); }

    /** Widget / tile "Talk": Sevz is now on screen, so the microphone service may legally start. */
    private void handleTalk(Intent i) {
        if (i == null || !SevzWidget.TALK.equals(i.getAction())) return;
        setIntent(new Intent());
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 7); return; }
        S.p().edit().putBoolean("keepListening", true).apply();
        if (!ListenService.running()) ListenService.startFromUi(this);
        if (ListenService.muted && ListenService.inst != null) ListenService.inst.toggleMute();
        caption.setText("I'm listening, Kate. Say \"Sevz\" and what you need, here or in any app.");
        S.t("talk intent: listening service on");
    }


    // ---------------- v0.1.11: Sev's brain status pill ----------------
    private volatile boolean brainUp;
    private final Runnable brainPoll = new Runnable() { public void run() { brainCheckNow(); if (resumed) ui.postDelayed(this, 8000); } };

    /** Is Sev's bridge listening on 127.0.0.1:8080 (this tablet only)? Checked off the main thread; the pill updates when it answers. */
    void brainCheckNow() {
        new Thread(() -> {
            boolean up = false;
            try (java.net.Socket s = new java.net.Socket()) { s.connect(new java.net.InetSocketAddress(SevzCore.HOST, SevzCore.PORT), 900); up = true; } catch (Exception ignored) {}
            final boolean u = up;
            ui.post(() -> styleBrainPill(u, true));
        }, "sevz-brain-check").start();
    }

    private void styleBrainPill(boolean up, boolean known) {
        if (brainPill == null) return;
        brainUp = up;
        brainPill.setText(!known ? "● Checking Sev's brain…" : up ? "● Sev's brain: connected" : "○ Sev's brain: not running · tap to open Termux");
        brainPill.setTextColor(!known ? th.meta : up ? 0xFF8BE0A4 : 0xFFFFB36B);
        brainPill.setContentDescription(!known ? "Checking Sev's brain" : up ? "Sev's brain is connected. Tap to check again." : "Sev's brain is not running. Tap to open Termux and copy the start command.");
        brainPill.setBackground(AppleStyle.trim(getResources().getDisplayMetrics().density, AppleTokens.R_PILL, th.night ? 0xCC151112 : 0xE6151112, true)   /* 0.1.29 warm obsidian, zero navy */);
    }

    // ---------------- v0.1.11: screenshots and pictures for Sev to read (words only, read on this tablet) ----------------
    private Uri camUri;

    private void showPhotoMenu(View anchor) {
        android.widget.PopupMenu pm = new android.widget.PopupMenu(this, anchor);
        pm.getMenu().add(0, 1, 0, "Choose a screenshot or picture");
        pm.getMenu().add(0, 2, 1, "Take a photo");
        pm.getMenu().add(0, 3, 2, "Paste from clipboard");
        pm.setOnMenuItemClickListener(it -> {
            switch (it.getItemId()) {
                case 1: pickPicture(); break;
                case 2: takePhoto(); break;
                default: pastePicture();
            }
            return true;
        });
        pm.show();
    }

    private void pickPicture() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "Pick a screenshot or picture"), 31);
        } catch (Exception e) { notice.setText("I couldn't open the picture chooser."); }
    }

    private void takePhoto() {
        try {
            android.content.ContentValues cv = new android.content.ContentValues();
            cv.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "Sevz-photo-" + System.currentTimeMillis() + ".jpg");
            cv.put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            if (android.os.Build.VERSION.SDK_INT >= 29) cv.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Sevz");
            camUri = getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (camUri == null) { notice.setText("I couldn't prepare a place for the photo."); return; }
            Intent i = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).putExtra(android.provider.MediaStore.EXTRA_OUTPUT, camUri).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(i, 32);
        } catch (Exception e) { notice.setText("I couldn't open the camera."); }
    }

    private void pastePicture() {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            android.content.ClipData cd = cm == null ? null : cm.getPrimaryClip();
            if (cd != null && cd.getItemCount() > 0 && cd.getDescription().hasMimeType("image/*") && cd.getItemAt(0).getUri() != null) { attachPicture(cd.getItemAt(0).getUri(), ""); return; }
        } catch (Exception e) { S.t("paste: " + e); }
        String m = "There's no picture on the clipboard. Copy a screenshot or picture first, then tap Photo and Paste.";
        notice.setText(m); Kit.announce(caption, m);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 31 && res == RESULT_OK && data != null && data.getData() != null) attachPicture(data.getData(), "");
        else if (req == 32) {
            if (res == RESULT_OK && camUri != null) attachPicture(camUri, "");
            else if (camUri != null) { try { getContentResolver().delete(camUri, null, null); } catch (Exception ignored) {} }
            camUri = null;
        }
    }

    /** Android Share menu: a picture shared to Sevz is read like one attached here. */
    private void handleShare(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction()) || i.getType() == null || !i.getType().startsWith("image/")) return;
        Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
        setIntent(new Intent());
        if (u == null) return;
        String hint = "";
        try { Uri ref = getReferrer(); if (ref != null && "android-app".equals(ref.getScheme()) && !getPackageName().equals(ref.getHost())) hint = ScreenshotText.packageHint(ref.getHost()); } catch (Exception ignored) {}
        S.t("share: picture received from " + (hint.isEmpty() ? "another app" : hint));
        attachPicture(u, hint);
    }

    private ImageView addShotBubble() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        AppleStyle.bg(box, AppleStyle.Kind.CARD);
        box.setPadding(dpI(8), dpI(8), dpI(8), dpI(8));
        ImageView iv = new ImageView(this);
        iv.setAdjustViewBounds(true);
        iv.setMaxHeight(dpI(260));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setContentDescription("The picture you sent for Sev to read");
        box.addView(iv, new LinearLayout.LayoutParams(dpI(240), ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dpI(8); lp.gravity = Gravity.END; lp.leftMargin = dpI(48);
        chat.addView(box, lp);
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
        saveChat("me", "[Kate sent a screenshot or picture for Sev to read]");
        return iv;
    }

    private void addNote(String text) {
        TextView t = new TextView(this);
        t.setText(text); t.setTextSize(12); t.setTextColor(th.meta); t.setPadding(dpI(6), dpI(2), dpI(6), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dpI(6); lp.gravity = Gravity.START;
        chat.addView(t, lp);
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    /** Reads the words in the picture on this tablet (ML Kit, offline), then asks Sev core (127.0.0.1) what the problem is and the fix. */
    void attachPicture(final Uri uri, final String refHint) {
        if (busy) { notice.setText("One moment, I'm still working on the last thing."); return; }
        busy = true; earlyOk = false; spokenNow = null;
        Gate.stopAll = false;
        streamBuf.setLength(0);
        setChatMode(true);
        final ImageView thumb = addShotBubble();
        steps.setText("Reading the words in your picture on this tablet…\n");
        stepScroll.setVisibility(View.VISIBLE);
        notice.setText("");
        setFigureState(YantraView.THINKING);
        caption.setText("…");
        refreshStatus();
        if (listener.isActive()) listener.pause();
        new Thread(() -> {
            ScreenReader.Shot s = ScreenReader.read(getContentResolver(), uri);
            ui.post(() -> { if (s.thumb != null) thumb.setImageBitmap(s.thumb); else thumb.setVisibility(View.GONE); });
            if (s.error != null) { sink.reply(s.error); return; }
            String nh = ScreenshotText.nameHint(s.name);
            final String hint = !nh.isEmpty() ? nh : refHint;
            S.t("screenshot: read " + s.text.length() + " characters, hint='" + hint + "'");
            if (!ScreenshotText.enough(s.text)) { ui.post(() -> addNote(ScreenshotText.LABEL + ". " + ScreenshotText.NOTE)); sink.reply(ScreenshotText.NO_TEXT); return; }
            sink.step("Read " + s.text.length() + " characters. Asking Sev (on this tablet)…");
            try {
                org.json.JSONObject r = SevzCore.askScreenshot(s.text, hint, "", sentence -> sink.partial(sentence + " "));
                if (r.has("label")) ui.post(() -> addNote(ScreenshotText.LABEL + ". " + ScreenshotText.NOTE));
                sink.reply(r.optString("text", ""));
            } catch (SevzCore.CoreError e) {
                sink.reply(e.getMessage());
            } catch (Exception e) {
                sink.reply("Something went wrong reading that screenshot.");
            }
        }, "sevz-shot").start();
    }

    // ---------------- test hooks (compiled out of the release APK: TEST_HOOKS is false there) ----------------
    // ---------------- v0.1.12: memory and jobs from other apps ----------------
    private void rememberMenu(final String text) {
        new android.app.AlertDialog.Builder(this, R.style.SevzDialog)
                .setItems(new String[]{"Remember this", "Copy", "Open Memory"}, (d, w) -> {
                    if (w == 0) { String err = MemoryStore.add(text); Ui.toast(this, err == null ? "Sev will remember that." : err); }
                    else if (w == 1) { android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE); cm.setPrimaryClip(android.content.ClipData.newPlainText("Sev", Vault.mask(text))); Ui.toast(this, "Copied"); }
                    else Fx.start(this, new Intent(this, MemoryActivity.class));
                }).show();
    }

    /** A job handed over by SendToSevActivity (in-process only). start=true already passed the caller check and Kate's one-time OK. */
    private void handleJob(Intent it) {
        if (it == null || !"com.sourceai.sevz.internal.JOB".equals(it.getAction())) return;
        String text = SendToSevActivity.pendingText, from = SendToSevActivity.pendingFrom; boolean start = SendToSevActivity.pendingStart;
        SendToSevActivity.pendingText = null; SendToSevActivity.pendingStart = false;
        it.setAction(null);
        if (text == null || text.isEmpty()) return;
        if (start && !busy) { notice.setText("From " + from + ": Sev started on it."); handle(text); }
        else { input.setText(text); input.setSelection(text.length()); input.requestFocus(); notice.setText("From " + from + (start ? " (Sev was busy)" : "") + ": waiting in the box. Tap Send when ready."); }
    }

    private void handleIntent(Intent it) {
        if (!BuildConfig.TEST_HOOKS || it == null || !"com.sourceai.sevz.TEST".equals(it.getAction())) return;
        try {
            String setup = it.getStringExtra("setup");
            if (setup != null) for (String cmd : setup.split("@@")) {
                if (cmd.startsWith("code:")) { final String c = cmd.substring(5); bg(() -> { Approvals.setCode(c); S.t("setup: approval code set"); }); }
                else if (cmd.startsWith("vault:")) { final String[] v = cmd.substring(6).split("\\|", -1); bg(() -> { Vault.put(v[0], v[1], v[2], v[3]); S.t("setup: vault entry " + v[0]); }); }
                else if (cmd.startsWith("pref:")) { String[] kv = cmd.substring(5).split("=", 2); setPref(kv[0], kv[1]); S.t("setup: pref " + kv[0]); }
                else if (cmd.startsWith("hideModels:")) { String v = cmd.substring(11); java.util.Set<String> h = new java.util.HashSet<>(); if (!v.isEmpty()) java.util.Collections.addAll(h, v.split(",")); S.p().edit().putStringSet("hiddenModels", h).apply(); S.t("setup: hidden models " + h); }
                else if (cmd.equals("clearBodies")) { new File(getFilesDir(), "test-bodies.log").delete(); }
                else if (cmd.equals("clearTrusted")) { S.p().edit().remove("trusted").putInt("codeFails", 0).putLong("codeLockUntil", 0).apply(); }
                else if (cmd.startsWith("revoke:")) Approvals.revoke(cmd.substring(7));
                else if (cmd.startsWith("job:")) { String[] j = cmd.substring(4).split("\\|", 3); JSONArray a = CC.jobs(); a.put(new org.json.JSONObject().put("name", j[0]).put("trigger", j[1]).put("steps", j[2])); CC.saveJobs(a); S.t("setup: job " + j[0]); }
                else if (cmd.equals("clearJobs")) CC.saveJobs(new JSONArray());
                else if (cmd.equals("clearSent")) S.p().edit().remove("sentLog").apply();
                else if (cmd.equals("dumpTrusted")) S.t("trusted: " + Approvals.trusted());
                else if (cmd.equals("dumpSent")) S.t("sentlog: " + CC.sentLog());
                else if (cmd.equals("vaultcheck")) bg(this::vaultCheck);
                else if (cmd.equals("policytest")) bg(PolicyTest::run);
                else if (cmd.equals("pinwidget") || cmd.equals("pintalk")) { android.appwidget.AppWidgetManager wm = getSystemService(android.appwidget.AppWidgetManager.class); S.t("pin request " + cmd + " supported=" + wm.isRequestPinAppWidgetSupported() + " -> " + wm.requestPinAppWidget(new android.content.ComponentName(this, cmd.equals("pinwidget") ? SevzWidget.class : TalkWidget.class), null, null)); }
                else if (cmd.equals("svcstart")) { S.p().edit().putBoolean("keepListening", true).apply(); ListenService.startFromUi(this); }
                else if (cmd.equals("svcstop")) { S.p().edit().putBoolean("keepListening", false).apply(); ListenService.stop(this); }
                else if (cmd.equals("markHome")) { String[] w = Router.currentWifi(this); S.p().edit().putString("homeSsid", w[0]).putString("homeBssid", w[1]).apply(); S.t("router: home wifi marked " + w[0] + " " + w[1]); }
                else if (cmd.equals("vaultdemo")) bg(() -> { Vault.put("DemoShop", "Demo Shop", "kate@example.com", SampleShopActivity.TEST_PASSWORD); S.t("setup: vault entry DemoShop (test password from the Demo Shop, not typed here)"); });
                else if (cmd.startsWith("netcheck:")) { final String u = cmd.substring(9); new Thread(() -> { try { Net.getJson(u, null); S.t("netcheck " + u + " -> CONNECTED"); } catch (Exception e) { S.t("netcheck " + u + " -> " + e.getClass().getSimpleName() + ": " + e.getMessage()); } }).start(); }
                else if (cmd.startsWith("shot:")) attachPicture(Uri.fromFile(new java.io.File(cmd.substring(5))), "");
                else if (cmd.equals("chat")) setChatMode(true);
                else if (cmd.equals("voice")) setChatMode(false);
                else if (cmd.startsWith("theme:")) {
                    String v = cmd.substring(6);
                    if (!v.equals(S.p().getString("theme", "light"))) {
                        S.p().edit().putString("theme", v).apply();
                        recreate();
                        return;
                    }
                }
                else if (cmd.startsWith("freeze:")) { if (figure != null) figure.freeze(Long.parseLong(cmd.substring(7))); else if (orb != null) orb.freeze(Long.parseLong(cmd.substring(7))); }
                else if (cmd.equals("unfreeze")) { if (figure != null) { figure.freeze(-1); figure.setAnimating(true); } else if (orb != null) { orb.freeze(-1); orb.setAnimating(true); } }
                else if (cmd.equals("hideSteps")) stepScroll.setVisibility(View.GONE);
                else if (cmd.startsWith("speechsim:")) runSpeechSim(listener, cmd.substring(10), true);
                else if (cmd.equals("selftest")) bg(() -> SelfTest.run(tools));
                else if (cmd.startsWith("localgen:")) { final String q = cmd.substring(9); new Thread(() -> {
                    try {
                        long t0 = System.currentTimeMillis(); boolean was = LocalLlm.loaded();
                        LocalLlm.ensureLoaded(this);
                        long tl = System.currentTimeMillis();
                        S.t("localgen load " + (was ? "(already loaded) " : "") + (tl - t0) + " ms");
                        String prompt = "<|im_start|>system\nYou are Sevz, a helpful assistant. Answer in one short sentence.<|im_end|>\n<|im_start|>user\n" + q + "<|im_end|>\n<|im_start|>assistant\n";
                        final long[] first = {0}; final int[] pieces = {0}; final StringBuilder sb = new StringBuilder();
                        int rc = LocalLlm.generate(prompt, 48, b -> { if (first[0] == 0) { first[0] = System.currentTimeMillis(); S.t("localgen first token after " + (first[0] - tl) + " ms"); } pieces[0]++; sb.append(LocalLlm.utf8(b)); if (pieces[0] % 4 == 0) S.t("localgen so far (" + pieces[0] + " tokens): " + sb); });
                        long te = System.currentTimeMillis();
                        double tps = first[0] == 0 || pieces[0] < 2 ? 0 : (pieces[0] - 1) * 1000.0 / Math.max(1, te - first[0]);
                        S.t(String.format(java.util.Locale.US, "localgen DONE rc=%d tokens=%d first=%d ms total=%d ms tok/s=%.2f reply=%s", rc, pieces[0], first[0] == 0 ? -1 : first[0] - tl, te - tl, tps, sb.toString().replace('\n', ' ')));
                    } catch (Throwable e) { S.t("localgen FAILED: " + e); }
                }).start(); }
                else if (cmd.equals("localunload")) new Thread(() -> { LocalLlm.unload(); S.t("localunload done"); }).start();
                else if (cmd.equals("localload")) new Thread(() -> {
                    long t0 = System.currentTimeMillis();
                    try { S.t("localload abi=" + android.os.Build.SUPPORTED_ABIS[0] + " unsupported=" + LocalLlm.unsupportedReason() + " ram=" + LocalLlm.totalRamMb(this) + "MB"); LocalLlm.ensureLoaded(this); S.t("localload OK in " + (System.currentTimeMillis() - t0) + " ms"); }
                    catch (Throwable e) { S.t("localload FAILED: " + e); }
                }).start();
            }
            String orbS = it.getStringExtra("orb");
            if (orbS != null) {
                int st = orbS.equals("LISTENING") ? YantraView.LISTENING : orbS.equals("THINKING") ? YantraView.THINKING : orbS.equals("RESPONDING") ? YantraView.RESPONDING : YantraView.IDLE;
                setFigureState(st);
                if (it.hasExtra("level")) { if (figure != null) figure.setLevel(it.getFloatExtra("level", 0)); else if (orb != null) orb.setLevel(it.getFloatExtra("level", 0)); }
                if (it.hasExtra("cap")) caption.setText(it.getStringExtra("cap"));
                if (it.hasExtra("heard")) heard.setText(it.getStringExtra("heard"));
                if (it.getBooleanExtra("pulse", false)) { final Runnable[] r = new Runnable[1]; r[0] = () -> { if (figure != null) figure.pulse(); else if (orb != null) orb.pulse(); if (orb != null && orb.getState() == YantraView.RESPONDING) ui.postDelayed(r[0], 260); }; ui.post(r[0]); }
            }
            String scriptFile = it.getStringExtra("scriptFile");
            if (scriptFile != null) {
                String js = new String(java.nio.file.Files.readAllBytes(new File(scriptFile).toPath()), "UTF-8");
                brain.mock = new Brain.MockModel(new JSONArray(js));
                brain.clearHistory();
            } else if (it.getBooleanExtra("real", false)) brain.mock = null;
            String local = it.getStringExtra("local");
            if (local != null) { final String q = local; bg(() -> { String r = LocalCommands.handle(q, tools); S.t("localtest '" + q + "' -> " + (r == null ? "(goes to the brain)" : r)); }); }
            String say = it.getStringExtra("say");
            setIntent(new Intent());   // never replay a test intent if the activity is recreated
            if (say != null) handle(say);
        } catch (Exception e) { Log.e("SEVZ-TEST", "hook failed", e); }
    }

    /** Test builds: plays scripted recognizer events into the real Listener ("ms:event;ms:event"), timed from now. */
    void runSpeechSim(Listener l, String script, boolean activity) {
        if (activity) { handsFree = true; micBtn.setText("Listening"); micBtn.setContentDescription("Stop listening"); }
        l.setSilenceMs(S.pauseMs());
        l.startSimulated();
        long t0 = android.os.SystemClock.elapsedRealtime();
        S.t("speechsim start pauseMs=" + S.pauseMs());
        for (String part : script.split(";;")) {
            int c = part.indexOf(':'); long at = Long.parseLong(part.substring(0, c)); final String ev = part.substring(c + 1);
            ui.postDelayed(() -> { S.t("speechsim +" + (android.os.SystemClock.elapsedRealtime() - t0) + "ms " + ev); l.simulate(ev); }, at);
        }
    }

    /** Test setup work that is slow on the software emulator (PBKDF2, Keystore) runs in order on one background thread. */
    private static final java.util.concurrent.ExecutorService setupExec = java.util.concurrent.Executors.newSingleThreadExecutor();
    interface Work { void run() throws Exception; }
    private void bg(Work w) { setupExec.execute(() -> { try { w.run(); } catch (Exception e) { Log.e("SEVZ-TEST", "setup failed", e); } }); }

    private void setPref(String k, String v) {
        if (v.equals("true") || v.equals("false")) S.p().edit().putBoolean(k, Boolean.parseBoolean(v)).apply();
        else if (v.matches("-?\\d+")) S.p().edit().putInt(k, Integer.parseInt(v)).apply();
        else if (v.matches("-?\\d+\\.\\d+")) S.p().edit().putFloat(k, Float.parseFloat(v)).apply();
        else S.p().edit().putString(k, v).apply();
    }

    private void vaultCheck() {
        try {
            String stored = S.p().getString("vault", "");
            String e = Vault.enc("probe-Plaintext-123");
            boolean round = "probe-Plaintext-123".equals(Vault.dec(e));
            S.t("vaultcheck: AES-GCM roundtrip " + (round ? "OK" : "FAIL") + "; stored blob length " + stored.length() + "; entries " + Vault.entries().size());
            String scrubbed = Vault.scrub("my password is " + Vault.secret(Vault.entries().get(0)[0], "password") + " ok");
            S.t("vaultcheck: scrub -> " + scrubbed);
            String all = String.valueOf(S.p().getAll());
            boolean leakPrefs = all.contains(SampleShopActivity.TEST_PASSWORD);
            java.io.File bf = new java.io.File(getFilesDir(), "test-bodies.log");
            boolean leakBodies = bf.exists() && new String(java.nio.file.Files.readAllBytes(bf.toPath()), "UTF-8").contains(SampleShopActivity.TEST_PASSWORD);
            S.t("vaultcheck: test password found in stored prefs: " + leakPrefs + "; in outgoing request bodies: " + leakBodies + "; bodies file " + (bf.exists() ? bf.length() : 0) + " bytes");
        } catch (Exception ex) { S.t("vaultcheck failed " + ex); }
    }
}
