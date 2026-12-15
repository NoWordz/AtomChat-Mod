package com.atom.chat.chat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MessageCaptureTest {
    @Test
    void consumeReturnsTheFreshMetaAndClearsIt() {
        SenderMeta meta = new SenderMeta(null, "Steve", "Steve", "hi", false);
        MessageCapture.set(meta);
        assertSame(meta, MessageCapture.consume());
        assertNull(MessageCapture.consume());
    }

    @Test
    void setNullIsIgnored() {
        MessageCapture.set(null);
        assertNull(MessageCapture.consume());
    }

    @Test
    void eachThreadKeepsItsOwnHandoff() throws Exception {
        SenderMeta renderMeta = new SenderMeta(null, "Render", "Render", "r", false);
        MessageCapture.set(renderMeta);

        Thread other = new Thread(() -> {
            SenderMeta workerMeta = new SenderMeta(null, "Worker", "Worker", "w", false);
            MessageCapture.set(workerMeta);
            assertSame(workerMeta, MessageCapture.consume());
            assertNull(MessageCapture.consume());
        });
        other.start();
        other.join(2000);

        // The render thread's own meta must not have been consumed by the worker.
        assertSame(renderMeta, MessageCapture.consume());
        assertNull(MessageCapture.consume());
    }

    @Test
    void rejectedAndFailingNestedCallsCannotBorrowOrLeakIdentity() {
        var outer = new SenderMeta(null, "A", "A", "same", false);
        var inner = new SenderMeta(null, "B", "B", "same", false);
        MessageCapture.deliver(outer, () -> {
            MessageCapture.deliver(null, () -> assertNull(MessageCapture.consume()));
            MessageCapture.deliver(inner, () -> {});
            assertThrows(IllegalStateException.class, () -> MessageCapture.deliver(inner, () -> {
                assertSame(inner, MessageCapture.consume());
                throw new IllegalStateException("cancelled");
            }));
            assertSame(outer, MessageCapture.consume());
            assertNull(MessageCapture.consume());
        });
        assertThrows(IllegalStateException.class, () -> MessageCapture.deliver(inner, () -> {
            throw new IllegalStateException("failure before HUD");
        }));
        assertNull(MessageCapture.consume());
    }

    @Test void anUnrelatedDirectHudPostCannotStealAnOuterIdentity() {
        String line = new String("same");
        var meta = new SenderMeta(null, "A", "A", line, false);
        MessageCapture.deliver(String.class, line, null, actual -> meta, () -> {
            assertNull(MessageCapture.consume(new String("same"), null));
            assertNull(MessageCapture.consume(line, "another signature"));
            assertNull(MessageCapture.consume());
            assertSame(meta, MessageCapture.consume(line, null));
            assertNull(MessageCapture.consume(line, null));
        });
        MessageCapture.deliver(String.class, line, "signature", actual -> {
            org.junit.jupiter.api.Assertions.assertEquals("filtered", actual);
            return meta;
        }, () -> {
            assertNull(MessageCapture.consume(line, null));
            assertSame(meta, MessageCapture.consume("filtered", "signature"));
        });
        assertNull(MessageCapture.consume(line, "signature"));
    }
}
