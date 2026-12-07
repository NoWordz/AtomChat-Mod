package atomchatreplay;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.chat.ChatStore;
import net.minecraft.network.chat.Component;
import com.atom.chat.render.FrameTail;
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
public final class RetainedTextHudPixels {
    private static final int WIDTH = Integer.getInteger("atomchat.r3.retainedText.width");
    private static final int HEIGHT = Integer.getInteger("atomchat.r3.retainedText.height");
    private static final int SCALE = Integer.getInteger("atomchat.r3.retainedText.scale");
    private static final String[] ARMS = {"a1", "b", "a2"};
    private static final int[] ALPHAS = {0, 1, 63, 127, 254, 255};
    private static final Path OUT = Path.of("retained-text-hud-rgba");
    private static final boolean RESERVATION_GATE = Boolean.getBoolean("atomchat.r3.retainedText.reservationGate");
    private static final int SLOTS = RESERVATION_GATE ? 7 : 4;
    private static final AtomicInteger READS = new AtomicInteger();
    private static final List<Map<String, Object>> RESULTS = new ArrayList<>();
    private static final Field ACTIVE = field(FrameTail.class, "activeLayer");
    private static final Field OUTPUT = field(GuiTextureLayer.class, "output");
    private static final Method SWITCH = switchMethod();

    private static long readyAt;
    private static int frame;
    private static boolean armed, painting, pending, finished;
    private static GpuTexture host;
    private static GpuTexture ink;
    private static boolean afterChatCaptured;
    private static int copies, surfaceSubmits, checkedSubmits, acquired, returned;
    private static int copyArea, deferred;

    private RetainedTextHudPixels() {}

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
        if (frame == ARMS.length * SLOTS) {
            if (!finished && READS.get() == ARMS.length * SLOTS * 3) finish(client);
            return;
        }
        if (armed || painting || pending) fail("the previous GUI frame did not consume its sole shortcut");
        var config = AtomChatConfig.get();
        config.chatHudEnabled = true;
        config.hudIconEnabled = true;
        config.chatHudPosition = null;
        client.options.chatOpacity().set(1D);
        var chat = client.gui.hud.getChat();
        if (slot() == 0) {
            if (RESERVATION_GATE) config.chatHudMaxMessages = 5;
            chat.clearMessages(false);
            ChatStore.reset();
            for (int i = 0; i < 5; i++) chat.addClientSystemMessage(Component.literal("Stationary text HUD row " + i));
        } else if (slot() == (RESERVATION_GATE ? 3 : 2)) {
            chat.addClientSystemMessage(Component.literal("New row invalidates the previous HUD ink"));
        } else if (RESERVATION_GATE && slot() == 6) {
            config.chatHudMaxMessages = 3;
        }
        try {
            SWITCH.invoke(null, arm().equals("b"));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot switch the retained shortcut probe", failure);
        }
        deferred = 0;
        armed = true;
    }

    public static void reservedDeferred() {
        if (armed && !painting) deferred++;
    }

    public static void beforeChat() {
        if (!armed) return;
        if (painting || pending) fail("more than one native chat draw in one frame");
        var layer = value(ACTIVE, null);
        if (layer == null) fail("the renderer is outside its real native GUI layer");
        ink = (GpuTexture) value(OUTPUT, layer);
        if (ink == null || !MinecraftRenderBridge.usesVulkan()) fail("a native Vulkan ink image is required");

        var client = Minecraft.getInstance();
        var target = client.gameRenderer.mainRenderTarget();
        host = target.getColorTexture();
        if (target.width != WIDTH || target.height != HEIGHT || client.getWindow().getGuiScale() != SCALE
                || host.getFormat() != GpuFormat.RGBA8_UNORM) fail("unexpected live viewport or host format");
        seed(host);
        read(host, "host");
        copies = surfaceSubmits = checkedSubmits = acquired = returned = copyArea = 0;
        painting = true;
    }

    private static void seed(GpuTexture texture) {
        int pattern = slot() % 2;
        int seed = pattern * 19;
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        try (var image = new NativeImage(WIDTH, HEIGHT, false)) {
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    int a = ALPHAS[(x + 3 * y + pattern) % ALPHAS.length];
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

    public static void afterChat(boolean painted) {
        if (!painting) return;
        if (!painted || copies != 1) fail("native chat HUD or fresh host copy was omitted");
        var record = new LinkedHashMap<String, Object>();
        record.put("arm", arm());
        record.put("slot", slot());
        record.put("copies", copies);
        record.put("copyArea", copyArea);
        if (RESERVATION_GATE) record.put("deferred", deferred);
        record.put("surfaceSubmits", surfaceSubmits);
        record.put("checkedSubmits", checkedSubmits);
        record.put("acquired", acquired);
        record.put("returned", returned);
        RESULTS.add(record);
        painting = armed = false;
        pending = true;
        afterChatCaptured = false;
    }

    public static void beforeShortcut(boolean fireworks, float visibility, boolean exit, boolean banner) {
        if (!pending) return;
        if (afterChatCaptured || fireworks || exit || banner || visibility != 1F) fail("subsequent native shortcut missing");
        read(host, "after-chat");
        afterChatCaptured = true;
    }

    public static void afterGui() {
        if (!pending) return;
        if (!afterChatCaptured) fail("the shortcut did not run after chat composition");
        pending = false;
        read(host, "final");
        frame++;
    }

    private static int slot() { return frame % SLOTS; }
    private static String arm() { return ARMS[frame / SLOTS]; }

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
                .anyMatch(method -> method.getName().equals("reuseVulkanDeferredRetainedInk")));
        receipts.put("reservationGate", RESERVATION_GATE);
        receipts.put("frames", RESULTS);
        try {
            Files.writeString(OUT.resolve("capture.json"), new Gson().toJson(receipts) + "\n");
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        System.out.println("ATOMCHAT_VULKAN_RETAINED_TEXT_HUD_COMPLETE");
        System.out.println("ATOMCHAT_R3_REPLAY_COMPLETE");
        client.stop();
    }

    private static Method switchMethod() {
        try {
            var method = Class.forName("com.atom.chat.render.VulkanRetainedTextHud")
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

    private static void fail(String message) { throw new IllegalStateException("Retained chat HUD probe: " + message); }
}
