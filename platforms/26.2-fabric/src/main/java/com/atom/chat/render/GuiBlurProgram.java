package com.atom.chat.render;

import com.atom.lib.client.render.GlStateScope;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.opengl.GL33C.*;

/** Vertex transport for the existing AtomChat blur shaders on the 1.21.11 GL backend. */
final class GuiBlurProgram implements AutoCloseable {
    private final int id;
    private final int vao;
    private final int vbo;
    private final Map<String, Integer> uniforms = new HashMap<>();

    GuiBlurProgram(String shader) throws IOException {
        try (var state = GlStateScope.capture()) {
            id = glCreateProgram();
            int vs = 0, fs = 0;
            int array = 0, buffer = 0;
            boolean ready = false;
            try {
                vs = compile(shader + ".vsh", GL_VERTEX_SHADER);
                fs = compile(shader + ".fsh", GL_FRAGMENT_SHADER);
                glAttachShader(id, vs);
                glAttachShader(id, fs);
                glBindAttribLocation(id, 0, "Position");
                glBindAttribLocation(id, 1, "UV0");
                glBindAttribLocation(id, 2, "Color");
                glLinkProgram(id);
                if (glGetProgrami(id, GL_LINK_STATUS) == GL_FALSE) throw new IOException(glGetProgramInfoLog(id));
                glDetachShader(id, vs);
                glDetachShader(id, fs);
                array = glGenVertexArrays();
                buffer = glGenBuffers();
                glBindVertexArray(array);
                glBindBuffer(GL_ARRAY_BUFFER, buffer);
                glBufferData(GL_ARRAY_BUFFER, 4 * 9 * Float.BYTES, GL_STREAM_DRAW);
                attribute(0, 3, 0);
                attribute(1, 2, 3);
                attribute(2, 4, 5);
                ready = true;
            } finally {
                if (vs != 0) glDeleteShader(vs);
                if (fs != 0) glDeleteShader(fs);
                if (!ready) {
                    if (buffer != 0) glDeleteBuffers(buffer);
                    if (array != 0) glDeleteVertexArrays(array);
                    glDeleteProgram(id);
                }
            }
            vao = array;
            vbo = buffer;
        }
    }

    private static int compile(String file, int type) throws IOException {
        var source = Identifier.withDefaultNamespace("shaders/core/" + file);
        var resources = Minecraft.getInstance().getResourceManager();
        try (var input = resources.open(source)) {
            int shader = glCreateShader(type);
            glShaderSource(shader, new String(input.readAllBytes(), StandardCharsets.UTF_8));
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) != GL_FALSE) return shader;
            String log = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new IOException(file + ": " + log);
        }
    }

    private static void attribute(int index, int components, int offset) {
        glEnableVertexAttribArray(index);
        glVertexAttribPointer(index, components, GL_FLOAT, false, 9 * Float.BYTES, (long) offset * Float.BYTES);
    }

    void bind(int texture) {
        glUseProgram(id);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glBindSampler(0, 0);
        glUniform1i(location("Sampler0"), 0);
    }

    boolean hasUniform(String name) { return location(name) >= 0; }

    void set(String name, float value) { glUniform1f(location(name), value); }
    void setInt(String name, int value) { glUniform1i(location(name), value); }
    void set(String name, float x, float y) { glUniform2f(location(name), x, y); }
    void set(String name, float x, float y, float z) { glUniform3f(location(name), x, y, z); }
    void set(String name, float x, float y, float z, float w) { glUniform4f(location(name), x, y, z, w); }
    void set(String name, Matrix4f matrix) {
        try (var stack = MemoryStack.stackPush()) {
            glUniformMatrix4fv(location(name), false, matrix.get(stack.mallocFloat(16)));
        }
    }

    private int location(String name) { return uniforms.computeIfAbsent(name, key -> glGetUniformLocation(id, key)); }

    void quad(Matrix4f pose, float left, float top, float right, float bottom,
              float u0, float v0, float u1, float v1, float alpha) {
        try (var stack = MemoryStack.stackPush()) {
            var vertices = stack.mallocFloat(36);
            vertex(vertices, pose, left, top, u0, v0, alpha);
            vertex(vertices, pose, left, bottom, u0, v1, alpha);
            vertex(vertices, pose, right, bottom, u1, v1, alpha);
            vertex(vertices, pose, right, top, u1, v0, alpha);
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            glBufferSubData(GL_ARRAY_BUFFER, 0, vertices.flip());
            drawBoundQuad();
        }
    }

    // Valid only within one pass sequence with this program and VAO still bound.
    void drawBoundQuad() {
        glDrawArrays(GL_TRIANGLE_FAN, 0, 4);
    }

    private static void vertex(java.nio.FloatBuffer vertices, Matrix4f pose, float x, float y, float u, float v, float alpha) {
        if (pose == null) {
            vertices.put(x).put(y).put(0f);
        } else {
            vertices.put(Math.fma(pose.m00(), x, Math.fma(pose.m10(), y, pose.m30())))
                    .put(Math.fma(pose.m01(), x, Math.fma(pose.m11(), y, pose.m31())))
                    .put(Math.fma(pose.m02(), x, Math.fma(pose.m12(), y, pose.m32())));
        }
        vertices.put(u).put(v).put(1f).put(1f).put(1f).put(alpha);
    }

    @Override public void close() {
        glDeleteBuffers(vbo);
        glDeleteVertexArrays(vao);
        glDeleteProgram(id);
    }
}
