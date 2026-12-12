package com.sourceai.sevz;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.util.Collections;
import java.util.List;

/** v0.1.12: Memory page. What Sev remembers about Kate: view, add, edit, delete. Encrypted on this tablet only. */
public class MemoryActivity extends Activity {
    @Override public void finish() { super.finish(); Fx.closed(this); }
    @Override protected void onCreate(Bundle b) { super.onCreate(b); S.init(this); }
    @Override protected void onResume() { super.onResume(); build(); LockOverlay.guard(this, null); }

    private AlertDialog.Builder dlg() { return new AlertDialog.Builder(this, R.style.SevzDialog); }

    private void build() {
        LinearLayout l = Ui.page(this, "Memory");
        Ui.note(this, l, "What Sev remembers about you across days. Kept only on this tablet, encrypted with an Android Keystore key, never backed up. "
                + "With each message, the few notes that share words with it (about 300 tokens at most) go to Sev core on this tablet. "
                + "Passwords, PINs, codes and card numbers are never saved. Long-press any message in the chat and tap \"Remember this\" to add it.");
        Ui.btn(this, l, "＋ Add a memory", Ui.theme(this).dialogAccent, v -> editor(null, ""));
        List<MemoryRank.Item> items = MemoryStore.all();
        Collections.reverse(items);
        if (items.isEmpty()) Ui.note(this, l, "Nothing saved yet.");
        for (final MemoryRank.Item it : items) {
            Ui.note(this, l, "• " + it.text);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            l.addView(row);
            Ui.btn(this, row, "Edit", Ui.theme(this).dialogAccent, v -> editor(it.id, it.text)).setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
            Ui.btn(this, row, "Delete", 0xFFE05A5A, v -> dlg().setMessage("Delete this memory?\n\n" + it.text)
                    .setPositiveButton("Delete", (d, w) -> { MemoryStore.delete(it.id); build(); }).setNegativeButton("Cancel", null).show()).setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        }
        if (!items.isEmpty()) Ui.btn(this, l, "Delete all memories", 0xFFE05A5A, v -> dlg().setMessage("Delete everything Sev remembers about you? This can't be undone.")
                .setPositiveButton("Delete all", (d, w) -> { MemoryStore.deleteAll(); build(); }).setNegativeButton("Cancel", null).show());
    }

    private void editor(final String id, String text) {
        final EditText e = new EditText(this);
        e.setText(text); e.setMinLines(2);
        dlg().setTitle(id == null ? "Add a memory" : "Edit memory").setView(e)
                .setPositiveButton("Save", (d, w) -> {
                    String s = e.getText().toString();
                    String err = id == null ? MemoryStore.add(s) : MemoryStore.edit(id, s);
                    if (err != null) Ui.toast(this, err);
                    build();
                }).setNegativeButton("Cancel", null).show();
    }
}
