package com.atom.chat.config;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class LiveInterleaveTest {
    @Test void livePacketDoesNotInterruptHistory(){
        var receiver=new AdminProtocol.Receiver();
        String history="x".repeat(12000);
        var parts=AdminProtocol.chunks(history);
        assertNull(receiver.offer(parts.get(0),1));
        assertEquals("live",receiver.offer(AdminProtocol.chunks("live").get(0),2));
        assertEquals(history,receiver.offer(parts.get(1),3));
    }
}
