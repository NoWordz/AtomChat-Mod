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
    void activate();
    void react(String emoji);
    default void publish(UUID id,UUID author,String name,boolean own,UUID partner,String partnerName,String label) {
        ChatMessage row=ChatMessage.live(id,author,name,own,label,this);
        if(partner==null) ChatStore.get().add(row);
        else if(own) PrivateChatStore.addOutgoing(PlayerRef.of(partner,partnerName),row);
        else PrivateChatStore.addIncoming(PlayerRef.of(partner,partnerName),row);
    }
}
