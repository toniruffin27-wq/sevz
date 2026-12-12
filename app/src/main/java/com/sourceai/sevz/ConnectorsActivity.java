package com.sourceai.sevz;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 0.1.27 Smart Home & Connectors: live view of what is actually linked. Google Home device control and
 * Google Drive both need Kate's own Google sign-in (OAuth) on the tablet; until a platform is linked this
 * screen says so plainly and never pretends a device moved. Locks, alarms and garage doors always need one
 * explicit yes. Results are spoken in plain words from the device's reported state.
 */
public class ConnectorsActivity extends Activity {
    @Override public void finish() { super.finish(); Fx.closed(this); }
    static final String GOOGLE_HOME_PKG = "com.google.android.apps.chromecast.app", DRIVE_PKG = "com.google.android.apps.docs";
    private TextToSpeech tts;

    /** The Google Home APIs SDK is not bundled in this build, so the platform reports not linked (no fake devices). */
    static final SmartHomeConnector.Platform PLATFORM = new SmartHomeConnector.Platform() {
        public boolean linked() { return false; }
        public List<SmartHomeConnector.Device> devices() { return Collections.emptyList(); }
        public Map<String, Object> execute(SmartHomeConnector.Device d, String c, Map<String, Object> a) throws Exception { throw new Exception("Google Home isn't linked"); }
    };

    @Override protected void onCreate(Bundle b) { super.onCreate(b); S.init(this); tts = new TextToSpeech(this, s -> {}); }
    @Override protected void onResume() { super.onResume(); build(); LockOverlay.guard(this, this::build); }
    @Override protected void onDestroy() { if (tts != null) tts.shutdown(); super.onDestroy(); }

    private boolean installed(String pkg) { return getPackageManager().getLaunchIntentForPackage(pkg) != null; }
    private void say(String s) { if (tts != null) tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "sevz-home"); }

    private void build() {
        LinearLayout body = LuxuryUi.page(this, "Smart Home & Connectors", "Google Home · Google Drive", R.drawable.ic_home);
        SmartHomeConnector home = new SmartHomeConnector(PLATFORM);

        LinearLayout gh = LuxuryUi.card(this, body, "Google Home");
        LinearLayout st = LuxuryUi.row(this, gh);
        TextView lt = LuxuryUi.body(this, null, PLATFORM.linked() ? "Linked" : "Not linked yet");
        st.addView(lt, new LinearLayout.LayoutParams(0, -2, 1));
        st.addView(LuxuryUi.chip(this, PLATFORM.linked() ? "Linked" : "Not linked", PLATFORM.linked() ? 0x3322C55E : 0x33FFB4A8, PLATFORM.linked() ? 0xFFB8F5C8 : 0xFFFFB4A8));
        LuxuryUi.small(this, gh, SmartHomeConnector.NOT_LINKED);
        LuxuryUi.small(this, gh, "Honest status: this build does not include Google's Home APIs sign-in yet, so Sevz cannot control devices. Nothing here is simulated.");
        LinearLayout r = LuxuryUi.row(this, gh);
        LuxuryUi.inRow(this, r, installed(GOOGLE_HOME_PKG) ? "Open Google Home" : "Get Google Home", true, v -> openOrStore(GOOGLE_HOME_PKG));
        LuxuryUi.inRow(this, r, "Read status aloud", false, v -> say(PLATFORM.linked() ? "Google Home is linked." : "Google Home isn't linked yet, so I haven't touched any device."));

        LinearLayout dev = LuxuryUi.card(this, body, "Devices");
        List<SmartHomeConnector.Device> ds = PLATFORM.devices();
        if (ds.isEmpty()) LuxuryUi.state(this, dev, LuxuryUi.State.EMPTY, "No devices discovered", "Devices appear here after Google Home is linked.", null, null);
        else for (SmartHomeConnector.Device d : ds) LuxuryUi.body(this, dev, d.name + " · " + d.type);

        LinearLayout safe = LuxuryUi.card(this, body, "Safety");
        LuxuryUi.small(this, safe, "Unlocking a lock, disarming an alarm and opening a garage door always need your one explicit yes. Lights, switches and thermostats run straight away and Sevz reads back the new state (\"Kitchen lights are off\").");

        LinearLayout tryc = LuxuryUi.card(this, body, "Try a command");
        EditText dn = LuxuryUi.field(this, tryc, "Device name, e.g. Kitchen lights", "", false);
        TextView out = LuxuryUi.body(this, tryc, "");
        LinearLayout tr = LuxuryUi.row(this, tryc);
        LuxuryUi.inRow(this, tr, "Turn off", false, v -> { Map<String, Object> a = new HashMap<>(); a.put("on", false); String s = home.run(dn.getText().toString().trim(), "on_off", a, false); out.setText(s); say(s); });
        LuxuryUi.inRow(this, tr, "Turn on", true, v -> { Map<String, Object> a = new HashMap<>(); a.put("on", true); String s = home.run(dn.getText().toString().trim(), "on_off", a, false); out.setText(s); say(s); });

        LinearLayout gd = LuxuryUi.card(this, body, "Google Drive");
        LuxuryUi.small(this, gd, "Not linked in Sevz yet. Linking Drive needs a Google sign-in (OAuth) that this build doesn't include, so Sevz won't claim it read or saved anything there. Your builds and files still land in Drive through the Drive app.");
        LuxuryUi.button(this, gd, installed(DRIVE_PKG) ? "Open Google Drive" : "Get Google Drive", true, v -> openOrStore(DRIVE_PKG));
    }

    private void openOrStore(String pkg) {
        try {
            Intent l = getPackageManager().getLaunchIntentForPackage(pkg);
            startActivity(l != null ? l : new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + pkg)));
        } catch (Exception e) { Ui.toast(this, "Couldn't open it: " + e.getMessage()); }
    }
}
