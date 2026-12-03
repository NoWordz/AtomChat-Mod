package com.atom.chat.net;

import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/**
 * Avatar-companion packets (0.1.10). Same-jar dual entrypoint: the channel and
 * its handlers are registered from the common mod constructor so both the
 * integrated server of a double-open client and a dedicated server speak the
 * protocol.
 *
 * <p>Protocol:
 * <ul>
 *   <li>C2S {@code upload} — the local player pushed their custom avatar
 *       (uuid must equal the sender, validated server-side).</li>
 *   <li>C2S {@code request} — the client needs the avatar of {@code uuid}
 *       (lazy loading; the server keeps no state).</li>
 *   <li>S2C {@code data} — the requested avatar's PNG bytes, or an empty
 *       array when the uuid has no custom avatar (negative answer).</li>
 *   <li>S2C {@code changed} — a stored avatar was replaced mid-session.</li>
 * </ul>
 *
 */
public final class AvatarPayloads {
    private AvatarPayloads() {
    }

    public static final int MAX_AVATAR_BYTES = 256 * 1024;

    public static final int ID_UPLOAD = 0;
    public static final int ID_REQUEST = 1;
    public static final int ID_DATA = 2;
    public static final int ID_CHANGED = 3;

    public record AvatarUploadPayload(UUID uuid, byte[] data) {
        public static void encode(AvatarUploadPayload payload, FriendlyByteBuf buf) {
            buf.writeUUID(payload.uuid());
            buf.writeByteArray(payload.data());
        }

        public static AvatarUploadPayload decode(FriendlyByteBuf buf) {
            return new AvatarUploadPayload(buf.readUUID(), buf.readByteArray());
        }
    }

    public record AvatarRequestPayload(UUID uuid) {
        public static void encode(AvatarRequestPayload payload, FriendlyByteBuf buf) {
            buf.writeUUID(payload.uuid());
        }

        public static AvatarRequestPayload decode(FriendlyByteBuf buf) {
            return new AvatarRequestPayload(buf.readUUID());
        }
    }

    /** Empty {@code data} = the uuid has no custom avatar. */
    public record AvatarDataPayload(UUID uuid, byte[] data) {
        public static void encode(AvatarDataPayload payload, FriendlyByteBuf buf) {
            buf.writeUUID(payload.uuid());
            buf.writeByteArray(payload.data());
        }

        public static AvatarDataPayload decode(FriendlyByteBuf buf) {
            return new AvatarDataPayload(buf.readUUID(), buf.readByteArray());
        }
    }

    /**
     * S2C notification that {@code uuid}'s stored avatar just changed. A
     * session-wide cache has no rejoin to lean on (0.2.5 hunt: an uploaded
     * avatar never reached players who had already negative-cached or decoded
     * the older copy), so every successful upload is announced and receivers
     * drop that uuid's cache before the next frame re-requests it.
     */
    public record AvatarChangedPayload(UUID uuid) {
        public static void encode(AvatarChangedPayload payload, FriendlyByteBuf buf) {
            buf.writeUUID(payload.uuid());
        }

        public static AvatarChangedPayload decode(FriendlyByteBuf buf) {
            return new AvatarChangedPayload(buf.readUUID());
        }
    }

    static final PlayChannel CHANNEL = new PlayChannel("avatar")
            .serverbound(ID_UPLOAD, AvatarUploadPayload.class, AvatarUploadPayload::encode, AvatarUploadPayload::decode, AvatarCompanionServer::handleUpload, MAX_AVATAR_BYTES + 32)
            .serverbound(ID_REQUEST, AvatarRequestPayload.class, AvatarRequestPayload::encode, AvatarRequestPayload::decode, AvatarCompanionServer::handleRequest)
            .clientbound(ID_DATA, AvatarDataPayload.class, AvatarDataPayload::encode, AvatarDataPayload::decode)
            .clientbound(ID_CHANGED, AvatarChangedPayload.class, AvatarChangedPayload::encode, AvatarChangedPayload::decode);
}
