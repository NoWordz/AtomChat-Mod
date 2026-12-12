package com.atom.chat.net;

import com.atom.chat.AtomChat;
import com.atom.chat.config.AtomChatServerConfig;
import com.atom.chat.config.ServerConfigValues;
import com.atom.chat.pack.ServerPack;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Server half of the config screen (0.2.9): the {@code /atomchat gui} command
 * and the save path behind it.
 *
 * <p>The screen is never built here - it is built by the client of whoever ran
 * the command, which is what makes this work on a rented server with no display
 * at all. All this side does is decide whether that player may edit, hand out a
 * snapshot, and re-check everything they send back.
 *
 * <p>{@link ConfigRevision} is the concurrency guard (decision 25): two operators can
 * open the screen, and the second save carries a stale version, so it is refused
 * with "reopen the screen" instead of silently overwriting the first.
 */
public final class ConfigScreenServer {
    private ConfigScreenServer() {
    }

    /** Registers the command and the receivers; runs on both logical sides. */
    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
                dispatcher.register(Commands.literal("atomchat")
                        .then(Commands.literal("gui")
                                .requires(ConfigScreenServer::mayEdit)
                                .executes(context -> openGui(context.getSource())))));
        ServerPlayNetworking.registerGlobalReceiver(ConfigPayloads.Save.ID, (payload, context) ->
                onServerThread(context.player(), () -> onSave(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(ConfigPayloads.Refresh.ID, (payload, context) ->
                onServerThread(context.player(), () -> onRefresh(context.player())));
        AtomChat.LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message("config", "AtomChat config screen registered (server side)"));
    }

    /**
     * A single-player host may always edit their own settings, cheats or not
     * (decision: single-player is let through); everyone else needs OP level 2.
     */
    private static boolean mayEdit(CommandSourceStack source) {
        if (source.getServer() != null && source.getServer().isSingleplayer()) {
            var player = source.getPlayer();
            if (player != null && source.getServer().isSingleplayerOwner(new net.minecraft.server.players.NameAndId(player.getGameProfile()))) return true;
        }
        return source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
    }

    private static int openGui(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            // A console (or a hosting panel) has no client to draw the screen on.
            source.sendFailure(Component.translatable("atomchat.server.console_only"));
            return 0;
        }
        sendSnapshot(player);
        return 1;
    }

    private static void sendSnapshot(ServerPlayer player) {
        ServerPlayNetworking.send(player, new ConfigPayloads.Snapshot(
                ConfigRevision.get(), ServerConfigValues.of(AtomChatServerConfig.get()), packStatus(player)));
    }

    private static ConfigPayloads.PackStatus packStatus(ServerPlayer player) {
        ServerPack pack = PackSyncServer.peek(player.level().getServer());
        return new ConfigPayloads.PackStatus(pack.files().size(), pack.totalBytes(), pack.packHash());
    }

    private static void onServerThread(ServerPlayer player, Runnable work) {
        MinecraftServer server = player == null ? null : player.level().getServer();
        // Writing a config file and re-hashing the emote folder belong off the
        // network thread.
        if (server != null) {
            server.execute(work);
        }
    }

    private static void onRefresh(ServerPlayer player) {
        if (player == null) {
            return;
        }
        if (!mayEdit(player.createCommandSourceStack())) { deny(player, "permission"); return; }
        // Drop the cached pack so the folders are scanned again, then report the
        // new summary. The values are deliberately not resent: the screen may be
        // holding edits the operator has not saved yet.
        ServerHotReload.rescan();
        ServerPlayNetworking.send(player, new ConfigPayloads.Status(packStatus(player)));
    }

    private static void onSave(ServerPlayer player, ConfigPayloads.Save payload) {
        if (player == null) {
            return;
        }
        if (!mayEdit(player.createCommandSourceStack())) { deny(player, "permission"); return; }
        if (payload.configVersion() != ConfigRevision.get()) {
            deny(player, "conflict");
            return;
        }
        ServerConfigValues values = payload.values().withExtras(AtomChatServerConfig.get().maxProfileTotalMb, AtomChatServerConfig.get().templates).sanitize();
        String error = values.validate();
        if (error != null) {
            deny(player, error);
            return;
        }
        try {
            if (!AtomChatServerConfig.saveCurrent(values)) { deny(player, "failed"); return; }
        } catch (java.util.ConcurrentModificationException changed) {
            deny(player, "conflict");
            return;
        }
        PackSyncServer.invalidate();
        ServerHotReload.saved(null);
        int version = ConfigRevision.incrementAndGet();
        ConfigAdminServer.broadcast(player.level().getServer());PackSyncServer.pushUpdate(player.level().getServer());
        ServerPlayNetworking.send(player, new ConfigPayloads.Result(true, ""));
        player.displayClientMessage(Component.translatable("atomchat.server.saved"), false);
        AtomChat.LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message("config", "Server config saved by {} (version {}, hosting {}, packs {})"),
                player.getName().getString(), version, values.hostingEnabled(), values.packEnabled());
    }

    private static void deny(ServerPlayer player, String error) {
        ServerPlayNetworking.send(player, new ConfigPayloads.Result(false, error));
        AtomChat.LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message("config", "Refused a server config save from {}: {}"),
                player.getName().getString(), error);
    }

    public static void onAdmin(ServerPlayer player, com.atom.chat.config.AdminProtocol.Chunk chunk) {
        if(player!=null)ConfigAdminServer.receive(player,chunk,mayEdit(player.createCommandSourceStack()));
    }
}
