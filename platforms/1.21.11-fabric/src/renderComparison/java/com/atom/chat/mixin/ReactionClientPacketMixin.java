package com.atom.chat.mixin;

import com.atom.chat.net.CardCompanionClient;
import com.atom.chat.net.ReactionPacketIdentity;
import com.atom.chat.reaction.ReactionClient;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Keeps the companion data attached when vanilla delivers the corresponding chat packet. */
@Mixin(ClientPacketListener.class)
public class ReactionClientPacketMixin {
    @Redirect(method = "handleSystemChat", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/multiplayer/chat/ChatListener;handleSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void atomchat$deliverSystem(ChatListener listener, Component content, boolean overlay,
                                       ClientboundSystemChatPacket packet) {
        if (overlay) {
            listener.handleSystemMessage(content, true);
            return;
        }
        var fingerprint = ReactionPacketIdentity.of(packet, Minecraft.getInstance().level.registryAccess());
        try (var ignored = ReactionClient.incoming(fingerprint)) {
            CardCompanionClient.deliverConvertedShare(fingerprint, content,
                    () -> listener.handleSystemMessage(content, false));
        }
    }

    @Redirect(method = "handlePlayerChat", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/multiplayer/chat/ChatListener;handlePlayerChatMessage(Lnet/minecraft/network/chat/PlayerChatMessage;Lcom/mojang/authlib/GameProfile;Lnet/minecraft/network/chat/ChatType$Bound;)V"))
    private void atomchat$deliverPlayer(ChatListener listener, PlayerChatMessage message, GameProfile profile,
                                       ChatType.Bound bound, ClientboundPlayerChatPacket packet) {
        CardCompanionClient.discardConvertedShare();
        var fingerprint = ReactionPacketIdentity.of(packet, Minecraft.getInstance().level.registryAccess());
        try (var ignored = ReactionClient.incoming(fingerprint)) {
            listener.handlePlayerChatMessage(message, profile, bound);
        }
    }

    @Redirect(method = "handleDisguisedChat", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/multiplayer/chat/ChatListener;handleDisguisedChatMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/ChatType$Bound;)V"))
    private void atomchat$deliverDisguised(ChatListener listener, Component content, ChatType.Bound bound,
                                          ClientboundDisguisedChatPacket packet) {
        CardCompanionClient.discardConvertedShare();
        var fingerprint = ReactionPacketIdentity.of(packet, Minecraft.getInstance().level.registryAccess());
        try (var ignored = ReactionClient.incoming(fingerprint)) {
            listener.handleDisguisedChatMessage(content, bound);
        }
    }
}
