package acprobe;

import java.util.Arrays;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Isolated Forge 1.20.1 probe. Run before the title screen, never in a player instance. */
@Mixin(targets = "net.minecraft.client.main.Main", remap = false)
public class TransformProbe {
    @Inject(method = "main([Ljava/lang/String;)V", at = @At("HEAD"), remap = false)
    private static void probe(String[] args, CallbackInfo ci) throws Exception {
        var loader = Thread.currentThread().getContextClassLoader();
        var listener = Class.forName("net.minecraft.client.multiplayer.chat.ChatListener", false, loader);
        var hud = Class.forName("net.minecraft.client.gui.components.ChatComponent", false, loader);
        if (Arrays.stream(listener.getDeclaredMethods()).noneMatch(m -> m.getName().endsWith("$atomchat$acceptedPlayer"))) {
            throw new AssertionError("Missing AtomChat player delivery");
        }
        var component = Class.forName("net.minecraft.network.chat.Component");
        var display = hud.getDeclaredMethod("atomchat$systemPresentation", component);
        display.setAccessible(true);
        System.out.println("TRANSFORMED ChatListener + ChatComponent");
        if (Boolean.getBoolean("acprobe.diorama")) {
            // Main has not populated ModList yet. Exercise Diorama's no-Xaero path.
            var modList = Class.forName("net.minecraftforge.fml.ModList");
            var mods = modList.getMethod("of", List.class, List.class).invoke(null, List.of(), List.of());
            var setLoaded = modList.getDeclaredMethod("setLoadedMods", List.class);
            setLoaded.setAccessible(true);
            setLoaded.invoke(mods, List.of());

            var literal = component.getMethod("m_237113_", String.class);
            var instance = listener.getConstructor(Class.forName("net.minecraft.client.Minecraft", false, loader))
                    .newInstance(new Object[]{null});
            var modify = Arrays.stream(listener.getDeclaredMethods())
                    .filter(m -> m.getName().endsWith("$diorama$linkSharedWaypoint")).findFirst().orElseThrow();
            modify.setAccessible(true);
            var ordinary = literal.invoke(null, "ordinary");
            if (modify.invoke(instance, ordinary) != ordinary) throw new AssertionError("Ordinary chat changed");

            var share = literal.invoke(null, "<Player> xaero-waypoint:Home:H:12:65:34:1:false:0:Internal-overworld-waypoints");
            var linked = modify.invoke(instance, share);
            var classifier = Class.forName("com.atom.chat.chat.ChatClassifier");
            if (!(boolean) classifier.getMethod("isXaeroWaypointData", String.class).invoke(null,
                    component.getMethod("getString").invoke(linked))) {
                throw new AssertionError("Waypoint not recognized");
            }
            var line = display.invoke(null, linked);
            var text = line.getClass().getMethod("getContentRich").invoke(line);
            int links = 0;
            for (Object run : (List<?>) text.getClass().getMethod("runs").invoke(text)) {
                var style = run.getClass().getMethod("style").invoke(run);
                var click = style.getClass().getMethod("m_131182_").invoke(style);
                if (click == null) continue;
                var value = click.getClass().getMethod("m_130623_").invoke(click);
                if (!"/diorama waypoint add 12 65 34 1 \"minecraft:overworld\" \"H\" Home".equals(value)) {
                    throw new AssertionError("Unexpected command " + value);
                }
                System.out.println("CLICK " + value);
                links++;
            }
            if (links != 1) throw new AssertionError("Expected one waypoint link, got " + links);
        }
        System.out.println("PROBE PASS");
        System.exit(0);
    }
}
