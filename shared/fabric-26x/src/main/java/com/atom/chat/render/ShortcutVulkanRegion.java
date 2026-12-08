package com.atom.chat.render;

import com.atom.chat.notification.ChatHudPlacement;
import com.atom.chat.ui.ChatShortcutHint;
import com.atom.chat.ui.HudTransform;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Image;
import io.github.humbleui.types.IRect;
import io.github.humbleui.types.Rect;

/** One bounded shortcut reservation and its immutable sprite for this GUI frame. */
public final class ShortcutVulkanRegion implements AutoCloseable {
    public record Bounds(int left, int top, int right, int bottom) {}
    private record ImageIdentity(Image image) {
        @Override public boolean equals(Object other) {
            return other instanceof ImageIdentity identity && image == identity.image;
        }
        @Override public int hashCode() { return System.identityHashCode(image); }
    }
    private record InkKey(ImageIdentity sprite, float left, float top, float right, float bottom,
                          HudTransform transform, boolean positioned, float density, int scale) {}

    private final Bounds bounds;
    private final ChatShortcutHint.Raster raster;
    private final HudTransform transform;
    private final boolean positioned;
    private final float density;
    private final int guiScale;
    private final InkKey inkKey;

    private ShortcutVulkanRegion(Bounds bounds, ChatShortcutHint.Raster raster, HudTransform transform,
                                 boolean positioned, float density, int guiScale, InkKey inkKey) {
        this.bounds = bounds;
        this.raster = raster;
        this.transform = transform;
        this.positioned = positioned;
        this.density = density;
        this.guiScale = guiScale;
        this.inkKey = inkKey;
    }

    public static ShortcutVulkanRegion prepare(int guiWidth, int guiHeight, int guiScale, float density,
                                                float hintHeight, String key, float visibility,
                                                HudTransform transform, ChatHudPlacement placement, boolean retainInk) {
        if (guiWidth <= 0 || guiHeight <= 0 || guiScale <= 0 || !(density > 0F)
                || !Float.isFinite(density) || transform == null || !Float.isFinite(visibility)) return null;
        var raster = ChatShortcutHint.raster(hintHeight, guiScale, key, visibility, placement);
        if (raster == null) return null;
        boolean positioned = placement != null;
        Bounds bounds = bounds(raster.bounds(), positioned ? HudTransform.IDENTITY : transform, guiWidth, guiHeight);
        if (bounds == null) return null;

        // The cache can discard its wrapper before the queued layer paints.
        // Own a reference to the complete immutable raster for this reservation.
        var image = raster.image();
        var rect = raster.bounds();
        var inkKey = retainInk && raster.alpha() == 1F
                ? new InkKey(new ImageIdentity(image), rect.getLeft(), rect.getTop(), rect.getRight(), rect.getBottom(),
                        positioned ? HudTransform.IDENTITY : transform, positioned, density, guiScale)
                : null;
        var owned = image.makeSubset(IRect.makeWH(image.getWidth(), image.getHeight()));
        if (owned == null) return null;
        return new ShortcutVulkanRegion(bounds, new ChatShortcutHint.Raster(owned, raster.bounds(), raster.alpha()),
                transform, positioned, density, guiScale, inkKey);
    }

    static Bounds bounds(Rect sprite, HudTransform transform, int guiWidth, int guiHeight) {
        float left = transform.x() + transform.scaleX() * sprite.getLeft();
        float right = transform.x() + transform.scaleX() * sprite.getRight();
        float top = transform.y() + transform.scaleY() * sprite.getTop();
        float bottom = transform.y() + transform.scaleY() * sprite.getBottom();
        if (!Float.isFinite(left) || !Float.isFinite(right) || !Float.isFinite(top) || !Float.isFinite(bottom)
                || !(right > left) || !(bottom > top)) return null;

        // The quad already contains the baked shadow. Round outwards and leave
        // one GUI pixel for linear sampling and fractional device transforms.
        int x0 = (int) Math.max(0, Math.floor(left) - 1);
        int y0 = (int) Math.max(0, Math.floor(top) - 1);
        int x1 = (int) Math.min(guiWidth, Math.ceil(right) + 1);
        int y1 = (int) Math.min(guiHeight, Math.ceil(bottom) + 1);
        if (x1 <= x0 || y1 <= y0 || x0 == 0 && y0 == 0 && x1 == guiWidth && y1 == guiHeight) return null;
        return new Bounds(x0, y0, x1, y1);
    }

    Bounds bounds() { return bounds; }

    Object inkKey() { return inkKey; }

    public float density() { return density; }

    public void paint(Canvas canvas) {
        ChatShortcutHint.renderRasterOnHud(canvas, guiScale / density, transform, positioned, raster);
    }

    @Override public void close() { raster.image().close(); }
}
