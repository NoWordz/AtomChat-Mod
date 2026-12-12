package com.atom.chat.wallpaper;

import io.github.humbleui.skija.Bitmap;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.types.IRect;

import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Full-size CPU rasterization. Only the existing wallpaper worker waits for the helper threads. */
final class WallpaperRaster {
    private static final int MAX_BANDS = Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() / 2));

    private WallpaperRaster() {}

    // Use the caller for one band. Small images and low-core hosts never start the pool.
    private static final class Helpers {
        private static final int SIZE = Math.max(1, MAX_BANDS - 1);
        private static final ThreadPoolExecutor POOL = new ThreadPoolExecutor(SIZE, SIZE,
                10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), task -> {
                    var thread = new Thread(task, "AtomChat-WallpaperRaster");
                    thread.setDaemon(true);
                    return thread;
                });
        static { POOL.allowCoreThreadTimeOut(true); }
    }

    static int bands(int width, int height) {
        // Avoid thread handoffs for tiles smaller than a 256 x 256 image.
        return Math.max(1, Math.min(MAX_BANDS, width * height / 65536));
    }

    static void render(Bitmap bitmap, WallpaperPresets.Preset preset, int width, int height, int bands) {
        if (!bitmap.allocN32Pixels(width, height)) throw new IllegalStateException("Cannot allocate wallpaper pixels");
        var tasks = new ArrayList<CompletableFuture<Void>>(bands - 1);
        try {
            for (int i = 0; i < bands - 1; i++) {
                int top = height * i / bands;
                int bottom = height * (i + 1) / bands;
                tasks.add(CompletableFuture.runAsync(
                        () -> drawBand(bitmap, preset, width, height, top, bottom), Helpers.POOL));
            }
            drawBand(bitmap, preset, width, height, height * (bands - 1) / bands, height);
        } finally {
            // A failed or cancelled choice must never release shared pixels while a writer is active.
            CompletableFuture.allOf(tasks.toArray(CompletableFuture<?>[]::new)).join();
        }
        bitmap.setImmutable();
    }

    private static void drawBand(Bitmap bitmap, WallpaperPresets.Preset preset, int width, int height,
                                 int top, int bottom) {
        try (var tile = new Bitmap()) {
            synchronized (bitmap) {
                if (!bitmap.extractSubset(tile, IRect.makeLTRB(0, top, width, bottom))) {
                    throw new IllegalStateException("Cannot address wallpaper rows");
                }
            }
            try (var pixels = tile.peekPixels(); var surface = Surface.makeRasterDirect(pixels);
                 var paint = new Paint()) {
                var canvas = surface.getCanvas();
                // Limit writes with the tile, but preserve the original shader's absolute coordinates.
                canvas.translate(0, -top);
                WallpaperPresets.draw(canvas, preset, width, height, paint);
            }
        }
    }
}
