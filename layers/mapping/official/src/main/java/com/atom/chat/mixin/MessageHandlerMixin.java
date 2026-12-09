package com.atom.chat.mixin;

import com.atom.chat.chat.ChatPipeline;
import com.atom.chat.chat.MessageCapture;
import com.atom.chat.chat.PrivateChatParser;
import com.atom.chat.chat.SenderMeta;
import com.atom.chat.chat.SystemChatDelivery;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import net.minecraft.network.chat.MessageSignature;
import java.util.function.BooleanSupplier;
import java.time.Instant;

import java.util.UUID;

/**
 * Captures identity at actual HUD delivery, preserving private routing and visible filtered bodies.
 * Native reaction identity is carried separately from display content.
 */
@Mixin(value = ChatListener.class, priority = 500)
public class MessageHandlerMixin {
    @org.spongepowered.asm.mixin.injection.ModifyVariable(method="handleMessage(Lnet/minecraft/network/chat/MessageSignature;Ljava/util/function/BooleanSupplier;)V",at=@At("HEAD"),argsOnly=true)
    private java.util.function.BooleanSupplier atomchat$reactionDelivery(java.util.function.BooleanSupplier original) {
        return com.atom.chat.reaction.ReactionClient.defer(original);
    }

    @Redirect(method = "showMessageToPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V"))
    private void atomchat$acceptedPlayer(ChatComponent hud, Component visible, MessageSignature signature,
                                          net.minecraft.client.GuiMessageTag tag, ChatType.Bound bound,
                                          PlayerChatMessage message, Component decorated, GameProfile gameProfile,
                                          boolean secure, Instant instant) {
        MessageCapture.deliver(atomchat$nativeMeta(bound, message, gameProfile, visible),
                () -> hud.addMessage(visible, signature, tag));
    }

    @Unique
    private SenderMeta atomchat$nativeMeta(ChatType.Bound bound, PlayerChatMessage message,
                                           GameProfile gameProfile, Component delivered) {
        UUID uuid = message.sender() != null ? message.sender() : gameProfile.getId();
        String profile = gameProfile.getName();
        // Never restore masked content through the native unsigned/decorated body.
        Component contentComponent = message.filterMask().isEmpty() ? message.decoratedContent()
                : message.filterMask().applyWithFormatting(message.signedContent());
        if (contentComponent == null) return null;
        Component senderComponent = bound.name();
        Component expected = bound.decorate(contentComponent);
        SenderMeta privateMeta = PrivateChatParser.tryParse(expected);
        if (privateMeta != null) {
            if (privateMeta.system()) return privateMeta;
            var local = Minecraft.getInstance().player;
            boolean outgoing = privateMeta.whisperDirection() == SenderMeta.WhisperDirection.OUTGOING;
            if (outgoing && (local == null || !uuid.equals(local.getUUID()))) {
                return SenderMeta.systemMeta().withEvidence(com.atom.chat.chat.IdentityEvidence.CONFLICT);
            }
            SenderMeta visible = privateMeta;
            if (!expected.equals(delivered)) {
                var visiblePrivate = PrivateChatParser.visibleAfterClientRewrite(
                        privateMeta, PrivateChatParser.tryParse(delivered), uuid);
                if (visiblePrivate == null) return SenderMeta.systemMeta();
                visible = visiblePrivate;
                contentComponent = visiblePrivate.contentComponent();
            }
            String partner = outgoing ? privateMeta.whisperPartner() : profile;
            return new SenderMeta(uuid, outgoing ? profile : visible.senderName(), profile,
                    contentComponent.getString(), false, true, partner,
                    outgoing ? senderComponent : visible.senderComponent(),
                    contentComponent, com.atom.chat.chat.IdentityEvidence.NATIVE,
                    message.signedContent(), outgoing ? privateMeta.whisperPartnerUuid() : uuid)
                    .withWhisperDirection(privateMeta.whisperDirection());
        }
        SenderMeta visible = expected.equals(delivered)
                ? ChatPipeline.nativePublicLine(delivered, senderComponent, contentComponent, uuid, profile)
                : atomchat$modifiedPublic(delivered, senderComponent, uuid, profile);
        return visible.withOriginalContent(message.signedContent())
                .withPublicEchoEligible(ChatPipeline.isNativePublicEcho(bound));
    }

    @Unique
    private static SenderMeta atomchat$modifiedPublic(Component delivered, Component name, UUID uuid, String profile) {
        SenderMeta parsed = ChatPipeline.structuredPlayerLine(delivered);
        Component body = parsed != null && !parsed.system() ? parsed.contentComponent() : delivered;
        return new SenderMeta(uuid, name.getString(), profile, body.getString(), false, name, body)
                .withEvidence(com.atom.chat.chat.IdentityEvidence.NATIVE);
    }

    @Shadow private void handleMessage(MessageSignature signature, BooleanSupplier callback) { throw new AssertionError(); }

    @Redirect(method = "handlePlayerChatMessage", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/chat/ChatListener;handleMessage(Lnet/minecraft/network/chat/MessageSignature;Ljava/util/function/BooleanSupplier;)V"))
    private void atomchat$deferShareCard(ChatListener listener, MessageSignature signature, BooleanSupplier callback,
                                         PlayerChatMessage message, GameProfile profile, ChatType.Bound bound) {
        handleMessage(signature, com.atom.chat.net.CardCompanionClient.deferNativeShare(
                message.sender(), message.signedContent(), message.filterMask().isEmpty(), callback));
    }

    @Redirect(method = "handleSystemMessage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;addMessage(Lnet/minecraft/network/chat/Component;)V"))
    private void atomchat$acceptedSystem(ChatComponent hud, Component visible) {
        com.atom.chat.net.CardCompanionClient.bindConvertedShare(visible);
        SystemChatDelivery.addToHud(visible, () -> hud.addMessage(visible));
    }
}
