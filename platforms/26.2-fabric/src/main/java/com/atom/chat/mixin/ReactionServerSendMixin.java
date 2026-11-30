package com.atom.chat.mixin;

import com.atom.chat.net.CardCompanionServer;
import com.atom.chat.net.ReactionCompanionServer;
import com.atom.chat.reaction.ReactionTransport;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerCommonPacketListenerImpl.class)
public class ReactionServerSendMixin {
    @Redirect(
            method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/Connection;send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V"))
    private void atomchat$orderedDelivery(Connection connection, Packet<?> packet,
                                          ChannelFutureListener listener, boolean flush) {
        ReactionTransport.sendPair(connection, () -> {
            if ((Object) this instanceof ServerGamePacketListenerImpl play) {
                CardCompanionServer.onOutboundPlayerShare(play.player, packet);
                ReactionCompanionServer.onOutbound(play.player, packet);
            }
        }, () -> connection.send(packet, listener, flush));
    }
}
