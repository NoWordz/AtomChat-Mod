package atomchatreplay.mixin;

import atomchatreplay.ReplayRoute;
import atomchatreplay.ReplayGpuTimer;

import com.atom.chat.render.FrameTail;
import com.mojang.blaze3d.textures.GpuTextureView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = FrameTail.class, remap = false)
public final class ReplayLayerTiming {
    private static long atomchatReplayStart;

    @Inject(method = "paintLayer", at = @At("HEAD"))
    private static void atomchatReplayEnterLayer(GpuTextureView view, CallbackInfoReturnable<Boolean> result) {
        if (FrameTail.waitsFor(view)) {
            ReplayGpuTimer.begin();
            atomchatReplayStart = System.nanoTime();
        } else {
            atomchatReplayStart = 0L;
        }
    }

    @Inject(method = "paintLayer", at = @At("RETURN"))
    private static void atomchatReplayLeaveLayer(GpuTextureView view, CallbackInfoReturnable<Boolean> result) {
        if (atomchatReplayStart == 0L) return;
        boolean drawn = result.getReturnValue();
        if (drawn) ReplayRoute.layerDrawn(atomchatReplayStart, System.nanoTime());
        ReplayGpuTimer.end(drawn);
    }
}
