package com.atom.chat.render;

import com.atom.lib.client.render.GuiTextureLayer;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Calls the optional AtomLib batching capability while keeping the 0.8.0 compile API. */
final class VulkanSubmissionBatch {
    private static final MethodHandle PAINT = findBatch();

    private VulkanSubmissionBatch() {}

    static void paint(GuiTextureLayer layer, Runnable painter) {
        if (PAINT == null) {
            painter.run();
            return;
        }
        try {
            PAINT.invokeExact(layer, painter);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("AtomLib Vulkan GUI submission batch failed", failure);
        }
    }

    private static MethodHandle findBatch() {
        if (!VulkanBackdropSource.enabledByFusedCapability("atomchat.experimental.vulkanSubmissionBatch")) return null;
        try {
            return MethodHandles.publicLookup().findVirtual(GuiTextureLayer.class,
                    "paintWithVulkanBatch", MethodType.methodType(void.class, Runnable.class));
        } catch (NoSuchMethodException unavailable) {
            return null;
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("AtomLib Vulkan batching method is inaccessible", failure);
        }
    }
}
