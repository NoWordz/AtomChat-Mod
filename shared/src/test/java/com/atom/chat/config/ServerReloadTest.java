package com.atom.chat.config;

import com.atom.chat.platform.Platform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ServerReloadTest {
    @Test void keepsGoodConfigUntilACompleteReplacementArrives(@TempDir Path root) throws Exception {
        var provider = Platform.class.getDeclaredField("provider");
        var instance = AtomChatServerConfig.class.getDeclaredField("instance");
        provider.setAccessible(true);
        instance.setAccessible(true);
        Object previous = provider.get(null), live = instance.get(null);
        try {
            Platform.install(new Platform.Provider() {
                public Path gameDir() { return root; }
                public Path configDir() { return root.resolve("config"); }
                public boolean isModLoaded(String id) { return false; }
            });
            instance.set(null, null);
            Path file = Platform.configDir().resolve("atomchat/atomchat-server.json");
            AtomChatServerConfig.get();
            assertTrue(Files.isRegularFile(file));
            Files.writeString(file, "{\"packName\":\"original\"}");
            AtomChatServerConfig.reload();
            assertEquals("original", AtomChatServerConfig.get().packName);
            for (String broken : List.of("{", "null", "{\"packMaxMb\":-1}", "{\"templates\":[{}]}",
                    "{\"hostingEnabled\":\"yes\"}", "{\"phrases\":[5]}", "{\"maxFileKb\":null}", "{packName:'bad'}",
                    "{\"packMaxFiles\":4294967297}", "{\"maxTotalMb\":3.5}")) {
                Files.writeString(file, broken);
                AtomChatServerConfig.reload();
                assertEquals("original", AtomChatServerConfig.get().packName, broken);
                assertEquals(broken, Files.readString(file));
            }
            Files.delete(file);
            AtomChatServerConfig.reload();
            assertEquals("original", AtomChatServerConfig.get().packName);
            assertFalse(Files.exists(file));
            String valid = "{\"packName\":\"restored\",\"extra\":true,\"phrases\":[\"hello\"]}";
            Files.move(Files.writeString(root.resolve("next"), valid), file, StandardCopyOption.ATOMIC_MOVE);
            AtomChatServerConfig.reload();
            assertEquals("restored", AtomChatServerConfig.get().packName);
            assertEquals(List.of("hello"), AtomChatServerConfig.get().phrases);
            assertEquals(valid, Files.readString(file));
        } finally {
            instance.set(null, live);
            provider.set(null, previous);
        }
    }
}
