package atomchatreplay.mixin;

import atomchatreplay.TextHudTiming;
import com.atom.chat.render.ChatHudRenderer;
import com.atom.lib.client.render.GuiTextureLayer;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.vulkan.VulkanCommandEncoder;
import io.github.humbleui.skija.DirectContext;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

public final class TextHudTimingHooks {
    private TextHudTimingHooks() {}

    @Mixin(value = Minecraft.class, remap = false)
    public static class Driver {
        @Inject(method = "runTick", at = @At("HEAD"))
        private void begin(CallbackInfo ci) { TextHudTiming.beginFrame((Minecraft) (Object) this); }

        @Inject(method = "runTick", at = @At("RETURN"))
        private void end(CallbackInfo ci) { TextHudTiming.endFrame(); }
    }

    @Mixin(value = Gui.class, remap = false)
    public static class Hud {
        @Inject(method = "extractRenderState(Lnet/minecraft/client/DeltaTracker;ZZ)V", at = @At("HEAD"))
        private void begin(CallbackInfo ci) { TextHudTiming.beginExtract(); }

        @Inject(method = "extractRenderState(Lnet/minecraft/client/DeltaTracker;ZZ)V", at = @At("RETURN"))
        private void end(CallbackInfo ci) { TextHudTiming.endExtract(); }
    }

    @Mixin(value = GuiRenderer.class, remap = false)
    public static class GuiDraw {
        @Inject(method = "draw()V", at = @At("HEAD"))
        private void begin(CallbackInfo ci) { TextHudTiming.beginGui(); }

        @Inject(method = "draw()V", at = @At("RETURN"))
        private void end(CallbackInfo ci) { TextHudTiming.endGui(); }
    }

    @Mixin(value = ChatHudRenderer.class, remap = false)
    public abstract static class RowPaint implements TextHudTiming.Rows {
        @Shadow private boolean panelFrame;
        @Shadow private boolean departingRows;
        @Shadow private boolean paintingStarted;
        @Shadow @Final private List<?> visibleRows;
        private static final String RENDER =
                "render(Lcom/atom/chat/render/ChatHudRenderer$Viewport;Ljava/util/UUID;Ljava/lang/String;"
                + "Ljava/lang/String;Ljava/lang/String;Ljava/util/function/BooleanSupplier;Ljava/lang/Runnable;"
                + "Ljava/util/function/Consumer;IIFZJZLcom/atom/chat/render/ChatHudRenderer$RetainedInkAccess;)Z";

        @Invoker("onlySettledSystemInk")
        public abstract boolean settledSystemInk(long now);

        @Override public boolean eligible(long now) {
            return !panelFrame && !departingRows && settledSystemInk(now);
        }

        @Override public List<?> visible() { return visibleRows; }

        @Inject(method = RENDER, at = @At("HEAD"))
        private void begin(ChatHudRenderer.Viewport viewport, UUID self, String name, String unknown, String label,
                           BooleanSupplier onTarget, Runnable flush, Consumer<?> icons, int limit, int opacity,
                           float visibility, boolean animate, long now, boolean vulkan,
                           ChatHudRenderer.RetainedInkAccess retention,
                           CallbackInfoReturnable<Boolean> ci) {
            TextHudTiming.beginRows(this, viewport, opacity, visibility, animate, now);
        }

        @Inject(method = RENDER, at = @At("RETURN"))
        private void end(CallbackInfoReturnable<Boolean> ci) {
            TextHudTiming.endRows(paintingStarted && ci.getReturnValue());
        }
    }

    @Mixin(targets = "com.atom.chat.render.ChatHudMotion", remap = false)
    public static class Motion {
        @Inject(method = "begin(JZZ)V", at = @At("HEAD"))
        private void begin(long now, boolean animate, boolean arriving, CallbackInfo ci) {
            TextHudTiming.motion(animate, arriving);
        }
    }

    @Mixin(value = GuiTextureLayer.class, remap = false)
    public static class Retain {
        @Inject(method = "reserveVulkanDeferredRetainedReplacement", at = @At("RETURN"))
        private void reservation(CallbackInfoReturnable<?> ci) {
            if (ci.getReturnValue() != null) TextHudTiming.reservedDeferred();
        }

        @Inject(method = "reuseVulkanDeferredRetainedInk", at = @At("RETURN"))
        private void reuse(CallbackInfoReturnable<Boolean> ci) {
            TextHudTiming.retain(ci.getReturnValue());
        }
    }

    @Mixin(value = DirectContext.class, remap = false)
    public static class Submit {
        @Inject(method = "flushAndSubmit(Lio/github/humbleui/skija/Surface;Z)Lio/github/humbleui/skija/DirectContext;",
                at = @At("RETURN"))
        private void ordinary(CallbackInfoReturnable<DirectContext> ci) {
            TextHudTiming.ordinarySubmit();
        }

        @Inject(method = "submit(Z)Z", at = @At("RETURN"))
        private void checked(CallbackInfoReturnable<Boolean> ci) {
            if (ci.getReturnValue()) TextHudTiming.checkedSubmit();
        }
    }

    @Mixin(value = VulkanCommandEncoder.class, remap = false)
    public static class Copy {
        @Inject(method = "copyTextureToTexture", at = @At("RETURN"))
        private void copied(GpuTexture src, GpuTexture dst, int mip, int dx, int dy, int sx, int sy, int w, int h,
                            CallbackInfo ci) {
            if (TextHudTiming.activeRows() && src == Minecraft.getInstance().gameRenderer.mainRenderTarget().getColorTexture()) {
                TextHudTiming.copied();
            }
        }
    }
}
