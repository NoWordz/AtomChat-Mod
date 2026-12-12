package com.atom.chat.render;

import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Isolated real-shader GPU cost, excluding Minecraft capture/composition and the rest of the frame. */
class PanelBlurGpuCostTest {
    @Test void measureFiveProductionKawasePasses() throws Exception {
        assumeTrue("1".equals(System.getenv("ATOMCHAT_BENCH")));
        assertTrue(GLFW.glfwInit());
        GLFW.glfwDefaultWindowHints();GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE,GLFW.GLFW_FALSE);
        long window=GLFW.glfwCreateWindow(64,64,"AtomChat blur work probe",0,0);
        assertNotEquals(0,window);
        try {
            GLFW.glfwMakeContextCurrent(window);GL.createCapabilities();
            System.out.println("BLUR_GPU_RENDERER "+GL11C.glGetString(GL11C.GL_RENDERER));
            Path shaders=Path.of(System.getProperty("atomchat.repoRoot"),"platforms/1.21.1-fabric/src/main/resources/assets/minecraft/shaders/core");
            int vs=compile(GL20C.GL_VERTEX_SHADER,Files.readString(shaders.resolve("atomchat_kawase_blur.vsh")));
            int fs=compile(GL20C.GL_FRAGMENT_SHADER,Files.readString(shaders.resolve("atomchat_kawase_blur.fsh")));
            int program=GL20C.glCreateProgram();GL20C.glAttachShader(program,vs);GL20C.glAttachShader(program,fs);
            GL20C.glLinkProgram(program);assertEquals(GL11C.GL_TRUE,GL20C.glGetProgrami(program,GL20C.GL_LINK_STATUS));
            GL20C.glDeleteShader(vs);GL20C.glDeleteShader(fs);GL20C.glUseProgram(program);
            GL20C.glUniform1i(GL20C.glGetUniformLocation(program,"Sampler0"),0);
            int spacing=GL20C.glGetUniformLocation(program,"u_Spacing");
            int vao=GL30C.glGenVertexArrays(),vbo=GL15C.glGenBuffers();GL30C.glBindVertexArray(vao);
            GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER,vbo);
            GL15C.glBufferData(GL15C.GL_ARRAY_BUFFER,new float[]{-1,-1,0,1,-1,0,1,1,0,-1,-1,0,1,1,0,-1,1,0},GL15C.GL_STATIC_DRAW);
            int position=GL20C.glGetAttribLocation(program,"Position");GL20C.glEnableVertexAttribArray(position);
            GL20C.glVertexAttribPointer(position,3,GL11C.GL_FLOAT,false,12,0L);
            try {
                verifyCapacityEdge(program, spacing);
                String target = Path.of("").toAbsolutePath().getFileName().toString();
                var output = Path.of(System.getProperty("atomchat.repoRoot"),
                        "build/v098-perf/blur-gpu-" + target + ".csv");
                Files.createDirectories(output.getParent());
                var samples = new StringBuilder("device_width,device_height,divisor,block,frame,cpu_ns,gpu_ns\n");
                for (int[] size : new int[][]{{480, 860}, {900, 1500}, {1440, 2160}}) {
                    int block = 0;
                    for (int divisor : new int[]{1, 2, 3, 3, 2}) {
                        measure(size[0], size[1], divisor, block++, spacing, samples);
                    }
                }
                Files.writeString(output, samples);
            } finally {GL15C.glDeleteBuffers(vbo);GL30C.glDeleteVertexArrays(vao);GL20C.glDeleteProgram(program);}
        } finally {GLFW.glfwMakeContextCurrent(0);GLFW.glfwDestroyWindow(window);GLFW.glfwTerminate();}
    }

    private static void verifyCapacityEdge(int program, int spacing) {
        int validUv = GL20C.glGetUniformLocation(program, "u_ValidUv");
        assertNotEquals(-1, validUv);
        for (int[] size : new int[][]{{7, 9}, {15, 5}, {16, 11}, {1, 1}, {7, 16}, {16, 16}}) {
            var oldPixels = edgePixels(size[0], size[1], spacing, validUv, false);
            var newPixels = edgePixels(size[0], size[1], spacing, validUv, true);
            assertArrayEquals(oldPixels, newPixels, "visible output at " + size[0] + "x" + size[1]);
            // The rounded composite samples padding too. Only the final pass
            // should need to populate it when bounded sampling is available.
            assertArrayEquals(edgePixels(size[0], size[1], spacing, validUv, false, true),
                    edgePixels(size[0], size[1], spacing, validUv, true, true),
                    "composite input including padding at " + size[0] + "x" + size[1]);
        }
        GL20C.glUniform2f(validUv, 0F, 0F);
        GL15C.glBufferData(GL15C.GL_ARRAY_BUFFER, quad(1F, 1F), GL15C.GL_STATIC_DRAW);
    }

    private static byte[] edgePixels(int w, int h, int spacing, int validUv, boolean clamp) {
        return edgePixels(w, h, spacing, validUv, clamp, false);
    }

    private static byte[] edgePixels(int w, int h, int spacing, int validUv, boolean clamp, boolean includePadding) {
        int capacity = 16;
        int[] textures = {texture(capacity, capacity), texture(capacity, capacity)};
        int[] buffers = {framebuffer(textures[0]), framebuffer(textures[1])};
        try (var memory = org.lwjgl.system.MemoryStack.stackPush()) {
            var input = memory.malloc(capacity * capacity * 4);
            for (int y = 0; y < capacity; y++) for (int x = 0; x < capacity; x++) {
                int sx = clamp ? x : Math.min(x, w - 1);
                int sy = clamp ? y : Math.min(y, h - 1);
                input.put((byte) (sx * 37 + sy * 7)).put((byte) (sx * 13 - sy * 41))
                        .put((byte) (sx * 9 + sy * 97)).put((byte) 255);
            }
            input.flip();
            GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, textures[0]);
            GL11C.glTexSubImage2D(GL11C.GL_TEXTURE_2D, 0, 0, 0, capacity, capacity,
                    GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, input);
            float u = (float) w / capacity, v = (float) h / capacity;
            GL20C.glUniform2f(validUv, clamp ? u : 0F, clamp ? v : 0F);
            GL15C.glBufferData(GL15C.GL_ARRAY_BUFFER, quad(2F * u - 1F, 2F * v - 1F), GL15C.GL_STATIC_DRAW);
            GL11C.glViewport(0, 0, capacity, capacity);
            GL11C.glDisable(GL11C.GL_BLEND);
            GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
            for (int pass = 0; pass < KawaseBlur.PASSES; pass++) {
                GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, buffers[(pass + 1) % 2]);
                GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, textures[pass % 2]);
                GL20C.glUniform2f(spacing, KawaseBlur.spacing(pass, 1.33F), KawaseBlur.spacing(pass, .91F));
                GL11C.glDrawArrays(GL11C.GL_TRIANGLES, 0, 6);
                if (!clamp || (includePadding && pass == KawaseBlur.PASSES - 1)) {
                    if (w < capacity) GL30C.glBlitFramebuffer(w - 1, 0, w, h, w, 0, capacity, h,
                            GL11C.GL_COLOR_BUFFER_BIT, GL11C.GL_NEAREST);
                    if (h < capacity) GL30C.glBlitFramebuffer(0, h - 1, capacity, h, 0, h, capacity, capacity,
                            GL11C.GL_COLOR_BUFFER_BIT, GL11C.GL_NEAREST);
                }
            }
            int readWidth = includePadding ? capacity : w;
            int readHeight = includePadding ? capacity : h;
            var pixels = memory.malloc(readWidth * readHeight * 4);
            GL11C.glReadPixels(0, 0, readWidth, readHeight, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, pixels);
            byte[] result = new byte[pixels.remaining()];
            pixels.get(result);
            assertEquals(GL11C.GL_NO_ERROR, GL11C.glGetError());
            return result;
        } finally {
            for (int buffer : buffers) GL30C.glDeleteFramebuffers(buffer);
            for (int texture : textures) GL11C.glDeleteTextures(texture);
        }
    }

    private static float[] quad(float right, float top) {
        return new float[]{-1, -1, 0, right, -1, 0, right, top, 0, -1, -1, 0, right, top, 0, -1, top, 0};
    }
    private static void measure(int deviceWidth, int deviceHeight, int divisor, int block,
                                int spacing, StringBuilder samples) {
        int width = KawaseBlur.sampleSize(deviceWidth, divisor);
        int height = KawaseBlur.sampleSize(deviceHeight, divisor);
        int[] textures = {texture(width, height), texture(width, height)};
        int[] fbos = {framebuffer(textures[0]), framebuffer(textures[1])};
        GL11C.glViewport(0, 0, width, height);
        GL11C.glDisable(GL11C.GL_BLEND);
        GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
        GL11C.glClearColor(.2F, .35F, .5F, 1);
        GL11C.glClear(GL11C.GL_COLOR_BUFFER_BIT);
        int query = GL15C.glGenQueries();
        try {
            for (int frame = -30; frame < 120; frame++) {
                long started = System.nanoTime();
                GL15C.glBeginQuery(GL33C.GL_TIME_ELAPSED, query);
                for (int pass = 0; pass < KawaseBlur.PASSES; pass++) {
                    GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, fbos[(pass + 1) % 2]);
                    GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, textures[pass % 2]);
                    float offset = KawaseBlur.spacing(pass, 2F);
                    GL20C.glUniform2f(spacing, offset * width / deviceWidth, offset * height / deviceHeight);
                    GL11C.glDrawArrays(GL11C.GL_TRIANGLES, 0, 6);
                }
                GL15C.glEndQuery(GL33C.GL_TIME_ELAPSED);
                long cpu = System.nanoTime() - started;
                // The blocking result read belongs only to the benchmark.
                long gpu = GL33C.glGetQueryObjecti64(query, GL15C.GL_QUERY_RESULT);
                if (frame >= 0) {
                    samples.append(deviceWidth).append(',').append(deviceHeight).append(',').append(divisor)
                            .append(',').append(block).append(',').append(frame).append(',').append(cpu)
                            .append(',').append(gpu).append('\n');
                }
            }
        } finally {
            GL15C.glDeleteQueries(query);
            for (int fbo : fbos) GL30C.glDeleteFramebuffers(fbo);
            for (int texture : textures) GL11C.glDeleteTextures(texture);
        }
    }

    private static int compile(int type,String source) {
        int shader=GL20C.glCreateShader(type);GL20C.glShaderSource(shader,source);GL20C.glCompileShader(shader);
        assertEquals(GL11C.GL_TRUE,GL20C.glGetShaderi(shader,GL20C.GL_COMPILE_STATUS),GL20C.glGetShaderInfoLog(shader));return shader;
    }
    private static int texture(int width,int height) {
        int texture=GL11C.glGenTextures();GL11C.glBindTexture(GL11C.GL_TEXTURE_2D,texture);
        GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D,0,GL11C.GL_RGBA8,width,height,0,GL11C.GL_RGBA,GL11C.GL_UNSIGNED_BYTE,0L);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D,GL11C.GL_TEXTURE_MIN_FILTER,GL11C.GL_LINEAR);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D,GL11C.GL_TEXTURE_MAG_FILTER,GL11C.GL_LINEAR);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D,GL11C.GL_TEXTURE_WRAP_S,GL12C.GL_CLAMP_TO_EDGE);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D,GL11C.GL_TEXTURE_WRAP_T,GL12C.GL_CLAMP_TO_EDGE);return texture;
    }
    private static int framebuffer(int texture) {
        int fbo=GL30C.glGenFramebuffers();GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER,fbo);
        GL30C.glFramebufferTexture2D(GL30C.GL_FRAMEBUFFER,GL30C.GL_COLOR_ATTACHMENT0,GL11C.GL_TEXTURE_2D,texture,0);
        assertEquals(GL30C.GL_FRAMEBUFFER_COMPLETE,GL30C.glCheckFramebufferStatus(GL30C.GL_FRAMEBUFFER));return fbo;
    }
}
