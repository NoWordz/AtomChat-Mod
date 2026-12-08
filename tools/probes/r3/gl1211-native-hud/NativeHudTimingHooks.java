package atomchatreplay.mixin;

import atomchatreplay.NativeHudTiming;
import com.atom.chat.render.ChatHudRenderer;
import com.atom.chat.render.NativeChatHud;
import com.atom.chat.render.SkiaGraphics;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.class_310;
import net.minecraft.class_329;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

public final class NativeHudTimingHooks {
    private NativeHudTimingHooks() {}

    @Mixin(value = class_310.class, remap = false)
    public static class Driver {
        @Inject(method = "method_1523(Z)V", at = @At("HEAD"))
        private void begin(CallbackInfo ci) { NativeHudTiming.beginFrame((class_310) (Object) this); }

        @Inject(method = "method_1523(Z)V", at = @At("RETURN"))
        private void end(CallbackInfo ci) { NativeHudTiming.endFrame(); }
    }

    @Mixin(value = class_329.class, remap = false)
    public static class Hud {
        @Inject(method = "method_1753(Lnet/minecraft/class_332;Lnet/minecraft/class_9779;)V", at = @At("HEAD"))
        private void begin(CallbackInfo ci) { NativeHudTiming.beginHud(); }

        @Inject(method = "method_1753(Lnet/minecraft/class_332;Lnet/minecraft/class_9779;)V", at = @At("RETURN"))
        private void end(CallbackInfo ci) { NativeHudTiming.endHud(); }
    }

    @Mixin(value = ChatHudRenderer.class, remap = false)
    public abstract static class Rows implements NativeHudTiming.RowWitness {
        @Shadow private boolean panelFrame;
        @Shadow private boolean departingRows;
        @Shadow private boolean paintingStarted;

        @Invoker("onlySettledText")
        public abstract boolean callOnlySettledText(long now);

        @Override
        public boolean settledText(long now) {
            return !panelFrame && !departingRows && callOnlySettledText(now);
        }

        @Inject(method = "render", at = @At("HEAD"))
        private void begin(ChatHudRenderer.Viewport viewport, UUID self, String name, String unknown, String label,
                           int framebuffer, Runnable flush, Consumer<SkiaGraphics> icons, int limit, int opacity,
                           float visibility, boolean animate, long now, CallbackInfoReturnable<Boolean> ci) {
            NativeHudTiming.beginRows(this, viewport, opacity, visibility, animate, now);
        }

        @Inject(method = "render", at = @At("RETURN"))
        private void end(CallbackInfoReturnable<Boolean> ci) {
            NativeHudTiming.endRows(paintingStarted && ci.getReturnValue());
        }
    }

    @Mixin(targets = "com.atom.chat.render.ChatHudMotion", remap = false)
    public static class Motion {
        @Inject(method = "begin(JZZ)V", at = @At("HEAD"))
        private void begin(long now, boolean animate, boolean arriving, CallbackInfo ci) {
            NativeHudTiming.rowMotion(animate, arriving);
        }
    }

    @Mixin(value = NativeChatHud.class, remap = false)
    public static class Native {
        @Inject(method = "supports", at = @At("RETURN"))
        private static void supported(CallbackInfoReturnable<Boolean> ci) {
            NativeHudTiming.supported(ci.getReturnValue());
        }

        @Inject(method = "prepare", at = @At("HEAD"))
        private void prepare(CallbackInfo ci) { NativeHudTiming.prepare(); }

        @Inject(method = "present", at = @At("RETURN"))
        private void present(CallbackInfoReturnable<Boolean> ci) {
            NativeHudTiming.presented(ci.getReturnValue());
        }
    }

    @Mixin(targets = "io.github.humbleui.skija.Image", remap = false)
    public static class ReadPixels {
        @Inject(method = {"readPixels(Lio/github/humbleui/skija/DirectContext;Lio/github/humbleui/skija/Bitmap;IIZ)Z",
                "readPixels(Lio/github/humbleui/skija/Pixmap;IIZ)Z"}, at = @At("HEAD"), require = 2)
        private void readPixels(CallbackInfoReturnable<Boolean> ci) {
            NativeHudTiming.imageReadPixels();
        }
    }

    @Mixin(targets = "com.atom.lib.client.render.SkijaRenderBridge", remap = false)
    public static class Skija {
        @Inject(method = "drawFrame(Lcom/atom/lib/client/render/FramebufferTarget;Lcom/atom/lib/client/render/BorrowedFramePainter;ZZ)V",
                at = @At("HEAD"))
        private void count(CallbackInfo ci) { NativeHudTiming.skijaPass(); }
    }
}
