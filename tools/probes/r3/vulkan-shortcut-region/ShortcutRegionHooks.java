package atomchatreplay.mixin;

import atomchatreplay.ShortcutRegionPixels;
import com.atom.chat.notification.NotificationHudOverlay;
import com.atom.chat.render.ChatHudRenderer;
import com.atom.chat.render.ShortcutVulkanRegion;
import com.atom.chat.ui.HudTransform;
import com.atom.chat.ui.PanelCloseOverlay;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.vulkan.VulkanCommandEncoder;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.GuiRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

public final class ShortcutRegionHooks {
    private ShortcutRegionHooks() {}

    @Mixin(value = Minecraft.class, remap = false)
    public static class Driver {
        @Inject(method = "runTick", at = @At("HEAD"))
        private void route(boolean ticking, CallbackInfo ci) {
            ShortcutRegionPixels.tick((Minecraft) (Object) this);
        }
    }

    @Mixin(value = NotificationHudOverlay.class, remap = false)
    public static class Hint {
        @Inject(method = "gameplayChatVisibility", at = @At("HEAD"), cancellable = true)
        private static void opacity(Minecraft client, long now, CallbackInfoReturnable<Float> ci) {
            var alpha = ShortcutRegionPixels.opacityOverride();
            if (alpha != null) ci.setReturnValue(alpha);
        }

        @Inject(method = "renderOverlay", at = @At("HEAD"))
        private static void before(GuiGraphicsExtractor gui, Minecraft client, long now, long fireworksTime,
                                   boolean fireworks, float hint, HudTransform transform, PanelCloseOverlay exit,
                                   boolean paintExit, boolean banner, ShortcutVulkanRegion region, CallbackInfo ci) {
            ShortcutRegionPixels.beforeHint(fireworks, hint, paintExit, banner, region);
        }

        @Inject(method = "renderOverlay", at = @At("RETURN"))
        private static void after(CallbackInfo ci) {
            ShortcutRegionPixels.afterHint();
        }
    }

    @Mixin(value = HudTransform.class, remap = false)
    public static class Pose {
        @Inject(method = "from", at = @At("RETURN"), cancellable = true)
        private static void unknown(Matrix4f pose, CallbackInfoReturnable<HudTransform> ci) {
            if (ShortcutRegionPixels.unknownPose()) ci.setReturnValue(null);
        }
    }

    @Mixin(targets = "com.atom.chat.render.VulkanRegionReplacement", remap = false)
    public static class Viewport {
        @Unique private static int savedScale;

        @Inject(method = "reserve", at = @At("HEAD"))
        private static void mismatch(CallbackInfoReturnable<Object> ci) {
            if (!ShortcutRegionPixels.mismatchViewport()) return;
            var state = Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState;
            savedScale = state.guiScale;
            state.guiScale = savedScale + 1;
            ShortcutRegionPixels.mismatchedReservation();
        }

        @Inject(method = "reserve", at = @At("RETURN"))
        private static void restore(CallbackInfoReturnable<Object> ci) {
            if (savedScale == 0) return;
            Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState.guiScale = savedScale;
            savedScale = 0;
        }
    }

    @Mixin(value = ChatHudRenderer.class, remap = false)
    public static class Stack {
        @Shadow private boolean paintingStarted;
        @Shadow @Final private List<?> visibleRows;
        @Unique private static final String RENDER =
                "render(Lcom/atom/chat/render/ChatHudRenderer$Viewport;Ljava/util/UUID;Ljava/lang/String;"
                + "Ljava/lang/String;Ljava/lang/String;Ljava/util/function/BooleanSupplier;Ljava/lang/Runnable;"
                + "Ljava/util/function/Consumer;IIFZJ)Z";

        @Inject(method = RENDER, at = @At("HEAD"))
        private void before(CallbackInfoReturnable<Boolean> ci) {
            ShortcutRegionPixels.beforeStack();
        }

        @Inject(method = RENDER, at = @At("RETURN"))
        private void after(CallbackInfoReturnable<Boolean> ci) {
            ShortcutRegionPixels.afterStack(ci.getReturnValue() && paintingStarted && !visibleRows.isEmpty());
        }
    }

    @Mixin(value = VulkanCommandEncoder.class, remap = false)
    public static class Encoder {
        @Inject(method = "copyTextureToTexture", at = @At("RETURN"))
        private void copy(GpuTexture source, GpuTexture destination, int mip, int dx, int dy,
                          int sx, int sy, int width, int height, CallbackInfo ci) {
            ShortcutRegionPixels.copy(source, mip, dx, dy, sx, sy, width, height);
        }
    }

    @Mixin(value = GuiRenderer.class, remap = false)
    public static class Gui {
        @Inject(method = "draw()V", at = @At("RETURN"))
        private void after(CallbackInfo ci) {
            ShortcutRegionPixels.afterGui();
        }
    }
}
