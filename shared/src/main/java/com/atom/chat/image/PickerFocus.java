package com.atom.chat.image;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/** Game-thread state shared across screens. A second dialog can open before focus is granted. */
public final class PickerFocus {
    static final PickerFocus GAME = new PickerFocus();

    interface Window {
        default boolean autoIconify() { return true; }
        default boolean focused() { return true; }
        void setAutoIconify(boolean enabled);
    }

    private Window suspended;
    private int open;

    void prepare(Consumer<Runnable> render, Window window) {
        var ready = new CompletableFuture<Void>();
        render.accept(() -> {
            if (ready.isDone()) return;
            try {
                if (suspended == null && window.autoIconify()) {
                    window.setAutoIconify(false);
                    suspended = window;
                }
                open++;
                if (!ready.complete(null)) finish();
            } catch (RuntimeException | Error failure) {
                ready.completeExceptionally(failure);
            }
        });
        try {
            ready.get(2, TimeUnit.SECONDS);
        } catch (InterruptedException | TimeoutException failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            if (!ready.completeExceptionally(failure) && !ready.isCompletedExceptionally()) render.accept(this::finish);
            throw new IllegalStateException("Game window did not prepare for the picker", failure);
        } catch (ExecutionException failure) {
            throw new IllegalStateException("Cannot suspend fullscreen minimization", failure.getCause());
        }
    }

    void finish() {
        if (open > 0) open--;
        restoreIfFocused();
    }

    void restoreIfFocused() {
        if (suspended != null && open == 0 && suspended.focused()) {
            suspended.setAutoIconify(true);
            suspended = null;
        }
    }

    public static void checkGameFocus() {
        GAME.restoreIfFocused();
    }
}
