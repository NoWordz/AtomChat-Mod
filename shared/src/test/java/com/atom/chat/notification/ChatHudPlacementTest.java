package com.atom.chat.notification;

import com.atom.chat.render.ChatHudRenderer;
import com.atom.chat.ui.LayoutTokens;
import com.atom.chat.ui.UiLayout;
import com.atom.lib.design.atomchat.UiTokens;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ChatHudPlacementTest {
    public static int getStringWidth(String text) { return text.length() * 6; }

    @Test void legacyMiniHudMeasuresTheWidestLine() throws ReflectiveOperationException {
        var measure = ChatHudPlacementTest.class.getMethod("getStringWidth", String.class);
        assertEquals(48, MiniHudCompat.maxWidth(measure, java.util.List.of("x", "12345678", "short")));
    }

    @Test void miniHudOnlyMovesOverlappingChatAndKeepsScale() {
        var metrics = new ChatHudPlacement.Metrics(640, 400, 2, 1, 320, false);
        var left = ChatHudPlacement.forBounds(new UiLayout.Rect(4, 244, 200, 150), 640, 1.5F);
        var info = new UiLayout.Rect(2, 4, 150, 66);
        var adjusted = MiniHudCompat.avoid(metrics, left, info);
        assertEquals(330 - LayoutTokens.HUD_MESSAGE_GAP_GUI, adjusted.bounds().bottom());
        assertEquals(1.5F, adjusted.scale());
        assertSame(left, MiniHudCompat.avoid(metrics, left, new UiLayout.Rect(210, 4, 100, 66)));
        assertSame(left, MiniHudCompat.avoid(metrics, left));
        var tall = MiniHudCompat.avoid(metrics, left, new UiLayout.Rect(0, 0, 180, 300));
        assertTrue(tall.bounds().x() > 180);
        var viewport = new ChatHudRenderer.Viewport(0, 300, 200, 300, 2, 1).withPlacement(adjusted);
        assertEquals(3F, viewport.density());
        assertEquals(1.5F, viewport.guiPerUnit());
        assertEquals(adjusted.messageBottom(), viewport.bottom() * viewport.guiPerUnit(), .001F);
    }
    @Test void toolbarAvoidsBothDefaultPreviewsWhenThereIsRoom() {
        var banner = new UiLayout.Rect(160F, 15F, 220F, 47F);
        float toolbarHeight = UiTokens.ACTION_BUTTON_SIZE * 3F + UiTokens.BUTTON_H + UiTokens.PANEL_TOP_GAP;
        var chat = new UiLayout.Rect(5F, toolbarHeight + banner.bottom() + 40F, 160F, 116F);
        var toolbar = NotificationHudEditorLayout.of(540F, chat.bottom() + 10F, chat, banner, true).toolbar();
        assertTrue(toolbar.y() >= banner.bottom());
        assertTrue(toolbar.bottom() <= chat.y());
    }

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
