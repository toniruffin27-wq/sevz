package com.sourceai.sevz;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.EditText;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * v0.1.4 Settings, redesigned: grouped sections in rounded cards (section list on the left on the tablet), each row a label,
 * a short description and its control on the right. Every setting from 0.1.3 is still here with the same saved value;
 * new: microphone mute, Library, picture options, theme with the sun / moon background, geometry and motion switches,
 * and a core connection check.
 */
public class SettingsActivity extends Activity {
    @Override public void finish() { super.finish(); Fx.closed(this); }   // v0.1.11: slide out
    private Kit kit;
    private int keepScroll = 0;
    /** v0.1.33: null = the Settings directory; otherwise the key (section + label) of the open sub-page. */
    String settingsPage = null;
    private boolean navBusy;

    @Override public void onBackPressed() {
        if (settingsPage != null) { settingsPage = null; build(); return; }
        super.onBackPressed();
    }

    static boolean granted(Context c, String p) { return c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    /** Required permissions still missing (optional ones are not counted). */
    static int missingSetup(Context c) {
        int n = 0;
        if (!FileTools.hasAccess()) n++;
        if (!granted(c, Manifest.permission.RECORD_AUDIO)) n++;
        if (!granted(c, Manifest.permission.READ_CONTACTS)) n++;
        if (Build.VERSION.SDK_INT >= 33 && !granted(c, "android.permission.POST_NOTIFICATIONS")) n++;
        return n;
    }

    static boolean notifAccess(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(new ComponentName(c, NotifService.class).flattenToString());
    }

    @Override protected void onCreate(Bundle b) { super.onCreate(b); S.init(this); }
    static volatile boolean visible;
    @Override protected void onResume() { super.onResume(); visible = true; build(); LockOverlay.guard(this, null); if (kit != null) kit.sky.setAnimating(true); }
    private volatile boolean dlCancel;

    /** One legacy model picker (Chat / Video / Pictures). Each saves to its own pref. */
    void modelPicker(LinearLayout card, String title, String pref, String notConnected) {
        final java.util.List<Models.M> ms = Models.list();
        final String[] labels = new String[ms.size()];
        final String sel = Models.choice(pref);
        int idx = 0; for (int i = 0; i < ms.size(); i++) { labels[i] = ms.get(i).label; if (ms.get(i).id.equals(sel)) idx = i; }
        final int cur = idx;
        kit.action(card, title, notConnected, labels[idx], () -> new AlertDialog.Builder(this, R.style.SevzDialog)
                .setTitle(title + (notConnected == null ? "" : " (" + notConnected + ")"))
                .setSingleChoiceItems(labels, cur, (d, w) -> {
                    d.dismiss();
                    Models.M m = ms.get(w);
                    if (m.onDevice && !Models.downloaded(this, m.id)) { customDownload(m, pref); return; }
                    S.p().edit().putString(pref, m.id).apply(); S.t("models: " + title + " set to " + m.id); build();
                }).show());
    }

    void addModelDialog() {
        new AlertDialog.Builder(this, R.style.SevzDialog).setTitle("Add a model")
                .setItems(new String[]{"OpenRouter model (by its id)", "On-device model (GGUF file from Hugging Face)"}, (d, w) -> { if (w == 0) addOpenRouterDialog(); else addGgufDialog(); })
                .setNegativeButton("Cancel", null).show();
    }

    void addOpenRouterDialog() {
        final EditText id = new EditText(this); id.setHint("e.g. meta-llama/llama-3.3-70b-instruct:free"); id.setSingleLine(true); id.setTextColor(0xFFF5EBD7); id.setHintTextColor(0x99F5EBD7);
        new AlertDialog.Builder(this, R.style.SevzDialog).setTitle("Add an OpenRouter model")
                .setMessage("Type the model id exactly as OpenRouter shows it (openrouter.ai/models). Ids ending in :free cost nothing.").setView(id)
                .setPositiveButton("Add", (d, w) -> {
                    try { Models.addOpenRouter(id.getText().toString()); Ui.toast(this, "Added " + id.getText().toString().trim() + ". Pick it under Model."); build(); }
                    catch (Exception e) { info("Couldn't add it", e.getMessage()); }
                }).setNegativeButton("Cancel", null).show();
    }

    void addGgufDialog() {
        android.widget.LinearLayout box = new android.widget.LinearLayout(this); box.setOrientation(android.widget.LinearLayout.VERTICAL); box.setPadding(40, 10, 40, 0);
        final EditText url = new EditText(this); url.setHint("https://huggingface.co/…/resolve/main/model.gguf"); url.setTextColor(0xFFF5EBD7); url.setHintTextColor(0x99F5EBD7);
        final EditText sha = new EditText(this); sha.setHint("sha256 (optional, 64 hex characters)"); sha.setSingleLine(true); sha.setTextColor(0xFFF5EBD7); sha.setHintTextColor(0x99F5EBD7);
        box.addView(url); box.addView(sha);
        new AlertDialog.Builder(this, R.style.SevzDialog).setTitle("Add an on-device model")
                .setMessage("Paste the Hugging Face link of a .gguf file. Sevz downloads it once (Hugging Face is allowed only while it downloads) and checks the sha256 if you give one. Small models (under 2 GB) work best on a tablet.").setView(box)
                .setPositiveButton("Add and download", (d, w) -> {
                    try { String nid = Models.addGguf(url.getText().toString(), sha.getText().toString()); build(); customDownload(Models.find(nid)); }
                    catch (Exception e) { info("Couldn't add it", e.getMessage()); }
                }).setNegativeButton("Cancel", null).show();
    }

    void customDownload(Models.M m) { customDownload(m, "model"); }
    void customDownload(Models.M m, String pref) {
        if (m == null) return;
        dlCancel = false;
        final android.widget.TextView tv = new android.widget.TextView(this);
        tv.setPadding(48, 32, 48, 16); tv.setTextColor(0xFFF5EBD7); tv.setText("Starting…");
        final AlertDialog dlg = new AlertDialog.Builder(this, R.style.SevzDialog).setTitle("Downloading " + m.file).setView(tv)
                .setNegativeButton("Cancel", (d, w) -> dlCancel = true).setCancelable(false).show();
        new Thread(() -> {
            try {
                LocalLlm.download(this, new LocalLlm.Progress() {
                    public void onProgress(long done, long total) { runOnUiThread(() -> tv.setText(total > 0 ? String.format(java.util.Locale.US, "%,.1f of %,.1f MB (%d%%), %d KB/s", done / 1048576.0, total / 1048576.0, (int) (done * 100 / Math.max(1, total)), LocalLlm.lastSpeedKBs) : String.format(java.util.Locale.US, "%,.1f MB", done / 1048576.0))); }
                    public boolean cancelled() { return dlCancel; }
                }, m.url, Models.fileFor(this, m.id), 0, m.sha, 0);
                S.p().edit().putString(pref, m.id).apply();
                runOnUiThread(() -> { dlg.dismiss(); Ui.toast(this, m.file + " downloaded" + (m.sha == null || m.sha.isEmpty() ? "" : " and its sha256 matched") + ". It's selected."); build(); });
            } catch (Exception e) {
                runOnUiThread(() -> { dlg.dismiss(); info("Download stopped", dlCancel ? "Cancelled. Pick the model again to resume where it stopped." : e.getMessage()); });
            }
        }, "sevz-model-download").start();
    }

    void deleteModelDialog() {
        final java.util.List<Models.M> ms = Models.list();
        if (ms.size() <= 1) { info("Delete a model", "Sevz needs at least one model, so the last one can't be removed."); return; }
        final String[] labels = new String[ms.size()];
        for (int i = 0; i < ms.size(); i++) {
            Models.M m = ms.get(i);
            java.io.File f = m.onDevice ? Models.fileFor(this, m.id) : null;
            long sz = f == null ? 0 : (f.exists() ? f.length() : 0) + (new java.io.File(f.getPath() + ".part").length());
            labels[i] = m.label + (m.onDevice ? (sz > 0 ? String.format(java.util.Locale.US, " — %,.1f MB on this tablet", sz / 1048576.0) : " — not downloaded") : "") + (m.id.equals(S.model()) ? " (selected)" : "");
        }
        new AlertDialog.Builder(this, R.style.SevzDialog).setTitle("Delete a model").setItems(labels, (d, w) -> {
            final Models.M m = ms.get(w);
            java.io.File f = m.onDevice ? Models.fileFor(this, m.id) : null;
            long sz = f == null ? 0 : (f.exists() ? f.length() : 0) + (new java.io.File(f.getPath() + ".part").length());
            String msg = "Remove " + m.label + " from your list?"
                    + (m.onDevice && sz > 0 ? String.format(java.util.Locale.US, "\n\nIts downloaded file (%,.1f MB) will be deleted from this tablet to free space.", sz / 1048576.0) : "")
                    + (m.builtIn ? "\n\nIt's a built-in model, so it's only hidden; \"Restore built-in models\" brings it back." : "")
                    + (m.id.equals(S.model()) ? "\n\nIt's the model in use now; Sevz will switch to " + firstOther(ms, m.id) + "." : "");
            new AlertDialog.Builder(this, R.style.SevzDialog).setTitle("Delete this model?").setMessage(msg)
                    .setPositiveButton("Delete", (d2, w2) -> new Thread(() -> {
                        try { long freed = Models.delete(this, m.id); runOnUiThread(() -> { Ui.toast(this, "Removed" + (freed > 0 ? String.format(java.util.Locale.US, " — freed %,.1f MB", freed / 1048576.0) : "") + "."); build(); }); }
                        catch (Exception e) { runOnUiThread(() -> info("Couldn't delete it", e.getMessage())); }
                    }, "sevz-model-delete").start())
                    .setNegativeButton("Cancel", null).show();
        }).setNeutralButton(Models.hidden().isEmpty() ? null : "Restore built-in models", Models.hidden().isEmpty() ? null : (d, w) -> { Models.restoreBuiltIns(); build(); })
          .setNegativeButton("Cancel", null).show();
    }

    static String firstOther(java.util.List<Models.M> ms, String id) { for (Models.M m : ms) if (!m.id.equals(id)) return m.label; return "?"; }

    /** v0.1.24: writes the bundled source_voice.py into Download/ (MediaStore) and copies the Termux line. */
    private void saveSourceVoice() {
        new Thread(() -> {
            String err = null;
            try {
                byte[] data;
                try (java.io.InputStream in = getAssets().open("source_voice.py")) { data = SourceVoice.read(in, 1 << 20); }
                android.content.ContentResolver cr = getContentResolver();
                android.net.Uri col = android.provider.MediaStore.Downloads.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY);
                try (android.database.Cursor c = cr.query(col, new String[]{android.provider.MediaStore.MediaColumns._ID}, android.provider.MediaStore.MediaColumns.DISPLAY_NAME + "=?", new String[]{"source_voice.py"}, null)) {
                    while (c != null && c.moveToNext()) { try { cr.delete(android.content.ContentUris.withAppendedId(col, c.getLong(0)), null, null); } catch (Exception ignored) {} }
                }
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "source_voice.py");
                v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/x-python");
                v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS);
                android.net.Uri u = cr.insert(col, v);
                if (u == null) throw new Exception("Android didn't make the file");
                try (java.io.OutputStream o = cr.openOutputStream(u)) { o.write(data); }
            } catch (Exception e) { err = e.getMessage(); }
            final String fe = err;
            runOnUiThread(() -> {
                if (fe != null) { info("Source Voice", "Couldn't save source_voice.py to Downloads: " + fe); return; }
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("Source Voice", SourceVoice.TERMUX_SETUP));
                info("Source Voice", "Saved Download/source_voice.py. The Termux line is copied; paste it in Termux:\n\n" + SourceVoice.TERMUX_SETUP);
            });
        }).start();
    }

    // ---------------- v0.1.24 provider picker helpers ----------------
    private LinearLayout formBox() { LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); int p = Math.round(20 * getResources().getDisplayMetrics().density); box.setPadding(p, p / 2, p, 0); return box; }
    private EditText field(LinearLayout box, String hint, String value, boolean secret) {
        EditText e = new EditText(this); e.setHint(hint); e.setSingleLine(true); e.setText(value == null ? "" : value); e.setTextColor(0xFFF5EBD7); e.setHintTextColor(0x99F5EBD7);
        if (secret) e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(e); return e;
    }
    private android.widget.CheckBox check(LinearLayout box, String text, boolean on) { android.widget.CheckBox c = new android.widget.CheckBox(this); c.setText(text); c.setChecked(on); c.setTextColor(0xFFF5EBD7); box.addView(c); return c; }

    private void pickProvider(MediaProviders.Kind k) {
        final java.util.List<MediaProviders.Provider> ps = MediaProviders.forKind(GenRouter.ST, k);
        String[] names = new String[ps.size() + 1]; names[0] = "Sev core on this tablet (nothing goes online)";
        String act = MediaProviders.activeId(GenRouter.ST, k); int sel = 0;
        for (int i = 0; i < ps.size(); i++) { MediaProviders.Provider p = ps.get(i); names[i + 1] = p.name + (MediaProviders.ready(GenRouter.ST, p, GenRouter.hasCreds()) ? "" : " (needs setup)"); if (p.id.equals(act)) sel = i + 1; }
        new AlertDialog.Builder(this, R.style.SevzDialog).setTitle(k == MediaProviders.Kind.PICTURE ? "Picture provider" : k == MediaProviders.Kind.EDIT ? "Photo edit provider" : "Video provider")
                .setSingleChoiceItems(names, sel, (d, w) -> { MediaProviders.setActive(GenRouter.ST, k, w == 0 ? MediaProviders.CORE : ps.get(w - 1).id); d.dismiss(); build(); })
                .setNegativeButton("Cancel", null).show();
    }

    private void customDialog(final MediaProviders.Provider cp) {
        final LinearLayout box = formBox();
        final EditText name = field(box, "Provider name", cp == null ? "" : cp.name, false);
        final EditText url = field(box, "Endpoint URL (https://…, or http://127.0.0.1:port)", cp == null ? "" : cp.endpoint, false);
        final EditText key = field(box, cp != null && MediaProviders.hasKey(GenRouter.ST, cp.id) ? "API key (saved " + MediaProviders.maskedKey(GenRouter.ST, GenRouter.CR, cp.id) + "; empty = keep)" : "API key (optional)", "", true);
        final EditText mod = field(box, "Model name (optional)", cp == null ? "" : cp.model, false);
        final android.widget.CheckBox pic = check(box, "Pictures", cp == null || cp.picture), ed = check(box, "Photo edits", cp != null && cp.edit), vid = check(box, "Videos", cp != null && cp.video);
        AlertDialog.Builder b = new AlertDialog.Builder(this, R.style.SevzDialog).setTitle(cp == null ? "Add custom provider" : "Edit " + cp.name).setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    try {
                        String k = key.getText().toString().trim();
                        MediaProviders.saveCustom(GenRouter.ST, GenRouter.CR, cp == null ? null : cp.id, name.getText().toString(), pic.isChecked(), ed.isChecked(), vid.isChecked(), url.getText().toString(), k.isEmpty() ? null : k, mod.getText().toString());
                        Ui.toast(this, "Saved"); build();
                    } catch (Exception ex) { info("Couldn't save", ex.getMessage()); }
                }).setNegativeButton("Cancel", null);
        if (cp != null) b.setNeutralButton("Delete", (d, w) -> new AlertDialog.Builder(this, R.style.SevzDialog).setTitle("Delete " + cp.name + "?").setMessage("Removes this provider and its saved key from this tablet.")
                .setPositiveButton("Delete", (d2, w2) -> { MediaProviders.deleteCustom(GenRouter.ST, cp.id); Ui.toast(this, "Deleted " + cp.name); build(); }).setNegativeButton("Cancel", null).show());
        b.show();
    }

    void info(String title, String msg) { new AlertDialog.Builder(this, R.style.SevzDialog).setTitle(title).setMessage(msg).setPositiveButton("OK", null).show(); }

    static String pauseText(long ms) { return String.format(java.util.Locale.US, "Wait before answering: %.1f s of silence (1.5–5 s). Sevz never answers while you're still talking; raise this if it cuts you off.", ms / 1000.0); }

    @Override protected void onPause() { visible = false; if (kit != null) kit.sky.setAnimating(false); super.onPause(); }

    private void build() {
        if (kit != null) keepScroll = kit.scroll.getScrollY();
        kit = new Kit(this, "Settings", this::finish);
        kit.addSearch();   // v0.1.21
        final MainActivity m = MainActivity.inst;

        // ---------------- v0.1.33: Brain (frontier cloud intelligence, zero setup) ----------------
        LinearLayout brain = kit.section("Brain", "🧠");
        String curBrain = SourceCloudBridge.selected();
        kit.note(brain, "Connected automatically through the Source Cloud AI Bridge. No key to paste, nothing to switch on. "
                + "Now answering: " + SourceCloudBridge.label(curBrain) + ". If the cloud can't be reached, or Private mode is on, Sevz core on this tablet answers instead.");
        for (final String id : SourceCloudBridge.IDS) {
            String desc = SourceCloudBridge.CORE.equals(id) ? "On this tablet in Termux. Works with no internet."
                    : SourceCloudBridge.isFrontierModel(id) ? "Frontier Grok-family intelligence, streamed live from the Source Cloud."
                    : "Streamed live from the Source Cloud through OpenRouter.";
            kit.choice(brain, SourceCloudBridge.label(id), desc, id.equals(curBrain), () -> { SourceCloudBridge.select(id); build(); });
        }
        kit.row(brain, "Think Mode (automatic)", "Always on. Sevz reasons step by step on complex questions, decisions, plans and tradeoffs, then gives you the clear answer. Nothing to turn on.", null);
        kit.row(brain, "Conversation memory", "Every turn carries your recent conversation and what Sevz remembers about you, so it follows on from earlier messages and applies your corrections.", null);

        // ---------------- Voice ----------------
        LinearLayout voice = kit.section("Voice", "🔊");
        kit.toggle(voice, "Speak replies out loud", "Sevz reads every answer aloud.", S.p().getBoolean("speakReplies", true),
                on -> S.p().edit().putBoolean("speakReplies", on).apply());
        String p = Speaker.preset();
        kit.choice(voice, "Soft Low", "Default. Gentle and low, with its own pitch and rate below.", Speaker.SOFT.equals(p), () -> pickPreset(Speaker.SOFT));
        kit.choice(voice, "Southern Gentleman", "Male voice.", Speaker.GENT.equals(p), () -> pickPreset(Speaker.GENT));
        kit.choice(voice, "Southern Lady", "Female voice, warm (pitch 0.98, rate 0.95).", Speaker.LADY.equals(p), () -> pickPreset(Speaker.LADY));
        if (!Speaker.SOFT.equals(p) && !Speaker.GENT.equals(p) && !Speaker.LADY.equals(p))
            kit.choice(voice, "Custom voice", S.p().getString("customVoice", "Picked from all voices"), true, () -> {});
        if (Speaker.SOFT.equals(p)) {
            voiceSlider(voice, "Pitch", "Soft Low pitch. 1.00 is the engine's normal voice (0.80 is the lowest that still sounds natural).", "voicePitch", VoiceText.SOFT_PITCH);
            voiceSlider(voice, "Rate", "Soft Low speed. 1.00 is the engine's normal speed.", "voiceRate", VoiceText.SOFT_RATE);
        }
        // v0.1.24: Source Voice, the shared human-sounding neural voice (Kokoro-82M in Termux, same for Great Source AI and SourceBots)
        kit.toggle(voice, "Real-person neural voice (Source Voice)", "Uses the free Kokoro-82M voice running in Termux on this tablet (127.0.0.1:8096). If it isn't running, Sevz uses Android's voice by itself.",
                S.p().getBoolean("neuralVoice", true), on -> { S.p().edit().putBoolean("neuralVoice", on).apply(); SourceVoice.forget(); });
        kit.action(voice, "Set up Source Voice in Termux", "Saves source_voice.py to Downloads and copies the one Termux line to the clipboard.", "⬇", this::saveSourceVoice);
        kit.action(voice, "Source Voice status", "Checks whether the neural voice is answering.", null, () -> new Thread(() -> {
            SourceVoice.forget(); boolean up = SourceVoice.available();
            runOnUiThread(() -> info("Source Voice", up ? "Running: " + SourceVoice.engine() + " voice on 127.0.0.1:" + SourceVoice.port + ". Sevz speaks with it now (voice " + S.p().getString("neuralVoiceId", SourceVoice.voiceFor(Speaker.preset())) + ")."
                    : "Not running. Sevz is using Android's voice. Tap \"Set up Source Voice in Termux\", then paste the copied line in Termux."));
        }).start());
        if (m != null) {
            kit.action(voice, "All voices on this tablet", "In use now: " + m.speaker().chosenVoiceName(), null, () -> pickVoice(m));
            kit.action(voice, "Preview", "Hear how Sevz sounds now.", "▶", () -> m.speaker().speak("Good evening, Kate. Everything is in order, and I'm right here when you need me."));
        }
        kit.action(voice, "More voice options", "ElevenLabs voices and the full voice list are in the Command Center.", null, () -> Fx.start(this, new Intent(this, CommandCenterActivity.class)));

        // ---------------- Microphone ----------------
        LinearLayout mic = kit.section("Microphone", "🎤");
        kit.toggle(mic, "Mute my microphone", "Sevz stops hearing you, including hands-off listening, until you turn this off or tap Unmute on the main screen.",
                S.p().getBoolean("micMuted", false), on -> MainActivity.setMicMuted(this, on));
        final android.widget.SeekBar pause = kit.slider(mic, "Wait before answering", "Seconds of silence before Sevz answers (1.5 to 5). Raise it if Sevz cuts you off.",
                secs(S.pauseMs()), 35, (int) ((S.pauseMs() - 1500) / 100), (pr, user) -> {});
        pause.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar b, int pr, boolean user) { int ms = 1500 + pr * 100; Kit.sliderValue(b, secs(ms)); if (user) S.p().edit().putInt("pauseMs", ms).apply(); }
            public void onStartTrackingTouch(android.widget.SeekBar b) {}
            public void onStopTrackingTouch(android.widget.SeekBar b) {}
        });
        kit.toggle(mic, "Faster answers", "Uses a 1.5 second pause instead of 2.5. Answers sooner but may cut you off mid-sentence.", S.pauseMs() <= 1500,
                on -> { S.p().edit().putInt("pauseMs", on ? 1500 : 2500).apply(); build(); });
        kit.toggle(mic, "Keep listening in other apps", "Say \"Sevz …\" while using any app. Shows a \"Sevz is listening\" notification with Stop and Mute. Uses more battery.",
                ListenService.wanted(), on -> {
                    if (on && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 8); build(); return; }
                    S.p().edit().putBoolean("keepListening", on).apply();
                    if (on) ListenService.startFromUi(this); else ListenService.stop(this);
                });
        kit.note(mic, "Android only lets Sevz turn the microphone on while Sevz is open on screen, so after a restart, an update, or if Android stops it, Sevz shows a \"Tap to resume Sevz listening\" notification: tap it once. Speech is turned into text by your tablet's speech service.");
        perm(mic, "Appear on top", "Lets Sevz open apps for you and show its little orb while you're in other apps.", Settings.canDrawOverlays(this),
                () -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));

        // ---------------- Appearance ----------------
        LinearLayout look = kit.section("Appearance", "🌗");
        boolean night = "night".equals(S.p().getString("theme", "light"));
        kit.choice(look, "Light", "Bright day sky with a pulsing sun.", !night, () -> applyTheme(false));
        kit.choice(look, "Dark", "Night sky with a shimmering moon and twinkling stars.", night, () -> applyTheme(true));
        kit.toggle(look, "Moving background", "Sun, moon, stars and shapes move gently. Turn off for a still picture. (Off by itself when Android's Remove animations is on.)",
                S.p().getBoolean("bgAnim", true), on -> { S.p().edit().putBoolean("bgAnim", on).apply(); kit.sky.invalidate(); });
        kit.toggle(look, "Sacred geometry shapes", "Flower of Life, Metatron's Cube, Seed of Life and hexagrams in soft gold behind everything.",
                S.p().getBoolean("geoShapes", true), on -> { S.p().edit().putBoolean("geoShapes", on).apply(); build(); });
        kit.toggle(look, "Room picture behind Sev", "Adds the 0.1.3 room picture faintly behind the sky.",
                S.p().getBoolean("roomBg", false), on -> { S.p().edit().putBoolean("roomBg", on).apply(); build(); });

        // ---------------- Library and pictures ----------------
        LinearLayout lib = kit.section("Library and pictures", "🖼");
        kit.action(lib, "Open Library", "Saved photos, recent photos, videos and chats. Each can be opened, saved or deleted.", null, () -> Fx.start(this, new Intent(this, LibraryActivity.class)));
        kit.toggle(lib, "Show new pictures on Sev's screen", "When Sev draws something, the picture appears right in the app. Tap it for full screen.",
                S.p().getBoolean("picInline", true), on -> S.p().edit().putBoolean("picInline", on).apply());
        kit.toggle(lib, "Save new pictures to Gallery automatically", "Off: tap Save to Gallery on each picture. On: every new picture goes into Pictures/Sev by itself.",
                S.p().getBoolean("picAutoSave", false), on -> S.p().edit().putBoolean("picAutoSave", on).apply());
        kit.toggle(lib, "Keep my chats in the Library", "Saves each conversation on this tablet only, so you can read it again later. Nothing is sent anywhere.",
                S.p().getBoolean("saveChats", true), on -> S.p().edit().putBoolean("saveChats", on).apply());
        kit.note(lib, MediaSaver.supported() ? "Saved pictures go to Pictures/Sev, so the Gallery and My Files show them right away." : "Saving to the Gallery needs Android 10 or newer.");

        // ---------------- Core connection ----------------
        LinearLayout core = kit.section("Core connection", "⚡");
        final LinearLayout status = kit.action(core, "Sevz core in Termux", "Checking…", "Check", null);
        status.setOnClickListener(v -> checkCore(status));
        checkCore(status);
        final LinearLayout[] openRow = new LinearLayout[1];
        openRow[0] = kit.action(core, "Open Termux", "Copies the start command, then opens Termux. Paste it there and press Enter.", "Open", () -> TermuxLauncher.open(this, openRow[0]));   // v0.1.9
        kit.action(core, "Copy the start command", "sh ~/sev/sev-start   (paste it in Termux to start Sev)", "Copy", () -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Sev start", "sh ~/sev/sev-start"));
            Ui.toast(this, "Copied: sh ~/sev/sev-start");
        });
        kit.toggle(core, "Private mode", "Blocks ALL internet. Sevz core in Termux on this tablet still answers. Not needed for acting on the tablet.",
                S.privateMode(), on -> S.p().edit().putBoolean("privateMode", on).apply());
        java.util.List<String> blocks = NetPolicy.recentBlocks();
        kit.note(core, "Chats go only to Sevz core at 127.0.0.1 on this tablet (ws port 8080; pictures from Sev's screen on port 8090)"
                + (S.p().getString("elevenKey", "").isEmpty() ? "" : ", plus api.elevenlabs.io (your ElevenLabs key is set)")
                + ". Everything else is refused before connecting. No analytics, no crash reporting, no cloud backup. Nothing you say is sent to any online model.\n"
                + (blocks.isEmpty() ? "Blocked attempts this session: none." : "Blocked this session: " + android.text.TextUtils.join(", ", blocks)));
        if (S.on(S.V_ROUTER)) routerSection(core);

        // ---------------- v0.1.27 suite (live screens) ----------------
        LinearLayout suite = kit.section("Suite & device", "◆");
        kit.action(suite, "Command Center (live)", "SourceBots on 127.0.0.1:" + CommandCenterClient.SOURCEBOTS_PORT + ", Great Source AI and worker bots: status, transcripts, prompts, confirmed delete.", null, () -> Fx.start(this, new Intent(this, BotsHubActivity.class)));
        kit.action(suite, "Live voice", "Word-by-word transcript, 700 / 1200 ms turn timing, 200 ms barge-in. Offline speech only.", null, () -> Fx.start(this, new Intent(this, LiveVoiceActivity.class)));
        kit.action(suite, "Smart home & connectors", "Google Home (Device Access) and Google Drive with real Google sign-in. Shows Not linked until you sign in.", null, () -> Fx.start(this, new Intent(this, ConnectorsActivity.class)));
        kit.action(suite, "Device control", (DeviceAccessActivity.granted(this) ? "Secure settings granted. " : "Needs the one-time ADB grant. ") + "Live readback of system settings.", null, () -> Fx.start(this, new Intent(this, DeviceAccessActivity.class)));
        kit.action(suite, "Offline voice & first-run setup", "State: " + HydrationRunner.state() + ". Unpacks and SHA-256-checks the bundled offline speech model (" + AsrPhrases.MODEL_ID + ").", null, () -> HydrationRunner.start(this, (st, d) -> Ui.toast(this, d)));
        kit.action(suite, "Check for Sevz update", "This is " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + "). Checks GitHub, verifies SHA-256 and the Sevz signing key, then Android asks you to confirm the install.", null, () -> SelfUpdateRunner.checkAndInstall(this));
        kit.action(suite, "Lock now", "Ends this session. 0110 is asked again before anything else, and every suite token is revoked.", null, () -> { EcosystemAuthBroker.lockAndRevoke(); finish(); });

        // ---------------- Command Center ----------------
        LinearLayout cc = kit.section("About me and Command Center", "✦");
        String about = CC.aboutMe();
        kit.action(cc, "About me, how to respond, rules", about.length() > 90 ? about.substring(0, 90) + "…" : about, null, () -> Fx.start(this, new Intent(this, CommandCenterActivity.class)));
        kit.action(cc, "Command Center", "Jobs, approval code, trusted actions, voices and the sent log.", null, () -> Fx.start(this, new Intent(this, CommandCenterActivity.class)));
        kit.action(cc, "🧠 Memory", MemoryStore.all().size() + " things Sev remembers about you. View, edit or delete them.", null, () -> Fx.start(this, new Intent(this, MemoryActivity.class)));   // v0.1.12
        jobsSection();
        if (S.on(S.V_VAULT)) kit.action(cc, "🔐 Vault", "Your saved logins, encrypted on this tablet.", null, () -> startActivity(new Intent(this, VaultActivity.class)));

        // ---------------- Permissions ----------------
        LinearLayout perms = kit.section("Permissions", "✓");
        kit.note(perms, "Grant these once. Each row opens the right Android screen.");
        perm(perms, "All files access", "Read, search and organize your files.", FileTools.hasAccess(), () -> {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName()));
            try { startActivity(i); } catch (Exception e) { startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
        });
        perm(perms, "Microphone", "Hands-free conversation.", granted(this, Manifest.permission.RECORD_AUDIO), () -> requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1));
        perm(perms, "Contacts", "Find people to text, email or call.", granted(this, Manifest.permission.READ_CONTACTS), () -> requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 2));
        if (Build.VERSION.SDK_INT >= 33) perm(perms, "Notifications", "Reminders.", granted(this, "android.permission.POST_NOTIFICATIONS"), () -> requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 3));
        if (S.on(S.V_SMS_EMAIL)) perm(perms, "Send SMS directly", "Optional. Otherwise Sevz opens Messages and presses Send with hands.", granted(this, Manifest.permission.SEND_SMS), () -> requestPermissions(new String[]{Manifest.permission.SEND_SMS}, 4));
        if (Build.VERSION.SDK_INT >= 31) {
            AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
            perm(perms, "Exact reminders", "Optional. On time to the minute.", am.canScheduleExactAlarms(), () -> startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName()))));
        }
        perm(perms, "Notification access", "Optional. Read recent notifications.", notifAccess(this), () -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        if (S.on(S.V_HANDS)) perm(perms, "Sevz hands (accessibility)", "Optional, off by default. Tap, type and scroll in other apps.", HandsService.on(), () -> new AlertDialog.Builder(this, R.style.SevzDialog)
                .setTitle("Turn on Sevz hands?")
                .setMessage("Sevz hands lets Sevz read the screen and tap, type and scroll in other apps, only when you ask it to. Anything that pays, sends, deletes or submits still asks you first. You can stop it anytime with the big red STOP button, or turn it off here.\n\nOn the next screen: Installed apps (or Downloaded apps) → Sevz hands → On. On Android 13+ you may first need: App info → ⋮ → Allow restricted settings.")
                .setPositiveButton("Open Accessibility", (d, w) -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))).setNegativeButton("Not now", null).show());
        android.os.PowerManager pmg = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        perm(perms, "Battery: Unrestricted", "So Samsung doesn't stop Sevz listening.", pmg.isIgnoringBatteryOptimizations(getPackageName()),
                () -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));

        // ---------------- Widgets ----------------
        LinearLayout wid = kit.section("Widgets and shortcuts", "▦");
        if (Build.VERSION.SDK_INT >= 26) {
            android.appwidget.AppWidgetManager wm = getSystemService(android.appwidget.AppWidgetManager.class);
            if (wm != null && wm.isRequestPinAppWidgetSupported()) {
                kit.action(wid, "Add the Sevz widget", "Status, Talk and Mute on your Home screen.", "Add", () -> wm.requestPinAppWidget(new ComponentName(this, SevzWidget.class), null, null));
                kit.action(wid, "Add the one-tap Talk widget", "Opens Sevz and starts listening.", "Add", () -> wm.requestPinAppWidget(new ComponentName(this, TalkWidget.class), null, null));
            }
        }
        kit.note(wid, "Quick Settings: swipe down twice → ✏ edit → drag the \"Sevz\" tile in to turn listening on or off.\n"
                + "Samsung checklist: (1) App info → Battery → Unrestricted. (2) Settings → Battery → Background usage limits → Never sleeping apps → add Source AI Sevz. Listening only starts while Sevz is open on screen (Android rule): open Sevz once after a restart.");

        // ---------------- Optional, off-by-default features (shown only when switched on) ----------------
        if (S.on(S.V_SEND_INAPP)) {
            LinearLayout snd = kit.section("Sending", "✉");
            kit.toggle(snd, "Auto-send for trusted recipients", "ON: the first message to a new recipient needs your approval code once; after that, sends go out after a 5-second \"Sending… Cancel\" banner. OFF: you tap Send every time.",
                    CC.autoSend(), on -> S.p().edit().putBoolean("autoSend", on).apply());
        }
        if (S.on(S.V_PAY)) {
            LinearLayout pay = kit.section("Payments", "$");
            kit.action(pay, "Daily spending cap", String.format(Locale.US, "Spent through Sevz today: $%.2f. A new payee, store, bill or higher amount always needs your approval code.", Approvals.spentToday()),
                    String.format(Locale.US, "$%.2f%s", S.dailyCap(), S.dailyCap() <= 0 ? " (always ask)" : ""), () -> {
                final EditText e = new EditText(this); e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL); e.setText(String.valueOf(S.dailyCap()));
                new AlertDialog.Builder(this, R.style.SevzDialog).setTitle("Daily spending cap ($)").setMessage("$0 = every payment needs your tap (or your code the first time). Above $0: trusted payments within today's cap get a 5-second Cancel window instead of a tap.")
                        .setView(e).setPositiveButton("Save", (d, w) -> { try { S.p().edit().putFloat("dailyCap", Math.max(0, Float.parseFloat(e.getText().toString()))).apply(); } catch (Exception ignored) {} build(); }).setNegativeButton("Cancel", null).show();
            });
        }
        if (S.on(S.V_OTP)) {
            LinearLayout otp = kit.section("2FA codes", "#");
            kit.toggle(otp, "Fill 2FA codes from notifications", "Off by default (needs notification access). The code is typed locally; never shown, spoken or sent to the model.",
                    S.otpFromNotifs(), on -> S.p().edit().putBoolean("otpFromNotifs", on).apply());
        }
        // ---------------- v0.1.24: online pictures, photo edits and video (provider picker) ----------------
        {
            LinearLayout adp = kit.section("Online pictures, edits and video", "🖼");
            kit.toggle(adp, "Online pictures, edits and video", "OFF: all picture and video requests go to Sev core on this tablet. ON: they go to the provider you pick below. Keys are encrypted on this tablet, never logged, never sent to Sev core. Minors, real people and deepfakes are always refused, with every provider.",
                    GenRouter.switchOn(), on -> {
                        S.p().edit().putBoolean(GenRouter.PREF_ON, on).apply();
                        build();
                    });
            if (GenRouter.switchOn()) {
                for (final MediaProviders.Kind k : MediaProviders.Kind.values()) {
                    MediaProviders.Provider act = MediaProviders.active(GenRouter.ST, k);
                    String label = k == MediaProviders.Kind.PICTURE ? "Picture provider" : k == MediaProviders.Kind.EDIT ? "Photo edit provider" : "Video provider";
                    String now = act == null ? "Sev core on this tablet" : act.name + (MediaProviders.ready(GenRouter.ST, act, GenRouter.hasCreds()) ? "" : " (needs setup)");
                    kit.action(adp, label, now, "Pick", () -> pickProvider(k));
                }
                kit.action(adp, "Cloudflare Account ID", GenRouter.masked(GenRouter.PREF_ACCT), "Set", () -> {
                    final EditText e = new EditText(this); e.setHint("32 hex characters"); e.setSingleLine(true); e.setTextColor(0xFFF5EBD7); e.setHintTextColor(0x99F5EBD7);
                    new AlertDialog.Builder(this, R.style.SevzDialog).setTitle("Cloudflare Account ID").setMessage("Find it on the Cloudflare dashboard (Workers AI → Use REST API → Account ID). It's 32 hex characters.").setView(e)
                            .setPositiveButton("Save", (d, w) -> {
                                try { GenRouter.saveCreds(e.getText().toString(), Vault.dec(S.p().getString(GenRouter.PREF_TOKEN, ""))); Ui.toast(this, "Saved"); build(); }
                                catch (Exception ex) { info("Couldn't save", ex.getMessage()); }
                            }).setNegativeButton("Cancel", null).show();
                });
                kit.action(adp, "Cloudflare API Token", GenRouter.masked(GenRouter.PREF_TOKEN), "Set", () -> {
                    final EditText e = new EditText(this); e.setHint("API token with Workers AI permission"); e.setSingleLine(true); e.setTextColor(0xFFF5EBD7); e.setHintTextColor(0x99F5EBD7);
                    new AlertDialog.Builder(this, R.style.SevzDialog).setTitle("Cloudflare API Token").setMessage("Create a token at Cloudflare dashboard → My Profile → API Tokens → Create Token → Workers AI → Edit. Paste it here.").setView(e)
                            .setPositiveButton("Save", (d, w) -> {
                                try { GenRouter.saveCreds(Vault.dec(S.p().getString(GenRouter.PREF_ACCT, "")), e.getText().toString()); Ui.toast(this, "Saved"); build(); }
                                catch (Exception ex) { info("Couldn't save", ex.getMessage()); }
                            }).setNegativeButton("Cancel", null).show();
                });
                kit.action(adp, "Clear credentials", "Removes the saved Account ID and API token.", "Clear", () -> new AlertDialog.Builder(this, R.style.SevzDialog)
                        .setTitle("Clear Cloudflare credentials?")
                        .setMessage("This will remove the saved Cloudflare Account ID and API token. Online picture, edit and video features will stop working until you set them again.")
                        .setPositiveButton("Clear", (d, w) -> { GenRouter.clearCreds(); Ui.toast(this, "Cleared"); build(); })
                        .setNegativeButton("Cancel", null).show());
                kit.action(adp, "Hugging Face token", MediaProviders.maskedKey(GenRouter.ST, GenRouter.CR, MediaProviders.HF) + " · model " + MediaProviders.find(GenRouter.ST, MediaProviders.HF).model, "Set", () -> {
                    final LinearLayout box = formBox();
                    final EditText tok = field(box, "hf_… token (free at huggingface.co → Settings → Access Tokens)", "", true);
                    final EditText mod = field(box, "Model (default " + MediaProviders.HF_DEFAULT_MODEL + ")", MediaProviders.find(GenRouter.ST, MediaProviders.HF).model, false);
                    new AlertDialog.Builder(this, R.style.SevzDialog).setTitle("Hugging Face").setView(box)
                            .setPositiveButton("Save", (d, w) -> {
                                try {
                                    if (!tok.getText().toString().trim().isEmpty()) MediaProviders.setKey(GenRouter.ST, GenRouter.CR, MediaProviders.HF, tok.getText().toString());
                                    String hm = mod.getText().toString().trim(); GenRouter.ST.put(MediaProviders.K_HF_MODEL, hm.isEmpty() ? MediaProviders.HF_DEFAULT_MODEL : hm);
                                    Ui.toast(this, "Saved"); build();
                                } catch (Exception ex) { info("Couldn't save", ex.getMessage()); }
                            }).setNegativeButton("Cancel", null).show();
                });
                MediaProviders.Provider loc = MediaProviders.find(GenRouter.ST, MediaProviders.LOCAL);
                kit.action(adp, "Local Termux / OpenAI-compatible", loc.endpoint + (loc.model.isEmpty() ? "" : " · " + loc.model) + " · " + MediaProviders.maskedKey(GenRouter.ST, GenRouter.CR, MediaProviders.LOCAL), "Set", () -> {
                    final LinearLayout box = formBox();
                    final EditText url = field(box, "Endpoint, e.g. http://127.0.0.1:7860 (adds /v1/images/generations)", loc.endpoint, false);
                    final EditText mod = field(box, "Model (optional)", loc.model, false);
                    final EditText key = field(box, "API key (optional; leave empty to keep)", "", true);
                    new AlertDialog.Builder(this, R.style.SevzDialog).setTitle("Local / OpenAI-compatible").setView(box)
                            .setPositiveButton("Save", (d, w) -> {
                                String why = MediaProviders.endpointProblem(url.getText().toString());
                                if (why != null) { info("Couldn't save", why); return; }
                                try {
                                    GenRouter.ST.put(MediaProviders.K_LOCAL_URL, url.getText().toString().trim()); GenRouter.ST.put(MediaProviders.K_LOCAL_MODEL, mod.getText().toString().trim());
                                    if (!key.getText().toString().trim().isEmpty()) MediaProviders.setKey(GenRouter.ST, GenRouter.CR, MediaProviders.LOCAL, key.getText().toString());
                                    Ui.toast(this, "Saved"); build();
                                } catch (Exception ex) { info("Couldn't save", ex.getMessage()); }
                            }).setNegativeButton("Cancel", null).show();
                });
                for (final MediaProviders.Provider cp : MediaProviders.customs(GenRouter.ST))
                    kit.action(adp, "★ " + cp.name, cp.caps() + " · " + MediaProviders.host(cp.endpoint) + (cp.model.isEmpty() ? "" : " · " + cp.model) + " · " + MediaProviders.maskedKey(GenRouter.ST, GenRouter.CR, cp.id), "Edit", () -> customDialog(cp));
                kit.action(adp, "Add custom provider", "Your own picture, photo edit or video service: name, endpoint (https, or http on 127.0.0.1), optional API key and model.", "+", () -> customDialog(null));
                kit.note(adp, "Pollinations needs no key. Picture requests (\"draw…\", \"generate a picture of…\"), photo edits (\"edit this picture to…\", uses the picture on Sev's screen) and videos (\"make a video of…\") go to the provider picked above; chat still goes to Sev core. OpenAI-compatible providers get /v1/images/generations, /v1/images/edits or /v1/videos.");
            }
        }

        // ---------------- Advanced ----------------
        LinearLayout adv = kit.section("Advanced", "⚙");
        kit.note(adv, "Model lists from older versions, kept as they were. They are not used now: every chat goes to Sevz core in Termux on this tablet.");
        modelPicker(adv, "Chat model", "model", null);
        modelPicker(adv, "Video model", "modelVideo", "video generation is not connected yet");
        modelPicker(adv, "Pictures model", "modelPictures", "picture generation here is not connected; Sev core draws pictures");
        kit.action(adv, "＋ Add a model", null, null, this::addModelDialog);
        kit.action(adv, "－ Delete a model", null, null, this::deleteModelDialog);

        // ---------------- About ----------------
        LinearLayout ab = kit.section("About", "ⓘ");
        kit.row(ab, "Source AI Sevz " + BuildConfig.VERSION_NAME, "Build " + BuildConfig.VERSION_CODE + ". Separate from Great Source AI.", null);
        if (!BuildConfig.TEST_HOOKS) kit.note(ab, "Not in this version yet: Sevz hands (operating other apps), the login vault, sending messages, payments with your approval code, Jobs, 2FA codes, router access and ElevenLabs voices are built but not verified, so they're off. Sevz can still open a text or email draft for you to send.");

        applyPages();   // v0.1.33: directory of items -> dedicated sub-pages with Back
        final int y = keepScroll;
        if (y > 0 && settingsPage == null) kit.scroll.post(() -> kit.scroll.scrollTo(0, y));
    }

    /** v0.1.33: turns the built settings list into a directory; each item opens its own sub-page with a Back button. */
    private void applyPages() {
        final java.util.List<SettingsNavigator.Item> items = SettingsNavigator.collect(kit.body);
        SettingsNavigator.Item open = settingsPage == null ? null : SettingsNavigator.find(items, settingsPage);
        if (settingsPage != null && open == null) settingsPage = null;
        final Button back = SettingsNavigator.headerBack(this);
        if (open == null) {
            // directory
            View search = kit.body.getChildCount() > 0 && kit.body.getChildAt(0) instanceof android.widget.EditText ? kit.body.getChildAt(0) : null;
            kit.body.removeAllViews();
            if (kit.nav != null) kit.nav.removeAllViews();
            if (search != null) kit.body.addView(search);
            if (back != null) back.setOnClickListener(v -> finish());
            String section = null; LinearLayout card = null;
            for (final SettingsNavigator.Item it : items) {
                if (!it.section.equals(section)) { section = it.section; card = kit.section(section, "›"); }
                LinearLayout r = kit.action(card, it.label, summaryOf(it), "›", () -> { settingsPage = it.key; keepScroll = kit.scroll.getScrollY(); build(); kit.scroll.scrollTo(0, 0); });
                r.setContentDescription(it.label + ". Opens its own settings page.");
            }
            if (kit.nav != null) { /* side list rebuilt by section() calls above; old entries were cleared with the kit */ }
        } else {
            View search = kit.body.getChildCount() > 0 && kit.body.getChildAt(0) instanceof android.widget.EditText ? kit.body.getChildAt(0) : null;
            ((ViewGroup) open.row.getParent()).removeView(open.row);
            for (View n : open.notes) if (n.getParent() instanceof ViewGroup) ((ViewGroup) n.getParent()).removeView(n);
            kit.body.removeAllViews();
            if (back != null) back.setOnClickListener(v -> { settingsPage = null; build(); });
            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(android.view.Gravity.CENTER_VERTICAL);
            Button b = new Button(this);
            b.setText("‹ Back to Settings"); b.setAllCaps(false); b.setTextSize(16);
            b.setContentDescription("Back to Settings");
            AppleStyle.bg(b, AppleStyle.Kind.BUTTON_GOLD); b.setTextColor(Color.BLACK);
            b.setMinHeight(kit.dpI(48));
            b.setOnClickListener(v -> { settingsPage = null; build(); });
            top.addView(b);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2); tlp.setMargins(kit.dpI(4), kit.dpI(8), 0, kit.dpI(4));
            kit.body.addView(top, tlp);
            LinearLayout card = kit.section(open.section + "  ›  " + open.label, "");
            card.addView(open.row, new LinearLayout.LayoutParams(-1, -2));
            for (View n : open.notes) card.addView(n, new LinearLayout.LayoutParams(-1, -2));
            if (open.row.getChildCount() > 1 && open.row.getChildAt(1) instanceof android.widget.Switch) {
                kit.note(card, "Tap the switch to turn this on or off. Your choice is saved right away.");
            }
            kit.scroll.scrollTo(0, 0);
        }
    }

    private String summaryOf(SettingsNavigator.Item it) {
        TextView d = kit.desc(it.row);
        String s = d == null ? "" : d.getText().toString();
        if (it.row.getChildCount() > 1 && it.row.getChildAt(1) instanceof android.widget.Switch)
            s = (((android.widget.Switch) it.row.getChildAt(1)).isChecked() ? "On" : "Off") + (s.isEmpty() ? "" : " · " + s);
        return s.length() > 110 ? s.substring(0, 110) + "…" : s;
    }

    static String secs(long ms) { return String.format(Locale.US, "%.1f s", ms / 1000.0); }

    private void applyTheme(boolean night) {
        S.p().edit().putString("theme", night ? "night" : "light").apply();
        MainActivity a = MainActivity.inst;
        if (a != null) a.recreate();
        build();
        Kit.announce(kit.body, night ? "Dark theme on" : "Light theme on");
    }

    private void pickPreset(String p) {
        MainActivity.setVoicePreset(p);
        S.p().edit().putString("voicePreset", p).apply();
        build();
        Kit.announce(kit.body, Speaker.presetName(p) + " voice selected");
    }

    private void voiceSlider(LinearLayout card, String label, String desc, String key, float def) {
        final float min = "voicePitch".equals(key) ? VoiceText.MIN_PITCH : 0.50f, max = 1.20f;
        float cur = Math.max(min, Math.min(max, S.p().getFloat(key, def)));
        final android.widget.SeekBar sb = kit.slider(card, label, desc, String.format(Locale.US, "%.2f", cur), Math.round((max - min) * 100), Math.round((cur - min) * 100), (pr, user) -> {});
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar s, int prog, boolean fromUser) {
                float v = min + prog / 100f;
                Kit.sliderValue(s, String.format(Locale.US, "%.2f", v));
                if (fromUser) S.p().edit().putFloat(key, v).apply();
            }
            public void onStartTrackingTouch(android.widget.SeekBar s) {}
            public void onStopTrackingTouch(android.widget.SeekBar s) { MainActivity mm = MainActivity.inst; if (mm != null) mm.speaker().setPreset(Speaker.SOFT); }
        });
    }

    private void pickVoice(MainActivity m) {
        final java.util.List<android.speech.tts.Voice> vs = m.speaker().voices();
        if (vs.isEmpty()) { info("All voices", "No English voices found. Install \"Speech Services by Google\" from the Play Store, then come back."); return; }
        String[] names = new String[vs.size()];
        for (int i = 0; i < vs.size(); i++) {
            android.speech.tts.Voice v = vs.get(i);
            names[i] = v.getName() + "  (" + (v.getQuality() >= android.speech.tts.Voice.QUALITY_VERY_HIGH ? "natural" : v.getQuality() >= android.speech.tts.Voice.QUALITY_HIGH ? "high" : "standard") + ", " + (v.isNetworkConnectionRequired() ? "online" : "offline") + ")";
        }
        new AlertDialog.Builder(this, R.style.SevzDialog).setTitle("All voices").setItems(names, (d, w) -> { m.speaker().setCustomVoice(vs.get(w).getName()); m.speaker().speak("Hello Kate, this is how I sound."); build(); }).show();
    }

    /** Checks Sevz core (bridge, port 8080) and Sev's screen (port 8090) on this tablet, off the main thread. */
    private void checkCore(LinearLayout row) {
        TextView d = kit.desc(row);
        if (d != null) d.setText("Checking…");
        new Thread(() -> {
            boolean bridge = false;
            try (java.net.Socket s = new java.net.Socket()) { s.connect(new java.net.InetSocketAddress(SevzCore.HOST, SevzCore.PORT), 1500); bridge = true; } catch (Exception ignored) {}
            boolean screen = SevScreen.healthy();
            final String msg = bridge && screen ? "✓ Connected: replies (port 8080) and pictures (port 8090)."
                    : bridge ? "Replies work (port 8080), but Sev's screen for pictures (port 8090) isn't answering. In Termux: sh ~/sev/sev-start restart"
                    : "Not running. In Termux run: sh ~/sev/sev-start";
            runOnUiThread(() -> { if (d != null) d.setText(msg); row.setContentDescription("Sevz core in Termux. " + msg + ". Double tap to check again."); Kit.announce(row, msg); });
        }, "sevz-core-check").start();
    }

    /** Router & home network access: OFF by default (only shown when that feature is switched on). */
    private void routerSection(LinearLayout card) {
        kit.toggle(card, "Router & home network access", "OFF = no local addresses at all.", Router.enabled(), on -> {
            S.p().edit().putBoolean("routerAccess", on).apply();
            if (on && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 7);   // Android needs location to read the Wi-Fi name
            build();
        });
        String[] w = Router.currentWifi(this);
        boolean known = !w[0].isEmpty() && !w[0].equals("<unknown ssid>");
        kit.note(card, "When ON, Sevz may open only 192.168.x.x addresses (your router), over plain http, and only while you're on the Wi-Fi you mark as Home. "
                + "Reading router pages is free; any change asks for your approval code every time.\n"
                + "Home Wi-Fi: " + (Router.homeSsid().isEmpty() ? "not marked" : Router.homeSsid() + " (" + Router.homeBssid() + ")")
                + "\nConnected now: " + (known ? w[0] : "unknown (Android needs location permission and location on to show the Wi-Fi name)"));
        if (Router.enabled()) kit.action(card, known ? "Mark \"" + w[0] + "\" as my Home Wi-Fi" : "Mark this Wi-Fi as Home", known ? null : "Grant location first.", null, () -> {
            String[] x = Router.currentWifi(this);
            if (x[0].isEmpty() || x[0].equals("<unknown ssid>") || x[1].isEmpty() || x[1].equals("02:00:00:00:00:00")) {
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 7);
                android.widget.Toast.makeText(this, "Can't read the Wi-Fi name yet. Allow location (and turn location on), then tap again.", android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            S.p().edit().putString("homeSsid", x[0]).putString("homeBssid", x[1]).apply();
            S.t("router: home wifi marked " + x[0]);
            build();
        });
    }

    private void perm(LinearLayout card, String label, String desc, boolean ok, Runnable fix) {
        kit.action(card, label, desc, ok ? "✓ Granted" : "Grant", () -> { if (!ok) fix.run(); });
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) { build(); }

    // ---------------- v0.1.12: jobs from other apps ----------------
    private void jobsSection() {
        LinearLayout j = kit.section("Jobs from other apps", "⇄");
        kit.note(j, "Great Source AI and SourceBots can hand Sev a job. It waits in Sev's box for your Send, unless you allowed that app to start Sev right away. Any other app's text always waits as a draft.");
        for (final String pkg : JobTrust.TRUSTED.keySet()) {
            final String pref = "jobAllow." + pkg;
            kit.toggle(j, "Let " + JobTrust.label(pkg) + " start Sev", S.p().contains(pref) ? "Approval steps (buying, sending, deleting) still ask you." : "Not asked yet: Sevz asks you the first time.",
                    S.p().getBoolean(pref, false), on -> S.p().edit().putBoolean(pref, on).apply());
        }
    }


}
