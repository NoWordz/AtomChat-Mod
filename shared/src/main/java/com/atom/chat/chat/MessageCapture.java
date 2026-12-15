package com.atom.chat.chat;

import java.util.UUID;
import java.util.function.Function;

/**
 * Short-lived handoff between the MessageHandler channel mixins and
 * ChatHud.addMessage. The channel layer knows structured identity (UUID,
 * profile name, decorated name); the HUD layer sees the final decorated line.
 * A stale meta must never leak onto an unrelated later message, so it expires
 * after {@link #TTL_MS}.
 */
public final class MessageCapture {
    /** Same value as e33chat: if addMessage is cancelled/never runs, drop the meta. */
    public static final long TTL_MS = 2_000L;

    /**
     * Timestamp travels with the meta (not in a shared static field): if capture
     * ever happens on a different thread than consume, each thread must still
     * age only its own handoff instead of borrowing another thread's clock.
     */
    private record Pending(Object component, Object signature, Function<Object, SenderMeta> resolve, long setAtMs) {
    }

    private static final ThreadLocal<Pending> PENDING = new ThreadLocal<>();

    private MessageCapture() {
    }

    /** A client formatter can remove role decoration while the signed packet keeps its identity. */
    static SenderMeta visibleAfterClientRewrite(SenderMeta original, SenderMeta visible, UUID nativeSender) {
        if (visible == null || visible.system() || original.whisperDirection() != visible.whisperDirection()) {
            return null;
        }
        boolean outgoing = original.whisperDirection() == SenderMeta.WhisperDirection.OUTGOING;
        UUID known = outgoing ? original.whisperPartnerUuid() : nativeSender;
        UUID shown = outgoing ? visible.whisperPartnerUuid() : visible.senderUuid();
        return known != null && shown != null && !known.equals(shown) ? null : visible;
    }

    public static void set(SenderMeta meta) {
        if (meta == null) {
            return;
        }
        PENDING.set(new Pending(null, null, unused -> meta, System.currentTimeMillis()));
    }

    /** Bind identity only to a single native HUD delivery, including cancelled calls. */
    public static void deliver(SenderMeta meta, Runnable delivery) {
        scoped(meta == null ? null : new Pending(null, null, unused -> meta, System.currentTimeMillis()), delivery);
    }

    /** A wrapper can insert another line before the intended addMessage reaches the HUD. */
    public static <T> void deliver(Class<T> type, T component, Object signature,
                                   Function<T, SenderMeta> resolve, Runnable delivery) {
        scoped(new Pending(component, signature, actual -> resolve.apply(type.cast(actual)),
                System.currentTimeMillis()), delivery);
    }

    private static void scoped(Pending current, Runnable delivery) {
        Pending previous = PENDING.get();
        if (current == null) PENDING.remove();
        else PENDING.set(current);
        try {
            delivery.run();
        } finally {
            if (previous == null) PENDING.remove();
            else PENDING.set(previous);
        }
    }

    /** Legacy unbound handoffs only. A scoped native delivery needs its actual HUD arguments. */
    public static SenderMeta consume() {
        return consume(null, null);
    }

    public static SenderMeta consume(Object component, Object signature) {
        Pending pending = PENDING.get();
        if (pending == null) return null;
        if (System.currentTimeMillis() - pending.setAtMs > TTL_MS) {
            PENDING.remove();
            return null;
        }
        // Unsigned lines have no stable key. Equal text or a matching timestamp is insufficient.
        if (pending.component != null && (pending.signature != null
                ? !pending.signature.equals(signature) : pending.component != component || signature != null)) return null;
        PENDING.remove();
        return pending.resolve.apply(component);
    }
}
