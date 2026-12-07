package atomchatreplay;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.nav.AppPage;
import com.atom.chat.render.FrameTail;
import com.atom.chat.settings.SettingsSection;
import com.atom.chat.ui.PanelEditor;
import com.atom.chat.ui.UiLayout;
import com.atom.lib.client.render.GuiTextureLayer;
import com.atom.lib.client.render.MinecraftRenderBridge;
import com.google.gson.Gson;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.skija.impl.Native;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screen.AtomChatScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Correctness-only replay of the real panel and its native GUI compositor. */
public final class VulkanSharedCapturePixels {
    private static final String[] SCENES = {"steady", "resize-a", "resize-b", "ink-only", "host-write", "recovered"};
    private static final String[] PLANES = {"input", "blur", "ink", "final"};
    private static final int[] ALPHAS = {0, 1, 63, 127, 254, 255};
    private static final Path OUT = Path.of("vulkan-shared-rgba");
    private static final AtomicInteger READS = new AtomicInteger();
    private static final Map<String, Map<String, Object>> RESULTS = new LinkedHashMap<>();
    private static final ArrayList<String> EVENTS = new ArrayList<>();


    private static long readyAt;
    private static boolean keySent;
    private static AtomChatScreen panel;
    private static int framesLeft;
    private static int sceneIndex;
    private static int width, height, scale;
    private static Map<GpuTextureView, ?> layersBefore;
    private static GpuTextureView view;
    private static GuiTextureLayer layer;
    private static List<Float> bounds;
    private static boolean painting;
    private static boolean resizing;
    private static boolean awaitingGui;
    private static boolean dispatched;
    private static boolean completed;
    private static String outputPhase;
    private static long blurSurface, inkSurface;
    private static int captureDepth;
    private static int outputSubmits, captureSubmits;

    private static final class Bindings {
        private static final Field LAYERS = field(FrameTail.class, "LAYERS");
        private static final Field INPUT = field(GuiTextureLayer.class, "input");
        private static final Field BLUR = field(GuiTextureLayer.class, "blur");
        private static final Field INK = field(GuiTextureLayer.class, "output");
        private static final Field EDITOR = field(AtomChatScreen.class, "panelEditor");
        private static final Method LAYOUT = method(AtomChatScreen.class, "layout");
    }

    private VulkanSharedCapturePixels() {}

    public static void tick(Minecraft client) {
        if (client.level == null || client.player == null || client.gui.overlay() != null) {
            // Reuse the existing replay's isolated level-upgrade confirmation.
            var screen = client.gui.screen();
            if (screen != null) {
                String keep = Component.translatable("selectWorld.backupJoinSkipButton").getString();
                for (var child : screen.children()) {
                    if (child instanceof AbstractButton button && button.getMessage().getString().equals(keep)) {
                        button.onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
                        return;
                    }
                }
            }
            return;
        }
        if (readyAt == 0L) readyAt = System.nanoTime();
        if (System.nanoTime() - readyAt < 2_500_000_000L) return;
        if (!keySent) {
            if (!MinecraftRenderBridge.usesVulkan()) fail("actual Vulkan backend is required");
            keySent = true;
            KeyMapping.click(InputConstants.getKey(new KeyEvent(InputConstants.KEY_Y, 0, 0)));
            return;
        }
        if (panel == null) {
            if (!(client.gui.screen() instanceof AtomChatScreen actual)) return;
            panel = actual;
            panel.switchRoot(AppPage.SETTINGS);
            panel.openSettingsSection(SettingsSection.CHAT);
            framesLeft = 20;
        }
        if (client.gui.screen() != panel) fail("real panel disappeared during the capture route");
        if (sceneIndex == SCENES.length) {
            if (READS.get() == SCENES.length * PLANES.length && !completed) finish(client);
            return;
        }
        if (!dispatched) {
            switch (SCENES[sceneIndex]) {
                case "resize-a" -> {
                    EditorRoute.open(panel);
                    // Start a real NW-grip capture and stop on its sixth drag sample.
                    for (int event = 20; event <= 26; event++) EditorRoute.moveOrResize(client, panel, event);
                }
                case "resize-b" -> {
                    for (int event = 27; event <= 34; event++) EditorRoute.moveOrResize(client, panel, event);
                }
                case "ink-only" -> {
                    EditorRoute.moveOrResize(client, panel, 39);
                    AtomChatConfig.get().blurEnabled = false;
                    framesLeft = 2;
                }
                case "host-write" -> {
                    AtomChatConfig.get().blurEnabled = true;
                    framesLeft = 2;
                }
                default -> { }
            }
            dispatched = true;
        }
        if (framesLeft > 0) framesLeft--;
    }

    public static void beforeExtract(AtomChatScreen owner) {
        if (owner != panel || !dispatched || framesLeft != 0 || sceneIndex >= SCENES.length) return;
        if (painting || awaitingGui || view != null || layersBefore != null) fail("earlier capture was not consumed");
        layersBefore = new IdentityHashMap<>(layers());
    }

    public static void afterExtract(AtomChatScreen owner) {
        if (owner != panel || layersBefore == null) return;
        var current = layers();
        for (var entry : current.entrySet()) {
            if (layersBefore.containsKey(entry.getKey())) continue;
            if (view != null) fail("more than one layer reserved by the real AtomChat screen");
            view = entry.getKey();
            layer = GuiTextureLayer.class.cast(invoke(method(entry.getValue().getClass(), "texture"), entry.getValue()));
        }
        layersBefore = null;
        if (view == null) fail("the real panel did not reserve an AtomLib layer");
        UiLayout.Rect rect = ((UiLayout) invoke(Bindings.LAYOUT, panel)).rect();
        bounds = List.of(rect.x(), rect.y(), rect.w(), rect.h());
        var editor = (PanelEditor) value(Bindings.EDITOR, owner);
        resizing = editor != null && editor.resizing();
        if (resizing != SCENES[sceneIndex].startsWith("resize-")) fail("unexpected active resize state");
    }

    public static void beforeLayer(GpuTextureView candidate) {
        if (view == null || candidate != view) return;
        if (!FrameTail.waitsFor(view)) fail("selected layer did not enter the native draw range");
        var player = Minecraft.getInstance();
        var main = player.gameRenderer.mainRenderTarget();
        if (sceneIndex == 0) {
            width = main.width;
            height = main.height;
            scale = player.getWindow().getGuiScale();
        }
        if (main.width != width || main.height != height || view.getWidth(0) != width || view.getHeight(0) != height) {
            fail("unexpected framebuffer or a stale reserved texture");
        }
        var target = main.getColorTexture();
        requireRgba(target);
        seedHost(target, false);
        EVENTS.clear();
        EVENTS.add("host-seeded");
        blurSurface = inkSurface = 0;
        captureDepth = outputSubmits = captureSubmits = 0;
        outputPhase = null;
        painting = true;
    }

    private static void seedHost(GpuTexture target, boolean revised) {
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        // Upload arbitrary RGB under zero alpha without Skija premultiplication.
        try (var image = new NativeImage(width, height, false)) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int red = 17 + (37 * x + 19 * y) % 239;
                    int green = 11 + (5 * x + 103 * y) % 245;
                    int blue = 29 + (71 * x + 53 * y) % 227;
                    int alpha = ALPHAS[(x + 3 * y) % ALPHAS.length];
                    if (revised) {
                        red = 255 - red;
                        green ^= 0x55;
                        blue ^= 0xAA;
                        alpha = 255 - alpha;
                    }
                    image.setPixelABGR(x, y, alpha << 24 | blue << 16 | green << 8 | red);
                }
            }
            encoder.writeToTexture(target, image);
            encoder.submit();
        }
    }

    public static void afterLayer(GpuTextureView candidate, boolean drawn) {
        if (view == null || candidate != view) return;
        if (!painting || !drawn || outputPhase != null || captureDepth != 0) fail("incomplete production paint");
        painting = false;
        awaitingGui = true;
    }

    public static void batch(GuiTextureLayer owner, boolean entering) {
        if (painting && owner == layer) EVENTS.add(entering ? "batch-enter" : "batch-return");
    }

    public static void beforeInk() {
        if (!painting || !SCENES[sceneIndex].equals("host-write")) return;
        var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        var host = main.getColorTexture();
        EVENTS.add("host-write-enter");
        MinecraftRenderBridge.get().vanillaPass(() -> seedHost(host, true));
        if (main.getColorTexture() != host) fail("vanillaPass replaced the host texture object");
        EVENTS.add("host-write-return");
    }

    public static void copy(GpuTexture source, GpuTexture destination, int mip, int ox, int oy,
                            int sx, int sy, int copyWidth, int copyHeight) {
        if (!painting || source != Minecraft.getInstance().gameRenderer.mainRenderTarget().getColorTexture()) return;
        if (mip != 0 || ox != 0 || oy != 0 || sx != 0 || sy != 0
                || copyWidth != width || copyHeight != height) {
            fail("unexpected main-color texture copy region");
        }
        boolean replacementInput = destination == value(Bindings.INPUT, layer);
        EVENTS.add("main-copy:" + (replacementInput ? "input" : "scratch"));
    }

    public static void phase(GuiTextureLayer owner, String name) {
        if (painting && owner == layer) outputPhase = name;
    }

    public static void skijaPaint(Surface surface) {
        if (!painting || outputPhase == null) return;
        long id = Native.getPtr(surface);
        if (outputPhase.equals("blur")) {
            if (blurSurface != 0 && blurSurface != id) fail("blur switched output Surface");
            blurSurface = id;
        } else {
            if (inkSurface != 0 && inkSurface != id) fail("ink switched output Surface");
            inkSurface = id;
        }
        EVENTS.add(outputPhase + "-paint");
    }

    public static void capture(boolean entering) {
        if (!painting) return;
        captureDepth += entering ? 1 : -1;
        EVENTS.add(entering ? "capture-enter" : "capture-return");
    }

    public static void skijaSubmit(String entryPoint) {
        if (!painting) return;
        if ("failed".equals(entryPoint)) fail("Skija rejected submit");
        if (captureDepth > 0 && entryPoint.equals("context")) EVENTS.add("capture-submit:" + ++captureSubmits + ":" + entryPoint);
        else EVENTS.add("output-submit:" + ++outputSubmits + ":" + entryPoint);
    }

    public static void skijaFlush(Surface surface) {
        if (!painting) return;
        long id = Native.getPtr(surface);
        if (id == blurSurface) EVENTS.add("flush:blur");
        if (id == inkSurface) EVENTS.add("flush:ink");
    }

    public static void hostSubmit() {
        if (painting) EVENTS.add("host-submit");
    }

    public static void transition(GpuTexture texture, boolean acquire) {
        if (!painting) return;
        String selected = texture == value(Bindings.INK, layer) ? "ink"
                : texture == value(Bindings.BLUR, layer) ? "blur"
                : texture == value(Bindings.INPUT, layer) ? "input" : null;
        if (selected != null) EVENTS.add((acquire ? "acquire:" : "release:") + selected);
    }

    public static void afterGui() {
        if (!awaitingGui) return;
        awaitingGui = false;
        EVENTS.add("native-readback");
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        GpuTexture[] sources = {texture(Bindings.INPUT), texture(Bindings.BLUR), texture(Bindings.INK), main.getColorTexture()};
        var unique = java.util.Collections.newSetFromMap(new IdentityHashMap<GpuTexture, Boolean>());
        for (var source : sources) {
            requireRgba(source);
            unique.add(source);
        }
        if (unique.size() != 4) fail("two output surfaces and host textures must be distinct");
        String scene = SCENES[sceneIndex];
        var receipt = new LinkedHashMap<String, Object>();
        receipt.put("panel", bounds);
        receipt.put("resizing", resizing);
        receipt.put("blur_surface", blurSurface);
        receipt.put("ink_surface", inkSurface);
        receipt.put("events", List.copyOf(EVENTS));
        RESULTS.put(scene, receipt);
        for (int i = 0; i < sources.length; i++) {
            read(encoder, sources[i], OUT.resolve(scene).resolve(PLANES[i] + ".rgba"));
        }
        encoder.submit();
        view = null;
        layer = null;
        dispatched = false;
        sceneIndex++;
    }

    private static void read(CommandEncoder encoder, GpuTexture texture, Path file) {
        int length = Math.multiplyExact(Math.multiplyExact(width, height), 4);
        var data = RenderSystem.getDevice().createBuffer(
                () -> "AtomChat test raw Vulkan RGBA", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, length);
        boolean queued = false;
        try {
            encoder.copyTextureToBuffer(texture, data, 0L, () -> {
                try (data; var mapping = data.map(true, false)) {
                    byte[] bytes = new byte[length];
                    var raw = mapping.data().duplicate();
                    if (raw.remaining() != length) fail("unexpected row pitch or mapped byte count");
                    raw.get(bytes);
                    Files.createDirectories(file.getParent());
                    Files.write(file, bytes);
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
                READS.incrementAndGet();
            }, 0);
            queued = true;
        } finally {
            if (!queued) data.close();
        }
    }

    private static void finish(Minecraft client) {
        completed = true;
        var info = RenderSystem.getDevice().getDeviceInfo();
        Map<String, Object> capture = new LinkedHashMap<>();
        capture.put("backend", info.backendName());
        capture.put("device", info.name());
        capture.put("driver", info.driverInfo());
        capture.put("width", width);
        capture.put("height", height);
        capture.put("scale", scale);
        capture.put("batch_api", hasBatchApi());
        capture.put("requested_batch", Boolean.getBoolean("atomchat.experimental.vulkanSubmissionBatch"));
        capture.put("shared_capture_api", hasSharedCaptureApi());
        capture.put("requested_shared_capture", Boolean.getBoolean("atomchat.experimental.vulkanSharedBackdrop"));
        capture.put("scenes", RESULTS);
        try {
            Files.writeString(OUT.resolve("capture.json"), new Gson().toJson(capture) + "\n");
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        System.out.println("ATOMCHAT_VULKAN_SHARED_PIXELS_COMPLETE");
        System.out.println("ATOMCHAT_R3_REPLAY_COMPLETE");
        client.stop();
    }

    private static boolean hasBatchApi() {
        try {
            return GuiTextureLayer.class.getMethod("paintWithVulkanBatch", Runnable.class).getReturnType() == void.class;
        } catch (NoSuchMethodException expectedOnOlderVersions) {
            return false;
        }
    }

    private static boolean hasSharedCaptureApi() {
        try {
            GuiTextureLayer.class.getMethod("captureVulkanReplacementBase");
            GuiTextureLayer.class.getMethod("prepareVulkanReplacementColor");
            return true;
        } catch (NoSuchMethodException expectedOnOlderVersions) {
            return false;
        }
    }

    private static GpuTexture texture(Field field) {
        return GpuTexture.class.cast(value(field, layer));
    }

    private static void requireRgba(GpuTexture texture) {
        if (texture == null || texture.getWidth(0) != width || texture.getHeight(0) != height
                || texture.getFormat() != GpuFormat.RGBA8_UNORM) fail("unexpected texture size/format");
    }

    @SuppressWarnings("unchecked")
    private static Map<GpuTextureView, ?> layers() {
        return (Map<GpuTextureView, ?>) value(Bindings.LAYERS, null);
    }

    private static Field field(Class<?> type, String name) {
        try {
            var field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Updated probe binding required for " + name, failure);
        }
    }

    private static Object value(Field field, Object owner) {
        try {
            return field.get(owner);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static Method method(Class<?> type, String name) {
        try {
            var method = type.getDeclaredMethod(name);
            method.setAccessible(true);
            return method;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Updated probe binding required for " + name, failure);
        }
    }

    private static Object invoke(Method method, Object owner) {
        try {
            return method.invoke(owner);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static void fail(String message) {
        throw new IllegalStateException("Vulkan submission probe: " + message);
    }
}
