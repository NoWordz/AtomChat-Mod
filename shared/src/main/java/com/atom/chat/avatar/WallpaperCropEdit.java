package com.atom.chat.avatar;

import com.atom.chat.ui.PanelEditorGeometry;
import com.atom.chat.ui.PanelEditorModel.Handle;
import com.atom.chat.ui.UiLayout;
import com.atom.chat.wallpaper.WallpaperComposition;
import com.atom.chat.wallpaper.WallpaperComposition.Direction;
import com.atom.chat.wallpaper.WallpaperComposition.Frame;
import com.atom.lib.design.atomchat.UiTokens;

/** In-progress wallpaper crops. Grip and pan coordinates are in the same space as the crop preview. */
public final class WallpaperCropEdit {
    private static final float MIN_GRIP_FRAME = 24;
    private WallpaperComposition composition;
    private Direction direction;
    private UiLayout.Rect area;
    private UiLayout.Rect frame;
    private int width;
    private int height;
    private float scale;
    private float imageX;
    private float imageY;

    public WallpaperCropEdit(Direction direction, WallpaperComposition composition) {
        this.direction = direction;
        this.composition = composition == null ? new WallpaperComposition(null, null) : composition;
    }

    public Direction direction() { return direction; }
    public WallpaperComposition composition() { return composition; }
    public UiLayout.Rect frame() { return frame; }
    public float imageX() { return imageX; }
    public float imageY() { return imageY; }
    public float scale() { return scale; }

    public void select(Direction direction, double aspect) {
        if (this.direction == direction) return;
        this.direction = direction;
        place(defaultFrame(aspect));
    }

    public void layout(UiLayout.Rect area, int width, int height, double aspect) {
        if (area.equals(this.area) && this.width == width && this.height == height) return;
        this.area = area;
        this.width = width;
        this.height = height;
        place(defaultFrame(aspect));
    }

    private Frame defaultFrame(double aspect) {
        Frame saved = direction == Direction.PORTRAIT ? composition.portrait() : composition.landscape();
        return saved != null ? saved : Frame.FULL.cover(width, height, aspect);
    }

    private void place(Frame source) {
        float sourceW = (float) (source.width() * width);
        float sourceH = (float) (source.height() * height);
        scale = .82F * Math.min(area.w() / sourceW, area.h() / sourceH);
        float cx = area.x() + area.w() / 2;
        float cy = area.y() + area.h() / 2;
        float w = sourceW * scale;
        float h = sourceH * scale;
        frame = new UiLayout.Rect(cx - w / 2, cy - h / 2, w, h);
        imageX = cx + (float) ((.5 - (source.left() + source.right()) / 2) * width * scale);
        imageY = cy + (float) ((.5 - (source.top() + source.bottom()) / 2) * height * scale);
    }

    public void reset(double aspect) {
        composition = composition.with(direction, null);
        place(defaultFrame(aspect));
    }

    public Frame sourceFrame() {
        double left = (frame.x() - imageX) / (width * (double) scale) + .5;
        double top = (frame.y() - imageY) / (height * (double) scale) + .5;
        double right = (frame.right() - imageX) / (width * (double) scale) + .5;
        double bottom = (frame.bottom() - imageY) / (height * (double) scale) + .5;
        return new Frame(Math.max(0, left), Math.max(0, top), Math.min(1, right), Math.min(1, bottom));
    }

    private void remember() {
        composition = composition.with(direction, sourceFrame());
    }

    public float baseScale() {
        return CropMath.baseScale(width, height, frame.w(), frame.h());
    }

    public void zoom(float factor) {
        float[] zoomed = CropMath.zoomAtCentre(width, height, scale, frame.x() + frame.w() / 2,
                frame.y() + frame.h() / 2, frame.w() / 2, frame.h() / 2, imageX, imageY, factor, baseScale());
        scale = zoomed[0];
        imageX = zoomed[1];
        imageY = zoomed[2];
        remember();
    }

    public void pan(float x, float y) {
        float[] clamped = CropMath.clampCover(width, height, scale, frame.x() + frame.w() / 2,
                frame.y() + frame.h() / 2, frame.w() / 2, frame.h() / 2, x, y);
        imageX = clamped[0];
        imageY = clamped[1];
        remember();
    }

    public Handle handle(float x, float y) {
        var grips = PanelEditorGeometry.grips(frame);
        for (int index : new int[]{0, 2, 5, 7, 1, 3, 4, 6}) {
            var grip = grips.get(index);
            if (grip.bounds().contains(x, y)) return grip.handle();
        }
        float band = UiTokens.EDGE_CONTROL_INSET * 2;
        if (x >= frame.x() && x <= frame.right()) {
            if (Math.abs(y - frame.y()) <= band) return Handle.NORTH;
            if (Math.abs(y - frame.bottom()) <= band) return Handle.SOUTH;
        }
        if (y >= frame.y() && y <= frame.bottom()) {
            if (Math.abs(x - frame.x()) <= band) return Handle.WEST;
            if (Math.abs(x - frame.right()) <= band) return Handle.EAST;
        }
        return null;
    }

    public void resize(Handle handle, UiLayout.Rect original, float dx, float dy) {
        float left = original.x(), top = original.y(), right = original.right(), bottom = original.bottom();
        float minW = Math.min(original.w(), UiTokens.s(MIN_GRIP_FRAME));
        float minH = Math.min(original.h(), UiTokens.s(MIN_GRIP_FRAME));
        switch (handle) {
            case WEST, NORTH_WEST, SOUTH_WEST ->
                    left = clamp(left + dx, Math.max(area.x(), imageX - width * scale / 2), right - minW);
            case EAST, NORTH_EAST, SOUTH_EAST ->
                    right = clamp(right + dx, left + minW, Math.min(area.right(), imageX + width * scale / 2));
        }
        switch (handle) {
            case NORTH, NORTH_WEST, NORTH_EAST ->
                    top = clamp(top + dy, Math.max(area.y(), imageY - height * scale / 2), bottom - minH);
            case SOUTH, SOUTH_WEST, SOUTH_EAST ->
                    bottom = clamp(bottom + dy, top + minH, Math.min(area.bottom(), imageY + height * scale / 2));
        }
        float minCoverWidth = width * scale / CropMath.MAX_ZOOM;
        float minCoverHeight = height * scale / CropMath.MAX_ZOOM;
        if (right - left < minCoverWidth && bottom - top < minCoverHeight) {
            // At least one axis must cover a quarter of the source to stay inside the zoom range.
            if (original.w() >= minCoverWidth && left != original.x()) left = right - minCoverWidth;
            else if (original.w() >= minCoverWidth && right != original.right()) right = left + minCoverWidth;
            else if (original.h() >= minCoverHeight && top != original.y()) top = bottom - minCoverHeight;
            else if (original.h() >= minCoverHeight && bottom != original.bottom()) bottom = top + minCoverHeight;
        }
        frame = new UiLayout.Rect(left, top, right - left, bottom - top);
        remember();
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
