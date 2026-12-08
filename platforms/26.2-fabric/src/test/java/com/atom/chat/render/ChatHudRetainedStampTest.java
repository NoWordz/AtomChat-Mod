package com.atom.chat.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ChatHudRetainedStampTest {
    private static final ChatHudRetainedStamp.Bounds CLIP = new ChatHudRetainedStamp.Bounds(0, 0, 100, 80);

    @Test void onlyAdmitsSettledOpaqueSystemInkWithNoSeparateDraws() {
        assertTrue(new ChatHudRetainedStamp.RowTraits(true, true, true, false, false, false, false).eligible());
        assertFalse(new ChatHudRetainedStamp.RowTraits(false, true, true, false, false, false, false).eligible());
        assertFalse(new ChatHudRetainedStamp.RowTraits(true, false, true, false, false, false, false).eligible());
        assertFalse(new ChatHudRetainedStamp.RowTraits(true, true, false, false, false, false, false).eligible());
        assertFalse(new ChatHudRetainedStamp.RowTraits(true, true, true, true, false, false, false).eligible());
        assertFalse(new ChatHudRetainedStamp.RowTraits(true, true, true, false, true, false, false).eligible());
        assertFalse(new ChatHudRetainedStamp.RowTraits(true, true, true, false, false, true, false).eligible());
        assertFalse(new ChatHudRetainedStamp.RowTraits(true, true, true, false, false, false, true).eligible());
    }

    @Test void requiresEveryRowAndMatchesOnlyTheExactRasterAndDrawOrder() {
        Object older = new String("ink"), newer = new String("ink");
        var a = stamp(older, newer);
        assertNotNull(a);
        assertEquals(a, stamp(older, newer));
        assertNotEquals(a, stamp(newer, older));

        var partial = new ChatHudRetainedStamp.Builder(2F, CLIP, CLIP, 2);
        partial.drawn(older, 2, 4, 22, 12);
        assertNull(partial.finish());

        var invalid = new ChatHudRetainedStamp.Builder(2F, CLIP, CLIP, 1);
        invalid.drawn(older, 0, 0, 0, 0);
        invalid.drawn(older, 2, 4, 22, 12);
        assertNull(invalid.finish());

        var shifted = new ChatHudRetainedStamp.Builder(2F, CLIP, CLIP, 2);
        shifted.drawn(older, 2, 4, 22, 12);
        shifted.drawn(newer, 3, 14, 22, 22);
        assertNotEquals(a, shifted.finish());

        var clipped = new ChatHudRetainedStamp.Builder(2F, new ChatHudRetainedStamp.Bounds(0, 0, 99, 80), CLIP, 2);
        clipped.drawn(older, 2, 4, 22, 12);
        clipped.drawn(newer, 2, 14, 22, 22);
        assertNotEquals(a, clipped.finish());
    }

    private static ChatHudRetainedStamp stamp(Object older, Object newer) {
        var builder = new ChatHudRetainedStamp.Builder(2F, CLIP, CLIP, 2);
        builder.drawn(older, 2, 4, 22, 12);
        builder.drawn(newer, 2, 14, 22, 22);
        return builder.finish();
    }
}
