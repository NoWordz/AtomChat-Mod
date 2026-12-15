package com.atom.chat.ui;

import io.github.humbleui.skija.Bitmap;
import io.github.humbleui.skija.Surface;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class LoadingIconTest {
    @Test void animatedInkStaysInsideTheSlotAndRespectsMotionAndTint() {
        int[] initial = frame(0, true);
        assertFalse(Arrays.equals(initial, frame(240, true)));
        assertArrayEquals(frame(0, false), frame(240, false));
        assertArrayEquals(initial, frame(0, false));
    }

    private static int[] frame(long millis, boolean animate) {
        try (var surface = Surface.makeRasterN32Premul(52, 48); var bitmap = new Bitmap()) {
            surface.getCanvas().clear(0);
            LoadingIcon.draw(surface.getCanvas(), 28, 20, 32, 0x80ffffff, millis, animate);
            bitmap.allocN32Pixels(52, 48);
            assertTrue(surface.readPixels(bitmap, 0, 0));
            int[] alpha = new int[52 * 48];
            for (int y = 0; y < 48; y++) for (int x = 0; x < 52; x++) {
                int a = alpha[y * 52 + x] = bitmap.getColor(x, y) >>> 24;
                assertTrue(a <= 128);
                if (x < 12 || x >= 44 || y < 4 || y >= 36) assertEquals(0, a);
            }
            assertEquals(0, alpha[20 * 52 + 28]);
            assertTrue(Arrays.stream(alpha).anyMatch(a -> a > 0));
            return alpha;
        }
    }
}
