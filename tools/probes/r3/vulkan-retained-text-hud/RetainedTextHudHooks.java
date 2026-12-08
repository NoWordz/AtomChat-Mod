package atomchatreplay.mixin;

import atomchatreplay.RetainedTextHudPixels;
import com.atom.chat.render.ChatHudRenderer;
import com.atom.chat.notification.NotificationHudOverlay;
import com.atom.chat.render.ShortcutVulkanRegion;
import com.atom.chat.ui.HudTransform;
import com.atom.chat.ui.PanelCloseOverlay;
import com.atom.lib.client.render.GuiTextureLayer;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.vulkan.VulkanCommandEncoder;
import io.github.humbleui.skija.DirectContext;
import io.github.humbleui.skija.Surface;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

public final class RetainedTextHudHooks {
    private RetainedTextHudHooks() {}

    @Mixin(value = Minecraft.class, remap = false)
    public static class Driver {
        @Inject(method = "runTick", at = @At("HEAD"))
        private void route(boolean ticking, CallbackInfo ci) {
            RetainedTextHudPixels.tick((Minecraft) (Object) this);
        }
    }

    @Mixin(value = ChatHudRenderer.class, remap = false)
    public static class Rows {
        private static final String RENDER =
                "render(Lcom/atom/chat/render/ChatHudRenderer$Viewport;Ljava/util/UUID;Ljava/lang/String;"
                + "Ljava/lang/String;Ljava/lang/String;Ljava/util/function/BooleanSupplier;Ljava/lang/Runnable;"
                + "Ljava/util/function/Consumer;IIFZJZLcom/atom/chat/render/ChatHudRenderer$RetainedInkAccess;)Z";

        @Inject(method = RENDER, at = @At("HEAD"))
        private void before(CallbackInfoReturnable<Boolean> ci) {
            RetainedTextHudPixels.beforeChat();
        }

        @Inject(method = RENDER, at = @At("RETURN"))
        private void after(CallbackInfoReturnable<Boolean> ci) {
            RetainedTextHudPixels.afterChat(ci.getReturnValue());
        }
    }

    @Mixin(value = NotificationHudOverlay.class, remap = false)
    public static class Shortcut {
        @Inject(method = "renderOverlay", at = @At("HEAD"))
        private static void afterChat(GuiGraphicsExtractor gui, Minecraft client, long now, long fireworksTime,
                                      boolean fireworks, float hint, HudTransform transform, PanelCloseOverlay exit,
                                      boolean paintExit, boolean banner, ShortcutVulkanRegion region, CallbackInfo ci) {
            RetainedTextHudPixels.beforeShortcut(fireworks, hint, paintExit, banner);
        }
    }

    @Mixin(value = GuiTextureLayer.class, remap = false)
    public static class Reservation {
        @Inject(method = "reserveVulkanDeferredRetainedReplacement", at = @At("RETURN"), require = 0)
        private void reserved(CallbackInfoReturnable<?> ci) {
            if (ci.getReturnValue() != null) RetainedTextHudPixels.reservedDeferred();
        }
    }

    @Mixin(value = DirectContext.class, remap = false)
    public static class Skija {
        @Inject(method = "flushAndSubmit(Lio/github/humbleui/skija/Surface;Z)Lio/github/humbleui/skija/DirectContext;",
                at = @At("RETURN"))
        private void surface(Surface surface, boolean sync, CallbackInfoReturnable<DirectContext> ci) {
            RetainedTextHudPixels.surfaceSubmitted();
        }

        @Inject(method = "submit(Z)Z", at = @At("RETURN"))
        private void submitted(boolean sync, CallbackInfoReturnable<Boolean> ci) {
            if (ci.getReturnValue()) RetainedTextHudPixels.checkedSubmitted();
        }
    }

    @Mixin(targets = "com.atom.lib.client.render.VulkanGuiBackend", remap = false)
    public static class Backend {
        @Inject(method = "transition", at = @At("RETURN"))
        private void transition(GpuTexture texture, int layout, int access, int stage, boolean acquire, CallbackInfo ci) {
            RetainedTextHudPixels.transition(texture, acquire);
        }
    }

    @Mixin(value = VulkanCommandEncoder.class, remap = false)
    public static class Encoder {
        @Inject(method = "copyTextureToTexture", at = @At("RETURN"))
        private void copy(GpuTexture source, GpuTexture destination, int mip, int dx, int dy,
                          int sx, int sy, int width, int height, CallbackInfo ci) {
            RetainedTextHudPixels.copied(source, width, height);
        }
    }

    @Mixin(value = GuiRenderer.class, remap = false)
    public static class Gui {
        @Inject(method = "draw()V", at = @At("RETURN"))
        private void after(CallbackInfo ci) {
            RetainedTextHudPixels.afterGui();
        }
    }
}
