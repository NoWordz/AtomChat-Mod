package com.atom.chat.net;
import com.atom.chat.api.auth.AccountForms;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.server.network.ServerPlayerEntity;

public final class AccountFormPayloads {
    private AccountFormPayloads() {}

    public record Request(byte[] data) implements CustomPayload {
        public static final Id<Request> ID = new Id<>(Identifier.of("atomchat", "account_input"));
        public static final PacketCodec<RegistryByteBuf, Request> CODEC = PacketCodec.of(
                (p, b) -> b.writeByteArray(p.data()), b -> new Request(b.readByteArray(AccountFormWire.MAX_BYTES)));
        public Id<? extends CustomPayload> getId() { return ID; }
    }

    public record Reply(byte[] data) implements CustomPayload {
        public static final Id<Reply> ID = new Id<>(Identifier.of("atomchat", "account_prompt"));
        public static final PacketCodec<RegistryByteBuf, Reply> CODEC = PacketCodec.of(
                (p, b) -> b.writeByteArray(p.data()), b -> new Reply(b.readByteArray(AccountFormWire.MAX_BYTES)));
        public Id<? extends CustomPayload> getId() { return ID; }
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(Request.ID, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(Reply.ID, Reply.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Request.ID, (p, c) ->
                c.server().execute(() -> AccountForms.receive(c.player(), p.data())));
        AccountForms.installTransport(new AccountForms.Transport() {
            public boolean available(Object player) {
                var target = (ServerPlayerEntity) player;
                if (target.networkHandler == null || target.getServer() == null || !(ServerPlayNetworking.canSend(target, Reply.ID))) return false;
                var channels = target.getServer().getNetworkIo().getConnections();
                synchronized (channels) {
                    return channels.stream().anyMatch(c -> c.getPacketListener() == target.networkHandler && c.isEncrypted());
                }
            }
            public void send(Object player, byte[] data) {
                ServerPlayNetworking.send((ServerPlayerEntity) player, new Reply(data));
            }
        });
    }
}
