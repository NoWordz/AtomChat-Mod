package com.atom.chat.render;

import com.atom.lib.client.render.GuiTextureLayer;
import io.github.humbleui.skija.Image;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Optional capture input shared by the Vulkan blur and GUI replacement. */
final class VulkanBackdropSource {
    private record Access(MethodHandle capture, MethodHandle prepareColor) {}

    private static final Access ACCESS = findAccess();

    private VulkanBackdropSource() {}

    static Image capture(GuiTextureLayer layer) {
        if (ACCESS == null) return null;
        try {
            return (Image) ACCESS.capture().invokeExact(layer);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("AtomLib Vulkan replacement capture failed", failure);
        }
    }

    static void prepareColor(GuiTextureLayer layer) {
        try {
            ACCESS.prepareColor().invokeExact(layer);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("AtomLib Vulkan replacement input preparation failed", failure);
        }
    }

    private static Access findAccess() {
        if (!Boolean.getBoolean("atomchat.experimental.vulkanSharedBackdrop")) return null;
        try {
            var lookup = MethodHandles.publicLookup();
            var capture = lookup.findVirtual(GuiTextureLayer.class,
                    "captureVulkanReplacementBase", MethodType.methodType(Image.class));
            var prepare = lookup.findVirtual(GuiTextureLayer.class,
                    "prepareVulkanReplacementColor", MethodType.methodType(void.class));
            return new Access(capture, prepare);
        } catch (NoSuchMethodException unavailable) {
            return null;
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("AtomLib Vulkan replacement capture is inaccessible", failure);
        }
    }
}
