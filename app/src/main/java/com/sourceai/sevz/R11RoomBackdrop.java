package com.sourceai.sevz;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import java.io.InputStream;

/** r11 backdrop: composite built from Kate's own pictures (assets/space/r11_room.webp), cover-cropped. */
public class R11RoomBackdrop extends Drawable {
    private static Bitmap bg;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final RectF dst = new RectF();

    public R11RoomBackdrop(Context c) {
        synchronized (R11RoomBackdrop.class) {
            if (bg == null || bg.isRecycled()) {
                try (InputStream in = c.getAssets().open("space/r11_room.webp")) { BitmapFactory.Options o = new BitmapFactory.Options(); o.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888; o.inScaled = false; bg = BitmapFactory.decodeStream(in, null, o); } catch (Exception ignored) {}
            }
        }
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        c.drawColor(Color.rgb(4, 6, 12));
        if (bg == null) return;
        float s = Math.max(b.width() / (float) bg.getWidth(), b.height() / (float) bg.getHeight());
        float w = bg.getWidth() * s, h = bg.getHeight() * s;
        float l = b.left + (b.width() - w) / 2f, t = b.top + (b.height() - h) * 0.3f;
        dst.set(l, t, l + w, t + h);
        c.drawBitmap(bg, null, dst, p);
    }
    @Override public void setAlpha(int a) { p.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
