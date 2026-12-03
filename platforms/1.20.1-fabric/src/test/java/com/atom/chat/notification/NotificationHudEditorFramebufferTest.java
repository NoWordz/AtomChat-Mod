package com.atom.chat.notification;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.testing.MinecraftTestBootstrap;
import com.atom.chat.util.GlTestEnvironment;
import com.atom.lib.client.render.MinecraftRenderBridge;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import sun.misc.Unsafe;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.opengl.GL33C.*;

class NotificationHudEditorFramebufferTest {
    @ParameterizedTest
    @ValueSource(ints = {720, 1440})
    void aSecondScreenRenderForCaptureDoesNotDimTheGameAgain(int height) throws Exception {
        GlTestEnvironment.requireWindowContext();
        MinecraftTestBootstrap.ensureInitialized();
        assertTrue(GLFW.glfwInit());
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        long window = GLFW.glfwCreateWindow(32, 32, "HUD editor framebuffer verification", 0, 0);
        assertNotEquals(0L, window);

        Field renderThread = field(RenderSystem.class, "renderThread");
        Field minecraftInstance = field(Minecraft.class, "instance");
        Field configInstance = field(AtomChatConfig.class, "instance");
        Object priorThread = renderThread.get(null);
        Object priorMinecraft = minecraftInstance.get(null);
        Object priorConfig = configInstance.get(null);
        try {
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();
            renderThread.set(null, Thread.currentThread());
            int width = height * 8 / 5;
            var main = new TextureTarget(width, height, true, false);
            var capture = new TextureTarget(width, height, true, false);
            try {
                Minecraft client = clientWithFramebuffer(main);
                minecraftInstance.set(null, client);
                var config = new AtomChatConfig();
                config.animationEnabled = false;
                configInstance.set(null, config);
                var editor = new NotificationHudEditorScreen(null);
                field(Screen.class, "minecraft").set(editor, client);
                field(Screen.class, "width").setInt(editor, width / 4);
                field(Screen.class, "height").setInt(editor, height / 4);
                var gui = new GuiGraphics(client, MultiBufferSource.immediate(new BufferBuilder(512)));

                clearWorld(main);
                int originalRed = cornerRed(main);
                editor.renderWithTooltip(gui, 2, 2, 0);
                int dimmedRed = cornerRed(main);
                assertEquals(120, dimmedRed, "the ordinary HUD draw dims 200 to 120");

                // WATUT calls the same screen entry point again with its capture FBO bound.
                capture.bindWrite(true);
                editor.renderWithTooltip(gui, 2, 2, 0);
                assertEquals(capture.frameBufferId, glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));
                assertEquals(dimmedRed, cornerRed(main), "capture must not darken the main framebuffer again");

                clearWorld(main);
                assertEquals(originalRed, cornerRed(main));
                editor.renderWithTooltip(gui, 2, 2, 0);
                assertEquals(dimmedRed, cornerRed(main), "the next normal frame must still dim the scene");
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                MinecraftRenderBridge.releaseIfOpen();
                capture.destroyBuffers();
                main.destroyBuffers();
            }
        } finally {
            configInstance.set(null, priorConfig);
            minecraftInstance.set(null, priorMinecraft);
            renderThread.set(null, priorThread);
            GL.setCapabilities(null);
            GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
        }
    }

    private static Minecraft clientWithFramebuffer(TextureTarget main) throws Exception {
        var unsafe = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        var client = (Minecraft) unsafe.allocateInstance(Minecraft.class);
        var metrics = (Window) unsafe.allocateInstance(Window.class);
        field(Window.class, "framebufferWidth").setInt(metrics, main.width);
        field(Window.class, "framebufferHeight").setInt(metrics, main.height);
        field(Window.class, "guiScale").setDouble(metrics, 4);
        field(Minecraft.class, "window").set(client, metrics);
        field(Minecraft.class, "windowActive").setBoolean(client, true);
        field(Minecraft.class, "mainRenderTarget").set(client, main);
        return client;
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void clearWorld(TextureTarget main) {
        main.bindWrite(true);
        glClearColor(200 / 255f, 140 / 255f, 100 / 255f, 1);
        glClear(GL_COLOR_BUFFER_BIT);
    }

    private static int cornerRed(TextureTarget target) {
        glBindFramebuffer(GL_READ_FRAMEBUFFER, target.frameBufferId);
        var pixel = org.lwjgl.BufferUtils.createByteBuffer(4);
        glReadPixels(8, 8, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
        return pixel.get(0) & 0xFF;
    }
}
