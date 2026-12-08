package atomchatreplay.mixin;

import atomchatreplay.NativeHudPixels;
import com.atom.chat.render.ChatHudRenderer;
import com.atom.chat.render.NativeChatHud;
import com.atom.chat.render.SkiaGraphics;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.class_310;
import net.minecraft.class_329;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

public final class NativeHudHooks {
    private NativeHudHooks() {}

    @Mixin(value = class_310.class, remap = false)
    public static class Driver {
        @Inject(method = "method_1523(Z)V", at = @At("HEAD"))
        private void arm(CallbackInfo ci) {
            NativeHudPixels.tick((class_310) (Object) this);
        }
    }

    @Mixin(value = class_329.class, remap = false)
    public static class Hud {
        @Inject(method = "method_1753(Lnet/minecraft/class_332;Lnet/minecraft/class_9779;)V", at = @At("HEAD"))
        private void begin(CallbackInfo ci) { NativeHudPixels.beginHud(); }

        @Inject(method = "method_1753(Lnet/minecraft/class_332;Lnet/minecraft/class_9779;)V", at = @At("RETURN"))
        private void end(CallbackInfo ci) { NativeHudPixels.endHud(); }
    }

    @Mixin(value = ChatHudRenderer.class, remap = false)
    public static class Rows {
        @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, index = 1)
        private ChatHudRenderer.Viewport viewport(ChatHudRenderer.Viewport viewport) {
            return NativeHudPixels.viewport(viewport);
        }

        @Inject(method = "render", at = @At("HEAD"))
        private void begin(ChatHudRenderer.Viewport viewport, UUID self, String name, String unknown, String label,
                           int framebuffer, Runnable flush, Consumer<SkiaGraphics> icons, int limit, int opacity,
                           float visibility, boolean animate, long now, CallbackInfoReturnable<Boolean> ci) {
            NativeHudPixels.beforeRows(framebuffer, flush, opacity, visibility);
        }

        @Inject(method = "render", at = @At("RETURN"))
        private void end(CallbackInfoReturnable<Boolean> ci) {
            NativeHudPixels.afterRows(ci.getReturnValue());
        }
    }

    @Mixin(value = NativeChatHud.class, remap = false)
    public static class Native {
        @Inject(method = "supports", at = @At("RETURN"))
        private static void supported(CallbackInfoReturnable<Boolean> ci) {
            NativeHudPixels.nativeSupport(ci.getReturnValue());
        }

        @Inject(method = "prepare", at = @At("RETURN"))
        private void prepare(CallbackInfo ci) {
            NativeHudPixels.nativePrepared(this);
        }

        @Inject(method = "present", at = @At("RETURN"))
        private void present(CallbackInfoReturnable<Boolean> ci) {
            NativeHudPixels.nativePresent(ci.getReturnValue());
        }

        @Inject(method = "publishGpuInk", at = @At("RETURN"), require = 0)
        private void publishGpuInk(CallbackInfoReturnable<Object> ci) {
            NativeHudPixels.nativeGpuPublication(ci.getReturnValue());
        }
    }

    @Mixin(targets = "io.github.humbleui.skija.Image", remap = false)
    public static class ReadPixels {
        @Inject(method = {"readPixels(Lio/github/humbleui/skija/DirectContext;Lio/github/humbleui/skija/Bitmap;IIZ)Z",
                "readPixels(Lio/github/humbleui/skija/Pixmap;IIZ)Z"}, at = @At("HEAD"), require = 2)
        private void readPixels(CallbackInfoReturnable<Boolean> ci) {
            NativeHudPixels.imageReadPixels();
        }
    }

    @Mixin(targets = "com.atom.lib.client.render.SkijaRenderBridge", remap = false)
    public static class Skija {
        @Inject(method = "drawFrame(Lcom/atom/lib/client/render/FramebufferTarget;Lcom/atom/lib/client/render/BorrowedFramePainter;ZZ)V",
                at = @At("HEAD"))
        private void count(CallbackInfo ci) { NativeHudPixels.skijaPass(); }
    }
}
