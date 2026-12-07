package atomchatreplay.mixin;

import org.lwjgl.opengl.GL11C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Open the packaged AtomChat screen in an isolated intermediary-named Fabric client. */
@Mixin(targets = "net.minecraft.class_310", remap = false)
public final class LegacyPanelSmoke {
    @Unique private long atomchatReplayWorldReady;
    @Unique private Object atomchatReplayPanel;

    @Inject(method = "method_1523", at = @At("TAIL"))
    private void atomchatReplayFrame(boolean tick, CallbackInfo callback) {
        try {
            var client = getClass();
            if (client.getField("field_1724").get(this) == null || client.getField("field_1687").get(this) == null) return;
            var screen = client.getField("field_1755").get(this);
            long now = System.nanoTime();
            if (atomchatReplayWorldReady == 0L) {
                atomchatReplayWorldReady = now;
                System.out.printf("ATOMCHAT_R3_DEVICE backend=OpenGL name=%s driver=%s%n",
                        GL11C.glGetString(GL11C.GL_RENDERER), GL11C.glGetString(GL11C.GL_VERSION));
            }
            if (atomchatReplayPanel == null && screen == null && now - atomchatReplayWorldReady >= 2_500_000_000L) {
                String screenClass = System.getProperty("atomchat.r3.replay.legacyScreen");
                atomchatReplayPanel = Class.forName(screenClass).getConstructor(String.class).newInstance("");
                client.getMethod("method_1507", Class.forName("net.minecraft.class_437")).invoke(this, atomchatReplayPanel);
            }
            if (atomchatReplayPanel != null && now - atomchatReplayWorldReady >= 5_000_000_000L) {
                if (screen != atomchatReplayPanel) throw new IllegalStateException("AtomChat panel did not stay open");
                System.out.println("ATOMCHAT_R3_REPLAY_COMPLETE");
                client.getMethod("method_1592").invoke(this);
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot bind the real Fabric AtomChat screen", failure);
        }
    }
}
