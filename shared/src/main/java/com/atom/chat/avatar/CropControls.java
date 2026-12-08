package com.atom.chat.avatar;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.font.FontManager;
import com.atom.chat.render.CardBackdrop;
import com.atom.chat.render.CornerGeometry;
import com.atom.chat.render.SkiaFontRenderer;
import com.atom.chat.ui.SliderControlPaint;
import com.atom.chat.ui.PanelEditorGeometry;
import com.atom.chat.ui.UiLayout;
import com.atom.chat.wallpaper.WallpaperComposition.Direction;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import java.util.Locale;

import static com.atom.lib.design.atomchat.UiTokens.s;

public final class CropControls {
    static final float AVATAR_RADIUS_FRACTION = .30F;
    private static final float DIRECTION_ROW_HEIGHT = 40;
    private static final float ACTION_AREA_HEIGHT = 90;
    private static final float CANVAS_EDGE_PAD = 12;
    private static final float RAIL_WIDTH = 84;
    private static final float ZOOM_LABEL_GAP = 12;
    private static final float DIRECTION_BUTTON_WIDTH = 108;
    private static final float DIRECTION_BUTTON_HEIGHT = 24;
    private static final float DIRECTION_BUTTON_GAP = 4;
    private static final float GUIDE_DASH = 4;
    private static final float GUIDE_GAP = 3;
    private static final float GUIDE_STROKE = 1;
    private static final float PREVIEW_RADIUS = 5;

    private CropControls() {}

    public static double aspectFor(UiLayout.Rect panel, Direction direction) {
        double ratio = panel.w() / (double) panel.h();
        double wide = Math.max(ratio, 1 / ratio);
        return direction == Direction.LANDSCAPE ? wide : 1 / wide;
    }

    public static UiLayout.Rect workArea(UiLayout.Rect panel, boolean wallpaper) {
        if (!wallpaper) {
            float center = panel.x() + panel.w() / 2;
            float clearance = zoomTrack(panel, false).x() - UiTokens.SLIDER_KNOB - center;
            float width = Math.min(panel.w(), Math.max(1, clearance / AVATAR_RADIUS_FRACTION));
            return new UiLayout.Rect(center - width / 2, panel.y(), width, panel.h());
        }
        float top = wallpaperHeaderHeight(panel);
        float right = railWidth(panel);
        float bottom = Math.min(s(ACTION_AREA_HEIGHT), panel.h() * .26F);
        float pad = Math.min(s(CANVAS_EDGE_PAD), panel.w() * .05F);
        return new UiLayout.Rect(panel.x() + pad, panel.y() + top,
                Math.max(1, panel.w() - right - 2 * pad), Math.max(1, panel.h() - top - bottom));
    }

    private static float railWidth(UiLayout.Rect panel) {
        return Math.min(s(RAIL_WIDTH), panel.w() * .23F);
    }

    private static UiLayout.Rect zoomTrack(UiLayout.Rect panel, boolean wallpaper) {
        float height = panel.h() * (wallpaper ? .32F : .50F);
        float top = panel.y() + panel.h() * (wallpaper ? .18F : .20F);
        float center = panel.right() - railWidth(panel) / 2;
        return new UiLayout.Rect(center - UiTokens.SLIDER_TRACK_H / 2, top, UiTokens.SLIDER_TRACK_H,
                Math.max(1, height));
    }

    public static boolean onZoomTrack(UiLayout.Rect panel, boolean wallpaper, float x, float y) {
        var track = zoomTrack(panel, wallpaper);
        float pad = UiTokens.SLIDER_KNOB;
        return x >= track.x() - pad && x <= track.right() + pad
                && y >= track.y() - pad && y <= track.bottom() + pad;
    }

    public static float zoomAt(UiLayout.Rect panel, boolean wallpaper, float y, float base) {
        var track = zoomTrack(panel, wallpaper);
        return CropMath.scaleForPosition((track.bottom() - y) / track.h(), base);
    }

    public static void drawZoom(Canvas canvas, UiLayout.Rect panel, boolean wallpaper, float zoom, int alpha) {
        var track = zoomTrack(panel, wallpaper);
        SliderControlPaint.draw(canvas, track, CropMath.positionForScale(zoom, 1F), true,
                AtomChatConfig.get().accentColor, 0xFFFFFFFF, alpha / 255F);
        float size = UiTokens.SLIDER_KNOB;
        float center = track.x() + track.w() / 2;
        var font = FontManager.font(UiTokens.SETTINGS_TILE_SUB);
        SkiaFontRenderer.drawTextCentered(canvas, font, String.format(Locale.ROOT, "%.2f×", zoom),
                center, track.bottom() + size / 2 + s(ZOOM_LABEL_GAP), UiTokens.withAlpha(0xFFFFFFFF, alpha));
    }

    private static float wallpaperHeaderHeight(UiLayout.Rect panel) {
        return Math.min(s(DIRECTION_ROW_HEIGHT), panel.h() * .17F);
    }

    public static UiLayout.Rect directionButton(UiLayout.Rect panel, Direction direction) {
        float gap = s(DIRECTION_BUTTON_GAP);
        float width = Math.min(s(DIRECTION_BUTTON_WIDTH), Math.max(1, (panel.w() - gap) / 2F));
        float height = Math.min(s(DIRECTION_BUTTON_HEIGHT), panel.h() * .12F);
        float center = panel.x() + panel.w() / 2F;
        float x = direction == Direction.PORTRAIT ? center - width - gap / 2F : center + gap / 2F;
        float y = panel.y() + (wallpaperHeaderHeight(panel) - height) / 2F;
        return new UiLayout.Rect(x, y, width, height);
    }

    public static void drawWallpaperGuides(Canvas canvas, Image image, WallpaperCropEdit edit,
                                           UiLayout.Rect panel, int alpha) {
        var frame = edit.frame();
        int color = UiTokens.withAlpha(AtomChatConfig.get().accentColor, alpha);
        try (var outline = new Paint().setAntiAlias(true).setColor(color)
                .setStrokeWidth(UiTokens.SCALE).setMode(PaintMode.STROKE)) {
            canvas.drawRect(io.github.humbleui.types.Rect.makeXYWH(frame.x(), frame.y(), frame.w(), frame.h()), outline);
        }
        for (var grip : PanelEditorGeometry.grips(frame)) {
            var bounds = grip.bounds();
            CornerGeometry.drawRoundedRect(canvas, bounds.x(), bounds.y(), bounds.w(), bounds.h(),
                    UiTokens.EDGE_CONTROL_INSET, color);
        }

        double aspect = aspectFor(panel, edit.direction());
        var source = edit.sourceFrame();
        var visible = source.cover(image.getWidth(), image.getHeight(), aspect);
        float left = frame.x() + (float) ((visible.left() - source.left()) / source.width()) * frame.w();
        float top = frame.y() + (float) ((visible.top() - source.top()) / source.height()) * frame.h();
        float right = frame.x() + (float) ((visible.right() - source.left()) / source.width()) * frame.w();
        float bottom = frame.y() + (float) ((visible.bottom() - source.top()) / source.height()) * frame.h();
        if (Math.abs(left - frame.x()) > .5F || Math.abs(top - frame.y()) > .5F) {
            try (var dash = io.github.humbleui.skija.PathEffect.makeDash(new float[]{s(GUIDE_DASH), s(GUIDE_GAP)}, 0);
                 var pen = new Paint().setColor(UiTokens.withAlpha(0xFFFFFFFF, alpha)).setAntiAlias(true)
                         .setStrokeWidth(s(GUIDE_STROKE)).setMode(PaintMode.STROKE).setPathEffect(dash)) {
                canvas.drawRect(io.github.humbleui.types.Rect.makeLTRB(left, top, right, bottom), pen);
            }
        }

        float rail = railWidth(panel);
        float previewW = Math.min(rail * .74F, panel.h() * .23F * (float) aspect);
        float previewH = previewW / (float) aspect;
        float x = panel.right() - (rail + previewW) / 2;
        float y = panel.y() + panel.h() * .64F;
        var preview = new UiLayout.Rect(x, y, previewW, previewH);
        canvas.save();
        try {
            CornerGeometry.clip(canvas, x, y, previewW, previewH, s(PREVIEW_RADIUS));
            var config = AtomChatConfig.get();
            CornerGeometry.drawRoundedRect(canvas, x, y, previewW, previewH, 0,
                    UiTokens.withAlpha(config.panelBgColor, alpha));
            CardBackdrop.drawWallpaperRegion(canvas, image, preview, config.panelOpacity, alpha / 255F, visible);
        } finally {
            canvas.restore();
        }
        CornerGeometry.drawEdgeHighlight(canvas, x, y, previewW, previewH, s(PREVIEW_RADIUS), s(GUIDE_STROKE), color);
    }
}
