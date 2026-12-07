package atomchatreplay.mixin;

import atomchatreplay.ReplayRoute;
import atomchatreplay.ReplayGpuTimer;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Minecraft.class, remap = false)
public final class ReplayDriver {
    @Inject(method = "runTick", at = @At("HEAD"))
    private void atomchatReplayStart(boolean ticking, CallbackInfo callback) {
        ReplayRoute.start((Minecraft) (Object) this);
    }

    @Inject(method = "runTick", at = @At("RETURN"))
    private void atomchatReplayEnd(boolean ticking, CallbackInfo callback) {
        ReplayRoute.end();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void atomchatReplayClose(CallbackInfo callback) {
        ReplayGpuTimer.close();
    }
}
