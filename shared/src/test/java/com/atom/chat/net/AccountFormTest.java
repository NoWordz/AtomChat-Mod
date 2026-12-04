package com.atom.chat.net;

import com.atom.chat.api.auth.AccountForms;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AccountFormTest {
    private final Object player = new Object();
    private final Object connection = new Object();
    private final AccountFormClient client = new AccountFormClient();
    private final TestPort port = new TestPort();

    private final class TestPort implements AccountFormClient.Port, AccountForms.Transport {
        Object currentConnection = connection;
        AccountFormClient.Session screen;
        String server = "localhost:25573";
        boolean available = true;
        final List<byte[]> outbound = new ArrayList<>();
        final List<byte[]> inbound = new ArrayList<>();
        public Object connection() { return currentConnection; }
        public String serverName() { return server; }
        public boolean available() { return available; }
        public boolean available(Object player) { return available; }
        public void send(byte[] packet) { outbound.add(packet); }
        public void send(Object player, byte[] packet) { inbound.add(packet); }
        public boolean present(AccountFormClient.Session session) {
            screen = session;
            return true;
        }
    }

    @Test void rejectionAllowsRetryAndSuccessClosesTheSameForm() {
        AccountForms.installTransport(port);
        client.install(port);
        List<char[]> handledSecrets = new ArrayList<>();
        try {
            assertTrue(AccountForms.open(player, AccountForms.Mode.LOGIN, (name, secret) -> {
                assertEquals("示例", name);
                handledSecrets.add(secret);
                return Arrays.equals(secret, new char[]{'o', 'k'});
            }));
            byte[] prompt = port.inbound.remove(0);
            client.receive(prompt, new Object());
            assertNull(port.screen);
            client.receive(prompt, connection);
            assertEquals("localhost:25573", port.screen.serverName());
            assertEquals(AccountForms.Mode.LOGIN, port.screen.mode());
            assertTrue(port.screen.submit("示例", new char[]{'n', 'o'}, System.nanoTime()));
            assertFalse(port.screen.submit("示例", new char[]{'o', 'k'}, System.nanoTime()));
            byte[] request = port.outbound.remove(0);
            byte[] repeated = request.clone();
            AccountForms.receive(player, request);
            AccountForms.receive(player, repeated);
            assertEquals(1, handledSecrets.size());
            assertArrayEquals(new char[2], handledSecrets.get(0));
            assertArrayEquals(new byte[request.length], request);
            client.receive(port.inbound.remove(0), connection);
            assertEquals(AccountFormClient.State.REJECTED, port.screen.state());
            client.receive(port.inbound.remove(0), connection);
            assertEquals(AccountFormClient.State.REJECTED, port.screen.state());
            assertTrue(port.screen.submit("示例", new char[]{'o', 'k'}, System.nanoTime()));
            AccountForms.receive(player, port.outbound.remove(0));
            client.receive(port.inbound.remove(0), connection);
            assertEquals(AccountFormClient.State.CLOSED, port.screen.state());
        } finally {
            AccountForms.disconnected(player);
        }
    }

    @Test void retriesReplayACompletedOperationWithoutCallingAHandlerTwice() {
        AccountForms.installTransport(port);
        client.install(port);
        int[] calls = {0};
        try {
            assertTrue(AccountForms.open(player, AccountForms.Mode.BIND, (username, secret) -> ++calls[0] == 1));
            client.receive(port.inbound.remove(0), connection);
            var form = port.screen;
            assertTrue(form.submit("test", new char[]{'x'}, System.nanoTime()));
            AccountForms.receive(player, port.outbound.remove(0));
            byte[] late = port.inbound.remove(0);
            form.tick(System.nanoTime() + Duration.ofSeconds(16).toNanos());
            assertEquals(AccountFormClient.State.TIMED_OUT, form.state());
            assertTrue(form.submit("test", new char[]{'x'}, System.nanoTime()));
            AccountForms.receive(player, port.outbound.remove(0));
            client.receive(late, connection);
            assertEquals(AccountFormClient.State.CLOSED, form.state());
            assertEquals(1, calls[0]);
            var result = (AccountFormWire.Result) AccountFormWire.readServer(port.inbound.remove(0));
            assertEquals(2, result.attempt());
            assertTrue(result.accepted());
        } finally {
            AccountForms.disconnected(player);
        }
    }

    @Test void unsupportedAndSinglePlayerStaysSilentAndConnectionChangeInvalidatesTheForm() {
        AccountForms.installTransport(port);
        client.install(port);
        port.available = false;
        assertFalse(AccountForms.open(player, AccountForms.Mode.REGISTER, (username, secret) -> true));
        assertTrue(port.inbound.isEmpty());
        port.available = true;
        var id = java.util.UUID.randomUUID();
        byte[] prompt = AccountFormWire.open(id, AccountForms.Mode.BIND);
        port.server = null;
        client.receive(prompt, connection);
        assertNull(port.screen);
        port.server = "localhost";
        client.receive(prompt, connection);
        var screen = port.screen;
        assertTrue(screen.submit("user", new char[]{'x'}, System.nanoTime()));
        screen.tick(System.nanoTime() + Duration.ofSeconds(16).toNanos());
        assertEquals(AccountFormClient.State.TIMED_OUT, screen.state());
        port.currentConnection = new Object();
        client.poll();
        assertEquals(AccountFormClient.State.CLOSED, screen.state());
        client.receive(AccountFormWire.result(id, 1, true), connection);
        assertEquals(AccountFormClient.State.CLOSED, screen.state());
    }

    @Test void oversizedAndMalformedInputsHaveNoSemantics() {
        assertNull(AccountFormWire.readClient(new byte[AccountFormWire.MAX_BYTES + 1]));
        assertNull(AccountFormWire.readServer(new byte[]{1, 2, 3}));
        assertFalse(AccountFormWire.valid(" ", new char[]{'x'}));
        assertFalse(AccountFormWire.valid("user", new char[]{'\0'}));
    }
}
