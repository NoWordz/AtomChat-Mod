package com.atom.chat.mixin;

import com.atom.chat.net.ReactionCompanionServer;
import com.atom.chat.reaction.ReactionBroadcastFunction;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(PlayerList.class)
public class ReactionSystemBroadcastMixin {
    // Vanilla announces a join before adding the player. With no recipients the redirect below never runs.
    @org.spongepowered.asm.mixin.injection.Inject(method="broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V", at=@At("HEAD"))
    private void atomchat$firstJoin(Component original, boolean overlay, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        var players = (PlayerList) (Object) this;
        if (overlay || !players.getPlayers().isEmpty()
                || !(original.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents event)
                || !com.atom.chat.history.ServerHistory.joinEvent(event.getKey())) return;
        com.atom.chat.history.ServerHistory.capture(java.util.UUID.randomUUID(), () -> new com.atom.chat.history.HistoryStore.Entry(
                System.currentTimeMillis(), false, null, false, true, null, null, null, null, null,
                original.getString(), com.atom.chat.platform.ComponentJson.toJson(original, players.getServer().registryAccess())));
    }

    @ModifyVariable(method="broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Ljava/util/function/Function;Z)V",at=@At("HEAD"),argsOnly=true)
    private Function<ServerPlayer,Component> atomchat$broadcastId(Function<ServerPlayer,Component> original) {
        return new ReactionBroadcastFunction<>(original);
    }
    @Redirect(method="broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Ljava/util/function/Function;Z)V",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerPlayer;sendSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void atomchat$recipient(ServerPlayer receiver,Component content,boolean overlay,
            Component original,Function<ServerPlayer,Component> function,boolean originalOverlay) {
        var broadcast = (ReactionBroadcastFunction<?,?>) function;
        var id = broadcast.id();
        if (!overlay && content == original && original.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents event
                && com.atom.chat.history.ServerHistory.publicEvent(event.getKey()) && broadcast.firstDelivery()) {
            com.atom.chat.history.ServerHistory.capture(id, () -> new com.atom.chat.history.HistoryStore.Entry(
                    System.currentTimeMillis(), false, null, false, true, null, null, null, null, null,
                    original.getString(), com.atom.chat.platform.ComponentJson.toJson(original, receiver.level().getServer().registryAccess())));
        }
        try(var ignored=ReactionCompanionServer.broadcastDelivery(receiver,content,id,overlay)) { receiver.sendSystemMessage(content,overlay); }
    }
    @Redirect(method="broadcastChatMessage(Lnet/minecraft/network/chat/PlayerChatMessage;Ljava/util/function/Predicate;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/network/chat/ChatType$Bound;)V",at=@At(value="INVOKE",target="Lnet/minecraft/network/chat/OutgoingChatMessage;create(Lnet/minecraft/network/chat/PlayerChatMessage;)Lnet/minecraft/network/chat/OutgoingChatMessage;"))
    private net.minecraft.network.chat.OutgoingChatMessage atomchat$nativeBroadcast(net.minecraft.network.chat.PlayerChatMessage message,
            net.minecraft.network.chat.PlayerChatMessage original, java.util.function.Predicate<ServerPlayer> filter,
            ServerPlayer sender, net.minecraft.network.chat.ChatType.Bound bound) {
        var delivery = new com.atom.chat.net.ReactionBroadcastMessage(net.minecraft.network.chat.OutgoingChatMessage.create(message),
                com.atom.chat.net.CardCompanionServer.claimPlayerShare(sender, original));
        if (sender != null && sender.getUUID().equals(message.sender()) && message.filterMask().isEmpty()
                && "chat.type.text".equals(bound.chatType().value().chat().translationKey())) {
            com.atom.chat.history.ServerHistory.capture(delivery.broadcastId(), () -> {
                var body = delivery.content();
                var line = bound.decorate(body);
                var quote = com.atom.chat.chat.QuoteParser.parse(body.getString());
                return new com.atom.chat.history.HistoryStore.Entry(System.currentTimeMillis(), false, null, false, false,
                        quote == null ? null : quote.quoteName(), quote == null ? null : quote.quoteText(),
                        sender.getUUID().toString(), bound.name().getString(), sender.getGameProfile().name(),
                        quote == null ? body.getString() : quote.body(), com.atom.chat.platform.ComponentJson.toJson(line, sender.level().getServer().registryAccess()),
                        com.atom.chat.platform.ComponentJson.toJson(bound.name(), sender.level().getServer().registryAccess()),
                        quote == null ? com.atom.chat.platform.ComponentJson.toJson(body, sender.level().getServer().registryAccess()) : null).withCard(delivery.publicCard());
            });
        }
        return delivery;
    }
}
