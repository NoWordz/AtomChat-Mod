package com.atom.chat.chat;

import com.atom.chat.text.RichText;
import net.minecraft.network.chat.Component;

/** Carries the accepted system component across client-only HUD decoration. */
public final class SystemChatDelivery {
    private static final ThreadLocal<Component> LISTENER = new ThreadLocal<>();
    private static final ThreadLocal<Accepted> ACCEPTED = new ThreadLocal<>();

    public record Accepted(Component semantic, Component deliveryIdentity) {}

    private SystemChatDelivery() {}

    public static void listen(Component original, Runnable action) {
        scoped(LISTENER, original, action);
    }

    public static void addToHud(Component visible, Runnable action) {
        Component original = LISTENER.get();
        Component accepted = ComponentIdentity.withoutDecorativeHeads(visible);
        if (original != null && ComponentIdentity.withoutDecorativeHeads(original).getString().equals(accepted.getString())
                && RichText.of(original).withoutPlayerSprites().runs().equals(RichText.of(accepted).runs())) {
            accepted = original;
        }
        scoped(ACCEPTED, new Accepted(accepted, visible), action);
    }

    public static Accepted consume(Component fallback) {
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
