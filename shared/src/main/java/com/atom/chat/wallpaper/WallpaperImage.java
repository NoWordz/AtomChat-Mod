package com.atom.chat.wallpaper;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.types.Rect;

import com.atom.chat.AtomChat;
import com.atom.chat.diagnostics.AtomChatLog;
import java.nio.file.Path;

/**
 * Decoded wallpaper cache. Decoding a user photo can be several megapixels, so
 * two rules apply:
 *
 * <ul>
 *   <li>The decode never runs on the render thread — a background daemon does
 *       the work and the panel simply draws the fallback until it lands.</li>
     *   <li>A custom bitmap is downscaled once to at most {@link #MAX_DIM} on its long
 *       edge. A 4K photo decoded raw would sit in memory at ~33 MB forever;
 *       at {@code MAX_DIM} it is under 2 MB and still far sharper than the
 *       panel will ever display.</li>
 * </ul>
 */
public final class WallpaperImage {
    /** Longest allowed side of the cached bitmap, in pixels. */
    public static final int MAX_DIM = 1024;

    private static final java.util.concurrent.atomic.AtomicInteger GENERATION =
            new java.util.concurrent.atomic.AtomicInteger();

    private static volatile Image decoded;
    private static volatile Path decodedFrom;
    // Only the render thread owns adopted images. Keep the previous decode alive until commit,
    // so a failed choice can immediately draw it again.
    private static WallpaperPresets.Frame provisional;
    private static Image candidate;
    private static WallpaperPresets.Frame direct;
    private static Image directKey;
    private static volatile long decodedRevision = -1;
    private static WallpaperComposition.Direction lastDirection = WallpaperComposition.Direction.PORTRAIT;

    public static WallpaperComposition.Direction observeViewport(float width, float height) {
        lastDirection = WallpaperComposition.Direction.of(width, height, lastDirection);
        return lastDirection;
    }

    public static WallpaperComposition.Frame region(Image image, float width, float height) {
        if (image != decoded || decodedRevision != WallpaperStore.revision()) return null;
        WallpaperComposition composition = WallpaperStore.composition();
        if (composition == null || width <= 0 || height <= 0) return null;
        var direction = WallpaperComposition.Direction.of(width, height, lastDirection);
        return composition.frame(direction).cover(image.getWidth(), image.getHeight(), width / (double) height);
    }


    private WallpaperImage() {
    }

    /**
     * Borrowed until the next draw. Both panel and glass pass this handle to CardBackdrop.
     * Before the immutable CPU image arrives the handle selects procedural drawing; its
     * contents are never sampled. In particular it is independent of the card thumbnails.
     */
    public static Image current(Path path) {
        WallpaperPresets.Frame frame = WallpaperPresets.visible();
        if (frame != provisional) {
            if (candidate != null) candidate.close();
            candidate = null;
            provisional = frame;
        }
        if (frame != null) {
            if (candidate == null && frame.ready.get() != null) candidate = frame.ready.getAndSet(null);
            if (WallpaperPresets.pending(frame)) {
                return candidate != null ? candidate : direct(frame);
            }
            if (candidate != null) {
                replaceDecoded(path, candidate);
                candidate = null;
            }
        }
        if (path == null) {
            if (decodedFrom != null) release();
            return null;
        }
        if (!path.equals(decodedFrom) || decodedRevision != WallpaperStore.revision()) startLoad(path);
        Image image = decoded;
        return image == null && frame != null ? direct(frame) : image;
    }

    private static Image direct(WallpaperPresets.Frame frame) {
        direct = frame;
        if (directKey == null) {
            try (Surface key = Surface.makeRasterN32Premul(1, 1)) {
                directKey = key.makeImageSnapshot();
            }
        }
        return directKey;
    }

    /** Resolve the procedural handle at the actual destination, including picture recording.
     * Rendering to a sibling surface preserves the exact source grid and linear cover sampling. */
    public static void drawDirect(Canvas canvas, Image image, float x, float y, float w, float h, Paint paint) {
        if (!isDirect(image)) throw new IllegalArgumentException("Expected a procedural wallpaper");
        int width = direct.size.width(), height = direct.size.height();
        float scale = Math.max(w / width, h / height);
        float left = x + (w - width * scale) / 2, top = y + (h - height * scale) / 2;
        try (Surface target = canvas.getSurface();
             Surface layer = target == null ? null : target.makeSurface(width, height)) {
            if (layer != null) {
                try (Paint source = new Paint()) {
                    WallpaperPresets.draw(layer.getCanvas(), direct.preset, width, height, source);
                }
                try (Image raster = layer.makeImageSnapshot()) {
                    canvas.drawImageRect(raster, Rect.makeWH(width, height),
                            Rect.makeXYWH(left, top, width * scale, height * scale), SamplingMode.LINEAR, paint, false);
                }
                return;
            }
        }
        int save = canvas.save();
        try {
            canvas.translate(left, top);
            canvas.scale(scale, scale);
            WallpaperPresets.draw(canvas, direct.preset, width, height, paint);
        } finally {
            canvas.restoreToCount(save);
        }
    }

    static boolean hasDecoded(long revision) {
        return decoded != null && decodedRevision == revision;
    }

    public static boolean isDirect(Image image) {
        return image != null && image == directKey && direct != null;
    }

    private static synchronized void replaceDecoded(Path path, Image image) {
        GENERATION.incrementAndGet();
        if (decoded != null) decoded.close();
        decoded = image;
        decodedFrom = path;
        decodedRevision = WallpaperStore.revision();
    }

    /** Drops the cached bitmap; the next frame re-decodes from disk. */
    public static synchronized void release() {
        replaceDecoded(null, null);
        if (candidate != null) candidate.close();
        candidate = null;
        provisional = null;
        direct = null;
        if (directKey != null) directKey.close();
        directKey = null;
    }

    private static synchronized void startLoad(Path path) {
        if (path.equals(decodedFrom) && decodedRevision == WallpaperStore.revision()) {
            return;
        }
        replaceDecoded(path, null);
        // Claimed synchronously so the next frame cannot re-trigger the load
        // while the decode is still in flight. Decodes are rare (user action),
        // so one thread per change is fine; the generation counter makes the
        // latest request win if the user swaps files mid-decode.

        int generation = GENERATION.get();
        String identity = WallpaperStore.currentSource().identity();
        int maxSide = WallpaperStore.isGeneratedImage() ? WallpaperViewport.MAX_SIDE : MAX_DIM;
        Thread worker = new Thread(() -> {
            Image result = null;
            try {
                com.atom.chat.util.DataMigration.noLinks(path);
                byte[] bytes = WallpaperStore.readThumbnailSource(path, identity);
                result = downscale(Image.makeFromEncoded(bytes), maxSide);
            } catch (java.io.IOException | RuntimeException | LinkageError failure) {
                AtomChat.LOGGER.warn(AtomChatLog.message(
                        "resource", "Wallpaper decode failed: {}"), path, failure);
            }
            synchronized (WallpaperImage.class) {
                if (generation == GENERATION.get()) {
                    decoded = result;
                } else if (result != null) {
                    result.close();
                }
            }
        }, "AtomChat-WallpaperDecode");
        worker.setDaemon(true);
        worker.start();
    }

    /** Fits the image inside {@link #MAX_DIM} without ever upscaling it. */
    public static Image downscale(Image source, int maxSide) {
        if (source == null) {
            return null;
        }
        int w = source.getWidth();
        int h = source.getHeight();
        float scale = Math.min(1.0F, Math.min((float) maxSide / w, (float) maxSide / h));
        if (scale >= 0.999F) {
            return source;
        }
        int tw = Math.max(1, Math.round(w * scale));
        int th = Math.max(1, Math.round(h * scale));
        try (source; Surface surface = Surface.makeRasterN32Premul(tw, th)) {
            Canvas canvas = surface.getCanvas();
            try (Paint paint = new Paint().setAntiAlias(true)) {
                canvas.drawImageRect(source,
                        Rect.makeXYWH(0, 0, w, h),
                        Rect.makeXYWH(0, 0, tw, th),
                        SamplingMode.LINEAR, paint, false);
            }
            return surface.makeImageSnapshot();
        }
    }
}
