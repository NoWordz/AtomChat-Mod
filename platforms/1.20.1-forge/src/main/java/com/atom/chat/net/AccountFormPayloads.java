package com.atom.chat.net;

import com.atom.chat.api.auth.AccountForms;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class AccountFormPayloads {
    private AccountFormPayloads() {}

    static SimpleChannel channel;
    public record Request(byte[] data) {}
    public record Reply(byte[] data) {}

    public static void register() {
        channel = NetworkRegistry.newSimpleChannel(ResourceLocation.fromNamespaceAndPath("atomchat", "account_form"),
                () -> "1", NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1"));
        channel.messageBuilder(Request.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((p, b) -> b.writeByteArray(p.data()))
                .decoder(b -> new Request(b.readByteArray(AccountFormWire.MAX_BYTES)))
                .consumerMainThread((p, supplier) -> {
                    var context = supplier.get();
                    if (context.getSender() != null) AccountForms.receive(context.getSender(), p.data());
                    context.setPacketHandled(true);
                }).add();
        channel.messageBuilder(Reply.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((p, b) -> b.writeByteArray(p.data()))
                .decoder(b -> new Reply(b.readByteArray(AccountFormWire.MAX_BYTES)))
                .consumerMainThread((p, supplier) -> {
                    var context = supplier.get();
                    if (FMLEnvironment.dist == Dist.CLIENT) AccountFormClient.INSTANCE.receive(p.data(), context.getNetworkManager());
                    context.setPacketHandled(true);
                }).add();
        AccountForms.installTransport(new AccountForms.Transport() {
            public boolean available(Object player) {
                var target = (ServerPlayer) player;
                return target.connection != null && target.connection.connection.isEncrypted() && channel.isRemotePresent(target.connection.connection);
            }
            public void send(Object player, byte[] data) {
                channel.send(PacketDistributor.PLAYER.with(() -> (ServerPlayer) player), new Reply(data));
            }
        });
    }
}
