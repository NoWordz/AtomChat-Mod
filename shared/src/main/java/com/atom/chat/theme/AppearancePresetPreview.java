package com.atom.chat.theme;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.render.CardBackdrop;
import com.atom.chat.render.ChatBubble;
import com.atom.chat.render.CornerGeometry;
import com.atom.chat.ui.PanelBackground;
import com.atom.chat.ui.UiLayout;
import com.atom.chat.wallpaper.WallpaperComposition;
import com.atom.chat.wallpaper.WallpaperComposition.Direction;
import com.atom.chat.wallpaper.WallpaperStore;
import com.atom.chat.wallpaper.WallpaperThumbnails;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Canvas;

public final class AppearancePresetPreview {
    private AppearancePresetPreview() {}

    public static void draw(Canvas canvas, UiLayout.Rect slot, AppearancePresetStore.Preset preset) {
        draw(canvas, slot, preset.snapshot(), preset.source(), preset.previewAspect(), preset.previewDirection());
    }

    public static void draw(Canvas canvas, UiLayout.Rect slot, AppearancePresetStore.Draft draft) {
        draw(canvas, slot, draft.snapshot(), draft.source(), draft.aspect(), draft.direction());
    }

    private static void draw(Canvas canvas, UiLayout.Rect slot, AppearancePresetStore.Snapshot snapshot,
                             WallpaperStore.Source source, float aspect, Direction direction) {
        float h = Math.min(slot.h(), slot.w() / aspect);
        float w = h * aspect;
        if (w < 1 || h < 1) return;
        float x = slot.x() + (slot.w() - w) / 2;
        float y = slot.y() + (slot.h() - h) / 2;
        float radius = Math.min(w, h) * .09F * UiTokens.radiusFactor(snapshot.cornerRadius());
        canvas.save();
        try {
            CornerGeometry.clip(canvas, x, y, w, h, radius);
            canvas.clear(PanelBackground.opaque(snapshot.panelBgColor()));
            var image = WallpaperThumbnails.image(source);
            if (image != null) {
                var composition = source.composition();
                var frame = composition == null ? WallpaperComposition.Frame.FULL : composition.frame(direction);
                CardBackdrop.drawWallpaperRegion(canvas, image, new UiLayout.Rect(x, y, w, h),
                        snapshot.panelOpacity(), frame.cover(image.getWidth(), image.getHeight(), aspect));
            }

            float inset = Math.min(w, h) * .11F;
            float cardRadius = Math.min(w, h) * .045F;
            int card = UiTokens.withAlpha(snapshot.cardColor(), Math.max(155, 255 * snapshot.cardTint()));
            CornerGeometry.drawRoundedRect(canvas, x + inset, y + h * .10F, w - 2 * inset, h * .13F, cardRadius, card);
            var bubble = AtomChatConfig.BubbleStyle.valueOf(snapshot.bubbleStyle());
            drawBubble(canvas, x + inset, y + h * .32F, w - 3 * inset, h * .15F, bubble, false, snapshot.otherBubbleColor());
            drawBubble(canvas, x + 2 * inset, y + h * .54F, w - 3 * inset, h * .15F, bubble, true, snapshot.ownBubbleColor());
            CornerGeometry.drawRoundedRect(canvas, x + inset, y + h * .80F, w - 2 * inset, h * .12F, cardRadius, card);
            float dot = Math.min(w, h) * .05F;
            CornerGeometry.drawRoundedRect(canvas, x + w - inset - dot * 1.5F, y + h * .165F - dot / 2,
                    dot, dot, dot / 2, snapshot.accentColor());
        } finally {
            canvas.restore();
        }
    }

    private static void drawBubble(Canvas canvas, float x, float y, float w, float h,
                                   AtomChatConfig.BubbleStyle style, boolean own, int color) {
        canvas.save();
        try {
            canvas.translate(x, y);
            float scale = h / UiTokens.BUBBLE_PREVIEW_BUBBLE_H;
            canvas.scale(scale, scale);
            ChatBubble.draw(canvas, 0F, 0F, w / scale, UiTokens.BUBBLE_PREVIEW_BUBBLE_H, style, own, color);
        } finally {
            canvas.restore();
        }
    }
}
