package com.atom.chat.render;

import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Only reached from the client tick after AtomLib has made Skija available. */
public final class GraphicsInitializers {
    private static final Map<String, Runnable> PENDING = new TreeMap<>();
    private static volatile boolean pending;

    private GraphicsInitializers() {}

    public static synchronized void register(String id, Runnable initializer) {
        if (PENDING.putIfAbsent(id, Objects.requireNonNull(initializer)) != null) {
            throw new IllegalArgumentException("Duplicate pending UI initializer: " + id);
        }
        pending = true;
    }

    static void runPending() {
        if (!pending) return;
        Map<String, Runnable> ready;
        synchronized (GraphicsInitializers.class) {
            ready = new TreeMap<>(PENDING);
            PENDING.clear();
            pending = false;
        }
        ready.forEach((id, initializer) -> {
            try {
                initializer.run();
            } catch (RuntimeException | LinkageError failure) {
                System.getLogger(GraphicsInitializers.class.getName()).log(
                        System.Logger.Level.WARNING, "UI initializer failed: " + id, failure);
            }
        });
    }
}
