package com.atom.chat.render;

import com.atom.chat.util.GlTestEnvironment;
import io.github.humbleui.skija.BackendRenderTarget;
import io.github.humbleui.skija.BackendTexture;
import io.github.humbleui.skija.Bitmap;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorSpace;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.DirectContext;
import io.github.humbleui.skija.GLTextureInfo;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageFilter;
import io.github.humbleui.skija.ImageInfo;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.skija.SurfaceOrigin;
import io.github.humbleui.types.RRect;
import io.github.humbleui.types.Rect;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.opengl.GL30C.*;

/** Exact producer and borrowing discriminator. The readbacks belong only to this test. */
class NativeChatHudOwnedInkTest {
    private static final int WIDTH = 95, HEIGHT = 71;
    private static final float DENSITY = 1.5F;
    private static final int[] ALPHAS = {0, 1, 63, 127, 254, 255};
    private static final ChatHudRasterCache.PixelGrid GRID = new ChatHudRasterCache.PixelGrid(DENSITY, 0, 0);

    private record Row(float x, float y, int color, Object key) {
        Row(float x, float y, int color) { this(x, y, color, new Object()); }

        void paint(Canvas canvas, float left, float top) {
            try (var fill = new Paint().setColor(color).setAntiAlias(true);
                 var shadowFilter = ImageFilter.makeDropShadowOnly(0F, 1F, .65F, .65F, 0x80593821);
                 var shadow = new Paint().setColor(0xCCFFFFFF).setAntiAlias(true).setImageFilter(shadowFilter)) {
                var shape = RRect.makeXYWH(left + .2F, top + .35F, 17.7F, 6.9F, 2F);
                canvas.drawRRect(shape, shadow);
                canvas.drawRRect(shape, fill);
                fill.setColor(0x9F291BC0);
                canvas.drawRect(Rect.makeXYWH(left + 1.35F, top + 1.2F, 6.4F, 3.85F), fill);
            }
        }
    }

    private record GlTarget(int texture, int framebuffer, int width, int height) implements AutoCloseable {
        static GlTarget create(int width, int height) {
            int texture = glGenTextures();
            int framebuffer = glGenFramebuffers();
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
            glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            assertEquals(GL_FRAMEBUFFER_COMPLETE, glCheckFramebufferStatus(GL_FRAMEBUFFER));
            assertEquals(0, glGetInteger(GL_SAMPLES));
            return new GlTarget(texture, framebuffer, width, height);
        }

        BackendRenderTarget wrap() {
            return BackendRenderTarget.makeGL(width, height, 0, 0, framebuffer, GL_RGBA8);
        }

        byte[] read(boolean topFirst) {
            try (var stack = MemoryStack.stackPush()) {
                glBindFramebuffer(GL_READ_FRAMEBUFFER, framebuffer);
                glReadBuffer(GL_COLOR_ATTACHMENT0);
                var data = stack.malloc(width * height * 4);
                glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, data);
                var result = new byte[data.remaining()];
                if (!topFirst) {
                    data.get(result);
                } else {
                    for (int y = 0; y < height; y++) {
                        data.get((height - 1 - y) * width * 4, result, y * width * 4, width * 4);
                    }
                }
                return result;
            }
        }

        @Override public void close() {
            glDeleteFramebuffers(framebuffer);
            glDeleteTextures(texture);
        }
    }

    @Test void ownedTileMustMatchCompatibleInkAndBorrowBackInOriginalOrder() {
        GlTestEnvironment.requireWindowContext();
        assertTrue(GLFW.glfwInit());
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
        long window = GLFW.glfwCreateWindow(WIDTH, HEIGHT, "Owned HUD ink", 0, 0);
        assertNotEquals(0, window);
        try {
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();
            glGetError();
            compare();
        } finally {
            GLFW.glfwMakeContextCurrent(0);
            GL.setCapabilities(null);
            GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
        }
    }

    private static void compare() {
        var first = new Row(8.15F, 9.37F, 0xCBEA6232);
        var second = new Row(15.25F, 13.71F, 0x9636A4F2);
        var legacy = new ChatHudRasterCache(2, 3F);
        try (var host = GlTarget.create(WIDTH, HEIGHT);
             var context = DirectContext.makeGL();
             var backend = host.wrap();
             var surface = Surface.wrapBackendRenderTarget(context, backend, SurfaceOrigin.BOTTOM_LEFT,
                     ColorType.RGBA_8888, ColorSpace.getSRGB())) {
            try {
                seed(host, context);
                byte[] background = host.read(false);
                context.resetGLAll();
                Canvas canvas = surface.getCanvas();
                int save = canvas.save();
                canvas.scale(DENSITY, DENSITY);
                var firstInset = reference(legacy, first, canvas, surface);
                var secondInset = reference(legacy, second, canvas, surface);
                canvas.restoreToCount(save);
                context.flushAndSubmit(surface, true);
                byte[] expected = host.read(false);
                assertFalse(java.util.Arrays.equals(background, expected), "Reference rows did not change the host");
                context.resetGLAll();

                Image firstImage = legacy.get(first.key());
                Image secondImage = legacy.get(second.key());
                assertNull(firstImage.peekPixels(), "Expected the normal GPU-compatible row producer");
                assertNull(secondImage.peekPixels(), "Expected the normal GPU-compatible row producer");
                byte[] firstRgba = rgba(firstImage, context);
                byte[] secondRgba = rgba(secondImage, context);
                try (var firstTile = GlTarget.create(firstImage.getWidth(), firstImage.getHeight());
                     var secondTile = GlTarget.create(secondImage.getWidth(), secondImage.getHeight())) {
                    context.resetGLAll();
                    bakeOwned(firstTile, first, firstInset, firstImage.getImageInfo(), context);
                    bakeOwned(secondTile, second, secondInset, secondImage.getImageInfo(), context);
                    assertArrayEquals(firstRgba, firstTile.read(true), "first producer tile");
                    assertArrayEquals(secondRgba, secondTile.read(true), "second producer tile");
                    seed(host, context);
                    try (var a = borrow(firstTile, firstImage.getImageInfo(), context);
                         var b = borrow(secondTile, secondImage.getImageInfo(), context)) {
                        int reuse = canvas.save();
                        canvas.scale(DENSITY, DENSITY);
                        drawBorrowed(canvas, a, legacy.existingAligned(first.key(), first.x(), first.y(), GRID, false));
                        drawBorrowed(canvas, b, legacy.existingAligned(second.key(), second.x(), second.y(), GRID, false));
                        canvas.restoreToCount(reuse);
                        context.flushAndSubmit(surface, true);
                        assertArrayEquals(expected, host.read(false), "same ordered blend over the asymmetric RGBA host");
                    }
                }
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                legacy.clear();
            }
        }
    }

    private record Inset(float x, float y) {}

    private static Inset reference(ChatHudRasterCache cache, Row row, Canvas canvas, Surface host) {
        var offset = new Inset[1];
        assertTrue(cache.drawAligned(canvas, row.key(), row.x(), row.y(), 20, 9, GRID,
                (w, h) -> SkiaGraphics.createInkSurface(host, w, h), false, (ink, x, y) -> {
                    offset[0] = new Inset(x, y);
                    row.paint(ink, x, y);
                }));
        assertNotNull(offset[0]);
        return offset[0];
    }

    private static void bakeOwned(GlTarget target, Row row, Inset inset, ImageInfo info, DirectContext context) {
        try (var backend = target.wrap();
             var surface = Surface.wrapBackendRenderTarget(context, backend, SurfaceOrigin.BOTTOM_LEFT,
                     info.getColorType(), info.getColorSpace())) {
            assertNotNull(surface, "The backend must accept the original compatible-surface format");
            assertEquals(info.getColorType(), surface.getImageInfo().getColorType());
            assertEquals(ColorAlphaType.PREMUL, surface.getImageInfo().getColorAlphaType());
            Canvas canvas = surface.getCanvas();
            canvas.clear(0);
            canvas.scale(DENSITY, DENSITY);
            row.paint(canvas, inset.x(), inset.y());
            context.flushAndSubmit(surface, true);
        }
    }

    private static Image borrow(GlTarget target, ImageInfo info, DirectContext context) {
        try (var texture = BackendTexture.makeGL(target.width(), target.height(), false,
                new GLTextureInfo(GL_TEXTURE_2D, target.texture(), GL_RGBA8))) {
            return Image.borrowTextureFrom(context, texture, SurfaceOrigin.BOTTOM_LEFT, info.getColorType(),
                    ColorAlphaType.PREMUL, info.getColorSpace(), () -> {});
        }
    }

    private static void drawBorrowed(Canvas canvas, Image borrowed, ChatHudRasterCache.AlignedImage reference) {
        assertNotNull(reference);
        canvas.drawImageRect(borrowed, Rect.makeWH(borrowed.getWidth(), borrowed.getHeight()),
                reference.bounds(), SamplingMode.DEFAULT, null, false);
    }

    private static byte[] rgba(Image image, DirectContext context) {
        try (var bitmap = new Bitmap()) {
            assertTrue(bitmap.allocPixels(new ImageInfo(image.getWidth(), image.getHeight(),
                    ColorType.RGBA_8888, ColorAlphaType.PREMUL)));
            assertTrue(image.readPixels(context, bitmap, 0, 0, false));
            return bitmap.readPixels();
        }
    }

    private static void seed(GlTarget host, DirectContext context) {
        try (var stack = MemoryStack.stackPush()) {
            var bytes = stack.malloc(WIDTH * HEIGHT * 4);
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    bytes.put((byte) (17 + (37 * x + 19 * y) % 239));
                    bytes.put((byte) (11 + (5 * x + 103 * y) % 245));
                    bytes.put((byte) (29 + (71 * x + 53 * y) % 227));
                    bytes.put((byte) ALPHAS[(x + 3 * y) % ALPHAS.length]);
                }
            }
            bytes.flip();
            glBindTexture(GL_TEXTURE_2D, host.texture());
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, WIDTH, HEIGHT, GL_RGBA, GL_UNSIGNED_BYTE, bytes);
            context.resetGLAll();
        }
    }
}
