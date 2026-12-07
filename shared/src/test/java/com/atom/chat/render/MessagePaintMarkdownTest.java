package com.atom.chat.render;

import com.atom.chat.chat.ChatMessage;
import com.atom.chat.chat.ChatPipeline;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.font.FontManager;
import com.atom.chat.platform.Platform;
import com.atom.chat.text.RichText;
import io.github.humbleui.skija.Bitmap;
import io.github.humbleui.skija.Surface;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
    void markdownOffKeepsTheVerbatimBodyAndBareUrl() {
        String raw = "read [docs](https://destination.example) or https://plain.example";
        var wire = RichText.literal(raw).toText();
        var body = ChatPipeline.preserveRichBody(wire, raw);
        var message = new ChatMessage(wire, false, false, null, null, null, "Player", "Player",
                raw, RichText.literal("Player"), body);
        var visible = MessagePaint.markdownBody(message, false);
        assertSame(body, visible);
        assertEquals(raw, visible.getString());
        var bare = visible.runs().get(visible.runs().size() - 1);
        assertEquals("https://plain.example", bare.text());
        assertTrue(bare.autoLink());
        assertNotNull(bare.style().getClickEvent());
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

    @Test
    void theSameHudRepaintsTheSecondLineOnlyWhileMarkdownIsEnabled(@TempDir Path root) {
        Platform.install(new Platform.Provider() {
            public Path configDir() { return root.resolve("config"); }
            public Path gameDir() { return root.resolve("game"); }
            public boolean isModLoaded(String id) { return false; }
        });
        var first = RichText.literal("# First").mapStyles(style -> style.withColor(0xFF3311));
        var second = RichText.literal("\n*Second*").mapStyles(style -> style.withColor(0x1133FF));
        var body = RichText.concat(first, second);
        var row = new ChatMessage(body.toText(), false, false, null, null, null,
                "Sender", "", body.getString(), RichText.literal("Sender"), body);
        var hud = new ChatHudRenderer();
        var config = new AtomChatConfig();
        var viewport = new ChatHudRenderer.Viewport(8, 180, 310, 164, 1, 1);
        try (var surface = Surface.makeRasterN32Premul(340, 190); var pixels = new Bitmap()) {
            pixels.allocN32Pixels(340, 190);
            for (boolean enabled : new boolean[]{false, true, false}) {
                config.markdownMode = enabled;
                surface.getCanvas().clear(0);
                hud.paint(surface.getCanvas(), List.of(row), viewport, null, "Local", "Player",
                        config, 5, 255, 1F, false, 0);
                assertTrue(surface.readPixels(pixels, 0, 0));
                assertTrue(containsColor(pixels, 0xFFFF3311));
                assertEquals(enabled, containsColor(pixels, 0xFF1133FF));
            }
        }
    }

    private static boolean containsColor(Bitmap pixels, int color) {
        for (int y = 0; y < pixels.getHeight(); y++) {
            for (int x = 0; x < pixels.getWidth(); x++) {
                if (pixels.getColor(x, y) == color) return true;
            }
        }
        return false;
    }
}
