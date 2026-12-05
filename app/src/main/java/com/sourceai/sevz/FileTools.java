package com.sourceai.sevz;

import android.graphics.BitmapFactory;
import android.graphics.pdf.PdfRenderer;
import android.media.ExifInterface;
import android.os.Environment;
import android.os.ParcelFileDescriptor;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Inflater;

/** Phone file abilities. Nothing is ever permanently deleted: "delete" moves to /sdcard/Sevz Trash. */
public final class FileTools {
    private FileTools() {}

    static File root() { return Environment.getExternalStorageDirectory(); }
    static File trash() { File t = new File(root(), "Sevz Trash"); t.mkdirs(); return t; }

    public static boolean hasAccess() { return android.os.Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager(); }

    static File resolve(String path) {
        if (path == null || path.trim().isEmpty()) return root();
        path = path.trim();
        if (path.startsWith("~/")) path = path.substring(2);
        File f = new File(path);
        if (!f.isAbsolute()) f = new File(root(), path);
        return f;
    }

    static String rel(File f) {
        String r = root().getAbsolutePath();
        String p = f.getAbsolutePath();
        return p.startsWith(r) ? "/sdcard" + p.substring(r.length()) : p;
    }

    static String typeOf(String name) {
        String n = name.toLowerCase(Locale.US);
        if (n.matches(".*\\.(jpg|jpeg|png|gif|webp|heic|heif|bmp)$")) return "image";
        if (n.endsWith(".pdf")) return "pdf";
        if (n.matches(".*\\.(txt|md|csv|json|xml|html|htm|log|ini|yaml|yml|rtf)$")) return "text";
        if (n.matches(".*\\.(doc|docx|odt|xls|xlsx|ppt|pptx|pages|numbers|key)$")) return "doc";
        if (n.matches(".*\\.(mp3|m4a|wav|ogg|aac|flac|opus)$")) return "audio";
        if (n.matches(".*\\.(mp4|mov|mkv|webm|3gp|avi)$")) return "video";
        if (n.matches(".*\\.(apk|zip|rar|7z|tar|gz)$")) return "archive";
        return "other";
    }

    static final SimpleDateFormat DF = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);

    static String size(long b) { return b < 1024 ? b + " B" : b < 1048576 ? String.format(Locale.US, "%.1f KB", b / 1024.0) : String.format(Locale.US, "%.1f MB", b / 1048576.0); }

    public static String list(String path, String query, String type, int days, int limit, boolean recursive) {
        if (!hasAccess()) return "All-files access isn't granted yet. Ask her to allow it: Sevz Settings → All files access.";
        File base = resolve(path);
        if (!base.exists()) return "No such folder: " + rel(base);
        if (limit <= 0) limit = 40;
        long since = days > 0 ? System.currentTimeMillis() - days * 86400000L : 0;
        String q = query == null ? "" : query.toLowerCase(Locale.US).trim();
        List<File> out = new ArrayList<>();
        walk(base, q, type, since, limit, recursive || !q.isEmpty() || (type != null && !type.isEmpty() && !"any".equals(type)) || days > 0, 0, out);
        java.util.Collections.sort(out, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        if (out.isEmpty()) return "Nothing found in " + rel(base) + (q.isEmpty() ? "" : " matching '" + query + "'") + ".";
        StringBuilder sb = new StringBuilder();
        for (File f : out) sb.append(f.isDirectory() ? "[folder] " : "[" + typeOf(f.getName()) + "] ").append(rel(f))
                .append(f.isDirectory() ? "" : "  " + size(f.length())).append("  modified ").append(DF.format(new Date(f.lastModified()))).append('\n');
        if (out.size() >= limit) sb.append("(first ").append(limit).append(" results)");
        return sb.toString();
    }

    private static void walk(File dir, String q, String type, long since, int limit, boolean recursive, int depth, List<File> out) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (out.size() >= limit * 4) return;
            String name = f.getName();
            if (name.startsWith(".")) continue;
            boolean match = (q.isEmpty() || name.toLowerCase(Locale.US).contains(q))
                    && (type == null || type.isEmpty() || "any".equals(type) || (!f.isDirectory() && typeOf(name).equals(type)) || ("folder".equals(type) && f.isDirectory()))
                    && (since == 0 || f.lastModified() >= since);
            if (match) out.add(f);
            if (f.isDirectory() && recursive && depth < 12 && !(depth == 0 && name.equals("Android"))) walk(f, q, type, since, limit, true, depth + 1, out);
        }
    }

    public static String read(String path, int maxChars) throws Exception {
        if (!hasAccess()) return "All-files access isn't granted yet.";
        File f = resolve(path);
        if (!f.isFile()) return "No such file: " + rel(f);
        if (maxChars <= 0) maxChars = 12000;
        String t = typeOf(f.getName());
        if ("image".equals(t)) return imageInfo(f);
        if ("pdf".equals(t)) return pdf(f, maxChars);
        if ("text".equals(t) || f.length() < 200000 && looksText(f)) {
            String s = new String(readBytes(f, maxChars * 4), "UTF-8");
            if (s.length() > maxChars) s = s.substring(0, maxChars) + "\n…(truncated)";
            return "File " + rel(f) + " (" + size(f.length()) + "):\n" + s;
        }
        return "File " + rel(f) + " is a " + t + " file (" + size(f.length()) + "); Sevz v0.1 can't read its contents. Name, size and date only.";
    }

    static boolean looksText(File f) {
        try { byte[] b = readBytes(f, 2000); for (byte x : b) if (x == 0) return false; return true; } catch (Exception e) { return false; }
    }

    static byte[] readBytes(File f, int max) throws Exception {
        try (InputStream is = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384]; int n; int total = 0;
            while ((n = is.read(buf)) > 0 && total < max) { bo.write(buf, 0, n); total += n; }
            return bo.toByteArray();
        }
    }

    static String imageInfo(File f) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        StringBuilder sb = new StringBuilder("Image " + rel(f) + ": " + o.outWidth + "x" + o.outHeight + ", " + o.outMimeType + ", " + size(f.length())
                + ", modified " + DF.format(new Date(f.lastModified())));
        try {
            ExifInterface e = new ExifInterface(f.getAbsolutePath());
            String[][] tags = {{ExifInterface.TAG_DATETIME, "taken"}, {ExifInterface.TAG_MAKE, "camera make"}, {ExifInterface.TAG_MODEL, "camera model"}};
            for (String[] t : tags) { String v = e.getAttribute(t[0]); if (v != null) sb.append(", ").append(t[1]).append(' ').append(v); }
            float[] ll = new float[2];
            if (e.getLatLong(ll)) sb.append(", has GPS location");
        } catch (Exception ignored) {}
        return sb.append(". (Sevz v0.1 reads image details, not what's in the picture.)").toString();
    }

    /** PdfRenderer for the page count, plus best-effort text from the content streams (Tj/TJ operators). */
    static String pdf(File f, int maxChars) throws Exception {
        int pages = -1;
        try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); PdfRenderer r = new PdfRenderer(fd)) { pages = r.getPageCount(); }
        catch (Exception ignored) {}
        String text = pdfText(readBytes(f, 20 * 1048576));
        if (text.length() > maxChars) text = text.substring(0, maxChars) + "\n…(truncated)";
        return "PDF " + rel(f) + ": " + (pages >= 0 ? pages + " page(s), " : "") + size(f.length()) + "\n"
                + (text.trim().isEmpty() ? "(No extractable text: it may be scanned images. Sevz v0.1 has no OCR.)" : text);
    }

    static String pdfText(byte[] pdf) {
        StringBuilder out = new StringBuilder();
        String s = new String(pdf, java.nio.charset.StandardCharsets.ISO_8859_1);
        Matcher m = Pattern.compile("stream\\r?\\n").matcher(s);
        int pos = 0;
        while (m.find(pos)) {
            int start = m.end();
            int end = s.indexOf("endstream", start);
            if (end < 0) break;
            String dict = s.substring(Math.max(0, m.start() - 300), m.start());
            byte[] data = java.util.Arrays.copyOfRange(pdf, start, end);
            String content;
            if (dict.contains("/FlateDecode")) { content = inflate(data); if (content == null) { pos = end; continue; } }
            else content = new String(data, java.nio.charset.StandardCharsets.ISO_8859_1);
            extractOps(content, out);
            pos = end + 9;
            if (out.length() > 200000) break;
        }
        return out.toString().replaceAll("[ \\t]+", " ").trim();
    }

    static String inflate(byte[] d) {
        try {
            Inflater inf = new Inflater(); inf.setInput(d);
            ByteArrayOutputStream bo = new ByteArrayOutputStream(); byte[] buf = new byte[8192];
            while (!inf.finished()) { int n = inf.inflate(buf); if (n == 0) { if (inf.needsInput() || inf.needsDictionary()) break; } bo.write(buf, 0, n); }
            inf.end();
            return new String(bo.toByteArray(), java.nio.charset.StandardCharsets.ISO_8859_1);
        } catch (Exception e) { return null; }
    }

    static final Pattern TJ = Pattern.compile("\\((.*?)(?<!\\\\)\\)\\s*Tj|\\[(.*?)\\]\\s*TJ|(T\\*|ET|Td|TD)", Pattern.DOTALL);
    static final Pattern STR = Pattern.compile("\\((.*?)(?<!\\\\)\\)", Pattern.DOTALL);

    static void extractOps(String c, StringBuilder out) {
        Matcher m = TJ.matcher(c);
        while (m.find()) {
            if (m.group(1) != null) out.append(unesc(m.group(1)));
            else if (m.group(2) != null) { Matcher sm = STR.matcher(m.group(2)); while (sm.find()) out.append(unesc(sm.group(1))); }
            else if ("ET".equals(m.group(3)) || "T*".equals(m.group(3))) out.append('\n');
            else out.append(' ');
        }
    }

    static String unesc(String s) { return s.replace("\\(", "(").replace("\\)", ")").replace("\\n", "\n").replace("\\\\", "\\"); }

    public static String mkdir(String path) {
        File f = resolve(path);
        if (f.isDirectory()) return "Folder already exists: " + rel(f);
        return f.mkdirs() ? "Created folder " + rel(f) : "Couldn't create " + rel(f);
    }

    /** Move or rename. Caller has already gotten her confirmation. Never overwrites silently. */
    public static String move(String from, String to, boolean overwriteApproved) {
        File a = resolve(from), b = resolve(to);
        if (!a.exists()) return "No such file: " + rel(a);
        if (b.isDirectory()) b = new File(b, a.getName());
        if (b.exists()) {
            if (!overwriteApproved) return "BLOCKED: " + rel(b) + " already exists.";
            File t = new File(trash(), System.currentTimeMillis() + "_" + b.getName());
            if (!b.renameTo(t)) return "Couldn't move the existing " + rel(b) + " to Sevz Trash, so nothing was changed.";
        }
        if (b.getParentFile() != null) b.getParentFile().mkdirs();
        return a.renameTo(b) ? "Moved " + rel(a) + " → " + rel(b) : "Couldn't move " + rel(a);
    }

    public static String toTrash(String path) {
        File a = resolve(path);
        if (!a.exists()) return "No such file: " + rel(a);
        File t = new File(trash(), System.currentTimeMillis() + "_" + a.getName());
        return a.renameTo(t) ? "Moved " + rel(a) + " to Sevz Trash (" + rel(t) + "). Nothing was permanently deleted." : "Couldn't move " + rel(a) + " to Sevz Trash.";
    }

    static boolean exists(String path) { return resolve(path).exists(); }
    static String destOf(String from, String to) { File a = resolve(from), b = resolve(to); if (b.isDirectory()) b = new File(b, a.getName()); return rel(b) + (b.exists() ? " (EXISTS: would be replaced; the old one goes to Sevz Trash)" : ""); }
    static boolean destExists(String from, String to) { File a = resolve(from), b = resolve(to); if (b.isDirectory()) b = new File(b, a.getName()); return b.exists(); }
}
