package com.atom.chat.render;

import com.atom.chat.ui.ChatShortcutHint;
import com.atom.chat.util.GlTestEnvironment;
import io.github.humbleui.skija.BackendRenderTarget;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorSpace;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.DirectContext;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageInfo;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.skija.SurfaceOrigin;
import io.github.humbleui.types.Rect;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.opengl.GL40C.*;

class GlHudHintTest {
    private static final int SIZE = 64;

    @Test void theShortcutBlitMatchesSkijaAndRestoresTheUsualHostState() {
        GlTestEnvironment.requireWindowContext();
        assertTrue(GLFW.glfwInit());
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 4);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 0);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
        long window = GLFW.glfwCreateWindow(SIZE, SIZE, "AtomChat HUD raster comparison", 0L, 0L);
        assertNotEquals(0L, window);
        try {
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();
            int texture = glGenTextures();
            int framebuffer = glGenFramebuffers();
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, SIZE, SIZE, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
            glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            assertEquals(GL_FRAMEBUFFER_COMPLETE, glCheckFramebufferStatus(GL_FRAMEBUFFER));
            var fast = new GlHudHint();
            try (var image = sample(); var context = DirectContext.makeGL();
                 var backend = BackendRenderTarget.makeGL(SIZE, SIZE, 0, 0, framebuffer, GL_RGBA8);
                 var surface = Surface.wrapBackendRenderTarget(context, backend,
                         SurfaceOrigin.BOTTOM_LEFT, ColorType.RGBA_8888, ColorSpace.getSRGB())) {
                for (float backgroundAlpha : new float[]{0F, 1F}) {
                    clear(framebuffer, backgroundAlpha);
                    context.resetGLAll();
                    var box = Rect.makeXYWH(13, 17, 4, 4);
                    surface.getCanvas().drawImageRect(image, Rect.makeWH(4, 4), box, SamplingMode.LINEAR, null, false);
                    context.flushAndSubmit(surface, true);
                    byte[] expected = read(framebuffer);
                    clear(framebuffer, backgroundAlpha);
                    glEnable(GL_DEPTH_TEST);
                    glEnable(GL_CULL_FACE);
                    glDisablei(GL_BLEND, 0);
                    glActiveTexture(GL_TEXTURE3);
                    assertTrue(fast.draw(new ChatShortcutHint.Raster(image, box, 1F), framebuffer, SIZE, SIZE, 1F));
                    assertTrue(glIsEnabled(GL_DEPTH_TEST));
                    assertTrue(glIsEnabled(GL_CULL_FACE));
                    assertFalse(glIsEnabledi(GL_BLEND, 0));
                    assertEquals(GL_TEXTURE3, glGetInteger(GL_ACTIVE_TEXTURE));
                    assertEquals(GL_NO_ERROR, glGetError());
                    assertArrayEquals(expected, read(framebuffer));
                    glPolygonMode(GL_FRONT_AND_BACK, GL_LINE);
                    try {
                        assertFalse(fast.draw(new ChatShortcutHint.Raster(image, box, 1F), framebuffer, SIZE, SIZE, 1F));
                        assertArrayEquals(expected, read(framebuffer));
                    } finally {
                        glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
                    }
                }
            } finally {
                fast.release();
                glDeleteFramebuffers(framebuffer);
                glDeleteTextures(texture);
            }
        } finally {
            GLFW.glfwMakeContextCurrent(0L);
            GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
        }
    }

    private static Image sample() {
        byte[] data = new byte[4 * 4 * 4];
        for (int i = 0; i < 16; i++) {
            int a = i * 17;
            data[4 * i] = (byte) a;
            data[4 * i + 1] = (byte) (a / 3);
            data[4 * i + 2] = (byte) (a / 2);
            data[4 * i + 3] = (byte) a;
        }
        return Image.makeRasterFromBytes(new ImageInfo(4, 4, ColorType.RGBA_8888, ColorAlphaType.PREMUL), data, 16L);
    }

    private static void clear(int framebuffer, float alpha) {
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        glViewport(0, 0, SIZE, SIZE);
        glDisable(GL_SCISSOR_TEST);
        glDisable(GL_STENCIL_TEST);
        glColorMask(true, true, true, true);
        glClearColor(0.25F, 0.5F, 0.125F, alpha);
        glClear(GL_COLOR_BUFFER_BIT);
    }

    private static byte[] read(int framebuffer) {
        try (var stack = MemoryStack.stackPush()) {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, framebuffer);
            var bytes = stack.malloc(SIZE * SIZE * 4);
            glReadPixels(0, 0, SIZE, SIZE, GL_RGBA, GL_UNSIGNED_BYTE, bytes);
            byte[] data = new byte[bytes.remaining()];
            bytes.get(data);
            return data;
        }
    }
}
