package com.atom.chat.render;

import com.atom.lib.client.render.GuiTextureLayer;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.renderer.state.gui.GuiRenderState;

/** Optional AtomLib retained-ink operations, callable with the 0.8.0 compile API. */
final class VulkanRetainedShortcutInk {
    private static volatile boolean requested = Boolean.getBoolean("atomchat.experimental.vulkanRetainedShortcutInk");
    private static final MethodType RESERVE = MethodType.methodType(Object.class,
            GuiTextureLayer.class, GuiRenderState.class, Object.class, int.class, int.class, int.class, int.class);

    private record Access(MethodHandle reserve, MethodHandle reuse) {}
    private static final class Capability {
        private static final Access ACCESS = findAccess();
    }

    private VulkanRetainedShortcutInk() {}

    static boolean available() { return requested && Capability.ACCESS != null; }

    // Same-process correctness probe changes only this experimental switch.
    static void setRequested(boolean value) { requested = value; }

    static Object reserve(GuiTextureLayer layer, GuiRenderState state, Object key, ShortcutVulkanRegion.Bounds bounds) {
        int left = bounds == null ? 0 : bounds.left();
        int top = bounds == null ? 0 : bounds.top();
        int right = bounds == null ? 0 : bounds.right();
        int bottom = bounds == null ? 0 : bounds.bottom();
        try {
            return Capability.ACCESS.reserve().invokeExact(layer, state, key, left, top, right, bottom);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("AtomLib retained shortcut reservation failed", failure);
        }
    }

    static boolean reuse(GuiTextureLayer layer) {
        try {
            return (boolean) Capability.ACCESS.reuse().invokeExact(layer);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("AtomLib retained shortcut presentation failed", failure);
        }
    }

    private static Access findAccess() {
        try {
            Class<?> view = GuiTextureLayer.class.getMethod("reserveReplacement", GuiRenderState.class).getReturnType();
            var lookup = MethodHandles.publicLookup();
            var reserve = lookup.findVirtual(GuiTextureLayer.class, "reserveVulkanRetainedReplacement",
                    RESERVE.dropParameterTypes(0, 1).changeReturnType(view)).asType(RESERVE);
            var reuse = lookup.findVirtual(GuiTextureLayer.class, "reuseVulkanRetainedInk",
                    MethodType.methodType(boolean.class));
            return new Access(reserve, reuse);
        } catch (NoSuchMethodException unavailable) {
            return null;
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("AtomLib retained shortcut operations are inaccessible", failure);
        }
    }
}
