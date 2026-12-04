package com.atom.chat.notification;

import com.atom.chat.render.ChatHudRenderer;
import com.atom.chat.ui.LayoutTokens;
import com.atom.chat.ui.UiLayout;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ChatHudPlacementTest {
    @Test void theBoxCenterSelectsTheSideAndKeepsTheShortcutInTheSameFrame() {
        var centered = ChatHudPlacement.forBounds(new UiLayout.Rect(100, 45, 120, 160), 320);
        var right = ChatHudPlacement.forBounds(new UiLayout.Rect(101, 45, 120, 160), 320);
        assertFalse(centered.mirrored());
        assertTrue(right.mirrored());
        assertEquals(100F, centered.outerEdge());
        assertEquals(221F, right.outerEdge());
        assertEquals(205F - LayoutTokens.HUD_ICON_GUI - LayoutTokens.HUD_MESSAGE_GAP_GUI, right.messageBottom());
        var viewport = new ChatHudRenderer.Viewport(0, 240, 100, 240, 4F, 2F);
        assertSame(viewport, viewport.withPlacement(null));
        var moved = viewport.withPlacement(right);
        assertTrue(moved.mirrored());
        assertEquals(101F / 2F, moved.x());
        assertEquals(120F / 2F, moved.width());
        assertEquals(right.messageBottom() / 2F, moved.bottom());
    }
}
