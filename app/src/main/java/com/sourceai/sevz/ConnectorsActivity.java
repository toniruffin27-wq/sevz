package com.sourceai.sevz;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 0.1.29 Smart Home & Connectors with real Google sign-in. Kate pastes her own Google Cloud OAuth Client ID
 * (Android type, package com.sourceai.sevz + Sevz's SHA-1 shown here, custom URI scheme enabled) and her
 * Device Access (SDM) Project ID once, then "Sign in with Google" opens Google's real OAuth page
 * (Authorization Code + PKCE S256). Until then the screen says "Ready for OAuth Client ID" / "Not linked".
 * Drive lists files and syncs Sevz's shared memory; Google Home lists real SDM devices and runs real
 * commands with one explicit yes for locks / alarms / garage doors. Results are spoken. Nothing is simulated.
 */
public class ConnectorsActivity extends Activity {
    @Override public void finish() { super.finish(); Fx.closed(this); }
    private TextToSpeech tts;
    private GoogleApis.SdmPlatform sdm;
    private String banner;

    @Override protected void onCreate(Bundle b) { super.onCreate(b); S.init(this); tts = new TextToSpeech(this, s -> {}); sdm = new GoogleApis.SdmPlatform(this); banner = getIntent().getStringExtra("oauthResult"); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); banner = i.getStringExtra("oauthResult"); if (banner != null) say(banner); }
    @Override protected void onResume() { super.onResume(); build(); LockOverlay.guard(this, this::build); }
    @Override protected void onDestroy() { if (tts != null) tts.shutdown(); super.onDestroy(); }

    private void say(String s) { if (tts != null) tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "sevz-home"); }
    private void bg(Runnable r) { new Thread(r, "sevz-connectors").start(); }
    private TextView chipFor(String status) {
        boolean ok = "Linked".equals(status);
        return LuxuryUi.chip(this, status, ok ? 0x3322C55E : 0x33F5A524, ok ? 0xFFB8F5C8 : 0xFFFFD58A);
    }

    private void build() {
        LinearLayout body = LuxuryUi.page(this, "Smart Home & Connectors", "Google Home · Google Drive · real Google sign-in", R.drawable.ic_home);
        if (banner != null) { LinearLayout bc = LuxuryUi.card(this, body, "Sign-in result"); LuxuryUi.body(this, bc, banner); }

        // ---------- one-time setup ----------
        LinearLayout set = LuxuryUi.card(this, body, "Google Cloud setup (once)");
        LuxuryUi.small(this, set, "1. In Google Cloud Console create an OAuth client of type Android: package com.sourceai.sevz, SHA-1 " + GoogleOAuth.ownSha1(this) + ". Under Advanced settings turn on Custom URI scheme.");
        LuxuryUi.small(this, set, "2. Enable the Google Drive API. For Google Home also create a Device Access project (Smart Device Management, one-time US$5 Google fee) linked to that client.");
        LuxuryUi.small(this, set, "3. Paste the Client ID and the SDM Project ID here and Save. Sevz never stores a client secret.");
        EditText cid = LuxuryUi.field(this, set, "OAuth Client ID (…apps.googleusercontent.com)", GoogleOAuth.clientId(this), false);
        EditText pid = LuxuryUi.field(this, set, "Device Access (SDM) Project ID (for Google Home)", GoogleOAuth.sdmProject(this), false);
        LuxuryUi.button(this, set, "Save", true, v -> {
            String c = cid.getText().toString().trim(), p = pid.getText().toString().trim();
            if (!c.isEmpty() && !OAuthPkce.plausibleClientId(c)) { Ui.toast(this, "That Client ID doesn't look right - it ends in .apps.googleusercontent.com"); return; }
            if (!p.isEmpty() && !OAuthPkce.plausibleProjectId(p)) { Ui.toast(this, "That SDM Project ID doesn't look right."); return; }
            GoogleOAuth.saveSetup(this, c, p); Ui.toast(this, "Saved"); build();
        });

        // ---------- Google Drive ----------
        String ds = GoogleOAuth.status(this, OAuthPkce.DRIVE);
        LinearLayout gd = LuxuryUi.card(this, body, "Google Drive");
        LinearLayout dr = LuxuryUi.row(this, gd);
        dr.addView(LuxuryUi.body(this, null, "Sevz memory & notes sync"), new LinearLayout.LayoutParams(0, -2, 1));
        dr.addView(chipFor(ds));
        TextView dout = LuxuryUi.small(this, gd, "Linked".equals(ds) ? "Sevz can see only files it created or you opened with it (drive.file) plus its private app folder (drive.appdata)." : ds + ". Nothing is read from or saved to Drive until you sign in.");
        LinearLayout drow = LuxuryUi.row(this, gd);
        if (!"Linked".equals(ds)) LuxuryUi.inRow(this, drow, "Sign in with Google", true, v -> { String e = GoogleOAuth.begin(this, OAuthPkce.DRIVE); if (e != null) { Ui.toast(this, e); say(e); } });
        else {
            LuxuryUi.inRow(this, drow, "List files", false, v -> { dout.setText("Loading…"); bg(() -> { String s; try { List<String> f = GoogleApis.driveList(this); s = f.isEmpty() ? "No Drive files visible to Sevz yet." : String.join("\n", f); } catch (Exception e) { s = "Drive refused: " + e.getMessage(); } final String fs = s; runOnUiThread(() -> dout.setText(fs)); }); });
            LuxuryUi.inRow(this, drow, "Sync memory", true, v -> { dout.setText("Syncing…"); bg(() -> { String s; try { s = GoogleApis.driveSyncMemory(this); } catch (Exception e) { s = "Drive refused: " + e.getMessage(); } final String fs = s; runOnUiThread(() -> { dout.setText(fs); say(fs); }); }); });
            LuxuryUi.inRow(this, drow, "Disconnect", false, v -> new AlertDialog.Builder(this, R.style.SevzDialog)
                    .setTitle("Disconnect Google Drive?")
                    .setMessage("This will unlink Google Drive from Sevz. You'll need to sign in again to use Drive features.")
                    .setPositiveButton("Disconnect", (d, w) -> bg(() -> { String s = GoogleOAuth.disconnect(this, OAuthPkce.DRIVE); runOnUiThread(() -> { Ui.toast(this, s); say(s); build(); }); }))
                    .setNegativeButton("Cancel", null).show());
        }

        // ---------- Google Home (SDM) ----------
        String hs = GoogleOAuth.status(this, OAuthPkce.SDM);
        LinearLayout gh = LuxuryUi.card(this, body, "Google Home");
        LinearLayout hr = LuxuryUi.row(this, gh);
        hr.addView(LuxuryUi.body(this, null, "Device Access (Smart Device Management)"), new LinearLayout.LayoutParams(0, -2, 1));
        hr.addView(chipFor(hs));
        LuxuryUi.small(this, gh, GoogleApis.SDM_GAP);
        LinearLayout hrow = LuxuryUi.row(this, gh);
        LinearLayout dev = LuxuryUi.card(this, body, "Devices");
        if (!"Linked".equals(hs)) {
            LuxuryUi.inRow(this, hrow, "Sign in with Google", true, v -> { String e = GoogleOAuth.begin(this, OAuthPkce.SDM); if (e != null) { Ui.toast(this, e); say(e); } });
            LuxuryUi.inRow(this, hrow, "Read status aloud", false, v -> say(SmartHomeConnector.NOT_LINKED));
            LuxuryUi.state(this, dev, LuxuryUi.State.EMPTY, "No devices discovered", hs + ". Devices appear here after Google Home sign-in.", null, null);
        } else {
            LuxuryUi.inRow(this, hrow, "Refresh devices", true, v -> loadDevices(dev));
            LuxuryUi.inRow(this, hrow, "Disconnect", false, v -> new AlertDialog.Builder(this, R.style.SevzDialog)
                    .setTitle("Disconnect Google Home?")
                    .setMessage("This will unlink Google Home (Device Access) from Sevz. You'll need to sign in again to control smart home devices.")
                    .setPositiveButton("Disconnect", (d, w) -> bg(() -> { String s = GoogleOAuth.disconnect(this, OAuthPkce.SDM); runOnUiThread(() -> { Ui.toast(this, s); say(s); build(); }); }))
                    .setNegativeButton("Cancel", null).show());
            loadDevices(dev);
        }

        LinearLayout safe = LuxuryUi.card(this, body, "Safety");
        LuxuryUi.small(this, safe, "Unlocking a lock, disarming an alarm and opening a garage door always need your one explicit yes. Everything else runs straight away and Sevz reads back the device's real new state.");

        LinearLayout tryc = LuxuryUi.card(this, body, "Try a command");
        EditText dn = LuxuryUi.field(this, tryc, "Device name, e.g. Hallway thermostat", "", false);
        EditText deg = LuxuryUi.field(this, tryc, "Temperature °F (45-90)", "", false);
        deg.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        TextView out = LuxuryUi.body(this, tryc, "");
        LuxuryUi.button(this, tryc, "Set temperature", true, v -> {
            Map<String, Object> a = new HashMap<>();
            try { a.put("degrees", Integer.parseInt(deg.getText().toString().trim())); } catch (Exception e) { out.setText("Type a whole number of degrees."); return; }
            runCommand(dn.getText().toString().trim(), "set_temperature", a, false, out);
        });
    }

    private void loadDevices(LinearLayout dev) {
        dev.removeAllViews();
        LuxuryUi.state(this, dev, LuxuryUi.State.LOADING, "Loading your devices…", null, null, null);
        bg(() -> {
            List<SmartHomeConnector.Device> ds = null; String err = null;
            try { ds = sdm.refresh(); } catch (Exception e) { err = e.getMessage(); }
            final List<SmartHomeConnector.Device> fd = ds; final String fe = err;
            runOnUiThread(() -> {
                dev.removeAllViews();
                if (fe != null) { LuxuryUi.state(this, dev, LuxuryUi.State.ERROR, "Google Home refused", fe, "Try again", v -> loadDevices(dev)); return; }
                if (fd.isEmpty()) { LuxuryUi.state(this, dev, LuxuryUi.State.EMPTY, "No devices in this project", "Google returned no devices for your Device Access project. Share devices with it in the Partner Connections screen.", null, null); return; }
                for (SmartHomeConnector.Device d : fd) LuxuryUi.body(this, dev, d.name + " · " + d.type + (d.state.containsKey("_ambientF") ? " · " + d.state.get("_ambientF") + "°F now" : ""));
            });
        });
    }

    /** Runs off the UI thread; a CONFIRM answer asks once, then runs with Kate's yes. */
    private void runCommand(String name, String cmd, Map<String, Object> args, boolean confirmed, TextView out) {
        SmartHomeConnector home = new SmartHomeConnector(sdm);
        out.setText("Working…");
        bg(() -> {
            String s = home.run(name, cmd, args, confirmed);
            runOnUiThread(() -> {
                if (s.startsWith("CONFIRM:")) {
                    new AlertDialog.Builder(this, R.style.SevzDialog).setTitle("Are you sure?").setMessage(s.substring(8).trim())
                            .setPositiveButton("Yes, do it", (d, w) -> runCommand(name, cmd, args, true, out)).setNegativeButton("No", null).show();
                    say(s.substring(8).trim()); return;
                }
                out.setText(s); say(s);
            });
        });
    }
}
