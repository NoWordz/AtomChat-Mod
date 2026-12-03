package com.atom.chat.net;

import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/**
 * Poke-companion payloads on their own Fabric channel, mirroring the avatar
 * channel's shape. A vanilla or
 * companion-less server rejects the channel, so the client never sends and the
 * poke silently degrades to the local wobble.
 */
public final class PokePayloads {
    private PokePayloads() {
    }

    public static final int ID_POKE = 0;
    public static final int ID_POKED = 1;

    public record PokeC2SPayload(UUID target) {
        public static void encode(PokeC2SPayload payload, FriendlyByteBuf buf) {
            buf.writeUUID(payload.target());
        }

        public static PokeC2SPayload decode(FriendlyByteBuf buf) {
            return new PokeC2SPayload(buf.readUUID());
        }
    }

    public record PokeS2CPayload(UUID from) {
        public static void encode(PokeS2CPayload payload, FriendlyByteBuf buf) {
            buf.writeUUID(payload.from());
        }

        public static PokeS2CPayload decode(FriendlyByteBuf buf) {
            return new PokeS2CPayload(buf.readUUID());
        }
    }

    static final PlayChannel CHANNEL = new PlayChannel("poke")
            .serverbound(ID_POKE, PokeC2SPayload.class, PokeC2SPayload::encode, PokeC2SPayload::decode, PokeCompanionServer::handlePoke)
            .clientbound(ID_POKED, PokeS2CPayload.class, PokeS2CPayload::encode, PokeS2CPayload::decode);
}
