package com.atom.chat.wallpaper;

import com.atom.chat.AtomChat;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.diagnostics.AtomChatLog;
import io.github.humbleui.skija.*;
import io.github.humbleui.types.Rect;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** A choice is visible immediately. Its raster, PNG and file transaction finish independently. */
public final class WallpaperPresets {
    public record Preset(String id, int mode, int previewColor) { }
    private static final Preset[] PRESETS = {
        new Preset("cobalt",0,0xFF173B88), new Preset("planes",1,0xFFAD7055),
        new Preset("fluid",2,0xFF185648), new Preset("ribbons",3,0xFF863D65),
        new Preset("strata",4,0xFFAC804A), new Preset("chalk",5,0xFFE5DDC5),
        new Preset("silk",6,0xFF938D9E)
    };
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r,"AtomChat-WallpaperPreset"); thread.setDaemon(true); return thread;
    });
    private static final Map<String, Image> PREVIEWS = new ConcurrentHashMap<>();
    private static final Set<String> REQUESTED = ConcurrentHashMap.newKeySet();
    private static final WallpaperViewport VIEWPORT = new WallpaperViewport();
    private static volatile WallpaperViewport.Size renderSize = new WallpaperViewport.Size(576,1024,false);
    private static final AtomicBoolean SIZE_REFRESH_QUEUED = new AtomicBoolean();
    private static final String FAILED = "atomchat.feedback.wallpaperPresetFailed";

    /** Single-owner handoff. Cancellation can close an unclaimed raster, never an image being drawn. */
    static final class Frame {
        final Preset preset;
        final WallpaperViewport.Size size;
        final AtomicReference<Image> ready = new AtomicReference<>();
        final AtomicReference<Image> encoder = new AtomicReference<>();

        Frame(Preset preset, WallpaperViewport.Size size) {
            this.preset = preset;
            this.size = size;
        }

        void discard() {
            Image image = ready.getAndSet(null);
            if (image != null) image.close();
            image = encoder.getAndSet(null);
            if (image != null) image.close();
        }
    }

    private record Request(Frame frame, Path directory, Executor publication, BooleanSupplier config,
                           WallpaperStore.Source resizeSource) {}
    private static volatile Request pending;
    private static volatile Frame committed;
    private static volatile String error = "";
    private static final WallpaperGeneration<Request, WallpaperStore.Prepared> QUEUE = new WallpaperGeneration<>(
            WallpaperStore.class, WORKER, WallpaperPresets::prepare, WallpaperPresets::publish,
            WallpaperPresets::failed, prepared -> {
                if (prepared != null) WORKER.execute(prepared::discard);
            });

    private WallpaperPresets() { }
    public static Preset[] presets() { return PRESETS.clone(); }
    public static boolean loading() { return pending != null; }
    public static String error() { return error; }
    public static String selectedId() {
        Request selection = pending;
        return selection == null ? WallpaperStore.presetId() : selection.frame.preset.id();
    }

    static Frame visible() {
        Request selection = pending;
        return selection == null ? committed : selection.frame;
    }

    static boolean pending(Frame frame) {
        Request selection = pending;
        return selection != null && selection.frame == frame;
    }

    public static void cancelPending() {
        synchronized (WallpaperStore.class) {
            QUEUE.cancel();
            replacePending(null);
            error = "";
        }
    }

    static void forget() {
        if (committed != null) committed.discard();
        committed = null;
    }

    static void restored(String id, int width, int height) {
        forget();
        if (width <= WallpaperViewport.MAX_SIDE && height <= WallpaperViewport.MAX_SIDE) {
            committed = new Frame(find(id), new WallpaperViewport.Size(width, height, false));
        }
    }

    private static Preset find(String id) {
        for (Preset p : PRESETS) if (p.id().equals(id)) return p;
        throw new IllegalArgumentException("Unknown wallpaper preset: " + id);
    }

    // RuntimeEffect is immutable and context independent. No GPU image survives a frame.
    private static final class Program {
        static final RuntimeEffect EFFECT = RuntimeEffect.makeForShader(WallpaperShader.SOURCE);
    }

    static void draw(Canvas canvas, Preset preset, int width, int height, Paint paint) {
        draw(Program.EFFECT, canvas, preset, width, height, paint);
    }

    private static void draw(RuntimeEffect effect, Canvas canvas, Preset preset, int width, int height, Paint paint) {
        byte[] values = ByteBuffer.allocate(12).order(ByteOrder.nativeOrder())
                .putFloat(width).putFloat(height).putFloat(preset.mode()).array();
        try (Data data = Data.makeFromBytes(values);
             Shader shader = effect.makeShader(data, new Shader[0])) {
            canvas.drawRect(Rect.makeWH(width, height), paint.setShader(shader));
        }
    }

    static byte[] legacyPng(String id, int width, int height) {
        try (RuntimeEffect effect = RuntimeEffect.makeForShader(WallpaperShader.legacySource());
             Image image = raster(effect, find(id), width, height)) {
            return encode(image);
        }
    }

    private static Image raster(Preset preset, int width, int height) {
        return raster(Program.EFFECT, preset, width, height);
    }

    private static Image raster(RuntimeEffect effect, Preset preset, int width, int height) {
        if (width < 1 || height < 1 || width > WallpaperViewport.MAX_SIDE || height > WallpaperViewport.MAX_SIDE
                || (long) width * height > WallpaperViewport.MAX_PIXELS) {
            throw new IllegalArgumentException("Invalid raster dimensions");
        }
        try (Surface surface = Surface.makeRasterN32Premul(width, height); Paint paint = new Paint()) {
            draw(effect, surface.getCanvas(), preset, width, height, paint);
            return surface.makeImageSnapshot();
        }
    }

    private static byte[] encode(Image image) {
        try (Data png = image.encodeToData()) {
            if (png == null) throw new IllegalStateException("Wallpaper PNG encoding failed");
            return png.getBytes();
        }
    }

    public static byte[] renderPng(String id, int width, int height) {
        try (Image image = raster(find(id), width, height)) {
            return encode(image);
        }
    }

    public static void apply(String id) {
        apply(id, Runnable::run, () -> true);
    }

    /** The render thread only selects a shader. File installation and config remain one transaction. */
    public static void apply(String id, Executor publishOn, BooleanSupplier saveConfig) {
        Preset preset = find(id);
        com.atom.chat.theme.AppearancePresetStore.supersede();
        synchronized (WallpaperStore.class) {
            request(preset, publishOn, saveConfig, null);
        }
    }

    private static void request(Preset preset, Executor publishOn, BooleanSupplier saveConfig,
                                WallpaperStore.Source resizeSource) {
        error = "";
        var next = new Request(takeFrame(preset, renderSize), WallpaperStore.directory(), publishOn, saveConfig, resizeSource);
        replacePending(next);
        QUEUE.request(next, publishOn);
    }

    // Publish the new identity before releasing handles. A worker that loses the encoder
    // to discard() must also observe that its request is no longer current.
    private static void replacePending(Request next) {
        Request old = pending;
        pending = next;
        if (old != null) old.frame.discard();
    }

    private static WallpaperStore.Prepared prepare(Request request) {
        Frame frame = request.frame;
        Image cached = frame.encoder.getAndSet(null);
        if (cached == null) {
            if (pending != request) return null;
            renderFrame(frame);
            cached = frame.encoder.getAndSet(null);
        }
        try (Image image = cached) {
            if (pending != request) {
                frame.discard();
                return null;
            }
            byte[] png = encode(image);
            return pending == request ? WallpaperStore.preparePreset(request.directory, frame.preset.id(), png, request.resizeSource) : null;
        }
    }

    private static void renderFrame(Frame frame) {
        int w = frame.size.width(), h = frame.size.height();
        int bands = WallpaperRaster.bands(w, h);
        if (bands > 1) {
            try (Bitmap bitmap = new Bitmap()) {
                WallpaperRaster.render(bitmap, frame.preset, w, h, bands);
                // Independent image handles share the completed, immutable pixel buffer.
                frame.encoder.set(Image.makeFromBitmap(bitmap));
                frame.ready.set(Image.makeFromBitmap(bitmap));
            }
        } else {
            try (Surface surface = Surface.makeRasterN32Premul(w, h); Paint paint = new Paint()) {
                draw(surface.getCanvas(), frame.preset, w, h, paint);
                frame.encoder.set(surface.makeImageSnapshot());
                frame.ready.set(surface.makeImageSnapshot());
            }
        }
    }

    private static boolean publish(Request request, WallpaperStore.Prepared prepared) {
        if (!WallpaperStore.installPreset(request.frame.preset.id(), prepared, request.config)) {
            if (request.resizeSource != null) WORKER.execute(WallpaperStore::refresh);
            failed(new IllegalStateException("Wallpaper transaction rejected for " + request.frame.preset.id()));
            return false;
        }
        forget();
        committed = request.frame;
        pending = null;
        return true;
    }

    private static void failed(RuntimeException failure) {
        error = FAILED;
        replacePending(null);
        AtomChat.LOGGER.warn(AtomChatLog.message("resource", "Static preset generation failed"), failure);
    }

    /** Resting physical panel size only. Hot frames never acquire the publication/IO lock. */
    public static void viewport(int physicalWidth, int physicalHeight, long nowMs) {
        WallpaperViewport.Size size = VIEWPORT.update(physicalWidth, physicalHeight, nowMs);
        if (size != null) {
            renderSize = size;
            releasePrepared();
        } else if (!WallpaperStore.needsLegacyCheck()) return;
        if (SIZE_REFRESH_QUEUED.compareAndSet(false, true)) WORKER.execute(() -> {
            SIZE_REFRESH_QUEUED.set(false);
            WallpaperStore.verifyLegacy();
            synchronized (WallpaperStore.class) {
                Frame current = visible();
                if (current == null || current.size.equals(renderSize)) return;
                if (pending == null) request(current.preset, Runnable::run, () -> true, WallpaperStore.currentSource());
                else request(current.preset, pending.publication, pending.config, pending.resizeSource);
            }
        });
    }
    public static boolean resolutionLimited() { return renderSize.limited(); }

    /** Shell init only. Eligibility, cancellation and publication share the store lock. */
    public static void ensureFirstUse(AtomChatConfig config) {
        synchronized (WallpaperStore.class) {
            if (!config.wallpaperFirstUsePending) return;
            config.wallpaperFirstUsePending=false;
            if (!AtomChatConfig.saveChecked(config)) return;
            // First use deliberately keeps the theme background without a wallpaper.
        }
    }

    // Prepare only while the picker is in use. Each task yields the worker to real selections.
    // Cap speculative N32 storage at half a maximum-size wallpaper (32 MiB).
    private static final Map<String, Frame> PREPARED = new java.util.HashMap<>();
    private record Warmup(WallpaperViewport.Size size) {}
    private static volatile Warmup warming;

    private static Frame takeFrame(Preset preset, WallpaperViewport.Size size) {
        synchronized (PREPARED) {
            Frame frame = PREPARED.remove(preset.id());
            if (frame != null && frame.size == size) return frame;
            if (frame != null) frame.discard();
            return new Frame(preset, size);
        }
    }

    static void releasePrepared() {
        synchronized (PREPARED) {
            warming = null;
            PREPARED.values().forEach(Frame::discard);
            PREPARED.clear();
        }
    }

    private static void warm(Warmup batch, int index) {
        WallpaperViewport.Size size = batch.size;
        if (warming != batch || index == PRESETS.length
                || (long) size.width() * size.height() * (index + 1) > WallpaperViewport.MAX_PIXELS / 2) return;
        Frame frame = new Frame(PRESETS[index], size);
        try {
            if (!frame.preset.id().equals(selectedId())) {
                renderFrame(frame);
                synchronized (PREPARED) {
                    if (warming == batch && !frame.preset.id().equals(selectedId())) {
                        PREPARED.put(frame.preset.id(), frame);
                    } else frame.discard();
                }
            }
            WORKER.execute(() -> warm(batch, index + 1));
        } catch (RuntimeException failure) {
            frame.discard();
            AtomChat.LOGGER.warn(AtomChatLog.message("resource", "Preset preparation failed"), failure);
        }
    }

    /** The cards themselves never sample the full-size buffer. */
    public static Image preview(String id) {
        Preset preset = find(id);
        if (WallpaperStore.needsLegacyCheck() && preset == PRESETS[0]) WORKER.execute(WallpaperStore::verifyLegacy);
        if (warming == null && preset == PRESETS[PRESETS.length - 1]) {
            Warmup batch = new Warmup(renderSize);
            warming = batch;
            WORKER.execute(() -> warm(batch, 0));
        }
        Image ready = PREVIEWS.get(id);
        if (ready != null || !REQUESTED.add(id)) return ready;
        WORKER.execute(() -> {
            try { PREVIEWS.put(id, raster(preset, 144, 256)); }
            catch (RuntimeException failure) {
                AtomChat.LOGGER.warn(AtomChatLog.message("resource", "Preset preview failed: {}"), id, failure);
            }
        });
        return null;
    }
}
