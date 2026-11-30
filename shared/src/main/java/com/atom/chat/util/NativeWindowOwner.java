package com.atom.chat.util;

import org.lwjgl.glfw.GLFWNativeWin32;

final class NativeWindowOwner {
    private NativeWindowOwner() {}

    static long resolve(long windowHandle) {
        return GLFWNativeWin32.glfwGetWin32Window(windowHandle);
    }
}
