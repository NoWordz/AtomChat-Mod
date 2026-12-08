package atomchatreplay.mixin;

import atomchatreplay.RetainedInkPixels;
import com.atom.chat.render.FrameTail;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vulkan.VulkanCommandEncoder;
import io.github.humbleui.skija.DirectContext;
import io.github.humbleui.skija.Surface;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

public final class RetainedInkHooks {
    private RetainedInkHooks() {}

    @Mixin(value = Minecraft.class, remap = false)
    public static class Driver {
        @Inject(method = "runTick", at = @At("HEAD"))
        private void route(boolean ticking, CallbackInfo ci) {
            RetainedInkPixels.tick((Minecraft) (Object) this);
        }
    }

    @Mixin(value = FrameTail.class, remap = false)
    public static class Tail {
        @Inject(method = "paintLayer", at = @At("HEAD"))
        private static void before(GpuTextureView view, CallbackInfoReturnable<Boolean> ci) {
            RetainedInkPixels.beforeLayer(view);
        }

        @Inject(method = "paintLayer", at = @At("RETURN"))
        private static void after(GpuTextureView view, CallbackInfoReturnable<Boolean> ci) {
            RetainedInkPixels.afterLayer(view, ci.getReturnValue());
        }
    }

    @Mixin(value = DirectContext.class, remap = false)
    public static class Skija {
        @Inject(method = "flushAndSubmit(Lio/github/humbleui/skija/Surface;Z)Lio/github/humbleui/skija/DirectContext;",
                at = @At("RETURN"))
        private void surface(Surface surface, boolean sync, CallbackInfoReturnable<DirectContext> ci) {
            RetainedInkPixels.surfaceSubmitted();
        }

        @Inject(method = "submit(Z)Z", at = @At("RETURN"))
        private void submitted(boolean sync, CallbackInfoReturnable<Boolean> ci) {
            if (ci.getReturnValue()) RetainedInkPixels.checkedSubmitted();
        }
    }

    @Mixin(targets = "com.atom.lib.client.render.VulkanGuiBackend", remap = false)
    public static class Backend {
        @Inject(method = "transition", at = @At("RETURN"))
        private void transition(GpuTexture texture, int layout, int access, int stage, boolean acquire, CallbackInfo ci) {
            RetainedInkPixels.transition(texture, acquire);
        }
    }

    @Mixin(value = VulkanCommandEncoder.class, remap = false)
    public static class Encoder {
        @Inject(method = "copyTextureToTexture", at = @At("RETURN"))
        private void copy(GpuTexture source, GpuTexture destination, int mip, int dx, int dy,
                          int sx, int sy, int width, int height, CallbackInfo ci) {
            RetainedInkPixels.copied(source, width, height);
        }
    }

    @Mixin(value = GuiRenderer.class, remap = false)
    public static class Gui {
        @Inject(method = "draw()V", at = @At("RETURN"))
        private void after(CallbackInfo ci) {
            RetainedInkPixels.afterGui();
        }
    }
}
