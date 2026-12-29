package com.atom.chat.image;

import com.atom.chat.AtomChat;
import com.atom.chat.mixin.MouseHandlerAccessor;
import org.lwjgl.sdl.SDLHints;
import org.lwjgl.sdl.SDLVideo;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** Preserves the SDL window state around a native file picker. */
public final class NativeDialogBridge {
    public interface Host {
        Minecraft client();
    }

    public interface NativeWindow extends PickerFocus.Window {
        void setAutoIconify(boolean value);

        void focus();

        /** Drops every key the dialog swallowed. */
        void releaseKeys();

        /** Clears the mouse button the picker was opened with. */
        void clearMousePress();

        /** Puts {@code text} on the system clipboard; throws when the platform refuses. */
        void setClipboard(String text);

    }

    /** The production native surfaces, reading the window through the host's client handle. */
    private static NativeWindow sdlWindow(Host host) {
        return new NativeWindow() {
            private static final String MINIMIZE_HINT = SDLHints.SDL_HINT_VIDEO_MINIMIZE_ON_FOCUS_LOSS;
            @Override
            public boolean focused() {
                return (SDLVideo.SDL_GetWindowFlags(host.client().getWindow().handle())
                        & SDLVideo.SDL_WINDOW_INPUT_FOCUS) != 0;
            }

            @Override
            public boolean autoIconify() {
                return SDLHints.SDL_GetHintBoolean(MINIMIZE_HINT, true);
            }

            private boolean suspended;
            private String previousHint;

            @Override
            public void setAutoIconify(boolean value) {
                if (!value && !suspended) {
                    previousHint = SDLHints.SDL_GetHint(MINIMIZE_HINT);
                    suspended = SDLHints.SDL_SetHint(MINIMIZE_HINT, "0");
                    if (!suspended && SDLHints.SDL_GetHintBoolean(MINIMIZE_HINT, true)) {
                        throw new IllegalStateException("SDL refused to disable fullscreen minimization");
                    }
                } else if (value && suspended) {
                    boolean restored = previousHint == null ? SDLHints.SDL_ResetHint(MINIMIZE_HINT)
                            : SDLHints.SDL_SetHint(MINIMIZE_HINT, previousHint);
                    if (!restored) AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message(
                            "compat", "SDL could not restore the fullscreen minimize hint"));
                    suspended = false;
                    previousHint = null;
                }
            }

            @Override
            public void focus() {
                var client = host.client();
                SDLVideo.SDL_RaiseWindow(client.getWindow().handle());
                client.mouseHandler.resyncMousePosition();
            }

            @Override
            public void releaseKeys() {
                KeyMapping.releaseAll();
            }

            @Override
            public void clearMousePress() {
                if (host.client().mouseHandler != null) {
                    ((MouseHandlerAccessor) host.client().mouseHandler).atomchat$setActiveButton(null);
                }
            }

            @Override
            public void setClipboard(String text) {
                host.client().keyboardHandler.setClipboard(text);
            }

        };
    }

    private final NativeWindow nativeWindow;
    private final PickerFocus dialogs;
    /**
     * The hop onto the render thread. The production value is
     * {@code host.client().execute(task)} — the same handle, the same null
     * before {@code init()}, the same exception.
     */
    private final Consumer<Runnable> renderHop;

    public NativeDialogBridge(Host host) {
        this(host, sdlWindow(host), task -> host.client().execute(task), PickerFocus.GAME);
    }

    /**
     * The two collaborators above, spelled out. Package-private and test-facing:
     * the production values are the ones the public constructor passes in.
     */
    NativeDialogBridge(Host host, NativeWindow nativeWindow, Consumer<Runnable> renderHop) {
        this(host, nativeWindow, renderHop, new PickerFocus());
    }

    private NativeDialogBridge(Host host, NativeWindow nativeWindow, Consumer<Runnable> renderHop, PickerFocus dialogs) {
        this.dialogs = dialogs;
        this.nativeWindow = nativeWindow;
        this.renderHop = renderHop;
    }

    /**
     * Runs an SDL call on the render thread and waits for it to land. The wait
     * is bounded: a render thread that is not coming back must not pin the
     * worker thread that opened a dialog.
     */
    public void runOnRender(Runnable task) {
        CountDownLatch done = new CountDownLatch(1);
        renderHop.accept(() -> {
            try {
                task.run();
            } finally {
                done.countDown();
            }
        });
        try {
            done.await(2L, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Temporarily keeps exclusive fullscreen visible when the picker owns focus. */
    public void suppressAutoIconify() {
        dialogs.prepare(renderHop, nativeWindow);
    }

    public void restoreAutoIconify() {
        runOnRender(dialogs::finish);
    }

    /**
     * Returns OS focus to the game window after the native picker closes, and
     * clears any key/button state the dialog left behind. SDL window calls are
     * not thread-safe, so the work hops onto the render thread.
     */
    public void refocusWindow() {
        renderHop.accept(() -> {
            nativeWindow.releaseKeys();
            nativeWindow.clearMousePress();
            nativeWindow.focus();
            dialogs.restoreIfFocused();
        });
    }

    /**
     * Puts {@code text} on the clipboard and reports whether it worked. A
     * failure must not escape: the click handler that reports the copy has
     * nothing to fall back to, and letting it throw used to leave the context
     * menu stuck open.
     */
    public boolean copyToClipboard(String text) {
        try {
            nativeWindow.setClipboard(text);
            return true;
        } catch (Throwable t) {
            // Never let a clipboard failure abort the click handler: it used to
            // leave the menu stuck open with no clue why. The boolean lets the
            // caller show a failure instead of a success.
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("resource", "Failed to copy message to clipboard"), t);
            return false;
        }
    }
}
