package com.atom.chat.util;

import com.sun.jna.Platform;
import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDLVideo;

import java.util.List;

final class NativeWindowOwner {
    private NativeWindowOwner() {}

    static String snapshot(long window) {
        long flags = SDLVideo.SDL_GetWindowFlags(window);
        return "fullscreen=" + ((flags & SDLVideo.SDL_WINDOW_FULLSCREEN) != 0)
                + " focus=" + ((flags & SDLVideo.SDL_WINDOW_INPUT_FOCUS) != 0)
                + " minimized=" + ((flags & SDLVideo.SDL_WINDOW_MINIMIZED) != 0)
                + " autoIconify=" + org.lwjgl.sdl.SDLHints.SDL_GetHintBoolean(
                        org.lwjgl.sdl.SDLHints.SDL_HINT_VIDEO_MINIMIZE_ON_FOCUS_LOSS, true);
    }

    static void register(DesktopPicker.Window window, List<DesktopPicker.Backend> backends) {
        if (Platform.isWindows()) {
            WindowsFileDialog.register(backends, () -> window.onRender(() -> SDLProperties.SDL_GetPointerProperty(
                    SDLVideo.SDL_GetWindowProperties(window.current()), SDLVideo.SDL_PROP_WINDOW_WIN32_HWND_POINTER, 0L)));
        }
        backends.add(new DesktopPicker.Backend("SDL", r -> SdlFileDialog.show(window, r)));
        if (Platform.isMac()) {
            backends.add(new DesktopPicker.Backend("AppKit", r -> window.onRender(() -> MacFileDialog.show(
                    SDLProperties.SDL_GetPointerProperty(SDLVideo.SDL_GetWindowProperties(window.current()),
                            SDLVideo.SDL_PROP_WINDOW_COCOA_WINDOW_POINTER, 0L), r)).join()));
        } else if (Platform.isLinux()) {
            backends.add(new DesktopPicker.Backend("XDG portal", r -> {
                try (var owner = window.onRender(() -> linux(window.current()))) {
                    return PortalDialog.show(owner.id(), r);
                }
            }));
        }
    }

    private static WaylandOwner linux(long window) {
        int properties = SDLVideo.SDL_GetWindowProperties(window);
        long surface = SDLProperties.SDL_GetPointerProperty(properties,
                SDLVideo.SDL_PROP_WINDOW_WAYLAND_SURFACE_POINTER, 0L);
        if (surface == 0) return WaylandOwner.x11(SDLProperties.SDL_GetNumberProperty(properties,
                SDLVideo.SDL_PROP_WINDOW_X11_WINDOW_NUMBER, 0L));
        String exported = SDLProperties.SDL_GetStringProperty(properties,
                SDLVideo.SDL_PROP_WINDOW_WAYLAND_XDG_TOPLEVEL_EXPORT_HANDLE_STRING, (String) null);
        if (exported != null && !exported.isBlank()) return new WaylandOwner("wayland:" + exported, () -> {});
        return WaylandOwner.export(SDLProperties.SDL_GetPointerProperty(properties,
                SDLVideo.SDL_PROP_WINDOW_WAYLAND_DISPLAY_POINTER, 0L), surface);
    }
}
