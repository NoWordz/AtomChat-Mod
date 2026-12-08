package com.atom.chat.render;

import com.atom.lib.client.render.GuiTextureLayer;
import com.atom.lib.client.render.BorrowedFramePainter;
import io.github.humbleui.skija.Image;
import io.github.humbleui.types.Rect;
import java.util.function.Function;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Optional capture input shared by the Vulkan blur and GUI replacement. */
final class VulkanBackdropSource {
    private record Access(MethodHandle capture, MethodHandle prepareColor) {}

    private static final boolean SHARE = Boolean.getBoolean("atomchat.experimental.vulkanSharedBackdrop");
    private static final boolean BORROW = Boolean.getBoolean("atomchat.experimental.vulkanBorrowedBackdrop");
    private static final boolean REGION = Boolean.getBoolean("atomchat.experimental.vulkanBackdropRegion");
    private static final Access ACCESS = findAccess();
    private static final MethodHandle BORROWED_DRAW = findBorrowedDraw();
    private static final MethodHandle REGION_DRAW = findRegionDraw();

    private VulkanBackdropSource() {}

    static Image capture(GuiTextureLayer layer) {
        if (!SHARE || ACCESS == null) return null;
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

    static boolean drawBorrowed(GuiTextureLayer layer, Rect bounds, Function<Image, BorrowedFramePainter> painter) {
        if (BORROWED_DRAW == null) return false;
        try {
            if (REGION_DRAW != null) return (boolean) REGION_DRAW.invokeExact(layer, bounds, painter);
            return (boolean) BORROWED_DRAW.invokeExact(layer, painter);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("AtomLib Vulkan borrowed backdrop paint failed", failure);
        }
    }

    private static MethodHandle findRegionDraw() {
        if (!REGION || BORROWED_DRAW == null) return null;
        try {
            return MethodHandles.publicLookup().findVirtual(GuiTextureLayer.class,
                    "drawVulkanBackdropRegionFromMain", MethodType.methodType(boolean.class, Rect.class, Function.class));
        } catch (NoSuchMethodException unavailable) {
            return null;
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("AtomLib Vulkan borrowed backdrop region is inaccessible", failure);
        }
    }

    private static MethodHandle findBorrowedDraw() {
        if (!BORROW || ACCESS == null) return null;
        try {
            return MethodHandles.publicLookup().findVirtual(GuiTextureLayer.class,
                    "drawVulkanBackdropFromMain", MethodType.methodType(boolean.class, Function.class));
        } catch (NoSuchMethodException unavailable) {
            return null;
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("AtomLib Vulkan borrowed backdrop is inaccessible", failure);
        }
    }

    private static Access findAccess() {
        if (!SHARE && !BORROW) return null;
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
