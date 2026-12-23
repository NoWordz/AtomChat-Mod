package com.atom.chat.notification;

import com.atom.chat.AtomChat;
import com.atom.chat.ui.LayoutTokens;
import com.atom.chat.ui.UiLayout;

import java.lang.reflect.Method;
import java.util.List;

/** MiniHUD draws after chat. Keep its last reported GUI footprint until the next overlay pass. */
public final class MiniHudCompat {
    private static Method measure, fontHeight;
    private static boolean unavailable;
    private static UiLayout.Rect footprint;

    private MiniHudCompat() {}

    public static void clear() {
        footprint = null;
    }

    public static void observe(int x, int y, double scale, List<?> lines) {
        if (unavailable || !Double.isFinite(scale) || scale < .0125 || lines.isEmpty()) return;
        try {
            if (measure == null) {
                var strings = Class.forName("fi.dy.masa.malilib.util.StringUtils");
                fontHeight = strings.getMethod("getFontHeight");
                try {
                    measure = strings.getMethod("getMaxStringRenderWidth", List.class);
                } catch (NoSuchMethodException legacy) {
                    // MaLiLib 0.16.x only exposes the single-line operation.
                    measure = strings.getMethod("getStringWidth", String.class);
                }
            }
            int width = maxWidth(measure, lines);
            int height = (int) fontHeight.invoke(null);
            // MaLiLib uses a two-unit background margin and two units between lines.
            float s = (float) scale;
            footprint = new UiLayout.Rect(x * s, y * s, (width + 4) * s, (height + 2) * lines.size() * s);
        } catch (ReflectiveOperationException | ClassCastException | LinkageError e) {
            unavailable = true;
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("compat",
                    "Cannot measure MiniHUD info lines; keeping the configured chat position"), e);
        }
    }

    static int maxWidth(Method method, List<?> lines) throws ReflectiveOperationException {
        if (!method.getName().equals("getStringWidth")) return (int) method.invoke(null, lines);
        int width = 0;
        for (Object line : lines) width = Math.max(width, (int) method.invoke(null, (String) line));
        return width;
    }

    static ChatHudPlacement avoid(ChatHudPlacement.Metrics metrics, ChatHudPlacement configured) {
        return footprint == null ? configured : avoid(metrics, configured, footprint);
    }

    static ChatHudPlacement avoid(ChatHudPlacement.Metrics metrics, ChatHudPlacement configured, UiLayout.Rect info) {
        var box = configured == null ? metrics.defaultBounds() : configured.bounds();
        float top = metrics.height() - info.y() - info.h();
        if (box.right() <= info.x() || box.x() >= info.right() || box.bottom() <= top
                || box.y() >= metrics.height() - info.y()) return configured;
        float gap = LayoutTokens.HUD_MESSAGE_GAP_GUI;
        float scale = configured == null ? 1F : configured.scale();
        float y = top - gap - box.h();
        float x = box.x();
        if (y < 0 && info.right() + gap + box.w() <= metrics.width()) {
            x = info.right() + gap;
            y = box.y();
        } else if (y < 0) {
            float fit = (top - gap) / box.h();
            if (fit < .5F) return configured;
            return ChatHudPlacement.forBounds(new UiLayout.Rect(x, 0, box.w() * fit, box.h() * fit),
                    metrics.width(), scale * fit);
        }
        return ChatHudPlacement.forBounds(new UiLayout.Rect(x, y, box.w(), box.h()), metrics.width(), scale);
    }
}
