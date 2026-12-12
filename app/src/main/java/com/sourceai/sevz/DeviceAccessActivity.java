package com.sourceai.sevz;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 0.1.29 Part 7 One-Time ADB Setup Wizard. Live checklist with green / amber pills (secure settings grant,
 * battery / Doze exemption, Sevz hands accessibility), USB and on-device Wireless-debugging / Termux steps,
 * a Copy button per line plus "Copy all 8 commands" (all three suite apps), a live "Re-check status" that
 * refreshes pills and toggles and speaks the plain readback, the toggles (every write gated by
 * SecureSettingsGate.checkWriteSecureSettings and read back after), and the list of One UI settings that
 * stay locked even with the grant.
 */
public class DeviceAccessActivity extends Activity {
    @Override public void finish() { super.finish(); Fx.closed(this); }
    private TextToSpeech tts;
    @Override protected void onCreate(Bundle b) { super.onCreate(b); S.init(this); tts = new TextToSpeech(this, s -> {}); }
    @Override protected void onResume() { super.onResume(); build(); LockOverlay.guard(this, this::build); }
    @Override protected void onDestroy() { if (tts != null) tts.shutdown(); super.onDestroy(); }

    static boolean granted(Context c) { return SecureSettingsGate.checkWriteSecureSettings(c); }
    static boolean dozeExempt(Context c) { PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE); return pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName()); }
    static boolean hands(Context c) { return AdbBootstrap.handsOn(Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)); }
    static String readback(Context c) {
        String acc = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        String stay = Settings.Global.getString(c.getContentResolver(), Settings.Global.STAY_ON_WHILE_PLUGGED_IN);
        return AdbBootstrap.readback(granted(c), acc, dozeExempt(c), stay);
    }
    /** Spoken + shown status line used by the wizard and by voice ("status"). */
    static String spokenStatus(Context c) { return AdbBootstrap.statusSummary(granted(c), dozeExempt(c), hands(c)) + " " + readback(c); }
    private void say(String s) { if (tts != null) tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "sevz-device"); }
    private void copy(String label, String text) { ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE); if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, text)); Ui.toast(this, "Copied"); }

    private void pillRow(LinearLayout card, String what, boolean ok, String okText, String noText) {
        LinearLayout r = LuxuryUi.row(this, card);
        TextView t = LuxuryUi.body(this, null, what);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(LuxuryUi.chip(this, ok ? okText : noText, ok ? AdbBootstrap.PILL_GREEN_FILL : AdbBootstrap.PILL_AMBER_FILL, ok ? AdbBootstrap.PILL_GREEN_INK : AdbBootstrap.PILL_AMBER_INK));
    }

    private void build() {
        LinearLayout body = LuxuryUi.page(this, "Device control", "One-time ADB setup wizard · live readback", R.drawable.ic_shield);
        boolean ok = granted(this), doze = dozeExempt(this), hd = hands(this);

        LinearLayout st = LuxuryUi.card(this, body, "Live status");
        pillRow(st, "Secure settings (WRITE_SECURE_SETTINGS)", ok, "Granted", "Needs ADB");
        pillRow(st, "Battery / Doze exemption", doze, "Exempt", "May pause");
        pillRow(st, "Sevz hands (accessibility)", hd, "On", "Off");
        TextView sum = LuxuryUi.body(this, st, AdbBootstrap.statusSummary(ok, doze, hd));
        TextView rb = LuxuryUi.small(this, st, readback(this));
        LuxuryUi.button(this, st, "Re-check status", true, v -> { String s = spokenStatus(this); sum.setText(AdbBootstrap.statusSummary(granted(this), dozeExempt(this), hands(this))); rb.setText(readback(this)); say(s); build(); Ui.toast(this, s); });
        if (!doze) LuxuryUi.button(this, st, "Ask Android to stop pausing Sevz", false, v -> {
            try { startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
        });

        LinearLayout usb = LuxuryUi.card(this, body, "Option 1 · USB from a PC or Mac (plug in once)");
        int i = 1; for (String s : AdbBootstrap.usbSteps()) LuxuryUi.small(this, usb, (i++) + ". " + s);
        LinearLayout wl = LuxuryUi.card(this, body, "Option 2 · On the tablet: Wireless debugging + Termux");
        i = 1; for (String s : AdbBootstrap.wirelessSteps()) LuxuryUi.small(this, wl, (i++) + ". " + s);

        LinearLayout boot = LuxuryUi.card(this, body, "The " + AdbBootstrap.commands().size() + " one-time commands (Sevz, Great Source AI, SourceBots)");
        LuxuryUi.small(this, boot, "Android only grants this over ADB. Nothing here runs by itself.");
        for (String c : AdbBootstrap.commands()) {
            LuxuryUi.small(this, boot, AdbBootstrap.label(c));
            LuxuryUi.mono(this, boot, c);
            LuxuryUi.button(this, boot, "Copy", false, v -> copy("adb", c));
        }
        LuxuryUi.button(this, boot, "Copy all " + AdbBootstrap.commands().size() + " commands", true, v -> copy("adb", AdbBootstrap.block()));

        LinearLayout tg = LuxuryUi.card(this, body, "Toggles (read back after every change)");
        if (!ok) LuxuryUi.small(this, tg, AdbBootstrap.REFUSAL);
        Button hb = LuxuryUi.button(this, tg, hd ? "Turn Sevz hands off" : "Turn Sevz hands on", !hd, v -> {
            String cur = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            String err = SecureSettingsGate.putSecure(this, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, AdbBootstrap.withHands(cur, !hd));
            if (err == null && !hd) err = SecureSettingsGate.putSecure(this, Settings.Secure.ACCESSIBILITY_ENABLED, "1");
            String s = err != null ? err : readback(this); Ui.toast(this, s); say(s); build();
        });
        hb.setAlpha(ok ? 1f : 0.55f);
        String stay = Settings.Global.getString(getContentResolver(), Settings.Global.STAY_ON_WHILE_PLUGGED_IN);
        boolean stayOn = stay != null && !"0".equals(stay);
        Button sb = LuxuryUi.button(this, tg, stayOn ? "Stop staying awake while charging" : "Stay awake while charging", false, v -> {
            String err = SecureSettingsGate.putGlobal(this, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, stayOn ? "0" : "7");
            String s = err != null ? err : readback(this); Ui.toast(this, s); say(s); build();
        });
        sb.setAlpha(ok ? 1f : 0.55f);

        LinearLayout lk = LuxuryUi.card(this, body, "Locked by Samsung One UI / Android (even with the grant)");
        LuxuryUi.small(this, lk, "Sevz never tries these and never pretends they changed:");
        for (String s : AdbBootstrap.ONE_UI_LOCKED) LuxuryUi.small(this, lk, "• " + s);
    }
}
