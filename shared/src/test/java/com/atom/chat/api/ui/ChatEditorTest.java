package com.atom.chat.api.ui;

import io.github.humbleui.skija.Canvas;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChatEditorTest {
    private static final class Editor implements ChatEditor {
        int closes;
        public void draw(Host host, Canvas canvas, Area bounds) {}
        public void key(Host host, int key, int scan, int modifiers) {}
        public void character(Host host, int codePoint, int modifiers) {}
        public void pointer(Host host, Phase phase, float x, float y) {}
        public void close() { closes++; }
    }
    @Test void switchCancelsDragAndUnregisterRestoresNativeEditor() {
        var session = new ChatEditor.Session();
        var registry = ChatEditor.FACTORIES;
        String id = "test:editor";
        registry.add(id, Editor::new, UiContributions.Position.first());
        try {
            var first = (Editor) session.current("world");
            assertSame(first, session.current("world"));
            assertTrue(session.pointer(null, ChatEditor.Phase.DOWN, 2, 3));
            var second = (Editor) session.current("private");
            assertNotSame(first, second);
            assertEquals(1, first.closes);
            assertFalse(session.pointer(null, ChatEditor.Phase.UP, 2, 3));
            registry.unregister(id);
            assertNull(session.current("private"));
            session.close();
            assertEquals(1, second.closes);
        } finally { registry.unregister(id); session.close(); }
    }
}
