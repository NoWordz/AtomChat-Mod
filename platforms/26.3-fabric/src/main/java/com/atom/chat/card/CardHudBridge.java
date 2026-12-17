package com.atom.chat.card;

import com.atom.chat.chat.ChatMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;

/**
 * Coordinates S2C {@link com.atom.chat.api.card.ShareCard} messages with vanilla's
 * {@code ChatHud} so they also appear in AtomChat's gameplay HUD without being
 * captured a second time into {@code ChatStore}.
 */
public final class CardHudBridge {
    private static ChatMessage staged;

    private CardHudBridge() {
    }

    public static String translate(String key) {
        return Component.translatable(key).getString();
    }

    public static void queueLive(ChatMessage message) {
        queueCardInHud(Minecraft.getInstance(), message);
    }

    /** Queues an already-stored card message into the vanilla chat HUD pipeline. */
    public static void queueCardInHud(Minecraft client, ChatMessage cardMessage) {
        if (client == null || client.gui == null || client.gui.hud.getChat() == null || cardMessage == null) {
            return;
        }
        Component line = cardMessage.getComponent();
        if (cardMessage.liveBody() != null) {
            line = Component.literal(cardMessage.getSenderName() + ": " + cardMessage.getContentText());
        } else if (line == null) {
            line = Component.literal(cardMessage.getContentText());
        }
        staged = cardMessage;
        try {
            queueServerLine(client, line, cardMessage.isSystem());
        } finally {
            staged = null;
        }
    }

    public static void queueServerLine(Minecraft client, Component line, boolean system) {
        if (system) client.gui.hud.getChat().addServerSystemMessage(line);
        else client.gui.hud.getChat().addPlayerMessage(line, null, GuiMessageTag.system());
    }

    /** Consumed by {@code ChatHudMixin} on the render thread when a staged card arrives. */
    public static ChatMessage consumeStaged() {
        ChatMessage m = staged;
        staged = null;
        return m;
    }
}
