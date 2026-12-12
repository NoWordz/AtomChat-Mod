package com.atom.chat.banner;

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
 * Decoded profile-banner cache. The same two rules as {@code WallpaperImage}
 * apply, because a banner is the same kind of input — a user photo that can
 * be several megapixels:
 *
 * <ul>
 *   <li>The decode never runs on the render thread — a background daemon does
 *       the work and the banner simply draws its gradient until it lands.</li>
 *   <li>The bitmap is downscaled once to at most {@link #MAX_DIM} on its long
 *       edge. At {@code MAX_DIM} even a 4K photo stays under ~2 MB and is
 *       still far sharper than the s(88)-high banner will ever display.</li>
 * </ul>
 *
 * <p>The cover crop itself happens at draw time (the banner's aspect depends
 * on the panel width), not here — this class only owns the decode.</p>
 */
public final class BannerImage {
    /** Longest allowed side of the cached bitmap, in pixels. */
    public static final int MAX_DIM = 1024;

    private static final AtomicInteger GENERATION = new AtomicInteger();

    /**
     * Guards the close/assign pair on {@code decoded}: the decode worker
     * closes the replaced bitmap while the render thread's {@link #release()}
     * may close the very same one — Skija's Managed.close() throws on an
     * already-closed object, so without this lock the narrow race crashes the
     * render frame instead of just wasting a bitmap.
     */
    private static final Object LOCK = new Object();

    private static volatile Image decoded;
    private static volatile Path decodedFrom;
    private static volatile boolean failed;

    private BannerImage() {
    }

    /**
     * Returns the decoded banner, kicking off a background decode the first
     * time a file appears (and again whenever the file changes). Returns null
     * while that is in flight or when the decode failed — callers keep
     * drawing the gradient fallback.
     */
    public static Image current(Path path) {
        if (path == null) {
            release();
            return null;
        }
        if (path.equals(decodedFrom)) {
            synchronized (LOCK) {
                return failed ? null : decoded;
            }
        }
        startLoad(path);
        return null;
    }

    public static Image prepare(Path path) throws IOException {
        if (path == null) return null;
        Image source = ClientImageFile.decode(ClientImageFile.read(path));
        try {
            return downscale(source);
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
                        "resource", "Could not decode banner {}"), path, error);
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
        }, "AtomChat-BannerDecode");
        worker.setDaemon(true);
        worker.start();
    }

    private static Image downscale(Image source) {
        if (source == null) {
            return null;
        }
        int w = source.getWidth();
        int h = source.getHeight();
        float scale = Math.min(1.0F, Math.min((float) MAX_DIM / w, (float) MAX_DIM / h));
        if (scale >= 0.999F) {
            return source;
        }
        int tw = Math.max(1, Math.round(w * scale));
        int th = Math.max(1, Math.round(h * scale));
        try (Surface surface = Surface.makeRasterN32Premul(tw, th)) {
            Canvas canvas = surface.getCanvas();
            try (Paint paint = new Paint().setAntiAlias(true)) {
                canvas.drawImageRect(source,
                        Rect.makeXYWH(0, 0, w, h),
                        Rect.makeXYWH(0, 0, tw, th),
                        SamplingMode.LINEAR, paint, false);
            }
            source.close();
            return surface.makeImageSnapshot();
        }
    }
}
