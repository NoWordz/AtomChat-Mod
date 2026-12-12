package com.atom.chat.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class ConfigFileWatcherTest {
    @TempDir Path root;

    @Test void watchesOnlyRequestedFilesAndRecoversAfterReplacingTheirParent() throws Exception {
        Path directory = Files.createDirectory(root.resolve("data"));
        Path target = directory.resolve("settings.json");
        var events = new LinkedBlockingQueue<Boolean>();
        try (var watcher = new ConfigFileWatcher("test", List.of(target), () -> events.add(true))) {
            Files.writeString(directory.resolve("unrelated.json"), "{}");
            assertNull(events.poll(500, TimeUnit.MILLISECONDS));
            Files.move(Files.writeString(root.resolve("staged"), "{}"), target);
            assertNotNull(events.poll(5, TimeUnit.SECONDS));
            Files.delete(target);
            Files.delete(directory.resolve("unrelated.json"));
            Files.delete(directory);
            Files.createDirectory(directory);
            Files.writeString(target, "{\"ok\":true}");
            assertNotNull(events.poll(5, TimeUnit.SECONDS));
            Files.writeString(target, "{}");
            assertNotNull(events.poll(5, TimeUnit.SECONDS));
        }
        Files.delete(target);
        assertNull(events.poll(500, TimeUnit.MILLISECONDS));
    }

    @Test void newPresetSubdirectoriesRemainWatchedAndCopiesAreCoalesced() throws Exception {
        Path presets = root.resolve("presets");
        var events = new LinkedBlockingQueue<Boolean>();
        try (var watcher = new ConfigFileWatcher("test", List.of(presets), () -> events.add(true))) {
            Path child = Files.createDirectories(presets.resolve("id"));
            Files.writeString(child.resolve("preset.json"), "{}");
            Files.writeString(child.resolve("wallpaper.png"), "test");
            assertNotNull(events.poll(5, TimeUnit.SECONDS));
            assertNull(events.poll(500, TimeUnit.MILLISECONDS));
            Files.delete(child.resolve("wallpaper.png"));
            assertNotNull(events.poll(5, TimeUnit.SECONDS));
        }
    }
}
