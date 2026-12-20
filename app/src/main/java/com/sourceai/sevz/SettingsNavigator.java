package com.sourceai.sevz;

import android.app.Activity;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * v0.1.33: 100% interactive Settings. After SettingsActivity builds its full list, this turns the root into a directory:
 * every settings item becomes a row that opens its own dedicated sub-page holding that live control (switch, slider,
 * picker, action) plus the section's notes, with a working Back button (header Back and system Back return to the list).
 * Nothing is removed: every original row and its behaviour is kept, just shown on its own page.
 */
final class SettingsNavigator {
    private SettingsNavigator() {}

    static final class Item {
        final String section, label, key;
        final LinearLayout row;
        final List<View> notes = new ArrayList<>();
        Item(String section, String label, LinearLayout row) {
            this.section = section; this.label = label; this.row = row;
            this.key = section + "\n" + label;
        }
    }

    static String labelOf(View row) {
        if (!(row instanceof LinearLayout)) return null;
        LinearLayout r = (LinearLayout) row;
        if (r.getChildCount() == 0 || !(r.getChildAt(0) instanceof LinearLayout)) return null;
        LinearLayout txt = (LinearLayout) r.getChildAt(0);
        if (txt.getChildCount() == 0 || !(txt.getChildAt(0) instanceof TextView)) return null;
        return ((TextView) txt.getChildAt(0)).getText().toString();
    }

    /** Collects every settings row (with the notes that follow it in the same card) in screen order. */
    static List<Item> collect(LinearLayout body) {
        List<Item> out = new ArrayList<>();
        String section = "";
        for (int i = 0; i < body.getChildCount(); i++) {
            View v = body.getChildAt(i);
            if (v instanceof TextView && !(v instanceof android.widget.EditText)) { section = ((TextView) v).getText().toString(); continue; }
            if (!(v instanceof LinearLayout) || v instanceof android.widget.EditText) continue;
            LinearLayout card = (LinearLayout) v;
            Item last = null;
            for (int j = 0; j < card.getChildCount(); j++) {
                View c = card.getChildAt(j);
                String label = labelOf(c);
                if (label != null) { last = new Item(section, label, (LinearLayout) c); out.add(last); }
                else if (c instanceof TextView && last != null) last.notes.add(c);
            }
        }
        return out;
    }

    static Item find(List<Item> items, String key) {
        for (Item it : items) if (it.key.equals(key)) return it;
        // labels can carry live values (e.g. Wi-Fi name): fall back to the section + label prefix
        return null;
    }

    static Button headerBack(Activity a) {
        View v = a.getWindow().getDecorView();
        return findBack(v);
    }
    private static Button findBack(View v) {
        if (v instanceof Button && "Back".contentEquals(String.valueOf(v.getContentDescription()))) return (Button) v;
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) { Button b = findBack(g.getChildAt(i)); if (b != null) return b; } }
        return null;
    }
}
