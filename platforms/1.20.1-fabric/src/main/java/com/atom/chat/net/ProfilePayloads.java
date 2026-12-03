package com.atom.chat.net;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

import com.atom.chat.profile.ProfilePatch;

/** Separate optional profile channel; avatar wire IDs stay untouched. */
public final class ProfilePayloads {
    public static final int ID_UPLOAD = 0, ID_REQUEST = 1, ID_DATA = 2, ID_CHANGED = 3;
    public record ProfileUpdatePayload(long token, ProfilePatch patch) {
        public static void encode(ProfileUpdatePayload payload, FriendlyByteBuf buf) { buf.writeLong(payload.token());
            int flags = (payload.patch().signature() != null ? 1 : 0) | (payload.patch().avatar() != null ? 2 : 0) | (payload.patch().banner() != null ? 4 : 0);
            buf.writeInt(flags);
            if ((flags & 1) != 0) buf.writeUtf(payload.patch().signature(), 256);
            if ((flags & 2) != 0) buf.writeUtf(payload.patch().avatar(), 2048);
            if ((flags & 4) != 0) buf.writeUtf(payload.patch().banner(), 2048); }
        public static ProfileUpdatePayload decode(FriendlyByteBuf buf) { long token = buf.readLong();
            int flags = buf.readInt();
            if (flags == 0 || (flags & ~7) != 0) throw new IllegalArgumentException("invalid_profile_patch_flags");
            return new ProfileUpdatePayload(token, new ProfilePatch((flags & 1) != 0 ? buf.readUtf(256) : null,
                    (flags & 2) != 0 ? buf.readUtf(2048) : null, (flags & 4) != 0 ? buf.readUtf(2048) : null)); }
    }
    public record ProfileRequestPayload(UUID uuid, long token) {
        public static void encode(ProfileRequestPayload payload, FriendlyByteBuf buf) { buf.writeUUID(payload.uuid()); buf.writeLong(payload.token()); }
        public static ProfileRequestPayload decode(FriendlyByteBuf buf) { return new ProfileRequestPayload(buf.readUUID(), buf.readLong()); }
    }
    public record ProfileDataPayload(UUID uuid, long token, String signature, String avatar, String banner, long revision, int imageFields, String error) {
        public static void encode(ProfileDataPayload payload, FriendlyByteBuf buf) { buf.writeUUID(payload.uuid()); buf.writeLong(payload.token());
            buf.writeUtf(payload.signature(), 256); buf.writeUtf(payload.avatar(), 2048); buf.writeUtf(payload.banner(), 2048);
            buf.writeLong(payload.revision()); buf.writeInt(payload.imageFields()); buf.writeUtf(payload.error(), 128); }
        public static ProfileDataPayload decode(FriendlyByteBuf buf) { return new ProfileDataPayload(buf.readUUID(), buf.readLong(), buf.readUtf(256), buf.readUtf(2048),
                    buf.readUtf(2048), buf.readLong(), buf.readInt(), buf.readUtf(128)); }
    }
    public record ProfileChangedPayload(UUID uuid) {
        public static void encode(ProfileChangedPayload payload, FriendlyByteBuf buf) { buf.writeUUID(payload.uuid()); }
        public static ProfileChangedPayload decode(FriendlyByteBuf buf) { return new ProfileChangedPayload(buf.readUUID()); }
    }
    /** 0 unknown, 1 member, 2 operator; registered on a separate optional channel. */
    public record ProfileRolePayload(UUID uuid, long token, int state) {
        public ProfileRolePayload {
            if (state < 0 || state > 2) throw new IllegalArgumentException("invalid_profile_role");
        }
        public static void encode(ProfileRolePayload payload, FriendlyByteBuf buf) {
            buf.writeUUID(payload.uuid());
            buf.writeLong(payload.token());
            buf.writeByte(payload.state());
        }
        public static ProfileRolePayload decode(FriendlyByteBuf buf) {
            return new ProfileRolePayload(buf.readUUID(), buf.readLong(), buf.readUnsignedByte());
        }
    }

    static final PlayChannel CHANNEL = new PlayChannel("profile")
            .serverbound(ID_UPLOAD, ProfileUpdatePayload.class, ProfileUpdatePayload::encode, ProfileUpdatePayload::decode, ProfileCompanionServer::handleUpdate)
            .serverbound(ID_REQUEST, ProfileRequestPayload.class, ProfileRequestPayload::encode, ProfileRequestPayload::decode, ProfileCompanionServer::handleRequest)
            .clientbound(ID_DATA, ProfileDataPayload.class, ProfileDataPayload::encode, ProfileDataPayload::decode)
            .clientbound(ID_CHANGED, ProfileChangedPayload.class, ProfileChangedPayload::encode, ProfileChangedPayload::decode);

    static final PlayChannel ROLE_CHANNEL = new PlayChannel("profile_role")
            .clientbound(0, ProfileRolePayload.class, ProfileRolePayload::encode, ProfileRolePayload::decode);
}
