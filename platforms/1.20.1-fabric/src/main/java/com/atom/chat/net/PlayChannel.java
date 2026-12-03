package com.atom.chat.net;

import com.atom.chat.AtomChat;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/** The 1.20.1 packet codecs, carried on optional Fabric play channels. */
final class PlayChannel {
    private static final int FRAGMENT = -1;
    private static final int FRAME_BYTES = 30_000;
    private static final long FRAGMENT_TIMEOUT = 10_000_000_000L;

    final ResourceLocation id;
    private final Map<Integer, Packet<?>> toServer = new HashMap<>();
    private final Map<Integer, Packet<?>> toClient = new HashMap<>();
    private final Map<Class<?>, Packet<?>> byType = new HashMap<>();

    PlayChannel(String path) {
        id = new ResourceLocation(AtomChat.MOD_ID, "fabric_1201/" + path + "/1");
    }

    <T> PlayChannel serverbound(int packetId, Class<T> type, BiConsumer<T, FriendlyByteBuf> encoder,
                                Function<FriendlyByteBuf, T> decoder, BiConsumer<T, ServerPlayer> handle) {
        return serverbound(packetId, type, encoder, decoder, handle, 0);
    }

    <T> PlayChannel serverbound(int packetId, Class<T> type, BiConsumer<T, FriendlyByteBuf> encoder,
                                Function<FriendlyByteBuf, T> decoder, BiConsumer<T, ServerPlayer> handle, int maxFragmentBytes) {
        register(toServer, new Packet<>(packetId, type, encoder, decoder, handle, maxFragmentBytes));
        return this;
    }

    <T> PlayChannel clientbound(int packetId, Class<T> type, BiConsumer<T, FriendlyByteBuf> encoder,
                                Function<FriendlyByteBuf, T> decoder) {
        register(toClient, new Packet<>(packetId, type, encoder, decoder, null, 0));
        return this;
    }

    private void register(Map<Integer, Packet<?>> direction, Packet<?> packet) {
        if (direction.putIfAbsent(packet.id, packet) != null || byType.putIfAbsent(packet.type, packet) != null) {
            throw new IllegalStateException("Duplicate AtomChat packet on " + id);
        }
    }

    boolean canSend(ServerPlayer player) {
        return player.connection != null && ServerPlayNetworking.canSend(player, id);
    }

    void send(ServerPlayer player, Object payload) {
        if (canSend(player)) {
            ServerPlayNetworking.send(player, id, encode(packetFor(payload, toClient), payload));
        }
    }

    private Packet<?> packetFor(Object payload, Map<Integer, Packet<?>> direction) {
        var packet = byType.get(payload.getClass());
        if (packet == null || direction.get(packet.id) != packet) {
            throw new IllegalArgumentException("Unexpected AtomChat packet on " + id);
        }
        return packet;
    }

    private static FriendlyByteBuf encode(Packet<?> packet, Object payload) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeVarInt(packet.id);
            packet.write(payload, buf);
            return buf;
        } catch (RuntimeException error) {
            buf.release();
            throw error;
        }
    }

    void encodeServerbound(Object payload, Consumer<FriendlyByteBuf> sink) {
        Packet<?> packet = packetFor(payload, toServer);
        FriendlyByteBuf encoded = encode(packet, payload);
        if (encoded.readableBytes() <= FRAME_BYTES) {
            sink.accept(encoded);
            return;
        }
        int total = encoded.readableBytes();
        try {
            if (total > packet.maxFragmentBytes) {
                throw new IllegalArgumentException("AtomChat packet exceeds its transfer limit on " + id);
            }
            for (int offset = 0; offset < total; offset += FRAME_BYTES) {
                int length = Math.min(FRAME_BYTES, total - offset);
                var frame = new FriendlyByteBuf(Unpooled.buffer(length + 20));
                frame.writeVarInt(FRAGMENT).writeVarInt(packet.id).writeVarInt(total).writeVarInt(offset);
                frame.writeBytes(encoded, offset, length);
                sink.accept(frame);
            }
        } finally {
            encoded.release();
        }
    }

    Incoming decodeClientbound(FriendlyByteBuf buffer) {
        return decode(toClient.get(buffer.readVarInt()), buffer);
    }

    Incoming decodeServerbound(ServerboundReader reader, FriendlyByteBuf buffer) {
        synchronized (reader) {
            return decodeServerboundLocked(reader, buffer);
        }
    }

    private Incoming decodeServerboundLocked(ServerboundReader reader, FriendlyByteBuf buffer) {
        try {
            int packetId = buffer.readVarInt();
            if (packetId != FRAGMENT) {
                reader.reset();
                return decode(toServer.get(packetId), buffer);
            }
            Packet<?> packet = toServer.get(buffer.readVarInt());
            int total = buffer.readVarInt();
            int offset = buffer.readVarInt();
            byte[] complete = reader.offer(packet, total, offset, buffer);
            if (complete == null) return null;
            FriendlyByteBuf assembled = new FriendlyByteBuf(Unpooled.wrappedBuffer(complete));
            try {
                if (assembled.readVarInt() != packet.id) throw new IllegalArgumentException("Conflicting AtomChat packet id");
                return decode(packet, assembled);
            } finally {
                assembled.release();
            }
        } catch (RuntimeException error) {
            reader.reset();
            throw error;
        }
    }

    private static Incoming decode(Packet<?> packet, FriendlyByteBuf buffer) {
        if (packet == null) throw new IllegalArgumentException("Unknown AtomChat packet");
        Object message = packet.decoder.apply(buffer);
        if (buffer.isReadable()) throw new IllegalArgumentException("Trailing bytes in AtomChat packet");
        return new Incoming(packet, message);
    }

    record Packet<T>(int id, Class<T> type, BiConsumer<T, FriendlyByteBuf> encoder,
                     Function<FriendlyByteBuf, T> decoder, BiConsumer<T, ServerPlayer> receiver, int maxFragmentBytes) {
        void write(Object value, FriendlyByteBuf buffer) {
            encoder.accept(type.cast(value), buffer);
        }

        void handle(Object payload, ServerPlayer player) {
            receiver.accept(type.cast(payload), player);
        }
    }

    record Incoming(Packet<?> packet, Object payload) {}

    /** One in-flight large packet per connection and channel, with a per-packet size limit. */
    static final class ServerboundReader {
        private Packet<?> packet;
        private int total;
        private long deadline;
        private ByteArrayOutputStream pending;

        byte[] offer(Packet<?> type, int size, int offset, FriendlyByteBuf frame) {
            if (type == null || size <= FRAME_BYTES || size > type.maxFragmentBytes || offset < 0 || offset >= size
                    || frame.readableBytes() != Math.min(FRAME_BYTES, size - offset)) {
                throw new IllegalArgumentException("Invalid AtomChat fragment");
            }
            long now = System.nanoTime();
            if (offset == 0) {
                packet = type;
                total = size;
                deadline = now + FRAGMENT_TIMEOUT;
                pending = new ByteArrayOutputStream();
            }
            if (pending == null || type != packet || size != total || offset != pending.size() || now - deadline > 0) {
                throw new IllegalArgumentException("Out-of-order AtomChat fragment");
            }
            byte[] bytes = new byte[frame.readableBytes()];
            frame.readBytes(bytes);
            pending.writeBytes(bytes);
            if (pending.size() < total) return null;
            byte[] result = pending.toByteArray();
            reset();
            return result;
        }

        synchronized void expire(long now) {
            if (pending != null && now - deadline > 0) reset();
        }

        private void reset() {
            pending = null;
            packet = null;
        }
    }
}
