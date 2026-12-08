package com.atom.chat.ui;

import com.atom.chat.render.CornerGeometry;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Canvas;

/** Shared appearance for settings sliders and the vertical crop zoom control. */
public final class SliderControlPaint {
    private static final float KNOB_OUTLINE_WIDTH = 1.8F;

    private SliderControlPaint() {}

    public static void draw(Canvas canvas, UiLayout.Rect track, float position, boolean vertical,
                            int accent, int knobColor, float opacity) {
        var theme = AtomChatAppearance.theme();
        float size = UiTokens.SLIDER_KNOB;
        float thickness = vertical ? track.w() : track.h();
        float radius = UiTokens.radius(thickness / (2F * UiTokens.SCALE), theme);
        float x = vertical ? track.x() + thickness / 2F : track.x() + track.w() * position;
        float y = vertical ? track.bottom() - track.h() * position : track.y() + thickness / 2F;
        float knobX = x - size / 2F;
        float knobY = y - size / 2F;
        float knobRadius = UiTokens.handleRadius(size, theme);
        int rest = fade(UiTokens.trackRest(theme), opacity);
        int active = fade(accent, opacity);

        CornerGeometry.drawRoundedRect(canvas, track.x(), track.y(), track.w(), track.h(), radius, rest);
        if (vertical) {
            float fill = Math.max(thickness, track.bottom() - y);
            CornerGeometry.drawRoundedRect(canvas, track.x(), track.bottom() - fill, thickness, fill, radius, active);
        } else {
            float fill = Math.max(thickness, track.w() * position);
            CornerGeometry.drawRoundedRect(canvas, track.x(), track.y(), fill, thickness, radius, active);
        }
        CornerGeometry.drawRoundedRect(canvas, knobX, knobY, size, size, knobRadius, fade(knobColor, opacity));
        CornerGeometry.drawEdgeHighlight(canvas, knobX, knobY, size, size, knobRadius, UiTokens.s(KNOB_OUTLINE_WIDTH), active);
    }

    private static int fade(int color, float opacity) {
        return UiTokens.withAlpha(color, (color >>> 24) * opacity);
    }
}
