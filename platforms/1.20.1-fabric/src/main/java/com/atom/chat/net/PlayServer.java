package com.atom.chat.net;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayServer {
    private static final Map<ServerGamePacketListenerImpl, List<PlayChannel.ServerboundReader>> READERS =
            new ConcurrentHashMap<>();

    private PlayServer() {}

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 20 != 0) return;
            long now = System.nanoTime();
            READERS.forEach((connection, readers) -> {
                if (connection.player.getServer() == server) {
                    readers.forEach(reader -> reader.expire(now));
                }
            });
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> READERS.remove(handler));
        ServerPlayConnectionEvents.INIT.register((handler, server) -> {
            var readers = new ArrayList<PlayChannel.ServerboundReader>();
            for (PlayChannel channel : new PlayChannel[]{
                    AvatarPayloads.CHANNEL, CardPayloads.CHANNEL, ConfigPayloads.CHANNEL, ConfigAdminPayloads.channel,
                    AccountFormPayloads.channel,
                    MediaPayloads.CHANNEL, MentionAllPayloads.channel, PackPayloads.CHANNEL, PokePayloads.CHANNEL,
                    ProfilePayloads.CHANNEL, ReactionPayloads.CHANNEL, ReactionPayloads.EXPANDED}) {
                var reader = new PlayChannel.ServerboundReader();
                readers.add(reader);
                ServerPlayNetworking.registerReceiver(handler, channel.id, (srv, ignored, connection, buffer, sender) -> {
                    PlayChannel.Incoming incoming;
                    try {
                        incoming = channel.decodeServerbound(reader, buffer);
                    } catch (RuntimeException invalid) {
                        return;
                    }
                    if (incoming != null) {
                        srv.execute(() -> {
                            if (connection.isAcceptingMessages()) {
                                incoming.packet().handle(incoming.payload(), connection.player);
                            }
                        });
                    }
                });
            }
            READERS.put(handler, List.copyOf(readers));
            // An S2C-only extension also needs to advertise its availability to the sender.
            ServerPlayNetworking.registerReceiver(handler, CardPayloads.CONVERTED.id,
                    (srv, player, connection, buffer, sender) -> {});
        });
    }
}
