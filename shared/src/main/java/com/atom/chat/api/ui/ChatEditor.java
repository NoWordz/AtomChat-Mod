package com.atom.chat.api.ui;

import io.github.humbleui.skija.Canvas;
import java.util.List;
import java.util.function.Supplier;

/** First registered factory wins. One instance per active conversation screen. */
public interface ChatEditor {
    UiContributions<Supplier<ChatEditor>> FACTORIES = new UiContributions<>();
    interface Host {
        default int accent(){return 0xff508df0;}
        String text();
        int caret();
        int anchor();
        boolean focused();
        void focus(boolean focused);
        void update(String text, int caret, int anchor);
        void submit();
    }
    record Area(float x, float y, float width, float height) {}
    enum Phase { DOWN, DRAG, UP }
    void draw(Host host, Canvas canvas, Area bounds);
    void key(Host host, int key, int scan, int modifiers);
    void character(Host host, int codePoint, int modifiers);
    void pointer(Host host, Phase phase, float x, float y);
    /** Absolute virtual UI coordinates, or null for add-on managed IME. */
    default Area ime(Host host) { return null; }
    default void close() {}
    default boolean finished() { return false; }
    default void send() {}

    final class Session {
        private Supplier<ChatEditor> factory;
        private ChatEditor instance;
        private Object page;
        private boolean dragging;
        public boolean temporary() { return instance!=null && factory==null; }
        public void begin(Object owner, ChatEditor editor) { close(); page=owner; instance=editor; }
        public ChatEditor current(Object owner) {
            if(temporary()) {
                if(owner!=null && java.util.Objects.equals(owner,page) && !instance.finished()) return instance;
                close();
            }
            var entries = owner == null ? List.<UiContributions.Entry<Supplier<ChatEditor>>>of() : FACTORIES.resolve(List.of());
            var next = entries.isEmpty() ? null : entries.get(0).value();
            if (factory != next || !java.util.Objects.equals(page,owner)) {
                close();
                if (next != null) {
                    instance = java.util.Objects.requireNonNull(next.get());
                    factory = next;
                    page = owner;
                }
            }
            return instance;
        }
        public boolean pointer(Host host, Phase phase, float x, float y) {
            if (instance == null || (phase != Phase.DOWN && !dragging)) return false;
            dragging = phase != Phase.UP;
            instance.pointer(host, phase, x, y);
            return true;
        }
        public void close() {
            var old = instance;
            instance = null;
            factory = null;
            page = null;
            dragging = false;
            if (old != null) old.close();
        }
    }
}
