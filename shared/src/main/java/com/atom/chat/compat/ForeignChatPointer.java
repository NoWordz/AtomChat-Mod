package com.atom.chat.compat;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Per-screen ownership of native child gestures, plus the mask for raw Quark input. */
public final class ForeignChatPointer {
    // A raw or cancelled gesture still owns its release, but has no child to call.
    private static final Object CONSUMED = new Object();
    private final Map<Integer, Object> owners = new HashMap<>();
    private boolean primaryHeld;
    private boolean blocked;

    public boolean press(int button, boolean interactive, boolean covered) {
        owners.remove(button);
        boolean consumedByCover = !interactive || covered;
        if (button == 0) {
            primaryHeld = true;
            blocked = consumedByCover;
        }
        return consumedByCover;
    }

    public void release(int button) {
        if (button == 0) {
            primaryHeld = false;
            blocked = false;
        }
    }

    public void capture(int button, Object child) {
        owners.put(button, Objects.requireNonNull(child));
    }

    public void captureRaw(int button) { owners.put(button, CONSUMED); }
    public boolean hasCapture() { return !owners.isEmpty(); }
    public boolean owns(int button) { return owners.containsKey(button); }

    public void cancel(int button) {
        owners.replace(button, CONSUMED);
        if (button == 0 && primaryHeld) blocked = true;
    }

    public <T> T target(int button, Iterable<T> children, boolean interactive) {
        Object owner = owners.get(button);
        if (owner == null || owner == CONSUMED) return null;
        if (interactive) {
            for (T child : children) if (child == owner) return child;
        }
        cancel(button);
        return null;
    }

    public <T> T finish(int button, Iterable<T> children, boolean interactive) {
        T child = target(button, children, interactive);
        owners.remove(button);
        return child;
    }

    public void cancelForReinit() {
        owners.replaceAll((button, owner) -> CONSUMED);
        if (primaryHeld) blocked = true;
    }

    public boolean hoverMasked(boolean covered) { return blocked || covered; }
}
