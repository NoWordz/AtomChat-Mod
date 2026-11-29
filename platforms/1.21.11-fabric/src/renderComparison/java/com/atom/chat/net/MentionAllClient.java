package com.atom.chat.net;

import com.atom.chat.chat.BlockList;
import com.atom.chat.notification.NotificationController;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.world.entity.player.ChatVisiblity;

public final class MentionAllClient {
    private MentionAllClient() {}

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(MentionAllPayloads.Notice.ID, (notice, context) -> {
            var client = context.client();
            if (client.getConnection() == null || context.responseSender() != ClientPlayNetworking.getSender()) return;
            var social = client.getPlayerSocialManager();
            if (client.player == null || !client.getChatStatus().isChatAllowed(client.hasSingleplayerServer())
                    || client.options.chatVisibility().get() == ChatVisiblity.HIDDEN
                    || social.isBlocked(notice.sender()) || social.isHidden(notice.sender())
                    || BlockList.isBlocked(notice.name())) return;
            NotificationController.onMentionAll(notice.sender(), notice.name());
        });
    }

    public static boolean send() {
        if (!ClientPlayNetworking.canSend(MentionAllPayloads.Request.ID)) return false;
        ClientPlayNetworking.send(new MentionAllPayloads.Request());
        return true;
    }
}
