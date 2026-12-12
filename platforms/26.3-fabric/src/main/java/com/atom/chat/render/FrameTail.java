package com.atom.chat.render;

import com.atom.lib.client.render.BorrowedFramePainter;
import com.atom.lib.client.render.GuiTextureLayer;
import com.atom.lib.client.render.MinecraftRenderBridge;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import io.github.humbleui.skija.Image;
import io.github.humbleui.types.Rect;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import static org.lwjgl.opengl.GL30C.*;

/** Schedules the same painters at frame tail or at their original GUI strata. */
public final class FrameTail {
    private enum Mode { TAIL, LAYERS }
    private static final Mode MODE = Mode.valueOf(System.getProperty("atomchat.renderComparison", Mode.LAYERS.name())
            .toUpperCase(java.util.Locale.ROOT));
    private static final ArrayList<Runnable> TAIL = new ArrayList<>();
    private static final ArrayList<GuiTextureLayer> TEXTURES = new ArrayList<>();
    private static final IdentityHashMap<GpuTextureView, Layer> LAYERS = new IdentityHashMap<>();
    private static GuiTextureLayer activeLayer;
    private static boolean activeLayerPainted;
    private static boolean ordinaryPanelBackdrop;
    private static boolean sharedBackdropCaptured;
    private static boolean activeChatInk;
    private static boolean logged;

    private FrameTail() {}

    private record Layer(GuiTextureLayer texture, Runnable paint, boolean batchVulkan, RegionReservation region, boolean chatInk) {}
    private record RegionReservation(ShortcutVulkanRegion sprite, int width, int height, int guiScale, boolean retained) {}

    public static void begin() {
        HotbarBlurClip.beginFrame();
        ItemIconRenderer.beginFrame();
        TAIL.clear();
        discardUnpaintedLayers();
        if (!logged) {
            logged = true;
            com.atom.chat.AtomChat.LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message("render", "rendering comparison mode {}"), MODE);
        }
    }

    public static void enqueue(GuiGraphicsExtractor gui, Runnable paint) {
        enqueue(gui, paint, false);
    }

    public static void enqueue(GuiGraphicsExtractor gui, Runnable paint, boolean batchVulkan) {
        enqueue(gui, paint, batchVulkan, null);
    }

    public static void enqueueChatHud(GuiGraphicsExtractor gui, Object owner, Runnable paint) {
        enqueue(gui, paint, false, owner);
    }

    private static void enqueue(GuiGraphicsExtractor gui, Runnable paint, boolean batchVulkan, Object chatOwner) {
        RenderSystem.assertOnRenderThread();
        if (MODE == Mode.TAIL && !MinecraftRenderBridge.usesVulkan()) {
            TAIL.add(paint);
            return;
        }
        var layer = fullLayer(LAYERS.size());
        gui.nextStratum();
        boolean retained = chatOwner != null && VulkanRetainedTextHud.available() && MinecraftRenderBridge.usesVulkan();
        var view = retained ? (GpuTextureView) VulkanRetainedTextHud.reserve(layer, gui.guiRenderState, chatOwner) : null;
        if (view == null) {
            retained = false;
            view = layer.reserveReplacement(gui.guiRenderState);
        }
        gui.nextStratum();
        if (view != null) LAYERS.put(view, new Layer(layer, paint, batchVulkan, null, retained));
    }

    public static boolean supportsShortcutRegion() {
        return VulkanRegionReplacement.available() && MinecraftRenderBridge.usesVulkan();
    }

    public static boolean supportsRetainedShortcutInk() {
        return VulkanRetainedShortcutInk.available() && MinecraftRenderBridge.usesVulkan();
    }

    public static void enqueueShortcutRegion(GuiGraphicsExtractor gui, ShortcutVulkanRegion sprite,
                                              Runnable paint, Runnable fallback) {
        RenderSystem.assertOnRenderThread();
        boolean queued = false;
        try {
            int index = LAYERS.size();
            gui.nextStratum();
            var layer = fullLayer(index);
            var minecraft = Minecraft.getInstance();
            var main = minecraft.gameRenderer.mainRenderTarget();
            var key = sprite.inkKey();
            boolean retained = key != null && VulkanRetainedShortcutInk.available();
            var bounds = VulkanRegionReplacement.available() ? sprite.bounds() : null;
            var reservation = new RegionReservation(sprite, main.width, main.height,
                    minecraft.getWindow().getGuiScale(), retained);
            var view = (GpuTextureView) (retained
                    ? VulkanRetainedShortcutInk.reserve(layer, gui.guiRenderState, key, bounds)
                    : bounds == null ? null : VulkanRegionReplacement.reserve(layer, gui.guiRenderState, bounds));
            if (view == null) {
                view = layer.reserveReplacement(gui.guiRenderState);
                gui.nextStratum();
                if (view != null) LAYERS.put(view, new Layer(layer, fallback, false, null, false));
            } else {
                gui.nextStratum();
                LAYERS.put(view, new Layer(layer, paint, false, reservation, false));
                queued = true;
            }
        } finally {
            if (!queued) sprite.close();
        }
    }

    private static GuiTextureLayer fullLayer(int index) {
        if (index == TEXTURES.size()) TEXTURES.add(new GuiTextureLayer("AtomChat layer " + index));
        return TEXTURES.get(index);
    }

    public static boolean waitsFor(GpuTextureView view) {
        return !LAYERS.isEmpty() && LAYERS.containsKey(view);
    }

    public static boolean hasLayers() { return !LAYERS.isEmpty(); }

    public static boolean paintLayer(GpuTextureView view) {
        var layer = LAYERS.remove(view);
        if (layer == null) return false;
        var region = layer.region();
        try {
            boolean vulkan = MinecraftRenderBridge.usesVulkan();
            if (!vulkan && region != null) return false;
            if (vulkan) {
                var client = Minecraft.getInstance();
                var target = client.gameRenderer.mainRenderTarget();
                // Extraction can precede swapchain resize. A bounded view does
                // not encode the dimensions or scale of its original host.
                if (region != null) {
                    if (region.width() != target.width || region.height() != target.height
                            || region.guiScale() != client.getWindow().getGuiScale()) return false;
                } else if (view.getWidth(0) != target.width || view.getHeight(0) != target.height) return false;
            }
            if (region != null && region.retained()) {
                try {
                    if (VulkanRetainedShortcutInk.reuse(layer.texture())) return true;
                } catch (RuntimeException | LinkageError failure) {
                    VulkanRetainedShortcutInk.setRequested(false);
                    com.atom.chat.AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("render", "Vulkan retained shortcut playback failed"), failure);
                    return false;
                }
            }
            activeLayer = layer.texture();
            activeLayerPainted = false;
            activeChatInk = layer.chatInk();
            ordinaryPanelBackdrop = vulkan && layer.batchVulkan();
            try {
                if (vulkan && layer.batchVulkan()) VulkanSubmissionBatch.paint(layer.texture(), layer.paint());
                else paintOnHost(layer.paint());
                return activeLayerPainted;
            } finally {
                activeLayer = null;
                activeChatInk = false;
                ordinaryPanelBackdrop = false;
                sharedBackdropCaptured = false;
            }
        } finally {
            if (region != null) region.sprite().close();
        }
    }

    private static final ChatHudRenderer.RetainedInkAccess CHAT_INK_ACCESS = new ChatHudRenderer.RetainedInkAccess() {
        @Override public boolean reuse(Object expectedStamp) {
            if (!VulkanRetainedTextHud.reuse(activeLayer, expectedStamp)) return false;
            activeLayerPainted = true;
            return true;
        }

        @Override public void record(Object paintedStamp) {
            VulkanRetainedTextHud.record(activeLayer, paintedStamp);
        }
    };

    public static ChatHudRenderer.RetainedInkAccess chatInkAccess() {
        return activeChatInk ? CHAT_INK_ACCESS : null;
    }

    public static void drawSkija(BorrowedFramePainter painter) {
        if (activeLayer == null) {
            MinecraftRenderBridge.get().drawFrame(painter);
        } else {
            if (sharedBackdropCaptured) VulkanBackdropSource.prepareColor(activeLayer);
            else activeLayer.copyMainColor();
            sharedBackdropCaptured = false;
            activeLayer.draw(painter);
            activeLayerPainted = true;
        }
    }

    static boolean drawBorrowedVulkanBackdrop(Rect sourceBounds,
                                              java.util.function.Function<Image, BorrowedFramePainter> painter) {
        if (activeLayer == null || !ordinaryPanelBackdrop || activeLayerPainted
                || sharedBackdropCaptured || !VulkanBackdropSource.drawBorrowed(activeLayer, sourceBounds, painter)) {
            return false;
        }
        sharedBackdropCaptured = true;
        return true;
    }

    static Image captureVulkanBlurSource(boolean ordinaryPanel) {
        if (ordinaryPanel && ordinaryPanelBackdrop && !activeLayerPainted) {
            Image captured = VulkanBackdropSource.capture(activeLayer);
            if (captured != null) {
                sharedBackdropCaptured = true;
                return captured;
            }
        }
        return MinecraftRenderBridge.get().captureFrame();
    }

    static boolean drawVulkanBackdrop(BorrowedFramePainter painter) {
        if (activeLayer == null) return false;
        activeLayer.drawVulkanBackdrop(painter);
        return true;
    }

    public static void finish() {
        if (TAIL.isEmpty()) return;
        try {
            paintOnHost(() -> TAIL.forEach(Runnable::run));
        } finally {
            TAIL.clear();
        }
    }

    private static void paintOnHost(Runnable action) {
        if (MinecraftRenderBridge.usesVulkan()) {
            action.run();
            return;
        }
        var target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        glGetIntegerv(GL_VIEWPORT, viewport);
        boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
        try {
            glBindFramebuffer(GL_FRAMEBUFFER, PanelBlurRenderer.framebuffer(target));
            glViewport(0, 0, target.width, target.height);
            glDisable(GL_SCISSOR_TEST);
            // The blur, native item pass and Skija each restore the state they
            // own. This boundary only selects the target used by the HUD.
            action.run();
        } finally {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
            glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            if (scissor) glEnable(GL_SCISSOR_TEST); else glDisable(GL_SCISSOR_TEST);
        }
    }

    private static void discardUnpaintedLayers() {
        for (Layer layer : LAYERS.values()) {
            if (layer.region() != null) layer.region().sprite().close();
        }
        LAYERS.clear();
    }

    public static void close() {
        discardUnpaintedLayers();
        VulkanPanelBlur.close();
        for (var texture : TEXTURES) texture.close();
        TEXTURES.clear();
        TAIL.clear();
    }
}
