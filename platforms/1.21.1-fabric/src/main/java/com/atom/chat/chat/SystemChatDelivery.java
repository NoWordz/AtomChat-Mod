package com.atom.chat.chat;

import com.atom.chat.text.RichText;
import net.minecraft.text.Text;

/** Carries the accepted system component across client-only HUD decoration. */
public final class SystemChatDelivery {
    private static final ThreadLocal<Text> LISTENER = new ThreadLocal<>();
    private static final ThreadLocal<Accepted> ACCEPTED = new ThreadLocal<>();

    public record Accepted(Text semantic, Text deliveryIdentity) {}

    private SystemChatDelivery() {}

    public static void listen(Text original, Runnable action) {
        scoped(LISTENER, original, action);
    }

    public static void addToHud(Text visible, Runnable action) {
        Text original = LISTENER.get();
        Text accepted = visible;
        if (original != null && original.getString().equals(accepted.getString())
                && RichText.of(original).runs().equals(RichText.of(accepted).runs())) {
            accepted = original;
        }
        scoped(ACCEPTED, new Accepted(accepted, visible), action);
    }

    public static Accepted consume(Text fallback) {
        Accepted accepted = consume();
        return accepted == null ? new Accepted(fallback, fallback) : accepted;
    }

    public static Accepted consume() {
        Accepted accepted = ACCEPTED.get();
        ACCEPTED.remove();
        return accepted;
    }

    private static <T> void scoped(ThreadLocal<T> channel, T component, Runnable action) {
        T previous = channel.get();
        channel.set(component);
        try {
            action.run();
        } finally {
            if (previous == null) channel.remove();
            else channel.set(previous);
        }
    }
}
