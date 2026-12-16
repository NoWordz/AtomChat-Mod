package com.atom.chat;

import com.atom.chat.chat.MessageMerge;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.net.CardCompanionServer;
import com.atom.chat.net.CompanionMaintenance;
import com.atom.chat.net.ConfigScreenServer;
import com.atom.chat.net.PackNetServer;
import com.atom.chat.net.PackSyncServer;
import com.atom.chat.net.PlayServer;
import com.atom.chat.net.TestCompanionServer;
import com.atom.chat.platform.FabricPlatform;
import com.atom.chat.platform.Platform;
import com.atom.chat.util.CacheDirs;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

public final class AtomChat implements ModInitializer {
    public static final String MOD_ID = "atomchat";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        Platform.install(new FabricPlatform());
        CacheDirs.migrateFromOldConfigPaths();
        PackNetServer.install();
        MessageMerge.antiSpamEnabledSupplier = () -> AtomChatConfig.get().antiSpamEnabled;
        PlayServer.register();
        com.atom.chat.net.AccountFormPayloads.register();
        ConfigScreenServer.register();
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, selection) ->
                TestCompanionServer.onRegisterCommands(dispatcher));
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            com.atom.chat.net.ServerHotReload.start(server, server::execute, server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT));
            com.atom.chat.net.CompanionMaintenance.onServerStarted();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(com.atom.chat.net.ServerHotReload::stop);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            CompanionMaintenance.tick();
            PackSyncServer.tick(server);
            com.atom.chat.api.auth.AccountForms.expire();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            server.execute(() -> com.atom.chat.api.auth.AccountForms.disconnected(handler.player));
            var player = handler.player.getUUID();
            server.execute(() -> {
                CompanionMaintenance.onPlayerLogout(player);
                CardCompanionServer.onPlayerLogout(player);
            });
        });
        LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message("startup", "AtomChat initialized"));
    }

    public static String version() {
        return FabricLoader.getInstance().getModContainer(MOD_ID)
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
    }

    public static Path artifactPath() {
        return FabricLoader.getInstance().getModContainer(MOD_ID)
                .filter(mod -> mod.getOrigin().getKind() == net.fabricmc.loader.api.metadata.ModOrigin.Kind.PATH)
                .flatMap(mod -> mod.getOrigin().getPaths().stream().findFirst()).orElse(null);
    }
}
