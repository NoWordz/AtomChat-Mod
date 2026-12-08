package com.atom.chat.render;

import com.atom.lib.client.render.GuiTextureLayer;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.renderer.state.gui.GuiRenderState;

/** Optional late content reservation on platforms compiled against AtomLib 0.8.0. */
final class VulkanRetainedTextHud {
    private static final String PROPERTY = "atomchat.experimental.vulkanRetainedTextHud";
    private static volatile boolean requested = Boolean.getBoolean(PROPERTY);
    private static final MethodType RESERVE = MethodType.methodType(Object.class,
            GuiTextureLayer.class, GuiRenderState.class, Object.class);

    private record Access(MethodHandle reserve, MethodHandle reuse, MethodHandle record) {}
    private static final class Capability {
        private static final Access ACCESS = findAccess();
    }

    private VulkanRetainedTextHud() {}

    static boolean available() { return requested && Capability.ACCESS != null; }

    static void setRequested(boolean value) { requested = value; }

    static Object reserve(GuiTextureLayer layer, GuiRenderState state, Object owner) {
        try {
            return Capability.ACCESS.reserve().invokeExact(layer, state, owner);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("AtomLib retained chat HUD reservation failed", failure);
        }
    }

    static boolean reuse(GuiTextureLayer layer, Object stamp) {
        try {
            return (boolean) Capability.ACCESS.reuse().invokeExact(layer, stamp);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("AtomLib retained chat HUD presentation failed", failure);
        }
    }

    static void record(GuiTextureLayer layer, Object stamp) {
        try {
            Capability.ACCESS.record().invokeExact(layer, stamp);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("AtomLib retained chat HUD record failed", failure);
        }
    }

    private static Access findAccess() {
        try {
            Class<?> view = GuiTextureLayer.class.getMethod("reserveReplacement", GuiRenderState.class).getReturnType();
            var lookup = MethodHandles.publicLookup();
            var reserve = lookup.findVirtual(GuiTextureLayer.class, "reserveVulkanDeferredRetainedReplacement",
                    RESERVE.dropParameterTypes(0, 1).changeReturnType(view)).asType(RESERVE);
            var reuse = lookup.findVirtual(GuiTextureLayer.class, "reuseVulkanDeferredRetainedInk",
                    MethodType.methodType(boolean.class, Object.class));
            var record = lookup.findVirtual(GuiTextureLayer.class, "recordVulkanDeferredRetainedInk",
                    MethodType.methodType(void.class, Object.class));
            return new Access(reserve, reuse, record);
        } catch (NoSuchMethodException unavailable) {
            return null;
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("AtomLib deferred chat HUD operations are inaccessible", failure);
        }
    }
}
