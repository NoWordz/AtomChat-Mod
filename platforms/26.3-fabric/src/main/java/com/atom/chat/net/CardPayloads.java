package com.atom.chat.net;

import com.atom.chat.AtomChat;
import com.atom.chat.api.card.CardWireCodec;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import java.util.UUID;

/**
 * Optional network channels for rich {@code ShareCard} broadcast, live state updates
 * and client-initiated player sharing.
 *
 * <p>Negotiated dynamically via Fabric's {@code canSend} checks so vanilla clients and
 * servers without AtomChat connect seamlessly and automatically receive fallback rich-text.</p>
 */
public final class CardPayloads {
    private static final UUID ZERO_UUID = new UUID(0L, 0L);

    private CardPayloads() {
    }

    /** S2C: authoritative server-sent share card with sender identity and plain fallback. */
    public record CardBroadcastPayload(UUID senderUuid, String senderName, boolean system,
                                       byte[] cardBytes, String fallbackJson) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<CardBroadcastPayload> ID =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AtomChat.MOD_ID, "share_card_broadcast_v1"));

        public static final StreamCodec<RegistryFriendlyByteBuf, CardBroadcastPayload> CODEC =
                StreamCodec.ofMember(CardBroadcastPayload::write, CardBroadcastPayload::read);

        private static void write(CardBroadcastPayload payload, RegistryFriendlyByteBuf buf) {
            boolean hasUuid = payload.senderUuid() != null && !ZERO_UUID.equals(payload.senderUuid());
            buf.writeBoolean(hasUuid);
            if (hasUuid) buf.writeUUID(payload.senderUuid());
            buf.writeUtf(payload.senderName() == null ? "" : payload.senderName(), 128);
            buf.writeBoolean(payload.system());
            buf.writeByteArray(payload.cardBytes() == null ? new byte[0] : payload.cardBytes());
            buf.writeUtf(payload.fallbackJson() == null ? "" : payload.fallbackJson(), 16384);
        }

        private static CardBroadcastPayload read(RegistryFriendlyByteBuf buf) {
            boolean hasUuid = buf.readBoolean();
            UUID uuid = hasUuid ? buf.readUUID() : null;
            String name = buf.readUtf(128);
            boolean system = buf.readBoolean();
            byte[] bytes = buf.readByteArray(CardWireCodec.MAX_CARD_BYTES);
            String fallback = buf.readUtf(16384);
            return new CardBroadcastPayload(uuid, name, system, bytes, fallback);
        }

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    /** Optional receipt for a player share carried as a system message. */
    public record ConvertedCardPayload(CardBroadcastPayload card) implements CustomPacketPayload {
        public static final Type<ConvertedCardPayload> ID =
                new Type<>(Identifier.fromNamespaceAndPath(AtomChat.MOD_ID, "share_card_converted_v1"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ConvertedCardPayload> CODEC = StreamCodec.ofMember(
                (payload, buf) -> CardBroadcastPayload.CODEC.encode(buf, payload.card()),
                buf -> new ConvertedCardPayload(CardBroadcastPayload.CODEC.decode(buf)));

        @Override public Type<ConvertedCardPayload> type() { return ID; }
    }

    /** S2C: compact live state update (e.g. red packet claimed/finished/expired) keyed by cardId. */
    public record CardStateUpdatePayload(byte[] stateBytes) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<CardStateUpdatePayload> ID =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AtomChat.MOD_ID, "share_card_state_v1"));

        public static final StreamCodec<RegistryFriendlyByteBuf, CardStateUpdatePayload> CODEC =
                StreamCodec.ofMember(CardStateUpdatePayload::write, CardStateUpdatePayload::read);

        private static void write(CardStateUpdatePayload payload, RegistryFriendlyByteBuf buf) {
            buf.writeByteArray(payload.stateBytes() == null ? new byte[0] : payload.stateBytes());
        }

        private static CardStateUpdatePayload read(RegistryFriendlyByteBuf buf) {
            return new CardStateUpdatePayload(buf.readByteArray(CardWireCodec.MAX_STATE_BYTES));
        }

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    /** C2S: client-initiated safe share (current location or held equipment/item). */
    public record ClientCardSharePayload(byte[] cardBytes) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<ClientCardSharePayload> ID =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AtomChat.MOD_ID, "share_card_client_v1"));

        public static final StreamCodec<RegistryFriendlyByteBuf, ClientCardSharePayload> CODEC =
                StreamCodec.ofMember(ClientCardSharePayload::write, ClientCardSharePayload::read);

        private static void write(ClientCardSharePayload payload, RegistryFriendlyByteBuf buf) {
            buf.writeByteArray(payload.cardBytes() == null ? new byte[0] : payload.cardBytes());
        }

        private static ClientCardSharePayload read(RegistryFriendlyByteBuf buf) {
            return new ClientCardSharePayload(buf.readByteArray(CardWireCodec.MAX_CARD_BYTES));
        }

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    /** Advertises uploads that supplement a separate native chat message. */
    public record PairedClientCardSharePayload(ClientCardSharePayload intent) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<PairedClientCardSharePayload> ID =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AtomChat.MOD_ID, "share_card_paired_v1"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PairedClientCardSharePayload> CODEC =
                ClientCardSharePayload.CODEC.map(PairedClientCardSharePayload::new, PairedClientCardSharePayload::intent);

        @Override
        public CustomPacketPayload.Type<PairedClientCardSharePayload> type() {
            return ID;
        }
    }

    /** Registers all codecs; must run on both logical sides (common init). */
    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(CardBroadcastPayload.ID, CardBroadcastPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ConvertedCardPayload.ID, ConvertedCardPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(CardStateUpdatePayload.ID, CardStateUpdatePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ClientCardSharePayload.ID, ClientCardSharePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PairedClientCardSharePayload.ID, PairedClientCardSharePayload.CODEC);
    }
}
