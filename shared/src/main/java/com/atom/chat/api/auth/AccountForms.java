package com.atom.chat.api.auth;

import com.atom.chat.diagnostics.AtomChatLog;
import com.atom.chat.net.AccountFormWire;

import java.time.Duration;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Opt-in entry point for server extensions. Call from the server thread after play channels are available. */
public final class AccountForms {
    public enum Mode { LOGIN, REGISTER, BIND }

    @FunctionalInterface
    public interface Handler {
        /** Return the server's actual decision. The password buffer is valid only during this call. */
        boolean verify(String username, char[] password);
    }

    /** Extension transports must authenticate both endpoints and encrypt their traffic before returning true. */
    public interface Transport {
        boolean available(Object player);
        void send(Object player, byte[] payload);
    }

    private static final long LIFETIME = Duration.ofMinutes(2).toNanos();
    private static final Map<Object, Request> requests = new IdentityHashMap<>();
    private static Transport transport;

    private record Request(UUID id, Handler handler, Transport channel, long deadline,
                           int lastAttempt, boolean accepted) {}

    private AccountForms() {}

    public static void installTransport(Transport value) {
        transport = Objects.requireNonNull(value);
    }

    /** The player handle is the loader's server-side player instance. */
    public static boolean open(Object player, Mode mode, Handler handler) {
        return openSecured(player, mode, handler, transport);
    }

    /** For a server extension with an independently authenticated, encrypted connection. */
    public static boolean openSecured(Object player, Mode mode, Handler handler, Transport channel) {
        Objects.requireNonNull(player);
        Objects.requireNonNull(mode);
        Objects.requireNonNull(handler);
        if (channel == null || !channel.available(player)) return false;
        expire();
        Request previous = requests.get(player);
        if (previous != null && !previous.accepted()) return false;
        var request = new Request(UUID.randomUUID(), handler, channel, System.nanoTime() + LIFETIME, 0, false);
        requests.put(player, request);
        try {
            channel.send(player, AccountFormWire.open(request.id(), mode));
            return true;
        } catch (RuntimeException failed) {
            requests.remove(player, request);
            transportFailure("open", failed);
            return false;
        }
    }

    public static void receive(Object player, byte[] packet) {
        receiveSecured(player, packet, transport);
    }

    /** Deliver a payload from the same secure transport that opened this player's form. */
    public static void receiveSecured(Object player, byte[] packet, Transport channel) {
        try {
            Request request = requests.get(player);
            if (request == null || request.channel() != channel || !channel.available(player)) return;
            try (var submission = AccountFormWire.readClient(packet)) {
                if (submission == null || !request.id().equals(submission.id())) return;
                if (expired(request) || submission.cancelled()) {
                    requests.remove(player);
                    return;
                }
                int attempt = submission.attempt();
                if (request.accepted() || attempt == request.lastAttempt()) {
                    channel.send(player, AccountFormWire.result(request.id(), attempt, request.accepted()));
                    return;
                }
                if (attempt < request.lastAttempt()) return;
                boolean accepted = verify(request.handler(), submission);
                if (requests.get(player) != request) return;
                requests.put(player, new Request(request.id(), accepted ? null : request.handler(), channel,
                        request.deadline(), attempt, accepted));
                channel.send(player, AccountFormWire.result(request.id(), attempt, accepted));
            }
        } catch (RuntimeException failed) {
            transportFailure("reply", failed);
        } finally {
            Arrays.fill(packet, (byte) 0);
        }
    }

    private static boolean verify(Handler handler, AccountFormWire.Submission submission) {
        try {
            return handler.verify(submission.user(), submission.secret());
        } catch (RuntimeException failure) {
            transportFailure("verify", failure);
            return false;
        }
    }

    private static void transportFailure(String stage, RuntimeException failure) {
        // Extension exception messages can contain input. Only record the stage and the type.
        AtomChatLog.diagnostic("account-form", stage + " failed (" + failure.getClass().getSimpleName() + ")");
    }

    public static void disconnected(Object player) {
        requests.remove(player);
    }

    public static void expire() {
        if (!requests.isEmpty()) requests.values().removeIf(AccountForms::expired);
    }

    private static boolean expired(Request request) {
        return System.nanoTime() - request.deadline() >= 0L;
    }
}
