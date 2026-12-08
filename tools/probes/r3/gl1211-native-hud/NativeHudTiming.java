package atomchatreplay;

import com.atom.chat.api.ui.OverlayUi;
import com.atom.chat.render.ChatHudRenderer;
import com.atom.chat.render.NativeChatHud;
import com.atom.chat.ui.HudTransform;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import org.lwjgl.opengl.GL11C;

/** Same production HUD workload in both JVMs. Frame records are written after timing. */
public final class NativeHudTiming {
    public interface RowWitness {
        boolean settledText(long now);
    }

    private static final long SECOND = 1_000_000_000L;
    private static final long WARMUP = 2 * SECOND;
    private static final long DURATION = 10 * SECOND;
    private static final int ARRIVALS = 7;
    private static final int WIDTH = Integer.getInteger("atomchat.nativeHud.width", 0);
    private static final int HEIGHT = Integer.getInteger("atomchat.nativeHud.height", 0);
    private static final boolean ENABLED = Boolean.getBoolean(NativeChatHud.PROPERTY);
    private static final boolean GPU_INK = Boolean.getBoolean("atomchat.experimental.nativeChatHudGpuInk");
    private static final List<Frame> FRAMES = new ArrayList<>(4000);
    private static long worldReady, seededAt, stageStart, lastArrival, previousFrame;
    private static boolean done, measuring, inHud, inRows, watchingRows, painted, visiblePose, animation;
    private static long frameStart, hudStart, rowsStart, hudNanos, rowsNanos, rowNow;
    private static int arrivals, animatedEntry, checks, supported, preparations, hits, rowSkija, hudSkija;
    private static int gpuWritten, gpuReused, gpuSubmits, readPixels, totalReadPixels;
    private static RowWitness witness;

    private record Frame(long at, long arrivalAge, long interval, long game, long hud, long rows,
                         int arrival, int animatedEntry, boolean animation, boolean painted, boolean opportunity,
                         int checks, int supported, int preparations, int hits, int rowSkija, int hudSkija,
                         int gpuWritten, int gpuReused, int gpuSubmits, int readPixels) {}

    private NativeHudTiming() {}

    public static void beginFrame(class_310 client) {
        measuring = false;
        if (done || client.field_1687 == null || client.field_1724 == null
                || client.method_18506() != null || client.field_1755 != null) return;
        long now = System.nanoTime();
        if (worldReady == 0) worldReady = now;
        if (now - worldReady < 3 * SECOND) return;
        if (seededAt == 0) {
            if (client.method_1522().field_1482 != WIDTH || client.method_1522().field_1481 != HEIGHT) {
                throw new IllegalStateException("Unexpected physical framebuffer");
            }
            System.out.printf("ATOMCHAT_NATIVE_HUD_DEVICE vendor=%s renderer=%s version=%s size=%dx%d%n",
                    GL11C.glGetString(GL11C.GL_VENDOR), GL11C.glGetString(GL11C.GL_RENDERER),
                    GL11C.glGetString(GL11C.GL_VERSION), WIDTH, HEIGHT);
            for (int i = 0; i < 5; i++) message(client, "HUD baseline row " + i + " · 原生文字");
            seededAt = now;
            return;
        }
        if (now - seededAt < WARMUP) return;
        if (stageStart == 0) stageStart = now;
        long elapsed = now - stageStart;
        if (elapsed >= DURATION) {
            done = true;
            finish(client);
            return;
        }
        if (arrivals < ARRIVALS && elapsed >= (arrivals + 1L) * SECOND) {
            arrivals++;
            message(client, "HUD live arrival " + arrivals + " · 中文与 English");
            lastArrival = System.nanoTime();
        }
        witness = null;
        painted = visiblePose = animation = inHud = inRows = false;
        hudNanos = rowsNanos = -1;
        animatedEntry = checks = supported = preparations = hits = rowSkija = hudSkija = 0;
        gpuWritten = gpuReused = gpuSubmits = readPixels = 0;
        measuring = true;
        frameStart = System.nanoTime();
    }

    private static void message(class_310 client, String text) {
        client.field_1705.method_1743().method_1812(class_2561.method_43470(text));
    }

    public static void beginHud() {
        if (!measuring) return;
        inHud = true;
        hudStart = System.nanoTime();
    }

    public static void endHud() {
        if (!inHud) return;
        hudNanos = System.nanoTime() - hudStart;
        inHud = false;
    }

    public static void beginRows(RowWitness rowWitness, ChatHudRenderer.Viewport viewport,
                                 int opacity, float visibility, boolean animate, long now) {
        watchingRows = seededAt != 0;
        if (!inHud) return;
        inRows = true;
        witness = rowWitness;
        rowNow = now;
        animation = animate;
        visiblePose = opacity == 255 && visibility == 1F && viewport != null && !viewport.mirrored()
                && HudTransform.IDENTITY.equals(viewport.transform());
        rowsStart = System.nanoTime();
    }

    public static void endRows(boolean rendered) {
        watchingRows = false;
        if (!inRows) return;
        rowsNanos = System.nanoTime() - rowsStart;
        painted = rendered;
        inRows = false;
    }

    public static void rowMotion(boolean animate, boolean arriving) {
        if (inRows && animate && arriving) animatedEntry++;
    }

    public static void supported(boolean valid) {
        if (inRows) {
            checks++;
            if (valid) supported++;
        }
    }

    public static void prepare() { if (inRows) preparations++; }

    public static void presented(boolean success) { if (inRows && success) hits++; }

    public static void gpuInk(int written, int reused, int submits) {
        if (!inRows) return;
        gpuWritten += written;
        gpuReused += reused;
        gpuSubmits += submits;
    }

    public static void imageReadPixels() {
        if (watchingRows) totalReadPixels++;
        if (inRows) readPixels++;
    }

    public static void skijaPass() {
        if (inHud) hudSkija++;
        if (inRows) rowSkija++;
    }

    public static void endFrame() {
        if (!measuring) return;
        long gameNanos = System.nanoTime() - frameStart;
        if (inHud || inRows) throw new IllegalStateException("Incomplete measured HUD scope");
        // This witness deliberately runs after the timing clocks stop and is identical in both arms.
        boolean opportunity = painted && visiblePose && witness != null && witness.settledText(rowNow)
                && !OverlayUi.extended(OverlayUi.Surface.CHAT);
        long interval = previousFrame == 0 ? -1 : frameStart - previousFrame;
        long arrivalAge = lastArrival == 0 ? -1 : frameStart - lastArrival;
        FRAMES.add(new Frame(frameStart - stageStart, arrivalAge, interval, gameNanos, hudNanos, rowsNanos, arrivals,
                animatedEntry, animation, painted, opportunity, checks, supported, preparations, hits, rowSkija, hudSkija,
                gpuWritten, gpuReused, gpuSubmits, readPixels));
        previousFrame = frameStart;
    }

    private static void finish(class_310 client) {
        var csv = new StringBuilder("at_ns,arrival_age_ns,interval_ns,game_ns,hud_ns,rows_ns,arrival,animated_entry,"
                + "animation,painted,opportunity,checks,supported,preparations,hits,row_skija,hud_skija,"
                + "gpu_written,gpu_reused,gpu_submits,read_pixels\n");
        for (Frame frame : FRAMES) {
            csv.append(frame.at()).append(',').append(frame.arrivalAge()).append(',').append(frame.interval())
                    .append(',').append(frame.game()).append(',').append(frame.hud()).append(',').append(frame.rows())
                    .append(',').append(frame.arrival()).append(',').append(frame.animatedEntry())
                    .append(',').append(frame.animation() ? 1 : 0).append(',').append(frame.painted() ? 1 : 0)
                    .append(',').append(frame.opportunity() ? 1 : 0).append(',').append(frame.checks())
                    .append(',').append(frame.supported()).append(',').append(frame.preparations()).append(',').append(frame.hits())
                    .append(',').append(frame.rowSkija()).append(',').append(frame.hudSkija())
                    .append(',').append(frame.gpuWritten()).append(',').append(frame.gpuReused())
                    .append(',').append(frame.gpuSubmits()).append(',').append(frame.readPixels()).append('\n');
        }
        try {
            Files.writeString(Path.of("native-hud-frames.csv"), csv);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
        System.out.printf("ATOMCHAT_NATIVE_HUD_TIMING_GPU gpu=%s read_pixels=%d%n", GPU_INK, totalReadPixels);
        System.out.printf("ATOMCHAT_NATIVE_HUD_TIMING_COMPLETE native=%s arrivals=%d frames=%d%n",
                ENABLED, arrivals, FRAMES.size());
        client.method_1592();
    }
}
