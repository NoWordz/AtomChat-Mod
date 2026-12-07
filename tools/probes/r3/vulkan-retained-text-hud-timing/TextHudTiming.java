package atomchatreplay;

import com.atom.chat.api.ui.OverlayUi;
import com.atom.chat.chat.ChatMessage;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.render.ChatHudRenderer;
import com.atom.chat.ui.HudTransform;
import com.atom.lib.client.render.MinecraftRenderBridge;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Production HUD timing only. All verification and disk output are outside the timing clocks. */
public final class TextHudTiming {
    public interface Rows {
        boolean eligible(long when);
        List<?> visible();
    }

    static final String PROPERTY = "atomchat.experimental.vulkanRetainedTextHud";
    private static final long SECOND = 1_000_000_000L;
    private static final long DURATION = 10 * SECOND;
    private static final int ARRIVALS = 4;
    private static final boolean ENABLED = Boolean.getBoolean(PROPERTY);
    private static final int WIDTH = Integer.getInteger("atomchat.timing.hud.width");
    private static final int HEIGHT = Integer.getInteger("atomchat.timing.hud.height");
    private static final int SCALE = Integer.getInteger("atomchat.timing.hud.scale");
    private static final List<Frame> FRAMES = new ArrayList<>(4000);
    private static long worldReady, seededAt, stageAt, frameAt, previousFrame, arrivalAt;
    private static long extractAt, guiAt, rowsAt, extractNs, guiNs, rowsNs, rowNow;
    private static boolean done, measuring, inRows, painted, animated, eligiblePose;
    private static int arrival, displayed, animationBegins, attempts, hits, copies, ordinarySubmits, checkedSubmits;
    private static int deferredReservations;
    private static Rows rows;

    private record Frame(long at, long interval, long game, long extract, long draw, long rows,
                         int arrival, int firstVisible, long arrivalToVisible,
                         boolean painted, boolean animated, int animationBegins, boolean eligible,
                         int deferred, int attempts, int hits, int copies, int ordinary, int checked) {}

    private TextHudTiming() {}

    public static void beginFrame(Minecraft client) {
        measuring = false;
        if (done) return;
        if (client.level == null || client.player == null || client.gui.overlay() != null || client.gui.screen() != null) {
            if (stageAt != 0) throw new IllegalStateException("A non-HUD screen or overlay interrupted timing");
            if (client.gui.screen() != null && client.level == null) acceptUpgrade(client);
            return;
        }
        long now = System.nanoTime();
        if (worldReady == 0) worldReady = now;
        if (now - worldReady < 3 * SECOND) return;
        if (seededAt == 0) {
            if (!MinecraftRenderBridge.usesVulkan()) throw new IllegalStateException("Expected actual Vulkan");
            var target = client.gameRenderer.mainRenderTarget();
            if (target.width != WIDTH || target.height != HEIGHT || client.getWindow().getGuiScale() != SCALE) {
                throw new IllegalStateException("Unexpected physical viewport: " + target.width + "x" + target.height
                        + " scale " + client.getWindow().getGuiScale());
            }
            var info = com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo();
            System.out.printf("ATOMCHAT_VK_TEXT_HUD_DEVICE %s %s %s %dx%d scale=%d%n",
                    info.backendName(), info.name(), info.driverInfo(), WIDTH, HEIGHT, SCALE);
            ArrivalRow.warmup();
            for (int i = 0; i < 5; i++) message(client, "Vulkan steady text row " + i + " · 固定聊天内容");
            seededAt = System.nanoTime();
            return;
        }
        if (now - seededAt < 2 * SECOND) return;
        if (stageAt == 0) stageAt = now;
        long elapsed = now - stageAt;
        if (elapsed >= DURATION) {
            done = true;
            finish(client);
            return;
        }
        if (arrival < ARRIVALS && elapsed >= (1 + 2L * arrival) * SECOND) {
            if (arrival != displayed) throw new IllegalStateException("The prior message never drew");
            message(client, arrivalText(++arrival));
            arrivalAt = System.nanoTime();
        }
        if (extractAt != 0 || guiAt != 0 || inRows) throw new IllegalStateException("Unclosed previous timing scope");
        painted = animated = eligiblePose = false;
        rows = null;
        extractNs = guiNs = rowsNs = -1;
        animationBegins = attempts = hits = copies = ordinarySubmits = checkedSubmits = deferredReservations = 0;
        measuring = true;
        frameAt = System.nanoTime();
    }

    private static void acceptUpgrade(Minecraft client) {
        var screen = client.gui.screen();
        String keep = Component.translatable("selectWorld.backupJoinSkipButton").getString();
        for (var child : screen.children()) {
            if (child instanceof net.minecraft.client.gui.components.AbstractButton button
                    && button.getMessage().getString().equals(keep)) {
                button.onPress(new net.minecraft.client.input.KeyEvent(
                        com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
                return;
            }
        }
    }

    private static String arrivalText(int i) { return "Vulkan HUD arrival " + i + " · 新消息"; }

    private static void message(Minecraft client, String body) {
        client.gui.hud.getChat().addClientSystemMessage(Component.literal(body));
    }

    public static void beginExtract() {
        if (!measuring) return;
        if (extractAt != 0 || extractNs != -1) throw new IllegalStateException("Repeated HUD extraction");
        extractAt = System.nanoTime();
    }

    public static void endExtract() {
        if (extractAt == 0) return;
        extractNs = System.nanoTime() - extractAt;
        extractAt = 0;
    }

    public static void beginGui() {
        if (!measuring) return;
        if (guiAt != 0 || guiNs != -1) throw new IllegalStateException("Repeated native HUD draw");
        guiAt = System.nanoTime();
    }

    public static void endGui() {
        if (guiAt == 0) return;
        guiNs = System.nanoTime() - guiAt;
        guiAt = 0;
    }

    public static void beginRows(Rows witness, ChatHudRenderer.Viewport viewport, int opacity, float visibility,
                                 boolean animate, long now) {
        if (!measuring || guiAt == 0) return;
        if (inRows || rowsNs != -1) throw new IllegalStateException("Repeated production chat HUD paint");
        rows = witness;
        rowNow = now;
        eligiblePose = opacity == 255 && visibility == 1F && viewport != null && !viewport.mirrored()
                && HudTransform.IDENTITY.equals(viewport.transform());
        animated = animate;
        inRows = true;
        rowsAt = System.nanoTime();
    }

    public static void endRows(boolean paintedRows) {
        if (!inRows) return;
        rowsNs = System.nanoTime() - rowsAt;
        painted = paintedRows;
        inRows = false;
    }

    public static void motion(boolean animate, boolean arriving) {
        if (inRows && animate && arriving) animationBegins++;
    }

    public static void reservedDeferred() {
        if (measuring && extractAt != 0) deferredReservations++;
    }

    public static void retain(boolean hit) {
        if (!inRows) return;
        attempts++;
        if (hit) hits++;
    }

    public static void ordinarySubmit() { if (inRows) ordinarySubmits++; }
    public static void checkedSubmit() { if (inRows) checkedSubmits++; }
    public static boolean activeRows() { return inRows; }
    public static void copied() { if (inRows) copies++; }

    public static void endFrame() {
        if (!measuring) return;
        long end = System.nanoTime();
        if (extractAt != 0 || guiAt != 0 || inRows || rowsNs <= 0 || guiNs <= 0 || extractNs <= 0 || !painted) {
            throw new IllegalStateException("Measured frame did not paint the complete production HUD");
        }
        var cfg = AtomChatConfig.get();
        // Eligibility and new-row identity are attested after all timing clocks stop.
        boolean eligible = eligiblePose && !cfg.markdownMode && !cfg.chatHudTimedExit
                && !OverlayUi.extended(OverlayUi.Surface.CHAT) && rows.eligible(rowNow);
        int firstVisible = 0;
        long latency = -1;
        if (arrival > displayed && ArrivalRow.isDrawableNewest(rows.visible(), rowNow, arrivalText(arrival))) {
            firstVisible = displayed = arrival;
            latency = end - arrivalAt;
        }
        long interval = previousFrame == 0 ? -1 : frameAt - previousFrame;
        FRAMES.add(new Frame(frameAt - stageAt, interval, end - frameAt, extractNs, guiNs, rowsNs,
                arrival, firstVisible, latency, painted, animated, animationBegins, eligible,
                deferredReservations, attempts, hits, copies, ordinarySubmits, checkedSubmits));
        previousFrame = frameAt;
        measuring = false;
    }

    private static void finish(Minecraft client) {
        if (arrivalsMissing()) throw new IllegalStateException("Not all genuine new messages reached visible HUD");
        var csv = new StringBuilder("at_ns,interval_ns,game_ns,extract_ns,draw_ns,rows_ns,arrival,first_visible,"
                + "arrival_to_visible_ns,painted,animated,animation_begins,eligible,deferred,attempts,hits,copies,ordinary,checked\n");
        for (Frame f : FRAMES) {
            csv.append(f.at()).append(',').append(f.interval()).append(',').append(f.game()).append(',')
                    .append(f.extract()).append(',').append(f.draw()).append(',').append(f.rows()).append(',')
                    .append(f.arrival()).append(',').append(f.firstVisible()).append(',').append(f.arrivalToVisible()).append(',')
                    .append(f.painted() ? 1 : 0).append(',').append(f.animated() ? 1 : 0).append(',')
                    .append(f.animationBegins()).append(',').append(f.eligible() ? 1 : 0).append(',')
                    .append(f.deferred()).append(',').append(f.attempts()).append(',').append(f.hits()).append(',')
                    .append(f.copies()).append(',')
                    .append(f.ordinary()).append(',').append(f.checked()).append('\n');
        }
        try {
            Files.writeString(Path.of("vulkan-text-hud-frames.csv"), csv);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        System.out.printf("ATOMCHAT_VK_TEXT_HUD_TIMING_COMPLETE enabled=%s arrivals=%d frames=%d%n",
                ENABLED, arrival, FRAMES.size());
        client.stop();
    }

    private static boolean arrivalsMissing() { return arrival != ARRIVALS || displayed != ARRIVALS; }

    /** Read the production row and its real alpha rather than assuming insertion immediately displays it. */
    private static final class ArrivalRow {
        private static final Method CONTENT = method("com.atom.chat.render.ChatHudMotion$Row", "content");
        private static final Method ALPHA = method("com.atom.chat.render.ChatHudMotion$Row", "alpha", long.class);
        private static final Method MEASURED = method("com.atom.chat.render.ChatHudRenderer$Placed", "measured");
        private static final Method MESSAGE = method("com.atom.chat.render.ChatHudRenderer$Measured", "message");

        private static Method method(String type, String name, Class<?>... parameters) {
            try {
                var method = Class.forName(type).getDeclaredMethod(name, parameters);
                method.setAccessible(true);
                return method;
            } catch (ReflectiveOperationException failure) {
                throw new ExceptionInInitializerError(failure);
            }
        }

        static void warmup() { /* Initialize the reflection handles before measured frames. */ }

        static boolean isDrawableNewest(List<?> visible, long now, String expected) {
            if (visible.isEmpty()) return false;
            var row = visible.getFirst();
            try {
                if ((int) ((float) ALPHA.invoke(row, now) * 255F) <= 0) return false;
                var message = (ChatMessage) MESSAGE.invoke(MEASURED.invoke(CONTENT.invoke(row)));
                return expected.equals(message.getContentText());
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Could not attest animated production HUD row", failure);
            }
        }
    }
}
