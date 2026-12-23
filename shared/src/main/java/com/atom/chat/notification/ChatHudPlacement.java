package com.atom.chat.notification;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.ui.LayoutTokens;
import com.atom.chat.ui.UiLayout;
import com.atom.lib.design.atomchat.UiTokens;

/** Gameplay GUI coordinates shared by the editor, message stack and shortcut. */
public record ChatHudPlacement(UiLayout.Rect bounds, boolean mirrored, float scale) {
    public record Metrics(float width, float height, float guiScale, float chatScale, int chatWidth,
                          boolean offhandOnLeft) {
        public float guiPerUnit() {
            return chatScale * LayoutTokens.HUD_ICON_GUI / UiTokens.AVATAR_SIZE;
        }

        public UiLayout.Rect defaultBounds() {
            float x = 4F * chatScale;
            return new UiLayout.Rect(x, Math.max(0F, height - LayoutTokens.HUD_MARGIN_GUI - preferredHeight()),
                    preferredWidth(), preferredHeight());
        }

        public float preferredWidth() {
            float hotbarLeft = width / 2F - 91F - (offhandOnLeft ? 29F : 0F);
            return Math.max(1F, Math.min(chatWidth,
                    hotbarLeft - LayoutTokens.HUD_MESSAGE_GAP_GUI - 4F * chatScale - 1F / guiScale));
        }

        public float preferredHeight() {
            float margin = LayoutTokens.HUD_MARGIN_GUI;
            float row = (UiTokens.AVATAR_SIZE + UiTokens.NAME_BAND + UiTokens.LIST_GAP) * guiPerUnit();
            int count = Math.max(3, AtomChatConfig.get().effectiveChatHudMaxMessages());
            float hint = LayoutTokens.HUD_ICON_GUI + LayoutTokens.HUD_MESSAGE_GAP_GUI;
            return Math.max(1F, Math.min(height - 2F * margin, row * count + hint));
        }
    }

    public static ChatHudPlacement configured(Metrics metrics, AtomChatConfig config) {
        if (metrics == null) return null;
        if (config.chatHudPosition == null) return MiniHudCompat.avoid(metrics, null);
        var box = NotificationHudLayout.scaled(metrics.width(), metrics.height(),
                metrics.preferredWidth(), metrics.preferredHeight(), LayoutTokens.HUD_MARGIN_GUI,
                config.chatHudPosition, config.chatHudOffsetX, config.chatHudOffsetY, config.chatHudScale);
        return MiniHudCompat.avoid(metrics, forBounds(box.rect(), metrics.width(), box.scale()));
    }

    public static ChatHudPlacement forBounds(UiLayout.Rect rect, float screenWidth) {
        return forBounds(rect, screenWidth, 1F);
    }

    public static ChatHudPlacement forBounds(UiLayout.Rect rect, float screenWidth, float scale) {
        return new ChatHudPlacement(rect, rect.x() + rect.w() / 2F > screenWidth / 2F, scale);
    }

    public float messageBottom() {
        return bounds.bottom() - scale * (LayoutTokens.HUD_ICON_GUI + LayoutTokens.HUD_MESSAGE_GAP_GUI);
    }

    public float outerEdge() {
        return mirrored ? bounds.right() : bounds.x();
    }
}
