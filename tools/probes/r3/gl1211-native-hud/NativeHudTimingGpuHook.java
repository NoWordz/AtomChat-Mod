package atomchatreplay.mixin;

import atomchatreplay.NativeHudTiming;
import com.atom.chat.render.NativeChatHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = NativeChatHud.class, remap = false)
public class NativeHudTimingGpuHook {
    @Inject(method = "publishGpuInk", at = @At("RETURN"))
    private void published(CallbackInfoReturnable<NativeChatHud.GpuInkCounts> ci) {
        var counts = ci.getReturnValue();
        if (counts != null) NativeHudTiming.gpuInk(counts.written(), counts.reused(), counts.submits());
    }
}
