package com.atom.chat.page;

import java.util.List;

/** Reuse only an unchanged published prefix. The old final gap depends on its new neighbour. */
final class MessageTail {
    private MessageTail() {}

    static int start(List<?> previous, List<?> current, int oldSize, int from) {
        if (oldSize <= from + 1 || previous.size() != oldSize || current.size() <= oldSize) return from;
        // Prefix heights are accumulated from row zero, even when the visible fold starts later.
        for (int i = 0; i < oldSize; i++) {
            if (previous.get(i) != current.get(i)) return from;
        }
        return oldSize - 1;
    }
}
