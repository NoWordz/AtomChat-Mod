package com.atom.chat.page;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MessageTailTest {
    @Test void prefixChangesBeforeFoldDisableTailReuse() {
        Object changed = new Object();
        var previous = new ArrayList<Object>();
        var current = new ArrayList<Object>();
        for (int i = 0; i < 8; i++) {
            Object row = new Object();
            previous.add(row);
            current.add(row);
        }
        current.set(1, changed);
        current.add(new Object());

        assertEquals(4, MessageTail.start(previous, current, previous.size(), 4));
    }

    @Test void unchangedPrefixRetainsTailReuse() {
        var previous = new ArrayList<>(List.of(new Object(), new Object(), new Object(), new Object()));
        var current = new ArrayList<>(previous);
        current.add(new Object());

        assertEquals(3, MessageTail.start(previous, current, previous.size(), 1));
    }
}
