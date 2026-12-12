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
 * 0.1.29: FileProvider-style read-only provider for exactly one file, cache/update/sevz-update.apk, handed
 * to Android's package installer with a one-time read grant. Not exported; nothing else is reachable.
 */
public class UpdateProvider extends ContentProvider {
    static final String AUTH = "com.sourceai.sevz.update";
    static final String NAME = "sevz-update.apk";
    static final Uri URI = Uri.parse("content://" + AUTH + "/" + NAME);
    static File file(android.content.Context c) { return new File(new File(c.getCacheDir(), "update"), NAME); }

    private File resolve(Uri u) throws FileNotFoundException {
        if (u == null || u.getPathSegments().size() != 1 || !NAME.equals(u.getLastPathSegment())) throw new FileNotFoundException("not available");
        File f = file(getContext()); if (!f.isFile()) throw new FileNotFoundException("gone"); return f;
    }
    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { return "application/vnd.android.package-archive"; }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("read only");
        return ParcelFileDescriptor.open(resolve(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri u, String[] proj, String sel, String[] args, String sort) {
        File f; try { f = resolve(u); } catch (FileNotFoundException e) { return null; }
        String[] cols = proj != null ? proj : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols, 1); Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) { if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName(); else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length(); }
        c.addRow(row); return c;
    }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
