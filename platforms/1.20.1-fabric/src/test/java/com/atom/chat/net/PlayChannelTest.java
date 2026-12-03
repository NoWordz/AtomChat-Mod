package com.atom.chat.net;

import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class PlayChannelTest {
    @Test
    void readsTheLargestAvatarWithoutExceedingTheVanillaPacketLimit() {
        var channel = AvatarPayloads.CHANNEL;
        byte[] png = new byte[AvatarPayloads.MAX_AVATAR_BYTES];
        new Random(1).nextBytes(png);
        var id = java.util.UUID.randomUUID();
        List<FriendlyByteBuf> frames = new ArrayList<>();
        var state = new PlayChannel.ServerboundReader();
        channel.encodeServerbound(new AvatarPayloads.AvatarUploadPayload(id, png), frames::add);
        assertTrue(frames.size() > 1);
        try {
            for (int i = 0; i < frames.size(); i++) {
                var frame = frames.get(i);
                assertTrue(frame.readableBytes() <= 32_767);
                var decoded = channel.decodeServerbound(state, frame);
                if (i + 1 < frames.size()) {
                    assertNull(decoded);
                } else {
                    var data = assertInstanceOf(AvatarPayloads.AvatarUploadPayload.class, decoded.payload());
                    assertEquals(id, data.uuid());
                    assertArrayEquals(png, data.data());
                }
            }
        } finally {
            frames.forEach(FriendlyByteBuf::release);
        }
    }

    @Test
    void interruptedFragmentsCannotJoinTheNextUpload() {
        var channel = AvatarPayloads.CHANNEL;
        var state = new PlayChannel.ServerboundReader();
        byte[] png = new byte[64 * 1024];
        List<FriendlyByteBuf> frames = new ArrayList<>();
        channel.encodeServerbound(new AvatarPayloads.AvatarUploadPayload(java.util.UUID.randomUUID(), png), frames::add);
        try {
            assertNull(channel.decodeServerbound(state, frames.get(0)));
            assertThrows(IllegalArgumentException.class, () -> channel.decodeServerbound(state, frames.get(2)));
            assertThrows(IllegalArgumentException.class, () -> channel.decodeServerbound(state, frames.get(1)));
        } finally {
            frames.forEach(FriendlyByteBuf::release);
        }
    }

    @Test
    void incompletePacketsExpireEvenWhileTheConnectionStaysOpen() {
        var channel = AvatarPayloads.CHANNEL;
        var reader = new PlayChannel.ServerboundReader();
        var frames = new ArrayList<FriendlyByteBuf>();
        var avatar = new AvatarPayloads.AvatarUploadPayload(java.util.UUID.randomUUID(), new byte[64 * 1024]);
        channel.encodeServerbound(avatar, frames::add);
        try {
            assertNull(channel.decodeServerbound(reader, frames.get(0)));
            reader.expire(System.nanoTime() + 11_000_000_000L);
            assertThrows(IllegalArgumentException.class, () -> channel.decodeServerbound(reader, frames.get(1)));
        } finally {
            frames.forEach(FriendlyByteBuf::release);
        }
    }
}
