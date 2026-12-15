package com.atom.chat.ui;

import com.atom.chat.api.ui.MessageActionUi;
import com.atom.chat.api.ui.UiContributions;
import com.atom.chat.chat.ChatMessage;
import com.atom.chat.chat.NativeMessageSync;
import com.atom.chat.render.MessagePaint;
import com.atom.chat.text.RichText;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Binds a snapshot of the extension menu to the screen's live selection. */
public final class MessageMenuActions {
    private static final UiContributions<Action> ACTIONS = new UiContributions<>();
    private static final System.Logger LOG = System.getLogger(MessageMenuActions.class.getName());

    private MessageMenuActions() {}

    public static MessageActionUi.Registration register(String id, String key, MessageActionUi.Icon icon,
                                                         Consumer<MessageActionUi.Context> callback) {
        var action = new Action(id, key, icon, callback);
        ACTIONS.add(id, action, UiContributions.Position.last());
        return action;
    }

    /** Never expose raw wire text, credentials or a removed/replaced message to an extension. */
    public static Supplier<String> visibleBody(ChatMessage message, BooleanSupplier current) {
        if (message.hasCard() || message.isDeleted()
                || message.getContentRich().runs().stream().anyMatch(run -> run.style().isObfuscated())
                || com.atom.chat.card.BuiltInCardAdapter
                .isLegacyCredentialAnnouncement(message.getComponent(), message.getRawText())) return null;
        long session = NativeMessageSync.session();
        return () -> session == NativeMessageSync.session() && !NativeMessageSync.deleted(message)
                && current.getAsBoolean() ? presentedText(MessagePaint.body(message)) : null;
    }

    static String presentedText(RichText display) {
        // Mentions can introduce an obfuscated display name after menu creation.
        for (var run : display.runs()) if (run.style().isObfuscated()) return null;
        return display.getString();
    }

    static List<UiContributions.Entry<Action>> snapshot() {
        return ACTIONS.resolve(List.of());
    }

    static final class Action implements MessageActionUi.Registration {
        final String id;
        final String label;
        final MessageActionUi.Icon icon;
        private Consumer<MessageActionUi.Context> callback;

        Action(String id, String label, MessageActionUi.Icon icon, Consumer<MessageActionUi.Context> callback) {
            this.id = id;
            this.label = label;
            this.icon = icon;
            this.callback = callback;
        }

        boolean active() { return callback != null; }

        @Override public void close() {
            if (!active()) return;
            callback = null;
            ACTIONS.unregister(id);
        }

        void invoke(Supplier<String> selected, Predicate<String> copy) {
            if (!active()) return;
            String body = selected.get();
            if (body == null || body.isBlank()) return;
            var context = new Context(body, copy);
            try {
                callback.accept(context);
            } catch (RuntimeException | LinkageError error) {
                LOG.log(System.Logger.Level.WARNING, "Message action failed: " + id, error);
            } finally {
                context.invalidate();
            }
        }
    }

    private static final class Context implements MessageActionUi.Context {
        private final Thread owner = Thread.currentThread();
        private String body;
        private Predicate<String> copy;

        Context(String body, Predicate<String> copy) {
            this.body = body;
            this.copy = copy;
        }

        @Override public String text() {
            if (owner != Thread.currentThread() || body == null) throw new IllegalStateException("Inactive message action");
            return body;
        }

        @Override public boolean copyText() {
            String text = text();
            return copy.test(text);
        }

        void invalidate() {
            body = null;
            copy = null;
        }
    }
}
