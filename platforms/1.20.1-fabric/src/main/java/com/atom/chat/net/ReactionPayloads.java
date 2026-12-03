package com.atom.chat.net;

import net.minecraft.network.FriendlyByteBuf;

public final class ReactionPayloads {
    private ReactionPayloads() {
    }




    public static final int ID_POKE = 0;
    public static final int ID_POKED = 1;

    public record ActionPayload(byte[] bytes) {
        public static void encode(ActionPayload payload, FriendlyByteBuf buf) {
            buf.writeByteArray(payload.bytes());
        }

        public static ActionPayload decode(FriendlyByteBuf buf) {
            return new ActionPayload(buf.readByteArray(128));
        }
    }

    public record DataPayload(byte[] bytes) {
        public static void encode(DataPayload payload, FriendlyByteBuf buf) {
            buf.writeByteArray(payload.bytes());
        }

        public static DataPayload decode(FriendlyByteBuf buf) {
            return new DataPayload(buf.readByteArray(com.atom.chat.reaction.ReactionWire.MAX_BYTES));
        }
    }

    static final PlayChannel CHANNEL = new PlayChannel("reaction_action_v2")
            .serverbound(ID_POKE, ActionPayload.class, ActionPayload::encode, ActionPayload::decode, ReactionCompanionServer::handleAction)
            .clientbound(ID_POKED, DataPayload.class, DataPayload::encode, DataPayload::decode);

    static final PlayChannel EXPANDED = new PlayChannel("reaction_emoji_v3")
            .serverbound(ID_POKE, ActionPayload.class, ActionPayload::encode, ActionPayload::decode, ReactionCompanionServer::handleAction)
            .clientbound(ID_POKED, DataPayload.class, DataPayload::encode, DataPayload::decode);
}
