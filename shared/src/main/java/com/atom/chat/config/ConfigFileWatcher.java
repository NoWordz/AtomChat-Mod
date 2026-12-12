package com.atom.chat.config;

import com.atom.chat.AtomChat;
import com.atom.chat.diagnostics.AtomChatLog;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static java.nio.file.StandardWatchEventKinds.*;

/** One event loop per logical side. Only registered roots are ever published. */
public final class ConfigFileWatcher implements AutoCloseable {
    private static final long QUIET_MS = 220;
    private final List<Path> roots;
    private final Consumer<Set<Path>> listener;
    private final Thread worker;
    private final Map<WatchKey,Path> directories = new HashMap<>();
    private volatile boolean closed;
    private volatile WatchService service;

    public ConfigFileWatcher(String name, List<Path> paths, Runnable listener) {
        this(name, paths, changed -> listener.run());
    }

    public ConfigFileWatcher(String name, List<Path> paths, Consumer<Set<Path>> listener) {
        roots = paths.stream().map(path -> path.toAbsolutePath().normalize()).distinct().toList();
        this.listener = listener;
        worker = new Thread(this::run, "AtomChat-" + name);
        worker.setDaemon(true);
        try {
            connect();
        } catch (IOException | UnsupportedOperationException | SecurityException failure) {
            disconnect();
            report(failure);
        }
        worker.start();
    }

    private void connect() throws IOException {
        service = FileSystems.getDefault().newWatchService();
        for (Path root : roots) subscribe(root);
    }

    // Keep the parent subscribed too: editors may replace the whole directory.
    private void subscribe(Path root) throws IOException {
        Path parent = root.getParent();
        while (parent != null && !Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) {
            parent = parent.getParent();
        }
        if (parent != null) register(parent);
        if (Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override public FileVisitResult preVisitDirectory(Path directory,
                        java.nio.file.attribute.BasicFileAttributes attrs) throws IOException {
                    register(directory);
                    return FileVisitResult.CONTINUE;
                }
            });
        }
    }

    private void register(Path directory) throws IOException {
        WatchKey key = directory.register(service, ENTRY_CREATE, ENTRY_DELETE, ENTRY_MODIFY);
        directories.put(key, directory);
    }

    private void run() {
        try {
            while (!closed) {
                try {
                    if (service == null) {
                        TimeUnit.SECONDS.sleep(5);
                        if (closed) return;
                        publish(Set.copyOf(roots));
                        connect();
                        AtomChat.LOGGER.info(AtomChatLog.message("config", "File notifications restored for {}"), worker.getName());
                    }
                    watch();
                } catch (IOException | UnsupportedOperationException | SecurityException failure) {
                    boolean first = service != null;
                    disconnect();
                    if (first && !closed) report(failure);
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            disconnect();
        }
    }

    private void watch() throws InterruptedException, IOException {
        Set<Path> dirty = new HashSet<>();
        Set<Path> subscribe = new HashSet<>();
        long deadline = 0;
        while (!closed) {
            WatchKey key = dirty.isEmpty() ? service.take() :
                    service.poll(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            if (key == null) {
                for (Path root : subscribe) subscribe(root);
                subscribe.clear();
                publish(Set.copyOf(dirty));
                dirty.clear();
                continue;
            }
            Path base = directories.get(key);
            boolean relevant = false;
            for (WatchEvent<?> event : key.pollEvents()) {
                if (base == null || event.kind() == OVERFLOW) {
                    dirty.addAll(roots);
                    subscribe.addAll(roots);
                    relevant = true;
                    continue;
                }
                Path changed = base.resolve((Path) event.context());
                // Registering a directory can itself change its metadata on Windows.
                // Individual file events carry the actual content changes.
                if (event.kind() == ENTRY_MODIFY && Files.isDirectory(changed, LinkOption.NOFOLLOW_LINKS)) continue;
                for (Path root : roots) {
                    if (!changed.startsWith(root) && !root.startsWith(changed)) continue;
                    dirty.add(root);
                    relevant = true;
                    if (event.kind() == ENTRY_CREATE && (root.startsWith(changed)
                            || Files.isDirectory(changed, LinkOption.NOFOLLOW_LINKS))) {
                        subscribe.add(root);
                    }
                }
            }
            if (!key.reset()) {
                directories.remove(key);
                for (Path root : roots) {
                    if (base != null && (base.startsWith(root) || root.startsWith(base))) {
                        subscribe.add(root);
                        dirty.add(root);
                        relevant = true;
                    }
                }
            }
            if (relevant) deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(QUIET_MS);
        }
    }

    private void publish(Set<Path> changed) {
        if (closed) return;
        try {
            listener.accept(changed);
        } catch (RuntimeException failure) {
            AtomChat.LOGGER.error(AtomChatLog.message("config", "Could not refresh {}"), changed, failure);
        }
    }

    private void report(Exception failure) {
        AtomChat.LOGGER.warn(AtomChatLog.message("config",
                "File notifications unavailable for {}, rechecking every five seconds"), worker.getName(), failure);
    }

    private void disconnect() {
        WatchService current = service;
        service = null;
        directories.clear();
        if (current != null) {
            try { current.close(); }
            catch (IOException failure) {
                AtomChat.LOGGER.warn(AtomChatLog.message("config", "Could not close file notifications"), failure);
            }
        }
    }

    @Override public void close() {
        closed = true;
        worker.interrupt();
    }
}
