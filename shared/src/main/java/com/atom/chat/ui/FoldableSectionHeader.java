package com.atom.chat.ui;

import com.atom.chat.settings.SettingsGroupPaint;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Path;

/** The common header for foldable sections in scrolling panel pages. */
public final class FoldableSectionHeader {
    private FoldableSectionHeader() {}

    public static UiLayout.Rect bounds(UiLayout.Rect list, float rowY, float rowHeight) {
        float inset = UiTokens.ROW_CLIP_INSET;
        return new UiLayout.Rect(list.x() + inset, rowY, Math.max(0, list.w() - 2 * inset), rowHeight);
    }

    public static float height(String title, float width, boolean foldable) {
        return SettingsGroupPaint.height(title, width, foldable);
    }

    public static void draw(Canvas canvas, UiLayout.Rect bounds, String title, Path icon,
                            boolean foldable, float expansion) {
        SettingsGroupPaint.draw(canvas, bounds, title, icon, foldable, expansion);
    }
}
