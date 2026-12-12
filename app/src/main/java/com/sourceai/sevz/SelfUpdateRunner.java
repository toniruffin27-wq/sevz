package com.sourceai.sevz;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.1.29 Part 8 self-upgrade (Android side of {@link SelfUpdater}): GitHub latest release -> download the
 * APK into app cache -> SHA-256 vs GitHub's asset digest -> package, versionCode and pinned signing cert
 * from the archive itself -> Android's installer via {@link UpdateProvider}. Android / One UI always shows
 * its own install confirmation and, the first time, the "Install unknown apps" switch for Sevz.
 */
final class SelfUpdateRunner {
    private SelfUpdateRunner() {}

    static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000); c.setReadTimeout(20000); c.setRequestProperty("Accept", "application/vnd.github+json"); c.setRequestProperty("User-Agent", "Sevz-SelfUpdater");
        int code = c.getResponseCode(); if (code != 200) throw new Exception("GitHub answered HTTP " + code);
        try (InputStream in = c.getInputStream()) { return new String(HydrationManager.readAll(in), "UTF-8"); } finally { c.disconnect(); }
    }
    @SuppressWarnings("deprecation")
    static List<String> archiveCerts(PackageInfo pi) {
        List<String> out = new ArrayList<>(); Signature[] sig = null;
        if (Build.VERSION.SDK_INT >= 28 && pi.signingInfo != null) sig = pi.signingInfo.hasMultipleSigners() ? pi.signingInfo.getApkContentsSigners() : pi.signingInfo.getSigningCertificateHistory();
        else if (pi.signatures != null) sig = pi.signatures;
        if (sig != null) { if (Build.VERSION.SDK_INT >= 28 && pi.signingInfo != null && !pi.signingInfo.hasMultipleSigners() && sig.length > 0) out.add(EcosystemAuthBroker.sha256Hex(sig[sig.length - 1].toByteArray())); else for (Signature s : sig) out.add(EcosystemAuthBroker.sha256Hex(s.toByteArray())); }
        return out;
    }

    /** Checks, downloads, verifies and (only when every gate passes) opens Android's installer. */
    static void checkAndInstall(Activity a) {
        TextToSpeech[] tts = {new TextToSpeech(a, s -> {})};
        Ui.toast(a, "Checking GitHub for a newer Sevz…");
        new Thread(() -> {
            String msg; boolean install = false;
            try {
                JSONObject rel = new JSONObject(get(SelfUpdater.LATEST_API));
                String tag = rel.optString("tag_name");
                List<SelfUpdater.Asset> as = new ArrayList<>(); JSONArray arr = rel.optJSONArray("assets");
                if (arr != null) for (int i = 0; i < arr.length(); i++) { JSONObject o = arr.getJSONObject(i); as.add(new SelfUpdater.Asset(o.optString("name"), o.optString("browser_download_url"), o.optString("digest", null), o.optLong("size"))); }
                SelfUpdater.Asset apk = SelfUpdater.pickApk(as);
                if (!SelfUpdater.newer(tag, BuildConfig.VERSION_NAME)) msg = SelfUpdater.explain(SelfUpdater.Verdict.NOT_NEWER) + " (" + BuildConfig.VERSION_NAME + ")";
                else if (apk == null || apk.sha256 == null) msg = SelfUpdater.explain(SelfUpdater.Verdict.NO_CHECKSUM);
                else {
                    File f = UpdateProvider.file(a); f.getParentFile().mkdirs(); if (f.exists()) f.delete();
                    HttpURLConnection c = (HttpURLConnection) new URL(apk.url).openConnection(); c.setInstanceFollowRedirects(true); c.setConnectTimeout(10000); c.setReadTimeout(60000);
                    MessageDigest md = MessageDigest.getInstance("SHA-256"); long total = 0;
                    try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(f)) { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) { total += n; if (total > SelfUpdater.MAX_APK_BYTES) throw new Exception("too big"); md.update(b, 0, n); out.write(b, 0, n); } }
                    finally { c.disconnect(); }
                    String sha = HydrationManager.hex(md.digest());
                    PackageInfo pi = a.getPackageManager().getPackageArchiveInfo(f.getAbsolutePath(), Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES);
                    int vc = pi == null ? -1 : (int) (Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode);
                    SelfUpdater.Verdict v = SelfUpdater.gate(tag, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, apk, sha, pi == null ? null : pi.packageName, vc, pi == null ? null : archiveCerts(pi));
                    msg = SelfUpdater.explain(v);
                    if (v == SelfUpdater.Verdict.OK) install = true; else f.delete();
                }
            } catch (Exception e) { msg = "Update check failed: " + e.getMessage() + ". Nothing was installed."; }
            final String fm = msg; final boolean fi = install;
            a.runOnUiThread(() -> {
                tts[0].speak(fm, TextToSpeech.QUEUE_FLUSH, null, "sevz-update");
                AlertDialog.Builder d = new AlertDialog.Builder(a, R.style.SevzDialog).setTitle("Sevz update").setMessage(fm + (fi ? "\n\nAndroid will show its own install screen; tap Install there. The first time, One UI asks you to allow Sevz to install unknown apps." : ""));
                if (fi) d.setPositiveButton("Install", (x, w) -> launchInstaller(a)).setNegativeButton("Not now", null); else d.setPositiveButton("OK", null);
                d.setOnDismissListener(x -> tts[0].shutdown()); d.show();
            });
        }, "sevz-update").start();
    }

    static void launchInstaller(Activity a) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            Ui.toast(a, "Allow Sevz to install updates, then tap Check for updates again.");
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
            return;
        }
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(UpdateProvider.URI, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try { a.startActivity(i); } catch (Exception e) { Ui.toast(a, "Android's installer didn't open: " + e.getMessage()); }
    }
}
