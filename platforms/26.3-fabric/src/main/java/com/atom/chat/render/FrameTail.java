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
    private static boolean logged;

    private FrameTail() {}

    private record Layer(GuiTextureLayer texture, Runnable paint, boolean batchVulkan) {}

    public static void begin() {
        HotbarBlurClip.beginFrame();
        ItemIconRenderer.beginFrame();
        TAIL.clear();
        LAYERS.clear();
        if (!logged) {
            logged = true;
            com.atom.chat.AtomChat.LOGGER.info("AtomChat rendering comparison mode {}", MODE);
        }
    }

    public static void enqueue(GuiGraphicsExtractor gui, Runnable paint) {
        enqueue(gui, paint, false);
    }

    public static void enqueue(GuiGraphicsExtractor gui, Runnable paint, boolean batchVulkan) {
        RenderSystem.assertOnRenderThread();
        if (MODE == Mode.TAIL && !MinecraftRenderBridge.usesVulkan()) {
            TAIL.add(paint);
            return;
        }
        int index = LAYERS.size();
        if (index == TEXTURES.size()) TEXTURES.add(new GuiTextureLayer("AtomChat layer " + index));
        var layer = TEXTURES.get(index);
        gui.nextStratum();
        var view = layer.reserveReplacement(gui.guiRenderState);
        gui.nextStratum();
        if (view != null) LAYERS.put(view, new Layer(layer, paint, batchVulkan));
    }

    public static boolean waitsFor(GpuTextureView view) {
        return !LAYERS.isEmpty() && LAYERS.containsKey(view);
    }

    public static boolean hasLayers() { return !LAYERS.isEmpty(); }

    public static boolean paintLayer(GpuTextureView view) {
        var layer = LAYERS.remove(view);
        if (layer == null) return false;
        boolean vulkan = MinecraftRenderBridge.usesVulkan();
        if (vulkan) {
            var target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
            // The swapchain can resize the main target after GUI extraction.
            // The next extraction will reserve the layer at the new size.
            if (view.getWidth(0) != target.width || view.getHeight(0) != target.height) return false;
        }
        activeLayer = layer.texture();
        activeLayerPainted = false;
        ordinaryPanelBackdrop = vulkan && layer.batchVulkan();
        try {
            if (vulkan && layer.batchVulkan()) VulkanSubmissionBatch.paint(layer.texture(), layer.paint());
            else paintOnHost(layer.paint());
            return activeLayerPainted;
        } finally {
            activeLayer = null;
            ordinaryPanelBackdrop = false;
            sharedBackdropCaptured = false;
        }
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

    public static void close() {
        VulkanPanelBlur.close();
        for (var texture : TEXTURES) texture.close();
        TEXTURES.clear();
        LAYERS.clear();
        TAIL.clear();
    }
}
