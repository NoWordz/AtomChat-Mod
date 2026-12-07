package atomchatreplay.mixin;

import atomchatreplay.ReplayRoute;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = KeyMapping.class, remap = false)
public final class ReplayOpenTiming {
    @Inject(method = "consumeClick", at = @At("RETURN"))
    private void atomchatReplayKey(CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValue() && ((KeyMapping) (Object) this).getName().equals("key.atomchat.open")) {
            ReplayRoute.openConsumed();
        }
    }
}
