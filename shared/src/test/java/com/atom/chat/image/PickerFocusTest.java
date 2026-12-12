package com.atom.chat.image;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class PickerFocusTest {
    static final class Window implements PickerFocus.Window {
        boolean enabled = true;
        boolean focused;
        List<Boolean> writes = new ArrayList<>();
        public boolean autoIconify() { return enabled; }
        public boolean focused() { return focused; }
        public void setAutoIconify(boolean value) { writes.add(value); enabled = value; }
    }

    @Test
    void restoreWaitsForFocusAndTheLastPicker() {
        var state = new PickerFocus();
        var window = new Window();
        state.prepare(Runnable::run, window);
        state.finish();
        assertFalse(window.enabled);
        state.prepare(Runnable::run, window);
        window.focused = true;
        state.restoreIfFocused();
        assertFalse(window.enabled);
        state.finish();
        assertEquals(List.of(false, true), window.writes);
    }

    @Test
    void disabledSettingStaysDisabled() {
        var state = new PickerFocus();
        var window = new Window();
        window.enabled = false;
        window.focused = true;
        state.prepare(Runnable::run, window);
        state.finish();
        assertTrue(window.writes.isEmpty());
    }

    @Test
    void interruptedPreparationCannotChangeWindowLater() {
        var state = new PickerFocus();
        var window = new Window();
        var queued = new AtomicReference<Runnable>();
        Thread.currentThread().interrupt();
        try {
            assertThrows(IllegalStateException.class, () -> state.prepare(queued::set, window));
            assertTrue(Thread.currentThread().isInterrupted());
            queued.get().run();
            assertTrue(window.writes.isEmpty());
        } finally {
            Thread.interrupted();
        }
    }
}
