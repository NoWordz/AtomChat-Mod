package com.atom.chat.mixin;

import com.atom.chat.net.ReactionCompanionServer;
import com.atom.chat.reaction.ReactionBroadcastFunction;
import java.util.function.Function;
import net.minecraft.server.PlayerManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(PlayerManager.class)
public class ReactionSystemBroadcastMixin {
    // Vanilla announces a join before adding the player. With no recipients the redirect below never runs.
    @org.spongepowered.asm.mixin.injection.Inject(method="broadcast(Lnet/minecraft/text/Text;Z)V", at=@At("HEAD"))
    private void atomchat$firstJoin(Text original, boolean overlay, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        var players = (PlayerManager) (Object) this;
        if (overlay || !players.getPlayerList().isEmpty()
                || !(original.getContent() instanceof net.minecraft.text.TranslatableTextContent event)
                || !com.atom.chat.history.ServerHistory.joinEvent(event.getKey())) return;
        com.atom.chat.history.ServerHistory.capture(java.util.UUID.randomUUID(), () -> new com.atom.chat.history.HistoryStore.Entry(
                System.currentTimeMillis(), false, null, false, true, null, null, null, null, null,
                original.getString(), Text.Serialization.toJsonString(original, players.getServer().getRegistryManager())));
    }

    @ModifyVariable(method="broadcast(Lnet/minecraft/text/Text;Ljava/util/function/Function;Z)V",at=@At("HEAD"),argsOnly=true)
    private Function<ServerPlayerEntity,Text> atomchat$broadcastId(Function<ServerPlayerEntity,Text> original) {
        return new ReactionBroadcastFunction<>(original);
    }
    @Redirect(method="broadcast(Lnet/minecraft/text/Text;Ljava/util/function/Function;Z)V",at=@At(value="INVOKE",target="Lnet/minecraft/server/network/ServerPlayerEntity;sendMessageToClient(Lnet/minecraft/text/Text;Z)V"))
    private void atomchat$recipient(ServerPlayerEntity receiver,Text content,boolean overlay,
            Text original,Function<ServerPlayerEntity,Text> function,boolean originalOverlay) {
        var broadcast = (ReactionBroadcastFunction<?,?>) function;
        var id = broadcast.id();
        if (!overlay && content == original && original.getContent() instanceof net.minecraft.text.TranslatableTextContent event
                && com.atom.chat.history.ServerHistory.publicEvent(event.getKey()) && broadcast.firstDelivery()) {
            com.atom.chat.history.ServerHistory.capture(id, () -> new com.atom.chat.history.HistoryStore.Entry(
                    System.currentTimeMillis(), false, null, false, true, null, null, null, null, null,
                    original.getString(), Text.Serialization.toJsonString(original, receiver.getServer().getRegistryManager())));
        }
        try(var ignored=ReactionCompanionServer.broadcastDelivery(receiver,content,id,overlay)) { receiver.sendMessageToClient(content,overlay); }
    }
    @Redirect(method="broadcast(Lnet/minecraft/network/message/SignedMessage;Ljava/util/function/Predicate;Lnet/minecraft/server/network/ServerPlayerEntity;Lnet/minecraft/network/message/MessageType$Parameters;)V",at=@At(value="INVOKE",target="Lnet/minecraft/network/message/SentMessage;of(Lnet/minecraft/network/message/SignedMessage;)Lnet/minecraft/network/message/SentMessage;"))
    private net.minecraft.network.message.SentMessage atomchat$nativeBroadcast(net.minecraft.network.message.SignedMessage message,
            net.minecraft.network.message.SignedMessage original, java.util.function.Predicate<ServerPlayerEntity> filter,
            ServerPlayerEntity sender, net.minecraft.network.message.MessageType.Parameters bound) {
        var delivery = new com.atom.chat.net.ReactionBroadcastMessage(net.minecraft.network.message.SentMessage.of(message),
                com.atom.chat.net.CardCompanionServer.claimPlayerShare(sender, original));
        if (sender != null && sender.getUuid().equals(message.getSender()) && message.filterMask().isPassThrough()
                && "chat.type.text".equals(bound.type().value().chat().translationKey())) {
            com.atom.chat.history.ServerHistory.capture(delivery.broadcastId(), () -> {
                var body = delivery.content();
                var line = bound.applyChatDecoration(body);
                var quote = com.atom.chat.chat.QuoteParser.parse(body.getString());
                return new com.atom.chat.history.HistoryStore.Entry(System.currentTimeMillis(), false, null, false, false,
                        quote == null ? null : quote.quoteName(), quote == null ? null : quote.quoteText(),
                        sender.getUuid().toString(), bound.name().getString(), sender.getGameProfile().getName(),
                        quote == null ? body.getString() : quote.body(), Text.Serialization.toJsonString(line, sender.getServer().getRegistryManager()),
                        Text.Serialization.toJsonString(bound.name(), sender.getServer().getRegistryManager()),
                        quote == null ? Text.Serialization.toJsonString(body, sender.getServer().getRegistryManager()) : null).withCard(delivery.publicCard());
            });
        }
        return delivery;
    }
}
