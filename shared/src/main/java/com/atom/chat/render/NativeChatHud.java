package com.atom.chat.render;

import io.github.humbleui.skija.Bitmap;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.DirectContext;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageInfo;
import io.github.humbleui.types.IRect;
import io.github.humbleui.types.Rect;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.ARBDrawBuffersBlend;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.util.List;

import static org.lwjgl.opengl.GL40C.*;

/** Experimental native presentation of the existing, pixel-aligned HUD ink, in its original draw order. */
public final class NativeChatHud {
    public static final String PROPERTY = "atomchat.experimental.nativeChatHud";
    public static final String GPU_INK_PROPERTY = "atomchat.experimental.nativeChatHudGpuInk";
    private static final boolean GPU_INK = Boolean.getBoolean(GPU_INK_PROPERTY);
    private static final int MAX_PIXELS = 3_145_728;
    private static final ThreadLocal<ContextLimits> LIMITS = new ThreadLocal<>();
    private static final float ALIGNMENT_TOLERANCE = .01F;
    private static final String VERTEX = """
            #version 150
            uniform ivec2 framebufferSize;
            uniform ivec4 bounds;
            void main() {
                vec2 corner = vec2(gl_VertexID & 1, gl_VertexID >> 1);
                vec2 pixel = vec2(bounds.xy) + corner * vec2(bounds.zw);
                gl_Position = vec4(pixel.x * 2.0 / float(framebufferSize.x) - 1.0,
                                   1.0 - pixel.y * 2.0 / float(framebufferSize.y), 0.0, 1.0);
            }
            """;
    private static final String FRAGMENT = """
            #version 150
            uniform ivec2 framebufferSize;
            uniform ivec4 bounds;
            uniform int atlasY;
            uniform sampler2D ink;
            out vec4 color;
            void main() {
                ivec2 pixel = ivec2(gl_FragCoord.xy);
                pixel.y = framebufferSize.y - 1 - pixel.y;
                color = texelFetch(ink, pixel - bounds.xy + ivec2(0, atlasY), 0);
            }
            """;

    private static final String GPU_FRAGMENT = """
            #version 150
            uniform ivec2 framebufferSize;
            uniform ivec4 bounds;
            uniform int atlasY;
            uniform int atlasHeight;
            uniform sampler2D ink;
            out vec4 color;
            void main() {
                ivec2 pixel = ivec2(gl_FragCoord.xy);
                pixel.y = framebufferSize.y - 1 - pixel.y;
                ivec2 source = pixel - bounds.xy + ivec2(0, atlasY);
                color = texelFetch(ink, ivec2(source.x, atlasHeight - 1 - source.y), 0);
            }
            """;

    public record Target(int framebuffer, int colorTexture, int width, int height) {}
    public record GpuInkCounts(int written, int reused, int submits) {}
    record Quad(Image image, PixelRect rectangle) {}
    record PixelRect(int left, int top, int width, int height) {
        static PixelRect aligned(Rect bounds, float density, int width, int height) {
            float x = bounds.getLeft() * density, y = bounds.getTop() * density;
            float right = bounds.getRight() * density, bottom = bounds.getBottom() * density;
            int leftInt = Math.round(x), topInt = Math.round(y);
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(right) || !Float.isFinite(bottom)
                    || Math.abs(x - leftInt) > ALIGNMENT_TOLERANCE || Math.abs(y - topInt) > ALIGNMENT_TOLERANCE
                    || Math.abs(right - ((long) leftInt + width)) > ALIGNMENT_TOLERANCE
                    || Math.abs(bottom - ((long) topInt + height)) > ALIGNMENT_TOLERANCE) return null;
            return new PixelRect(leftInt, topInt, width, height);
        }
    }

    private record Packet(Target target, List<Quad> quads, Rect logicalClip, IRect clip, int atlasWidth, int atlasHeight,
                          byte[] rgba, int[] offsets, int gpuTexture) {
        boolean matches(Target target, List<Quad> quads, Rect logicalClip) {
            return this.target.equals(target) && this.logicalClip.equals(logicalClip) && sameQuads(this.quads, quads);
        }
    }

    static boolean sameQuads(List<Quad> before, List<Quad> after) {
        if (before.size() != after.size()) return false;
        for (int i = 0; i < before.size(); i++) {
            var cached = before.get(i);
            var current = after.get(i);
            if (cached.image() != current.image() || !cached.rectangle().equals(current.rectangle())) return false;
        }
        return true;
    }

    private record ContextLimits(long nativeContext, GLCapabilities capabilities, int drawBuffers, int clipDistances) {
        static ContextLimits current(long nativeContext, GLCapabilities capabilities) {
            var cached = LIMITS.get();
            if (cached == null || cached.nativeContext() != nativeContext || cached.capabilities() != capabilities) {
                cached = new ContextLimits(nativeContext, capabilities,
                        glGetInteger(GL_MAX_DRAW_BUFFERS), glGetInteger(GL_MAX_CLIP_DISTANCES));
                LIMITS.set(cached);
            }
            return cached;
        }
    }

    private final NativeChatHudGpuRows gpuRows = GPU_INK ? new NativeChatHudGpuRows() : null;
    private Packet packet;
    private long ownerContext;
    private int program, vao, texture, framebufferUniform, boundsUniform, atlasUniform, atlasHeightUniform;
    private boolean textureReady, unavailable;

    static boolean enabled() {
        return Boolean.getBoolean(PROPERTY);
    }

    static boolean gpuInkEnabled() {
        return GPU_INK;
    }

    static boolean supports(Target target) {
        if (target == null || target.framebuffer() <= 0 || target.colorTexture() <= 0
                || target.width() <= 0 || target.height() <= 0) return false;
        long nativeContext = GLFW.glfwGetCurrentContext();
        var gl = nativeContext == 0 ? null : currentCapabilities();
        if (gl == null || !gl.OpenGL32 || (!gl.OpenGL40 && !gl.GL_ARB_draw_buffers_blend)
                || (!gl.OpenGL33 && !gl.GL_ARB_sampler_objects)
                || glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) != target.framebuffer()
                || glGetInteger(GL_DRAW_BUFFER0) != GL_COLOR_ATTACHMENT0
                || glGetInteger(GL_SAMPLES) != 0
                || glIsEnabled(GL_SCISSOR_TEST) || glIsEnabled(GL_STENCIL_TEST)
                || glIsEnabled(GL_FRAMEBUFFER_SRGB) || glIsEnabled(GL_COLOR_LOGIC_OP)
                || glIsEnabled(GL_RASTERIZER_DISCARD)) return false;
        // The shader writes only color output zero and does not supply clip distances.
        var limits = ContextLimits.current(nativeContext, gl);
        for (int output = 1; output < limits.drawBuffers(); output++) {
            if (glGetInteger(GL_DRAW_BUFFER0 + output) != GL_NONE) return false;
        }
        for (int index = 0; index < limits.clipDistances(); index++) {
            if (glIsEnabled(GL_CLIP_DISTANCE0 + index)) return false;
        }
        if (glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0,
                GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME) != target.colorTexture()
                || glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0,
                GL_FRAMEBUFFER_ATTACHMENT_COLOR_ENCODING) != GL_LINEAR
                || glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0,
                GL_FRAMEBUFFER_ATTACHMENT_COMPONENT_TYPE) != GL_UNSIGNED_NORMALIZED) return false;
        for (int channel = GL_FRAMEBUFFER_ATTACHMENT_RED_SIZE; channel <= GL_FRAMEBUFFER_ATTACHMENT_ALPHA_SIZE; channel++) {
            if (glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, channel) != 8) return false;
        }
        try (var stack = MemoryStack.stackPush()) {
            var viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, viewport);
            if (viewport.get(0) != 0 || viewport.get(1) != 0
                    || viewport.get(2) != target.width() || viewport.get(3) != target.height()) return false;
            // Core GL has a single mode. Some drivers leave the second query slot untouched.
            var mode = stack.ints(-1, GL_FILL);
            glGetIntegerv(GL_POLYGON_MODE, mode);
            if (mode.get(0) != GL_FILL || mode.get(1) != GL_FILL) return false;
            var mask = stack.malloc(4);
            glGetBooleani_v(GL_COLOR_WRITEMASK, 0, mask);
            return mask.get(0) != 0 && mask.get(1) != 0 && mask.get(2) != 0 && mask.get(3) != 0;
        }
    }

    NativeChatHudGpuRows.Plan planGpuInk(Target target, List<Quad> quads) {
        long current = GLFW.glfwGetCurrentContext();
        if (gpuRows == null || unavailable || current == 0 || ownerContext != 0 && ownerContext != current) return null;
        // Planning can retire old texture names even when the next Skija paint changes the row set.
        packet = null;
        return gpuRows.plan(target, quads);
    }

    GpuInkCounts publishGpuInk(Target target, List<Quad> quads, Rect logicalClip, IRect clip,
                               DirectContext context, NativeChatHudGpuRows.Plan plan) {
        if (plan == null || !validClip(target, clip)) return null;
        var counts = gpuRows.publish(plan, quads, context);
        if (counts == null) return null;
        ownerContext = GLFW.glfwGetCurrentContext();
        packet = new Packet(target, List.copyOf(quads), logicalClip, clip, 0, plan.atlasHeight(), null, plan.offsets(), plan.texture());
        return counts;
    }

    private static boolean validClip(Target target, IRect clip) {
        return clip != null && clip._left >= 0 && clip._top >= 0
                && clip._right <= target.width() && clip._bottom <= target.height()
                && clip._right > clip._left && clip._bottom > clip._top;
    }

    void prepare(Target target, List<Quad> quads, Rect logicalClip, IRect clip, DirectContext directContext) {
        long nativeContext = GLFW.glfwGetCurrentContext();
        if (nativeContext == 0 || ownerContext != 0 && ownerContext != nativeContext
                || currentCapabilities() == null || unavailable || GPU_INK) return;
        if (packet != null && packet.matches(target, quads, logicalClip) && packet.clip().equals(clip)) return;
        ownerContext = nativeContext;
        invalidate();
        if (directContext == null || !validClip(target, clip)) return;
        int width = 0, height = 0;
        for (Quad quad : quads) {
            width = Math.max(width, quad.rectangle().width());
            height += quad.rectangle().height();
        }
        int textureLimit = glGetInteger(GL_MAX_TEXTURE_SIZE);
        if (width > textureLimit || height > textureLimit || (long) width * height > MAX_PIXELS) return;
        var bytes = new byte[width * height * 4];
        var offsets = new int[quads.size()];
        int y = 0;
        for (int i = 0; i < quads.size(); i++) {
            Quad quad = quads.get(i);
            int w = quad.rectangle().width(), h = quad.rectangle().height();
            try (var bitmap = new Bitmap()) {
                if (!bitmap.allocPixels(new ImageInfo(w, h, ColorType.RGBA_8888, ColorAlphaType.PREMUL))
                        || !quad.image().readPixels(directContext, bitmap, 0, 0, true)) {
                    unavailable = true;
                    return;
                }
                byte[] rgba = bitmap.readPixels();
                if (rgba == null || rgba.length != w * h * 4) {
                    unavailable = true;
                    return;
                }
                offsets[i] = y;
                for (int row = 0; row < h; row++) {
                    System.arraycopy(rgba, row * w * 4, bytes, (y + row) * width * 4, w * 4);
                }
                y += h;
            }
        }
        packet = new Packet(target, List.copyOf(quads), logicalClip, clip, width, height, bytes, offsets, 0);
    }

    boolean present(Target target, List<Quad> quads, Rect logicalClip, Runnable beginPaint) {
        var frame = packet;
        if (unavailable || frame == null || ownerContext == 0 || ownerContext != GLFW.glfwGetCurrentContext()
                || !frame.matches(target, quads, logicalClip)) return false;
        var capabilities = currentCapabilities();
        if (capabilities == null) return false;
        int oldProgram = glGetInteger(GL_CURRENT_PROGRAM), oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int oldActive = glGetInteger(GL_ACTIVE_TEXTURE), oldSampler = glGetIntegeri(GL_SAMPLER_BINDING, 0);
        boolean depth = glIsEnabled(GL_DEPTH_TEST), cull = glIsEnabled(GL_CULL_FACE);
        boolean dither = glIsEnabled(GL_DITHER), blend = glIsEnabledi(GL_BLEND, 0);
        int src = glGetIntegeri(GL_BLEND_SRC_RGB, 0), dst = glGetIntegeri(GL_BLEND_DST_RGB, 0);
        int srcAlpha = glGetIntegeri(GL_BLEND_SRC_ALPHA, 0), dstAlpha = glGetIntegeri(GL_BLEND_DST_ALPHA, 0);
        int eq = glGetIntegeri(GL_BLEND_EQUATION_RGB, 0), eqAlpha = glGetIntegeri(GL_BLEND_EQUATION_ALPHA, 0);
        int oldTexture = 0;
        boolean textureBindingSaved = false;
        boolean writing = false;
        try (var stack = MemoryStack.stackPush()) {
            glActiveTexture(GL_TEXTURE0);
            oldTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
            textureBindingSaved = true;
            var oldScissor = stack.mallocInt(4);
            glGetIntegerv(GL_SCISSOR_BOX, oldScissor);
            try {
                if (program == 0) initialize();
                glBindTexture(GL_TEXTURE_2D, frame.gpuTexture() == 0 ? texture : frame.gpuTexture());
                if (frame.gpuTexture() == 0 && !textureReady) upload(frame);
                glBindSampler(0, 0);
                glUseProgram(program);
                glBindVertexArray(vao);
                glDisable(GL_DEPTH_TEST);
                glDisable(GL_CULL_FACE);
                glDisable(GL_DITHER);
                glEnablei(GL_BLEND, 0);
                blendState(capabilities, GL_FUNC_ADD, GL_FUNC_ADD, GL_ONE, GL_ONE_MINUS_SRC_ALPHA,
                        GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
                var clip = frame.clip();
                glScissor(clip._left, target.height() - clip._bottom, clip._right - clip._left, clip._bottom - clip._top);
                glEnable(GL_SCISSOR_TEST);
                glUniform2i(framebufferUniform, target.width(), target.height());
                if (GPU_INK) glUniform1i(atlasHeightUniform, frame.atlasHeight());
                beginPaint.run();
                writing = true;
                for (int i = 0; i < quads.size(); i++) {
                    var rect = quads.get(i).rectangle();
                    glUniform4i(boundsUniform, rect.left(), rect.top(), rect.width(), rect.height());
                    glUniform1i(atlasUniform, frame.offsets()[i]);
                    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
                }
                return true;
            } finally {
                glDisable(GL_SCISSOR_TEST);
                glScissor(oldScissor.get(0), oldScissor.get(1), oldScissor.get(2), oldScissor.get(3));
            }
        } catch (RuntimeException | LinkageError failure) {
            if (writing) throw failure;
            invalidate();
            deleteOwnedNames();
            unavailable = true;
            return false;
        } finally {
            try {
                blendState(capabilities, eq, eqAlpha, src, dst, srcAlpha, dstAlpha);
                if (!blend) glDisablei(GL_BLEND, 0);
                if (depth) glEnable(GL_DEPTH_TEST);
                if (cull) glEnable(GL_CULL_FACE);
                if (dither) glEnable(GL_DITHER);
                glBindVertexArray(oldVao);
                glUseProgram(oldProgram);
                glBindSampler(0, oldSampler);
                if (textureBindingSaved) glBindTexture(GL_TEXTURE_2D, oldTexture);
            } finally {
                glActiveTexture(oldActive);
            }
        }
    }

    void invalidate() {
        packet = null;
        textureReady = false;
        if (gpuRows != null) gpuRows.invalidate();
    }

    void release() {
        invalidate();
        if (gpuRows != null) gpuRows.release();
        if (deleteOwnedNames()) {
            ownerContext = 0;
            unavailable = false;
        }
    }

    private boolean deleteOwnedNames() {
        // LWJGL wrappers can change without changing the native context that owns these names.
        if (ownerContext == 0 || ownerContext != GLFW.glfwGetCurrentContext()
                || currentCapabilities() == null) return false;
        glDeleteTextures(texture);
        glDeleteVertexArrays(vao);
        glDeleteProgram(program);
        program = vao = texture = 0;
        return true;
    }

    static GLCapabilities currentCapabilities() {
        try {
            return GL.getCapabilities();
        } catch (IllegalStateException noCapabilities) {
            return null;
        }
    }

    private static void blendState(GLCapabilities capabilities, int eq, int eqAlpha, int src, int dst,
                                   int srcAlpha, int dstAlpha) {
        if (capabilities.OpenGL40) {
            glBlendEquationSeparatei(0, eq, eqAlpha);
            glBlendFuncSeparatei(0, src, dst, srcAlpha, dstAlpha);
        } else {
            ARBDrawBuffersBlend.glBlendEquationSeparateiARB(0, eq, eqAlpha);
            ARBDrawBuffersBlend.glBlendFuncSeparateiARB(0, src, dst, srcAlpha, dstAlpha);
        }
    }

    private void initialize() {
        int vertex = compile(GL_VERTEX_SHADER, VERTEX), fragment = 0;
        try {
            fragment = compile(GL_FRAGMENT_SHADER, GPU_INK ? GPU_FRAGMENT : FRAGMENT);
            program = glCreateProgram();
            glAttachShader(program, vertex);
            glAttachShader(program, fragment);
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) {
                throw new IllegalStateException(glGetProgramInfoLog(program));
            }
            framebufferUniform = glGetUniformLocation(program, "framebufferSize");
            boundsUniform = glGetUniformLocation(program, "bounds");
            atlasUniform = glGetUniformLocation(program, "atlasY");
            atlasHeightUniform = glGetUniformLocation(program, "atlasHeight");
            vao = glGenVertexArrays();
            if (!GPU_INK) {
                texture = glGenTextures();
                glBindTexture(GL_TEXTURE_2D, texture);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            }
        } finally {
            glDeleteShader(vertex);
            if (fragment != 0) glDeleteShader(fragment);
        }
    }

    private static int compile(int type, String source) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) return shader;
        String log = glGetShaderInfoLog(shader);
        glDeleteShader(shader);
        throw new IllegalStateException(log);
    }

    private void upload(Packet frame) {
        int pbo = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        int alignment = glGetInteger(GL_UNPACK_ALIGNMENT), stride = glGetInteger(GL_UNPACK_ROW_LENGTH);
        int skipRows = glGetInteger(GL_UNPACK_SKIP_ROWS), skipPixels = glGetInteger(GL_UNPACK_SKIP_PIXELS);
        var data = MemoryUtil.memAlloc(frame.rgba().length);
        try {
            data.put(frame.rgba()).flip();
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, frame.atlasWidth(), frame.atlasHeight(), 0,
                    GL_RGBA, GL_UNSIGNED_BYTE, data);
            textureReady = true;
        } finally {
            MemoryUtil.memFree(data);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, pbo);
            glPixelStorei(GL_UNPACK_ALIGNMENT, alignment);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, stride);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, skipRows);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, skipPixels);
        }
    }
}
