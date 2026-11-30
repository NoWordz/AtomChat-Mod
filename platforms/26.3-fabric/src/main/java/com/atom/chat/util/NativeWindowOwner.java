package com.atom.chat.util;

import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDLVideo;

final class NativeWindowOwner {
    private NativeWindowOwner() {}

    static long resolve(long windowHandle) {
        var client = Minecraft.getInstance();
        if (client.isSameThread()) return hwnd(windowHandle);
        return client.submit(() -> hwnd(windowHandle)).join();
    }

    private static long hwnd(long windowHandle) {
        return SDLProperties.SDL_GetPointerProperty(SDLVideo.SDL_GetWindowProperties(windowHandle),
                SDLVideo.SDL_PROP_WINDOW_WIN32_HWND_POINTER, 0L);
    }
}
