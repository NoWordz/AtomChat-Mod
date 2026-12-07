package atomchatreplay;

import com.atom.chat.chat.ChatMessage;
import com.atom.chat.chat.ChatStore;
import com.atom.chat.image.ImageLoader;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageInfo;
import com.atom.chat.nav.AppPage;
import com.atom.chat.settings.SettingsSection;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.StackTrace;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screen.AtomChatScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

public final class ReplayRoute {
    private static final boolean STARTUP_ONLY = Boolean.getBoolean("atomchat.r3.replay.startupOnly");
    private static final boolean APPEARANCE_SMOKE = Boolean.getBoolean("atomchat.r3.replay.appearanceSmoke");
    private static final boolean COMMAND_FOCUS_SMOKE = Boolean.getBoolean("atomchat.r3.replay.commandFocusSmoke");
    private static final boolean MARKDOWN_SMOKE = Boolean.getBoolean("atomchat.r3.replay.markdownSmoke");
    private static final String IMAGE_URL = "https://fixture.invalid/atomchat-r3.png";
    private static final KeyEvent OPEN_KEY = new KeyEvent(InputConstants.KEY_Y, 0, 0);
    private static final KeyEvent ACCEPT_KEY = new KeyEvent(InputConstants.KEY_RETURN, 0, 0);
    private static final Mode[] ROUTE = route();

    private static Mode[] route() {
        if (Boolean.getBoolean("atomchat.r3.replay.hudOnly")) {
            return new Mode[]{Mode.HUD, Mode.HUD, Mode.HUD};
        }
        if (Boolean.getBoolean("atomchat.r3.replay.editorOnly")) {
            return new Mode[]{Mode.COLD_OPEN, Mode.EDITOR, Mode.HOT_OPEN, Mode.EDITOR};
        }
        return new Mode[]{
                Mode.COLD_OPEN, Mode.STEADY, Mode.NAVIGATION, Mode.EDITOR, Mode.HUD, Mode.HOT_OPEN, Mode.MEDIA,
                Mode.NAVIGATION, Mode.EDITOR, Mode.HUD, Mode.HOT_OPEN, Mode.HUD, Mode.HOT_OPEN
        };
    }

    private static Mode mode = Mode.WARMUP;
    private static long frameStart;
    private static long entered;
    private static long lastFrame;
    private static long actionAt;
    private static long openConsumed;
    private static boolean openDrawn;
    private static boolean layerDrawnThisFrame;
    private static long worldReadyAt;
    private static int route;
    private static int action;
    private static String editorDragScope;
    private static AtomChatScreen panel;

    enum Mode {
        WARMUP(3500), COLD_OPEN(1800), HOT_OPEN(1300), STEADY(5000), MEDIA(5000), NAVIGATION(5500), EDITOR(5100), HUD(4800);
        final long duration;

        Mode(long milliseconds) {
            duration = milliseconds * 1_000_000L;
        }
    }

    public static void start(Minecraft client) {
        if (client.level == null || client.player == null || client.gui.overlay() != null) {
            confirmLevelUpgrade(client);
            return;
        }
        long now = System.nanoTime();
        if (worldReadyAt == 0L) {
            var device = RenderSystem.getDevice().getDeviceInfo();
            var expected = System.getProperty("atomchat.r3.replay.backend");
            if (!device.backendName().equalsIgnoreCase(expected)) {
                throw new IllegalStateException("Requested " + expected + ", got " + device.backendName());
            }
            System.out.printf("ATOMCHAT_R3_DEVICE backend=%s name=%s vendor=%s driver=%s framebuffer=%dx%d scale=%s%n",
                    device.backendName(), device.name(), device.vendorName(), device.driverInfo(),
                    client.getWindow().getWidth(), client.getWindow().getHeight(), client.getWindow().getGuiScale());
            if (Boolean.getBoolean("atomchat.r3.replay.scratchPixels")) verifyScratchPixels();
            worldReadyAt = now;
            entered = now;
        }
        if (APPEARANCE_SMOKE || COMMAND_FOCUS_SMOKE || MARKDOWN_SMOKE) {
            String smoke = APPEARANCE_SMOKE ? "AppearanceSmoke" : COMMAND_FOCUS_SMOKE ? "CommandFocusSmoke" : "MarkdownSmoke";
            advanceSmoke(smoke, client, now);
            return;
        }
        if (lastFrame != 0L) sample("frame_interval", lastFrame, now);
        lastFrame = now;
        advance(client, now);
        layerDrawnThisFrame = false;
        frameStart = System.nanoTime();
    }

    private static void advanceSmoke(String type, Minecraft client, long now) {
        try {
            Class.forName("atomchatreplay." + type).getDeclaredMethod("advance", Minecraft.class, long.class)
                    .invoke(null, client, now);
        } catch (java.lang.reflect.InvocationTargetException failure) {
            throw new IllegalStateException(type + " failed", failure.getCause());
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(type + " probe is missing", failure);
        }
    }

    public static void end() {
        if (frameStart != 0L) {
            long ended = System.nanoTime();
            sample("game_tick_and_render", frameStart, ended);
            if (layerDrawnThisFrame && openConsumed != 0L && !openDrawn && panel != null
                    && panel.shortcutVisibility() == 0F) {
                openDrawn = true;
                sample("settled_panel_after_key", openConsumed, ended);
            }
            frameStart = 0L;
        }
    }

    private static void verifyScratchPixels() {
        try {
            Class.forName("com.atom.chat.render.VulkanScratchPixels").getMethod("verify").invoke(null);
        } catch (java.lang.reflect.InvocationTargetException failure) {
            throw new IllegalStateException("Vulkan scratch pixel comparison failed", failure.getCause());
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Vulkan scratch pixel probe is missing", failure);
        }
    }

    private static void confirmLevelUpgrade(Minecraft client) {
        var screen = client.gui.screen();
        if (screen == null) return;
        String continueLabel = Component.translatable("selectWorld.backupJoinSkipButton").getString();
        for (var child : screen.children()) {
            if (child instanceof AbstractButton button && button.getMessage().getString().equals(continueLabel)) {
                button.onPress(ACCEPT_KEY);
                return;
            }
        }
    }

    private static void advance(Minecraft client, long now) {
        editorDragScope = null;
        if (mode == Mode.HUD && now >= actionAt) {
            if (action < 6) {
                client.gui.hud.getChat().addClientSystemMessage(Component.literal("HUD replay message " + action + " — 测试"));
                action++;
                actionAt += 700_000_000L;
            }
        } else if (mode == Mode.EDITOR && now >= actionAt) {
            if (action == 0) {
                EditorRoute.open(panel);
                actionAt = now + 550_000_000L;
                action++;
            } else if (action <= EditorRoute.EVENT_COUNT) {
                editorDragScope = EditorRoute.moveOrResize(client, panel, action - 1);
                actionAt = now + 16_000_000L;
                action++;
            }
        } else if (mode == Mode.NAVIGATION && now >= actionAt) {
            panel.switchRoot(AppPage.SETTINGS);
            panel.openSettingsSection(action % 2 == 0 ? SettingsSection.ABOUT : SettingsSection.APPEARANCE);
            action++;
            actionAt += 850_000_000L;
        } else if ((mode == Mode.COLD_OPEN || mode == Mode.HOT_OPEN) && panel == null
                && client.gui.screen() instanceof AtomChatScreen opened) {
            panel = opened;
            sample("screen_present_at_frame_start", entered, now);
        }
        if (now - entered < mode.duration || mode == Mode.EDITOR && action <= EditorRoute.EVENT_COUNT) return;
        if ((mode == Mode.COLD_OPEN || mode == Mode.HOT_OPEN) && (panel == null || !openDrawn)) {
            throw new IllegalStateException("The production open-key path did not paint a settled AtomChat panel");
        }
        System.out.printf("ATOMCHAT_R3_SCENE %s actions=%d%n", mode, action);
        if ((STARTUP_ONLY && mode == Mode.COLD_OPEN) || route == ROUTE.length) {
            System.out.println("ATOMCHAT_R3_REPLAY_COMPLETE");
            client.stop();
            return;
        }
        mode = ROUTE[route++];
        entered = now;
        actionAt = now;
        action = 0;
        if (mode == Mode.COLD_OPEN || mode == Mode.HOT_OPEN) {
            if (client.gui.screen() != null) client.gui.setScreen(null);
            panel = null;
            openConsumed = 0L;
            openDrawn = false;
            seedChat(false);
            KeyMapping.click(InputConstants.getKey(OPEN_KEY));
        } else if (mode == Mode.STEADY || mode == Mode.MEDIA) {
            if (mode == Mode.MEDIA) seedChat(true);
            panel.openWorldChat();
        } else if (mode == Mode.EDITOR) {
            panel.switchRoot(AppPage.SETTINGS);
            panel.openSettingsSection(SettingsSection.APPEARANCE);
            actionAt = now + 500_000_000L;
        } else if (mode == Mode.HUD) {
            ChatStore.reset();
            client.gui.setScreen(null);
            panel = null;
        }
    }

    private static void seedChat(boolean media) {
        ChatStore.reset();
        if (media) seedImage();
        for (int index = 0; index < 120; index++) {
            String text = "Replay " + index + " — production text shaping, wrapping and layout / 长聊天列表";
            if (media && index % 3 == 1) {
                text += " [[CICode,url=" + IMAGE_URL + ",name=atomchat-r3.png,w=192,h=120]]";
            }
            ChatStore.get().add(new ChatMessage(Component.literal(text), index % 3 == 0));
        }
    }

    private static void seedImage() {
        int width = 192, height = 120;
        byte[] rgba = new byte[width * height * 4];
        for (int i = 0; i < rgba.length; i += 4) {
            rgba[i] = (byte) (i / 17);
            rgba[i + 1] = (byte) (i / 131);
            rgba[i + 2] = (byte) (i / 293);
            rgba[i + 3] = (byte) 255;
        }
        var info = new ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.OPAQUE);
        ImageLoader.get().putMemoryImage(IMAGE_URL, Image.makeRasterFromBytes(info, rgba, width * 4L));
    }

    public static void openConsumed() {
        if (mode == Mode.COLD_OPEN || mode == Mode.HOT_OPEN) openConsumed = System.nanoTime();
    }

    public static void layerDrawn(long started, long ended) {
        sample("atomchat_layer", started, ended);
        if (editorDragScope != null) sample(editorDragScope, started, ended);
        layerDrawnThisFrame = true;
    }

    public static String modeName() { return mode.name(); }

    public static long sceneAge(long now) { return now - entered; }

    public static void gpuSample(String phase, long submitted, long sceneAge, long gpuNanos) {
        record("atomchat_layer_gpu_sampled", phase, submitted, sceneAge, gpuNanos);
    }

    public static void sample(String scope, long started, long ended) {
        record(scope, modeName(), ended, sceneAge(ended), ended - started);
    }

    private static void record(String scope, String phase, long ended, long sceneAge, long duration) {
        var event = new Sample();
        if (!event.isEnabled()) return;
        event.scope = scope;
        event.mode = phase;
        event.sceneAge = sceneAge;
        event.elapsedNanos = duration;
        event.endedAt = ended;
        event.commit();
    }

    @Name("bench.AtomChatR3Replay")
    @StackTrace(false)
    static final class Sample extends Event {
        String scope, mode;
        long elapsedNanos, sceneAge, endedAt;
    }
}
