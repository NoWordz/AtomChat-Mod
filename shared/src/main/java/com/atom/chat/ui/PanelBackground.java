package com.atom.chat.ui;


import com.atom.chat.render.CornerGeometry;
import com.atom.chat.render.SoftShadow;
import com.atom.chat.render.UiPixelSnap;
import com.atom.lib.design.atomchat.SkiaDraw;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.Shader;
import io.github.humbleui.types.RRect;

/**
 * Panel background colour policy, kept pure so it can be unit tested.
 *
 * <p>With no wallpaper set the panel sits on top of the blurred world. When the
 * blur landed, the tint stays translucent so the blur shows through. When the
 * blur was requested but did not land — shaders missing, a GL error, a pass that
 * bailed out — the tint has to be opaque: a 93% dark tint over a broken or black
 * world reads as a full-screen black panel (the 2026-09-11 1.20.1 report), while
 * an opaque panel plainly stays a panel. The translucent tint remains correct
 * when the blur is deliberately off, because then the panel is meant to sit over
 * the live world.</p>
 */
public final class PanelBackground {
    private PanelBackground() {
    }

    public static float outlineInset() {
        var config = com.atom.chat.config.AtomChatConfig.get();
        return config.halfScreenMode ? 0 : UiTokens.s(config.effectivePanelOutlineWidth());
    }

    /** Keep the material's actual stroke width, including fractional device pixels. */
    public static float renderOutlineInset() {
        return outlineInset();
    }

    /** All shell layers use concentric circular corners at their respective insets. */
    static RRect contour(UiLayout.Rect panel, float inset) {
        float halfSide = Math.max(0F, Math.min(panel.w(), panel.h()) / 2F);
        float edge = Math.min(inset, halfSide);
        float radius = Math.min(UiTokens.panelRadius(AtomChatAppearance.theme()), halfSide);
        return RRect.makeXYWH(panel.x() + edge, panel.y() + edge,
                Math.max(0F, panel.w() - 2F * edge), Math.max(0F, panel.h() - 2F * edge),
                Math.max(0F, radius - edge));
    }

    private static RRect backdropContour(UiLayout.Rect panel) {
        // Meet the outline inside its solid band. Carrying the bright tint all the
        // way to the outer AA edge lets it show through the partially covered rim.
        // Translucent outlines deliberately reveal the backplate through the rim.
        boolean opaqueOutline = com.atom.chat.config.AtomChatConfig.get().panelOutlineColor >>> 24 == 255;
        return contour(panel, opaqueOutline ? renderOutlineInset() / 2F : 0F);
    }

    public static void drawShadow(Canvas canvas, UiLayout.Rect panel, boolean settled) {
        SoftShadow.drawPanel(canvas, contour(panel, 0F), settled);
    }

    public static void drawTint(Canvas canvas, UiLayout.Rect panel, int tint) {
        try (var paint = new Paint().setColor(tint).setAntiAlias(CornerGeometry.ANTIALIAS)) {
            canvas.drawRRect(backdropContour(panel), paint);
        }
    }

    public static void clipBackdrop(Canvas canvas, UiLayout.Rect panel) {
        canvas.clipRRect(backdropContour(panel), CornerGeometry.ANTIALIAS);
    }

    public static void clipExterior(Canvas canvas, UiLayout.Rect panel) {
        canvas.clipRRect(contour(panel, 0F), CornerGeometry.ANTIALIAS);
    }

    /** Inset the stroke centre and the corner token to place the rim over the panel tint. */
    public static void drawBezel(io.github.humbleui.skija.Canvas canvas, UiLayout.Rect panel) {
        drawBezel(canvas, panel, Float.POSITIVE_INFINITY);
    }

    public static void drawBezel(Canvas canvas, UiLayout.Rect panel, float viewportWidth) {
        var config = com.atom.chat.config.AtomChatConfig.get();
        float width = renderOutlineInset();
        if (width <= 0 || panel.w() <= width || panel.h() <= width) return;
        float half = width / 2;
        int base = config.panelOutlineColor;
        int alpha = base & 0xFF000000;
        try (var light = Shader.makeLinearGradient(
                panel.x(), panel.y(), panel.x(), panel.bottom(),
                // The outline is a coloured frame, so reflection must not bleach a dark choice grey.
                new int[]{com.atom.lib.design.atomchat.SkiaDraw.lerpColor(base, alpha | 0x00FFFFFF, .045F),
                        com.atom.lib.design.atomchat.SkiaDraw.lerpColor(base, alpha | 0x00FFFFFF, .015F),
                        base, com.atom.lib.design.atomchat.SkiaDraw.lerpColor(base, alpha, .06F)},
                new float[]{0F, .16F, .48F, 1F});
             var paint = new io.github.humbleui.skija.Paint()
                .setMode(io.github.humbleui.skija.PaintMode.STROKE).setStrokeWidth(width)
                .setAntiAlias(CornerGeometry.ANTIALIAS).setShader(light)) {
            canvas.drawRRect(contour(panel, half), paint);
        }
        var keys = sideKeys(panel, width, viewportWidth);
        if (keys != null) drawSideKeys(canvas, keys, base);
    }

    private static void drawSideKeys(Canvas canvas, SideKeys keys, int rimColor) {
        RRect volume = keys.upperVolume();
        RRect power = keys.power();
        int black = rimColor & 0xFF000000;
        int white = black | 0x00FFFFFF;
        // Light on the exposed cap rolls into a dark seam inside the outer part of the rim.
        int[] finish = {SkiaDraw.lerpColor(rimColor, black, .14F),
                SkiaDraw.lerpColor(rimColor, white, .27F),
                SkiaDraw.lerpColor(rimColor, white, .12F),
                SkiaDraw.lerpColor(rimColor, black, .37F), rimColor};
        float[] stops = {0F, .26F, .53F, .84F, 1F};
        try (var volumeFinish = Shader.makeLinearGradient(volume.getLeft(), 0, volume.getRight(), 0, finish, stops);
             var powerFinish = Shader.makeLinearGradient(power.getRight(), 0, power.getLeft(), 0, finish, stops);
             var paint = new Paint().setAntiAlias(CornerGeometry.ANTIALIAS)) {
            paint.setShader(volumeFinish);
            canvas.drawRRect(volume, paint);
            canvas.drawRRect(keys.lowerVolume(), paint);
            paint.setShader(powerFinish);
            canvas.drawRRect(power, paint);
        }
    }

    record SideKeys(RRect upperVolume, RRect lowerVolume, RRect power) {}

    public static boolean containsFrame(UiLayout.Rect panel, float viewportWidth, float x, float y) {
        if (panel.contains(x, y)) return true;
        SideKeys keys = sideKeys(panel, renderOutlineInset(), viewportWidth);
        return keys != null && (contains(keys.upperVolume(), x, y)
                || contains(keys.lowerVolume(), x, y) || contains(keys.power(), x, y));
    }

    private static boolean contains(RRect key, float x, float y) {
        if (x < key.getLeft() || x > key.getRight() || y < key.getTop() || y > key.getBottom()) return false;
        float radius = key._radii[0];
        float dx = Math.max(0F, Math.max(key.getLeft() + radius - x, x - (key.getRight() - radius)));
        float dy = Math.max(0F, Math.max(key.getTop() + radius - y, y - (key.getBottom() - radius)));
        return dx * dx + dy * dy <= radius * radius;
    }

    static SideKeys sideKeys(UiLayout.Rect panel, float rimWidth, float viewportWidth) {
        if (rimWidth <= 0F || panel.w() <= rimWidth || panel.h() <= rimWidth) return null;
        RRect outer = contour(panel, 0F);
        float straightTop = outer.getTop() + outer._radii[0];
        float straightHeight = outer.getBottom() - outer._radii[0] - straightTop;
        if (straightHeight <= 0F) return null;

        // Scale the whole range by the frame proportions so wider outlines still grow on narrow panels.
        float ratio = Math.min(1.5F, Math.min(panel.w() / LayoutTokens.SHELL_KEY_WIDTH_REFERENCE,
                straightHeight / LayoutTokens.SHELL_KEY_HEIGHT_REFERENCE));
        float projection = rimWidth * ratio;
        float volumeHeight = Math.min(LayoutTokens.SHELL_VOLUME_H, straightHeight * .075F);
        float gap = Math.min(LayoutTokens.SHELL_VOLUME_GAP, straightHeight * .023F);
        float powerHeight = Math.min(LayoutTokens.SHELL_POWER_H, straightHeight * .102F);
        float volumeTop = straightTop + straightHeight * .12F;
        float powerTop = straightTop + straightHeight * .20F;
        float leftRoom = Math.max(0F, outer.getLeft());
        float rightRoom = Math.max(0F, viewportWidth - outer.getRight());
        return new SideKeys(sideKey(outer.getLeft(), volumeTop, volumeHeight, projection, rimWidth, leftRoom, false),
                sideKey(outer.getLeft(), volumeTop + volumeHeight + gap, volumeHeight, projection, rimWidth, leftRoom, false),
                sideKey(outer.getRight(), powerTop, powerHeight, projection, rimWidth, rightRoom, true));
    }

    private static RRect sideKey(float edge, float top, float height, float projection,
                                 float rimWidth, float outsideRoom, boolean right) {
        float exposed = Math.min(projection, outsideRoom);
        float seat = Math.min(rimWidth * .9F, Math.min(rimWidth * .6F, projection * .4F) + projection - exposed);
        float width = exposed + seat;
        float radius = Math.min(width * .42F, height / 2F);
        return RRect.makeXYWH(edge - (right ? seat : exposed), top, width, height, radius);
    }

    /** Clip panel-local overlays to the rendered shell. The caller owns canvas save/restore. */
    public static void clipInterior(io.github.humbleui.skija.Canvas canvas, UiLayout.Rect panel) {
        // Settings details pass unsnapped coordinates, while the shell snaps each outer edge.
        float left = UiPixelSnap.snapToDevice(panel.x());
        float top = UiPixelSnap.snapToDevice(panel.y());
        float right = UiPixelSnap.snapToDevice(panel.right());
        float bottom = UiPixelSnap.snapToDevice(panel.bottom());
        var shell = new UiLayout.Rect(left, top, right - left, bottom - top);
        // Dim the backdrop beneath the fractionally covered inner bezel pixel. The bezel
        // keeps its original geometry and blends over the already dimmed content.
        float density = UiPixelSnap.density();
        float inset = (float) Math.floor(renderOutlineInset() * density) / density;
        canvas.clipRRect(contour(shell, inset), CornerGeometry.ANTIALIAS);
    }

    /** Drops the colour's own alpha; the panel applies its configured opacity instead. */
    public static int opaque(int argb) {
        return 0xFF000000 | (argb & 0x00FFFFFF);
    }

    /** Rewrites a colour's alpha with the configured panel opacity (0..1). */
    public static int withOpacity(int argb, float opacity) {
        float clamped = Math.max(0.0F, Math.min(1.0F, opacity));
        return (Math.round(clamped * 255.0F) << 24) | (argb & 0x00FFFFFF);
    }

    /**
     * The tint for the panel's own background layer when no wallpaper is set.
     *
     * @param blurEnabled whether the config asks for the background blur
     * @param blurDrawn   whether the blur actually reached the framebuffer this frame
     * @param baseColor   configured panel colour (its alpha is ignored)
     * @param opacity     configured panel opacity, 0..1
     */
    public static int tintFor(boolean blurEnabled, boolean blurDrawn, int baseColor, float opacity) {
        if (blurEnabled && blurDrawn) {
            return withOpacity(baseColor, opacity);
        }
        if (blurEnabled) {
            // Requested but not delivered: go opaque so a broken or black world
            // cannot show through as a black panel.
            return opaque(baseColor);
        }
        return withOpacity(baseColor, opacity);
    }
}
