package com.atom.chat.wallpaper;

import java.util.concurrent.Executor;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;

/** One running render and one replaceable request. Only the latest may publish on the client. */
final class WallpaperGeneration<I, R> {
    private final Object lock;
    private final Executor executor;
    private final Function<I, R> render;
    private final BiPredicate<I, R> publish;
    private final Consumer<RuntimeException> failure;
    private final Consumer<R> discard;
    private record Request<I>(I input, Executor publication) {}
    private Request<I> pending;
    private boolean draining;
    private long generation;

    WallpaperGeneration(Object lock, Executor executor, Function<I, R> render,
                        BiPredicate<I, R> publish, Consumer<RuntimeException> failure) {
        this(lock, executor, render, publish, failure, ignored -> {});
    }

    WallpaperGeneration(Object lock, Executor executor, Function<I, R> render,
                        BiPredicate<I, R> publish, Consumer<RuntimeException> failure, Consumer<R> discard) {
        this.lock = lock;
        this.executor = executor;
        this.render = render;
        this.publish = publish;
        this.failure = failure;
        this.discard = discard;
    }

    void request(I input) {
        request(input, Runnable::run);
    }

    void request(I input, Executor publication) {
        synchronized (lock) {
            pending = new Request<>(input, publication);
            generation++;
            if (!draining) {
                draining = true;
                executor.execute(this::drain);
            }
        }
    }

    void cancel() {
        synchronized (lock) {
            generation++;
            pending = null;
        }
    }

    private void drain() {
        while (true) {
            Request<I> request;
            long token;
            synchronized (lock) {
                request = pending;
                pending = null;
                token = generation;
                if (request == null) {
                    draining = false;
                    return;
                }
            }
            try {
                R result = render.apply(request.input());
                try {
                    request.publication().execute(() -> {
                        synchronized (lock) {
                            if (token == generation) {
                                try { publish.test(request.input(), result); }
                                catch (RuntimeException error) { failure.accept(error); }
                                return;
                            }
                        }
                        discard.accept(result);
                    });
                } catch (RuntimeException rejected) {
                    discard.accept(result);
                    throw rejected;
                }
            } catch (RuntimeException error) {
                synchronized (lock) {
                    if (token == generation) failure.accept(error);
                }
            }
        }
    }
}
