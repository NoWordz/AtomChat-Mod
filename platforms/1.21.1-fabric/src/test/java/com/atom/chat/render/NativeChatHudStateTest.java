package com.atom.chat.render;

import com.atom.chat.util.GlTestEnvironment;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.DirectContext;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageInfo;
import io.github.humbleui.types.IRect;
import io.github.humbleui.types.Rect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.opengl.GL40C.*;

class NativeChatHudStateTest {
    private static final int SIZE = 32;
    private long owner, foreign;

    @BeforeEach void openGl() {
        GlTestEnvironment.requireWindowContext();
        assertTrue(GLFW.glfwInit());
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
        owner = openWindow();
        GLFW.glfwMakeContextCurrent(owner);
        GL.createCapabilities();
        glGetError();
    }

    @AfterEach void closeGl() {
        if (owner == 0) return;
        GLFW.glfwMakeContextCurrent(0);
        GL.setCapabilities(null);
        if (foreign != 0) GLFW.glfwDestroyWindow(foreign);
        GLFW.glfwDestroyWindow(owner);
        GLFW.glfwTerminate();
    }

    @Test void rejectsAdditionalColorOutputsAndHighestEnabledClipDistance() {
        var target = hostTarget();
        int second = texture();
        try {
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT1, GL_TEXTURE_2D, second, 0);
            assertTrue(NativeChatHud.supports(target), () -> hostState(target));
            int slot = glGetInteger(GL_MAX_DRAW_BUFFERS) - 1;
            int[] draws = new int[slot + 1];
            draws[0] = GL_COLOR_ATTACHMENT0;
            draws[slot] = GL_COLOR_ATTACHMENT1;
            glDrawBuffers(draws);
            assertFalse(NativeChatHud.supports(target));
            assertEquals(GL_COLOR_ATTACHMENT1, glGetInteger(GL_DRAW_BUFFER0 + slot));

            glDrawBuffer(GL_COLOR_ATTACHMENT0);
            int clip = GL_CLIP_DISTANCE0 + glGetInteger(GL_MAX_CLIP_DISTANCES) - 1;
            glEnable(clip);
            assertFalse(NativeChatHud.supports(target));
            assertTrue(glIsEnabled(clip));
            glDisable(clip);

            glPolygonMode(GL_FRONT_AND_BACK, GL_LINE);
            assertFalse(NativeChatHud.supports(target));
            glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
            assertTrue(NativeChatHud.supports(target), () -> hostState(target));
            assertEquals(GL_NO_ERROR, glGetError());
        } finally {
            glDeleteTextures(second);
            glDeleteFramebuffers(target.framebuffer());
            glDeleteTextures(target.colorTexture());
        }
    }

    @Test void retainsResourcesAcrossWrappersAndNeverDiscardsNamesInAForeignContext() throws Exception {
        var renderer = new NativeChatHud();
        var target = hostTarget();
        var clip = Rect.makeWH(SIZE, SIZE);
        try (var direct = DirectContext.makeGL(); var image = Image.makeRasterFromBytes(
                new ImageInfo(1, 1, ColorType.RGBA_8888, ColorAlphaType.PREMUL),
                new byte[] {127, 63, 42, (byte) 255}, 4)) {
            var quads = List.of(new NativeChatHud.Quad(image, new NativeChatHud.PixelRect(2, 3, 1, 1)));
            assertTrue(NativeChatHud.supports(target), () -> hostState(target));
            renderer.prepare(target, quads, clip, IRect.makeWH(SIZE, SIZE), direct);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, target.colorTexture());
            glActiveTexture(GL_TEXTURE3);
            assertTrue(renderer.present(target, quads, clip, () -> {}));
            assertEquals(GL_TEXTURE3, glGetInteger(GL_ACTIVE_TEXTURE));
            glActiveTexture(GL_TEXTURE0);
            assertEquals(target.colorTexture(), glGetInteger(GL_TEXTURE_BINDING_2D));

            int atlas = atlasTexture(renderer);
            assertTrue(glIsTexture(atlas));
            var initial = GL.getCapabilities();
            var replacement = GL.createCapabilities();
            assertNotSame(initial, replacement);
            renderer.prepare(target, quads, clip, IRect.makeWH(SIZE, SIZE), direct);
            assertTrue(renderer.present(target, quads, clip, () -> {}));
            assertEquals(atlas, atlasTexture(renderer));
            assertTrue(glIsTexture(atlas));

            foreign = openWindow();
            GLFW.glfwMakeContextCurrent(foreign);
            try {
                GL.createCapabilities();
                renderer.prepare(target, quads, clip, IRect.makeWH(SIZE, SIZE), null);
                assertFalse(renderer.present(target, quads, clip, () -> fail("painted a foreign context")));
                assertEquals(atlas, atlasTexture(renderer));
                // A capability wrapper alone must not be accepted as proof of ownership.
                GL.setCapabilities(replacement);
                renderer.release();
                assertEquals(atlas, atlasTexture(renderer));
            } finally {
                GLFW.glfwMakeContextCurrent(owner);
                GL.setCapabilities(replacement);
            }

            var finalWrapper = GL.createCapabilities();
            assertNotSame(replacement, finalWrapper);
            assertTrue(glIsTexture(atlas));
            renderer.release();
            assertFalse(glIsTexture(atlas));
            assertEquals(GL_NO_ERROR, glGetError());
        } finally {
            GLFW.glfwMakeContextCurrent(owner);
            GL.createCapabilities();
            renderer.release();
            glDeleteFramebuffers(target.framebuffer());
            glDeleteTextures(target.colorTexture());
        }
    }

    private static long openWindow() {
        long window = GLFW.glfwCreateWindow(SIZE, SIZE, "Native chat HUD state", 0, 0);
        assertNotEquals(0, window);
        return window;
    }

    private static int texture() {
        int texture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, SIZE, SIZE, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
        return texture;
    }

    private static NativeChatHud.Target hostTarget() {
        int framebuffer = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        int texture = texture();
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
        glDrawBuffer(GL_COLOR_ATTACHMENT0);
        glViewport(0, 0, SIZE, SIZE);
        assertEquals(GL_FRAMEBUFFER_COMPLETE, glCheckFramebufferStatus(GL_FRAMEBUFFER));
        return new NativeChatHud.Target(framebuffer, texture, SIZE, SIZE);
    }

    private static String hostState(NativeChatHud.Target target) {
        var gl = GL.getCapabilities();
        var details = new StringBuilder(glGetString(GL_VERSION))
                .append(" GLFW=").append(GLFW.glfwGetCurrentContext())
                .append(" caps=").append(gl.OpenGL32).append('/').append(gl.OpenGL33).append('/').append(gl.OpenGL40)
                .append('/').append(gl.GL_ARB_draw_buffers_blend).append('/').append(gl.GL_ARB_sampler_objects)
                .append(" framebuffer=").append(glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)).append('/').append(target.framebuffer())
                .append(" samples=").append(glGetInteger(GL_SAMPLES)).append(" draws=");
        for (int i = 0, count = glGetInteger(GL_MAX_DRAW_BUFFERS); i < count; i++) {
            details.append(glGetInteger(GL_DRAW_BUFFER0 + i)).append(',');
        }
        details.append(" clip=");
        for (int i = 0, count = glGetInteger(GL_MAX_CLIP_DISTANCES); i < count; i++) {
            details.append(glIsEnabled(GL_CLIP_DISTANCE0 + i)).append(',');
        }
        details.append(" blocked=");
        for (int state : new int[]{GL_SCISSOR_TEST, GL_STENCIL_TEST, GL_FRAMEBUFFER_SRGB,
                GL_COLOR_LOGIC_OP, GL_RASTERIZER_DISCARD}) {
            details.append(glIsEnabled(state)).append(',');
        }
        details.append(" attachment=");
        for (int attribute : new int[]{GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME, GL_FRAMEBUFFER_ATTACHMENT_COLOR_ENCODING,
                GL_FRAMEBUFFER_ATTACHMENT_COMPONENT_TYPE, GL_FRAMEBUFFER_ATTACHMENT_RED_SIZE,
                GL_FRAMEBUFFER_ATTACHMENT_GREEN_SIZE, GL_FRAMEBUFFER_ATTACHMENT_BLUE_SIZE, GL_FRAMEBUFFER_ATTACHMENT_ALPHA_SIZE}) {
            details.append(glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, attribute)).append(',');
        }
        try (var stack = MemoryStack.stackPush()) {
            var polygon = stack.ints(-1, -2);
            glGetIntegerv(GL_POLYGON_MODE, polygon);
            var viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, viewport);
            var mask = stack.malloc(4);
            glGetBooleani_v(GL_COLOR_WRITEMASK, 0, mask);
            return details.append(" polygon=").append(polygon.get(0)).append(',').append(polygon.get(1))
                    .append(" viewport=").append(viewport.get(0)).append(',').append(viewport.get(1))
                    .append(',').append(viewport.get(2)).append(',').append(viewport.get(3))
                    .append(" mask=").append(mask.get(0)).append(',').append(mask.get(1))
                    .append(',').append(mask.get(2)).append(',').append(mask.get(3)).toString();
        }
    }

    private static int atlasTexture(NativeChatHud renderer) throws ReflectiveOperationException {
        var field = NativeChatHud.class.getDeclaredField("texture");
        field.setAccessible(true);
        return field.getInt(renderer);
    }
}
