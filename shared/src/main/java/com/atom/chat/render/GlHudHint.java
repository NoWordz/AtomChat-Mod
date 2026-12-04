package com.atom.chat.render;

import com.atom.chat.ui.ChatShortcutHint;
import io.github.humbleui.skija.Bitmap;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageInfo;
import org.lwjgl.opengl.ARBDrawBuffersBlend;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.opengl.GL40C.*;

/** Presents the already-rasterized shortcut without opening another Skija pass. */
public final class GlHudHint {
    private static final String VERTEX = """
            #version 150
            uniform vec4 bounds;
            out vec2 uv;
            void main() {
                uv = vec2(gl_VertexID & 1, gl_VertexID >> 1);
                vec2 xy = (bounds.xy + uv * bounds.zw) * 2.0 - 1.0;
                gl_Position = vec4(xy.x, -xy.y, 0.0, 1.0);
            }
            """;
    private static final String FRAGMENT = """
            #version 150
            uniform sampler2D pixels;
            in vec2 uv;
            out vec4 color;
            void main() { color = texture(pixels, uv); }
            """;

    private GLCapabilities context;
    private Image uploaded;
    private int program, boundsUniform, vao, texture;
    private boolean unavailable;

    public boolean draw(ChatShortcutHint.Raster raster, int framebuffer, int width, int height, float scale) {
        if (!RenderBatching.enabled() || raster == null || raster.alpha() != 1F || width <= 0 || height <= 0) return false;
        GLCapabilities capabilities = GL.getCapabilities();
        if ((!capabilities.OpenGL40 && !capabilities.GL_ARB_draw_buffers_blend)
                || (!capabilities.OpenGL33 && !capabilities.GL_ARB_sampler_objects)
                || glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) != framebuffer
                || glIsEnabled(GL_SCISSOR_TEST) || glIsEnabled(GL_STENCIL_TEST)
                || glIsEnabled(GL_FRAMEBUFFER_SRGB) || glIsEnabled(GL_COLOR_LOGIC_OP)
                || glIsEnabled(GL_RASTERIZER_DISCARD)) return false;
        try (var stack = MemoryStack.stackPush()) {
            var viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, viewport);
            if (viewport.get(0) != 0 || viewport.get(1) != 0
                    || viewport.get(2) != width || viewport.get(3) != height) return false;
            var polygon = stack.ints(GL_FILL, GL_FILL);
            glGetIntegerv(GL_POLYGON_MODE, polygon);
            if (polygon.get(0) != GL_FILL || polygon.get(1) != GL_FILL) return false;
            var color = stack.malloc(4);
            glGetBooleani_v(GL_COLOR_WRITEMASK, 0, color);
            if (color.get(0) == 0 || color.get(1) == 0 || color.get(2) == 0 || color.get(3) == 0) return false;
        }
        if (context != capabilities) {
            context = capabilities;
            program = vao = texture = 0;
            uploaded = null;
            unavailable = false;
        }
        if (unavailable) return false;

        int oldProgram = glGetInteger(GL_CURRENT_PROGRAM);
        int oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int oldActive = glGetInteger(GL_ACTIVE_TEXTURE);
        int oldSampler = glGetIntegeri(GL_SAMPLER_BINDING, 0);
        boolean depth = glIsEnabled(GL_DEPTH_TEST);
        boolean cull = glIsEnabled(GL_CULL_FACE);
        boolean blend = glIsEnabledi(GL_BLEND, 0);
        int src = glGetIntegeri(GL_BLEND_SRC_RGB, 0);
        int dst = glGetIntegeri(GL_BLEND_DST_RGB, 0);
        int srcAlpha = glGetIntegeri(GL_BLEND_SRC_ALPHA, 0);
        int dstAlpha = glGetIntegeri(GL_BLEND_DST_ALPHA, 0);
        int eq = glGetIntegeri(GL_BLEND_EQUATION_RGB, 0);
        int eqAlpha = glGetIntegeri(GL_BLEND_EQUATION_ALPHA, 0);
        glActiveTexture(GL_TEXTURE0);
        int oldTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
        try {
            if (program == 0) initialize();
            glBindTexture(GL_TEXTURE_2D, texture);
            if (uploaded != raster.image() && !upload(raster.image())) return false;
            glBindSampler(0, 0);
            glUseProgram(program);
            glBindVertexArray(vao);
            glDisable(GL_DEPTH_TEST);
            glDisable(GL_CULL_FACE);
            glEnablei(GL_BLEND, 0);
            blendState(GL_FUNC_ADD, GL_FUNC_ADD, GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            var box = raster.bounds();
            glUniform4f(boundsUniform, box.getLeft() * scale / width, box.getTop() * scale / height,
                    box.getWidth() * scale / width, box.getHeight() * scale / height);
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
            return true;
        } catch (RuntimeException error) {
            release();
            unavailable = true;
            com.atom.chat.diagnostics.AtomChatLog.diagnostic("render",
                    "HUD sprite blit unavailable, using Skija (" + error.getClass().getSimpleName() + ")");
            return false;
        } finally {
            blendState(eq, eqAlpha, src, dst, srcAlpha, dstAlpha);
            if (!blend) glDisablei(GL_BLEND, 0);
            if (depth) glEnable(GL_DEPTH_TEST);
            if (cull) glEnable(GL_CULL_FACE);
            glBindVertexArray(oldVao);
            glUseProgram(oldProgram);
            glBindSampler(0, oldSampler);
            glBindTexture(GL_TEXTURE_2D, oldTexture);
            glActiveTexture(oldActive);
        }
    }

    private void blendState(int eq, int eqAlpha, int src, int dst, int srcAlpha, int dstAlpha) {
        if (context.OpenGL40) {
            glBlendEquationSeparatei(0, eq, eqAlpha);
            glBlendFuncSeparatei(0, src, dst, srcAlpha, dstAlpha);
        } else {
            ARBDrawBuffersBlend.glBlendEquationSeparateiARB(0, eq, eqAlpha);
            ARBDrawBuffersBlend.glBlendFuncSeparateiARB(0, src, dst, srcAlpha, dstAlpha);
        }
    }

    private void initialize() {
        int vertex = compile(GL_VERTEX_SHADER, VERTEX);
        int fragment = 0;
        try {
            fragment = compile(GL_FRAGMENT_SHADER, FRAGMENT);
            program = glCreateProgram();
            glAttachShader(program, vertex);
            glAttachShader(program, fragment);
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) throw new IllegalStateException("HUD sprite program");
            boundsUniform = glGetUniformLocation(program, "bounds");
            vao = glGenVertexArrays();
            texture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        } finally {
            glDeleteShader(vertex);
            if (fragment != 0) glDeleteShader(fragment);
        }
    }

    private static int compile(int stage, String source) {
        int shader = glCreateShader(stage);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) return shader;
        glDeleteShader(shader);
        throw new IllegalStateException("HUD sprite shader");
    }

    private boolean upload(Image image) {
        int w = image.getWidth(), h = image.getHeight();
        try (var bitmap = new Bitmap()) {
            if (!bitmap.allocPixels(new ImageInfo(w, h, ColorType.RGBA_8888, ColorAlphaType.PREMUL))
                    || !image.readPixels(bitmap)) return false;
            byte[] pixels = bitmap.readPixels();
            int unpack = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
            int alignment = glGetInteger(GL_UNPACK_ALIGNMENT);
            int rowLength = glGetInteger(GL_UNPACK_ROW_LENGTH);
            int rows = glGetInteger(GL_UNPACK_SKIP_ROWS);
            int columns = glGetInteger(GL_UNPACK_SKIP_PIXELS);
            var data = MemoryUtil.memAlloc(pixels.length);
            try {
                data.put(pixels).flip();
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
                glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
                glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
                glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
                glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, data);
            } finally {
                MemoryUtil.memFree(data);
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpack);
                glPixelStorei(GL_UNPACK_ALIGNMENT, alignment);
                glPixelStorei(GL_UNPACK_ROW_LENGTH, rowLength);
                glPixelStorei(GL_UNPACK_SKIP_ROWS, rows);
                glPixelStorei(GL_UNPACK_SKIP_PIXELS, columns);
            }
            uploaded = image;
            return true;
        }
    }

    public void release() {
        if (context == null || context != GL.getCapabilities()) return;
        glDeleteTextures(texture);
        glDeleteVertexArrays(vao);
        glDeleteProgram(program);
        texture = vao = program = 0;
        uploaded = null;
    }
}
