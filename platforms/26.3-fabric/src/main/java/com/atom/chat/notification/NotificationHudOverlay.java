package com.atom.chat.notification;

import com.atom.chat.api.ui.OverlayUi;

import com.atom.chat.ui.Animations;
import com.atom.chat.ui.ChatShortcutHint;
import com.atom.chat.ui.HudTransform;
import com.atom.chat.ui.PanelCloseOverlay;
import com.atom.chat.ui.PanelOpenMotion.PanelRect;
import com.atom.chat.ui.UiLayout.Rect;
import com.mojang.blaze3d.platform.Window;
import io.github.humbleui.skija.Image;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import com.atom.chat.AtomChat;
import com.atom.chat.fun.NewYearFireworks;
import com.atom.chat.notification.NotificationBanner.HudFrame;
import com.atom.chat.render.FrameTail;
import com.atom.chat.render.ItemIconRenderer;
import com.atom.chat.render.ShortcutVulkanRegion;
import com.atom.chat.render.PanelBlurRenderer;
import com.atom.chat.render.SkiaGraphics;
import com.atom.chat.screen.ScreenMetrics;
import org.joml.Matrix4f;

/** Dedicated, non-interactive HUD surface; never borrows a screen's canvas. */
public final class NotificationHudOverlay {
    private static final SkiaGraphics GRAPHICS = new SkiaGraphics();
    private static boolean failed;
    private NotificationHudOverlay() { }
    public interface PanelChatHud {
        void atomchat$renderPanelHud(GuiGraphicsExtractor gui, float visibility, long now);
        ChatHudPlacement.Metrics atomchat$hudMetrics(float width, float height, float guiScale);
    }

    public static ChatHudPlacement.Metrics chatMetrics(float width, float height, float guiScale) {
        var client = Minecraft.getInstance();
        if (client.gui == null) return null;
        if (client.gui.hud.getChat() instanceof PanelChatHud hud) return hud.atomchat$hudMetrics(width, height, guiScale);
        return null;
    }

    /** Both the chat stack and shortcut sample the same panel-exit timeline. */
    public static float gameplayChatVisibility(Minecraft client, long now) {
        if (client.gui.screen() != null) return 1F;
        var exit = PanelCloseOverlay.INSTANCE;
        if (exit.progress(now) <= 0F) return 1F;
        var window = client.getWindow();
        return exit.active(client.level, ScreenMetrics.uiDensity(window), ScreenMetrics.vw(window),
                ScreenMetrics.vh(window), now, Animations.enabled()) ? 1F - exit.progress(now) : 1F;
    }

    public static void render(GuiGraphicsExtractor gui) {
        if (!com.atom.chat.render.SkiaSupport.available()) return;
        if (!com.atom.chat.config.AtomChatConfig.get().enabled) { com.atom.chat.ui.PanelCloseOverlay.INSTANCE.clear(); return; }
        NotificationBanner.INSTANCE.tick();
        // Under Gnetum the HUD layer pipeline is re-routed into its own
        // multi-pass cache; keep this layer on its uncached path so the
        // raw-GL frosted backdrop and the Skia card both land in the main
        // framebuffer every frame (see GnetumHudCompat). Gnetum 3.3.6 is
        // NeoForge-only, so this is a cheap no-op probe on Fabric — the twin
        // is kept mirrored in case a Fabric build appears.
        GnetumHudCompat.keepOutOfHudCache();
        Minecraft client = Minecraft.getInstance();
        if (client.gui.screen() instanceof NotificationHudEditorScreen) return;
        long now = System.nanoTime();
        float hint = 0F;
        if (client.gui.screen() instanceof net.minecraft.client.gui.screen.AtomChatScreen panel) {
            hint = panel.shortcutVisibility();
            // In 1.21.1 the vanilla HUD skips its chat layer while ChatScreen is focused.
            // This pre-Screen HUD pass also keeps Forge from drawing a second stack.
            if (client.gui.hud.getChat() instanceof PanelChatHud hud) {
                hud.atomchat$renderPanelHud(gui, hint, now);
            }
        } else if (!(client.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen)) {
            hint = gameplayChatVisibility(client, now);
        }
        if (failed) { PanelCloseOverlay.INSTANCE.clear(); return; }
        var exit = PanelCloseOverlay.INSTANCE;
        float density = ScreenMetrics.uiDensity(client.getWindow());
        float width = ScreenMetrics.vw(client.getWindow());
        float height = ScreenMetrics.vh(client.getWindow());
        if (client.gui.screen() != null || client.level == null || client.player == null) exit.clear();
        boolean exiting = exit.active(client.level, density, width, height, now, Animations.enabled());
        boolean paintExit = exiting && !client.gui.hud.isHidden();
        boolean banner = !exiting && NotificationHudVisibility.visible() && NotificationBanner.INSTANCE.hasActive();
        if (!com.atom.chat.config.AtomChatConfig.get().hudIconEnabled
                || client.level == null || client.player == null || client.gui.hud.isHidden()) hint = 0F;
        long fireworksTime = now / 1_000_000L;
        boolean fireworks = NewYearFireworks.INSTANCE.active(fireworksTime)
                && client.level != null && client.player != null && !client.gui.hud.isHidden()
                && !(client.gui.screen() instanceof net.minecraft.client.gui.screen.AtomChatScreen);
        if (!banner && hint <= 0F && !paintExit && !fireworks) return;
        float hintVisibility = hint;
        var hudTransform = hintVisibility > 0F ? HudTransform.from(com.atom.chat.render.GuiPose.asMatrix4(gui.pose())) : null;
        Runnable full = () -> renderOverlay(gui, client, now, fireworksTime, fireworks, hintVisibility,
                hudTransform, exit, paintExit, banner, null);
        boolean pureHint = hudTransform != null && !banner && !paintExit && !fireworks;
        boolean retain = pureHint && hintVisibility == 1F && FrameTail.supportsRetainedShortcutInk();
        if (pureHint && (retain || FrameTail.supportsShortcutRegion())) {
            var target = client.gameRenderer.mainRenderTarget();
            int guiScale = client.getWindow().getGuiScale();
            if (guiScale > 0 && target.width > 0 && target.height > 0) {
                String key = com.atom.chat.AtomChatClient.OPEN_ATOMCHAT_KEY.isUnbound() ? "" : com.atom.chat.AtomChatClient.OPEN_ATOMCHAT_KEY.getTranslatedKeyMessage().getString();
                var placement = ChatHudPlacement.configured(chatMetrics(gui.guiWidth(), gui.guiHeight(), guiScale),
                        com.atom.chat.config.AtomChatConfig.get());
                var region = ShortcutVulkanRegion.prepare(Math.ceilDiv(target.width, guiScale),
                        Math.ceilDiv(target.height, guiScale), guiScale, density, gui.guiHeight(), key,
                        hintVisibility, hudTransform, placement, retain);
                if (region != null) {
                    FrameTail.enqueueShortcutRegion(gui, region, () -> renderOverlay(gui, client, now, fireworksTime,
                            false, hintVisibility, hudTransform, exit, false, false, region), full);
                    return;
                }
            }
        }
        FrameTail.enqueue(gui, full);
    }

    private static void renderOverlay(GuiGraphicsExtractor gui, Minecraft client, long now, long fireworksTime,
                                      boolean fireworks, float hintVisibility, HudTransform hudTransform,
                                      PanelCloseOverlay exit, boolean paintExit, boolean banner, ShortcutVulkanRegion region) {
        var window = client.getWindow();
        float density = region != null ? region.density() : ScreenMetrics.uiDensity(window);
        float width = ScreenMetrics.vw(window), height = ScreenMetrics.vh(window);
        long hudStart = com.atom.chat.diagnostics.FrameProfile.startHud();
        boolean exitGlass = paintExit && exit.hasCardMasks();
        float bannerBlur = com.atom.chat.config.AtomChatConfig.get().effectiveCardBlurStrength();
        try {
            try (var cardWorld = exitGlass && !com.atom.chat.wallpaper.WallpaperStore.isSet()
                    ? com.atom.chat.render.CardBackdrop.captureWorld(
                            com.atom.lib.client.render.MinecraftRenderBridge.get()::captureFrame) : null) {
                float guiScale=(float)client.getWindow().getGuiScale();
                // Both passes consume the same evaluated animation frame. The GL pass
                // samples world RGB without depending on shader-pack framebuffer alpha.
                boolean hostBanner = banner && OverlayUi.hostVisible(OverlayUi.Surface.NOTIFICATIONS);
                var frame = hostBanner ? NotificationBanner.INSTANCE.prepareHud(width, height) : null;
                GRAPHICS.checkFrameBufferId();
                GRAPHICS.draw(() -> {
                    if (paintExit && exit.blur() && PanelBlurRenderer.isAvailable()) {
                        var bounds = exit.bounds();
                        var capture = com.atom.chat.ui.PanelOpenMotion.blurCapture(exit.progress(now), exit.style(),
                                bounds.x(), bounds.y(), bounds.w(), bounds.h(),
                                com.atom.chat.ui.PanelBackground.renderOutlineInset(), density, guiScale);
                        PanelBlurRenderer.renderClose(new Matrix4f(), capture.x(), capture.y(), capture.w(), capture.h(),
                                capture.radius(), exit.progress(now), com.atom.chat.config.AtomChatConfig.get().effectiveBlurStrength());
                    }
                    // The banner can be the first blur consumer after startup or reload.
                    // Let renderMasked load the shaders on Fabric independently of the panel.
                    if (frame != null && bannerBlur > 0F) {
                        PanelBlurRenderer.renderMasked(frame.blurMasks(density, guiScale), bannerBlur);
                    }
                    if (hostBanner) {
                        com.atom.chat.render.NativeFontRenderer.beginFrame();
                        NotificationBanner.INSTANCE.requestFonts();
                        com.atom.chat.render.NativeFontRenderer.prepare();
                        ItemIconRenderer.prepare();
                    }
                }, density,
                        (canvas, snapshot) -> {
                            if (paintExit) {
                                var wallpaper = exitGlass ? com.atom.chat.wallpaper.WallpaperImage.duringExit(
                                        com.atom.chat.wallpaper.WallpaperStore.current()) : null;
                                exit.draw(canvas, GRAPHICS.contextIdentity(), now, GRAPHICS.requireSurface(), cardWorld, wallpaper,
                                        com.atom.lib.client.render.MinecraftRenderBridge.usesVulkan());
                            }
                            if (banner) {
                                if (OverlayUi.extended(OverlayUi.Surface.NOTIFICATIONS)) {
                                    OverlayUi.paint(OverlayUi.Surface.NOTIFICATIONS, canvas,
                                            new com.atom.chat.ui.UiLayout.Rect(0, 0, width, height),
                                            () -> { if (frame != null) NotificationBanner.INSTANCE.renderInHud(canvas, frame); });
                                } else if (frame != null) {
                                    NotificationBanner.INSTANCE.renderInHud(canvas, frame);
                                }
                            }
                            if (region != null) {
                                region.paint(canvas);
                            } else if (hudTransform != null) {
                                ChatShortcutHint.renderOnHud(canvas, gui.guiHeight(), guiScale / density, guiScale,
                                        hudTransform, com.atom.chat.AtomChatClient.OPEN_ATOMCHAT_KEY.isUnbound() ? "" : com.atom.chat.AtomChatClient.OPEN_ATOMCHAT_KEY.getTranslatedKeyMessage().getString(), hintVisibility,
                                        ChatHudPlacement.configured(chatMetrics(gui.guiWidth(), gui.guiHeight(), guiScale),
                                                com.atom.chat.config.AtomChatConfig.get()));
                            }
                            if (fireworks) NewYearFireworks.INSTANCE.draw(canvas, width, height, fireworksTime);
                        });
            }
        } catch (RuntimeException | LinkageError e) {
            com.atom.chat.ui.PanelCloseOverlay.INSTANCE.clear();
            failed = true;
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("notify", "HUD notification renderer disabled after failure; panel notifications remain available"), e);
        } finally {
            if (com.atom.chat.diagnostics.FrameProfile.hudFrame(hudStart))
                AtomChat.LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message(
                        "render", com.atom.chat.diagnostics.FrameProfile.hudSummary()));
        }
    }
}
