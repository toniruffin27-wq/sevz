package com.sourceai.sevz;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;

/**
 * 0.1.27 Command Center (live): SourceBots runtime on 127.0.0.1:8097 + Great Source AI + worker bots.
 * Launch apps, list bots idle/busy (internal ids hidden unless asked), read transcripts, delegate prompts,
 * create bots, and delete a bot only after Kate's one explicit "Yes, delete it" (DELETE ...?confirmed=true).
 */
public class BotsHubActivity extends Activity {
    @Override public void finish() { super.finish(); Fx.closed(this); }
    private LinearLayout body, list;
    private boolean showIds;

    /** Loopback-only HTTP; any non-2xx becomes an exception with SourceBots' own error text. */
    static final CommandCenterClient.Transport HTTP = (method, url, bearer, reqBody) -> {
        if (!url.startsWith("http://127.0.0.1:")) throw new IllegalArgumentException("loopback only");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(2500); c.setReadTimeout(15000); c.setRequestMethod(method);
        if (bearer != null) c.setRequestProperty("Authorization", "Bearer " + bearer);
        if (reqBody != null) { c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json; charset=utf-8"); try (OutputStream o = c.getOutputStream()) { o.write(reqBody.getBytes("UTF-8")); } }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String text = ""; if (in != null) { ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) b.write(buf, 0, n); in.close(); text = b.toString("UTF-8"); }
        c.disconnect();
        if (code < 200 || code >= 300) { String m = CommandCenterClient.str(text, "error"); throw new Exception("HTTP " + code + (m == null ? "" : " - " + m)); }
        return text;
    };

    static String token() {
        String legacy = S.p().getString("sourcebotsToken", "");
        if (legacy != null && !legacy.isEmpty() && S.app != null) {
            if (RuntimeTokenStore.save(S.app, legacy)) S.p().edit().remove("sourcebotsToken").apply();
        }
        String enc = S.app == null ? null : RuntimeTokenStore.load(S.app);
        return enc == null ? "" : enc;
    }
    static CommandCenterClient client() { return new CommandCenterClient(HTTP, token()); }

    @Override protected void onCreate(Bundle b) { super.onCreate(b); S.init(this); LuxuryUi.enableHighRefresh(this); }
    @Override protected void onResume() { super.onResume(); build(); LockOverlay.guard(this, this::build); }

    private void bg(Runnable r) { new Thread(r, "cc-hub").start(); }

    private void build() {
        body = LuxuryUi.page(this, "Command Center", "SourceBots · Great Source AI · worker bots", R.drawable.ic_bots);

        LinearLayout apps = LuxuryUi.card(this, body, "Apps");
        LuxuryUi.small(this, apps, "Open either app, or hand Great Source AI a prompt (it opens with your text ready).");
        LinearLayout r = LuxuryUi.row(this, apps);
        LuxuryUi.inRow(this, r, "Open SourceBots", true, v -> open(CommandCenterClient.SOURCEBOTS_PKG, null));
        LuxuryUi.inRow(this, r, "Open Great Source AI", true, v -> open(CommandCenterClient.GREAT_SOURCE_PKG, null));
        LuxuryUi.button(this, apps, "Send a prompt to Great Source AI", false, v -> ask("Prompt for Great Source AI", "", t -> open(CommandCenterClient.GREAT_SOURCE_PKG, t)));

        LinearLayout conn = LuxuryUi.card(this, body, "SourceBots runtime");
        TextView health = LuxuryUi.body(this, conn, "Checking 127.0.0.1:" + CommandCenterClient.SOURCEBOTS_PORT + " …");
        LuxuryUi.small(this, conn, "Runtime token: encrypted at rest with Android Keystore AES-256-GCM. Paste once from SourceBots > Bot runtime.");
        EditText tok = LuxuryUi.field(this, conn, "SourceBots runtime token", token(), true);
        LinearLayout tr = LuxuryUi.row(this, conn);
        LuxuryUi.inRow(this, tr, "Paste", false, v -> { ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE); ClipData cd = cm == null ? null : cm.getPrimaryClip(); if (cd != null && cd.getItemCount() > 0) tok.setText(String.valueOf(cd.getItemAt(0).coerceToText(this)).trim()); });
        LuxuryUi.inRow(this, tr, "Save token", true, v -> { RuntimeTokenStore.save(this, tok.getText().toString().trim()); S.p().edit().remove("sourcebotsToken").apply(); Ui.toast(this, "Saved (Keystore AES-GCM encrypted)"); loadBots(); });
        Switch ids = new Switch(this); ids.setText("Show internal IDs"); ids.setTextColor(0xFFF4E4C1); ids.setChecked(showIds); ids.setPadding(0, LuxuryUi.px(this, 12), 0, 0);
        ids.setOnCheckedChangeListener((x, on) -> { LuxuryUi.tick(x); showIds = on; loadBots(); });
        conn.addView(ids);
        bg(() -> { boolean ok = client().health(); runOnUiThread(() -> health.setText(ok ? "✓ SourceBots runtime is running on 127.0.0.1:" + CommandCenterClient.SOURCEBOTS_PORT + "." : "SourceBots isn't answering on 127.0.0.1:" + CommandCenterClient.SOURCEBOTS_PORT + ". Open SourceBots once so its runtime starts.")); });

        LinearLayout head = LuxuryUi.row(this, body);
        TextView h = LuxuryUi.text(this, null, "Bots", 22, 0xFF2A1A04); AppleStyle.title(h);
        if (LuxuryUi.night()) h.setTextColor(0xFFF3D27A);
        head.addView(h, new LinearLayout.LayoutParams(0, -2, 1));
        LuxuryUi.inRow(this, head, "Refresh", false, v -> loadBots()).setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        LuxuryUi.inRow(this, head, "+ New bot", true, v -> createBot()).setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
        body.addView(list);
        loadBots();
    }

    private void loadBots() {
        if (list == null) return;
        list.removeAllViews();
        if (token().isEmpty()) { LuxuryUi.state(this, list, LuxuryUi.State.EMPTY, "Connect SourceBots", "Paste the runtime token above to see your bots here.", null, null); return; }
        LuxuryUi.state(this, list, LuxuryUi.State.LOADING, "Loading your bots…", null, null, null);
        bg(() -> {
            List<CommandCenterClient.Bot> bots = null; String err = null;
            try { bots = client().listBots(); } catch (Exception e) { err = e.getMessage(); }
            final List<CommandCenterClient.Bot> fb = bots; final String fe = err;
            runOnUiThread(() -> {
                list.removeAllViews();
                if (fe != null) { LuxuryUi.state(this, list, LuxuryUi.State.ERROR, "Couldn't reach SourceBots", fe + (fe.contains("401") ? " The token doesn't match - copy it again from SourceBots." : ""), "Try again", v -> loadBots()); return; }
                if (fb.isEmpty()) { LuxuryUi.state(this, list, LuxuryUi.State.EMPTY, "No bots yet", "Create one with + New bot, or in SourceBots.", "+ New bot", v -> createBot()); return; }
                for (CommandCenterClient.Bot b : fb) botCard(b);
            });
        });
    }

    private void botCard(CommandCenterClient.Bot b) {
        LinearLayout c = LuxuryUi.card(this, list, null);
        LinearLayout top = LuxuryUi.row(this, c);
        TextView n = LuxuryUi.text(this, null, b.name, 19, 0xFFF3D27A); AppleStyle.title(n);
        top.addView(n, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(LuxuryUi.chip(this, b.busy() ? "Busy" : "Idle", b.busy() ? 0xFFE6BE68 : 0x3322C55E, b.busy() ? 0xFF2A1A04 : 0xFFB8F5C8));
        if (!b.description.isEmpty()) LuxuryUi.small(this, c, b.description);
        LuxuryUi.small(this, c, (b.lastActive > 0 ? "Last active " + DateUtils.getRelativeTimeSpanString(b.lastActive) : "Not active yet") + (showIds ? "  ·  id " + b.id : ""));
        LinearLayout r = LuxuryUi.row(this, c);
        LuxuryUi.inRow(this, r, "Transcript", false, v -> showTranscript(b));
        LuxuryUi.inRow(this, r, "Send prompt", true, v -> ask("Prompt for " + b.name, "", t -> bg(() -> { String out; try { client().prompt(b.id, t); out = "Sent to " + b.name + "."; } catch (Exception e) { out = "Couldn't send: " + e.getMessage(); } final String fo = out; runOnUiThread(() -> { Ui.toast(this, fo); loadBots(); }); })));
        LuxuryUi.inRow(this, r, "Delete", false, v -> confirmDelete(b));
    }

    /** Kate's deletion override: one explicit confirmation, never automatic. 0.1.29: tap "Yes, delete it" OR say it
     *  (offline Vosk listens only while this dialog is open; the spoken phrase presses that same button). */
    private final SpokenConfirm spoken = new SpokenConfirm();
    private android.speech.tts.TextToSpeech tts;
    private void say(String s) { if (tts == null) tts = new android.speech.tts.TextToSpeech(getApplicationContext(), st -> { if (st == android.speech.tts.TextToSpeech.SUCCESS) tts.speak(s, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "sevz-hub"); }); else tts.speak(s, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "sevz-hub"); }
    private void confirmDelete(CommandCenterClient.Bot b) {
        boolean voice = SpokenConfirm.canListen(this);
        AlertDialog dlg = new AlertDialog.Builder(this, R.style.SevzDialog)
                .setTitle("Delete " + b.name + "?")
                .setMessage("This removes " + b.name + " from SourceBots for good: registry entry, transcript, memory, attached files, scheduled wakes and live turns. SourceBots writes it to its deletion audit log."
                        + (voice ? "\n\nTap Yes, delete it - or say \"yes, delete it\" (listening offline for 20 seconds)." : "\n\nTap Yes, delete it. (Allow the microphone in Live voice to confirm by voice.)"))
                .setPositiveButton("Yes, delete it", (d, w) -> {
                    spoken.stop();
                    bg(() -> {
                        String out = client().deleteBot(b, true);
                        new DeletionAudit(new java.io.File(getFilesDir(), "deletion_audit.jsonl")).record("bot", b.name, "Kate", true, out);
                        EcosystemBus.get(getApplicationContext()).itemDeleted("bot", b.name);
                        runOnUiThread(() -> { Ui.toast(this, out); say(out); build(); });
                    });
                })
                .setNegativeButton("Keep " + b.name, (d, w) -> { spoken.stop(); new DeletionAudit(new java.io.File(getFilesDir(), "deletion_audit.jsonl")).record("bot", b.name, "Kate", false, "kept"); }).create();
        dlg.setOnDismissListener(d -> spoken.stop());
        dlg.show();
        if (!voice) return;
        say("Delete " + b.name + " for good? Say yes, delete it, or tap the button.");
        spoken.start(this, 20000, new SpokenConfirm.Callback() {
            public void confirmed() { if (dlg.isShowing()) dlg.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); }
            public void heard(String words) { if (dlg.isShowing()) dlg.setTitle("Delete " + b.name + "? · heard: " + words); }
            public void stopped(String why) { if (dlg.isShowing()) dlg.setTitle("Delete " + b.name + "?"); }
        });
    }
    @Override protected void onPause() { super.onPause(); spoken.stop(); }
    @Override protected void onDestroy() { spoken.stop(); if (tts != null) tts.shutdown(); super.onDestroy(); }

    private void showTranscript(CommandCenterClient.Bot b) {
        bg(() -> {
            String txt;
            try {
                JSONArray turns = new JSONObject(client().transcript(b.id)).optJSONArray("turns");
                StringBuilder s = new StringBuilder();
                if (turns != null) for (int i = 0; i < turns.length(); i++) { JSONObject t = turns.getJSONObject(i); s.append(t.optString("role")).append(t.optString("fromBot").isEmpty() ? "" : " (from " + t.optString("fromBot") + ")").append(":  ").append(t.optString("text")).append("\n\n"); }
                txt = s.length() == 0 ? "No turns yet." : s.toString().trim();
            } catch (Exception e) { txt = "Couldn't load the transcript: " + e.getMessage(); }
            final String ft = txt;
            runOnUiThread(() -> {
                ScrollView sv = new ScrollView(this); TextView tv = new TextView(this); tv.setText(ft); tv.setTextIsSelectable(true); tv.setTextSize(15); tv.setTextColor(0xFFF4E4C1); AppleStyle.body(tv);
                int p = LuxuryUi.px(this, 20); tv.setPadding(p, p, p, p); sv.addView(tv);
                new AlertDialog.Builder(this, R.style.SevzDialog).setTitle(b.name + " - transcript").setView(sv).setPositiveButton("Close", null).show();
            });
        });
    }

    private void createBot() {
        LinearLayout f = new LinearLayout(this); f.setOrientation(LinearLayout.VERTICAL); int p = LuxuryUi.px(this, 20); f.setPadding(p, p / 2, p, 0);
        EditText name = LuxuryUi.field(this, f, "Name, e.g. Avil", "", false), desc = LuxuryUi.field(this, f, "What it does", "", false);
        new AlertDialog.Builder(this, R.style.SevzDialog).setTitle("New bot").setView(f)
                .setPositiveButton("Create", (d, w) -> bg(() -> { String out; try { client().createBot(name.getText().toString().trim(), desc.getText().toString().trim()); out = "Created " + name.getText().toString().trim() + "."; } catch (Exception e) { out = "Couldn't create: " + e.getMessage(); } final String fo = out; runOnUiThread(() -> { Ui.toast(this, fo); loadBots(); }); }))
                .setNegativeButton("Cancel", null).show();
    }

    interface Got { void text(String t); }
    private void ask(String title, String value, Got got) {
        LinearLayout f = new LinearLayout(this); f.setOrientation(LinearLayout.VERTICAL); int p = LuxuryUi.px(this, 20); f.setPadding(p, p / 2, p, 0);
        EditText e = LuxuryUi.field(this, f, "Type the prompt", value, false); e.setMinLines(3); e.setGravity(Gravity.TOP);
        new AlertDialog.Builder(this, R.style.SevzDialog).setTitle(title).setView(f)
                .setPositiveButton("Send", (d, w) -> { String t = e.getText().toString().trim(); if (!t.isEmpty()) got.text(t); })
                .setNegativeButton("Cancel", null).show();
    }

    /** Opens an app by package; with text it hands it over through Android Share (or copies it if the app has no share target). */
    private void open(String pkg, String text) {
        try {
            if (text != null) {
                Intent s = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage(pkg);
                if (s.resolveActivity(getPackageManager()) != null) { startActivity(s); return; }
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE); if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("prompt", text));
                Ui.toast(this, "Prompt copied - paste it in the chat.");
            }
            Intent l = getPackageManager().getLaunchIntentForPackage(pkg);
            if (l == null) { Ui.toast(this, "That app isn't installed on this tablet."); return; }
            startActivity(l);
        } catch (Exception e) { Ui.toast(this, "Couldn't open it: " + e.getMessage()); }
    }
}
