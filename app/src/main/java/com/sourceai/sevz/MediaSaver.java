package com.sourceai.sevz;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Size;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * v0.1.4: "Save to Gallery". Writes a picture into Pictures/Sev (videos into Movies/Sev) through MediaStore, so the Gallery
 * and My Files see it at once. Needs no storage permission on Android 10+ (the app owns what it saves). Lists and deletes
 * only the files Sevz itself saved there.
 */
final class MediaSaver {
    private MediaSaver() {}
    static final String PIC_DIR = "Pictures/Sev/", VID_DIR = "Movies/Sev/";

    static final class Saved {
        final Uri uri; final String name; final long added, size; final boolean video;
        Saved(Uri uri, String name, long added, long size, boolean video) { this.uri = uri; this.name = name; this.added = added; this.size = size; this.video = video; }
    }

    static boolean supported() { return Build.VERSION.SDK_INT >= 29; }

    private static Uri collection(boolean video) {
        return video ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                : MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
    }

    /** The saved copy with this file name, or null. */
    static Uri find(Context c, String name, boolean video) {
        if (!supported()) return null;
        for (Saved s : list(c, video)) if (s.name.equals(name)) return s.uri;
        return null;
    }

    /** Saves bytes into Pictures/Sev (or Movies/Sev). Returns the new (or already saved) item's Uri. */
    static Uri save(Context c, byte[] data, String name, boolean video) throws Exception {
        if (!supported()) throw new Exception("Saving to the Gallery needs Android 10 or newer.");
        Uri have = find(c, name, video);
        if (have != null) return have;
        ContentResolver cr = c.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, PicRef.mime(name));
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, video ? VID_DIR : PIC_DIR);
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri u = cr.insert(collection(video), v);
        if (u == null) throw new Exception("Android didn't let me add it to the Gallery.");
        try {
            try (OutputStream o = cr.openOutputStream(u)) { if (o == null) throw new Exception("couldn't open the Gallery file"); o.write(data); }
            ContentValues done = new ContentValues(); done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            cr.update(u, done, null, null);
            return u;
        } catch (Exception e) {
            try { cr.delete(u, null, null); } catch (Exception ignored) {}
            throw e;
        }
    }

    /** What Sevz saved in Pictures/Sev (or Movies/Sev), newest first. */
    static List<Saved> list(Context c, boolean video) {
        List<Saved> out = new ArrayList<>();
        if (!supported()) return out;
        String[] cols = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.SIZE};
        String sel = MediaStore.MediaColumns.RELATIVE_PATH + "=? AND " + MediaStore.MediaColumns.OWNER_PACKAGE_NAME + "=?";
        String[] args = {video ? VID_DIR : PIC_DIR, c.getPackageName()};
        Uri col = collection(video);
        try (Cursor cur = c.getContentResolver().query(col, cols, sel, args, MediaStore.MediaColumns.DATE_ADDED + " DESC")) {
            if (cur != null) while (cur.moveToNext())
                out.add(new Saved(ContentUris.withAppendedId(col, cur.getLong(0)), cur.getString(1), cur.getLong(2), cur.getLong(3), video));
        } catch (Exception e) { S.t("media list failed " + e); }
        return out;
    }

    static Bitmap thumb(Context c, Uri u, int px) {
        if (!supported()) return null;
        try { return c.getContentResolver().loadThumbnail(u, new Size(px, px), null); } catch (Exception e) { return null; }
    }

    /** Deletes a copy Sevz saved. true when gone. */
    static boolean delete(Context c, Uri u) {
        try { return c.getContentResolver().delete(u, null, null) > 0; }
        catch (SecurityException e) { S.t("media delete refused " + e); return false; }
    }
}
