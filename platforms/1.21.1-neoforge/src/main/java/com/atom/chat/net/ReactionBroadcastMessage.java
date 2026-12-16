package com.atom.chat.net;
import java.util.UUID;
import net.minecraft.network.chat.OutgoingChatMessage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
/** One native broadcast, including console /say, has one identity across its actual recipients. */
public final class ReactionBroadcastMessage implements OutgoingChatMessage {
    private final OutgoingChatMessage delegate;
    private final UUID id=UUID.randomUUID();
    public com.atom.chat.api.card.ShareCard publicCard() {
        return cardDelivery == null ? null : cardDelivery.card().hidePrivateRedPacketPassword();
    }
    public UUID broadcastId() { return id; }
    private final CardCompanionServer.PlayerShareDelivery cardDelivery;
    public ReactionBroadcastMessage(OutgoingChatMessage delegate, CardCompanionServer.PlayerShareDelivery cardDelivery) {
        this.delegate=delegate;
        this.cardDelivery=cardDelivery;
    }
    @Override public Component content() { return delegate.content(); }
    @Override public void sendToPlayer(ServerPlayer receiver,boolean filtered,net.minecraft.network.chat.ChatType.Bound bound) {
        Object source = ReactionPacketIdentity.source(delegate);
        try (var scope = ReactionCompanionServer.broadcastDelivery(receiver,source,id)) {
            if (cardDelivery == null) {
                delegate.sendToPlayer(receiver,filtered,bound);
            } else {
                CardCompanionServer.sendPlayerShare(receiver, filtered, bound.decorate(delegate.content()),
                        cardDelivery, () -> delegate.sendToPlayer(receiver,filtered,bound));
            }
        }
    }
}
