package com.atom.chat.mixin;

import com.atom.chat.net.CardCompanionServer;
import com.atom.chat.net.QueuedChatAction;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.chat.LastSeenMessages;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ShareChatIntakeMixin {
    @Shadow public ServerPlayer player;

    @WrapOperation(method = "handleChat", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;tryHandleChat(Ljava/lang/String;ZLjava/lang/Runnable;)V"))
    private void atomchat$tagChat(ServerGamePacketListenerImpl listener, String message, boolean command, Runnable action,
                                 Operation<Void> original, ServerboundChatPacket packet) {
        original.call(listener, message, command, new QueuedChatAction(packet.type(), action));
    }

    @WrapOperation(method = "handleChatCommand", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;tryHandleChat(Ljava/lang/String;ZLjava/lang/Runnable;)V"))
    private void atomchat$tagCommand(ServerGamePacketListenerImpl listener, String message, boolean command, Runnable action,
                                    Operation<Void> original, ServerboundChatCommandPacket packet) {
        original.call(listener, message, command, new QueuedChatAction(packet.type(), action));
    }

    @WrapOperation(method = "handleSignedChatCommand", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;tryHandleChat(Ljava/lang/String;ZLjava/lang/Runnable;)V"))
    private void atomchat$tagSignedCommand(ServerGamePacketListenerImpl listener, String message, boolean command, Runnable action,
                                          Operation<Void> original, ServerboundChatCommandSignedPacket packet) {
        original.call(listener, message, command, new QueuedChatAction(packet.type(), action));
    }

    // Enter the same packet queue as Fabric custom payloads once vanilla has processed ACKs.
    @Redirect(method = "tryHandleChat", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/MinecraftServer;execute(Ljava/lang/Runnable;)V"))
    private void atomchat$queueInPacketOrder(MinecraftServer server, Runnable action) {
        if (action instanceof QueuedChatAction queued && !server.isSameThread()) {
            server.packetProcessor().scheduleIfPossible((ServerGamePacketListenerImpl) (Object) this, queued);
        } else {
            server.execute(action);
        }
    }

    // Only the player-chat decoder reaches this successful return, before async filtering.
    @Inject(method = "getSignedMessage(Lnet/minecraft/network/protocol/game/ServerboundChatPacket;Lnet/minecraft/network/chat/LastSeenMessages;)Lnet/minecraft/network/chat/PlayerChatMessage;", at = @At("RETURN"))
    private void atomchat$bindAcceptedShare(ServerboundChatPacket packet, LastSeenMessages acknowledged,
                                            CallbackInfoReturnable<PlayerChatMessage> result) {
        CardCompanionServer.bindAcceptedPlayerShare(player, result.getReturnValue());
    }
}
