package com.atom.chat.render;

import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.ContentChangeMode;
import io.github.humbleui.skija.DirectContext;
import io.github.humbleui.skija.ImageInfo;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.skija.SurfaceOrigin;

/** Owns the two Skija render targets used by the Vulkan panel blur. */
final class VulkanBlurScratch implements AutoCloseable {
    private DirectContext context;
    private Surface input;
    private Surface temporary;

    Surface input() { return input; }
    Surface temporary() { return temporary; }

    void prepare(DirectContext owner, int width, int height) {
        if (context == owner && input.getWidth() == width && input.getHeight() == height) {
            // The first sample and Kawase pass replace every pixel. Skija keeps
            // any images still referenced by recorded GPU commands alive.
            input.notifyContentWillChange(ContentChangeMode.DISCARD);
            temporary.notifyContentWillChange(ContentChangeMode.DISCARD);
            return;
        }
        close();
        var size = new ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.OPAQUE);
        var source = makeTarget(owner, size);
        try {
            temporary = makeTarget(owner, size);
        } catch (RuntimeException | Error failure) {
            source.close();
            throw failure;
        }
        input = source;
        context = owner;
    }

    private static Surface makeTarget(DirectContext owner, ImageInfo size) {
        var surface = Surface.makeRenderTarget(owner, false, size, 1, SurfaceOrigin.TOP_LEFT, null);
        if (surface == null) throw new IllegalStateException("Could not allocate Vulkan blur target");
        return surface;
    }

    @Override
    public void close() {
        if (context == null) return;
        try {
            temporary.close();
        } finally {
            try {
                input.close();
            } finally {
                temporary = null;
                input = null;
                context = null;
            }
        }
    }
}
