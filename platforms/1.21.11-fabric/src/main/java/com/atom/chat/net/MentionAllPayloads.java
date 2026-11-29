package com.atom.chat.net;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;

/** The server resolves the operator, sender identity and complete online audience. */
public final class MentionAllPayloads {
    private MentionAllPayloads() {}

    public record Request() implements CustomPacketPayload {
        static final Type<Request> ID = new Type<>(Identifier.fromNamespaceAndPath("atomchat", "mention_all"));
        static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.unit(new Request());

        @Override public Type<Request> type() { return ID; }
    }

    public record Notice(UUID sender, String name) implements CustomPacketPayload {
        static final Type<Notice> ID = new Type<>(Identifier.fromNamespaceAndPath("atomchat", "mention_all_notice"));
        static final StreamCodec<RegistryFriendlyByteBuf, Notice> CODEC = StreamCodec.ofMember(
                (notice, buf) -> { buf.writeUUID(notice.sender()); buf.writeUtf(notice.name(), 64); },
                buf -> new Notice(buf.readUUID(), buf.readUtf(64)));

        @Override public Type<Notice> type() { return ID; }
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(Request.ID, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(Notice.ID, Notice.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Request.ID,
                (payload, context) -> context.server().execute(() -> broadcast(context.player())));
    }

    private static void broadcast(ServerPlayer sender) {
        var players = sender.level().getServer().getPlayerList();
        if (!players.isOp(new net.minecraft.server.players.NameAndId(sender.getGameProfile()))) return;
        if (!com.atom.chat.config.AtomChatServerConfig.get().hostingEnabled) {
            sender.displayClientMessage(Component.translatable("atomchat.tools.mention_all.unavailable"), true);
            return;
        }
        String name = sender.getGameProfile().name();
        var notice = new Notice(sender.getUUID(), name);
        for (ServerPlayer recipient : players.getPlayers()) {
            if (ServerPlayNetworking.canSend(recipient, Notice.ID)) ServerPlayNetworking.send(recipient, notice);
            else recipient.displayClientMessage(Component.literal("<" + name + "> @everyone"), false);
        }
    }
}
