package com.atom.chat;

import com.atom.chat.banner.BannerStore;
import com.atom.chat.compat.AtomLibDependencyCheck;
import com.atom.chat.compat.FabricAtomLibVersion;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.image.ImageLoader;
import com.atom.chat.notification.NotificationBanner;
import com.atom.chat.notification.NotificationController;
import com.atom.chat.render.PanelBlurRenderer;
import com.atom.chat.util.AwtDisplay;
import com.atom.chat.util.CacheDirs;
import com.atom.chat.wallpaper.WallpaperStore;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import com.atom.chat.chat.ChatStore;
import com.atom.chat.chat.PrivateChatStore;
import com.atom.chat.chat.PrivateEchoTracker;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.fabricmc.loader.api.Version;
import org.lwjgl.sdl.SDLKeyboard;
import org.lwjgl.sdl.SDLVideo;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screen.AtomChatScreen;
import net.minecraft.client.gui.screen.AtomChatScreen.AtomChatOpenMode;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;

public class AtomChatClient implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("atomchat", "category"));
    public static final KeyMapping OPEN_ATOMCHAT_KEY = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.atomchat.open", InputConstants.Type.KEYBOARD, InputConstants.KEY_Y,
                    CATEGORY));

    /** Render-thread, once per process: create the Skija bridge/surface and blur textures. */
    private static void warmupGl(net.minecraft.client.Minecraft client, boolean blurEnabled) {
        if (!com.atom.chat.render.SkiaSupport.available()) {
            return;
        }
        long started = System.nanoTime();
        try {
            com.atom.lib.client.render.MinecraftRenderBridge.get().prepare();
            if (blurEnabled
                    && !com.atom.chat.wallpaper.WallpaperStore.isSet()) {
                com.atom.chat.render.PanelBlurRenderer.prewarm();
            }
            // Compile the Skia pipeline before the first panel frame: the 86 ms
            // first frame is program/atlas cold-cache work, not a slow method.
            // withContext borrows the bridge's single DirectContext and already
            // restores every GL state change made by the offscreen FBO.
            com.atom.chat.render.SkiaPipelineWarmup.runOnce(() ->
                    com.atom.lib.client.render.MinecraftRenderBridge.get().withContext(ctx -> {
                        com.atom.chat.render.SkiaPipelineWarmup.drawWarmupFrame(ctx);
                        return null;
                    }));
        } catch (Throwable t) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("render",
                    "AtomChat first-open warmup failed; the panel still opens"), t);
        } finally {
            com.atom.chat.diagnostics.FirstOpenBudget.setPrewarmGl(System.nanoTime() - started);
        }
    }
    /** Current backlog text + reaction emoji, for the emoji prewarm scanner. */
    private static java.util.List<String> firstOpenWarmupTexts() {
        java.util.List<String> messages = new java.util.ArrayList<>();
        java.util.List<String> reactions = new java.util.ArrayList<>();
        for (com.atom.chat.chat.ChatMessage message : com.atom.chat.chat.ChatStore.get().snapshot()) {
            messages.add(message.getContentText());
            for (com.atom.chat.reaction.ReactionWire.Entry entry
                    : com.atom.chat.reaction.ReactionClient.entries(message)) {
                reactions.add(entry.emoji());
            }
        }
        return com.atom.chat.render.FirstOpenWarmup.warmupTexts(messages, reactions);
    }

    @Override
    public void onInitializeClient() {
        com.atom.chat.api.ui.NavigationUi.panelKeyRegistrar((name, code) -> {
            // SDL key mappings store physical scancodes, not GLFW letter codes.
            int scan = code >= 'A' && code <= 'Z' ? InputConstants.KEY_A + code - 'A' : InputConstants.UNKNOWN.getValue();
            var binding = new KeyMapping(name, InputConstants.Type.KEYBOARD, scan, CATEGORY);
            KeyMappingHelper.registerKeyMapping(binding);
            return binding::consumeClick;
        });
        var atomLib = net.fabricmc.loader.api.FabricLoader.getInstance()
                .getModContainer("atomlib").map(mod -> mod.getMetadata().getVersion()).orElse(null);
        if (atomLib != null) FabricAtomLibVersion.requireCompatible(atomLib, AtomLibDependencyCheck.fabricRange());
        AtomLibDependencyCheck.require(atomLib == null ? null : atomLib.getFriendlyString());
        // Idempotent second call: the client-only mixin plugin claimed AWT
        // before Minecraft's Main ran. This log line reports the outcome of
        // whichever call won, so it is the picker's field diagnostic.
        AtomChat.LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message("startup", "AWT toolkit: {}"), AwtDisplay.claim());
        AtomChatConfig.get();
        com.atom.chat.chat.MessageMerge.antiSpamEnabledSupplier =
                () -> AtomChatConfig.get().antiSpamEnabled;
        com.atom.chat.api.card.CardRuleEngine.loadFrom(
                com.atom.chat.platform.Platform.configDir().resolve("atomchat").resolve("card_rules.json"));
        CacheDirs.migrateFromOldConfigPaths();
        CacheDirs.initializePersonalDirectories();
        WallpaperStore.init(CacheDirs.wallpaperDir());
        com.atom.chat.theme.AppearancePresetStore.register(CacheDirs.presetsDir());
        BannerStore.init(CacheDirs.bannerDir());
        com.atom.chat.config.ClientHotReload.start(task -> net.minecraft.client.Minecraft.getInstance().execute(task));
        ImageLoader.get().init(CacheDirs.imageCacheDir());
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(AtomChat.MOD_ID, "overlay"), (gui, ticks) -> {
            com.atom.chat.notification.NotificationHudOverlay.render(gui);
            com.atom.chat.diagnostics.FramePump.onFrame();
        });
        com.atom.chat.net.AvatarCompanionClient.init();
        com.atom.chat.net.PokeCompanionClient.init();
        com.atom.chat.net.MentionAllClient.register();
        com.atom.chat.net.ReactionCompanionClient.init();
        // Test command receiver: turns a simulated event into the same reaction
        // the real one produces (/atomchat test on the server side).
        com.atom.chat.net.TestCompanionClient.init();
        com.atom.chat.net.MediaCompanionClient.init();
        com.atom.chat.net.ProfileCompanionClient.init();
        com.atom.chat.net.PackNetClient.install();
        com.atom.chat.net.AccountFormClientTransport.initClient();
        com.atom.chat.net.ConfigScreenClient.init();
        com.atom.chat.net.CardCompanionClient.init();
        com.atom.chat.history.ChatHistory.init(CacheDirs.historyDir());
        com.atom.chat.channel.ChannelNetwork.init();
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public Identifier getFabricId() {
                return Identifier.fromNamespaceAndPath(AtomChat.MOD_ID, "panel_blur_shaders");
            }

            @Override
            public void onResourceManagerReload(ResourceManager manager) {
                PanelBlurRenderer.resetShader();
                // Decimated copies were built from the old resource-supplied
                // bitmaps; keep them pointed at images that still exist.
                com.atom.chat.render.ImageQuality.release();
                com.atom.chat.render.SoftShadow.release();
                com.atom.chat.settings.SettingsSectionPage.clearTranslationCache();
                com.atom.chat.api.card.CardRuleEngine.reload();
            }
        });
        // Cold-start the bundled font decoder now; the first panel open must not
        // be the first time the game reads a 3.9 MB OTF.
        com.atom.chat.render.FirstOpenWarmup.prewarmFontsAsync();
        AtomChat.LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message("startup", "AtomChat client initialized"));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            com.atom.chat.channel.ChannelInbox.INSTANCE.connection(handler);
            // Adopt the world key first so a saved history can be loaded before
            // join-time system lines start arriving.
            com.atom.chat.history.ChatHistory.onJoin(client);
            if (client.player != null) {
                com.atom.chat.compat.EmojifulNotice.showOnce(key -> client.player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(key)));
            }
        com.atom.chat.chat.DraftSessionStore.reset();
        NotificationBanner.INSTANCE.reset();
            com.atom.chat.profile.ProfileSession.noteJoin();
            com.atom.chat.net.AvatarCompanionClient.onJoin();
            com.atom.chat.net.MediaCompanionClient.onJoin();
            com.atom.chat.net.ProfileCompanionClient.onJoin();
            com.atom.chat.net.PackSyncClient.onJoin();
        com.atom.chat.net.ConfigAdminClient.onJoin();
            com.atom.chat.chat.OwnIdentity.reset();
            com.atom.chat.chat.TeleportCommands.reset();
            com.atom.chat.api.card.CardStateStore.clear();
            com.atom.chat.card.BuiltInCardAdapter.resetSession();
            com.atom.chat.render.FirstOpenWarmup.requestGlWarmup();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            com.atom.chat.diagnostics.RawChatCapture.get().stop();
            com.atom.chat.channel.ChannelInbox.INSTANCE.connection(null);
            // Save before the stores are cleared, then drop the world key.
            com.atom.chat.history.ChatHistory.onDisconnect(client);
        com.atom.chat.chat.DraftSessionStore.reset();
        NotificationBanner.INSTANCE.reset();
            PrivateChatStore.reset();
            PrivateEchoTracker.clear();
            com.atom.chat.chat.PublicEchoTracker.clear();
            com.atom.chat.chat.OutgoingMessages.clear();
            ChatStore.reset();
            com.atom.chat.fun.NewYearFireworks.INSTANCE.reset();
            com.atom.chat.chat.SeenPlayers.clear();
            com.atom.chat.chat.OwnIdentity.reset();
            com.atom.chat.net.MediaCompanionClient.onDisconnect();
            com.atom.chat.net.ProfileCompanionClient.onLeave();
            com.atom.chat.reaction.ReactionClient.reset();
            com.atom.chat.api.card.CardStateStore.clear();
            com.atom.chat.card.BuiltInCardAdapter.resetSession();
            com.atom.chat.net.PokeCompanionClient.setHandler(null);
        com.atom.chat.net.PackSyncClient.onDisconnect();
        com.atom.chat.net.ConfigScreenClient.onDisconnect();
        com.atom.chat.net.ConfigAdminClient.onDisconnect();
        com.atom.chat.net.AccountFormClient.INSTANCE.disconnect();
        com.atom.chat.render.FirstOpenWarmup.onDisconnect();
        com.atom.chat.render.ItemIconRenderer.clearRequests();
        com.atom.chat.ui.PanelCloseOverlay.INSTANCE.clear();
        });
        NotificationController.registerSound();
        com.atom.chat.audio.FeedbackSoundController.registerSound();
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            long workStart = com.atom.chat.diagnostics.ClientWorkBudget.get().startTick();
            com.atom.chat.config.ClientHotReload.pollResources();
            // Emoji rasterization must not happen on the render thread of the
            // first panel frame. The backlog only exists after join, so the
            // warmup follows the content instead of the join event: poll the
            // cheap generation counter and start a warmup when it moved.
            if (client.gui.screen() == null) {
                com.atom.chat.render.FirstOpenWarmup.pollEmojiPrewarm(
                        com.atom.chat.chat.ChatStore.generation(),
                        () -> firstOpenWarmupTexts());
            }
            if (com.atom.chat.render.FirstOpenWarmup.consumeGlWarmup()) {
                warmupGl(client, com.atom.chat.config.AtomChatConfig.get().effectiveBlurEnabled());
            }
            // First tick only (self-guarded): identity always, the detailed
            // block when debug is on. It lives here rather than in client init
            // because the GPU rows need a current GL context, which only the
            // render thread has — and the tick runs on it.
            com.atom.chat.diagnostics.EnvironmentSummary.logOnce(AtomChat.version(), AtomChat.artifactPath(),
                    com.atom.chat.diagnostics.GraphicsDeviceSummary::describe);
            com.atom.chat.history.ChatHistory.tick(client);
            com.atom.chat.net.MediaCompanionClient.tick();
        com.atom.chat.net.ProfileCompanionClient.tick();
        com.atom.chat.net.PackSyncClient.tick();
        com.atom.chat.net.ConfigAdminClient.tick();
        com.atom.chat.net.AccountFormClient.INSTANCE.poll();
            // Expires banners regardless of whether the panel is open: their 4s
            // lifetime starts at enqueue, so a banner queued while the panel was
            // closed is already gone if you open the panel later than that.
            NotificationBanner.INSTANCE.tick();
            String shortcutPage = com.atom.chat.api.ui.NavigationUi.pollShortcut(
                    code -> sdlKeyDown(client.getWindow().handle(),
                            net.minecraft.client.gui.screen.SdlScreenInput.sdlKeycode(code)),
                    client.gui.screen() == null && client.player != null
                            && (SDLVideo.SDL_GetWindowFlags(client.getWindow().handle())
                            & SDLVideo.SDL_WINDOW_INPUT_FOCUS) != 0);
            var panel = com.atom.chat.api.ui.NavigationUi.createPanel(shortcutPage);
            if (panel != null) client.gui.setScreen(new AddonPanelScreen(panel));
            boolean shortcutPending = panel == null && shortcutPage != null;
            while (shortcutPending || OPEN_ATOMCHAT_KEY.consumeClick()) {
                shortcutPending = false;
                if (client.gui.screen() == null && com.atom.lib.NativePreparation.status().state()
                        != com.atom.lib.NativePreparation.State.AVAILABLE) {
                    client.gui.setScreen(com.atom.lib.client.natives.NativePreparationScreen.whenReady(null, () -> {
                        if (!com.atom.chat.config.AtomChatConfig.get().enabled) {
                            com.atom.chat.config.AtomChatConfig.get().enabled = true;
                            com.atom.chat.config.AtomChatConfig.save(com.atom.chat.config.AtomChatConfig.get());
                        }
                        return new AtomChatScreen("", AtomChatOpenMode.RESTORE).withSettingsPage(shortcutPage);
                    }));
                    continue;
                }
                if (client.gui.screen() == null && com.atom.chat.render.SkiaSupport.available()) {
                if (!com.atom.chat.config.AtomChatConfig.get().enabled) {
                    com.atom.chat.config.AtomChatConfig.get().enabled = true;
                    com.atom.chat.config.AtomChatConfig.save(com.atom.chat.config.AtomChatConfig.get());
                }
                    client.gui.setScreen(new AtomChatScreen("", AtomChatOpenMode.RESTORE).withSettingsPage(shortcutPage));
                }

            }
            com.atom.chat.diagnostics.ClientWorkBudget.get().endTick(workStart);
        });
    }

    private static boolean sdlKeyDown(long window, int sdlKeycode) {
        if ((SDLVideo.SDL_GetWindowFlags(window) & SDLVideo.SDL_WINDOW_INPUT_FOCUS) == 0) {
            return false;
        }
        int scancode = SDLKeyboard.SDL_GetScancodeFromKey(sdlKeycode, null);
        var keyboard = SDLKeyboard.SDL_GetKeyboardState();
        return scancode > 0 && keyboard != null && scancode < keyboard.limit() && keyboard.get(scancode) != 0;
    }
}
