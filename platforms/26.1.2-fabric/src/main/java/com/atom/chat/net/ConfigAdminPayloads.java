package com.atom.chat.net;
import com.atom.chat.config.AdminProtocol;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
public final class ConfigAdminPayloads {
    private ConfigAdminPayloads() {}
    private static void write(AdminProtocol.Chunk c,RegistryFriendlyByteBuf b){b.writeInt(c.id());b.writeVarInt(c.index());b.writeVarInt(c.count());b.writeUtf(c.text(),8000);}
    private static AdminProtocol.Chunk read(RegistryFriendlyByteBuf b){return new AdminProtocol.Chunk(b.readInt(),b.readVarInt(),b.readVarInt(),b.readUtf(8000));}
    public record Request(AdminProtocol.Chunk chunk) implements CustomPacketPayload {
        public static final Type<Request> ID=new Type<>(Identifier.fromNamespaceAndPath("atomchat","admin_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.ofMember((p,b)->write(p.chunk(),b),b->new Request(read(b)));
        public Type<? extends CustomPacketPayload> type(){return ID;}
    }
    public record Reply(AdminProtocol.Chunk chunk) implements CustomPacketPayload {
        public static final Type<Reply> ID=new Type<>(Identifier.fromNamespaceAndPath("atomchat","admin_reply"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Reply> CODEC=StreamCodec.ofMember((p,b)->write(p.chunk(),b),b->new Reply(read(b)));
        public Type<? extends CustomPacketPayload> type(){return ID;}
    }
    public static void register(){
        PayloadTypeRegistry.serverboundPlay().register(Request.ID,Request.CODEC);PayloadTypeRegistry.clientboundPlay().register(Reply.ID,Reply.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Request.ID,(p,c)->c.server().execute(()->ConfigScreenServer.onAdmin(c.player(),p.chunk())));
    }
    public static void sendPlayerChunk(Object player,AdminProtocol.Chunk c){ServerPlayNetworking.send((net.minecraft.server.level.ServerPlayer)player,new Reply(c));}
}
