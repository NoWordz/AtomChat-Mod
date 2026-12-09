package com.atom.chat.mixin;

import com.atom.chat.chat.ChatClassifier;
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
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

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

    @Inject(method = "processChatMessageInternal", at = @At("RETURN"))
    private void atomchat$clearDeliveredCapture(CallbackInfoReturnable<Boolean> ci) {
        MessageCapture.consume();
    }

    /** Capture only when the native listener actually delivers a visible message. */
    @Inject(method = "processChatMessageInternal", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/hud/ChatHud;addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V"))
    private void atomchat$captureSignedBeforeAdd(MessageType.Parameters bound, SignedMessage message, Text decorated,
                                            GameProfile gameProfile, boolean secure, Instant instant, CallbackInfoReturnable<Boolean> ci) {
        UUID uuid = message.getSender() != null ? message.getSender() : gameProfile.getId();
        String profile = gameProfile.getName();
        // Never restore masked content through the native unsigned/decorated body.
        Text contentComponent = message.filterMask().isPassThrough() ? message.getContent()
                : message.filterMask().getFilteredText(message.getSignedContent());
        if (contentComponent == null) return;
        String content = contentComponent.getString();
        Text senderComponent = bound.name();
        Text visible = bound.applyChatDecoration(contentComponent);
        SenderMeta privateMeta = PrivateChatParser.tryParse(visible);
        if (privateMeta != null) {
            if (privateMeta.system()) { MessageCapture.set(privateMeta); return; }
            var local = MinecraftClient.getInstance().player;
            boolean outgoing = privateMeta.whisperDirection() == SenderMeta.WhisperDirection.OUTGOING;
            if (outgoing && (local == null || !uuid.equals(local.getUuid()))) {
                MessageCapture.set(SenderMeta.systemMeta().withEvidence(com.atom.chat.chat.IdentityEvidence.CONFLICT));
                return;
            }
            String partner = outgoing ? privateMeta.whisperPartner() : profile;
            MessageCapture.set(new SenderMeta(uuid, outgoing ? profile : privateMeta.senderName(), profile,
                    content, false, true, partner, outgoing ? senderComponent : privateMeta.senderComponent(),
                    contentComponent, com.atom.chat.chat.IdentityEvidence.NATIVE,
                    message.getSignedContent(), outgoing ? privateMeta.whisperPartnerUuid() : uuid)
                    .withWhisperDirection(privateMeta.whisperDirection()));
            return;
        }
        MessageCapture.set(ChatPipeline.nativePublicLine(visible, senderComponent, contentComponent, uuid, profile).withOriginalContent(message.getSignedContent())
                .withPublicEchoEligible(ChatPipeline.isNativePublicEcho(bound)));
    }

    /**
     * Profileless / disguised chat is decorated by {@code method_45745} just
     * before it reaches {@code ChatHud.addMessage}. Injecting there lets us run
     * the text-level parser on the decorated line instead of the raw body.
     */
    @Inject(method = "method_45745", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/hud/ChatHud;addMessage(Lnet/minecraft/text/Text;)V"))
    private void atomchat$captureProfilelessBeforeAdd(MessageType.Parameters bound, Text message,
                                                      Instant instant,
                                                      CallbackInfoReturnable<Boolean> ci) {
        Text decorated = bound.applyChatDecoration(message);
        SenderMeta privateMeta = PrivateChatParser.tryParse(decorated);
        if (privateMeta != null) { MessageCapture.set(privateMeta); return; }
        if (ChatClassifier.isVanillaBroadcast(decorated)) return;
        // The final HUD pass can apply templates to the complete rendered envelope.
        // A profileless bound nickname alone cannot identify a player across servers.
        // Identity-less delivery is classified once, at the final HUD component.
    }

    /**
     * System/game messages. The inject sits on the non-overlay branch that
     * actually calls {@code ChatHud.addMessage}, after vanilla's
     * hide-matched-names and blocked-sender early returns.
     */



    @Inject(method = "method_45745", at = @At("RETURN"))
    private void atomchat$clearDisguisedDelivery(CallbackInfoReturnable<Boolean> ci) {
        MessageCapture.consume();
    }

    @Redirect(method = "onGameMessage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/hud/ChatHud;addMessage(Lnet/minecraft/text/Text;)V"))
    private void atomchat$acceptedSystem(ChatHud hud, Text visible) {
        com.atom.chat.net.CardCompanionClient.bindConvertedShare(visible);
        SystemChatDelivery.addToHud(visible, () -> hud.addMessage(visible));
    }
}
