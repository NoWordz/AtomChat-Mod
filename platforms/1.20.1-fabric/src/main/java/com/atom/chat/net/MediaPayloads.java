package com.atom.chat.net;

import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/**
 * Server-media companion packets (0.2.7). Same-jar dual entrypoint: the
 * channel and its handlers are registered from the common mod constructor so
 * both the integrated server of a double-open client and a dedicated server
 * speak the protocol.
 *
 * <p>Protocol:
 * <ul>
 *   <li>C2S {@code state request} - S2C {@code media state}: is hosting on and
 *       what is the per-file cap.</li>
 *   <li>C2S {@code upload start} / {@code upload chunk} / {@code upload finish}
 *       - S2C {@code upload result}: chunked upload; the server answers with a
 *       content-addressed {@code mediaId} (or an error).</li>
 *   <li>C2S {@code fetch} - S2C {@code data} chunks (or {@code missing}):
 *       chunked download over the game connection; no HTTP port involved.</li>
 * </ul>
 *
 */
public final class MediaPayloads {
    private MediaPayloads() {
    }

    public static final int ID_STATE_REQUEST = 0;
    public static final int ID_MEDIA_STATE = 1;
    public static final int ID_UPLOAD_START = 2;
    public static final int ID_UPLOAD_CHUNK = 3;
    public static final int ID_UPLOAD_FINISH = 4;
    public static final int ID_UPLOAD_RESULT = 5;
    public static final int ID_FETCH = 6;
    public static final int ID_DATA = 7;
    public static final int ID_MISSING = 8;

    /** The protocol never carries null strings; both sides map null to "". */
    private static void writeString(FriendlyByteBuf buf, String value) {
        buf.writeUtf(value == null ? "" : value);
    }

    public record StateRequest() {
        public static void encode(StateRequest payload, FriendlyByteBuf buf) {
        }

        public static StateRequest decode(FriendlyByteBuf buf) {
            return new StateRequest();
        }
    }

    public record MediaState(boolean enabled, int maxBytes) {
        public static void encode(MediaState payload, FriendlyByteBuf buf) {
            buf.writeBoolean(payload.enabled());
            buf.writeInt(payload.maxBytes());
        }

        public static MediaState decode(FriendlyByteBuf buf) {
            return new MediaState(buf.readBoolean(), buf.readInt());
        }
    }

    public record UploadStart(UUID uploadId, String name, int totalBytes) {
        public static void encode(UploadStart payload, FriendlyByteBuf buf) {
            buf.writeUUID(payload.uploadId());
            writeString(buf, payload.name());
            buf.writeInt(payload.totalBytes());
        }

        public static UploadStart decode(FriendlyByteBuf buf) {
            return new UploadStart(buf.readUUID(), buf.readUtf(), buf.readInt());
        }
    }

    public record UploadChunk(UUID uploadId, int offset, byte[] data) {
        public static void encode(UploadChunk payload, FriendlyByteBuf buf) {
            buf.writeUUID(payload.uploadId());
            buf.writeInt(payload.offset());
            buf.writeByteArray(payload.data());
        }

        public static UploadChunk decode(FriendlyByteBuf buf) {
            return new UploadChunk(buf.readUUID(), buf.readInt(), buf.readByteArray());
        }
    }

    public record UploadFinish(UUID uploadId) {
        public static void encode(UploadFinish payload, FriendlyByteBuf buf) {
            buf.writeUUID(payload.uploadId());
        }

        public static UploadFinish decode(FriendlyByteBuf buf) {
            return new UploadFinish(buf.readUUID());
        }
    }

    /** {@code mediaId} and {@code error} are empty strings rather than null. */
    public record UploadResult(UUID uploadId, String mediaId, String error) {
        public static void encode(UploadResult payload, FriendlyByteBuf buf) {
            buf.writeUUID(payload.uploadId());
            writeString(buf, payload.mediaId());
            writeString(buf, payload.error());
        }

        public static UploadResult decode(FriendlyByteBuf buf) {
            return new UploadResult(buf.readUUID(), buf.readUtf(), buf.readUtf());
        }
    }

    public record Fetch(String mediaId) {
        public static void encode(Fetch payload, FriendlyByteBuf buf) {
            writeString(buf, payload.mediaId());
        }

        public static Fetch decode(FriendlyByteBuf buf) {
            return new Fetch(buf.readUtf());
        }
    }

    /** One streamed slice; {@code offset + data.length == totalBytes} marks the end. */
    public record Data(String mediaId, int offset, int totalBytes, byte[] data) {
        public static void encode(Data payload, FriendlyByteBuf buf) {
            writeString(buf, payload.mediaId());
            buf.writeInt(payload.offset());
            buf.writeInt(payload.totalBytes());
            buf.writeByteArray(payload.data());
        }

        public static Data decode(FriendlyByteBuf buf) {
            return new Data(buf.readUtf(), buf.readInt(), buf.readInt(), buf.readByteArray());
        }
    }

    public record Missing(String mediaId) {
        public static void encode(Missing payload, FriendlyByteBuf buf) {
            writeString(buf, payload.mediaId());
        }

        public static Missing decode(FriendlyByteBuf buf) {
            return new Missing(buf.readUtf());
        }
    }

    static final PlayChannel CHANNEL = new PlayChannel("media")
            .serverbound(ID_STATE_REQUEST, StateRequest.class, StateRequest::encode, StateRequest::decode, MediaCompanionServer::handleStateRequest)
            .serverbound(ID_UPLOAD_START, UploadStart.class, UploadStart::encode, UploadStart::decode, MediaCompanionServer::handleUploadStart)
            .serverbound(ID_UPLOAD_CHUNK, UploadChunk.class, UploadChunk::encode, UploadChunk::decode, MediaCompanionServer::handleUploadChunk)
            .serverbound(ID_UPLOAD_FINISH, UploadFinish.class, UploadFinish::encode, UploadFinish::decode, MediaCompanionServer::handleUploadFinish)
            .serverbound(ID_FETCH, Fetch.class, Fetch::encode, Fetch::decode, MediaCompanionServer::handleFetch)
            .clientbound(ID_MEDIA_STATE, MediaState.class, MediaState::encode, MediaState::decode)
            .clientbound(ID_UPLOAD_RESULT, UploadResult.class, UploadResult::encode, UploadResult::decode)
            .clientbound(ID_DATA, Data.class, Data::encode, Data::decode)
            .clientbound(ID_MISSING, Missing.class, Missing::encode, Missing::decode);
}
