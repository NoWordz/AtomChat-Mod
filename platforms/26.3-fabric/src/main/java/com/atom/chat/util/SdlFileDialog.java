package com.atom.chat.util;

import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.File;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

/** SDL starts on the game thread and calls back on an arbitrary thread. Only the worker waits. */
final class SdlFileDialog {
    private SdlFileDialog() {}

    // DesktopPicker serializes requests. Keep the trampoline alive while SDL returns from the callback.
    private static volatile CompletableFuture<Path> pending;
    private static final SDL_DialogFileCallback CALLBACK = SDL_DialogFileCallback.create((data, list, filter) -> {
        var result = pending;
        try {
            if (list == 0) throw new IllegalStateException(SDLError.SDL_GetError());
            long first = MemoryUtil.memGetAddress(list);
            result.complete(first == 0 ? null : Path.of(MemoryUtil.memUTF8(first)));
        } catch (RuntimeException | LinkageError failure) {
            result.completeExceptionally(failure);
        }
    });

    static Path show(DesktopPicker.Window window, DesktopPicker.Request r) {
        // The filter strings must remain valid until the callback, not just until SDL_Show* returns.
        try (var stack = MemoryStack.stackPush()) {
            var result = new CompletableFuture<Path>();
            var filters = r.save() ? null : SDL_DialogFileFilter.calloc(1, stack)
                    .name(stack.UTF8(r.label())).pattern(stack.UTF8(String.join(";", r.extensions())));
            var location = stack.UTF8((r.save() ? new File(r.directory(), r.suggestedName())
                    : r.directory()).getAbsolutePath());
            pending = result;
            window.onRender(() -> {
                if (r.save()) SDLDialog.SDL_ShowSaveFileDialog(CALLBACK, 0L, window.current(), null, location);
                else SDLDialog.SDL_ShowOpenFileDialog(CALLBACK, 0L, window.current(), filters, location, false);
                return true;
            });
            return result.join();
        } finally {
            pending = null;
        }
    }
}
