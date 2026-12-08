package atomchatreplay;

import com.atom.chat.render.ChatHudRenderer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.class_2561;
import net.minecraft.class_276;
import net.minecraft.class_310;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.opengl.GL30C.*;

/** Correctness-only capture around production ChatHudRenderer and the complete InGameHud. */
public final class NativeHudPixels {
    private static final String SWITCH = "atomchat.experimental.nativeChatHud";
    private static final boolean GPU_INK = Boolean.getBoolean("atomchat.experimental.nativeChatHudGpuInk");
    private static final int WIDTH = Integer.getInteger("atomchat.nativeHud.width", 0);
    private static final int HEIGHT = Integer.getInteger("atomchat.nativeHud.height", 0);
    private static final int[] ALPHAS = {0, 1, 63, 127, 254, 255};
    private static final int[] PACK = {GL_PACK_ALIGNMENT, GL_PACK_ROW_LENGTH, GL_PACK_SKIP_ROWS, GL_PACK_SKIP_PIXELS};
    private static final int[] UNPACK = {GL_UNPACK_ALIGNMENT, GL_UNPACK_ROW_LENGTH, GL_UNPACK_SKIP_ROWS, GL_UNPACK_SKIP_PIXELS};
    private record Stage(String label, boolean nativeRoute, int settles, boolean repaint, int passes) {}
    private static final java.util.List<Stage> STAGES = stages();

    private static java.util.List<Stage> stages() {
        var stages = new java.util.ArrayList<>(java.util.List.of(
                new Stage("steady-a1", false, 20, false, 1),
                new Stage("steady-b", true, 8, false, 0),
                new Stage("steady-a2", false, 2, false, 1)));
        if (GPU_INK) {
            stages.add(new Stage("reposition-publish-b", true, 0, false, 1));
            stages.add(new Stage("reposition-warm-b", true, 2, false, 0));
            stages.add(new Stage("reposition-a", false, 0, false, 1));
        }
        stages.add(new Stage("repaint-first-b", true, 0, true, 1));
        if (GPU_INK) stages.add(new Stage("repaint-publish-b", true, 0, false, 1));
        stages.add(new Stage("repaint-warm-b", true, 8, false, 0));
        stages.add(new Stage("repaint-a", false, 2, false, 1));
        return java.util.List.copyOf(stages);
    }
    private static class_310 client;
    private static long worldReady;
    private static int next, waited, rowPasses, hudPasses, supported, prepared, presented;
    private static int readPixels, totalReadPixels, written, reused, submits;
    private static boolean seeded, configured, armed, inHud, inRows, watchingRows, capturedRows, done;

    private NativeHudPixels() {}

    public static void tick(class_310 current) {
        if (done || current.field_1687 == null || current.field_1724 == null
                || current.method_18506() != null || current.field_1755 != null) return;
        client = current;
        if (worldReady == 0) worldReady = System.nanoTime();
        if (System.nanoTime() - worldReady < 3_000_000_000L) return;
        if (!seeded) {
            for (int line = 0; line < 5; line++) message("Stable HUD raw row " + line + " / 中文");
            seeded = true;
        }
        if (next == STAGES.size()) {
            done = true;
            System.clearProperty(SWITCH);
            System.out.printf("ATOMCHAT_NATIVE_HUD_GPU_TOTAL gpu=%s read_pixels=%d%n", GPU_INK, totalReadPixels);
            System.out.println("ATOMCHAT_NATIVE_CHAT_HUD_PIXELS_COMPLETE");
            current.method_1592();
            return;
        }
        var stage = STAGES.get(next);
        if (!configured) {
            if (stage.repaint()) message("Invalidation fixture: a new pure text row");
            System.setProperty(SWITCH, Boolean.toString(stage.nativeRoute()));
            configured = true;
            waited = 0;
        }
        if (waited++ < stage.settles()) return;
        if (armed || inHud || inRows) throw new IllegalStateException("The preceding production HUD did not complete");
        armed = true;
    }

    private static void message(String text) {
        client.field_1705.method_1743().method_1812(class_2561.method_43470(text));
    }

    public static ChatHudRenderer.Viewport viewport(ChatHudRenderer.Viewport viewport) {
        if (!GPU_INK || viewport == null || !configured || next >= STAGES.size()
                || !STAGES.get(next).label().startsWith("reposition-")) return viewport;
        // One physical pixel changes the destination without changing the raster's subpixel phase.
        return new ChatHudRenderer.Viewport(viewport.x() + 1F / viewport.density(), viewport.bottom(),
                viewport.width(), viewport.height(), viewport.density(), viewport.guiPerUnit(),
                viewport.transform(), viewport.mirrored());
    }

    public static void beginHud() {
        if (!armed) return;
        inHud = true;
        hudPasses = rowPasses = 0;
        supported = prepared = presented = -1;
        readPixels = written = reused = submits = 0;
        capturedRows = false;
    }

    public static void beforeRows(int framebuffer, Runnable flush, int opacity, float visibility) {
        watchingRows = seeded;
        if (!inHud) return;
        if (inRows || capturedRows || opacity != 255 || visibility != 1F) {
            throw new IllegalStateException("Unexpected routed HUD row visibility or duplicate render");
        }
        var target = target();
        if (framebuffer != target.field_1476) throw new IllegalStateException("Rows do not target the primary framebuffer");
        flush.run();
        seed(target);
        write(target, "host");
        inRows = true;
    }

    public static void afterRows(boolean painted) {
        watchingRows = false;
        if (!inRows) return;
        inRows = false;
        if (!painted) throw new IllegalStateException("The rendered rows did not use AtomChat");
        write(target(), "layer");
        capturedRows = true;
    }

    public static void skijaPass() {
        if (inHud) hudPasses++;
        if (inRows) rowPasses++;
    }

    public static void nativeSupport(boolean result) {
        if (inRows) supported = result ? 1 : 0;
    }

    public static void nativePrepared(Object renderer) {
        if (!inRows) return;
        try {
            var field = renderer.getClass().getDeclaredField("packet");
            field.setAccessible(true);
            prepared = field.get(renderer) == null ? 0 : 1;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Could not attest native HUD preparation", error);
        }
    }

    public static void nativePresent(boolean result) {
        if (inRows) presented = result ? 1 : 0;
    }

    public static void imageReadPixels() {
        if (watchingRows) totalReadPixels++;
        if (inRows) readPixels++;
    }

    public static void nativeGpuPublication(Object counts) {
        if (!inRows || counts == null) return;
        try {
            written += (int) counts.getClass().getMethod("written").invoke(counts);
            reused += (int) counts.getClass().getMethod("reused").invoke(counts);
            try {
                submits += (int) counts.getClass().getMethod("submits").invoke(counts);
            } catch (NoSuchMethodException perRowPrototype) {
                // Older exact-pixel receipts used independently flushed row targets.
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not attest GPU ink publication", failure);
        }
    }

    public static void endHud() {
        if (!inHud) return;
        var stage = STAGES.get(next);
        if (!capturedRows || inRows) throw new IllegalStateException("No production chat rows for " + stage.label());
        write(target(), "final");
        System.out.printf("ATOMCHAT_NATIVE_CHAT_HUD stage=%s rows=%d hud=%d expected=%d%n",
                stage.label(), rowPasses, hudPasses, stage.passes());
        System.out.printf("ATOMCHAT_NATIVE_HUD_TRACE stage=%s supported=%d prepared=%d presented=%d%n",
                stage.label(), supported, prepared, presented);
        System.out.printf("ATOMCHAT_NATIVE_HUD_GPU stage=%s written=%d reused=%d submits=%d read_pixels=%d%n",
                stage.label(), written, reused, submits, readPixels);
        inHud = armed = configured = false;
        next++;
    }

    private static class_276 target() {
        var target = client.method_1522();
        if (target.field_1482 != WIDTH || target.field_1481 != HEIGHT || WIDTH <= 0 || HEIGHT <= 0) {
            throw new IllegalStateException("Unexpected physical framebuffer " + target.field_1482 + "x" + target.field_1481);
        }
        return target;
    }

    private static void seed(class_276 target) {
        int oldTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
        int unpackBuffer = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        int[] store = readStore(UNPACK);
        var pixels = MemoryUtil.memAlloc(WIDTH * HEIGHT * 4);
        try {
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    pixels.put((byte) (17 + (37 * x + 19 * y) % 239));
                    pixels.put((byte) (11 + (5 * x + 103 * y) % 245));
                    pixels.put((byte) (29 + (71 * x + 53 * y) % 227));
                    pixels.put((byte) ALPHAS[(x + 3 * y) % ALPHAS.length]);
                }
            }
            pixels.flip();
            glBindTexture(GL_TEXTURE_2D, target.method_30277());
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            pixelStore(UNPACK, new int[] {1, 0, 0, 0});
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, WIDTH, HEIGHT, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        } finally {
            pixelStore(UNPACK, store);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
            glBindTexture(GL_TEXTURE_2D, oldTexture);
            MemoryUtil.memFree(pixels);
        }
    }

    private static void write(class_276 target, String plane) {
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int packBuffer = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
        int[] store = readStore(PACK);
        var pixels = MemoryUtil.memAlloc(WIDTH * HEIGHT * 4);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, target.field_1476);
        int oldReadBuffer = glGetInteger(GL_READ_BUFFER);
        try {
            glReadBuffer(GL_COLOR_ATTACHMENT0);
            glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
            pixelStore(PACK, new int[] {1, 0, 0, 0});
            glReadPixels(0, 0, WIDTH, HEIGHT, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            var data = new byte[pixels.remaining()];
            pixels.get(data);
            var dir = Files.createDirectories(Path.of("native-hud-rgba", STAGES.get(next).label()));
            Files.write(dir.resolve(plane + ".rgba"), data);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        } finally {
            glReadBuffer(oldReadBuffer);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
            pixelStore(PACK, store);
            glBindBuffer(GL_PIXEL_PACK_BUFFER, packBuffer);
            MemoryUtil.memFree(pixels);
        }
    }

    private static int[] readStore(int[] fields) {
        var values = new int[fields.length];
        for (int i = 0; i < fields.length; i++) values[i] = glGetInteger(fields[i]);
        return values;
    }

    private static void pixelStore(int[] fields, int[] values) {
        for (int i = 0; i < fields.length; i++) glPixelStorei(fields[i], values[i]);
    }
}
