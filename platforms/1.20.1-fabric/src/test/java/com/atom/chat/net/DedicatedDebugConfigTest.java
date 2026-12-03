package com.atom.chat.net;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DedicatedDebugConfigTest {
    @Test
    void readsTheExistingSwitchWithoutMigratingClientSettings(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("atomchat-client.json");
        assertFalse(TestCompanionServer.dedicatedDebug(file));
        Files.writeString(file, "{\"debug\": true}");
        assertTrue(TestCompanionServer.dedicatedDebug(file));
        Files.writeString(file, "{\"debug\": false}");
        assertFalse(TestCompanionServer.dedicatedDebug(file));
        Files.writeString(file, "{\"debug\": {}}");
        assertFalse(TestCompanionServer.dedicatedDebug(file));
    }
}
