package com.atom.chat.net;

import com.atom.chat.AtomChat;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;



public final class ReactionPayloads {
    private ReactionPayloads() {
    }


    public record ActionPayload(byte[] bytes) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<ActionPayload> ID =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AtomChat.MOD_ID, "reaction_action_v2"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ActionPayload> CODEC =
                StreamCodec.ofMember(ActionPayload::write, ActionPayload::read);

        private static void write(ActionPayload payload, RegistryFriendlyByteBuf buf) {
            buf.writeByteArray(payload.bytes());
        }

        private static ActionPayload read(RegistryFriendlyByteBuf buf) {
            return new ActionPayload(buf.readByteArray(128));
        }

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }


    public record DataPayload(byte[] bytes) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<DataPayload> ID =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AtomChat.MOD_ID, "reaction_data_v2"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DataPayload> CODEC =
                StreamCodec.ofMember(DataPayload::write, DataPayload::read);

        private static void write(DataPayload payload, RegistryFriendlyByteBuf buf) {
            buf.writeByteArray(payload.bytes());
        }

        private static DataPayload read(RegistryFriendlyByteBuf buf) {
            return new DataPayload(buf.readByteArray(com.atom.chat.reaction.ReactionWire.MAX_BYTES));
        }

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }


    public record ExpandedAction(byte[] bytes) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<ExpandedAction> ID =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AtomChat.MOD_ID, "reaction_action_v3"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ExpandedAction> CODEC =
                StreamCodec.ofMember(ExpandedAction::write, ExpandedAction::read);

        private static void write(ExpandedAction payload, RegistryFriendlyByteBuf buf) {
            buf.writeByteArray(payload.bytes());
        }

        private static ExpandedAction read(RegistryFriendlyByteBuf buf) {
            return new ExpandedAction(buf.readByteArray(128));
        }

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }


    public record ExpandedData(byte[] bytes) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<ExpandedData> ID =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AtomChat.MOD_ID, "reaction_data_v3"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ExpandedData> CODEC =
                StreamCodec.ofMember(ExpandedData::write, ExpandedData::read);

        private static void write(ExpandedData payload, RegistryFriendlyByteBuf buf) {
            buf.writeByteArray(payload.bytes());
        }

        private static ExpandedData read(RegistryFriendlyByteBuf buf) {
            return new ExpandedData(buf.readByteArray(com.atom.chat.reaction.ReactionWire.MAX_BYTES));
        }

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }


    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(ActionPayload.ID, ActionPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DataPayload.ID, DataPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ExpandedAction.ID, ExpandedAction.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ExpandedData.ID, ExpandedData.CODEC);
    }
}
