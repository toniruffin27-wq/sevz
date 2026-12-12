package com.sourceai.sevz;

import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;

/**
 * 0.1.29 Part 7: the ONLY place Sevz writes Settings.Secure / Settings.Global. Every write first runs
 * {@link #checkWriteSecureSettings(Context)}; without the one-time ADB grant it refuses cleanly (returns the
 * plain refusal for the screen and for speech) and never throws. After a write the caller reads the real
 * value back instead of assuming it worked.
 */
final class SecureSettingsGate {
    private SecureSettingsGate() {}
    /** Live runtime check of android.permission.WRITE_SECURE_SETTINGS. */
    static boolean checkWriteSecureSettings(Context c) { return c != null && c.checkSelfPermission(AdbBootstrap.PERMISSION) == PackageManager.PERMISSION_GRANTED; }

    /** Returns null on success, else a plain reason (refusal or Android's error). */
    static String putSecure(Context c, String key, String value) {
        if (!checkWriteSecureSettings(c)) return AdbBootstrap.REFUSAL;
        try { return Settings.Secure.putString(c.getContentResolver(), key, value) ? null : "Android didn't accept the change to " + key + "."; }
        catch (Throwable t) { return "Android refused " + key + ": " + t.getMessage(); }
    }
    static String putGlobal(Context c, String key, String value) {
        if (!checkWriteSecureSettings(c)) return AdbBootstrap.REFUSAL;
        try { return Settings.Global.putString(c.getContentResolver(), key, value) ? null : "Android didn't accept the change to " + key + "."; }
        catch (Throwable t) { return "Android refused " + key + ": " + t.getMessage(); }
    }
}
