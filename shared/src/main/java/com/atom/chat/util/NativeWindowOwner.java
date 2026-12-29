package com.atom.chat.util;

import com.sun.jna.Platform;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWNativeCocoa;
import org.lwjgl.glfw.GLFWNativeWayland;
import org.lwjgl.glfw.GLFWNativeWin32;
import org.lwjgl.glfw.GLFWNativeX11;

import java.util.List;

/** Resolve each owner afresh on the game thread, including after a fullscreen switch. */
final class NativeWindowOwner {
    private NativeWindowOwner() {}

    static String snapshot(long window) {
        int[] width = new int[1], height = new int[1];
        GLFW.glfwGetWindowSize(window, width, height);
        return "fullscreen=" + (GLFW.glfwGetWindowMonitor(window) != 0)
                + " focus=" + GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_FOCUSED)
                + " minimized=" + GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_ICONIFIED)
                + " autoIconify=" + GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_AUTO_ICONIFY)
                + " size=" + width[0] + "x" + height[0];
    }

    static void register(DesktopPicker.Window window, List<DesktopPicker.Backend> backends) {
        if (Platform.isWindows()) {
            WindowsFileDialog.register(backends, () -> window.onRender(() ->
                    GLFWNativeWin32.glfwGetWin32Window(window.current())));
        } else if (Platform.isMac()) {
            backends.add(new DesktopPicker.Backend("AppKit", r -> window.onRender(() ->
                    MacFileDialog.show(GLFWNativeCocoa.glfwGetCocoaWindow(window.current()), r)).join()));
        } else if (Platform.isLinux()) {
            backends.add(new DesktopPicker.Backend("XDG portal", r -> {
                try (var owner = window.onRender(() -> linux(window.current()))) {
                    return PortalDialog.show(owner.id(), r);
                }
            }));
        }
    }

    private static WaylandOwner linux(long window) {
        // GLFW 3.3 builds support only one window system. Do not call missing entry points.
        var library = GLFW.getLibrary();
        boolean wayland = library.getFunctionAddress("glfwGetPlatform") != 0
                ? GLFW.glfwGetPlatform() == GLFW.GLFW_PLATFORM_WAYLAND
                : library.getFunctionAddress("glfwGetWaylandWindow") != 0;
        if (wayland) {
            return WaylandOwner.export(GLFWNativeWayland.glfwGetWaylandDisplay(),
                    GLFWNativeWayland.glfwGetWaylandWindow(window));
        }
        return WaylandOwner.x11(GLFWNativeX11.glfwGetX11Window(window));
    }
}
