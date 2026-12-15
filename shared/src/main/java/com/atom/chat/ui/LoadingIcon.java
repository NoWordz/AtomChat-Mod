package com.atom.chat.ui;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Paint;

/** A fading ring driven by the host frame clock, with no per-request timers. */
public final class LoadingIcon {
    private LoadingIcon() {}

    public static void draw(Canvas canvas, float cx, float cy, float size, int tint, long frameMs, boolean animate) {
        float radius = size / 12F;
        float orbit = size * .5F - radius;
        float phase = animate ? (frameMs % 960L) * (360F / 960F) : 0F;
        int alpha = tint >>> 24;
        canvas.save();
        try (Paint paint = new Paint().setAntiAlias(true)) {
            canvas.translate(cx, cy);
            canvas.rotate(phase);
            for (int i = 0; i < 12; i++) {
                int opacity = alpha * (15 - i) / 15;
                paint.setColor((tint & 0xffffff) | (opacity << 24));
                canvas.drawCircle(0F, -orbit, radius, paint);
                canvas.rotate(-30F);
            }
        } finally {
            canvas.restore();
        }
    }
}
