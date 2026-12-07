package atomchatprobe;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.class_310;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.opengl.GL30C.*;

/** Reads all four native channels from the existing main color attachment. */
final class ReplayGlPixels {
    private static final int[] PACK_FIELDS = {
            GL_PACK_ALIGNMENT, GL_PACK_ROW_LENGTH, GL_PACK_SKIP_ROWS, GL_PACK_SKIP_PIXELS
    };

    private ReplayGlPixels() {}

    static void capture(class_310 client, String scene, String mode) throws IOException {
        var target = client.method_1522();
        int width = target.field_1482;
        int height = target.field_1481;
        var bytes = new byte[Math.multiplyExact(Math.multiplyExact(width, height), 4)];
        var pixels = MemoryUtil.memAlloc(bytes.length);
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int pack = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
        int[] values = new int[PACK_FIELDS.length];
        for (int i = 0; i < values.length; i++) values[i] = glGetInteger(PACK_FIELDS[i]);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, target.field_1476);
        int readBuffer = glGetInteger(GL_READ_BUFFER);
        try {
            if (glCheckFramebufferStatus(GL_READ_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("The replay main color attachment is incomplete");
            }
            glReadBuffer(GL_COLOR_ATTACHMENT0);
            glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
            for (int field : PACK_FIELDS) glPixelStorei(field, field == GL_PACK_ALIGNMENT ? 1 : 0);
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            pixels.get(bytes);
        } finally {
            glReadBuffer(readBuffer);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
            glBindBuffer(GL_PIXEL_PACK_BUFFER, pack);
            for (int i = 0; i < values.length; i++) glPixelStorei(PACK_FIELDS[i], values[i]);
            MemoryUtil.memFree(pixels);
        }
        var directory = Path.of("probe-rgba");
        Files.createDirectories(directory);
        Files.write(directory.resolve(scene + "-" + mode + ".rgba"), bytes);
        System.out.printf("ATOMCHAT_GL_PIXEL_CAPTURE scene=%s mode=%s size=%dx%d%n", scene, mode, width, height);
    }
}
