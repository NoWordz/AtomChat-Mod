package com.atom.chat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.atom.chat.chat.ChatPipeline;
import com.atom.chat.chat.MessageCapture;
import com.atom.chat.chat.PrivateChatParser;
import com.atom.chat.chat.SenderMeta;
import com.atom.chat.chat.SystemChatDelivery;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.network.message.MessageHandler;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.network.message.MessageType;
import net.minecraft.network.message.SignedMessage;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.time.Instant;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * Captures identity at actual HUD delivery, preserving private routing and visible filtered bodies.
 * Native reaction identity is carried separately from display content.
 */
@Mixin(value = MessageHandler.class, priority = 500)
public class MessageHandlerMixin {
    @Shadow private void process(net.minecraft.network.message.MessageSignatureData signature,
                                 BooleanSupplier callback) { throw new AssertionError(); }

    @Redirect(method = "onChatMessage", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/network/message/MessageHandler;process(Lnet/minecraft/network/message/MessageSignatureData;Ljava/util/function/BooleanSupplier;)V"))
    private void atomchat$deferShareCard(MessageHandler handler, net.minecraft.network.message.MessageSignatureData signature,
                                         BooleanSupplier callback, SignedMessage message, GameProfile profile,
                                         MessageType.Parameters bound) {
        process(signature, com.atom.chat.net.CardCompanionClient.deferNativeShare(
                message.getSender(), message.getSignedContent(), message.filterMask().isPassThrough(), callback));
    }

    @org.spongepowered.asm.mixin.injection.ModifyVariable(method="process(Lnet/minecraft/network/message/MessageSignatureData;Ljava/util/function/BooleanSupplier;)V",at=@At("HEAD"),argsOnly=true)
    private java.util.function.BooleanSupplier atomchat$reactionDelivery(java.util.function.BooleanSupplier original) {
        return com.atom.chat.reaction.ReactionClient.defer(original);
    }

    @WrapOperation(method = "processChatMessageInternal", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/hud/ChatHud;addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V"))
    private void atomchat$captureVisiblePlayer(ChatHud hud, Text visible,
            net.minecraft.network.message.MessageSignatureData signature, net.minecraft.client.gui.hud.MessageIndicator indicator,
            Operation<Void> add, MessageType.Parameters bound, SignedMessage message, Text decorated,
            GameProfile gameProfile, boolean secure, Instant instant) {
        MessageCapture.deliver(Text.class, visible, signature,
                actual -> atomchat$nativeMeta(bound, message, gameProfile, actual),
                () -> add.call(hud, visible, signature, indicator));
    }

    @org.spongepowered.asm.mixin.Unique
    private SenderMeta atomchat$nativeMeta(MessageType.Parameters bound, SignedMessage message,
                                           GameProfile gameProfile, Text visible) {
        UUID uuid = message.getSender() != null ? message.getSender() : gameProfile.getId();
        Text body = message.filterMask().isPassThrough() ? message.getContent()
                : message.filterMask().getFilteredText(message.getSignedContent());
        var local = MinecraftClient.getInstance().player;
        SenderMeta meta = body == null ? null : ChatPipeline.deliveredPlayerLine(bound.applyChatDecoration(body),
                visible, bound.name(), body, uuid, gameProfile.getName(), local == null ? null : local.getUuid());
        if (meta != null && !meta.system()) {
            meta = meta.withOriginalContent(message.getSignedContent());
            if (!meta.whisper()) meta = meta.withPublicEchoEligible(ChatPipeline.isNativePublicEcho(bound));
        }
        return meta;
    }

    @WrapOperation(method = "method_45745", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/hud/ChatHud;addMessage(Lnet/minecraft/text/Text;)V"))
    private void atomchat$captureDisguised(ChatHud hud, Text visible, Operation<Void> add) {
        MessageCapture.deliver(Text.class, visible, null, PrivateChatParser::tryParse, () -> add.call(hud, visible));
    }

    @Redirect(method = "onGameMessage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/hud/ChatHud;addMessage(Lnet/minecraft/text/Text;)V"))
    private void atomchat$acceptedSystem(ChatHud hud, Text visible) {
        com.atom.chat.net.CardCompanionClient.bindConvertedShare(visible);
        SystemChatDelivery.addToHud(visible, () -> hud.addMessage(visible));
    }
}
