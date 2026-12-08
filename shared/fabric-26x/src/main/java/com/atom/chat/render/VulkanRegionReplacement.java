package com.atom.chat.render;

import com.atom.lib.client.render.GuiTextureLayer;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.renderer.state.gui.GuiRenderState;

/** Optional capability, compiled against the AtomLib 0.8.0 shape. */
final class VulkanRegionReplacement {
    private static final MethodType CALL = MethodType.methodType(Object.class,
            GuiTextureLayer.class, GuiRenderState.class, int.class, int.class, int.class, int.class);
    private static final MethodHandle RESERVE = findReserve();

    private VulkanRegionReplacement() {}

    static boolean available() { return RESERVE != null; }

    static Object reserve(GuiTextureLayer layer, GuiRenderState state, ShortcutVulkanRegion.Bounds bounds) {
        try {
            return RESERVE.invokeExact(layer, state, bounds.left(), bounds.top(), bounds.right(), bounds.bottom());
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("AtomLib Vulkan region reservation failed", failure);
        }
    }

    private static MethodHandle findReserve() {
        if (!Boolean.getBoolean("atomchat.experimental.vulkanShortcutRegion")) return null;
        try {
            // The two ports expose different GpuTextureView packages.
            Class<?> view = GuiTextureLayer.class.getMethod("reserveReplacement", GuiRenderState.class).getReturnType();
            return MethodHandles.publicLookup().findVirtual(GuiTextureLayer.class, "reserveVulkanReplacementRegion",
                    CALL.dropParameterTypes(0, 1).changeReturnType(view)).asType(CALL);
        } catch (NoSuchMethodException unavailable) {
            return null;
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("AtomLib Vulkan region reservation is inaccessible", failure);
        }
    }
}
