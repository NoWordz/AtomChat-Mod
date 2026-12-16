package com.atom.chat.channel;

import com.atom.chat.chat.BlockList;
import com.atom.chat.config.AtomChatConfig;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.ChatVisiblity;

public final class ChannelNetwork {
    private ChannelNetwork() {}

    private record Payload(byte[] bytes) implements CustomPacketPayload {
        static final Type<Payload> ID = new Type<>(Identifier.parse(ChannelWire.PATH));
        static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = StreamCodec.ofMember(
                (payload, buf) -> buf.writeBytes(payload.bytes), buf -> {
                    int size = buf.readableBytes();
                    if (size > ChannelWire.MAX_BYTES) {
                        buf.skipBytes(size);
                        return new Payload(new byte[0]);
                    }
                    byte[] bytes = new byte[size];
                    buf.readBytes(bytes);
                    return new Payload(bytes);
                });
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public static void init() {
        PayloadTypeRegistry.clientboundPlay().register(Payload.ID, Payload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payload.ID, Payload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(Payload.ID, (payload, ctx) -> {
            var client = ctx.client();
            var play = client.getConnection();
            if (play == null || client.level == null || ctx.responseSender() != ClientPlayNetworking.getSender()) return;
            var config = AtomChatConfig.get();
            ChannelClient.receive(play, payload.bytes(), config.enabled,
                    bytes -> ctx.responseSender().sendPacket(new Payload(bytes)), json -> {
                        try {
                            var component = com.atom.chat.platform.ComponentJson.fromJson(json, client.level.registryAccess());
                            return component == null ? null : component.getString();
                        } catch (RuntimeException invalid) {
                            return null;
                        }
                    }, message -> client.options.chatVisibility().get() != ChatVisiblity.FULL
                            || client.player == null || !client.player.chatAbilities().canReceivePlayerMessages()
                            || client.getPlayerSocialManager().isBlocked(message.author())
                            || client.getPlayerSocialManager().isHidden(message.author())
                            || config.hideBlockedMessages && BlockList.isBlocked(message.name()));
        });
    }
    public static boolean allowsLive(java.util.UUID author,String name) {
        var client=net.minecraft.client.Minecraft.getInstance();
        var config=AtomChatConfig.get();
        return client.player!=null && config.enabled && !(client.options.chatVisibility().get() != ChatVisiblity.FULL
                            || client.player == null || !client.player.chatAbilities().canReceivePlayerMessages()
                            || client.getPlayerSocialManager().isBlocked(author)
                            || client.getPlayerSocialManager().isHidden(author)
                            || config.hideBlockedMessages && BlockList.isBlocked(name));
    }
}
