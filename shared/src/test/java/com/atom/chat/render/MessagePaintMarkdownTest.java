package com.atom.chat.render;

import com.atom.chat.chat.ChatMessage;
import com.atom.chat.font.FontManager;
import com.atom.chat.text.RichText;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MessagePaintMarkdownTest {
    @Test
    void liveAndHistoryBodiesProjectWithoutChangingStoredText() {
        String raw = "# Title\n*entry*";
        var wire = RichText.literal(raw).toText();
        var live = new ChatMessage(wire, false, true);
        var stored = new ChatMessage(wire, false, true, null, null, null, null, null, raw, 1234L);
        for (var message : new ChatMessage[] {live, stored}) {
            assertSame(message.getContentRich(), MessagePaint.markdownBody(message, false));
            assertEquals("Title\nentry", MessagePaint.markdownBody(message, true).getString());
            assertEquals(raw, message.getContentRich().getString());
            assertSame(message.getContentRich(), MessagePaint.markdownBody(message, false));
        }
        assertEquals(1234L, stored.getTimestamp());
        assertEquals(raw, wire.getString());
    }

    @Test
    void hudWrapsTheSameBlocksAndClipsAtTheAvailableHeight() {
        var message = new ChatMessage(RichText.literal("# Title\n- One\n> Two").toText(), false, true);
        var font = FontManager.font(12F);
        var visible = MessagePaint.markdownBody(message, true);
        var rows = MessagePaint.hudMarkdownLines(visible, font, 200F, 48F, 12F);
        assertEquals(3, rows.size());
        assertEquals("• One", rows.get(1).getPlainText());
        assertEquals("│ Two", rows.get(2).getPlainText());
        rows = MessagePaint.hudMarkdownLines(visible, font, 200F, 24F, 12F);
        assertEquals(2, rows.size());
        assertTrue(rows.get(1).getPlainText().endsWith("…"));
    }
}
