package com.atom.chat.config;

import com.atom.chat.platform.Platform;
import com.atom.chat.util.CacheDirs;
import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordingFile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ConfigReloadIoTest {
    @TempDir Path dir;
    private Path settings;
    private Object oldProvider, oldConfig;
    private java.lang.reflect.Field provider, instance;
    private Runnable onGameDirectory = () -> {};

    @BeforeEach void install() throws Exception {
        provider = Platform.class.getDeclaredField("provider");
        provider.setAccessible(true);
        oldProvider = provider.get(null);
        instance = AtomChatConfig.class.getDeclaredField("instance");
        instance.setAccessible(true);
        oldConfig = instance.get(null);
        instance.set(null, null);
        settings = dir.resolve("config/atomchat/atomchat-client.json");
        Platform.install(new Platform.Provider() {
            public Path gameDir() {
                onGameDirectory.run();
                return dir;
            }
            public Path configDir() { return dir.resolve("config"); }
            public boolean isModLoaded(String id) { return false; }
        });
    }

    @AfterEach void restore() throws Exception {
        instance.set(null, oldConfig);
        provider.set(null, oldProvider);
        com.atom.chat.util.DataMigration.takeWarning();
    }

    @Test void runningClientKeepsLastGoodValuesAcrossPartialWriteAndDeletion() throws Exception {
        var config = AtomChatConfig.get();
        config.feedbackVolume = .37F;
        assertTrue(AtomChatConfig.saveChecked(config));
        String original = Files.readString(settings);
        Files.writeString(settings, "{");
        AtomChatConfig.reload();
        assertEquals(.37F, AtomChatConfig.get().feedbackVolume);
        Files.delete(settings);
        AtomChatConfig.reload();
        assertFalse(Files.exists(settings));
        assertEquals(.37F, AtomChatConfig.get().feedbackVolume);
        Files.writeString(settings, original.replace("0.37", "0.48"));
        AtomChatConfig.reload();
        assertEquals(.48F, AtomChatConfig.get().feedbackVolume);
    }

    @Test void externalEditDuringDraftRequiresChoiceAndPreservesOtherChanges() throws Exception {
        AtomChatConfig.get();
        ClientConfigSync.start();
        try {
            ClientConfigSync.editing(true);
            var json = com.google.gson.JsonParser.parseString(Files.readString(settings)).getAsJsonObject();
            json.addProperty("feedbackVolume", .25F);
            json.addProperty("blurStrength", 1.25F);
            Files.writeString(settings, json.toString());
            ClientConfigSync.refresh(Runnable::run);
            assertEquals(.25F, AtomChatConfig.get().feedbackVolume);
            AtomChatConfig.get().feedbackVolume = .67F;
            assertFalse(AtomChatConfig.saveChecked(AtomChatConfig.get()));
            assertTrue(ClientConfigSync.takePrompt());
            assertEquals(.25F, AtomChatConfig.get().feedbackVolume);
            assertTrue(ClientConfigSync.overwrite());
            assertEquals(.67F, AtomChatConfig.get().feedbackVolume);
            assertEquals(1.25F, AtomChatConfig.get().blurStrength);
            ClientConfigSync.refresh(Runnable::run);
            assertFalse(ClientConfigSync.takePrompt());
            Files.delete(settings);
            assertFalse(AtomChatConfig.saveChecked(AtomChatConfig.get()));
            assertFalse(Files.exists(settings));
        } finally { ClientConfigSync.stop(); }
    }

    @Test void savingBeforeNotificationPreservesUnrelatedExternalChanges() throws Exception {
        AtomChatConfig config = AtomChatConfig.get();
        ClientConfigSync.start();
        try {
            var json = com.google.gson.JsonParser.parseString(Files.readString(settings)).getAsJsonObject();
            json.addProperty("blurStrength", 2.5F);
            Files.writeString(settings, json.toString());
            config.feedbackVolume = .4F;
            assertTrue(AtomChatConfig.saveChecked(config));
            assertEquals(2.5F, config.blurStrength);
            assertEquals(.4F, config.feedbackVolume);
            assertFalse(ClientConfigSync.takePrompt());
        } finally { ClientConfigSync.stop(); }
    }

    @Test void nativePreparationDefersPresetDecodeAndRecoversWithoutRestart() throws Exception {
        CacheDirs.initializePersonalDirectories();
        var shared = com.atom.chat.theme.AppearancePresetStore.class.getDeclaredField("shared");
        shared.setAccessible(true);
        var oldStore = shared.get(null);
        var source = dir.resolve("wallpaper.png");
        Files.write(source, com.atom.chat.wallpaper.WallpaperPresets.renderPng("cobalt", 64, 64));
        var library = new com.atom.chat.theme.AppearancePresetStore(CacheDirs.presetsDir());
        var id = library.saveCurrent(new AtomChatConfig(), source).preset().id();
        var ready = new AtomicBoolean();
        var main = new java.util.concurrent.LinkedBlockingQueue<Runnable>();
        try {
            com.atom.chat.theme.AppearancePresetStore.register(CacheDirs.presetsDir());
            ClientHotReload.start(main::add, ready::get);
            var store = com.atom.chat.theme.AppearancePresetStore.get();
            ClientHotReload.pollResources();
            assertTrue(store.list().isEmpty());
            assertNull(ClientHotReload.takeIssue());
            Files.createDirectory(CacheDirs.presetsDir().resolve(java.util.UUID.randomUUID().toString()));
            // A later config callback establishes that the watcher has processed the earlier preset change.
            Thread.sleep(550);
            Files.writeString(settings, "{\"feedbackVolume\":0.37}");
            awaitTasks(main, () -> AtomChatConfig.get().feedbackVolume == .37F);
            assertNull(ClientHotReload.takeIssue());
            ready.set(true);
            ClientHotReload.pollResources();
            assertEquals(id, store.list().get(0).id());
            assertNotNull(store.list().get(0).source());
            var cards = store.list();
            ClientHotReload.pollResources();
            assertSame(cards, store.list());
            var notification = new java.util.concurrent.atomic.AtomicReference<com.atom.chat.theme.AppearancePresetStore.ImportIssue>();
            awaitTasks(main, () -> {
                if (notification.get() == null) notification.set(ClientHotReload.takeIssue());
                return notification.get() != null;
            });
            assertEquals("missing", notification.get().key());
        } finally {
            ClientHotReload.stop();
            shared.set(null, oldStore);
        }
    }

    @Test void liveFilesRefreshAnAlreadyCachedPresetListWithoutApplyingTheTheme() throws Exception {
        var config = AtomChatConfig.get();
        CacheDirs.initializePersonalDirectories();
        var shared = com.atom.chat.theme.AppearancePresetStore.class.getDeclaredField("shared");
        shared.setAccessible(true);
        var oldStore = shared.get(null);
        var incoming = new com.atom.chat.theme.AppearancePresetStore(dir.resolve("incoming"));
        var theme = new AtomChatConfig();
        theme.accentColor = 0xFF117733;
        var id = incoming.saveCurrent(theme, null).preset().id();
        var store = com.atom.chat.theme.AppearancePresetStore.init(CacheDirs.presetsDir());
        assertTrue(store.list().isEmpty());
        var main = new java.util.concurrent.LinkedBlockingQueue<Runnable>();
        // Gradle supplies Skija directly without running the AtomLib game initializer.
        ClientHotReload.start(main::add, () -> {
            try (var data = io.github.humbleui.skija.Data.makeFromBytes(new byte[]{1})) {
                return data != null;
            }
        });
        try {
            var folder = CacheDirs.presetsDir().resolve(id);
            Files.move(dir.resolve("incoming").resolve(id), folder);
            awaitTasks(main, () -> !store.list().isEmpty());
            assertEquals(id, store.list().get(0).id());
            assertNotEquals(theme.accentColor, AtomChatConfig.get().accentColor);
            Path manifest = folder.resolve("preset.json");
            String valid = Files.readString(manifest);
            // Simulate a copy that spans multiple watcher debounce intervals.
            for (int part = 1; part <= 5; part++) {
                Files.writeString(manifest, valid.substring(0, valid.length() * part / 6));
                Thread.sleep(390);
                for (Runnable task; (task = main.poll()) != null; ) task.run();
                assertNull(ClientHotReload.takeIssue(), "the manifest is still being copied");
                assertEquals(id, store.list().get(0).id());
            }
            Files.writeString(manifest, valid);
            Files.writeString(settings, "{\"feedbackVolume\":0.3}");
            awaitTasks(main, () -> AtomChatConfig.get().feedbackVolume == .3F);
            assertNull(ClientHotReload.takeIssue());
            assertEquals(id, store.list().get(0).id());
            Files.delete(manifest);
            awaitTasks(main, () -> store.list().isEmpty());
            assertEquals("missing", ClientHotReload.takeIssue().key());
            assertNull(ClientHotReload.takeIssue());
            Files.writeString(manifest, valid);
            awaitTasks(main, () -> !store.list().isEmpty());
            assertEquals(id, store.list().get(0).id());
            Files.move(folder, dir.resolve("outgoing"));
            awaitTasks(main, () -> store.list().isEmpty());
        } finally {
            ClientHotReload.stop();
            shared.set(null, oldStore);
        }
    }

    private static void awaitTasks(java.util.concurrent.BlockingQueue<Runnable> queue,
                                   java.util.function.BooleanSupplier ready) throws Exception {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
        while (!ready.getAsBoolean() && System.nanoTime() < deadline) {
            Runnable task = queue.poll(100, java.util.concurrent.TimeUnit.MILLISECONDS);
            if (task != null) task.run();
        }
        assertTrue(ready.getAsBoolean(), "change was not published by the watcher");
    }

    @Test void removingAnExternallyEditedPhraseCannotRedirectTheDraftToItsNeighbour() throws Exception {
        var config = AtomChatConfig.get();
        config.quickPhrases = new java.util.ArrayList<>(java.util.List.of("one", "two"));
        assertTrue(AtomChatConfig.saveChecked(config));
        ClientConfigSync.start();
        try {
            var panel = new com.atom.chat.ui.QuickPhrasePanel(text -> {}, () -> 0xFF123456);
            panel.startEdit(1);
            ClientConfigSync.editing(true);
            Files.writeString(CacheDirs.clientDataPath(), "{\"quickPhrases\":[\"one\"],\"guiTipSeeded\":true}");
            ClientConfigSync.refresh(Runnable::run);
            assertEquals(java.util.List.of("one"), AtomChatConfig.get().quickPhrases);
            panel.commitText("draft");
            assertTrue(ClientConfigSync.takePrompt());
            assertEquals(java.util.List.of("one"), AtomChatConfig.get().quickPhrases);
            assertTrue(ClientConfigSync.overwrite());
            assertEquals(java.util.List.of("one", "draft"), AtomChatConfig.get().quickPhrases);
        } finally { ClientConfigSync.stop(); }
    }

    @Test void queuedEditsUseNewestValidFilesAndRejectMalformedTypes() throws Exception {
        var config = AtomChatConfig.get();
        ClientConfigSync.start();
        try {
            var pending = new java.util.ArrayList<Runnable>();
            Files.writeString(settings, "{\"feedbackVolume\":0.3}");
            ClientConfigSync.refresh(pending::add);
            Files.writeString(settings, "{\"feedbackVolume\":0.4}");
            ClientConfigSync.refresh(pending::add);
            pending.forEach(Runnable::run);
            assertEquals(.4F, AtomChatConfig.get().feedbackVolume);
            for (String text : new String[]{"{enabled:false}", "{\"enabled\":\"bad\"}",
                    "{\"feedbackVolume\":1e999}", "{\"chatHudEnabled\":null}", "{\"quickPhrases\":[null]}"}) {
                Files.writeString(settings, text);
                ClientConfigSync.refresh(Runnable::run);
                assertEquals(.4F, AtomChatConfig.get().feedbackVolume, text);
                assertFalse(AtomChatConfig.saveChecked(AtomChatConfig.get()));
                assertEquals(text, Files.readString(settings));
            }
            Files.writeString(settings, "{\"feedbackVolume\":0.5}");
            ClientConfigSync.refresh(Runnable::run);
            assertEquals(.5F, AtomChatConfig.get().feedbackVolume);
        } finally { ClientConfigSync.stop(); }
    }

    @Test void presetConflictRetriesItsWallpaperAndNeverAppliesAnUnreviewedReplacement() throws Exception {
        var cfg = AtomChatConfig.get();
        var store = new com.atom.chat.theme.AppearancePresetStore(dir.resolve("library"));
        com.atom.chat.wallpaper.WallpaperStore.init(CacheDirs.wallpaperDir());
        Path source = dir.resolve("source.png");
        Files.write(source, com.atom.chat.wallpaper.WallpaperPresets.renderPng("cobalt", 64, 64));
        var theme = new AtomChatConfig();
        theme.accentColor = 0xFF23A180;
        var saved = store.saveCurrent(theme, source).preset();
        ClientConfigSync.start();
        try {
            var json = com.google.gson.JsonParser.parseString(Files.readString(settings)).getAsJsonObject();
            json.addProperty("accentColor", 0xFF997733);
            Files.writeString(settings, json.toString());
            assertFalse(store.apply(saved.id(), cfg).ok());
            assertTrue(ClientConfigSync.takePrompt());
            assertFalse(com.atom.chat.wallpaper.WallpaperStore.isSet());
            assertTrue(ClientConfigSync.overwrite());
            assertEquals(theme.accentColor, AtomChatConfig.get().accentColor);
            assertTrue(com.atom.chat.wallpaper.WallpaperStore.isSet());
            assertEquals(-1L, Files.mismatch(source, com.atom.chat.wallpaper.WallpaperStore.current()));

            var next = new AtomChatConfig();
            next.accentColor = 0xFF554422;
            var second = store.saveCurrent(next, source).preset();
            json.addProperty("accentColor", 0xFF328648);
            Files.writeString(settings, json.toString());
            assertFalse(store.apply(second.id(), AtomChatConfig.get()).ok());
            assertTrue(ClientConfigSync.takePrompt());
            Files.delete(second.source().path());
            assertFalse(ClientConfigSync.overwrite());
            assertEquals(0xFF328648, AtomChatConfig.get().accentColor);
        } finally {
            ClientConfigSync.stop();
            com.atom.chat.wallpaper.WallpaperStore.init(null);
        }
    }

    @Test void aReplacementAtAnOldPhraseIndexRemainsIntactAfterConfirmingTheDraft() throws Exception {
        replacementAtOldIndex(true);
    }

    @Test void aReplacementBeforeTheListenerCatchesUpNeverLosesAnUnrelatedPhrase() throws Exception {
        replacementAtOldIndex(false);
    }

    private void replacementAtOldIndex(boolean notified) throws Exception {
        var config = AtomChatConfig.get();
        config.quickPhrases = new java.util.ArrayList<>(java.util.List.of("one", "two"));
        assertTrue(AtomChatConfig.saveChecked(config));
        ClientConfigSync.start();
        try {
            var panel = new com.atom.chat.ui.QuickPhrasePanel(text -> {}, () -> 0xFF123456);
            panel.startEdit(1);
            ClientConfigSync.editing(true);
            Files.writeString(CacheDirs.clientDataPath(), "{\"quickPhrases\":[\"one\",\"external\"],\"guiTipSeeded\":true}");
            if (notified) ClientConfigSync.refresh(Runnable::run);
            panel.commitText("draft");
            assertTrue(ClientConfigSync.takePrompt());
            assertTrue(ClientConfigSync.overwrite());
            assertEquals(java.util.List.of("one", "draft", "external"), AtomChatConfig.get().quickPhrases);
        } finally { ClientConfigSync.stop(); }
    }

    @Test void partialRuleFilesNeverDeactivateThePreviousValidSet() throws Exception {
        var file = dir.resolve("rules.json");
        String valid = "{\"rules\":[{\"textRegex\":\"hello\"}]}";
        Files.writeString(file, valid);
        com.atom.chat.api.card.CardRuleEngine.loadFrom(file);
        try {
            assertEquals(1, com.atom.chat.api.card.CardRuleEngine.activeRuleCount());
            for (String text : new String[]{"{}", "{\"rules\":[{\"textRegex\":\"[\"}]}", "{\"rules\":[null]}",
                    "{\"enabled\":\"bad\",\"rules\":[]}", "{\"rules\":[{\"enabled\":\"bad\",\"textRegex\":\"hello\"}]}"}) {
                Files.writeString(file, text);
                com.atom.chat.api.card.CardRuleEngine.reload();
                assertEquals(1, com.atom.chat.api.card.CardRuleEngine.activeRuleCount());
            }
            Files.writeString(file, "{\"rules\":[]}");
            com.atom.chat.api.card.CardRuleEngine.reload();
            assertEquals(0, com.atom.chat.api.card.CardRuleEngine.activeRuleCount());
        } finally { com.atom.chat.api.card.CardRuleEngine.clear(); }
    }

    @Test void damagedWallpaperIsNotPublishedOverAValidPreset() throws Exception {
        var store = new com.atom.chat.theme.AppearancePresetStore(dir.resolve("presets"));
        var source = dir.resolve("image.png");
        Files.write(source, com.atom.chat.wallpaper.WallpaperPresets.renderPng("fluid", 64, 64));
        var saved = store.saveCurrent(new AtomChatConfig(), source).preset();
        Path file = saved.source().path();
        var clean = new com.atom.chat.theme.AppearancePresetStore(dir.resolve("presets"));
        var folder = file.getParent();
        Files.move(folder, dir.resolve("staged"));
        assertTrue(clean.list().isEmpty());
        Files.move(dir.resolve("staged"), folder);
        Files.write(file, new byte[]{1});
        var broken = clean.scanExternal();
        assertFalse(broken.issues().isEmpty());
        assertTrue(broken.cards().isEmpty());
        var replacement = store.scanExternal();
        assertSame(saved, replacement.cards().get(0));
        Files.copy(source, file, StandardCopyOption.REPLACE_EXISTING);
        assertTrue(clean.scanExternal().issues().isEmpty());
        assertEquals(saved.id(), clean.scanExternal().cards().get(0).id());
    }

    @Test void namedPresetWithABadDigestIsNotDiscoveredAtStartup() throws Exception {
        var root = dir.resolve("library");
        var store = new com.atom.chat.theme.AppearancePresetStore(root);
        Path source = dir.resolve("test.png");
        Files.write(source, com.atom.chat.wallpaper.WallpaperPresets.renderPng("cobalt", 64, 64));
        var draft = com.atom.chat.theme.AppearancePresetStore.captureDraft(new AtomChatConfig(),
                new com.atom.chat.wallpaper.WallpaperStore.Source(source, null, null), 10, 20,
                com.atom.chat.wallpaper.WallpaperComposition.Direction.PORTRAIT);
        var preset = store.save(draft, "Coast").preset();
        Files.write(preset.source().path(), com.atom.chat.wallpaper.WallpaperPresets.renderPng("fluid", 64, 64));
        var unrelated = store.saveCurrent(new AtomChatConfig(), null).preset();
        assertTrue(store.delete(unrelated.id()).ok());
        assertEquals(java.util.List.of(preset), store.list(), "deleting another card must preserve the last valid preview");
        assertEquals(store.list(), store.scanExternal().cards());
        var fresh = new com.atom.chat.theme.AppearancePresetStore(root);
        assertTrue(fresh.list().isEmpty());
        assertTrue(fresh.refresh().isEmpty());
        Files.copy(source, preset.source().path(), StandardCopyOption.REPLACE_EXISTING);
        assertEquals(preset.id(), fresh.refresh().get(0).id());
    }

    @Test void unchangedReloadDoesNotRewriteSettingsOrPersonalData() throws Exception {
        AtomChatConfig.get();
        Path personal = CacheDirs.clientDataPath();
        String personalBefore = Files.readString(personal);
        FileTime sentinel = FileTime.fromMillis(1_680_000_000_000L);
        Files.setLastModifiedTime(settings, sentinel);
        Files.setLastModifiedTime(personal, sentinel);
        AtomChatConfig.reload();
        AtomChatConfig.reload();
        assertEquals(personalBefore, Files.readString(personal));
        assertEquals(sentinel, Files.getLastModifiedTime(settings));
        assertEquals(sentinel, Files.getLastModifiedTime(personal));
        AtomChatConfig.get().feedbackVolume = .31F;
        assertTrue(AtomChatConfig.saveChecked(AtomChatConfig.get()));
        assertNotEquals(sentinel, Files.getLastModifiedTime(settings));
        assertEquals(sentinel, Files.getLastModifiedTime(personal));
    }

    @Test void unchangedReloadReadsTheMainFileOnce() throws Exception {
        AtomChatConfig.get();
        Path trace = dir.resolve("config-reload.jfr");
        try (Recording recording = new Recording()) {
            recording.enable("jdk.FileRead").withThreshold(Duration.ZERO).withStackTrace();
            recording.start();
            AtomChatConfig.reload();
            recording.stop();
            recording.dump(trace);
        }
        var reads = RecordingFile.readAllEvents(trace).stream()
                .filter(event -> event.getEventType().getName().equals("jdk.FileRead"))
                .filter(event -> event.getLong("bytesRead") > 0 && event.getString("path") != null)
                .filter(event -> Path.of(event.getString("path")).equals(settings))
                .toList();
        assertEquals(1, reads.size(), "unchanged reload should read the main config once");
    }

    @Test void externalReplacementDuringLoadWinsEvenWithTheSameSizeAndTimestamp() throws Exception {
        String before = "{\"feedbackVolume\":0.21,\"quickPhrases\":[\"before\"]}";
        String edited = "{\"feedbackVolume\":0.87,\"quickPhrases\":[\"edited\"]}";
        Files.createDirectories(settings.getParent());
        Files.writeString(settings, before);
        AtomicBoolean replaced = replaceDuring(settings, edited, "load");
        AtomChatConfig.reload();
        assertTrue(replaced.get(), "external editor must run after the first primary read");
        assertEquals(edited, Files.readString(settings));
        assertEquals(.87F, AtomChatConfig.get().feedbackVolume);
        assertTrue(AtomChatConfig.get().quickPhrases.contains("edited"));
        assertFalse(Files.exists(CacheDirs.clientDataPath()), "deferred migration must not commit stale personal data");
    }

    @Test void newerPersonalDataIsNotOverwrittenByTheOldLoadedValues() throws Exception {
        String main = "{\"feedbackVolume\":0.31}";
        Files.createDirectories(settings.getParent());
        Files.writeString(settings, main);
        Path personal = CacheDirs.clientDataPath();
        Files.createDirectories(personal.getParent());
        Files.writeString(personal, "{\"quickPhrases\":[\"before\"]}");
        String edited = "{\"quickPhrases\":[\"edited\"]}";
        AtomicBoolean replaced = replaceDuring(personal, edited, "saveAndStrip");
        AtomChatConfig.reload();
        assertTrue(replaced.get(), "external editor must run after the personal data load");
        assertEquals(edited, Files.readString(personal));
        assertEquals(main, Files.readString(settings));
        assertTrue(AtomChatConfig.get().quickPhrases.contains("edited"));
    }

    private AtomicBoolean replaceDuring(Path target, String edited, String method) throws IOException {
        assertEquals(edited.length(), Files.size(target));
        Path replacement = dir.resolve("editor.tmp");
        Files.writeString(replacement, edited);
        Files.setLastModifiedTime(replacement, Files.getLastModifiedTime(target));
        AtomicBoolean replaced = new AtomicBoolean();
        onGameDirectory = () -> {
            boolean loadingPersonal = StackWalker.getInstance().walk(frames -> frames.anyMatch(
                    frame -> frame.getClassName().equals(PersonalDataStore.class.getName())
                            && frame.getMethodName().equals(method)));
            if (loadingPersonal && replaced.compareAndSet(false, true)) {
                CompletableFuture.runAsync(() -> {
                    try {
                        Files.move(replacement, target, StandardCopyOption.ATOMIC_MOVE,
                                StandardCopyOption.REPLACE_EXISTING);
                    } catch (IOException error) {
                        throw new UncheckedIOException(error);
                    }
                }).join();
            }
        };
        return replaced;
    }

    @Test void invalidMainConfigIsPreservedOnLoadAndSave() throws Exception {
        Files.createDirectories(settings.getParent());
        for (String invalid : new String[]{"broken-json", "[]", "null"}) {
            Files.writeString(settings, invalid);
            AtomChatConfig.reload();
            assertEquals(1F, AtomChatConfig.get().feedbackVolume);
            assertEquals(invalid, Files.readString(settings));
            assertFalse(AtomChatConfig.saveChecked(AtomChatConfig.get()));
            assertEquals(invalid, Files.readString(settings));
        }
        assertFalse(Files.exists(CacheDirs.clientDataPath()));
    }
}
