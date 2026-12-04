package com.atom.chat.net;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.world.entity.player.ChatVisiblity;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class PlayClient {
    private static final AtomicReference<ClientPacketListener> ACTIVE = new AtomicReference<>();
    private static boolean initialPackPending;
    private static boolean initialAdminPending;

    private PlayClient() {}

    public static boolean join(ClientPacketListener handler) {
        Connection connection = handler.getConnection();
        if (!connection.isConnected()) return false;
        ACTIVE.set(handler);
        // channelInactive can run before ACTIVE is set and miss this session.
        if (!connection.isConnected()) {
            ACTIVE.compareAndSet(handler, null);
            return false;
        }
        initialPackPending = !canSend(PackPayloads.CHANNEL);
        initialAdminPending = !canSend(ConfigAdminPayloads.channel);
        return true;
    }

    public static boolean disconnect(ClientPacketListener handler) {
        return ACTIVE.compareAndSet(handler, null);
    }

    public static boolean hasConnection() {
        return ACTIVE.get() != null;
    }

    /** The server can advertise optional channels after Fabric fires JOIN. */
    public static void retryInitialSync() {
        if (!hasConnection()) return;
        if (initialPackPending && canSend(PackPayloads.CHANNEL)) {
            initialPackPending = false;
            PackSyncClient.onJoin();
        }
        if (initialAdminPending && canSend(ConfigAdminPayloads.channel)) {
            initialAdminPending = false;
            ConfigAdminClient.onJoin();
        }
    }

    public static void register() {
        new Receiver(AvatarPayloads.CHANNEL)
                .on(AvatarPayloads.AvatarDataPayload.class, p -> AvatarCompanionClient.onAvatarData(p.uuid(), p.data()))
                .on(AvatarPayloads.AvatarChangedPayload.class, p -> AvatarCompanionClient.onAvatarChanged(p.uuid()))
                .register();
        new Receiver(CardPayloads.CHANNEL)
                .on(CardPayloads.CardBroadcastPayload.class, CardCompanionClient::onCardBroadcast)
                .on(CardPayloads.CardStateUpdatePayload.class, CardCompanionClient::onCardStateUpdate)
                .register();
        new Receiver(CardPayloads.CONVERTED)
                .on(CardPayloads.CardBroadcastPayload.class, CardCompanionClient::onConvertedBroadcast)
                .register();
        new Receiver(ConfigPayloads.CHANNEL)
                .on(ConfigPayloads.Snapshot.class, ConfigScreenClient::onSnapshot)
                .on(ConfigPayloads.Status.class, p -> ConfigScreenClient.onStatus(p.pack()))
                .on(ConfigPayloads.Result.class, ConfigScreenClient::onResult)
                .register();
        new Receiver(AccountFormPayloads.channel)
                .on(AccountFormPayloads.Reply.class, (p, connection) -> AccountFormClient.INSTANCE.receive(p.data(), connection))
                .register();
        new Receiver(ConfigAdminPayloads.channel)
                .on(ConfigAdminPayloads.Reply.class, (p, connection) -> ConfigAdminClient.receive(p.chunk(), connection))
                .register();
        new Receiver(MediaPayloads.CHANNEL)
                .on(MediaPayloads.MediaState.class, p -> MediaCompanionClient.onState(p.enabled(), p.maxBytes()))
                .on(MediaPayloads.UploadResult.class, MediaCompanionClient::onUploadResult)
                .on(MediaPayloads.Data.class, MediaCompanionClient::onData)
                .on(MediaPayloads.Missing.class, MediaCompanionClient::onMissing)
                .register();
        new Receiver(MentionAllPayloads.channel).on(MentionAllPayloads.Notice.class, PlayClient::onMentionAll).register();
        new Receiver(PackPayloads.CHANNEL)
                .on(PackPayloads.Manifest.class, p -> PackSyncClient.onManifest(PackPayloads.toMessage(p)))
                .on(PackPayloads.Chunk.class, p -> PackSyncClient.onChunk(PackPayloads.toMessage(p)))
                .on(PackPayloads.Done.class, p -> PackSyncClient.onDone(p.fileCount()))
                .register();
        new Receiver(PokePayloads.CHANNEL).on(PokePayloads.PokeS2CPayload.class, PokeCompanionClient::onPoked).register();
        new Receiver(ProfilePayloads.CHANNEL)
                .on(ProfilePayloads.ProfileDataPayload.class, ProfileCompanionClient::onData)
                .on(ProfilePayloads.ProfileChangedPayload.class, p -> ProfileCompanionClient.onChanged(p.uuid()))
                .register();
        new Receiver(ProfilePayloads.ROLE_CHANNEL).on(ProfilePayloads.ProfileRolePayload.class, ProfileCompanionClient::onRole).register();
        for (PlayChannel channel : new PlayChannel[]{ReactionPayloads.CHANNEL, ReactionPayloads.EXPANDED}) {
            new Receiver(channel).on(ReactionPayloads.DataPayload.class, ReactionCompanionClient::onData).register();
        }
        new Receiver(TestPayloads.CHANNEL).on(TestPayloads.TestEventS2CPayload.class, TestCompanionClient::onTestEvent).register();
    }

    static boolean canSend(PlayChannel channel) {
        return ClientPlayNetworking.canSend(channel.id);
    }

    static synchronized void send(PlayChannel channel, Object payload) {
        if (canSend(channel)) {
            channel.encodeServerbound(payload, frame -> ClientPlayNetworking.send(channel.id, frame));
        }
    }

    private static void onMentionAll(MentionAllPayloads.Notice notice) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || !client.getChatStatus().isChatAllowed(client.isLocalServer())
                || client.options.chatVisibility().get() == ChatVisiblity.HIDDEN
                || client.isBlocked(notice.sender()) || client.getPlayerSocialManager().isHidden(notice.sender())
                || com.atom.chat.chat.BlockList.isBlocked(notice.name())) return;
        com.atom.chat.notification.NotificationController.onMentionAll(notice.sender(), notice.name());
    }

    private static final class Receiver {
        private final PlayChannel channel;
        private final Map<Class<?>, BiConsumer<Object, Connection>> handlers = new HashMap<>();

        Receiver(PlayChannel channel) {
            this.channel = channel;
        }

        <T> Receiver on(Class<T> type, Consumer<T> handler) {
            return on(type, (payload, connection) -> handler.accept(payload));
        }

        <T> Receiver on(Class<T> type, BiConsumer<T, Connection> handler) {
            handlers.put(type, (payload, connection) -> handler.accept(type.cast(payload), connection));
            return this;
        }

        void register() {
            ClientPlayNetworking.registerGlobalReceiver(channel.id, (client, connection, buffer, sender) -> {
                PlayChannel.Incoming decoded;
                try {
                    decoded = channel.decodeClientbound(buffer);
                } catch (RuntimeException invalid) {
                    return;
                }
                client.execute(() -> {
                    if (ACTIVE.get() == connection && client.getConnection() == connection) {
                        handlers.get(decoded.packet().type()).accept(decoded.payload(), connection.getConnection());
                    }
                });
            });
        }
    }
}
