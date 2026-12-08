package com.atom.chat.render;

import com.atom.chat.util.GlTestEnvironment;
import io.github.humbleui.skija.BackendRenderTarget;
import io.github.humbleui.skija.BackendTexture;
import io.github.humbleui.skija.Bitmap;
import io.github.humbleui.skija.BlendMode;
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
import java.util.List;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.opengl.GL40C.*;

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

    @Test void directlyBakedTilesMatchAndPresentInOriginalOrder() {
        run(true);
    }

    @Test void gpuMaterializedExistingInkMatchesAndPresentsInOriginalOrder() {
        run(false);
    }

    @Test void productionTilesReuseTheSameImageAndRejectRetiredPlans() {
        runInContext(NativeChatHudOwnedInkTest::verifyTileLifetime);
    }

    private static void run(boolean bakeDirectly) {
        runInContext(() -> compare(bakeDirectly));
    }

    private static void runInContext(Runnable test) {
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
            test.run();
        } finally {
            GLFW.glfwMakeContextCurrent(0);
            GL.setCapabilities(null);
            GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
        }
    }

    private static void verifyTileLifetime() {
        var cache = new NativeChatHudGpuRows();
        try (var target = GlTarget.create(WIDTH, HEIGHT);
             var direct = DirectContext.makeGL();
             var first = solidGpuImage(direct, 0xFFA0183B);
             var oldSecond = solidGpuImage(direct, 0xFF05AC55);
             var newSecond = solidGpuImage(direct, 0xDDA83B48)) {
            try {
                var firstPlan = List.of(new NativeChatHud.Quad(first, new NativeChatHud.PixelRect(3, 7, 8, 8)),
                        new NativeChatHud.Quad(oldSecond, new NativeChatHud.PixelRect(4, 18, 8, 8)));
                var host = new NativeChatHud.Target(target.framebuffer(), target.texture(), WIDTH, HEIGHT);
                var primed = cache.plan(host, firstPlan);
                assertNotNull(primed);
                assertEquals(new NativeChatHud.GpuInkCounts(2, 0, 1), cache.publish(primed, firstPlan, direct));

                var secondPlan = List.of(new NativeChatHud.Quad(first, new NativeChatHud.PixelRect(4, 6, 8, 8)),
                        new NativeChatHud.Quad(newSecond, new NativeChatHud.PixelRect(4, 18, 8, 8)));
                var next = cache.plan(host, secondPlan);
                assertNotNull(next);
                assertEquals(primed.texture(), next.texture(), "the atlas remains resident");
                assertEquals(primed.offsets()[0], next.offsets()[0], "unchanged source keeps its slot");
                assertNull(cache.publish(primed, firstPlan, direct), "a retired plan cannot publish over new slots");
                assertEquals(new NativeChatHud.GpuInkCounts(1, 1, 1), cache.publish(next, secondPlan, direct));
                assertEquals(new NativeChatHud.GpuInkCounts(0, 2, 0), cache.publish(next, secondPlan, direct));
                assertTrue(glIsTexture(next.texture()));
                cache.invalidate();
                assertNull(cache.publish(next, secondPlan, direct), "a renderer generation change invalidates unconsumed plans");
                cache.release();
                assertFalse(glIsTexture(next.texture()), "the owner context releases the atlas");
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                cache.release();
            }
        }
    }

    private static Image solidGpuImage(DirectContext direct, int color) {
        try (var surface = Surface.makeRenderTarget(direct, false, ImageInfo.makeN32Premul(8, 8),
                0, SurfaceOrigin.BOTTOM_LEFT, null)) {
            surface.getCanvas().clear(color);
            var image = surface.makeImageSnapshot();
            assertNull(image.peekPixels());
            return image;
        }
    }

    private static void compare(boolean bakeDirectly) {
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
                var firstInfo = ownedFormat(firstImage.getImageInfo(), bakeDirectly);
                var secondInfo = ownedFormat(secondImage.getImageInfo(), bakeDirectly);
                try (var firstTile = GlTarget.create(firstImage.getWidth(), firstImage.getHeight());
                     var secondTile = GlTarget.create(secondImage.getWidth(), secondImage.getHeight());
                     var firstBackend = firstTile.wrap();
                     var secondBackend = secondTile.wrap()) {
                    seed(host, context);
                    try (var firstSurface = wrapOwned(context, firstBackend, firstInfo);
                         var secondSurface = wrapOwned(context, secondBackend, secondInfo)) {
                        produce(firstSurface, first, firstInset, firstImage, bakeDirectly);
                        produce(secondSurface, second, secondInset, secondImage, bakeDirectly);
                        context.flush(firstSurface);
                        context.flush(secondSurface);
                        assertTrue(context.submit(false), "The producer must submit without a CPU wait");
                    }

                    var firstReference = legacy.existingAligned(first.key(), first.x(), first.y(), GRID, false);
                    var secondReference = legacy.existingAligned(second.key(), second.x(), second.y(), GRID, false);
                    presentOwned(host, firstTile, firstReference, secondTile, secondReference);
                    byte[] nativeFinal = host.read(false);
                    byte[] gpuFirst = firstTile.read(true), gpuSecond = secondTile.read(true);

                    seed(host, context);
                    byte[] borrowedFinal;
                    try (var a = borrow(firstTile, firstInfo, context);
                         var b = borrow(secondTile, secondInfo, context)) {
                        int reuse = canvas.save();
                        canvas.scale(DENSITY, DENSITY);
                        drawBorrowed(canvas, a, firstReference);
                        drawBorrowed(canvas, b, secondReference);
                        canvas.restoreToCount(reuse);
                        context.flushAndSubmit(surface, true);
                        borrowedFinal = host.read(false);
                    }
                    assertAll(
                            () -> assertArrayEquals(firstRgba, gpuFirst, "first producer tile"),
                            () -> assertArrayEquals(secondRgba, gpuSecond, "second producer tile"),
                            () -> assertArrayEquals(expected, nativeFinal, "native ordered blend after GPU-only handoff"),
                            () -> assertArrayEquals(expected, borrowedFinal, "borrowed texture ordered blend"));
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

    private static ImageInfo ownedFormat(ImageInfo reference, boolean bakeDirectly) {
        if (bakeDirectly) return reference;
        return new ImageInfo(reference.getWidth(), reference.getHeight(),
                ColorType.RGBA_8888, ColorAlphaType.PREMUL, reference.getColorSpace());
    }

    private static Surface wrapOwned(DirectContext context, BackendRenderTarget backend, ImageInfo info) {
        var surface = Surface.wrapBackendRenderTarget(context, backend, SurfaceOrigin.BOTTOM_LEFT,
                info.getColorType(), info.getColorSpace());
        assertNotNull(surface, "The backend must accept the requested tile format");
        assertEquals(info.getColorType(), surface.getImageInfo().getColorType());
        assertEquals(ColorAlphaType.PREMUL, surface.getImageInfo().getColorAlphaType());
        return surface;
    }

    private static void produce(Surface surface, Row row, Inset inset, Image source, boolean bakeDirectly) {
        Canvas canvas = surface.getCanvas();
        canvas.clear(0);
        if (bakeDirectly) {
            canvas.scale(DENSITY, DENSITY);
            row.paint(canvas, inset.x(), inset.y());
        } else {
            Rect rect = Rect.makeWH(source.getWidth(), source.getHeight());
            try (var replace = new Paint().setBlendMode(BlendMode.SRC)) {
                canvas.drawImageRect(source, rect, rect, SamplingMode.DEFAULT, replace, true);
            }
        }
    }

    private static void presentOwned(GlTarget host, GlTarget first, ChatHudRasterCache.AlignedImage firstReference,
                                     GlTarget second, ChatHudRasterCache.AlignedImage secondReference) {
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, host.framebuffer());
        glDrawBuffer(GL_COLOR_ATTACHMENT0);
        glViewport(0, 0, host.width(), host.height());
        glDisable(GL_SCISSOR_TEST);
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_FRAMEBUFFER_SRGB);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        glDisable(GL_DITHER);
        glColorMask(true, true, true, true);
        glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
        assertTrue(NativeChatHud.supports(new NativeChatHud.Target(host.framebuffer(), host.texture(), WIDTH, HEIGHT)));
        int vertex = compile(GL_VERTEX_SHADER, """
                #version 150
                uniform ivec2 viewportSize;
                uniform ivec4 bounds;
                void main() {
                    vec2 corner = vec2(gl_VertexID & 1, gl_VertexID >> 1);
                    vec2 p = vec2(bounds.xy) + corner * vec2(bounds.zw);
                    gl_Position = vec4(p.x * 2.0 / float(viewportSize.x) - 1.0,
                                       1.0 - p.y * 2.0 / float(viewportSize.y), 0.0, 1.0);
                }
                """);
        int fragment = 0, program = 0, vao = 0;
        try {
            fragment = compile(GL_FRAGMENT_SHADER, """
                    #version 150
                    uniform ivec2 viewportSize;
                    uniform ivec4 bounds;
                    uniform sampler2D ink;
                    out vec4 color;
                    void main() {
                        ivec2 pixel = ivec2(gl_FragCoord.xy);
                        pixel.y = viewportSize.y - 1 - pixel.y;
                        ivec2 local = pixel - bounds.xy;
                        // Skija wrote logical top to the highest row of the owned GL tile.
                        color = texelFetch(ink, ivec2(local.x, bounds.w - 1 - local.y), 0);
                    }
                    """);
            program = glCreateProgram();
            glAttachShader(program, vertex);
            glAttachShader(program, fragment);
            glLinkProgram(program);
            assertEquals(GL_TRUE, glGetProgrami(program, GL_LINK_STATUS), glGetProgramInfoLog(program));
            vao = glGenVertexArrays();
            glBindVertexArray(vao);
            glUseProgram(program);
            glUniform2i(glGetUniformLocation(program, "viewportSize"), host.width(), host.height());
            int bounds = glGetUniformLocation(program, "bounds");
            glActiveTexture(GL_TEXTURE0);
            glBindSampler(0, 0);
            glEnablei(GL_BLEND, 0);
            glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
            glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            drawNative(first, firstReference, bounds);
            drawNative(second, secondReference, bounds);
        } finally {
            glUseProgram(0);
            glBindVertexArray(0);
            glDeleteVertexArrays(vao);
            glDeleteProgram(program);
            glDeleteShader(fragment);
            glDeleteShader(vertex);
        }
    }

    private static void drawNative(GlTarget tile, ChatHudRasterCache.AlignedImage reference, int uniform) {
        assertNotNull(reference);
        var rect = NativeChatHud.PixelRect.aligned(reference.bounds(), DENSITY, tile.width(), tile.height());
        assertNotNull(rect);
        glBindTexture(GL_TEXTURE_2D, tile.texture());
        glUniform4i(uniform, rect.left(), rect.top(), rect.width(), rect.height());
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
    }

    private static int compile(int type, String code) {
        int shader = glCreateShader(type);
        glShaderSource(shader, code);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) != GL_TRUE) {
            String reason = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            fail(reason);
        }
        return shader;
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
