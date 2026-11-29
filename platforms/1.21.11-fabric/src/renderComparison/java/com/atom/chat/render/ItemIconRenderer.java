package com.atom.chat.render;

import com.atom.chat.api.card.ShareCard;
import com.atom.chat.card.BuiltInCardAdapter;
import com.atom.chat.text.RichText;
import com.atom.lib.client.render.BorrowedFrame;
import com.atom.lib.client.render.MinecraftRenderBridge;
import com.atom.lib.client.render.item.ItemIconFrame;
import com.atom.lib.client.render.item.ItemIconRequest;
import com.atom.lib.geometry.Rect;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.Surface;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.chat.HoverEvent;

/** Prepared native item models painted into the same canvas as their chat cards. */
public final class ItemIconRenderer {
    private static final int PIXELS = 64;
    private static final int LIMIT = 128;
    private static final Map<HoverEvent.ShowItem, Request> REQUESTS = new LinkedHashMap<>();
    private static Map<HoverEvent.ShowItem, String> prepared = Map.of();
    private static ItemIconFrame frame;
    private static Recording recording;
    private static Object snapshotBatch;
    private static final Map<String, Image> SNAPSHOTS = new HashMap<>();
    private static long frameId;
    private static long renderFrame;
    private static long nextRequest;
    private static boolean failed;

    private ItemIconRenderer() {}

    private record Recording(Surface target, Map<String, Image> images) {}

    private static final class Request {
        final String key;
        long seen;

        Request(String key, long seen) {
            this.key = key;
            this.seen = seen;
        }
    }

    static void beginFrame() {
        renderFrame++;
        REQUESTS.values().removeIf(request -> request.seen < renderFrame - 1);
    }

    public static void clearRequests() {
        REQUESTS.clear();
        clearOwnedImages();
    }

    public static void clearOwnedImages() {
        SNAPSHOTS.values().forEach(Image::close);
        SNAPSHOTS.clear();
        snapshotBatch = null;
    }

    public static void prepare() {
        // HUD, banners, the panel, and exit recording share the last visible
        // request set. Preparing one painter must not consume the others' items.
        prepareItems(REQUESTS.keySet());
    }

    public static void prepareExit(Set<HoverEvent.ShowItem> visible) {
        if (REQUESTS.keySet().containsAll(visible)) {
            prepare();
            return;
        }
        // Preserve atlas order when it fits. If it fills, keep the icons needed by this capture first.
        var items = new LinkedHashSet<>(REQUESTS.keySet());
        items.addAll(visible);
        if (items.size() > LIMIT) {
            items.clear();
            items.addAll(visible);
            items.addAll(REQUESTS.keySet());
        }
        prepareItems(items);
    }

    private static void prepareItems(Set<HoverEvent.ShowItem> items) {
        if (failed || items.isEmpty()) return;
        int capacity = Math.min(items.size(), LIMIT);
        var keys = new LinkedHashMap<HoverEvent.ShowItem, String>(capacity);
        var requests = new ArrayList<ItemIconRequest>(capacity);
        for (var item : items) {
            if (requests.size() == LIMIT) break;
            if (item.item().isEmpty()) continue;
            var previous = REQUESTS.get(item);
            String key = previous == null ? Long.toString(++nextRequest) : previous.key;
            keys.put(item, key);
            requests.add(new ItemIconRequest(key, item.item(), PIXELS));
        }
        if (requests.isEmpty()) return;
        try {
            frame = MinecraftRenderBridge.get().itemIcons().prepareForSkijaFrame(requests, ++frameId);
            prepared = keys;
        } catch (RuntimeException | LinkageError failure) {
            failed = true;
            com.atom.chat.AtomChat.LOGGER.warn("AtomChat native item render failed", failure);
        }
    }

    static void paintInFrame(BorrowedFrame borrowed, Runnable paint) {
        var current = frame;
        if (current == null) paint.run();
        else current.paintInFrame(borrowed, paint);
    }

    /** Recorded pictures outlive this frame's mutable item atlas. */
    public static void recordOwned(Surface target, Runnable paint) {
        if (recording != null || frame == null) {
            paint.run();
            return;
        }
        Object batch = frame.pixelIdentity();
        if (batch != snapshotBatch) {
            clearOwnedImages();
            snapshotBatch = batch;
        }
        Map<String, Image> images = batch == null ? new HashMap<>() : SNAPSHOTS;
        recording = new Recording(target, images);
        try {
            paint.run();
        } finally {
            recording = null;
            if (batch == null) images.values().forEach(Image::close);
        }
    }

    static void endFrame() {
        var current = frame;
        frame = null;
        prepared = Map.of();
        if (current != null) current.close();
    }

    public static void draw(Canvas canvas, RichText.RichRun source, float x, float y, float size) {
        if (source != null && source.style() != null
                && source.style().getHoverEvent() instanceof HoverEvent.ShowItem item) draw(canvas, item, x, y, size);
    }

    public static void draw(Canvas canvas, HoverEvent.ShowItem item, float x, float y, float size) {
        paint(canvas, item, x, y, size);
    }

    static boolean drawCardItem(Canvas canvas, ShareCard card, float x, float y, float size) {
        return BuiltInCardAdapter.resolveItemHover(card) instanceof HoverEvent.ShowItem item
                && paint(canvas, item, x, y, size);
    }

    private static boolean paint(Canvas canvas, HoverEvent.ShowItem item, float x, float y, float size) {
        if (failed || item == null || item.item().isEmpty() || size <= 0F
                || !Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(size)) return false;
        String key = prepared.get(item);
        Request request = REQUESTS.get(item);
        if (request != null) request.seen = renderFrame;
        else if (REQUESTS.size() < LIMIT) {
            REQUESTS.put(item, new Request(key == null ? Long.toString(++nextRequest) : key, renderFrame));
        }
        if (key == null || frame == null) {
            com.atom.chat.diagnostics.FrameSegments.count(com.atom.chat.diagnostics.FrameSegments.Counter.ICON_COLD);
            return false;
        }
        if (recording == null) {
            frame.icon(key).paint(canvas, new Rect(x, y, size, size), 1F);
        } else {
            Image image = recording.images().computeIfAbsent(key, ItemIconRenderer::copyIcon);
            if (image == null) return false;
            canvas.drawImageRect(image, io.github.humbleui.types.Rect.makeXYWH(x, y, size, size));
        }
        return true;
    }

    private static Image copyIcon(String key) {
        try (var copy = SkiaGraphics.createInkSurface(recording.target(), PIXELS, PIXELS)) {
            if (copy == null) return null;
            copy.getCanvas().clear(0);
            frame.icon(key).paint(copy.getCanvas(), new Rect(0F, 0F, PIXELS, PIXELS), 1F);
            return copy.makeImageSnapshot();
        }
    }
}
