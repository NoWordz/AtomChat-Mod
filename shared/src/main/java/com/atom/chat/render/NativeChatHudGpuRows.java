package com.atom.chat.render;

import io.github.humbleui.skija.BackendRenderTarget;
import io.github.humbleui.skija.BlendMode;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.DirectContext;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.skija.SurfaceOrigin;
import io.github.humbleui.types.Rect;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

import static org.lwjgl.opengl.GL30C.*;

/** Owns the optional native textures. The original raster cache still owns the source images. */
final class NativeChatHudGpuRows {
    private static final int PIXEL_BUDGET = 3_145_728;

    record Plan(long generation, List<NativeChatHud.Quad> quads, List<Tile> tiles) {}

    private static final class Tile {
        final int texture, framebuffer;
        final Image image;
        boolean published;

        Tile(int texture, int framebuffer, Image image) {
            this.texture = texture;
            this.framebuffer = framebuffer;
            this.image = image;
        }

        void delete() {
            glDeleteFramebuffers(framebuffer);
            glDeleteTextures(texture);
        }
    }

    private final IdentityHashMap<Image, Tile> tiles = new IdentityHashMap<>();
    private long ownerContext, generation;
    private boolean discard, unavailable;

    Plan plan(List<NativeChatHud.Quad> quads) {
        long active = GLFW.glfwGetCurrentContext();
        if (unavailable || active == 0 || ownerContext != 0 && ownerContext != active
                || NativeChatHud.currentCapabilities() == null) return null;
        ownerContext = active;
        generation++;
        var wanted = new IdentityHashMap<Image, Boolean>();
        long pixels = 0;
        for (var quad : quads) {
            if (wanted.put(quad.image(), Boolean.TRUE) == null) {
                pixels += (long) quad.rectangle().width() * quad.rectangle().height();
            }
        }
        if (pixels > PIXEL_BUDGET) return null;
        retireUnused(wanted);
        var ordered = new ArrayList<Tile>(quads.size());
        try {
            for (var quad : quads) {
                ordered.add(tiles.computeIfAbsent(quad.image(), NativeChatHudGpuRows::allocate));
            }
        } catch (RuntimeException | LinkageError unavailableTarget) {
            release();
            unavailable = true;
            return null;
        }
        return new Plan(generation, List.copyOf(quads), List.copyOf(ordered));
    }

    NativeChatHud.GpuInkCounts publish(Plan plan, List<NativeChatHud.Quad> current, DirectContext context) {
        if (plan.generation() != generation || ownerContext != GLFW.glfwGetCurrentContext()
                || !NativeChatHud.sameQuads(plan.quads(), current) || context == null) return null;
        var writing = new ArrayList<Tile>();
        var scheduled = new IdentityHashMap<Tile, Boolean>();
        var surfaces = new ArrayList<Surface>();
        var backends = new ArrayList<BackendRenderTarget>();
        try (var replace = new Paint().setBlendMode(BlendMode.SRC)) {
            for (var tile : plan.tiles()) {
                if (tile.published || scheduled.put(tile, Boolean.TRUE) != null) continue;
                if (tile.image.peekPixels() != null) return null;
                writing.add(tile);
            }
            for (var tile : writing) {
                var image = tile.image;
                int width = image.getWidth(), height = image.getHeight();
                var backend = BackendRenderTarget.makeGL(width, height, 0, 0, tile.framebuffer, GL_RGBA8);
                backends.add(backend);
                var surface = Surface.wrapBackendRenderTarget(context, backend, SurfaceOrigin.BOTTOM_LEFT,
                        ColorType.RGBA_8888, image.getImageInfo().getColorSpace());
                if (surface == null) throw new IllegalStateException("Cannot wrap the native HUD row texture");
                surfaces.add(surface);
                Rect rect = Rect.makeWH(width, height);
                surface.getCanvas().drawImageRect(image, rect, rect, SamplingMode.DEFAULT, replace, true);
                context.flush(surface);
            }
            if (!writing.isEmpty() && !context.submit(false)) {
                throw new IllegalStateException("Skija did not submit the GPU HUD row textures");
            }
            int reused = 0;
            for (var tile : plan.tiles()) {
                if (tile.published) reused++;
            }
            writing.forEach(tile -> tile.published = true);
            return new NativeChatHud.GpuInkCounts(writing.size(), reused);
        } catch (RuntimeException | LinkageError unavailableTarget) {
            unavailable = true;
            invalidate();
            return null;
        } finally {
            for (var surface : surfaces) surface.close();
            for (var backend : backends) backend.close();
        }
    }

    int[] names(Plan plan) {
        return plan.tiles().stream().mapToInt(tile -> tile.texture).toArray();
    }

    void invalidate() {
        generation++;
        discard = true;
    }

    void release() {
        invalidate();
        if (ownerContext == 0 || ownerContext != GLFW.glfwGetCurrentContext()
                || NativeChatHud.currentCapabilities() == null) return;
        retireUnused(new IdentityHashMap<>());
        ownerContext = 0;
        unavailable = false;
    }

    private void retireUnused(IdentityHashMap<Image, Boolean> wanted) {
        tiles.entrySet().removeIf(entry -> {
            if (!discard && wanted.containsKey(entry.getKey())) return false;
            entry.getValue().delete();
            return true;
        });
        discard = false;
    }

    private static Tile allocate(Image source) {
        int oldTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
        int oldDraw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int oldUnpack = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        int texture = 0, framebuffer = 0;
        boolean complete = false;
        try {
            texture = glGenTextures();
            framebuffer = glGenFramebuffers();
            if (texture == 0 || framebuffer == 0) throw new IllegalStateException("Cannot allocate native HUD row");
            glBindTexture(GL_TEXTURE_2D, texture);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, source.getWidth(), source.getHeight(), 0,
                    GL_RGBA, GL_UNSIGNED_BYTE, 0L);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Native HUD row framebuffer is incomplete");
            }
            complete = true;
            return new Tile(texture, framebuffer, source);
        } finally {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, oldDraw);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, oldUnpack);
            glBindTexture(GL_TEXTURE_2D, oldTexture);
            if (!complete) {
                glDeleteFramebuffers(framebuffer);
                glDeleteTextures(texture);
            }
        }
    }
}
