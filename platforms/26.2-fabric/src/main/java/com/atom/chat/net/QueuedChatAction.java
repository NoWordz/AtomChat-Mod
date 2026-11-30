package com.atom.chat.net;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketType;
import net.minecraft.network.protocol.game.ServerGamePacketListener;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/** Internal queue entry for the work Minecraft created after inspecting a chat packet. */
public record QueuedChatAction(PacketType<? extends Packet<ServerGamePacketListener>> type, Runnable action)
        implements Packet<ServerGamePacketListener>, Runnable {
    @Override
    public void handle(ServerGamePacketListener listener) {
        var server = ((ServerGamePacketListenerImpl) listener).player.level().getServer();
        // Keep the vanilla task runner's reentrancy boundary during the callback.
        server.execute(action);
    }

    @Override
    public void run() {
        action.run();
    }
}
