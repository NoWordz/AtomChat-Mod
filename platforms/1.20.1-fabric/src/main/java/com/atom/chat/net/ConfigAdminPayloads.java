package com.atom.chat.net;
import com.atom.chat.config.AdminProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
public final class ConfigAdminPayloads {
    private ConfigAdminPayloads() {}
    static final PlayChannel channel = new PlayChannel("config_admin")
            .serverbound(0, Request.class, (payload, buffer) -> write(payload.chunk(), buffer),
                    buffer -> new Request(read(buffer)), (payload, player) -> ConfigScreenServer.onAdmin(player, payload.chunk()))
            .clientbound(1, Reply.class, (payload, buffer) -> write(payload.chunk(), buffer), buffer -> new Reply(read(buffer)));
    public record Request(AdminProtocol.Chunk chunk) {}
    public record Reply(AdminProtocol.Chunk chunk) {}
    private static void write(AdminProtocol.Chunk c,FriendlyByteBuf b){b.writeInt(c.id());b.writeVarInt(c.index());b.writeVarInt(c.count());b.writeUtf(c.text(),8000);}
    private static AdminProtocol.Chunk read(FriendlyByteBuf b){return new AdminProtocol.Chunk(b.readInt(),b.readVarInt(),b.readVarInt(),b.readUtf(8000));}

    public static void sendPlayerChunk(Object player,AdminProtocol.Chunk c){channel.send((ServerPlayer) player,new Reply(c));}
}
