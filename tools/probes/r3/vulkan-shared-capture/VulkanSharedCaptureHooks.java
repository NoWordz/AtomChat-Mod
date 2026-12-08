package atomchatreplay.mixin;

import atomchatreplay.VulkanSharedCapturePixels;
import com.atom.chat.render.FrameTail;
import com.atom.chat.ui.HeaderChrome;
import com.atom.lib.client.render.BorrowedFramePainter;
import com.atom.lib.client.render.GuiTextureLayer;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vulkan.VulkanCommandEncoder;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.DirectContext;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.skija.SurfaceOrigin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.screen.AtomChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

public final class VulkanSharedCaptureHooks {
    private VulkanSharedCaptureHooks() {}

    @Mixin(value = Minecraft.class, remap = false)
    public static class Driver {
        @Inject(method = "runTick", at = @At("HEAD"))
        private void vkProbeTick(boolean ticking, CallbackInfo ci) {
            VulkanSharedCapturePixels.tick((Minecraft) (Object) this);
        }
    }

    @Mixin(value = HeaderChrome.class, remap = false)
    public static class Clock {
        @Inject(method = "clockAt", at = @At("HEAD"), cancellable = true)
        private void vkProbeClock(long now, CallbackInfoReturnable<String> ci) {
            ci.setReturnValue("17:05");
        }
    }

    @Mixin(value = AtomChatScreen.class, remap = false)
    public static class Panel {
        @Inject(method = "extractRenderState", at = @At("HEAD"))
        private void vkProbeBeforeExtract(GuiGraphicsExtractor gui, int x, int y, float dt, CallbackInfo ci) {
            VulkanSharedCapturePixels.beforeExtract((AtomChatScreen) (Object) this);
        }

        @Inject(method = "extractRenderState", at = @At("RETURN"))
        private void vkProbeAfterExtract(GuiGraphicsExtractor gui, int x, int y, float dt, CallbackInfo ci) {
            VulkanSharedCapturePixels.afterExtract((AtomChatScreen) (Object) this);
        }
    }

    @Mixin(value = FrameTail.class, remap = false)
    public static class Tail {
        @Inject(method = "drawSkija", at = @At("HEAD"))
        private static void vkProbeBeforeInk(BorrowedFramePainter painter, CallbackInfo ci) {
            VulkanSharedCapturePixels.beforeInk();
        }

        @Inject(method = "paintLayer", at = @At("HEAD"))
        private static void vkProbeBeforeLayer(GpuTextureView view, CallbackInfoReturnable<Boolean> ci) {
            VulkanSharedCapturePixels.beforeLayer(view);
        }

        @Inject(method = "paintLayer", at = @At("RETURN"))
        private static void vkProbeAfterLayer(GpuTextureView view, CallbackInfoReturnable<Boolean> ci) {
            VulkanSharedCapturePixels.afterLayer(view, ci.getReturnValue());
        }
    }

    @Mixin(value = GuiRenderer.class, remap = false)
    public static class Gui {
        @Inject(method = "draw()V", at = @At("RETURN"))
        private void vkProbeReadAfterVanilla(CallbackInfo ci) {
            VulkanSharedCapturePixels.afterGui();
        }
    }

    @Mixin(value = GuiTextureLayer.class, remap = false)
    public static class Layer {
        @Inject(method = "drawVulkanBackdrop", at = @At("HEAD"))
        private void vkProbeBlurBegin(CallbackInfo ci) {
            VulkanSharedCapturePixels.phase((GuiTextureLayer) (Object) this, "blur");
        }

        @Inject(method = "drawVulkanBackdrop", at = @At("RETURN"))
        private void vkProbeBlurEnd(CallbackInfo ci) {
            VulkanSharedCapturePixels.phase((GuiTextureLayer) (Object) this, null);
        }

        @Inject(method = "draw", at = @At("HEAD"))
        private void vkProbeInkBegin(BorrowedFramePainter painter, CallbackInfo ci) {
            VulkanSharedCapturePixels.phase((GuiTextureLayer) (Object) this, "ink");
        }

        @Inject(method = "drawVulkanBackdropFromMain", at = @At("HEAD"), require = 0)
        private void vkProbeBorrowedBlurBegin(CallbackInfoReturnable<Boolean> ci) {
            VulkanSharedCapturePixels.phase((GuiTextureLayer) (Object) this, "blur");
        }

        @Inject(method = "drawVulkanBackdropFromMain", at = @At("RETURN"), require = 0)
        private void vkProbeBorrowedBlurEnd(CallbackInfoReturnable<Boolean> ci) {
            VulkanSharedCapturePixels.phase((GuiTextureLayer) (Object) this, null);
        }

        @Inject(method = "draw", at = @At("RETURN"))
        private void vkProbeInkEnd(CallbackInfo ci) {
            VulkanSharedCapturePixels.phase((GuiTextureLayer) (Object) this, null);
        }

        @Inject(method = "paintWithVulkanBatch", at = @At("HEAD"), require = 0)
        private void vkProbeBatchBegin(CallbackInfo ci) {
            VulkanSharedCapturePixels.batch((GuiTextureLayer) (Object) this, true);
        }

        @Inject(method = "paintWithVulkanBatch", at = @At("RETURN"), require = 0)
        private void vkProbeBatchEnd(CallbackInfo ci) {
            VulkanSharedCapturePixels.batch((GuiTextureLayer) (Object) this, false);
        }
    }

    @Mixin(targets = "com.atom.lib.client.render.VulkanGuiBackend", remap = false)
    public static class Backend {
        @Inject(method = "paint", at = @At("HEAD"))
        private void vkProbeSurface(Surface surface, BorrowedFramePainter painter, CallbackInfo ci) {
            VulkanSharedCapturePixels.skijaPaint(surface);
        }

        @Inject(method = "capture(Lcom/mojang/blaze3d/textures/GpuTexture;Lio/github/humbleui/skija/ColorAlphaType;Lio/github/humbleui/skija/SurfaceOrigin;)Lio/github/humbleui/skija/Image;", at = @At("HEAD"))
        private void vkProbeCaptureBegin(GpuTexture source, ColorAlphaType alpha, SurfaceOrigin origin,
                                         CallbackInfoReturnable<Image> ci) {
            VulkanSharedCapturePixels.capture(true);
        }

        @Inject(method = "capture(Lcom/mojang/blaze3d/textures/GpuTexture;Lio/github/humbleui/skija/ColorAlphaType;Lio/github/humbleui/skija/SurfaceOrigin;)Lio/github/humbleui/skija/Image;", at = @At("RETURN"))
        private void vkProbeCaptureEnd(GpuTexture source, ColorAlphaType alpha, SurfaceOrigin origin,
                                       CallbackInfoReturnable<Image> ci) {
            VulkanSharedCapturePixels.capture(false);
        }

        @Inject(method = "captureReplacementBackdrop", at = @At("HEAD"), require = 0)
        private void vkProbeSharedCaptureBegin(GpuTexture source, GpuTexture input, CallbackInfoReturnable<Image> ci) {
            VulkanSharedCapturePixels.capture(true);
        }

        @Inject(method = "captureReplacementBackdrop", at = @At("RETURN"), require = 0)
        private void vkProbeSharedCaptureEnd(GpuTexture source, GpuTexture input, CallbackInfoReturnable<Image> ci) {
            VulkanSharedCapturePixels.capture(false);
        }

        @Inject(method = "transition", at = @At("RETURN"))
        private void vkProbeBarrier(GpuTexture texture, int layout, int access, int stage, boolean acquire,
                                    CallbackInfo ci) {
            VulkanSharedCapturePixels.transition(texture, acquire);
        }
    }

    @Mixin(value = DirectContext.class, remap = false)
    public static class Skija {
        @Inject(method = "flush(Lio/github/humbleui/skija/Surface;)Lio/github/humbleui/skija/DirectContext;",
                at = @At("RETURN"))
        private void vkProbeFlushedWithoutSubmit(Surface surface, CallbackInfoReturnable<DirectContext> ci) {
            VulkanSharedCapturePixels.skijaFlush(surface);
        }

        @Inject(method = "flushAndSubmit(Lio/github/humbleui/skija/Surface;Z)Lio/github/humbleui/skija/DirectContext;",
                at = @At("RETURN"))
        private void vkProbeFlushedSurface(Surface surface, boolean sync, CallbackInfoReturnable<DirectContext> ci) {
            VulkanSharedCapturePixels.skijaSubmit("surface");
        }

        @Inject(method = "flushAndSubmit(Lio/github/humbleui/skija/Surface;)Lio/github/humbleui/skija/DirectContext;",
                at = @At("RETURN"))
        private void vkProbeFlushedSurfaceAsync(Surface surface, CallbackInfoReturnable<DirectContext> ci) {
            VulkanSharedCapturePixels.skijaSubmit("surface-nosync");
        }

        @Inject(method = "flushAndSubmit(Z)Lio/github/humbleui/skija/DirectContext;", at = @At("RETURN"))
        private void vkProbeFlushedContext(boolean sync, CallbackInfoReturnable<DirectContext> ci) {
            VulkanSharedCapturePixels.skijaSubmit("context");
        }

        @Inject(method = "submit(Z)Z", at = @At("RETURN"))
        private void vkProbeSubmit(boolean sync, CallbackInfoReturnable<Boolean> ci) {
            VulkanSharedCapturePixels.skijaSubmit(ci.getReturnValue() ? "submit-sync-argument" : "failed");
        }

        @Inject(method = "submit()Z", at = @At("RETURN"))
        private void vkProbeSubmitAsync(CallbackInfoReturnable<Boolean> ci) {
            VulkanSharedCapturePixels.skijaSubmit(ci.getReturnValue() ? "submit" : "failed");
        }
    }

    @Mixin(value = VulkanCommandEncoder.class, remap = false)
    public static class Encoder {
        @Inject(method = "copyTextureToTexture", at = @At("RETURN"))
        private void vkProbeCopy(GpuTexture source, GpuTexture destination, int mip, int ox, int oy,
                                 int sx, int sy, int width, int height, CallbackInfo ci) {
            VulkanSharedCapturePixels.copy(source, destination, mip, ox, oy, sx, sy, width, height);
        }

        @Inject(method = "submit()V", at = @At("RETURN"))
        private void vkProbeHostSubmitted(CallbackInfo ci) {
            VulkanSharedCapturePixels.hostSubmit();
        }
    }
}
