package com.atom.chat.net;
import com.atom.chat.api.auth.AccountForms;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.api.distmarker.Dist;
import net.minecraft.server.level.ServerPlayer;

public final class AccountFormPayloads {
    private AccountFormPayloads() {}

    public record Request(byte[] data) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("atomchat", "account_input"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of(
                (b, p) -> b.writeByteArray(p.data()), b -> new Request(b.readByteArray(AccountFormWire.MAX_BYTES)));
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Reply(byte[] data) implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("atomchat", "account_prompt"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Reply> CODEC = StreamCodec.of(
                (b, p) -> b.writeByteArray(p.data()), b -> new Reply(b.readByteArray(AccountFormWire.MAX_BYTES)));
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1").optional();
        registrar.playToServer(Request.TYPE, Request.CODEC, (p, c) ->
                c.enqueueWork(() -> {
                    if (c.player() instanceof ServerPlayer player) AccountForms.receive(player, p.data());
                }));
        registrar.playToClient(Reply.TYPE, Reply.CODEC, (p, c) -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                c.enqueueWork(() -> AccountFormClient.INSTANCE.receive(p.data(), c.connection()));
            }
        });
        AccountForms.installTransport(new AccountForms.Transport() {
            public boolean available(Object player) {
                var target = (ServerPlayer) player;
                if (target.connection == null || target.getServer() == null || !(target.connection.hasChannel(Reply.TYPE))) return false;
                var channels = target.getServer().getConnection().getConnections();
                synchronized (channels) {
                    return channels.stream().anyMatch(c -> c.getPacketListener() == target.connection && c.isEncrypted());
                }
            }
            public void send(Object player, byte[] data) {
                PacketDistributor.sendToPlayer((ServerPlayer) player, new Reply(data));
            }
        });
    }
}
