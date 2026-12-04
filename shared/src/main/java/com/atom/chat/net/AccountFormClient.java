package com.atom.chat.net;

import com.atom.chat.api.auth.AccountForms.Mode;

import java.time.Duration;
import java.util.Objects;

/** Client-thread lifecycle for one server-requested form. */
public final class AccountFormClient {
    public static final AccountFormClient INSTANCE = new AccountFormClient();
    private static final long ATTEMPT_TIMEOUT = Duration.ofSeconds(15).toNanos();
    private static final long FORM_TIMEOUT = Duration.ofMinutes(2).toNanos();

    public enum State { READY, WAITING, REJECTED, TIMED_OUT, CLOSED }

    /** Extensions using their own client instance only report availability for a trusted encrypted channel. */
    public interface Port {
        Object connection();
        String serverName();
        boolean available();
        void send(byte[] packet);
        boolean present(Session session);
    }

    private Port port;
    private Session current;

    public void install(Port value) {
        disconnect();
        port = Objects.requireNonNull(value);
    }

    public void receive(byte[] packet, Object origin) {
        if (port == null || origin == null || origin != port.connection()) return;
        Object message = AccountFormWire.readServer(packet);
        if (message instanceof AccountFormWire.Prompt prompt) {
            String server = port.serverName();
            if (current != null || server == null || !port.available()) return;
            current = new Session(prompt, origin, server, System.nanoTime());
            poll();
        } else if (message instanceof AccountFormWire.Result result && current != null) {
            current.accept(result);
        }
    }

    public void disconnect() {
        if (current != null) current.close();
    }

    public void poll() {
        Session pending = current;
        if (pending == null) return;
        pending.tick(System.nanoTime());
        if (current == pending && !pending.presented) pending.presented = port.present(pending);
    }

    public final class Session {
        private final AccountFormWire.Prompt prompt;
        private final Object connection;
        private final String serverName;
        private final long expires;
        private State state = State.READY;
        private int attempt;
        private long waitingUntil;
        private boolean presented;

        private Session(AccountFormWire.Prompt prompt, Object connection, String serverName, long now) {
            this.prompt = prompt;
            this.connection = connection;
            this.serverName = serverName;
            this.expires = now + FORM_TIMEOUT;
        }

        public Mode mode() { return prompt.mode(); }
        public String serverName() { return serverName; }
        public State state() { return state; }

        public boolean submit(String username, char[] password, long now) {
            tick(now);
            if (state == State.CLOSED || state == State.WAITING || !AccountFormWire.valid(username, password)) return false;
            if (!port.available()) {
                close();
                return false;
            }
            state = State.WAITING;
            waitingUntil = now + ATTEMPT_TIMEOUT;
            try {
                port.send(AccountFormWire.submit(prompt.id(), ++attempt, username, password));
                return true;
            } catch (RuntimeException unavailable) {
                close();
                return false;
            }
        }

        public void tick(long now) {
            if (state == State.CLOSED) return;
            if (connection != port.connection() || now - expires >= 0L) {
                close();
            } else if (state == State.WAITING && now - waitingUntil >= 0L) {
                state = State.TIMED_OUT;
            }
        }

        public void cancel() {
            if (state == State.CLOSED) return;
            close();
            if (connection == port.connection() && port.available()) {
                try {
                    port.send(AccountFormWire.cancel(prompt.id()));
                } catch (RuntimeException disconnected) {
                    // The connection is no longer able to receive the cancellation.
                }
            }
        }

        private void accept(AccountFormWire.Result result) {
            if ((state != State.WAITING && state != State.TIMED_OUT) || !prompt.id().equals(result.id())) return;
            if (result.accepted() && result.attempt() <= attempt) close();
            else if (result.attempt() == attempt) state = State.REJECTED;
        }

        private void close() {
            state = State.CLOSED;
            if (current == this) current = null;
        }
    }
}
