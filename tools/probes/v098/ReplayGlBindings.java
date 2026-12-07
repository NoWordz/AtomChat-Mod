package bench;

import com.atom.chat.render.PanelBlurRenderer;
import java.util.Arrays;
import net.minecraft.class_310;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import static org.lwjgl.opengl.GL30C.*;

@Mixin(value = PanelBlurRenderer.class, remap = false)
public final class ReplayGlBindings {
    @Unique private static boolean replayChecked;
    @Unique private static int replaySentinel;
    @Unique private static int replayRead;
    @Unique private static int replayDraw;
    @Unique private static int[] replayViewport;

    @Inject(method = "render(Lorg/joml/Matrix4f;FFFFFFFLjava/util/List;)Z", at = @At("HEAD"))
    private static void atomchatReplaySeparateRead(CallbackInfoReturnable<Boolean> callback) {
        if (replayChecked) return;
        replayRead = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        replayDraw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        replayViewport = new int[4];
        glGetIntegerv(GL_VIEWPORT, replayViewport);
        replaySentinel = glGenFramebuffers();
        glBindFramebuffer(GL_READ_FRAMEBUFFER, replaySentinel);
    }

    @Inject(method = "render(Lorg/joml/Matrix4f;FFFFFFFLjava/util/List;)Z", at = @At("RETURN"))
    private static void atomchatReplayCheckRead(CallbackInfoReturnable<Boolean> callback) {
        if (replaySentinel == 0) return;
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        glGetIntegerv(GL_VIEWPORT, viewport);
        int expectedRead = replaySentinel;
        glBindFramebuffer(GL_READ_FRAMEBUFFER, replayRead);
        glDeleteFramebuffers(replaySentinel);
        replaySentinel = 0;
        if (!callback.getReturnValue()) return;
        replayChecked = true;
        if (read != expectedRead || draw != replayDraw || !Arrays.equals(viewport, replayViewport)) {
            System.out.printf("ATOMCHAT_GL_BINDINGS_MISMATCH read=%d expectedRead=%d draw=%d expectedDraw=%d%n",
                    read, expectedRead, draw, replayDraw);
        } else {
            System.out.println("ATOMCHAT_GL_BINDINGS_RESTORED");
        }
        class_310.method_1551().method_1592();
    }
}
