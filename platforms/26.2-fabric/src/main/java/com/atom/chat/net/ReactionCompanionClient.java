package com.atom.chat.net;
import com.atom.chat.reaction.ReactionClient;
import net.minecraft.client.Minecraft;
public final class ReactionCompanionClient {
    private ReactionCompanionClient() {}
    public static void init() {
        ReactionClient.supported = ReactionCompanionClient::supported;
        ReactionClient.expandedSupported = ReactionCompanionClient::expandedSupported;
        ReactionClient.sender = bytes -> { if (supported()) { net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(expandedSupported() ? new ReactionPayloads.ExpandedAction(bytes) : new ReactionPayloads.ActionPayload(bytes)); } };
        ReactionClient.self = () -> { var client = Minecraft.getInstance(); return client.player == null ? null : client.player.getUUID(); };
        // Fabric already invokes play payload receivers on the client thread.
        // Apply receipts here so they are available when the next chat packet is delivered.
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(ReactionPayloads.DataPayload.ID,
                (payload, context) -> onData(payload, context.responseSender()));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(ReactionPayloads.ExpandedData.ID,
                (payload, context) -> onBytes(payload.bytes(), context.responseSender()));
    }
    public static boolean supported() {
        var client = Minecraft.getInstance();
        return client.player != null && client.getConnection() != null && (net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(ReactionPayloads.ActionPayload.ID));
    }
    private static boolean expandedSupported() {
        return Minecraft.getInstance().getConnection() != null
                && net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(ReactionPayloads.ExpandedAction.ID);
    }
    public static void onData(ReactionPayloads.DataPayload payload,Object origin) {
        onBytes(payload.bytes(), origin);
    }
    static void onBytes(byte[] bytes, Object origin) {
        var client=Minecraft.getInstance();
        Object current=client.getConnection()==null ? null : net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.getSender();
        ReactionClient.acceptFrom(origin,current,bytes);
    }
}
