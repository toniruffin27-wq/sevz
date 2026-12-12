package com.sourceai.sevz;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.view.View;

import java.io.File;
import java.io.FileOutputStream;

/** v0.1.7: Share a picture or clip from Sev (opens Android's share sheet; Kate picks where it goes; nothing is sent by itself). */
final class Share {
    private Share() {}

    /** A file in Sev's folder (fetched from Sev's screen into cache/share), or one Sevz saved in the Gallery (savedUri). */
    static void send(Activity a, String name, boolean video, Uri savedUri, View v) {
        if (v != null) v.setEnabled(false);
        PhotoViewer.IO.execute(() -> {
            Uri u = savedUri; String err = null;
            try {
                if (u == null) {
                    File f;
                    if (video) f = SevScreen.cacheVideo(a, name);
                    else {
                        if (!PicRef.safe(name)) throw new Exception("That isn't a picture name I can share.");
                        File dir = new File(a.getCacheDir(), "share"); dir.mkdirs();
                        f = new File(dir, name);
                        if (!f.isFile() || f.length() == 0) { byte[] b = PhotoViewer.fetchAny(name); try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); } }
                    }
                    u = ShareProvider.uriFor(f);
                }
            } catch (Exception e) { err = e.getMessage(); }
            final Uri fu = u; final String fe = err;
            a.runOnUiThread(() -> {
                if (v != null) v.setEnabled(true);
                if (fu == null) { String m = "Couldn't share it: " + fe; Ui.toast(a, m); Kit.announce(v, m); return; }
                Intent i = new Intent(Intent.ACTION_SEND).setType(PicRef.mime(name)).putExtra(Intent.EXTRA_STREAM, fu)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(ClipData.newRawUri(PicRef.alt(name), fu));
                try { a.startActivity(Intent.createChooser(i, video ? "Share clip" : "Share picture").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
                catch (Exception e) { Ui.toast(a, "No app on this tablet can take it."); }
            });
        });
    }
}
