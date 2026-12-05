package com.atom.chat.settings;

import com.atom.chat.render.DrawPrimitives;
import com.atom.chat.render.SkiaFontRenderer;
import com.atom.chat.ui.LayoutTokens;
import com.atom.chat.ui.UiLayout;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.Path;

final class AboutLinkAction {
    private static final float SIZE = UiTokens.SETTINGS_TILE_TITLE;
    private static final Path OPEN_LINK = Path.makeFromSVGString(
            "M10 5H7a3 3 0 0 0-3 3v9a3 3 0 0 0 3 3h9a3 3 0 0 0 3-3v-3"
                    + " M10 14L20 4 M14.5 4H20v5.5");

    private AboutLinkAction() {}

    static float reservedWidth(Font font, String originalLabel) {
        // Preserve the link column's wrapping and scroll anchors when replacing its label with the icon.
        return SkiaFontRenderer.getStringWidth(font, originalLabel) + LayoutTokens.ABOUT_LINK_GAP;
    }

    static void draw(Canvas canvas, UiLayout.Rect row, float centerY, int color) {
        float right = row.right() - UiTokens.SETTINGS_ROW_PAD;
        DrawPrimitives.drawIconCentered(canvas, OPEN_LINK, right - SIZE / 2F, centerY, SIZE, color);
    }
}
