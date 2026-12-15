package com.atom.chat.api.ui;

import com.atom.chat.ui.MessageMenuActions;

import java.util.Objects;
import java.util.function.Consumer;

/** Client-side, append-only actions for a specific text bubble. */
public final class MessageActionUi {
    private MessageActionUi() {}

    /** Icons are drawn and owned by the host. */
    public enum Icon { COPY, QUOTE, SAVE }

    public interface Context {
        /** The selected body as presented, without sender metadata, hidden source or click commands. */
        String text();
        /** Copies this same body while the action is running on the client thread. */
        boolean copyText();
    }

    public interface Registration extends AutoCloseable {
        @Override void close();
    }

    /**
     * Register on the client thread. Entries are ordered by namespaced ID and appear on the
     * next menu opening. Closing a registration disables already-open entries immediately.
     */
    public static Registration register(String id, String labelKey, Icon icon, Consumer<Context> action) {
        UiContributions.requireId(id);
        if (id.startsWith("atomchat:")) throw new IllegalArgumentException("Reserved action ID: " + id);
        if (labelKey == null || !labelKey.matches("[a-zA-Z0-9_.-]+")) {
            throw new IllegalArgumentException("Expected a translation key");
        }
        return MessageMenuActions.register(id, labelKey, Objects.requireNonNull(icon), Objects.requireNonNull(action));
    }
}
