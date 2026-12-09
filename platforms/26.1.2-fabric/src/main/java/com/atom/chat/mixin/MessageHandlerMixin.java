package com.atom.chat.mixin;

import com.atom.chat.chat.ChatPipeline;
import com.atom.chat.chat.MessageCapture;
import com.atom.chat.chat.PrivateChatParser;
import com.atom.chat.chat.SenderMeta;
import com.atom.chat.chat.SystemChatDelivery;
import com.atom.chat.net.CardCompanionClient;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.authlib.GameProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.time.Instant;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.network.chat.MessageSignature;

/**
 * Captures identity at actual HUD delivery, preserving private routing and visible filtered bodies.
 * Native reaction identity is carried separately from display content.
 */
@Mixin(value = ChatListener.class, priority = 500)
public class MessageHandlerMixin {
    @Shadow private void handleMessage(net.minecraft.network.chat.MessageSignature signature,
                                 BooleanSupplier callback) { throw new AssertionError(); }

    @Redirect(method = "handlePlayerChatMessage", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/chat/ChatListener;handleMessage(Lnet/minecraft/network/chat/MessageSignature;Ljava/util/function/BooleanSupplier;)V"))
    private void atomchat$deferShareCard(ChatListener handler, net.minecraft.network.chat.MessageSignature signature,
                                         BooleanSupplier callback, PlayerChatMessage message, GameProfile profile,
                                         ChatType.Bound bound) {
        handleMessage(signature, com.atom.chat.net.CardCompanionClient.deferNativeShare(
                message.sender(), message.signedContent(), message.filterMask().isEmpty(), callback));
    }

    @org.spongepowered.asm.mixin.injection.ModifyVariable(method="handleMessage(Lnet/minecraft/network/chat/MessageSignature;Ljava/util/function/BooleanSupplier;)V",at=@At("HEAD"),argsOnly=true)
    private java.util.function.BooleanSupplier atomchat$reactionDelivery(java.util.function.BooleanSupplier original) {
        return com.atom.chat.reaction.ReactionClient.defer(original);
    }

    @WrapOperation(method = "showMessageToPlayer", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/components/ChatComponent;addPlayerMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V"))
    private void atomchat$captureVisiblePlayer(ChatComponent hud, Component visible, MessageSignature signature, GuiMessageTag tag,
                                               Operation<Void> add, ChatType.Bound bound, PlayerChatMessage message,
                                               Component decorated, GameProfile gameProfile, boolean secure, Instant instant) {
        MessageCapture.deliver(atomchat$nativeMeta(bound, message, gameProfile),
                () -> add.call(hud, visible, signature, tag));
    }

    @org.spongepowered.asm.mixin.Unique
    private SenderMeta atomchat$nativeMeta(ChatType.Bound bound, PlayerChatMessage message, GameProfile gameProfile) {
        UUID uuid = message.sender() != null ? message.sender() : gameProfile.id();
        String profile = gameProfile.name();
        Component body = message.filterMask().isEmpty() ? message.decoratedContent()
                : message.filterMask().applyWithFormatting(message.signedContent());
        if (body == null) return null;
        Component visible = bound.decorate(body);
        SenderMeta privateMeta = PrivateChatParser.tryParse(visible);
        if (privateMeta == null) {
            return ChatPipeline.nativePublicLine(visible, bound.name(), body, uuid, profile)
                    .withOriginalContent(message.signedContent())
                    .withPublicEchoEligible(ChatPipeline.isNativePublicEcho(bound));
        }
        if (privateMeta.system()) return privateMeta;
        var local = Minecraft.getInstance().player;
        boolean outgoingKey = PrivateChatParser.isOutgoingKey(bound.chatType().value().chat().translationKey());
        if (outgoingKey && (local == null || !uuid.equals(local.getUUID()))) {
            return SenderMeta.systemMeta().withEvidence(com.atom.chat.chat.IdentityEvidence.CONFLICT);
        }
        return new SenderMeta(uuid, outgoingKey ? profile : privateMeta.senderName(), profile, body.getString(), false, true,
                outgoingKey ? privateMeta.whisperPartner() : profile, outgoingKey ? bound.name() : privateMeta.senderComponent(),
                body, com.atom.chat.chat.IdentityEvidence.NATIVE, message.signedContent(),
                outgoingKey ? privateMeta.whisperPartnerUuid() : uuid)
                .withWhisperDirection(privateMeta.whisperDirection());
    }

    @WrapOperation(method = "lambda$handleDisguisedChatMessage$0", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/components/ChatComponent;addPlayerMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V"))
    private void atomchat$captureDisguised(ChatComponent hud, Component visible, MessageSignature signature, GuiMessageTag tag,
                                          Operation<Void> add, ChatType.Bound bound, Component body, Instant instant) {
        SenderMeta meta = PrivateChatParser.tryParse(bound.decorate(body));
        MessageCapture.deliver(meta, () -> add.call(hud, visible, signature, tag));
    }

    @WrapMethod(method = "handleSystemMessage")
    private void atomchat$scopeSystemMessage(Component incoming, boolean fromServer, Operation<Void> handle) {
        SystemChatDelivery.listen(incoming, () ->
                CardCompanionClient.deliverSystemMessage(incoming, () -> handle.call(incoming, fromServer)));
    }

    @WrapOperation(method = "handleSystemMessage", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/components/ChatComponent;addServerSystemMessage(Lnet/minecraft/network/chat/Component;)V"))
    private void atomchat$bindConvertedShare(ChatComponent hud, Component visible, Operation<Void> addMessage) {
        // A decorator can replace the component between packet receipt and this HUD call.
        CardCompanionClient.bindConvertedShare(visible);
        SystemChatDelivery.addToHud(visible, () -> addMessage.call(hud, visible));
    }
}
