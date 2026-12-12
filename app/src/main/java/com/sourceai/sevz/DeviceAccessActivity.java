package com.sourceai.sevz;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 0.1.27 Part 7 / 8: WRITE_SECURE_SETTINGS runtime verifier + one-time ADB bootstrap helper.
 * Checks the grant live, shows the exact copy-paste lines when it is missing, and after any toggle reads
 * the real system values back (never assumes a write worked).
 */
public class DeviceAccessActivity extends Activity {
    @Override public void finish() { super.finish(); Fx.closed(this); }
    @Override protected void onCreate(Bundle b) { super.onCreate(b); S.init(this); }
    @Override protected void onResume() { super.onResume(); build(); LockOverlay.guard(this, this::build); }

    static boolean granted(Context c) { return c.checkSelfPermission(AdbBootstrap.PERMISSION) == PackageManager.PERMISSION_GRANTED; }
    static String readback(Context c) {
        String acc = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        String stay = Settings.Global.getString(c.getContentResolver(), Settings.Global.STAY_ON_WHILE_PLUGGED_IN);
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        boolean exempt = pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
        return AdbBootstrap.readback(granted(c), acc, exempt, stay);
    }

    private void build() {
        LinearLayout body = LuxuryUi.page(this, "Device control", "Secure settings · one-time ADB setup", R.drawable.ic_shield);
        boolean ok = granted(this);
        LinearLayout st = LuxuryUi.card(this, body, "Live status");
        LinearLayout r0 = LuxuryUi.row(this, st);
        TextView s = LuxuryUi.body(this, null, ok ? "WRITE_SECURE_SETTINGS is granted." : "WRITE_SECURE_SETTINGS is not granted yet.");
        r0.addView(s, new LinearLayout.LayoutParams(0, -2, 1));
        r0.addView(LuxuryUi.chip(this, ok ? "Granted" : "Missing", ok ? 0x3322C55E : 0x33FFB4A8, ok ? 0xFFB8F5C8 : 0xFFFFB4A8));
        TextView rb = LuxuryUi.small(this, st, readback(this));
        LuxuryUi.button(this, st, "Check again", false, v -> rb.setText(readback(this)));

        LinearLayout boot = LuxuryUi.card(this, body, "One-time ADB setup");
        LuxuryUi.small(this, boot, "Android only grants this over ADB. Run these once from a computer with USB debugging, or from Termux after pairing Wireless debugging. Nothing here runs by itself.");
        LuxuryUi.mono(this, boot, AdbBootstrap.block());
        LuxuryUi.button(this, boot, "Copy all lines", true, v -> { ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE); if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("adb", AdbBootstrap.block())); Ui.toast(this, "Copied"); });

        LinearLayout tg = LuxuryUi.card(this, body, "Toggles (read back after every change)");
        if (!ok) LuxuryUi.small(this, tg, "Toggles unlock once the grant above is in place.");
        String acc = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        boolean hands = AdbBootstrap.handsOn(acc);
        LuxuryUi.button(this, tg, hands ? "Turn Sevz hands off" : "Turn Sevz hands on", !hands, v -> {
            if (!granted(this)) { Ui.toast(this, "Run the one-time ADB lines first."); return; }
            try {
                String cur = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
                Settings.Secure.putString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, AdbBootstrap.withHands(cur, !hands));
                Settings.Secure.putString(getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, "1");
            } catch (Exception e) { Ui.toast(this, "Android refused: " + e.getMessage()); }
            Ui.toast(this, readback(this)); build();
        }).setEnabled(ok);
        String stay = Settings.Global.getString(getContentResolver(), Settings.Global.STAY_ON_WHILE_PLUGGED_IN);
        boolean stayOn = stay != null && !"0".equals(stay);
        LuxuryUi.button(this, tg, stayOn ? "Stop staying awake while charging" : "Stay awake while charging", false, v -> {
            if (!granted(this)) { Ui.toast(this, "Run the one-time ADB lines first."); return; }
            try { Settings.Global.putString(getContentResolver(), Settings.Global.STAY_ON_WHILE_PLUGGED_IN, stayOn ? "0" : "7"); } catch (Exception e) { Ui.toast(this, "Android refused: " + e.getMessage()); }
            Ui.toast(this, readback(this)); build();
        }).setEnabled(ok);
    }
}
