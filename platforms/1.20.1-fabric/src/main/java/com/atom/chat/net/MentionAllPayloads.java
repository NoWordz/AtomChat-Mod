package com.atom.chat.net;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** The server resolves the operator, sender identity and complete online audience. */
public final class MentionAllPayloads {

    static final PlayChannel channel = new PlayChannel("mention_all")
            .serverbound(0, Request.class, (request, buffer) -> {}, buffer -> new Request(),
                    (request, player) -> broadcast(player))
            .clientbound(1, Notice.class, (notice, buffer) -> {
                buffer.writeUUID(notice.sender());
                buffer.writeUtf(notice.name(), 64);
            }, buffer -> new Notice(buffer.readUUID(), buffer.readUtf(64)));

    private MentionAllPayloads() {}

    record Request() {}
    record Notice(UUID sender, String name) {}


    private static void broadcast(ServerPlayer sender) {
        var players = sender.server.getPlayerList();
        if (!players.isOp(sender.getGameProfile())) return;
        if (!com.atom.chat.config.AtomChatServerConfig.get().hostingEnabled) {
            sender.displayClientMessage(Component.translatable("atomchat.tools.mention_all.unavailable"), true);
            return;
        }
        String name = sender.getGameProfile().getName();
        var notice = new Notice(sender.getUUID(), name);
        for (ServerPlayer recipient : players.getPlayers()) {
            if (channel.canSend(recipient)) {
                channel.send(recipient, notice);
            } else {
                recipient.sendSystemMessage(Component.literal("<" + name + "> @everyone"));
            }
        }
    }
    public static boolean send() {
        if (!PlayClient.canSend(channel)) return false;
        PlayClient.send(channel, new Request());
        return true;
    }
}
