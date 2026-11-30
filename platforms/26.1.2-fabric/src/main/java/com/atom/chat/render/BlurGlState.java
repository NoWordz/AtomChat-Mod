package com.atom.chat.render;

import static org.lwjgl.opengl.GL33C.*;

import org.lwjgl.system.MemoryStack;

/** Saves the driver bindings touched by GuiBlurProgram and its raw-GL passes. */
final class BlurGlState implements AutoCloseable {
    private final int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
    private final int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
    private final int[] viewport = new int[4];
    private final int program = glGetInteger(GL_CURRENT_PROGRAM);
    private final int vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
    private final int vertices = glGetInteger(GL_ARRAY_BUFFER_BINDING);
    private final int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
    private final int texture;
    private final int sampler = glGetIntegeri(GL_SAMPLER_BINDING, 0);
    private final boolean withMask;
    private final int maskTexture, maskSampler;
    private final boolean blend = glIsEnabledi(GL_BLEND, 0);
    private final boolean cull = glIsEnabled(GL_CULL_FACE);
    private final boolean depthTest = glIsEnabled(GL_DEPTH_TEST);
    private final boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
    private final boolean red, green, blue, alpha;

    BlurGlState() {
        this(false);
    }

    BlurGlState(boolean withMask) {
        this.withMask = withMask;
        glGetIntegerv(GL_VIEWPORT, viewport);
        try (var stack = MemoryStack.stackPush()) {
            var mask = stack.mallocInt(4);
            glGetIntegeri_v(GL_COLOR_WRITEMASK, 0, mask);
            red = mask.get(0) != 0;
            green = mask.get(1) != 0;
            blue = mask.get(2) != 0;
            alpha = mask.get(3) != 0;
        }
        if (withMask) {
            glActiveTexture(GL_TEXTURE1);
            maskTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
            maskSampler = glGetIntegeri(GL_SAMPLER_BINDING, 1);
        } else {
            maskTexture = maskSampler = 0;
        }
        // Use raw GL so Minecraft's cached bindings stay as they were on entry.
        glActiveTexture(GL_TEXTURE0);
        texture = glGetInteger(GL_TEXTURE_BINDING_2D);
    }

    @Override
    public void close() {
        glUseProgram(program);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vertices);
        if (withMask) {
            glActiveTexture(GL_TEXTURE1);
            glBindTexture(GL_TEXTURE_2D, maskTexture);
            glBindSampler(1, maskSampler);
        }
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glBindSampler(0, sampler);
        glActiveTexture(activeTexture);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
        glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        if (blend) glEnablei(GL_BLEND, 0); else glDisablei(GL_BLEND, 0);
        setEnabled(GL_CULL_FACE, cull);
        setEnabled(GL_DEPTH_TEST, depthTest);
        setEnabled(GL_SCISSOR_TEST, scissor);
        glColorMaski(0, red, green, blue, alpha);
    }

    private static void setEnabled(int cap, boolean enabled) {
        if (enabled) glEnable(cap); else glDisable(cap);
    }
}
