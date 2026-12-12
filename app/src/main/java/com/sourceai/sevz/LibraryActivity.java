package com.sourceai.sevz;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.VideoView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * v0.1.4 Library: Saved photos (what Sevz saved to Pictures/Sev), Recent photos (Sev's folder, from Sev's screen),
 * Videos (Sev's animated clips made from his pictures, v0.1.7, plus any video file in Sev's folder or saved by Sevz) and Chats (saved on this tablet).
 * Everything opens, and everything has Delete with a confirmation. TalkBack: each tab says if it's selected and how many
 * items it has; each tile says what the picture is; each button says what it does to which item.
 */
public class LibraryActivity extends Activity {
    @Override public void finish() { super.finish(); Fx.closed(this); }   // v0.1.11: slide out
    static final int SAVED = 0, RECENT = 1, VIDEOS = 2, CHATS = 3;
    static final String[] TABS = {"Saved photos", "Recent photos", "Videos", "Chats"};
    private Kit kit;
    private int tab = RECENT;
    private final Button[] tabBtn = new Button[4];
    private LinearLayout content;
    private static final LruCache<String, Bitmap> thumbs = new LruCache<String, Bitmap>(64 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private int load;   // bumps on every reload so late thumbnails from an old list are dropped

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        S.init(this);
        if (b != null) tab = b.getInt("tab", RECENT);
        else tab = getIntent().getIntExtra("tab", RECENT);
        build();
    }

    @Override protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); o.putInt("tab", tab); }
    @Override protected void onResume() { super.onResume(); if (kit != null) kit.sky.setAnimating(true); }
    @Override protected void onPause() { if (kit != null) kit.sky.setAnimating(false); super.onPause(); }

    private void build() {
        kit = new Kit(this, "Library", this::finish, false);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.addView(tabs);
        kit.body.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        for (int i = 0; i < 4; i++) {
            final int k = i;
            Button b = kit.pill(TABS[i], 1, v -> { tab = k; show(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(0, kit.dpI(4), kit.dpI(8), kit.dpI(8));
            tabs.addView(b, lp);
            tabBtn[i] = b;
        }
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        kit.body.addView(content, new LinearLayout.LayoutParams(-1, -2));
        show();
    }

    private void styleTabs(int[] counts) {
        for (int i = 0; i < 4; i++) {
            boolean sel = i == tab;
            Button b = tabBtn[i];
            if (sel) { b.setBackgroundResource(R.drawable.bg_plasma_button_gold); b.setTextColor(Color.BLACK); b.setTypeface(Typeface.DEFAULT_BOLD); }
            else { b.setBackground(kit.rounded(kit.th.chipBg, kit.th.cardStroke, 14)); b.setTextColor(kit.th.pageText); b.setTypeface(Typeface.DEFAULT); }
            b.setSelected(sel);
            String c = counts != null && counts[i] >= 0 ? ", " + counts[i] + (counts[i] == 1 ? " item" : " items") : "";
            b.setContentDescription(TABS[i] + " tab" + (sel ? ", selected" : "") + (sel ? c : ""));
        }
    }

    private void show() {
        final int my = ++load;
        styleTabs(null);
        content.removeAllViews();
        LinearLayout card = card();
        TextView wait = kit.note(card, "Loading " + TABS[tab].toLowerCase(Locale.US) + "…");
        PhotoViewer.IO.execute(() -> {
            Object data; String err = null;
            try {
                switch (tab) {
                    case SAVED: data = MediaSaver.list(this, false); break;
                    case RECENT: data = SevScreen.pictures(); break;
                    case VIDEOS: {
                        List<SevScreen.Item> v; try { v = SevScreen.videos(); } catch (SevScreen.ScreenError e) { v = null; }
                        data = new Object[]{v, MediaSaver.list(this, true)}; break;
                    }
                    default: data = new ChatStore(getFilesDir()).list();
                }
            } catch (SevScreen.ScreenError e) { data = null; err = e.getMessage(); }
            final Object fd = data; final String fe = err;
            runOnUiThread(() -> { if (my == load) render(fd, fe); });
        });
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(kit.rounded(kit.th.cardBg, kit.th.cardStroke, 18));
        c.setPadding(kit.dpI(4), kit.dpI(4), kit.dpI(4), kit.dpI(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = kit.dpI(6);
        content.addView(c, lp);
        return c;
    }

    private void heading(String s) {
        TextView h = new TextView(this);
        h.setText(s); h.setTextSize(19); h.setTypeface(Ui.serifSC(this));
        h.setTextColor(kit.th.night ? Color.parseColor("#F3D27A") : kit.th.accent);
        h.setShadowLayer(6f, 0, 0, kit.th.captionShadow);
        if (android.os.Build.VERSION.SDK_INT >= 28) h.setAccessibilityHeading(true);
        h.setPadding(kit.dpI(6), kit.dpI(14), 0, kit.dpI(4));
        content.addView(h);
    }

    @SuppressWarnings("unchecked")
    private void render(Object data, String err) {
        content.removeAllViews();
        int[] counts = {-1, -1, -1, -1};
        if (data == null) {
            LinearLayout c = card();
            kit.row(c, "Couldn't load " + TABS[tab].toLowerCase(Locale.US), err, null);
            kit.action(c, "Try again", null, "↻", this::show);
            if (err != null && err.contains("isn't running in Termux")) kit.action(c, "Open Termux", "Copies the start command, then opens Termux", "Open", () -> TermuxLauncher.open(this, content));   // v0.1.9
            styleTabs(counts); Kit.announce(content, "Couldn't load. " + err);
            return;
        }
        switch (tab) {
            case SAVED: {
                List<MediaSaver.Saved> l = (List<MediaSaver.Saved>) data; counts[SAVED] = l.size();
                heading("Saved photos (Pictures/Sev)");
                if (l.isEmpty()) empty(MediaSaver.supported() ? "No saved photos yet. Tap Save to Gallery on any picture from Sev, and it shows up here and in your Gallery." : "Saving to the Gallery needs Android 10 or newer.");
                else grid(l.size(), i -> savedTile(l.get(i)));
                break;
            }
            case RECENT: {
                List<SevScreen.Item> l = (List<SevScreen.Item>) data; counts[RECENT] = l.size();
                heading("Recent photos (Download/Sev)");
                if (l.isEmpty()) empty("No pictures yet. Ask Sev to draw something, for example \"Sevz, draw a red balloon in the galaxy\".");
                else grid(l.size(), i -> recentTile(l.get(i)));
                break;
            }
            case VIDEOS: {
                Object[] two = (Object[]) data;
                List<SevScreen.Item> rec = (List<SevScreen.Item>) two[0];
                List<MediaSaver.Saved> sav = (List<MediaSaver.Saved>) two[1];
                counts[VIDEOS] = (rec == null ? 0 : rec.size()) + sav.size();
                heading("Videos in Sev's folder");
                if (rec == null) empty(SevScreen.NOT_RUNNING);
                else if (rec.isEmpty()) empty("No clips yet. Ask Sev, for example \"Sevz, make a video of a red fox in the snow\". Sev makes a short animated clip from his own pictures (slow zooms and fades; not true AI video). Any video file you put in Download/Sev shows up here too.");
                else { LinearLayout c = card(); for (SevScreen.Item it : rec) videoRow(c, it, null); }
                heading("Saved videos (Movies/Sev)");
                if (sav.isEmpty()) empty("No saved videos.");
                else { LinearLayout c = card(); for (MediaSaver.Saved s : sav) videoRow(c, null, s); }
                break;
            }
            default: {
                List<ChatStore.Session> l = (List<ChatStore.Session>) data; counts[CHATS] = l.size();
                heading("Chats (saved on this tablet)");
                if (l.isEmpty()) empty(S.p().getBoolean("saveChats", true) ? "No saved chats yet. Each conversation with Sevz is kept here." : "Keeping chats is off (Settings → Library and pictures).");
                else { LinearLayout c = card(); for (ChatStore.Session s : l) chatRow(c, s); }
            }
        }
        styleTabs(counts);
        Kit.announce(content, TABS[tab] + ", " + Math.max(0, counts[tab]) + (counts[tab] == 1 ? " item" : " items"));
    }

    private void empty(String text) { LinearLayout c = card(); kit.note(c, text); }

    interface TileMaker { View make(int i); }

    private void grid(int n, TileMaker tm) {
        float wdp = getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density;
        int cols = Math.max(2, Math.min(5, (int) (wdp / 230)));
        LinearLayout row = null;
        for (int i = 0; i < n; i++) {
            if (i % cols == 0) { row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); content.addView(row, new LinearLayout.LayoutParams(-1, -2)); }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMargins(kit.dpI(4), kit.dpI(6), kit.dpI(4), kit.dpI(6));
            row.addView(tm.make(i), lp);
        }
        if (row != null) for (int k = row.getChildCount(); k < cols; k++) { View sp = new View(this); row.addView(sp, new LinearLayout.LayoutParams(0, 1, 1)); }
    }

    static String when(long epochSec) { return new SimpleDateFormat("MMM d, h:mm a", Locale.US).format(new Date(epochSec * 1000L)); }

    private LinearLayout tile(String alt, String sub, ImageView[] out) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setBackground(kit.rounded(kit.th.cardBg, kit.th.cardStroke, 16));
        t.setPadding(kit.dpI(6), kit.dpI(6), kit.dpI(6), kit.dpI(6));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(kit.th.night ? Color.argb(80, 0, 0, 0) : Color.argb(30, 0, 0, 0));
        iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        t.addView(iv, new LinearLayout.LayoutParams(-1, kit.dpI(150)));
        TextView a = new TextView(this); a.setText(alt); a.setTextColor(kit.th.pageText); a.setTextSize(14); a.setMaxLines(2); a.setPadding(kit.dpI(4), kit.dpI(6), kit.dpI(4), 0);
        a.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        t.addView(a);
        TextView s = new TextView(this); s.setText(sub); s.setTextColor(kit.th.pageSub); s.setTextSize(12); s.setPadding(kit.dpI(4), 0, kit.dpI(4), kit.dpI(4));
        s.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        t.addView(s);
        out[0] = iv;
        return t;
    }

    private LinearLayout buttons(LinearLayout t) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        t.addView(b, new LinearLayout.LayoutParams(-1, -2));
        return b;
    }

    private void addBtn(LinearLayout row, String text, String desc, int kind, View.OnClickListener on) {
        Button b = kit.pill(text, kind, on);
        b.setTextSize(13.5f);
        b.setPadding(kit.dpI(8), 0, kit.dpI(8), 0);
        b.setContentDescription(desc);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(kit.dpI(2), kit.dpI(2), kit.dpI(2), 0);
        row.addView(b, lp);
    }

    private View recentTile(SevScreen.Item it) {
        ImageView[] iv = new ImageView[1];
        String sub = when(it.mtime);
        LinearLayout t = tile(it.alt, sub, iv);
        View opener = (View) iv[0];
        opener.setOnClickListener(v -> PhotoViewer.showSev(this, it.name, this::show));
        LinearLayout b = buttons(t);
        addBtn(b, "Open", "Open " + it.alt + " full screen", 1, v -> PhotoViewer.showSev(this, it.name, this::show));
        addBtn(b, "Save", "Save " + it.alt + " to Gallery", 0, v -> PhotoViewer.saveFromSev(this, it.name, v, null));
        addBtn(b, "Delete", "Delete " + it.alt, 2, v -> PhotoViewer.confirmDelete(this, it.alt, false, () -> PhotoViewer.IO.execute(() -> {
            String err = SevScreen.delete(it.name, false);
            runOnUiThread(() -> { Ui.toast(this, err == null ? "Deleted." : err); if (err == null) { thumbs.remove("r:" + it.name); show(); } });
        })));
        loadThumb("r:" + it.name, iv[0], () -> PhotoViewer.decode(SevScreen.fetch(it.name), 360));
        return t;
    }

    private View savedTile(MediaSaver.Saved s) {
        ImageView[] iv = new ImageView[1];
        String alt = PicRef.alt(s.name);
        LinearLayout t = tile(alt, "Saved " + when(s.added), iv);
        iv[0].setOnClickListener(v -> PhotoViewer.showSaved(this, s, this::show));
        LinearLayout b = buttons(t);
        addBtn(b, "Open", "Open " + alt + " full screen", 1, v -> PhotoViewer.showSaved(this, s, this::show));
        addBtn(b, "Delete", "Delete " + alt + " from Gallery", 2, v -> PhotoViewer.confirmDelete(this, alt, true, () -> PhotoViewer.IO.execute(() -> {
            boolean ok = MediaSaver.delete(this, s.uri);
            runOnUiThread(() -> { Ui.toast(this, ok ? "Deleted from Gallery." : "Android didn't let me delete it."); if (ok) { thumbs.remove("s:" + s.uri); show(); } });
        })));
        loadThumb("s:" + s.uri, iv[0], () -> { Bitmap bm = MediaSaver.thumb(this, s.uri, 720); return bm != null ? bm : PhotoViewer.decodeUri(this, s.uri, 720); });
        return t;
    }

    interface Loader { Bitmap load() throws Exception; }

    private void loadThumb(String key, ImageView iv, Loader l) {
        Bitmap c = thumbs.get(key);
        if (c != null) { iv.setImageBitmap(c); return; }
        final int my = load;
        PhotoViewer.IO.execute(() -> {
            Bitmap b = null;
            try { b = l.load(); } catch (Throwable ignored) {}
            final Bitmap fb = b;
            runOnUiThread(() -> { if (fb != null) { thumbs.put(key, fb); if (my == load) iv.setImageBitmap(fb); } });
        });
    }

    private void videoRow(LinearLayout card, SevScreen.Item it, MediaSaver.Saved s) {
        final String name = it != null ? it.name : s.name;
        final String alt = PicRef.alt(name);
        long size = it != null ? it.size : s.size;
        String sub = (it != null ? when(it.mtime) : "Saved " + when(s.added)) + (size > 0 ? String.format(Locale.US, " · %.1f MB", size / 1048576.0) : "");
        LinearLayout r = kit.row(card, alt, sub, null);
        r.setContentDescription("Video: " + alt + ". " + sub);
        r.setFocusable(true);
        LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.HORIZONTAL);
        b.setPadding(kit.dpI(10), 0, kit.dpI(10), kit.dpI(10));
        card.addView(b, new LinearLayout.LayoutParams(-1, -2));
        addBtn(b, "Play", "Play " + alt, 1, v -> { if (it != null) ClipViewer.showSev(this, name, this::show); else ClipViewer.showSaved(this, s, this::show); });   // v0.1.7: same viewer as the chat (Save, Share, Delete)
        addBtn(b, "Share", "Share " + alt, 1, v -> Share.send(this, name, true, s != null ? s.uri : null, v));
        if (it != null) addBtn(b, "Save", "Save " + alt + " to Gallery", 0, v -> {
            v.setEnabled(false);
            PhotoViewer.IO.execute(() -> {
                String m;
                try { MediaSaver.save(this, SevScreen.fetchVideo(name), name, true); m = "Saved to your Gallery, in Movies/Sev."; }
                catch (Exception e) { m = "Couldn't save it: " + e.getMessage(); }
                final String fm = m;
                runOnUiThread(() -> { v.setEnabled(true); Ui.toast(this, fm); Kit.announce(v, fm); });
            });
        });
        addBtn(b, "Delete", "Delete " + alt, 2, v -> PhotoViewer.confirmDelete(this, alt, s != null, () -> PhotoViewer.IO.execute(() -> {
            String err = s != null ? (MediaSaver.delete(this, s.uri) ? null : "Android didn't let me delete it.") : SevScreen.delete(name, true);
            runOnUiThread(() -> { Ui.toast(this, err == null ? "Deleted." : err); if (err == null) show(); });
        })));
    }

    private void playVideo(String alt, Uri u) {
        final Dialog d = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        Fx.dialog(d);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        VideoView vv = new VideoView(this);
        vv.setContentDescription("Video: " + alt);
        root.addView(vv, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        Button close = PhotoViewer.btn(this, "Close", "Close video", false, v -> { vv.stopPlayback(); d.dismiss(); });
        root.addView(close, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END));
        MediaController mc = new MediaController(this);
        mc.setAnchorView(vv);
        vv.setMediaController(mc);
        vv.setVideoURI(u);
        vv.setOnPreparedListener(mp -> vv.start());
        vv.setOnErrorListener((mp, w, x) -> { Ui.toast(this, "This video can't be played here."); return true; });
        d.setOnDismissListener(x -> vv.stopPlayback());
        d.setContentView(root);
        d.show();
    }

    private void chatRow(LinearLayout card, ChatStore.Session s) {
        String sub = when(s.started / 1000L) + " · " + s.count + (s.count == 1 ? " message" : " messages");
        LinearLayout r = kit.row(card, s.title, sub, null);
        r.setContentDescription("Chat: " + s.title + ". " + sub);
        r.setFocusable(true);
        LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.HORIZONTAL);
        b.setPadding(kit.dpI(10), 0, kit.dpI(10), kit.dpI(10));
        card.addView(b, new LinearLayout.LayoutParams(-1, -2));
        addBtn(b, "Open", "Open chat " + s.title, 1, v -> openChat(s));
        addBtn(b, "Delete", "Delete chat " + s.title, 2, v -> new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Delete this chat?").setMessage("“" + s.title + "” (" + sub + ") will be deleted from this tablet. This can't be undone.")
                .setPositiveButton("Delete", (dd, w) -> { boolean ok = new ChatStore(getFilesDir()).delete(s.id); Ui.toast(this, ok ? "Chat deleted." : "Couldn't delete it."); show(); })
                .setNegativeButton("Cancel", null).show());
    }

    private void openChat(ChatStore.Session s) {
        List<String[]> msgs = new ChatStore(getFilesDir()).messages(s.id);
        ScrollView sv = new ScrollView(this);
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(kit.dpI(16), kit.dpI(8), kit.dpI(16), kit.dpI(8));
        sv.addView(l);
        SimpleDateFormat f = new SimpleDateFormat("h:mm a", Locale.US);
        for (String[] m : msgs) {
            boolean me = "me".equals(m[0]);
            TextView t = new TextView(this);
            long tm = 0; try { tm = Long.parseLong(m[2]); } catch (Exception ignored) {}
            t.setText((me ? "You" : "Sevz") + (tm > 0 ? "  ·  " + f.format(new Date(tm)) : "") + "\n" + m[1]);
            t.setTextSize(15); t.setTextColor(me ? Color.parseColor("#B8F0FF") : Color.parseColor("#F4E4C1"));
            t.setPadding(0, kit.dpI(8), 0, kit.dpI(8));
            l.addView(t);
        }
        if (msgs.isEmpty()) { TextView t = new TextView(this); t.setText("This chat is empty."); t.setTextColor(Color.WHITE); l.addView(t); }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert).setTitle(s.title).setView(sv).setPositiveButton("Close", null).show();
    }
}
