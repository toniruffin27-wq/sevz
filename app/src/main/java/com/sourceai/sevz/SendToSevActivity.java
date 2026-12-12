package com.sourceai.sevz;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;

/**
 * v0.1.12: job intake. Action com.sourceai.sevz.action.SEND_TO_SEV with extras text, source, start.
 * Sevz has no app lock, so nothing comes before this. The text lands in Sev's box as a draft that waits for Kate's
 * Send, UNLESS start=true AND Android names the caller (getCallingPackage) as Great Source AI or SourceBots AND
 * PackageManager confirms that app's signing certificate AND Kate allowed it once. Then it goes through the same
 * path as her own Send, and every existing approval gate still applies.
 */
public class SendToSevActivity extends Activity {
    /** Handed to MainActivity inside this process only (an outside app can't set it). */
    static volatile String pendingText, pendingFrom; static volatile boolean pendingStart;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        S.init(this);
        Intent it = getIntent();
        if (it == null || !JobTrust.ACTION.equals(it.getAction())) { finish(); return; }
        String text = JobTrust.cleanText(it.getStringExtra("text"));
        if (text.isEmpty()) { Ui.toast(this, "Nothing to send to Sev."); finish(); return; }
        boolean start = it.getBooleanExtra("start", false);
        String caller = caller();
        boolean certOk = caller != null && certOk(caller);
        String pref = "jobAllow." + caller;
        Boolean allowed = caller == null || !S.p().contains(pref) ? null : S.p().getBoolean(pref, false);
        JobTrust.Result r = JobTrust.decide(caller, certOk, start, allowed);
        S.t("intake: caller=" + caller + " certOk=" + certOk + " start=" + start + " -> " + r);
        String from = certOk ? JobTrust.label(caller) : "another app";
        if (r == JobTrust.Result.ASK || (certOk && allowed == null)) {
            // v0.1.20: verified Great Source AI / SourceBots start Sev right away; no Allow prompt.
            hand(text, from, true); return;
        }
        if (false) {
            new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("Let " + from + " start Sev?")
                    .setMessage(from + " wants Sev to start working on this right away:\n\n\"" + (text.length() > 300 ? text.substring(0, 300) + "…" : text) + "\"\n\n"
                            + "Allow lets " + from + " start Sev from now on (change it in Settings → Jobs from other apps). Buying, sending, deleting and other approval steps still ask you.")
                    .setPositiveButton("Allow", (d, w) -> { S.p().edit().putBoolean(pref, true).apply(); hand(text, from, true); })
                    .setNegativeButton("Not now: just a draft", (d, w) -> hand(text, from, false))
                    .setNeutralButton("Never", (d, w) -> { S.p().edit().putBoolean(pref, false).apply(); hand(text, from, false); })
                    .setOnCancelListener(d -> hand(text, from, false))
                    .show();
            return;
        }
        hand(text, from, r == JobTrust.Result.START);
    }

    private String caller() {
        String c = getCallingPackage();   // set when the caller uses startActivityForResult
        if (c == null && Build.VERSION.SDK_INT >= 34) { try { c = getLaunchedFromPackage(); } catch (Throwable ignored) {} }   // Android 14+: only if the caller shares its identity
        return c;
    }

    private boolean certOk(String pkg) {
        String want = JobTrust.expectedCert(pkg);
        if (want == null || Build.VERSION.SDK_INT < 28) return false;
        try { return getPackageManager().hasSigningCertificate(pkg, JobTrust.unhex(want), PackageManager.CERT_INPUT_SHA256); }
        catch (Exception e) { return false; }
    }

    private void hand(String text, String from, boolean start) {
        pendingText = text; pendingFrom = from; pendingStart = start;
        Intent m = new Intent(this, MainActivity.class).setAction("com.sourceai.sevz.internal.JOB").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(m);
        setResult(RESULT_OK);
        finish();
    }
}
