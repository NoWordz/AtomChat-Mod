package com.atom.chat.ui;


import com.atom.chat.render.CornerGeometry;
import com.atom.lib.design.atomchat.UiTokens;
import com.atom.chat.render.SoftShadow;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Color;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.types.Rect;

/** The existing colour-picker material, shared by modal surfaces and their action faces. */
public final class PickerModalPaint {
    private static final float RADIUS = 14;
    private PickerModalPaint() { }
    public static int secondaryButtonColor() { return 0xFF4B4F58; }
    public static float radius() { return UiTokens.radius(RADIUS, AtomChatAppearance.theme()); }
    public static void backdrop(Canvas canvas, UiLayout.Rect panel, float progress) {
        // Both callers clip to the panel interior, including the inner bezel pixel.
        try (var shade = new Paint().setColor(Color.makeARGB((int) (200 * progress), 8, 9, 14))) {
            canvas.drawPaint(shade);
        }
    }
    public static void surface(Canvas canvas, UiLayout.Rect box, float progress) {
        int alpha=(int)(255*progress);
        if (progress > 0F && SoftShadow.enabled()) {
            if (progress < 1F) {
                float pad=com.atom.chat.render.SoftShadow.floatPad();
                try (var opacity=new io.github.humbleui.skija.Paint().setAlphaf(progress)) {
                    canvas.saveLayer(io.github.humbleui.types.Rect.makeXYWH(box.x()-pad,box.y()-pad,
                            box.w()+pad*2,box.h()+pad*2),opacity);
                    try { com.atom.chat.render.SoftShadow.drawFloating(canvas,box.x(),box.y(),box.w(),box.h(),radius()); }
                    finally { canvas.restore(); }
                }
            } else {
                com.atom.chat.render.SoftShadow.drawFloating(canvas,box.x(),box.y(),box.w(),box.h(),radius());
            }
        }
        CornerGeometry.drawRoundedRect(canvas,box.x(),box.y(),box.w(),box.h(),radius(),
                Color.makeARGB((int)(.96F*alpha),32,36,46));
    }
    public static float buttonRadius(UiLayout.Rect rect) { return UiTokens.radius(rect.h()/(2*UiTokens.SCALE), AtomChatAppearance.theme()); }
    public static void inputField(Canvas canvas, UiLayout.Rect rect, int alpha, int accent, boolean focused) {
        float radius = buttonRadius(rect);
        CornerGeometry.drawRoundedRect(canvas, rect.x(), rect.y(), rect.w(), rect.h(), radius,
                Color.makeARGB((int) (0.5F * alpha), 255, 255, 255));
        if (focused) {
            try (var ring = new Paint().setColor((alpha << 24) | (accent & 0x00FFFFFF))
                    .setMode(io.github.humbleui.skija.PaintMode.STROKE)
                    .setStrokeWidth(LayoutTokens.FORM_FIELD_RING).setAntiAlias(true)) {
                CornerGeometry.drawRRect(canvas, io.github.humbleui.types.RRect.makeXYWH(
                        rect.x(), rect.y(), rect.w(), rect.h(), radius), ring);
            }
        }
    }
    public static void buttonFace(Canvas canvas,UiLayout.Rect rect,float hover,int alpha,boolean destructive) {
        int fill=destructive?UiTokens.dangerColor():secondaryButtonColor();
        CornerGeometry.drawRoundedRect(canvas,rect.x(),rect.y(),rect.w(),rect.h(),buttonRadius(rect),
                Color.makeARGB((int)(.92F*alpha),(fill>>>16)&255,(fill>>>8)&255,fill&255));
        if(hover>.01F) CornerGeometry.drawRoundedRect(canvas,rect.x(),rect.y(),rect.w(),rect.h(),buttonRadius(rect),
                Color.makeARGB((int)(60*hover),255,255,255));
    }
}
