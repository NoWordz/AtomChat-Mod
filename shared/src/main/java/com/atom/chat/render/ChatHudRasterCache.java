package com.atom.chat.render;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.types.Rect;

import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Objects;

/** Bounded snapshots of static message ink. A backend target keeps production HUD uploads on the GPU. */
final class ChatHudRasterCache {
    private static final long MAX_ROW_PIXELS = 1_048_576L;
    private static final long PIXEL_BUDGET = 3_145_728L;
    private final IdentityHashMap<Object, Ink> rows = new IdentityHashMap<>();
    private final ArrayDeque<Object> insertionOrder = new ArrayDeque<>();
    private final int maxRows;
    private final float padding;
    private long pixels;

    ChatHudRasterCache(int maxRows) {
        this(maxRows, HudShadow.PAD);
    }

    ChatHudRasterCache(int maxRows, float padding) {
        this.maxRows = maxRows;
        this.padding = padding;
    }

    /** Scale and translation of a canvas whose target still matches the prepared HUD density. */
    record PixelGrid(float density, float translateX, float translateY) {
        static PixelGrid from(Canvas canvas, float density) {
            float[] m = canvas.getLocalToDeviceAsMatrix33()._mat;
            if (m[0] != density || m[4] != density || m[1] != 0F || m[3] != 0F
                    || m[6] != 0F || m[7] != 0F || m[8] != 1F) return null;
            return new PixelGrid(density, m[2], m[5]);
        }
    }

    private record Origin(float x, float y) { }
    private record Alignment(float insetX, float insetY, float phaseX, float phaseY, Origin origin) {}
    record AlignedInk(Object version, Rect destination) {}
    private record Ink(Image image, float phaseX, float phaseY, Origin origin, Object version) { }

    @FunctionalInterface
    interface DrawObserver {
        void drawn(Object version, float left, float top, float right, float bottom);
    }
    record AlignedImage(Image image, Rect bounds) { }

    @FunctionalInterface
    interface SurfaceFactory {
        Surface create(int width, int height);
    }

    @FunctionalInterface
    interface Painter {
        void draw(Canvas canvas, float inset);
    }

    @FunctionalInterface
    interface PositionedPainter {
        void draw(Canvas canvas, float x, float y);
    }

    Image get(Object key) {
        Ink ink = rows.get(key);
        return ink == null ? null : ink.image();
    }

    Image bake(Object key, float width, float height, float density, Painter painter) {
        return bake(key, width, height, density, null, painter);
    }

    Image bake(Object key, float width, float height, float density, SurfaceFactory factory, Painter painter) {
        return bake(key, width, height, density, factory, padding, padding, 0F, 0F, null,
                (canvas, x, y) -> painter.draw(canvas, x));
    }

    /** Rasterize at the destination glyph phase, then copy physical pixels without resampling. */
    boolean drawAligned(Canvas canvas, Object key, float x, float y, float width, float height,
                        PixelGrid grid, SurfaceFactory factory, boolean positionSensitive, PositionedPainter painter) {
        return drawAligned(canvas, key, x, y, width, height, grid, factory, positionSensitive, painter, null);
    }

    boolean drawAligned(Canvas canvas, Object key, float x, float y, float width, float height,
                        PixelGrid grid, SurfaceFactory factory, boolean positionSensitive, PositionedPainter painter,
                        DrawObserver observer) {
        float density = grid.density();
        Alignment alignment = alignment(x, y, grid, positionSensitive);
        Ink ink = matchingInk(key, alignment);
        Image image = ink != null ? ink.image() : bake(key, width, height, density, factory,
                alignment.insetX(), alignment.insetY(), alignment.phaseX(), alignment.phaseY(), alignment.origin(), painter);
        if (image == null) return false;
        Rect bounds = destination(image, x, y, density, alignment);
        canvas.drawImageRect(image, Rect.makeWH(image.getWidth(), image.getHeight()), bounds, SamplingMode.DEFAULT, null, false);
        if (observer != null) {
            Ink drawn = rows.get(key);
            if (drawn != null && drawn.image() == image) {
                observer.drawn(drawn.version(), bounds.getLeft(), bounds.getTop(), bounds.getRight(), bounds.getBottom());
            }
        }
        return true;
    }

    AlignedInk existingAlignedInk(Object key, float x, float y, PixelGrid grid) {
        Alignment alignment = alignment(x, y, grid, false);
        Ink ink = matchingInk(key, alignment);
        return ink == null ? null : new AlignedInk(ink.version(), destination(ink.image(), x, y, grid.density(), alignment));
    }

    AlignedImage existingAligned(Object key, float x, float y, PixelGrid grid, boolean positionSensitive) {
        var alignment = alignment(x, y, grid, positionSensitive);
        Ink ink = matchingInk(key, alignment);
        return ink == null ? null : new AlignedImage(ink.image(), destination(ink.image(), x, y, grid.density(), alignment));
    }

    private Alignment alignment(float x, float y, PixelGrid grid, boolean positionSensitive) {
        float density = grid.density();
        float deviceX = x * density + grid.translateX(), deviceY = y * density + grid.translateY();
        float phaseX = deviceX - (float) Math.floor(deviceX);
        float phaseY = deviceY - (float) Math.floor(deviceY);
        int pad = (int) Math.ceil(padding * density);
        Origin origin = positionSensitive ? new Origin(x, y) : null;
        return new Alignment((pad + phaseX) / density, (pad + phaseY) / density, phaseX, phaseY, origin);
    }

    private Ink matchingInk(Object key, Alignment alignment) {
        Ink ink = rows.get(key);
        if (ink == null || Math.abs(ink.phaseX() - alignment.phaseX()) > .001F
                || Math.abs(ink.phaseY() - alignment.phaseY()) > .001F
                || !Objects.equals(ink.origin(), alignment.origin())) return null;
        return ink;
    }

    private static Rect destination(Image image, float x, float y, float density, Alignment alignment) {
        return Rect.makeXYWH(x - alignment.insetX(), y - alignment.insetY(),
                image.getWidth() / density, image.getHeight() / density);
    }

    private Image bake(Object key, float width, float height, float density, SurfaceFactory factory,
                       float insetX, float insetY, float phaseX, float phaseY, Origin origin,
                       PositionedPainter painter) {
        int pixelsWide = (int) Math.ceil((width + insetX + padding) * density);
        int pixelsHigh = (int) Math.ceil((height + insetY + padding) * density);
        long area = (long) pixelsWide * pixelsHigh;
        if (pixelsWide <= 0 || pixelsHigh <= 0 || area > MAX_ROW_PIXELS) return null;
        if (rows.containsKey(key)) {
            insertionOrder.removeIf(stored -> stored == key);
            discard(key);
        }
        while (rows.size() >= maxRows || pixels + area > PIXEL_BUDGET) {
            discard(insertionOrder.removeFirst());
        }
        try (Surface surface = makeSurface(factory, pixelsWide, pixelsHigh)) {
            if (surface == null) return null;
            Canvas canvas = surface.getCanvas();
            canvas.clear(0);
            canvas.scale(density, density);
            painter.draw(canvas, insetX, insetY);
            Image raster = surface.makeImageSnapshot();
            rows.put(key, new Ink(raster, phaseX, phaseY, origin, new Object()));
            insertionOrder.addLast(key);
            pixels += area;
            return raster;
        }
    }

    private void discard(Object key) {
        Image image = rows.remove(key).image();
        pixels -= (long) image.getWidth() * image.getHeight();
        image.close();
    }

    private static Surface makeSurface(SurfaceFactory factory, int width, int height) {
        Surface compatible = factory == null ? null : factory.create(width, height);
        return compatible != null ? compatible : Surface.makeRasterN32Premul(width, height);
    }

    void draw(Canvas canvas, Image image, float x, float y, float density) {
        canvas.drawImageRect(image, Rect.makeWH(image.getWidth(), image.getHeight()),
                Rect.makeXYWH(x - padding, y - padding, image.getWidth() / density, image.getHeight() / density),
                SamplingMode.LINEAR, null, false);
    }

    void clear() {
        for (Ink ink : rows.values()) ink.image().close();
        rows.clear();
        insertionOrder.clear();
        pixels = 0L;
    }
}
