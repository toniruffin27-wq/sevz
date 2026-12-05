package com.sourceai.sevz;

import android.graphics.Canvas;
import android.graphics.Paint;

/** A swappable set of decorative background motifs (line art). */
public interface MotifSet {
    /** Draw on the chat-area backdrop (w x h px). The paint is a stroke paint already coloured and faded. */
    void drawChat(Canvas c, int w, int h, Paint stroke, float density);
    /** Draw on the lock-screen backdrop. */
    void drawLock(Canvas c, int w, int h, Paint stroke, float density);
}
