package com.sourceai.sevz;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.speech.tts.Voice;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.LinearLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/** Command Center: how Sevz responds and does jobs. Everything here is injected into every request. */
public class CommandCenterActivity extends Activity {
    @Override public void finish() { super.finish(); Fx.closed(this); }   // v0.1.11: slide out
    private LinearLayout l;
    private EditText about, how, always, never;

    @Override protected void onCreate(Bundle b) { super.onCreate(b); S.init(this); }
    @Override protected void onResume() { super.onResume(); build(); LockOverlay.guard(this, null); }
    @Override protected void onPause() { super.onPause(); saveText(); }

    private void saveText() {
        if (about == null) return;
        S.p().edit().putString("aboutMe", about.getText().toString()).putString("howToRespond", how.getText().toString())
                .putString("rulesAlways", always.getText().toString()).putString("rulesNever", never.getText().toString()).apply();
    }

    private AlertDialog.Builder dlg() { return new AlertDialog.Builder(this, R.style.SevzDialog); }

    private void build() {
        l = Ui.page(this, "Command Center");
        Ui.btn(this, l, "Bots & apps (live): SourceBots, Great Source AI, worker bots", MainActivity.GOLD, v -> Fx.start(this, new Intent(this, BotsHubActivity.class)));
        Ui.btn(this, l, "Smart home & connectors", MainActivity.GOLD, v -> Fx.start(this, new Intent(this, ConnectorsActivity.class)));
        Ui.note(this, l, "Tell Sevz how to respond and how to do your jobs. All of this goes with every request.");

        Ui.h(this, l, "About me");
        about = Ui.field(this, l, "About you", CC.aboutMe(), true, false);
        Ui.h(this, l, "How to respond");
        how = Ui.field(this, l, "Tone, length, style… e.g. \"Short answers unless I ask for detail. Call me Kate.\"", CC.howToRespond(), true, false);
        Ui.h(this, l, "Rules");
        Ui.note(this, l, "Always (one per line). A line naming a recipient and 'send/text/email' lets Sevz auto-send to them without a code.");
        always = Ui.field(this, l, "e.g. Always confirm the total out loud before paying", CC.rulesAlways(), true, false);
        Ui.note(this, l, "Never (one per line)");
        never = Ui.field(this, l, "e.g. Never open my banking app unless I say so", CC.rulesNever(), true, false);
        Ui.btn(this, l, "Save", MainActivity.GOLD, v -> { saveText(); android.widget.Toast.makeText(this, "Saved", android.widget.Toast.LENGTH_SHORT).show(); });

        if (S.on(S.V_JOBS)) {
        // ---- Jobs ----
        Ui.h(this, l, "Jobs (saved recipes)");
        Ui.note(this, l, "Say the trigger phrase (or \"run <job name>\") and Sevz does the steps. Put \"auto-send\" or the recipient in the steps to let that job send without a code.");
        JSONArray jobs = CC.jobs();
        for (int i = 0; i < jobs.length(); i++) {
            final int idx = i;
            JSONObject j = jobs.optJSONObject(i);
            Ui.note(this, l, "• " + j.optString("name") + "  —  trigger: \"" + j.optString("trigger") + "\"\n   " + j.optString("steps"));
            LinearLayout row = new LinearLayout(this);
            row.addView(Ui.btn(this, null, "Run", 0xFF3FE0FF, v -> runJob(j)), new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(Ui.btn(this, null, "Edit", MainActivity.GOLD, v -> editJob(idx)), new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(Ui.btn(this, null, "Remove", MainActivity.PINK, v -> dlg().setTitle("Remove job '" + j.optString("name") + "'?")
                    .setPositiveButton("Remove", (d, w) -> { JSONArray a = CC.jobs(); a.remove(idx); CC.saveJobs(a); build(); }).setNegativeButton("Cancel", null).show()), new LinearLayout.LayoutParams(0, -2, 1));
            l.addView(row);
        }
        Ui.btn(this, l, "+ Add a job", MainActivity.GOLD, v -> editJob(-1));

        }
        if (S.on(S.V_PAY) || S.on(S.V_SEND_INAPP) || S.on(S.V_VAULT)) {
        // ---- Approval code ----
        Ui.h(this, l, "Approval code");
        long lock = Approvals.lockedForMs();
        Ui.note(this, l, (Approvals.hasCode() ? "Set. " : "Not set yet. ") + "One code for everything: the first time Sevz does a distinct action (a new payee, store, bill, a higher amount, a new message recipient, a login) it asks for this code; then that action is Trusted. "
                + "Stored only as a salted PBKDF2 hash. Never sent to the model, logged or spoken. 5 wrong tries lock approvals for 15 minutes."
                + (lock > 0 ? "\nLOCKED for " + ((lock + 59999) / 60000) + " more minute(s)." : ""));
        Ui.btn(this, l, Approvals.hasCode() ? "Change approval code" : "Set approval code", MainActivity.GOLD, v -> setCode());

        // ---- Trusted actions ----
        Ui.h(this, l, "Trusted actions");
        JSONArray t = Approvals.trusted();
        if (t.length() == 0) Ui.note(this, l, "None yet.");
        for (int i = 0; i < t.length(); i++) {
            JSONObject o = t.optJSONObject(i);
            String desc = o.optString("type") + " · " + o.optString("app") + (o.optString("payee").isEmpty() || o.optString("payee").equalsIgnoreCase(o.optString("app")) ? "" : " → " + o.optString("payee"))
                    + (o.has("ceiling") ? String.format(Locale.US, " · up to $%.2f (+10%%)", o.optDouble("ceiling")) : "") + " · added " + o.optString("added");
            Ui.btn(this, l, desc + "   [Revoke]", 0xFFE7C6FF, v -> dlg().setTitle("Revoke this trusted action?").setMessage(desc + "\n\nNext time Sevz will ask for your code again.")
                    .setPositiveButton("Revoke", (d, w) -> { Approvals.revoke(o.optString("id")); build(); }).setNegativeButton("Cancel", null).show());
        }

        }
        voiceSection();
        // ---- Sent log ----
        if (S.on(S.V_SEND_INAPP)) sentSection();
    }

    private void voiceSection() {
        Ui.h(this, l, "Voice");
        String p = Speaker.preset();
        Ui.btn(this, l, (Speaker.SOFT.equals(p) ? "● " : "○ ") + "Soft Low (default, pitch 0.70, rate 0.85)", MainActivity.CYAN, v -> { MainActivity.setVoicePreset(Speaker.SOFT); S.p().edit().putString("voicePreset", Speaker.SOFT).apply(); build(); });
        if (Speaker.SOFT.equals(p)) addSoftLowSliders();
        Ui.btn(this, l, (Speaker.GENT.equals(p) ? "● " : "○ ") + "Southern Gentleman (male)", MainActivity.GOLD, v -> { MainActivity.setVoicePreset(Speaker.GENT); S.p().edit().putString("voicePreset", Speaker.GENT).apply(); build(); });
        final EditText eg = !S.on(S.V_ELEVEN) ? null : Ui.field(this, l, "ElevenLabs voice ID for Southern Gentleman (optional)", S.p().getString("eleven_" + Speaker.GENT, ""), false, false);
        Ui.btn(this, l, (Speaker.LADY.equals(p) ? "● " : "○ ") + "Southern Lady (female, warm, pitch 0.95, rate 0.92)", MainActivity.PINK, v -> { MainActivity.setVoicePreset(Speaker.LADY); S.p().edit().putString("voicePreset", Speaker.LADY).apply(); build(); });
        final EditText el = !S.on(S.V_ELEVEN) ? null : Ui.field(this, l, "ElevenLabs voice ID for Southern Lady (optional)", S.p().getString("eleven_" + Speaker.LADY, ""), false, false);
        if (S.on(S.V_ELEVEN)) Ui.note(this, l, "Paste a Southern African-American female/male voice ID from the ElevenLabs Voice Library. Used only when an ElevenLabs key is set below (then the spoken text goes to ElevenLabs; api.elevenlabs.io is added to the allowlist only while a key is set). "
                + "You can also say \"switch to the lady voice\" or \"switch to the gentleman voice\".");
        final EditText ek = !S.on(S.V_ELEVEN) ? null : Ui.field(this, l, S.p().getString("elevenKey", "").isEmpty() ? "ElevenLabs API key (optional)" : "ElevenLabs key saved (paste to replace, or type CLEAR)", "", false, true);
        if (S.on(S.V_ELEVEN)) Ui.btn(this, l, "Save voice settings", MainActivity.GOLD, v -> {
            android.content.SharedPreferences.Editor ed = S.p().edit().putString("eleven_" + Speaker.GENT, eg.getText().toString().trim()).putString("eleven_" + Speaker.LADY, el.getText().toString().trim());
            String k = ek.getText().toString().trim();
            if (k.equalsIgnoreCase("clear")) ed.remove("elevenKey"); else if (!k.isEmpty()) ed.putString("elevenKey", k);
            ed.apply(); build();
        });
        MainActivity m = MainActivity.inst;
        if (m != null) {
            Ui.note(this, l, "Google voice in use now: " + m.speaker().chosenVoiceName());
            Ui.btn(this, l, "All voices on this phone…", 0xFF3FE0FF, v -> pickVoice(m));
            Ui.btn(this, l, "Preview", 0xFF3FE0FF, v -> m.speaker().speak("Good evening, Kate. Everything is in order, and I'm right here when you need me."));
        }

    }

    private void sentSection() {
        Ui.h(this, l, "Sent by Sevz");
        JSONArray s = CC.sentLog();
        if (s.length() == 0) Ui.note(this, l, "Nothing sent yet.");
        for (int i = s.length() - 1; i >= 0 && i >= s.length() - 50; i--) {
            JSONObject o = s.optJSONObject(i);
            Ui.note(this, l, o.optString("time") + " · " + o.optString("channel") + " → " + o.optString("to") + " (" + o.optString("how") + ")\n" + o.optString("text"));
        }
    }

    private void runJob(JSONObject j) {
        saveText();
        MainActivity.pendingSay = "Run my job \"" + j.optString("name") + "\" (" + j.optString("trigger") + ")";
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        finish();
    }

    private void editJob(int idx) {
        JSONObject j = idx >= 0 ? CC.jobs().optJSONObject(idx) : new JSONObject();
        LinearLayout box = Gate.box(this);
        final EditText name = Ui.field(this, box, "Name, e.g. Morning brief", j.optString("name"), false, false);
        final EditText trig = Ui.field(this, box, "Trigger phrase, e.g. good morning Sevz", j.optString("trigger"), false, false);
        final EditText steps = Ui.field(this, box, "Steps, one per line, e.g.\n1. Tell me the battery\n2. Read my notifications\n3. Summarize my newest PDF in Downloads", j.optString("steps"), true, false);
        android.widget.ScrollView sv = new android.widget.ScrollView(this); sv.addView(box);
        dlg().setTitle(idx >= 0 ? "Edit job" : "New job").setView(sv).setPositiveButton("Save", (d, w) -> {
            try {
                JSONArray a = CC.jobs();
                JSONObject n = new JSONObject().put("name", name.getText().toString().trim()).put("trigger", trig.getText().toString().trim()).put("steps", steps.getText().toString().trim());
                if (n.optString("name").isEmpty()) return;
                if (idx >= 0) a.put(idx, n); else a.put(n);
                CC.saveJobs(a); build();
            } catch (Exception ignored) {}
        }).setNegativeButton("Cancel", null).show();
    }

    private void setCode() {
        LinearLayout box = Gate.box(this);
        final EditText cur = Approvals.hasCode() ? Ui.field(this, box, "Current code", "", false, true) : null;
        final EditText n1 = Ui.field(this, box, "New code (4+ characters: PIN or passphrase)", "", false, true);
        final EditText n2 = Ui.field(this, box, "Repeat new code", "", false, true);
        final android.widget.TextView err = Ui.note(this, box, "");
        final AlertDialog d = dlg().setTitle("Approval code").setView(box).setPositiveButton("Save", null).setNegativeButton("Cancel", null).create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final String c0 = cur == null ? null : cur.getText().toString();
            final String a = n1.getText().toString();
            if (a.length() < 4) { err.setText("At least 4 characters."); return; }
            if (!a.equals(n2.getText().toString())) { err.setText("The two codes don't match."); return; }
            final android.widget.Button save = d.getButton(AlertDialog.BUTTON_POSITIVE);
            save.setEnabled(false); err.setText("Saving…");
            new Thread(() -> {                                  // PBKDF2 off the UI thread
                String problem = null;
                try {
                    if (c0 != null && !Approvals.verify(c0)) problem = Approvals.lockedForMs() > 0 ? "Locked for 15 minutes." : "Current code isn't right.";
                    else Approvals.setCode(a);
                } catch (Exception e) { problem = e.getMessage(); }
                final String p2 = problem;
                runOnUiThread(() -> { save.setEnabled(true); if (p2 != null) err.setText(p2); else { S.t("approval code saved from Command Center"); d.dismiss(); build(); } });
            }).start();
        }));
        d.show();
    }

    private void addSoftLowSliders() {
        Ui.note(this, l, "Soft Low pitch and rate (saved on this tablet). 1.00 is the engine's normal voice.");
        addVoiceSlider("Pitch", "voicePitch", 0.70f, 0.50f, 1.20f);
        addVoiceSlider("Rate", "voiceRate", 0.85f, 0.50f, 1.20f);
    }

    private void addVoiceSlider(String label, String key, float def, float min, float max) {
        float cur = Math.max(min, Math.min(max, S.p().getFloat(key, def)));
        final TextView tv = Ui.note(this, l, label + ": " + String.format(java.util.Locale.US, "%.2f", cur));
        SeekBar sb = new SeekBar(this);
        sb.setMax(70); // 0.50–1.20 in steps of 0.01
        sb.setProgress(Math.round((cur - min) * 100));
        sb.setPadding(Ui.dpI(this, 8), Ui.dpI(this, 8), Ui.dpI(this, 8), Ui.dpI(this, 8));
        sb.setContentDescription(label);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int prog, boolean fromUser) {
                float v = min + prog / 100f;
                tv.setText(label + ": " + String.format(java.util.Locale.US, "%.2f", v));
                if (fromUser) S.p().edit().putFloat(key, v).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {
                MainActivity m = MainActivity.inst;
                if (m != null) m.speaker().setPreset(Speaker.SOFT);
            }
        });
        l.addView(sb);
    }

    private void pickVoice(MainActivity m) {
        final List<Voice> vs = m.speaker().voices();
        if (vs.isEmpty()) { dlg().setMessage("No English voices found. Install \"Speech Services by Google\" from the Play Store, then come back.").setPositiveButton("OK", null).show(); return; }
        String[] names = new String[vs.size()];
        for (int i = 0; i < vs.size(); i++) {
            Voice v = vs.get(i);
            names[i] = v.getName() + "  (" + (v.getQuality() >= Voice.QUALITY_VERY_HIGH ? "natural" : v.getQuality() >= Voice.QUALITY_HIGH ? "high" : "standard") + ", " + (v.isNetworkConnectionRequired() ? "online" : "offline") + ")";
        }
        dlg().setTitle("All voices").setItems(names, (d, w) -> { m.speaker().setCustomVoice(vs.get(w).getName()); m.speaker().speak("Hello Kate, this is how I sound."); build(); }).show();
    }
}
