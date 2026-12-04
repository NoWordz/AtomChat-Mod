package com.atom.chat.net;

import com.atom.chat.api.auth.AccountForms;
import net.minecraft.server.level.ServerPlayer;

public final class AccountFormPayloads {
    private AccountFormPayloads() {}

    public record Request(byte[] data) {}
    public record Reply(byte[] data) {}

    static final PlayChannel channel = new PlayChannel("account_form")
            .serverbound(0, Request.class, (p, b) -> b.writeByteArray(p.data()),
                    b -> new Request(b.readByteArray(AccountFormWire.MAX_BYTES)),
                    (p, player) -> AccountForms.receive(player, p.data()))
            .clientbound(1, Reply.class, (p, b) -> b.writeByteArray(p.data()),
                    b -> new Reply(b.readByteArray(AccountFormWire.MAX_BYTES)));

    public static void register() {
        AccountForms.installTransport(new AccountForms.Transport() {
            public boolean available(Object player) {
                var target = (ServerPlayer) player;
                if (target.connection == null || target.getServer() == null || !(channel.canSend(target))) return false;
                var channels = target.getServer().getConnection().getConnections();
                synchronized (channels) {
                    return channels.stream().anyMatch(c -> c.getPacketListener() == target.connection && c.isEncrypted());
                }
            }
            public void send(Object player, byte[] data) { channel.send((ServerPlayer) player, new Reply(data)); }
        });
    }
}
