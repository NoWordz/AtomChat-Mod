package com.atom.chat.mixin;

import com.atom.chat.notification.MiniHudCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Observe only the info lines MiniHUD actually draws, including its visibility hotkeys. */
@Pseudo
@Mixin(targets = "fi.dy.masa.minihud.event.RenderHandler", remap = false)
public abstract class MiniHudRenderMixin {
    @Inject(method = {"onRenderGameOverlayPost", "onRenderGameOverlayPostAdvanced", "onExtractGuiOverlayPost"},
            at = @At("HEAD"), require = 0, remap = false)
    private void atomchat$beginInfoLines(CallbackInfo ci) {
        MiniHudCompat.clear();
    }

    @ModifyArgs(method = {"onRenderGameOverlayPost", "onRenderGameOverlayPostAdvanced", "onExtractGuiOverlayPost"},
            at = @At(value = "INVOKE", target = "Lfi/dy/masa/malilib/render/RenderUtils;renderText"),
            require = 0, remap = false)
    private void atomchat$observeInfoLines(Args args) {
        // Older releases pass the draw context last, newer ones first.
        int start = args.get(0) instanceof Integer ? 0 : 1;
        if (args.size() < start + 7) return;
        if (args.get(start) instanceof Integer x && args.get(start + 1) instanceof Integer y
                && args.get(start + 2) instanceof Double scale && args.get(start + 5) instanceof Enum<?> alignment
                && "BOTTOM_LEFT".equals(alignment.name())) {
            for (int i = start + 6; i < args.size(); i++) {
                if (args.get(i) instanceof java.util.List<?> lines && !lines.isEmpty()) {
                    MiniHudCompat.observe(x, y, scale, lines);
                    return;
                }
            }
        }
    }
}
