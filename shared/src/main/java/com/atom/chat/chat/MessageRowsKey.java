package com.atom.chat.chat;

import java.util.List;

/** Store snapshots reuse their own immutable copy; other lists need an identity check per row. */
final class MessageRowsKey {
    private List<ChatMessage> source;
    private List<ChatMessage> snapshot;

    void capture(List<ChatMessage> rows) {
        snapshot = List.copyOf(rows);
        source = rows;
    }

    void clear() {
        source = snapshot = null;
    }

    boolean matches(List<ChatMessage> rows) {
        if (source != rows) return false;
        if (snapshot == rows) return true;
        if (snapshot.size() != rows.size()) return false;
        for (int i = 0; i < rows.size(); i++) {
            if (snapshot.get(i) != rows.get(i)) return false;
        }
        return true;
    }
}
