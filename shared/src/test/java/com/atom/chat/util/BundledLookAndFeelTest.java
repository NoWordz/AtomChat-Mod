package com.atom.chat.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNull;

/** No look-and-feel dependency in either the old private namespace or the public one. */
class BundledLookAndFeelTest {
    @Test
    void noLookAndFeelIsBundled() {
        var loader = FilePicker.class.getClassLoader();
        assertNull(loader.getResource("com/atom/chat/shaded/flatlaf/FlatLightLaf.class"));
        assertNull(loader.getResource("com/formdev/flatlaf/FlatLightLaf.class"));
    }
}
