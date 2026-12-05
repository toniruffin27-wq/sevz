package com.sourceai.sevz;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.view.View;

/**
 * v0.1.9: one "Open Termux" button that never silently does nothing. Copies the start command first, then tries, in order:
 * Termux's launch intent, the explicit launcher alias com.termux/.HomeActivity, then com.termux/.app.TermuxActivity.
 * If none opens, it says (on screen and through TalkBack) exactly why and what to do. Opening Termux needs no permission;
 * Android 11+ only needs the &lt;queries&gt; entry for com.termux in the manifest so Sevz can see it.
 */
final class TermuxLauncher {
    private TermuxLauncher() {}

    static final String PKG = "com.termux";
    static final String START = "sh ~/sev/sev-start";

    /** Pure decision (unit-tested): which message to give for an outcome. */
    static String message(String outcome) {
        switch (outcome) {
            case "opened": return "Opening Termux. The start command is copied: long-press in Termux, tap Paste, then press Enter.";
            case "not_installed": return "Termux isn't installed on this tablet (or Android hid it from Sevz). Install Termux from F-Droid, then try again.";
            case "disabled": return "Termux is turned off in Android settings. Open Settings, Apps, Termux, and tap Enable, then try again.";
            case "blocked": return "Android didn't let Sevz open Termux right now. Open Termux yourself from the home screen; the start command is already copied.";
            default: return "I couldn't open Termux. Open it yourself from the home screen; the start command is already copied.";
        }
    }

    /** Copies the start command and opens Termux. Returns the outcome key ("opened", "not_installed", "disabled", "blocked", "failed"). */
    static String open(Activity a, View anchor) {
        try {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Sev start", START));
        } catch (Exception e) { S.t("termux: clipboard failed " + e); }
        PackageManager pm = a.getPackageManager();
        boolean installed;
        try { installed = pm.getApplicationInfo(PKG, 0) != null; } catch (PackageManager.NameNotFoundException e) { installed = false; }
        String outcome;
        if (!installed) outcome = "not_installed";
        else {
            boolean enabled = true;
            try { enabled = pm.getApplicationInfo(PKG, 0).enabled; } catch (Exception ignored) {}
            if (!enabled) outcome = "disabled";
            else {
                outcome = "failed";
                Intent[] tries = {
                        pm.getLaunchIntentForPackage(PKG),
                        new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(new ComponentName(PKG, PKG + ".HomeActivity")),
                        new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(new ComponentName(PKG, PKG + ".app.TermuxActivity"))};
                for (Intent i : tries) {
                    if (i == null) continue;
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    try { a.startActivity(i); outcome = "opened"; S.t("termux: opened via " + i.getComponent() + " " + i.getPackage()); break; }
                    catch (ActivityNotFoundException e) { S.t("termux: no activity for " + i); }
                    catch (SecurityException e) { S.t("termux: blocked " + e); outcome = "blocked"; }
                    catch (Exception e) { S.t("termux: failed " + e); }
                }
            }
        }
        String m = message(outcome);
        Ui.toast(a, m);
        Kit.announce(anchor, m);
        if ("not_installed".equals(outcome)) {
            try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/com.termux/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Exception ignored) {}
        }
        return outcome;
    }
}
