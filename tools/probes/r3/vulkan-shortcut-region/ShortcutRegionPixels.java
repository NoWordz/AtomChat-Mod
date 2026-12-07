package atomchatreplay;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.notification.NotificationBanner;
import com.atom.chat.notification.NotificationHudLayout.Anchor;
import com.atom.chat.render.ShortcutVulkanRegion;
import com.atom.lib.client.render.GuiTextureLayer;
import com.atom.lib.client.render.MinecraftRenderBridge;
import com.google.gson.Gson;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Correctness-only raw reads around the actual HUD strata and Vulkan host copies. */
public final class ShortcutRegionPixels {
    private record Scene(String name, float alpha, Anchor anchor, float x, float y,
                         boolean stack, boolean banner, boolean unknown, boolean forceMismatch) {}
    private static final List<Scene> SCENES = List.of(
            new Scene("full", 1F, null, 0, 0, false, false, false, false),
            new Scene("partial", .41F, null, 0, 0, false, false, false, false),
            new Scene("left-clipped", .63F, Anchor.BOTTOM_LEFT, -10_000, 10_000, false, false, false, false),
            new Scene("right-mirrored", 1F, Anchor.BOTTOM_RIGHT, 10_000, 10_000, false, false, false, false),
            new Scene("chat-stack", 1F, null, 0, 0, true, false, false, false),
            new Scene("banner-fallback", 1F, null, 0, 0, false, true, false, false),
            new Scene("unknown-pose", 1F, null, 0, 0, false, false, true, false),
            new Scene("viewport-fallback", 1F, null, 0, 0, false, false, false, true));
    private record Copy(int mip, int dx, int dy, int sx, int sy, int width, int height) {}
    private static final boolean ENABLED = Boolean.getBoolean("atomchat.experimental.vulkanShortcutRegion");
    private static final Path OUT = Path.of("shortcut-region-rgba");
    private static final int WIDTH = Integer.getInteger("atomchat.r3.region.width");
    private static final int HEIGHT = Integer.getInteger("atomchat.r3.region.height");
    private static final int SCALE = Integer.getInteger("atomchat.r3.region.scale");
    private static final int[] ALPHAS = {0, 1, 63, 127, 254, 255};
    private static final AtomicInteger READS = new AtomicInteger();
    private static final Map<String, List<Map<String, Object>>> RESULTS = new LinkedHashMap<>();
    private static final ArrayList<Copy> COPIES = new ArrayList<>();
    private static final Method BOUNDS = boundsMethod();
    private static long worldReady;
    private static int sceneIndex, repeat, waitFrames;
    private static boolean configured, armed, painting, awaitingDraw, stackSeeded, stackPainted, mismatched, done;
    private static GpuTexture host;
    private static ShortcutVulkanRegion.Bounds requestedBounds;

    private ShortcutRegionPixels() {}

    public static void tick(Minecraft client) {
        if (client.level == null || client.player == null || client.gui.overlay() != null) {
            var screen = client.gui.screen();
            if (screen != null) {
                String keep = Component.translatable("selectWorld.backupJoinSkipButton").getString();
                for (var child : screen.children()) {
                    if (child instanceof net.minecraft.client.gui.components.AbstractButton button
                            && button.getMessage().getString().equals(keep)) {
                        button.onPress(new net.minecraft.client.input.KeyEvent(
                                com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
                        break;
                    }
                }
            }
            return;
        }
        if (worldReady == 0) worldReady = System.nanoTime();
        if (System.nanoTime() - worldReady < 2_500_000_000L || client.gui.screen() != null) return;
        if (sceneIndex == SCENES.size()) {
            if (!done && READS.get() == SCENES.size() * 4) finish(client);
            return;
        }
        if (!configured) configure(client, SCENES.get(sceneIndex));
        if (waitFrames > 0) {
            waitFrames--;
            return;
        }
        if (armed || painting || awaitingDraw) fail("previous GUI capture was not consumed");
        stackSeeded = stackPainted = mismatched = false;
        armed = true;
    }

    private static void configure(Minecraft client, Scene scene) {
        var config = AtomChatConfig.get();
        config.chatHudEnabled = scene.stack;
        config.chatHudPosition = scene.anchor;
        config.chatHudOffsetX = scene.x;
        config.chatHudOffsetY = scene.y;
        NotificationBanner.INSTANCE.reset();
        if (scene.stack) {
            for (int i = 0; i < 6; i++) {
                client.gui.hud.getChat().addClientSystemMessage(Component.literal("Shortcut fixture row " + i));
            }
        }
        if (scene.banner) {
            NotificationBanner.INSTANCE.enqueue(NotificationBanner.Type.WHISPER, "Fixture", "Region fallback", null);
        }
        waitFrames = 6;
        configured = true;
    }

    public static Float opacityOverride() {
        return configured && sceneIndex < SCENES.size() ? SCENES.get(sceneIndex).alpha : null;
    }

    public static boolean unknownPose() { return armed && SCENES.get(sceneIndex).unknown; }

    public static boolean mismatchViewport() { return armed && SCENES.get(sceneIndex).forceMismatch; }

    public static void mismatchedReservation() { mismatched = true; }

    public static void beforeStack() {
        if (!armed || !SCENES.get(sceneIndex).stack) return;
        if (stackSeeded) fail("duplicate gameplay stack draw");
        seed();
        stackSeeded = true;
    }

    public static void afterStack(boolean painted) {
        if (armed && stackSeeded) stackPainted = painted;
    }

    public static void beforeHint(boolean fireworks, float alpha, boolean exit, boolean banner, ShortcutVulkanRegion region) {
        if (!armed) return;
        var scene = SCENES.get(sceneIndex);
        if (painting || fireworks || exit || banner != scene.banner || alpha != scene.alpha) fail("unexpected production overlay");
        if (scene.stack) {
            if (!stackSeeded || !stackPainted) fail("shortcut did not follow the active chat stack");
        } else {
            seed();
        }
        try {
            requestedBounds = region == null ? null : (ShortcutVulkanRegion.Bounds) BOUNDS.invoke(region);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
        COPIES.clear();
        painting = true;
        read(host, scene.name, repeat, "host");
    }

    private static void seed() {
        var client = Minecraft.getInstance();
        if (!MinecraftRenderBridge.usesVulkan()) fail("actual Vulkan backend required");
        var main = client.gameRenderer.mainRenderTarget();
        host = main.getColorTexture();
        if (main.width != WIDTH || main.height != HEIGHT || client.getWindow().getGuiScale() != SCALE
                || host.getFormat() != GpuFormat.RGBA8_UNORM) fail("unexpected physical framebuffer or GUI scale");
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        try (var image = new NativeImage(WIDTH, HEIGHT, false)) {
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    int a = ALPHAS[(x + 3 * y) % ALPHAS.length];
                    int r = 17 + (37 * x + 19 * y) % 239;
                    int g = 11 + (5 * x + 103 * y) % 245;
                    int b = 29 + (71 * x + 53 * y) % 227;
                    image.setPixelABGR(x, y, a << 24 | b << 16 | g << 8 | r);
                }
            }
            encoder.writeToTexture(host, image);
            encoder.submit();
        }
    }

    public static void copy(GpuTexture source, int mip, int dx, int dy, int sx, int sy, int width, int height) {
        if (painting && source == host) COPIES.add(new Copy(mip, dx, dy, sx, sy, width, height));
    }

    public static void afterHint() {
        if (!painting) return;
        painting = false;
        armed = false;
        if (COPIES.size() != 1) fail("expected one actual native host-color copy, observed " + COPIES);
        var state = Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState;
        var trace = new LinkedHashMap<String, Object>();
        trace.put("alpha", SCENES.get(sceneIndex).alpha);
        trace.put("bounds", requestedBounds);
        trace.put("copy", COPIES.getFirst());
        trace.put("viewportMatches", state.width == WIDTH && state.height == HEIGHT && state.guiScale == SCALE);
        trace.put("forcedViewportMismatch", mismatched);
        trace.put("precedingChatPainted", stackPainted);
        RESULTS.computeIfAbsent(SCENES.get(sceneIndex).name, ignored -> new ArrayList<>()).add(trace);
        awaitingDraw = true;
    }

    public static void afterGui() {
        if (!awaitingDraw) return;
        awaitingDraw = false;
        read(host, SCENES.get(sceneIndex).name, repeat, "final");
        if (++repeat == 2) {
            repeat = 0;
            sceneIndex++;
            configured = false;
        }
    }

    private static void read(GpuTexture texture, String scene, int pass, String plane) {
        int length = Math.multiplyExact(Math.multiplyExact(WIDTH, HEIGHT), 4);
        var device = RenderSystem.getDevice();
        var data = device.createBuffer(() -> "AtomChat shortcut region RGBA", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, length);
        var encoder = device.createCommandEncoder();
        boolean queued = false;
        try {
            encoder.copyTextureToBuffer(texture, data, 0L, () -> {
                try (data; var view = data.map(true, false)) {
                    byte[] bytes = new byte[length];
                    var mapped = view.data().duplicate();
                    if (mapped.remaining() != length) fail("unexpected native readback pitch");
                    mapped.get(bytes);
                    var dir = Files.createDirectories(OUT.resolve(scene).resolve(Integer.toString(pass)));
                    Files.write(dir.resolve(plane + ".rgba"), bytes);
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
                READS.incrementAndGet();
            }, 0);
            queued = true;
            encoder.submit();
        } finally {
            if (!queued) data.close();
        }
    }

    private static Method boundsMethod() {
        try {
            var method = ShortcutVulkanRegion.class.getDeclaredMethod("bounds");
            method.setAccessible(true);
            return method;
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static void finish(Minecraft client) {
        done = true;
        var info = RenderSystem.getDevice().getDeviceInfo();
        boolean hasApi = List.of(GuiTextureLayer.class.getMethods()).stream()
                .anyMatch(method -> method.getName().equals("reserveVulkanReplacementRegion") && method.getParameterCount() == 5);
        var result = new LinkedHashMap<String, Object>();
        result.put("backend", info.backendName());
        result.put("device", info.name());
        result.put("driver", info.driverInfo());
        result.put("requested", ENABLED);
        result.put("api", hasApi);
        result.put("width", WIDTH);
        result.put("height", HEIGHT);
        result.put("scale", SCALE);
        result.put("scenes", RESULTS);
        try {
            Files.writeString(OUT.resolve("capture.json"), new Gson().toJson(result) + "\n");
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        System.out.println("ATOMCHAT_VULKAN_SHORTCUT_REGION_PIXELS_COMPLETE");
        System.out.println("ATOMCHAT_R3_REPLAY_COMPLETE");
        client.stop();
    }

    private static void fail(String message) { throw new IllegalStateException("Shortcut Vulkan region: " + message); }
}
