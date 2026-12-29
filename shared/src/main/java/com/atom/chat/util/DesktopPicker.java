package com.atom.chat.util;

import com.atom.chat.AtomChat;
import com.atom.chat.diagnostics.AtomChatLog;

import java.awt.AWTError;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Called by picker workers only. Never block the game loop or the EDT waiting for a dialog. */
public final class DesktopPicker {
    private static volatile String last = "not opened";

    private DesktopPicker() {}

    public static String diagnostic() {
        return last;
    }

    record Request(File directory, String title, String suggestedName, String label, Predicate<String> accept) {
        boolean save() { return suggestedName != null; }

        List<String> extensions() {
            return ImageFiles.extensions().stream().filter(ext -> accept.test("image" + ext))
                    .map(ext -> ext.substring(1)).toList();
        }

        boolean valid(Path path) {
            return save() || (Files.isRegularFile(path) && accept.test(path.getFileName().toString()));
        }
    }

    /** A null path ends the request without a selection. Unavailable APIs and driver errors must throw. */
    interface Dialog {
        Path show(Request request) throws Exception;
    }

    record Backend(String name, Dialog dialog) {}

    record Window(Consumer<Runnable> execute, LongSupplier handle) {
        long current() {
            long value = handle.getAsLong();
            if (value == 0) throw new IllegalStateException("Missing game window");
            return value;
        }

        <T> T onRender(Supplier<T> task) {
            var started = new CompletableFuture<Void>();
            var result = new CompletableFuture<T>();
            execute.accept(() -> {
                if (!started.complete(null)) return;
                try {
                    result.complete(task.get());
                } catch (Throwable failure) {
                    result.completeExceptionally(failure);
                }
            });
            try {
                started.get(2, TimeUnit.SECONDS);
            } catch (InterruptedException | ExecutionException | TimeoutException failure) {
                if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
                if (started.cancel(false)) throw new IllegalStateException("Game thread unavailable", failure);
            }
            // Never abandon an already launched native request and open a second dialog.
            return result.join();
        }
    }

    static synchronized Path choose(Window window, Request request, String invalidTitle,
                                    Runnable before, Runnable after, Runnable headless) {
        boolean debug = debugEnabled();
        try {
            traceWindow(window, "before", debug);
            if (before != null) before.run();
            traceWindow(window, "protected", debug);
            try {
                var backends = new ArrayList<Backend>();
                if (!android()) {
                    try {
                        NativeWindowOwner.register(window, backends);
                    } catch (RuntimeException | LinkageError unavailable) {
                        backends.add(new Backend("native window bindings", r -> { throw unavailable; }));
                    }
                    backends.add(new Backend("AWT FileDialog (unowned)", SwingPicker::systemDialog));
                }
                backends.add(new Backend("Swing", r -> {
                    AwtDisplay.claim();
                    if (!AwtDisplay.usable() || AwtDisplay.failure() != null) {
                        headless.run();
                        throw new IllegalStateException("AWT " + AwtDisplay.outcome(), AwtDisplay.failure());
                    }
                    return SwingPicker.choose(r, invalidTitle);
                }));
                return select(request, invalidTitle, backends, debug);
            } finally {
                traceWindow(window, "dialog_closed", debug);
                if (after != null) after.run();
                traceWindow(window, "restored", debug);
            }
        } catch (RuntimeException | LinkageError | AWTError failure) {
            AtomChat.LOGGER.warn(AtomChatLog.message("compat", "File picker failed"), failure);
            return null;
        }
    }

    private static boolean debugEnabled() {
        try {
            return com.atom.chat.config.AtomChatConfig.get().debug;
        } catch (RuntimeException | LinkageError unavailable) {
            // Diagnostic access must never prevent a picker from opening.
            return false;
        }
    }

    private static void traceWindow(Window window, String stage, boolean debug) {
        if (!debug || android()) return;
        try {
            String state = window.onRender(() -> NativeWindowOwner.snapshot(window.current()));
            AtomChatLog.diagnostic("picker", stage + " " + state);
        } catch (RuntimeException | LinkageError failure) {
            AtomChatLog.diagnostic("picker", stage + " snapshot_failed=" + failure.getClass().getSimpleName());
        }
    }

    static boolean android() {
        return System.getProperty("java.runtime.name", "").contains("Android")
                || System.getenv("ANDROID_ROOT") != null && System.getenv("ANDROID_DATA") != null
                || System.getenv("POJAV_RENDERER") != null;
    }

    static void reportNoSelection(String reason) {
        last = last + " | " + reason;
        AtomChat.LOGGER.warn(AtomChatLog.message("compat", "File picker ended without a selection: {}"), last);
    }

    static Path select(Request request, String invalidTitle, List<Backend> backends) {
        return select(request, invalidTitle, backends, false);
    }

    private static Path select(Request request, String invalidTitle, List<Backend> backends, boolean debug) {
        List<String> failures = new ArrayList<>();
        for (Backend backend : backends) {
            try {
                last = backend.name() + (failures.isEmpty() ? "" : " after " + failures);
                while (true) {
                    long started = System.nanoTime();
                    if (debug) AtomChatLog.diagnostic("picker", "backend=" + backend.name() + " open");
                    Path path;
                    try {
                        path = backend.dialog().show(request);
                    } finally {
                        if (debug) AtomChatLog.diagnostic("picker", "backend=" + backend.name()
                                + " returned elapsed_ms=" + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
                    }
                    if (path == null || request.valid(path)) return path;
                    // A filter is only a hint to some desktops. Stay with the same native UI.
                    request = new Request(request.directory(), invalidTitle, null, request.label(), request.accept());
                }
            } catch (Exception | LinkageError | AWTError failure) {
                failures.add(backend.name() + " " + failure.getClass().getSimpleName());
                last = "failed " + failures;
                AtomChat.LOGGER.warn(AtomChatLog.message("compat", "File picker backend failed: {}"),
                        backend.name(), failure);
                if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
                if (Thread.currentThread().isInterrupted()) return null;
            }
        }
        return null;
    }

    static File directory() {
        File home = new File(System.getProperty("user.home"));
        for (String name : List.of("Pictures", "图片")) {
            File folder = new File(home, name);
            if (folder.isDirectory()) return folder;
        }
        return home;
    }
}
