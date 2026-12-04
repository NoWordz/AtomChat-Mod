package com.atom.chat.ui;

import java.util.HashMap;
import java.util.Map;

/** Retains only highlighted cards that were visible in the latest frame. */
public final class CardHover<K> {
    private record State(float alpha, long frame) {}

    private final Map<K, State> states = new HashMap<>();
    private long frame;

    public void beginFrame() {
        frame++;
    }

    public float sample(K card, boolean hovered, float dt, boolean animated) {
        State state = states.get(card);
        float previous = state == null ? 0F : state.alpha();
        float target = hovered ? 1F : 0F;
        float alpha = animated ? UiMotion.approach(previous, target, dt, UiMotion.HOVER_MS) : target;
        if (alpha > 0F) {
            states.put(card, new State(alpha, frame));
        } else if (state != null) {
            states.remove(card);
        }
        return alpha;
    }

    public void endFrame() {
        states.values().removeIf(state -> state.frame() != frame);
    }

    public void clear() {
        states.clear();
    }
}
