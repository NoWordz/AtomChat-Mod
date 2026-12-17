package com.atom.chat.api.ui;
import java.util.UUID;
import com.atom.chat.chat.*;
import io.github.humbleui.skija.Canvas;
public interface LiveBody {
    default boolean customDraw(){return true;}
    float width(float height);
    void draw(Canvas canvas,float x,float y,float w,float h,int color);
    static boolean allowed(UUID author,String name) {return com.atom.chat.channel.ChannelNetwork.allowsLive(author,name);}
    default boolean scoped(){return false;}
    default boolean reply(String text){return false;}
    default String bannerLabel() { return null; }
    default void drawBanner(Canvas canvas, float x, float y, float w, float h, int color) {}
    void activate();
    void react(String emoji);
    default void publish(UUID id,UUID author,String name,boolean own,UUID partner,String partnerName,String label) {
        ChatMessage row=ChatMessage.live(id,author,name,own,label,this);
        if (partner == null) {
            ChatStore.get().add(row);
        } else {
            PlayerRef peer = PlayerRef.of(partner, partnerName);
            if (own) PrivateChatStore.addOutgoing(peer, row);
            else {
                if (BlockList.isBlocked(peer)) return;
                if (!PrivateChatStore.addIncoming(peer, row))
                    com.atom.chat.notification.NotificationController.onWhisper(row);
            }
        }
        // Keep the private conversation and notification sender intact. Only the HUD
        // needs the direction because it mixes public and private messages.
        ChatMessage hud = row;
        if (partner != null) {
            String direction = own ? name + " → " + partnerName : "← " + name;
            hud = ChatMessage.live(id, author, direction, own, label, this);
        }
        com.atom.chat.card.CardHudBridge.queueLive(hud);
    }

    static String translate(String key) {
        return com.atom.chat.card.CardHudBridge.translate(key);
    }
}
