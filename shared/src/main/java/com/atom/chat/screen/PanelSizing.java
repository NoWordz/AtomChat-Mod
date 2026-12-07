package com.atom.chat.screen;

import com.atom.chat.config.AtomChatConfig;
import com.atom.lib.design.atomchat.UiTokens;

/** Panel dimensions before content zoom; the reference is the visible 600 by 1048 frame. */
public final class PanelSizing {
    public record Size(float width, float height) { }
    private static final float ASPECT = 600F / 1048F;
    private PanelSizing() { }

    private static float density(int height, float uiScale) {
        return Math.max(1F, height / 1080F) * Math.max(.5F, uiScale);
    }
    public static float maximumHeight(int height, AtomChatConfig config) {
        return maximumHeight(height, config, config.panelPositionCustom);
    }
    private static float maximumHeight(int height, AtomChatConfig config, boolean customPosition) {
        float margin = customPosition ? 0F : 32F * Math.max(.8F, Math.min(1.5F, config.contentScale));
        return Math.max(1F, (height / density(height, config.uiScale) - margin) / UiTokens.SCALE);
    }
    public static float maximumWidth(int width, int height, AtomChatConfig config) {
        return maximumWidth(width, height, config, config.panelPositionCustom);
    }
    private static float maximumWidth(int width, int height, AtomChatConfig config, boolean customPosition) {
        float margin = customPosition ? 0F : 32F * Math.max(.8F, Math.min(1.5F, config.contentScale));
        return Math.max(1F, (width / density(height, config.uiScale) - margin) / UiTokens.SCALE);
    }
    public static Size automaticSize(int width, int height, AtomChatConfig config) {
        return automaticSize(width, height, config, config.panelPositionCustom);
    }
    private static Size automaticSize(int width, int height, AtomChatConfig config, boolean customPosition) {
        float availableHeight = maximumHeight(height, config, customPosition);
        float availableWidth = Math.min(maximumWidth(width, height, config, customPosition),
                Math.max(1F, (width / density(height, config.uiScale) - UiTokens.PANEL_ANCHOR_X * 2F) / UiTokens.SCALE));
        float fittedHeight = Math.min(availableHeight, availableWidth / ASPECT);
        return new Size(fittedHeight * ASPECT, fittedHeight);
    }

    /** Resolves content in the same virtual units as the shell without changing its envelope. */
    public static float contentWidth(int width, int height, float panelWidth, AtomChatConfig config) {
        float amount = config.effectiveContentWidthFraction();
        if (amount >= 1F) return panelWidth;
        float contentScale = Math.max(.8F, Math.min(1.5F, config.contentScale));
        float phoneWidth = UiTokens.s(automaticSize(width, height, config, false).width()) / contentScale;
        float minimum = Math.min(panelWidth, phoneWidth);
        return minimum + (panelWidth - minimum) * amount;
    }
    public static void materialize(AtomChatConfig config, int width, int height) {
        if (!config.panelWidthAutomatic && !config.panelHeightAutomatic) return;
        Size size = automaticSize(width, height, config);
        if (config.panelWidthAutomatic) config.panelWidth = size.width();
        if (config.panelHeightAutomatic) config.panelHeight = size.height();
        config.panelWidthAutomatic = false;
        config.panelHeightAutomatic = false;
    }
}
