package com.sourceai.sevz;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.VideoView;

/**
 * v0.1.7: full-screen player for Sev's animated clips (made from Sev's own pictures; not true AI video), with the same
 * options as a picture: Save to Gallery, Share, Delete (with a confirm) and Close. Loops; play/pause bar on tap.
 */
final class ClipViewer {
    private ClipViewer() {}

    static final String LABEL = "animated clip from Sev's pictures";

    /** A clip in Sev's folder (copied from Sev's screen into the app cache first, then played from the file). */
    static void showSev(Activity a, String name, Runnable onChanged) { show(a, name, null, onChanged); }

    /** A clip Sevz saved to the Gallery (Movies/Sev). */
    static void showSaved(Activity a, MediaSaver.Saved s, Runnable onChanged) { show(a, s.name, s.uri, onChanged); }

    private static void show(Activity a, String name, Uri saved, Runnable onChanged) {
        final Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        Fx.dialog(d);
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(Color.BLACK);
        final VideoView vv = new VideoView(a);
        final String alt = PicRef.alt(name);
        vv.setContentDescription("Clip: " + alt + ", an " + LABEL + ". Double tap to show play and pause.");
        root.addView(vv, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        final TextView msg = new TextView(a);
        msg.setText("Loading the clip…"); msg.setTextColor(Color.WHITE); msg.setTextSize(18); msg.setGravity(Gravity.CENTER);
        root.addView(msg, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(a);
        top.setBackgroundColor(Color.argb(150, 0, 0, 0));
        top.setPadding(24, 16, 24, 16);
        TextView title = new TextView(a);
        title.setText(alt + "  ·  " + LABEL); title.setTextColor(Color.parseColor("#F3D27A")); title.setTextSize(18);
        top.addView(title);
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        bar.setBackgroundColor(Color.argb(170, 0, 0, 0));
        bar.setPadding(16, 16, 16, 24);
        if (saved == null) bar.addView(PhotoViewer.btn(a, "Save to Gallery", "Save clip " + alt + " to Gallery", true, v -> saveFromSev(a, name, v)));
        else bar.addView(PhotoViewer.btn(a, "In Gallery ✓", "Already saved in Gallery, Movies/Sev", false, v -> Kit.announce(v, "Already in Gallery, in Movies slash Sev")));
        bar.addView(PhotoViewer.btn(a, "Share", "Share clip " + alt, false, v -> Share.send(a, name, true, saved, v)));
        bar.addView(PhotoViewer.btn(a, "Delete", "Delete clip " + alt, false, v -> PhotoViewer.confirmDelete(a, alt, saved != null, () -> PhotoViewer.IO.execute(() -> {
            String err = saved != null ? (MediaSaver.delete(a, saved) ? null : "Android didn't let me delete it.") : SevScreen.delete(name, true);
            a.runOnUiThread(() -> { Ui.toast(a, err == null ? (saved != null ? "Deleted from Gallery." : "Deleted from Sev's folder.") : err); if (err == null) { vv.stopPlayback(); d.dismiss(); if (onChanged != null) onChanged.run(); } });
        }))));
        bar.addView(PhotoViewer.btn(a, "Close", "Close clip", false, v -> { vv.stopPlayback(); d.dismiss(); }));
        root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        MediaController mc = new MediaController(a);
        mc.setAnchorView(vv);
        vv.setMediaController(mc);
        vv.setOnPreparedListener(mp -> { mp.setLooping(true); msg.setVisibility(View.GONE); vv.start(); });
        vv.setOnErrorListener((mp, w, x) -> { msg.setVisibility(View.VISIBLE); msg.setText("This clip can't be played here."); Kit.announce(msg, "This clip can't be played here."); return true; });
        d.setOnDismissListener(x -> vv.stopPlayback());
        d.setContentView(root);
        d.show();
        if (saved != null) vv.setVideoURI(saved);
        else PhotoViewer.IO.execute(() -> {
            String err = null; java.io.File f = null;
            try { f = SevScreen.cacheVideo(a, name); } catch (SevScreen.ScreenError e) { err = e.getMessage(); }
            final java.io.File ff = f; final String fe = err;
            a.runOnUiThread(() -> { if (ff != null) vv.setVideoPath(ff.getAbsolutePath()); else { msg.setText(fe); Kit.announce(msg, fe); } });
        });
    }

    /** Saves a clip from Sev's folder into Movies/Sev (original file, original 1024x1024 size). */
    static void saveFromSev(Activity a, String name, View v) {
        if (v != null) v.setEnabled(false);
        PhotoViewer.IO.execute(() -> {
            String m;
            try {
                if (MediaSaver.find(a, name, true) != null) m = "Already in your Gallery, in Movies/Sev.";
                else { MediaSaver.save(a, java.nio.file.Files.readAllBytes(SevScreen.cacheVideo(a, name).toPath()), name, true); m = "Saved to your Gallery, in Movies/Sev."; }
            } catch (Exception e) { m = "Couldn't save it: " + e.getMessage(); }
            final String fm = m;
            a.runOnUiThread(() -> { if (v != null) v.setEnabled(true); Ui.toast(a, fm); Kit.announce(v, fm); });
        });
    }
}
