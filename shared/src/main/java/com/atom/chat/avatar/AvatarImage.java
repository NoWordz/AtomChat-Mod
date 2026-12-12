package com.atom.chat.avatar;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.types.Rect;

import com.atom.chat.image.ClientImageFile;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Decoded custom-avatar cache. The avatar is always rendered as a circle, so
 * non-square photos are centre-cropped to a square (QQ behaviour, grilled
 * 2026-09-05) before being downscaled.
 *
 * <p>The same two rules as {@code WallpaperImage} apply: the decode never
 * runs on the render thread (background daemon + generation guard, latest
 * request wins), and the bitmap is kept small — avatars display well under
 * 100 px, so {@link #MAX_DIM} is far beyond anything the UI will ever draw.
 */
public final class AvatarImage {
    /** Longest allowed side of the cached bitmap, in pixels. */
    public static final int MAX_DIM = 256;

    private static final AtomicInteger GENERATION = new AtomicInteger();

    private static final Object LOCK = new Object();
    private static volatile Image decoded;
    private static volatile Path decodedFrom;
    private static volatile boolean failed;

    private AvatarImage() {
    }

    /**
     * Returns the decoded avatar, kicking off a background decode the first
     * time a file appears (and again whenever the file changes). Returns null
     * while that is in flight or when the decode failed — callers keep drawing
     * the skin fallback.
     */
    public static Image current(Path path) {
        if (path == null) {
            release();
            return null;
        }
        if (path.equals(decodedFrom)) {
            return failed ? null : decoded;
        }
        startLoad(path);
        return null;
    }

    public static Image prepare(Path path) throws IOException {
        if (path == null) return null;
        Image source = ClientImageFile.decode(ClientImageFile.read(path));
        try {
            return squareCrop(source);
        } catch (RuntimeException failure) {
            if (!source.isClosed()) source.close();
            throw failure;
        }
    }

    /** The new bitmap is ready before ownership of the old bitmap is released. */
    public static void publish(Path path, Image image) {
        synchronized (LOCK) {
            GENERATION.incrementAndGet();
            Image old = decoded;
            decoded = image;
            decodedFrom = path;
            failed = false;
            if (old != null) old.close();
        }
    }

    public static void release() {
        publish(null, null);
    }

    private static void startLoad(Path path) {
        int generation;
        synchronized (LOCK) {
            if (path.equals(decodedFrom)) return;
            decodedFrom = path;
            failed = false;
            generation = GENERATION.incrementAndGet();
        }
        Thread worker = new Thread(() -> {
            Image result = null;
            try {
                result = prepare(path);
            } catch (IOException | RuntimeException error) {
                com.atom.chat.AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message(
                        "resource", "Could not decode avatar {}"), path, error);
            }
            synchronized (LOCK) {
                if (generation != GENERATION.get()) {
                    if (result != null) result.close();
                } else if (result != null) {
                    publish(path, result);
                } else {
                    failed = decoded == null;
                }
            }
        }, "AtomChat-AvatarDecode");
        worker.setDaemon(true);
        worker.start();
    }

    private static Image squareCrop(Image source) {
        if (source == null) {
            return null;
        }
        int w = source.getWidth();
        int h = source.getHeight();
        int side = Math.min(w, h);
        int sx = (w - side) / 2;
        int sy = (h - side) / 2;
        float scale = Math.min(1.0F, (float) MAX_DIM / side);
        int target = Math.max(1, Math.round(side * scale));
        try (Surface surface = Surface.makeRasterN32Premul(target, target)) {
            Canvas canvas = surface.getCanvas();
            try (Paint paint = new Paint().setAntiAlias(true)) {
                canvas.drawImageRect(source,
                        Rect.makeXYWH(sx, sy, side, side),
                        Rect.makeXYWH(0, 0, target, target),
                        SamplingMode.LINEAR, paint, false);
            }
            source.close();
            return surface.makeImageSnapshot();
        }
    }
}
