package com.atom.chat.net;
import com.atom.chat.api.auth.AccountForms;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

public final class AccountFormPayloads {
    private AccountFormPayloads() {}

    public static boolean encrypted(net.minecraft.network.Connection connection) {
        if (connection == null) return false;
        var channel = ((com.atom.chat.mixin.AccountEncryptionAccessor) connection).atomchat$channel();
        return channel != null
                && channel.pipeline().get("encrypt") instanceof net.minecraft.network.CipherEncoder
                && channel.pipeline().get("decrypt") instanceof net.minecraft.network.CipherDecoder;
    }

    public record Request(byte[] data) implements CustomPacketPayload {
        public static final Type<Request> ID = new Type<>(Identifier.fromNamespaceAndPath("atomchat", "account_input"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.ofMember(
                (p, b) -> b.writeByteArray(p.data()), b -> new Request(b.readByteArray(AccountFormWire.MAX_BYTES)));
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record Reply(byte[] data) implements CustomPacketPayload {
        public static final Type<Reply> ID = new Type<>(Identifier.fromNamespaceAndPath("atomchat", "account_prompt"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Reply> CODEC = StreamCodec.ofMember(
                (p, b) -> b.writeByteArray(p.data()), b -> new Reply(b.readByteArray(AccountFormWire.MAX_BYTES)));
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Request.ID, Request.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Reply.ID, Reply.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Request.ID, (p, c) ->
                c.server().execute(() -> AccountForms.receive(c.player(), p.data())));
        AccountForms.installTransport(new AccountForms.Transport() {
            public boolean available(Object player) {
                var target = (ServerPlayer) player;
                if (target.connection == null || !ServerPlayNetworking.canSend(target, Reply.ID)) return false;
                var channels = target.level().getServer().getConnection().getConnections();
                synchronized (channels) {
                    return channels.stream().anyMatch(c -> c.getPacketListener() == target.connection && encrypted(c));
                }
            }
            public void send(Object player, byte[] data) {
                ServerPlayNetworking.send((ServerPlayer) player, new Reply(data));
            }
        });
    }
}
