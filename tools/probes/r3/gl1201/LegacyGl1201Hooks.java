package atomchatreplay.mixin;

import atomchatreplay.LegacyGl1201Replay;
import java.util.List;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Bind the existing replay event schema directly to the packaged Fabric methods. */
public final class LegacyGl1201Hooks {
    private LegacyGl1201Hooks() {}

    @Mixin(targets = "net.minecraft.class_310", remap = false)
    public static class Driver {
        @Inject(method = "method_1523(Z)V", at = @At("HEAD"))
        private void atomchatReplayStart(boolean ticking, CallbackInfo ci) {
            LegacyGl1201Replay.tickStart(this);
        }

        @Inject(method = "method_1523(Z)V", at = @At("RETURN"))
        private void atomchatReplayEnd(boolean ticking, CallbackInfo ci) {
            LegacyGl1201Replay.tickEnd();
        }
    }

    @Mixin(targets = "com.atom.chat.screen.AtomChatScreen", remap = false)
    public static class Panel {
        @Unique private long atomchatReplayPanelStart;

        @Inject(method = "method_25394(Lnet/minecraft/class_332;IIF)V", at = @At("HEAD"))
        private void atomchatReplayPanelBegin(CallbackInfo ci) {
            atomchatReplayPanelStart = LegacyGl1201Replay.panelStart(this);
        }

        @Inject(method = "method_25394(Lnet/minecraft/class_332;IIF)V", at = @At("RETURN"))
        private void atomchatReplayPanelEnd(CallbackInfo ci) {
            LegacyGl1201Replay.panelEnd(this, atomchatReplayPanelStart);
        }
    }

    @Mixin(targets = "com.atom.chat.render.ChatHudRenderer", remap = false)
    public static class Hud {
        @Shadow private boolean paintingStarted;
        @Shadow @Final private List<?> visibleRows;
        @Unique private long atomchatReplayHudStart;

        @Inject(method = "render", at = @At("HEAD"))
        private void atomchatReplayHudBegin(CallbackInfoReturnable<Boolean> ci) {
            atomchatReplayHudStart = LegacyGl1201Replay.hudStart();
        }

        @Inject(method = "render", at = @At("RETURN"))
        private void atomchatReplayHudEnd(CallbackInfoReturnable<Boolean> ci) {
            LegacyGl1201Replay.hudEnd(atomchatReplayHudStart, ci.getReturnValue() && paintingStarted && !visibleRows.isEmpty());
        }
    }
}
