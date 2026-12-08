package atomchatreplay;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.notification.NotificationHudLayout.Anchor;
import com.atom.chat.render.FrameTail;
import com.atom.lib.client.render.GuiTextureLayer;
import com.atom.lib.client.render.MinecraftRenderBridge;
import com.google.gson.Gson;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;

/** One actual Vulkan client, twelve aligned shortcut presentations (A/B/A). */
public final class RetainedInkPixels {
    private static final int WIDTH = Integer.getInteger("atomchat.r3.retained.width");
    private static final int HEIGHT = Integer.getInteger("atomchat.r3.retained.height");
    private static final int SCALE = Integer.getInteger("atomchat.r3.retained.scale");
    private static final String[] ARMS = {"a1", "b", "a2"};
    private static final int[] ALPHAS = {0, 1, 63, 127, 254, 255};
    private static final Path OUT = Path.of("retained-ink-rgba");
    private static final AtomicInteger READS = new AtomicInteger();
    private static final List<Map<String, Object>> RESULTS = new ArrayList<>();
    private static final Field LAYERS = field(FrameTail.class, "LAYERS");
    private static final Field OUTPUT = field(GuiTextureLayer.class, "output");
    private static final Method SWITCH = switchMethod();

    private static long readyAt;
    private static int frame;
    private static boolean armed, painting, pending, finished;
    private static GpuTexture host;
    private static GpuTexture ink;
    private static GpuTextureView active;
    private static int copies, surfaceSubmits, checkedSubmits, acquired, returned;
    private static int copyArea;

    private RetainedInkPixels() {}

    public static void tick(Minecraft client) {
        if (client.level == null || client.player == null || client.gui.overlay() != null) {
            var screen = client.gui.screen();
            if (screen != null) {
                String keep = net.minecraft.network.chat.Component.translatable("selectWorld.backupJoinSkipButton").getString();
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
        if (readyAt == 0L) readyAt = System.nanoTime();
        if (System.nanoTime() - readyAt < 2_500_000_000L || client.gui.screen() != null) return;
        if (frame == 12) {
            if (!finished && READS.get() == 24) finish(client);
            return;
        }
        if (armed || painting || pending) fail("the previous GUI frame did not consume its sole shortcut");
        var config = AtomChatConfig.get();
        config.chatHudEnabled = false;
        config.chatHudPosition = slot() < 2 ? Anchor.BOTTOM_LEFT : Anchor.BOTTOM_RIGHT;
        try {
            SWITCH.invoke(null, arm().equals("b"));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot switch the retained shortcut probe", failure);
        }
        armed = true;
    }

    public static void beforeLayer(GpuTextureView view) {
        if (!armed) return;
        Map<?, ?> layers = (Map<?, ?>) value(LAYERS, null);
        Object layer = layers.get(view);
        if (layer == null) return;
        if (layers.size() != 1 || painting || pending) fail("expected one production layer for a pure shortcut");
        try {
            var texture = layer.getClass().getDeclaredMethod("texture");
            texture.setAccessible(true);
            ink = (GpuTexture) value(OUTPUT, texture.invoke(layer));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot identify the production ink image", failure);
        }
        if (ink == null || !MinecraftRenderBridge.usesVulkan()) fail("a native Vulkan ink image is required");

        var client = Minecraft.getInstance();
        var target = client.gameRenderer.mainRenderTarget();
        host = target.getColorTexture();
        if (target.width != WIDTH || target.height != HEIGHT || client.getWindow().getGuiScale() != SCALE
                || host.getFormat() != GpuFormat.RGBA8_UNORM) fail("unexpected live viewport or host format");
        seed(host);
        read(host, "host");
        active = view;
        copies = surfaceSubmits = checkedSubmits = acquired = returned = copyArea = 0;
        painting = true;
    }

    private static void seed(GpuTexture texture) {
        int seed = slot() * 19;
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        try (var image = new NativeImage(WIDTH, HEIGHT, false)) {
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    int a = ALPHAS[(x + 3 * y + slot()) % ALPHAS.length];
                    int r = 17 + (37 * x + 19 * y + seed) % 239;
                    int g = 11 + (5 * x + 103 * y + seed) % 245;
                    int b = 29 + (71 * x + 53 * y + seed) % 227;
                    image.setPixelABGR(x, y, a << 24 | b << 16 | g << 8 | r);
                }
            }
            encoder.writeToTexture(texture, image);
            encoder.submit();
        }
    }

    public static void copied(GpuTexture source, int width, int height) {
        if (painting && source == host) {
            copies++;
            copyArea += Math.multiplyExact(width, height);
        }
    }

    public static void surfaceSubmitted() { if (painting) surfaceSubmits++; }
    public static void checkedSubmitted() { if (painting) checkedSubmits++; }

    public static void transition(GpuTexture texture, boolean acquire) {
        if (painting && texture == ink) {
            if (acquire) acquired++;
            else returned++;
        }
    }

    public static void afterLayer(GpuTextureView view, boolean painted) {
        if (!painting || view != active) return;
        if (!painted || copies != 1) fail("native shortcut or fresh host copy was omitted");
        var record = new LinkedHashMap<String, Object>();
        record.put("arm", arm());
        record.put("slot", slot());
        record.put("copies", copies);
        record.put("copyArea", copyArea);
        record.put("surfaceSubmits", surfaceSubmits);
        record.put("checkedSubmits", checkedSubmits);
        record.put("acquired", acquired);
        record.put("returned", returned);
        RESULTS.add(record);
        painting = armed = false;
        pending = true;
        active = null;
    }

    public static void afterGui() {
        if (!pending) return;
        pending = false;
        read(host, "final");
        frame++;
    }

    private static int slot() { return frame % 4; }
    private static String arm() { return ARMS[frame / 4]; }

    private static void read(GpuTexture texture, String plane) {
        String name = arm() + "-" + slot();
        int length = Math.multiplyExact(Math.multiplyExact(WIDTH, HEIGHT), 4);
        var device = RenderSystem.getDevice();
        var data = device.createBuffer(() -> "retained shortcut RGBA", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, length);
        var encoder = device.createCommandEncoder();
        boolean queued = false;
        try {
            encoder.copyTextureToBuffer(texture, data, 0L, () -> {
                try (data; var buffer = data.map(true, false)) {
                    var bytes = new byte[length];
                    var pixels = buffer.data().duplicate();
                    if (pixels.remaining() != length) fail("unexpected row pitch");
                    pixels.get(bytes);
                    Files.write(Files.createDirectories(OUT.resolve(name)).resolve(plane + ".rgba"), bytes);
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

    private static void finish(Minecraft client) {
        finished = true;
        var info = RenderSystem.getDevice().getDeviceInfo();
        var receipts = new LinkedHashMap<String, Object>();
        receipts.put("backend", info.backendName());
        receipts.put("device", info.name());
        receipts.put("driver", info.driverInfo());
        receipts.put("width", WIDTH);
        receipts.put("height", HEIGHT);
        receipts.put("scale", SCALE);
        receipts.put("retainedApi", List.of(GuiTextureLayer.class.getMethods()).stream()
                .anyMatch(method -> method.getName().equals("reuseVulkanRetainedInk")));
        receipts.put("frames", RESULTS);
        try {
            Files.writeString(OUT.resolve("capture.json"), new Gson().toJson(receipts) + "\n");
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        System.out.println("ATOMCHAT_VULKAN_RETAINED_INK_PIXELS_COMPLETE");
        System.out.println("ATOMCHAT_R3_REPLAY_COMPLETE");
        client.stop();
    }

    private static Method switchMethod() {
        try {
            var method = Class.forName("com.atom.chat.render.VulkanRetainedShortcutInk")
                    .getDeclaredMethod("setRequested", boolean.class);
            method.setAccessible(true);
            return method;
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static Field field(Class<?> owner, String name) {
        try {
            var f = owner.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static Object value(Field f, Object owner) {
        try {
            return f.get(owner);
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static void fail(String message) { throw new IllegalStateException("Retained shortcut probe: " + message); }
}
