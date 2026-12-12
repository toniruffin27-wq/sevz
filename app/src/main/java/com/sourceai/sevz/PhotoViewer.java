package com.sourceai.sevz;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** v0.1.4: full-screen picture with pinch-to-zoom (double tap resets), Save to Gallery, Share (v0.1.7), Delete (with a confirm) and Close. */
final class PhotoViewer {
    private PhotoViewer() {}
    static final ExecutorService IO = Executors.newFixedThreadPool(2);

    /** Decodes at most ~maxPx on the long edge (big pictures don't run the tablet out of memory). */
    static Bitmap decode(byte[] b, int maxPx) {
        if (b == null) return null;
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(b, 0, b.length, o);
        int s = 1; while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= maxPx) s *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options(); d.inSampleSize = s; d.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888; d.inDither = false; d.inScaled = false;   // v0.1.21: crisp full-colour 4K decode
        return BitmapFactory.decodeByteArray(b, 0, b.length, d);
    }

    static Bitmap decodeUri(Activity a, Uri u, int maxPx) {
        try (java.io.InputStream in = a.getContentResolver().openInputStream(u)) {
            return decode(SevScreen.readAll(in, SevScreen.MAX_BYTES), maxPx);
        } catch (Exception e) { return null; }
    }

    /** v0.1.24: a web picture (web-....jpg) lives in Sevz's own picture cache; everything else is on Sev's screen. */
    static byte[] fetchAny(String name) throws SevScreen.ScreenError {
        if (WebPics.isWebName(name)) {
            try { return java.nio.file.Files.readAllBytes(new java.io.File(new java.io.File(S.app.getFilesDir(), "sevz_pics"), name).toPath()); }
            catch (Exception e) { throw new SevScreen.ScreenError("That web picture isn't on this tablet any more."); }
        }
        return SevScreen.fetch(name);
    }

    /** A picture in Sev's folder (loaded from Sev's screen). */
    static void showSev(Activity a, String name, Runnable onChanged) { show(a, name, null, onChanged); }

    /** A picture Sevz saved to the Gallery. */
    static void showSaved(Activity a, MediaSaver.Saved s, Runnable onChanged) { show(a, s.name, s.uri, onChanged); }

    private static void show(Activity a, String name, Uri saved, Runnable onChanged) {
        final Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        Fx.dialog(d);
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(Color.BLACK);
        final ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        String alt = WebPics.isWebName(name) ? WebPics.alt(name) : PicRef.alt(name);
        iv.setContentDescription("Picture: " + alt + ". Pinch to zoom, double tap to reset.");
        root.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        final TextView msg = new TextView(a);
        msg.setText("Loading the picture…"); msg.setTextColor(Color.WHITE); msg.setTextSize(18); msg.setGravity(Gravity.CENTER);
        root.addView(msg, new FrameLayout.LayoutParams(-1, -1));

        // pinch zoom + pan; double tap resets
        final float[] st = {1f, 0, 0, 0, 0};   // scale, lastX, lastY, tx, ty
        final ScaleGestureDetector sg = new ScaleGestureDetector(a, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector g) { st[0] = Math.max(1f, Math.min(6f, st[0] * g.getScaleFactor())); iv.setScaleX(st[0]); iv.setScaleY(st[0]); return true; }
        });
        final android.view.GestureDetector gd = new android.view.GestureDetector(a, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) { st[0] = 1f; iv.setScaleX(1f); iv.setScaleY(1f); iv.setTranslationX(0); iv.setTranslationY(0); return true; }
            @Override public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (st[0] > 1f) { iv.setTranslationX(iv.getTranslationX() - dx); iv.setTranslationY(iv.getTranslationY() - dy); }
                return true;
            }
        });
        iv.setOnTouchListener((v, e) -> { sg.onTouchEvent(e); gd.onTouchEvent(e); return true; });

        LinearLayout top = new LinearLayout(a);
        top.setBackgroundColor(Color.argb(150, 0, 0, 0));
        top.setPadding(24, 16, 24, 16);
        TextView title = new TextView(a);
        title.setText(alt); title.setTextColor(Color.parseColor("#F3D27A")); title.setTextSize(18);
        top.addView(title);
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        bar.setBackgroundColor(Color.argb(170, 0, 0, 0));
        bar.setPadding(16, 16, 16, 24);
        if (saved == null) bar.addView(btn(a, "Save to Gallery", "Save " + alt + " to Gallery", true, v -> saveFromSev(a, name, v, onChanged)));
        else bar.addView(btn(a, "In Gallery ✓", "Already saved in Gallery, Pictures/Sev", false, v -> Kit.announce(v, "Already in Gallery, in Pictures slash Sev")));
        bar.addView(btn(a, "Share", "Share " + alt, false, v -> Share.send(a, name, false, saved, v)));   // v0.1.7
        bar.addView(btn(a, "Delete", "Delete " + alt, false, v -> confirmDelete(a, alt, saved != null, () -> {
            if (saved != null) {
                IO.execute(() -> { boolean ok = MediaSaver.delete(a, saved); a.runOnUiThread(() -> { Ui.toast(a, ok ? "Deleted from Gallery." : "Android didn't let me delete it."); if (ok) { d.dismiss(); if (onChanged != null) onChanged.run(); } }); });
            } else {
                IO.execute(() -> { String err = WebPics.isWebName(name) ? (new java.io.File(new java.io.File(S.app.getFilesDir(), "sevz_pics"), name).delete() ? null : "Couldn't delete it.") : SevScreen.delete(name, false); a.runOnUiThread(() -> { Ui.toast(a, err == null ? "Deleted from Sev's folder." : err); if (err == null) { d.dismiss(); if (onChanged != null) onChanged.run(); } }); });
            }
        })));
        bar.addView(btn(a, "Close", "Close picture", false, v -> d.dismiss()));
        root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        d.setContentView(root);
        d.show();
        IO.execute(() -> {
            Bitmap b = null; String err = null;
            try { b = saved != null ? decodeUri(a, saved, 2400) : decode(fetchAny(name), 2400); }
            catch (SevScreen.ScreenError e) { err = e.getMessage(); }
            catch (OutOfMemoryError e) { err = "The picture is too big to show."; }
            final Bitmap fb = b; final String fe = err;
            a.runOnUiThread(() -> {
                if (fb != null) { iv.setImageBitmap(fb); msg.setVisibility(View.GONE); }
                else { msg.setText(fe != null ? fe : "Couldn't open this picture."); Kit.announce(msg, msg.getText().toString()); }
            });
        });
    }

    static Button btn(Activity a, String text, String desc, boolean gold, View.OnClickListener on) {
        Button b = new Button(a);
        b.setText(text); b.setAllCaps(false); b.setTextSize(16);
        b.setContentDescription(desc);
        b.setMinHeight(Ui.dpI(a, 52)); b.setMinimumHeight(Ui.dpI(a, 52));
        b.setPadding(Ui.dpI(a, 18), 0, Ui.dpI(a, 18), 0);
        if (gold) { b.setBackgroundResource(R.drawable.bg_plasma_button_gold); b.setTextColor(Color.BLACK); }
        else { b.setBackgroundResource(R.drawable.bg_plasma_button); b.setTextColor(Color.parseColor("#F4E4C1")); }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dpI(a, 6), 0, Ui.dpI(a, 6), 0);
        b.setLayoutParams(lp);
        b.setOnClickListener(on);
        return b;
    }

    /** Saves a picture from Sev's folder into Pictures/Sev and says so (toast + TalkBack). */
    static void saveFromSev(Activity a, String name, View v, Runnable onChanged) {
        if (v != null) v.setEnabled(false);
        IO.execute(() -> {
            String done;
            try {
                boolean had = MediaSaver.find(a, name, false) != null;
                if (had) done = "Already in your Gallery, in Pictures/Sev.";
                else {
                    MediaSaver.save(a, fetchAny(name), name, false);   // original bytes, original size (no upscaling)
                    done = "Saved to your Gallery, in Pictures/Sev.";
                }
            } catch (Exception e) { done = "Couldn't save it: " + e.getMessage(); }
            final String m = done;
            a.runOnUiThread(() -> { if (v != null) v.setEnabled(true); Ui.toast(a, m); Kit.announce(v, m); if (onChanged != null) onChanged.run(); });
        });
    }

    static void confirmDelete(Activity a, String what, boolean fromGallery, Runnable yes) {
        new AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Delete this?")
                .setMessage("“" + what + "” will be deleted " + (fromGallery ? "from your Gallery (Pictures/Sev)" : "from Sev's folder on this tablet") + ". This can't be undone.")
                .setPositiveButton("Delete", (d, w) -> yes.run())
                .setNegativeButton("Cancel", null).show();
    }
}
