package com.atom.chat.net;
import com.atom.chat.reaction.ReactionClient;
import net.minecraft.client.Minecraft;
public final class ReactionCompanionClient {
    private ReactionCompanionClient() {}
    public static void init() {
        ReactionClient.supported = ReactionCompanionClient::supported;
        ReactionClient.expandedSupported = ReactionCompanionClient::expandedSupported;
        ReactionClient.sender = bytes -> { if (supported()) { PlayClient.send(expandedSupported() ? ReactionPayloads.EXPANDED : ReactionPayloads.CHANNEL, new ReactionPayloads.ActionPayload(bytes)); } };
        ReactionClient.self = () -> { var client = Minecraft.getInstance(); return client.player == null ? null : client.player.getUUID(); };

    }
    public static boolean supported() {
        var client = Minecraft.getInstance();
        return client.player != null && client.getConnection() != null && (ReactionPayloads.CHANNEL != null && PlayClient.canSend(ReactionPayloads.CHANNEL));
    }
    private static boolean expandedSupported() {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && ReactionPayloads.EXPANDED != null
                && PlayClient.canSend(ReactionPayloads.EXPANDED);
    }
    public static void onData(ReactionPayloads.DataPayload payload,Object origin) {
        var client=Minecraft.getInstance();
        Object current=client.getConnection()==null ? null : client.getConnection().getConnection();
        ReactionClient.acceptFrom(origin,current,payload.bytes());
    }
}
