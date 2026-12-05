package com.sourceai.sevz;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * v0.1.7: lets Share hand ONE picture or clip to the app Kate picks, read-only, from the app's cache folder "share"
 * (content://com.sourceai.sevz.share/&lt;name&gt;). Not exported: other apps can read a file only when Kate shares it
 * (Android grants that single file for that single share). No folders, no "..", nothing outside cache/share.
 */
public class ShareProvider extends ContentProvider {
    static final String AUTH = "com.sourceai.sevz.share";

    static Uri uriFor(File f) { return Uri.parse("content://" + AUTH + "/" + Uri.encode(f.getName())); }

    private File file(Uri u) throws FileNotFoundException {
        String n = u.getLastPathSegment();
        if (n == null || !(PicRef.safe(n) || PicRef.safeVideo(n)) || u.getPathSegments().size() != 1) throw new FileNotFoundException("not shareable");
        File f = new File(new File(getContext().getCacheDir(), "share"), n);
        if (!f.isFile()) throw new FileNotFoundException("gone");
        return f;
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { return PicRef.mime(u.getLastPathSegment()); }

    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        if (mode == null || !mode.equals("r")) throw new FileNotFoundException("read only");
        return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri u, String[] proj, String sel, String[] args, String sort) {
        File f;
        try { f = file(u); } catch (FileNotFoundException e) { return null; }
        String[] cols = proj != null ? proj : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
        }
        c.addRow(row);
        return c;
    }

    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
