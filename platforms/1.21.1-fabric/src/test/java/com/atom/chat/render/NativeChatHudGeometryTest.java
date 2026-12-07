package com.atom.chat.render;

import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageInfo;
import io.github.humbleui.types.Rect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NativeChatHudGeometryTest {
    @Test void acceptsOnlyOneToOnePhysicalTexels() {
        assertEquals(new NativeChatHud.PixelRect(12, 24, 6, 9),
                NativeChatHud.PixelRect.aligned(Rect.makeXYWH(4, 8, 2, 3), 3, 6, 9));
        assertEquals(new NativeChatHud.PixelRect(-3, 1, 1, 1),
                NativeChatHud.PixelRect.aligned(Rect.makeXYWH(-3, 1, 1, 1), 1, 1, 1));
        assertNull(NativeChatHud.PixelRect.aligned(Rect.makeXYWH(4.2F, 8, 2, 3), 3, 6, 9));
        assertNull(NativeChatHud.PixelRect.aligned(Rect.makeXYWH(4, 8, 2, 3), 3, 7, 9));
    }

    @Test void cachedRowsLookUpTheSameFractionalBakePhase() {
        var cache = new ChatHudRasterCache(2, 0);
        var key = new Object();
        try (var surface = io.github.humbleui.skija.Surface.makeRasterN32Premul(32, 32)) {
            var grid = new ChatHudRasterCache.PixelGrid(1.5F, 0, 0);
            assertTrue(cache.drawAligned(surface.getCanvas(), key, 1F, 3F, 3F, 4F, grid, null, false,
                    (canvas, x, y) -> canvas.clear(0xFF102030)));
            var cached = cache.existingAligned(key, 1F, 3F, grid, false);
            assertNotNull(cached);
            assertSame(cache.get(key), cached.image());
            assertNotNull(NativeChatHud.PixelRect.aligned(cached.bounds(), 1.5F,
                    cached.image().getWidth(), cached.image().getHeight()));
            assertNull(cache.existingAligned(key, 1.25F, 3F, grid, false));
        } finally {
            cache.clear();
        }
    }
}
