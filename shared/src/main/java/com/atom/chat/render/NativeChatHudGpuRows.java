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
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;

import static org.lwjgl.opengl.GL30C.*;

/** Owns one optional RGBA8 atlas. The original raster cache still owns the exact-phase source images. */
final class NativeChatHudGpuRows {
    private static final int PIXEL_BUDGET = 3_145_728;

    record Plan(long generation, List<NativeChatHud.Quad> quads, List<Slot> slots,
                int texture, int atlasHeight) {
        int[] offsets() {
            return slots.stream().mapToInt(slot -> slot.y).toArray();
        }
    }

    private record Atlas(int texture, int framebuffer, int width, int height) {
        void delete() {
            glDeleteFramebuffers(framebuffer);
            glDeleteTextures(texture);
        }
    }

    private static final class Slot {
        final Image image;
        final int y;
        boolean published;

        Slot(Image image, int y) {
            this.image = image;
            this.y = y;
        }

        int bottom() {
            return y + image.getHeight();
        }
    }

    private final IdentityHashMap<Image, Slot> slots = new IdentityHashMap<>();
    private Atlas atlas;
    private long ownerContext, generation;
    private boolean discard, unavailable;

    Plan plan(NativeChatHud.Target target, List<NativeChatHud.Quad> quads) {
        long active = GLFW.glfwGetCurrentContext();
        if (unavailable || active == 0 || ownerContext != 0 && ownerContext != active
                || NativeChatHud.currentCapabilities() == null) return null;
        ownerContext = active;
        generation++;
        var wanted = new IdentityHashMap<Image, Boolean>();
        int requiredWidth = 0, requiredHeight = 0;
        for (var quad : quads) {
            if (wanted.put(quad.image(), Boolean.TRUE) == null) {
                requiredWidth = Math.max(requiredWidth, quad.rectangle().width());
                requiredHeight += quad.rectangle().height();
            }
        }
        if (requiredWidth <= 0 || requiredHeight <= 0 || (long) requiredWidth * requiredHeight > PIXEL_BUDGET) {
            return null;
        }
        try {
            if (atlas == null) {
                int limit = glGetInteger(GL_MAX_TEXTURE_SIZE);
                int width = Math.min(limit, Math.max(target.width(), requiredWidth));
                int height = Math.min(limit, PIXEL_BUDGET / width);
                if (requiredWidth > width || requiredHeight > height) return null;
                atlas = allocate(width, height);
            }
        } catch (RuntimeException | LinkageError unavailableTarget) {
            unavailable = true;
            return null;
        }
        if (requiredWidth > atlas.width() || requiredHeight > atlas.height()) return null;

        // Do not move live hits to make space. On fragmentation the ordinary Skija path still draws.
        var planned = new IdentityHashMap<Image, Slot>();
        if (!discard) {
            for (var image : wanted.keySet()) {
                var slot = slots.get(image);
                if (slot != null) planned.put(image, slot);
            }
        }
        var occupied = new ArrayList<>(planned.values());
        var ordered = new ArrayList<Slot>(quads.size());
        for (var quad : quads) {
            var slot = planned.get(quad.image());
            if (slot == null) {
                int y = firstGap(occupied, quad.rectangle().height(), atlas.height());
                if (y < 0) return null;
                slot = new Slot(quad.image(), y);
                occupied.add(slot);
                planned.put(quad.image(), slot);
            }
            ordered.add(slot);
        }
        slots.clear();
        slots.putAll(planned);
        discard = false;
        return new Plan(generation, List.copyOf(quads), List.copyOf(ordered), atlas.texture(), atlas.height());
    }

    private static int firstGap(List<Slot> occupied, int height, int capacity) {
        occupied.sort(Comparator.comparingInt(slot -> slot.y));
        int y = 0;
        for (var slot : occupied) {
            if (slot.y - y >= height) return y;
            y = slot.bottom();
        }
        return capacity - y >= height ? y : -1;
    }

    NativeChatHud.GpuInkCounts publish(Plan plan, List<NativeChatHud.Quad> current, DirectContext context) {
        if (plan.generation() != generation || ownerContext != GLFW.glfwGetCurrentContext()
                || !NativeChatHud.sameQuads(plan.quads(), current) || context == null) return null;
        var writing = new ArrayList<Slot>();
        var scheduled = new IdentityHashMap<Slot, Boolean>();
        int reused = 0;
        for (var slot : plan.slots()) {
            if (slot.published) {
                reused++;
            } else if (scheduled.put(slot, Boolean.TRUE) == null) {
                // The atlas has no color space. Keep differently tagged or CPU-backed sources on the old route.
                if (slot.image.getImageInfo().getColorSpace() != null || slot.image.peekPixels() != null) return null;
                writing.add(slot);
            }
        }
        if (writing.isEmpty()) return new NativeChatHud.GpuInkCounts(0, reused, 0);

        try (var backend = BackendRenderTarget.makeGL(atlas.width(), atlas.height(), 0, 0, atlas.framebuffer(), GL_RGBA8);
             var surface = Surface.wrapBackendRenderTarget(context, backend, SurfaceOrigin.BOTTOM_LEFT,
                     ColorType.RGBA_8888, null);
             var replace = new Paint().setBlendMode(BlendMode.SRC)) {
            if (surface == null) throw new IllegalStateException("Cannot wrap the native HUD atlas");
            for (var slot : writing) {
                var image = slot.image;
                int width = image.getWidth(), height = image.getHeight();
                surface.getCanvas().drawImageRect(image, Rect.makeWH(width, height),
                        Rect.makeXYWH(0, slot.y, width, height), SamplingMode.DEFAULT, replace, true);
            }
            context.flush(surface);
            if (!context.submit(false)) throw new IllegalStateException("Skija did not submit the GPU HUD atlas");
            writing.forEach(slot -> slot.published = true);
            return new NativeChatHud.GpuInkCounts(writing.size(), reused, 1);
        } catch (RuntimeException | LinkageError unavailableTarget) {
            unavailable = true;
            invalidate();
            return null;
        }
    }

    void invalidate() {
        generation++;
        discard = true;
    }

    void release() {
        invalidate();
        if (ownerContext == 0 || ownerContext != GLFW.glfwGetCurrentContext()
                || NativeChatHud.currentCapabilities() == null) return;
        if (atlas != null) atlas.delete();
        atlas = null;
        slots.clear();
        ownerContext = 0;
        unavailable = false;
    }

    private static Atlas allocate(int width, int height) {
        int oldTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
        int oldDraw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int oldUnpack = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        int texture = 0, framebuffer = 0;
        boolean complete = false;
        try {
            texture = glGenTextures();
            framebuffer = glGenFramebuffers();
            if (texture == 0 || framebuffer == 0) throw new IllegalStateException("Cannot allocate native HUD atlas");
            glBindTexture(GL_TEXTURE_2D, texture);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Native HUD atlas framebuffer is incomplete");
            }
            complete = true;
            return new Atlas(texture, framebuffer, width, height);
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
